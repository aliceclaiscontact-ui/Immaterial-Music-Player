package com.clais.imma3

import android.Manifest
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import com.styropyr0.prismal.sources.prismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalGlassLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.clais.imma3.data.local.*
import com.clais.imma3.data.remote.*
import com.clais.imma3.domain.*
import com.clais.imma3.domain.model.*
import com.clais.imma3.domain.model.RepeatMode
import com.clais.imma3.ui.components.*
import com.clais.imma3.ui.dialogs.*
import com.clais.imma3.ui.home.*
import com.clais.imma3.ui.library.*
import com.clais.imma3.ui.onboarding.*
import com.clais.imma3.ui.online.*
import com.clais.imma3.ui.player.*
import com.clais.imma3.ui.settings.*
import com.clais.imma3.playback.*
import com.clais.imma3.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject

@UnstableApi
@Composable
fun MMPApp(
    onThemeLightChanged: (Boolean) -> Unit = {},
    onRestartApp: () -> Unit = {},
    onKillAppIdle: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preloadedYtStreams = remember { ConcurrentHashMap<String, Pair<Long, String>>() }
    val preloadingYtKeys = remember { ConcurrentHashMap.newKeySet<String>() }
    val prefs = remember { context.getSharedPreferences("mmp_prefs_v3", Context.MODE_PRIVATE) }
    // Reset persisted year-scoped counters before the ViewModel's first load.
    val annualStatsWereReset = remember(prefs) { StorageHelper.checkAndResetYearlyStats(prefs) }
    val listeningStatsViewModel: ListeningStatsViewModel = viewModel()
    val listeningStats by listeningStatsViewModel.stats.collectAsState()
    LaunchedEffect(annualStatsWereReset) {
        if (annualStatsWereReset) listeningStatsViewModel.reloadFromStorage()
    }
    val firstLaunchDate = remember { StorageHelper.getOrInitFirstLaunchDate(context, prefs) }

    var showOnboarding by remember { mutableStateOf(!StorageHelper.isOnboardingCompleted(prefs)) }
    val activeStreamingProvider = remember { StorageHelper.loadStreamingProvider(prefs) }
    var selectedProviderInUi by remember { mutableStateOf(activeStreamingProvider) }

    var themeConfig by remember {
        mutableStateOf(
            StorageHelper.loadTheme(prefs).let { loaded ->
                if (loaded.visualStyle == LompeedVisualStyle.EXPRESSIVE) loaded else loaded.copy(motionScale = 0f)
            }
        )
    }
    var rememberedExpressiveMotionScale by remember {
        mutableFloatStateOf(themeConfig.motionScale.takeIf { it > 0f } ?: 1f)
    }
    var playerVolume by remember {
        mutableFloatStateOf(prefs.getFloat("player_volume", 1f).coerceIn(0f, 1f))
    }
    var pendingImportedTheme by remember { mutableStateOf<MMPThemeConfig?>(null) }
    val deviceLibraryViewModel: DeviceLibraryViewModel = viewModel()
    val rawDeviceTracks by deviceLibraryViewModel.tracks.collectAsState()

    suspend fun refreshDeviceLibraryNow() = deviceLibraryViewModel.refreshNow()
    fun scheduleDeviceLibraryRefresh() = deviceLibraryViewModel.scheduleRefresh()
    val onlineLibraryViewModel: OnlineLibraryViewModel = viewModel()
    val savedOnlineTracks by onlineLibraryViewModel.savedTracks.collectAsState()
    val likedScTracks by onlineLibraryViewModel.likedTracks.collectAsState()

    var ytSearchQuery by remember { mutableStateOf(prefs.getString("yt_saved_query", "") ?: "") }
    var ytSearchResults by remember { mutableStateOf<List<YtMusicTrack>>(emptyList()) }
    var ytRecommendedTracks by remember { mutableStateOf<List<YtMusicTrack>>(emptyList()) }
    var isLoadingYtRecommendations by remember { mutableStateOf(false) }
    var isSearchingYt by remember { mutableStateOf(false) }
    var ytSearchRequestId by remember { mutableIntStateOf(0) }

    var downloadingPlaylistTitle by remember { mutableStateOf<String?>(null) }
    var downloadPlaylistCurrent by remember { mutableIntStateOf(0) }
    var downloadPlaylistTotal by remember { mutableIntStateOf(0) }

    var loopPointAMs by remember { mutableStateOf<Long?>(null) }
    var loopPointBMs by remember { mutableStateOf<Long?>(null) }

    var scSearchQuery by remember { mutableStateOf(prefs.getString("sc_saved_query", "") ?: "") }
    var scSearchResults by remember {
        val cachedJson = prefs.getString("sc_cached_results_json", null)
        val list = mutableListOf<SoundCloudTrack>()
        if (cachedJson != null) {
            try {
                val arr = JSONArray(cachedJson)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        SoundCloudTrack(
                            id = o.getLong("id"),
                            title = o.getString("title"),
                            artist = o.getString("artist"),
                            artworkUrl = o.optString("artworkUrl", "").takeIf { it.isNotBlank() },
                            durationMs = o.getLong("durationMs"),
                            streamProgressiveUrl = o.optString("streamUrl", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            } catch (error: Throwable) { android.util.Log.w("MMP", "Could not restore cached SoundCloud search results", error); Unit }
        }
        mutableStateOf<List<SoundCloudTrack>>(list)
    }

    fun saveScSearchResults(results: List<SoundCloudTrack>) {
        try {
            val arr = JSONArray()
            for (item in results.take(40)) {
                val o = JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("artist", item.artist)
                    put("artworkUrl", item.artworkUrl ?: "")
                    put("durationMs", item.durationMs)
                    put("streamUrl", item.streamProgressiveUrl ?: "")
                }
                arr.put(o)
            }
            prefs.edit().putString("sc_cached_results_json", arr.toString()).apply()
        } catch (error: Throwable) { android.util.Log.w("MMP", "Could not persist SoundCloud search cache", error); Unit }
    }

    var playbackSpeed by remember { mutableFloatStateOf(prefs.getFloat("saved_speed", 1.0f).coerceIn(0.5f, 3.0f)) }
    var playbackPitch by remember { mutableFloatStateOf(prefs.getFloat("saved_pitch", 1.0f).coerceIn(0.1f, 5.0f)) }

    var minDurationSec by remember { mutableStateOf(StorageHelper.loadMinDurationSec(prefs)) }
    var excludedFolders by remember { mutableStateOf(StorageHelper.loadExcludedFolders(prefs)) }
    var tagOverrides by remember { mutableStateOf(StorageHelper.loadTagOverrides(prefs)) }

    var playlists by remember { mutableStateOf(StorageHelper.loadPlaylists(prefs)) }
    val artistSecondsAllTime = listeningStats.artistSecondsAllTime
    val trackPlaysAllTime = listeningStats.trackPlaysAllTime
    val dailyStats = listeningStats.dailyStats
    val powerManager = remember { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var isBatteryIgnored by remember { mutableStateOf(prefs.getBoolean("battery_opt_dismissed", false) || powerManager.isIgnoringBatteryOptimizations(context.packageName)) }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var hasAudioPermission by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasAudioPermission = granted
        if (granted) scheduleDeviceLibraryRefresh()
    }

    val playbackControllerViewModel: PlaybackControllerViewModel = viewModel()
    val mediaController by playbackControllerViewModel.controller.collectAsState()
    val controllerConnectionFailed by playbackControllerViewModel.connectionFailed.collectAsState()

    val exoPlayer = mediaController
    if (exoPlayer == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (controllerConnectionFailed) {
                Text("Не удалось подключиться к аудиосервису")
            } else {
                CircularProgressIndicator()
            }
        }
        return
    }

    var activeAudioSessionId by remember { mutableIntStateOf(0) }

    var currentTrack by remember { mutableStateOf<Track?>(null) }
    var currentPlaybackSource by remember { mutableStateOf(prefs.getString("last_playback_source", "Моя Медиатека") ?: "Моя Медиатека") }
    var currentMetadata by remember { mutableStateOf(DetailedMetadata()) }
    var isPlaying by remember { mutableStateOf(false) }
    var isMediaPlayerPrepared by remember { mutableStateOf(false) }
    // User intent is independent from the actual renderer state: during URL
    // resolution and buffering isPlaying may be false while playback is requested.
    var wantsPlayback by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableStateOf(0L) }
    var showFullPlayerSheet by remember { mutableStateOf(false) }
    var currentTrackPlayedSeconds by remember { mutableStateOf(0) }
    var currentTrackRecorded20Sec by remember { mutableStateOf(false) }
    val listenedSecondsTotal = listeningStats.listenedSecondsTotal
    var streamRetryCount by remember { mutableIntStateOf(0) }
    var isStreamLoading by remember { mutableStateOf(false) }
    var isAutoLoadingOnlineQueue by remember { mutableStateOf(false) }
    var shouldAutoPlayOnlineQueue by remember { mutableStateOf(false) }
    var activeWaveMood by remember { mutableStateOf("Любое") }
    var streamErrorMessage by remember { mutableStateOf<String?>(null) }

    var currentQueue by remember { mutableStateOf(StorageHelper.loadLastQueue(prefs)) }
    var isShuffleEnabled by remember { mutableStateOf(prefs.getBoolean("saved_shuffle_enabled", false)) }
    var repeatMode by remember {
        val ord = prefs.getInt("saved_repeat_mode", 0)
        mutableStateOf(RepeatMode.entries.getOrElse(ord) { RepeatMode.OFF })
    }
    var showQueueSheet by remember { mutableStateOf(false) }
    var trackToEditTags by remember { mutableStateOf<Track?>(null) }
    var pendingTagCoverUri by remember { mutableStateOf<String?>(null) }

    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var sleepTimerRemainingSec by remember { mutableStateOf(0) }
    var stopAfterCurrentTrack by remember { mutableStateOf(false) }
    var isSearchingOnlineLyrics by remember { mutableStateOf(false) }

    var openedPlaylist by remember { mutableStateOf<PlaylistItem?>(null) }
    var openedArtist by remember { mutableStateOf<String?>(null) }
    var openedAlbum by remember { mutableStateOf<String?>(null) }

    var activePlayJob by remember { mutableStateOf<Job?>(null) }
    var activeMetaJob by remember { mutableStateOf<Job?>(null) }
    var crossfadeTriggeredForTrackId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(isPlaying, downloadingPlaylistTitle) {
        if (!isPlaying && downloadingPlaylistTitle == null) {
            delay(7200_000L)
            onKillAppIdle()
        }
    }

    val globalEqRef = remember { mutableStateOf<Equalizer?>(null) }
    val globalBassRef = remember { mutableStateOf<BassBoost?>(null) }
    val boundSessionId = remember { mutableIntStateOf(-1) }

    fun applySystemEqualizer(sessionId: Int) {
        val targetSession = if (sessionId > 0) sessionId else 0
        try {
            val enabled = prefs.getBoolean("eq_enabled", false)
            if (globalEqRef.value == null || boundSessionId.intValue != targetSession) {
                try { globalEqRef.value?.release() } catch (error: Throwable) { android.util.Log.w("MMP", "Could not release previous Equalizer instance", error); Unit }
                try { globalBassRef.value?.release() } catch (error: Throwable) { android.util.Log.w("MMP", "Could not release previous BassBoost instance", error); Unit }
                globalEqRef.value = Equalizer(0, targetSession)
                globalBassRef.value = BassBoost(0, targetSession)
                boundSessionId.intValue = targetSession
            }

            val eq = globalEqRef.value
            val bass = globalBassRef.value
            eq?.enabled = enabled
            bass?.enabled = enabled

            if (enabled && eq != null) {
                val range = eq.bandLevelRange
                val minMb = range[0].toInt()
                val maxMb = range[1].toInt()
                val bands = listOf(
                    prefs.getFloat("eq_b0", 0f),
                    prefs.getFloat("eq_b1", 0f),
                    prefs.getFloat("eq_b2", 0f),
                    prefs.getFloat("eq_b3", 0f),
                    prefs.getFloat("eq_b4", 0f)
                )
                val numBands = eq.numberOfBands.toInt()
                for (b in 0 until numBands) {
                    val db = bands.getOrElse(b) { 0f }
                    val mb = (db * 100f).toInt().coerceIn(minMb, maxMb).toShort()
                    eq.setBandLevel(b.toShort(), mb)
                }
            }
            if (bass != null && bass.strengthSupported) {
                val prefBass = if (enabled) prefs.getInt("bass_boost_level", 0) * 10 else 0
                bass.setStrength(prefBass.coerceIn(0, 1000).toShort())
            }
        } catch (error: Throwable) { android.util.Log.w("MMP", "Could not apply audio effects to the playback session", error); Unit }
    }

    DisposableEffect(Unit) {
        val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _: SharedPreferences?, key: String? ->
            if (key != null && (key.startsWith("eq_") || key == "bass_boost_level")) {
                applySystemEqualizer(activeAudioSessionId)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(prefListener)

        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
            try { globalEqRef.value?.release() } catch (error: Throwable) { android.util.Log.w("MMP", "Could not release Equalizer instance during cleanup", error); Unit }
            try { globalBassRef.value?.release() } catch (error: Throwable) { android.util.Log.w("MMP", "Could not release BassBoost instance during cleanup", error); Unit }
        }
    }

    val deviceTracks = remember(rawDeviceTracks, minDurationSec, excludedFolders, tagOverrides) {
        rawDeviceTracks
            .filter { it.durationMs >= minDurationSec * 1000L && !excludedFolders.contains(it.folderPath) }
            .map { applyOverridesToTrack(it, tagOverrides) }
    }

    DisposableEffect(context, hasAudioPermission) {
        if (!hasAudioPermission) {
            onDispose { }
        } else {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    scheduleDeviceLibraryRefresh()
                }
            }
            try {
                context.contentResolver.registerContentObserver(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    true,
                    observer
                )
            } catch (_: Throwable) {
                // Manual rescan remains available if the provider does not allow observation.
            }
            onDispose {
                try { context.contentResolver.unregisterContentObserver(observer) } catch (error: Throwable) { android.util.Log.w("MMP", "Could not unregister MediaStore content observer", error); Unit }
            }
        }
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = granted
        if (granted) {
            deviceLibraryViewModel.loadCachedTracks()
            refreshDeviceLibraryNow()
        } else {
            permissionLauncher.launch(audioPermission)
        }

        val lastSaved = StorageHelper.loadLastPlayedState(prefs)
        if (lastSaved != null && currentTrack == null) {
            val (savedTrack, savedPos) = lastSaved
            val updatedTrack = applyOverridesToTrack(savedTrack, tagOverrides)
            currentTrack = updatedTrack
            currentPositionMs = savedPos
            isMediaPlayerPrepared = false
            currentMetadata = extractTrackMetadata(context, updatedTrack)
        }
    }

    fun syncWidgetLyrics(track: Track?, meta: DetailedMetadata, positionMs: Long) {
        if (track == null) return
        val lines = meta.lyrics
        val activeIndex = lines.indexOfLast { it.timeMs <= positionMs + 220L }
        val activeLine = lines.getOrNull(activeIndex)
        val nextTimeMs = lines.getOrNull(activeIndex + 1)?.timeMs
            ?: track.durationMs.takeIf { it > (activeLine?.timeMs ?: 0L) }
        val fadeOutStartMs = nextTimeMs?.takeIf { activeLine != null && it - activeLine.timeMs >= 4_000L }?.minus(1_200L)
        val current = if (activeLine == null || (fadeOutStartMs != null && positionMs >= fadeOutStartMs)) {
            ""
        } else {
            activeLine.text
        }
        val changed = PlayerBridge.currentTrackId != track.id ||
            PlayerBridge.currentLyricsText != current
        PlayerBridge.currentTrackId = track.id
        PlayerBridge.currentLyricsText = current
        PlayerBridge.motionBlurEnabled = prefs.getBoolean("anim_lyrics_blur", true)
        if (changed) MMPWidgetProvider.updateAllWidgets(context)
    }

    fun syncMediaService(track: Track?, meta: DetailedMetadata, playing: Boolean) {
        if (track == null) return
        syncWidgetLyrics(track, meta, currentPositionMs)
    }

    fun searchAndCacheOnlineLyrics(track: Track, customQuery: String? = null, showFeedback: Boolean = false) {
        scope.launch {
            val lyricsSource = prefs.getString("lyrics_database", "AMLL_THEN_LRCLIB") ?: "AMLL_THEN_LRCLIB"
            val offlineSaved = if (lyricsSource == "CACHE") loadOfflineLyrics(context, track.artist, track.title) else null
            if (!offlineSaved.isNullOrBlank()) {
                val parsed = parseLrcText(offlineSaved)
                if (currentTrack?.id == track.id) {
                    currentMetadata = currentMetadata.copy(lyrics = parsed)
                    syncWidgetLyrics(track, currentMetadata, currentPositionMs)
                }
                if (showFeedback) {
                    Toast.makeText(context, "Текст загружен из памяти устройства", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            isSearchingOnlineLyrics = true
            val foundTtml = if (customQuery.isNullOrBlank() && lyricsSource != "LRCLIB" && lyricsSource != "CACHE") {
                AmllLyricsClient.findExactLyrics(track.artist, track.title, track.album)
            } else null
            val foundLrclib = if (foundTtml == null && lyricsSource != "AMLL" && lyricsSource != "CACHE") {
                fetchLyricsFromLrclib(track.artist, track.title, track.durationMs, customQuery)
            } else null
            val foundLyrics = foundTtml ?: foundLrclib
            isSearchingOnlineLyrics = false

            if (!foundLyrics.isNullOrBlank()) {
                val parsedForDiagnostics = parseLrcText(foundLyrics)
                val timedWordLines = parsedForDiagnostics.count { it.words.isNotEmpty() }
                val timedWords = parsedForDiagnostics.sumOf { it.words.size }
                android.util.Log.i(
                    "LyricsSync",
                    "Lyrics loaded: provider=${if (foundTtml != null) "AMLL_TTML" else "LRCLIB"}, " +
                        "track=${track.artist} - ${track.title}, chars=${foundLyrics.length}, " +
                        "lines=${parsedForDiagnostics.size}, wordTimedLines=$timedWordLines, " +
                        "wordTimestamps=$timedWords, format=${if (foundLyrics.trimStart().startsWith("<")) "TTML/XML" else "LRC/plain"}"
                )
                saveOfflineLyrics(context, track.artist, track.title, foundLyrics)
                val updatedMap = tagOverrides.toMutableMap()
                val existing = updatedMap[track.id]
                updatedMap[track.id] = TrackTagOverride(
                    title = existing?.title ?: track.title,
                    artist = existing?.artist ?: track.artist,
                    album = existing?.album ?: track.album,
                    coverUri = existing?.coverUri ?: track.customCoverUri,
                    lyrics = foundLyrics
                )
                tagOverrides = updatedMap
                StorageHelper.saveTagOverrides(prefs, updatedMap)
                val parsed = parseLrcText(foundLyrics)
                if (currentTrack?.id == track.id) {
                    currentTrack = applyOverridesToTrack(track, updatedMap)
                    currentMetadata = currentMetadata.copy(lyrics = parsed)
                    syncWidgetLyrics(track, currentMetadata, currentPositionMs)
                }
                if (showFeedback) {
                    val source = if (foundTtml != null) "AMLL" else "LRCLIB"
                    Toast.makeText(context, "Текст найден через $source и сохранён офлайн!", Toast.LENGTH_SHORT).show()
                }
            } else if (showFeedback) {
                Toast.makeText(context, "Текст в базе не найден", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun preloadNextYouTubeTrack(afterTrack: Track) {
        val currentIndex = currentQueue.indexOfFirst { it.id == afterTrack.id }
        val nextTrack = currentQueue.getOrNull(currentIndex + 1)
            ?: (if (repeatMode == RepeatMode.ALL) currentQueue.firstOrNull() else null)
            ?: return
        val rawUrl = nextTrack.filePath.ifBlank { nextTrack.uri.toString() }
        if (!rawUrl.startsWith("ytm://")) return

        val key = trackStableKey(nextTrack)
        val cached = preloadedYtStreams[key]
        if (cached != null && System.currentTimeMillis() - cached.first < 8 * 60 * 1000L) return
        if (!preloadingYtKeys.add(key)) return

        scope.launch(Dispatchers.IO) {
            try {
                val videoId = rawUrl.removePrefix("ytm://")
                val resolved = YouTubeMusicClient.resolveAudioStreamUrl(
                    videoId,
                    forceRefresh = false,
                    fallbackArtist = nextTrack.artist,
                    fallbackTitle = nextTrack.title
                )
                if (!resolved.isNullOrBlank()) {
                    preloadedYtStreams[key] = System.currentTimeMillis() to resolved
                    android.util.Log.d("PlaybackPreload", "Next YouTube stream resolved: ${nextTrack.id}")
                }
            } catch (error: Exception) {
                android.util.Log.w("PlaybackPreload", "Could not pre-resolve next YouTube stream", error)
            } finally {
                preloadingYtKeys.remove(key)
            }
        }
    }

    fun playTrack(track: Track, newQueue: List<Track>? = null, startOffsetMs: Long = 0L, isRetry: Boolean = false, sourceLabel: String? = null, streamPreference: String = "best") {
        streamErrorMessage = null
        isStreamLoading = track.filePath.startsWith("ytm://") || track.filePath.contains("soundcloud.com/")
        if (!isRetry) {
            streamRetryCount = 0
            wantsPlayback = true
        }
        if (!isRetry) {
            val resolvedSource = sourceLabel ?: when (track.folderName) {
                "YouTube Music" -> "YouTube Music"
                "SoundCloud" -> "SoundCloud"
                else -> null
            }
            if (!resolvedSource.isNullOrBlank()) {
                currentPlaybackSource = resolvedSource
                prefs.edit().putString("last_playback_source", resolvedSource).apply()
            }
        }
        if (currentTrack?.id != track.id) {
            loopPointAMs = null
            loopPointBMs = null
            currentMetadata = DetailedMetadata()
        }
        if (newQueue != null) {
            if (isShuffleEnabled) {
                // Retain the source order so turning shuffle off restores the playlist.
                StorageHelper.saveUnshuffledQueue(prefs, newQueue)
            } else {
                StorageHelper.clearUnshuffledQueue(prefs)
            }
            val builtQueue = if (isShuffleEnabled) {
                listOf(track) + newQueue.filter { it.id != track.id }.shuffled()
            } else {
                newQueue
            }
            currentQueue = builtQueue
            StorageHelper.saveLastQueue(prefs, builtQueue)
        } else if (currentQueue.isEmpty()) {
            currentQueue = deviceTracks
            StorageHelper.saveLastQueue(prefs, deviceTracks)
        }

        activePlayJob?.cancel()
        activeMetaJob?.cancel()

        // Keep the previous media item allocated while resolving the next URL.
        // pause() prevents stale audio; setMediaItem() replaces it once the new
        // source is ready, avoiding an unnecessary stop/clear + re-prepare cycle.
        isMediaPlayerPrepared = false
        try {
            exoPlayer.pause()
        } catch (error: Throwable) {
            android.util.Log.w("MMP", "Could not pause the previous item before switching tracks", error)
        }

        crossfadeTriggeredForTrackId = null
        currentTrack = track
        currentPositionMs = startOffsetMs.coerceAtLeast(0L)
        currentTrackPlayedSeconds = 0
        currentTrackRecorded20Sec = false
        StorageHelper.saveLastPlayedState(prefs, track, startOffsetMs)
        preloadNextYouTubeTrack(track)

        activePlayJob = scope.launch {
            try {
                val streamResolveStartedAt = SystemClock.elapsedRealtime()
                val rawUrl = track.filePath.ifBlank { track.uri.toString() }
                val finalUri = when {
                    rawUrl.startsWith("ytm://") -> {
                        val key = trackStableKey(track)
                        val preloaded = if (isRetry) null else preloadedYtStreams.remove(key)
                            ?.takeIf { System.currentTimeMillis() - it.first < 8 * 60 * 1000L }
                        val resolved = preloaded?.second ?: YouTubeMusicClient.resolveAudioStreamUrl(
                            rawUrl.removePrefix("ytm://"),
                            forceRefresh = isRetry,
                            fallbackArtist = track.artist,
                            fallbackTitle = track.title,
                            streamPreference = streamPreference
                        )
                        require(!resolved.isNullOrBlank()) {
                            "YouTube Music did not return a playable audio URL for ${track.title}"
                        }
                        Uri.parse(resolved)
                    }
                    rawUrl.contains("soundcloud.com/") -> {
                        val resolved = SoundCloudClient.resolveStreamUrl(rawUrl, forceRefresh = isRetry)
                        require(!resolved.isNullOrBlank()) {
                            "SoundCloud did not return a playable audio URL for ${track.title}"
                        }
                        Uri.parse(resolved)
                    }
                    else -> track.uri
                }
                val sourceKind = when {
                    rawUrl.startsWith("ytm://") -> "YouTube Music"
                    rawUrl.contains("soundcloud.com/") -> "SoundCloud"
                    else -> "local/direct"
                }
                android.util.Log.i(
                    "PlaybackTiming",
                    "URL ready; trackId=${track.id}, source=$sourceKind, " +
                        "elapsed=${SystemClock.elapsedRealtime() - streamResolveStartedAt}ms"
                )

                if (currentTrack?.id != track.id) return@launch
                // Keep scrubbing responsive while the stream URL is resolving.
                val latestStartPosition = currentPositionMs.coerceAtLeast(0L)
                val mediaMetadataBuilder = MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                track.customCoverUri?.takeIf { it.isNotBlank() }?.let { coverUri ->
                    mediaMetadataBuilder.setArtworkUri(Uri.parse(coverUri))
                }
                val mediaItem = MediaItem.Builder()
                    .setUri(finalUri)
                    .setMediaMetadata(mediaMetadataBuilder.build())
                    .build()
                exoPlayer.setMediaItem(mediaItem, latestStartPosition)
                exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed, playbackPitch)

                val cfSec = prefs.getInt("crossfade_sec", 0)
                exoPlayer.volume = playerVolume * if (cfSec > 0 && startOffsetMs == 0L) 0.15f else 1f
                exoPlayer.playWhenReady = wantsPlayback
                exoPlayer.prepare()

                isPlaying = wantsPlayback && exoPlayer.isPlaying
                syncMediaService(track, currentMetadata, wantsPlayback)
            } catch (e: Throwable) {
                isPlaying = false
                isStreamLoading = false
                streamErrorMessage = if (e is java.net.SocketTimeoutException || generateSequence(e as Throwable?) { it.cause }.any { it is java.net.SocketTimeoutException }) "Сервер не ответил вовремя. Проверь соединение и повтори." else "Не удалось подготовить аудиопоток. Попробуй ещё раз."
                isMediaPlayerPrepared = false
                android.util.Log.e(
                    "PlaybackResolve",
                    "Could not prepare track id=${track.id}, title=${track.title}, " +
                        "provider=${track.folderName}, retry=$isRetry",
                    e
                )
                Toast.makeText(context, "Не удалось подготовить аудиопоток", Toast.LENGTH_SHORT).show()
            }
        }

        activeMetaJob = scope.launch {
            val meta = extractTrackMetadata(context, track)
            if (currentTrack?.id == track.id) {
                currentMetadata = meta
                syncMediaService(track, meta, isPlaying)
                if (meta.lyrics.isEmpty()) {
                    searchAndCacheOnlineLyrics(track, null, false)
                }
            }
        }
    }

    fun normalizeWaveArtist(value: String): String {
        val withoutTopic = value.replace(Regex("""(?i)\s*[-–]\s*topic$"""), "")
        val normalized = java.text.Normalizer.normalize(withoutTopic, java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .lowercase(Locale.ROOT)
        return normalized.replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim().replace(Regex("""\s+"""), " ")
    }

    fun waveArtistCredits(value: String): Set<String> {
        return value.split(Regex("""(?i)\s*(?:,|&|\bx\b|\bfeat\.?\b|\bft\.?\b|\bwith\b)\s*"""))
            .map { normalizeWaveArtist(it) }
            .filter { it.isNotBlank() }
            .toSet()
    }

    fun waveRelatedArtists(favoriteArtists: List<String>, mood: String): List<String> {
        // A deliberately narrow artist graph for adjacent electronic, hyperpop and
        // experimental-pop scenes. We never replace a listener's taste with a broad
        // genre query; unknown artists therefore produce no unrelated discovery pool.
        val graph = mapOf(
            "sophie" to listOf("Charli XCX", "A. G. Cook", "Arca", "umru", "Hannah Diamond", "Dorian Electra", "Shygirl", "EASYFUN", "Danny L Harle", "GFOTY", "Oklou"),
            "charli xcx" to listOf("SOPHIE", "A. G. Cook", "Caroline Polachek", "Dorian Electra", "Slayyyter", "Kim Petras", "Rina Sawayama", "Danny L Harle", "Hannah Diamond", "umru", "Doss", "Tove Lo"),
            "a g cook" to listOf("Charli XCX", "SOPHIE", "Hannah Diamond", "EASYFUN", "Danny L Harle", "GFOTY", "umru", "Caroline Polachek"),
            "arca" to listOf("SOPHIE", "FKA twigs", "Eartheater", "Shygirl", "Kelela", "Björk", "Yves Tumor", "Oklou", "Rosalía"),
            "umru" to listOf("SOPHIE", "Charli XCX", "A. G. Cook", "underscores", "Jane Remover", "Dorian Electra", "Frost Children", "8485", "glaive"),
            "hannah diamond" to listOf("A. G. Cook", "Charli XCX", "SOPHIE", "EASYFUN", "Danny L Harle", "GFOTY"),
            "dorian electra" to listOf("Charli XCX", "SOPHIE", "A. G. Cook", "umru", "Shygirl", "Slayyyter", "Frost Children"),
            "shygirl" to listOf("Arca", "SOPHIE", "FKA twigs", "Eartheater", "Kelela", "Charli XCX", "Oklou"),
            "slayyyter" to listOf("Charli XCX", "Kim Petras", "Dorian Electra", "A. G. Cook", "SOPHIE", "Rina Sawayama"),
            "eartheater" to listOf("Arca", "SOPHIE", "FKA twigs", "Oklou", "Kelela", "Björk"),
            "fka twigs" to listOf("Arca", "Eartheater", "Kelela", "Shygirl", "Caroline Polachek", "Oklou"),
            "caroline polachek" to listOf("Charli XCX", "A. G. Cook", "Oklou", "FKA twigs", "Doss", "Kelela"),
            "kim petras" to listOf("Charli XCX", "Slayyyter", "Dorian Electra", "SOPHIE", "Rina Sawayama"),
            "doss" to listOf("Charli XCX", "Caroline Polachek", "A. G. Cook", "Oklou", "Hannah Diamond"),
            "danny l harle" to listOf("A. G. Cook", "Charli XCX", "SOPHIE", "Hannah Diamond", "Caroline Polachek"),
            "oklou" to listOf("Arca", "Eartheater", "Caroline Polachek", "FKA twigs", "SOPHIE", "Kelela")
        )
        val moodOrder = when (mood) {
            "Грустное" -> listOf("Arca", "Caroline Polachek", "Oklou", "Eartheater", "FKA twigs", "Kelela", "Doss")
            "Энергичное" -> listOf("A. G. Cook", "umru", "Danny L Harle", "Slayyyter", "Dorian Electra", "Shygirl", "Hannah Diamond")
            "Спокойное" -> listOf("Oklou", "Arca", "Eartheater", "Caroline Polachek", "Kelela", "FKA twigs")
            "Необычное" -> listOf("Arca", "SOPHIE", "umru", "A. G. Cook", "Eartheater", "Dorian Electra", "Oklou", "Shygirl")
            else -> listOf("A. G. Cook", "Arca", "SOPHIE", "umru", "Dorian Electra", "Caroline Polachek", "Hannah Diamond")
        }
        val moodRanks = moodOrder.mapIndexed { index, artist -> normalizeWaveArtist(artist) to index }.toMap()
        return favoriteArtists
            .flatMap { graph[normalizeWaveArtist(it)].orEmpty() }
            .distinctBy { normalizeWaveArtist(it) }
            .sortedWith(
                compareBy<String> { moodRanks[normalizeWaveArtist(it)] ?: Int.MAX_VALUE }
                    .thenBy { normalizeWaveArtist(it) }
            )
    }

    fun continueOnlineQueue(waitForQueueEnd: Boolean = false) {
        val seed = currentTrack ?: return
        if (isAutoLoadingOnlineQueue) {
            if (!waitForQueueEnd) shouldAutoPlayOnlineQueue = true
            return
        }
        val isYouTube = activeStreamingProvider == StreamingProvider.YOUTUBE_MUSIC &&
            (seed.filePath.startsWith("ytm://") || seed.folderName == "YouTube Music")
        val isSoundCloud = activeStreamingProvider == StreamingProvider.SOUNDCLOUD &&
            (seed.filePath.contains("soundcloud.com") || seed.folderName == "SoundCloud")
        if (!isYouTube && !isSoundCloud) return

        isAutoLoadingOnlineQueue = true
        scope.launch {
            try {
                val existingIds = currentQueue.map { it.id }.toSet()
                val nextBatch = mutableListOf<Track>()

                if (isYouTube) {
                    val found = linkedMapOf<String, YtMusicTrack>()
                    val candidateArtists = (listOf(seed.artist) + waveRelatedArtists(listOf(seed.artist), activeWaveMood))
                        .distinctBy { normalizeWaveArtist(it) }
                        .take(8)
                    for (artist in candidateArtists) {
                        val expected = normalizeWaveArtist(artist)
                        YouTubeMusicClient.searchTracks(artist, limit = 20)
                            .filter { it.durationMs in 45_000L..900_000L }
                            .filter { expected in waveArtistCredits(it.artist) }
                            .forEach { found.putIfAbsent(it.videoId, it) }
                        if (found.size >= 20) break
                    }
                    found.values
                        .filter { it.videoId.hashCode().toLong() !in existingIds }
                        .take(14)
                        .forEach { nextBatch.add(YouTubeMusicClient.toTrack(it, "ytm://" + it.videoId)) }
                } else {
                    val found = linkedMapOf<Long, SoundCloudTrack>()
                    val candidateArtists = (listOf(seed.artist) + waveRelatedArtists(listOf(seed.artist), activeWaveMood))
                        .distinctBy { normalizeWaveArtist(it) }
                        .take(8)
                    for (artist in candidateArtists) {
                        val expected = normalizeWaveArtist(artist)
                        SoundCloudClient.searchTracks(artist, limit = 20)
                            .filter { it.durationMs in 45_000L..900_000L }
                            .filter { expected in waveArtistCredits(it.artist) }
                            .forEach { found.putIfAbsent(it.id, it) }
                        if (found.size >= 20) break
                    }
                    found.values
                        .filter { -it.id !in existingIds }
                        .take(14)
                        .forEach { candidate ->
                            val stream = candidate.streamProgressiveUrl ?: return@forEach
                            nextBatch.add(SoundCloudClient.toTrack(candidate, stream))
                        }
                }

                // The queue may advance to its last already-buffered item while
                // recommendations are being fetched. Keep the append valid as long
                // as the original seed still belongs to the active queue.
                val activeTrackId = currentTrack?.id
                if (activeTrackId == null ||
                    currentQueue.none { it.id == seed.id } ||
                    currentQueue.none { it.id == activeTrackId }
                ) return@launch

                if (nextBatch.isNotEmpty()) {
                    val updatedQueue = currentQueue + nextBatch
                    currentQueue = updatedQueue
                    StorageHelper.saveLastQueue(prefs, updatedQueue)
                    val shouldStartNextBatch = !waitForQueueEnd || shouldAutoPlayOnlineQueue
                    shouldAutoPlayOnlineQueue = false
                    if (shouldStartNextBatch) {
                        playTrack(nextBatch.first(), updatedQueue, sourceLabel = currentPlaybackSource)
                    } else {
                        android.util.Log.i("OnlineRadio", "Prefetched ${nextBatch.size} tracks before queue end")
                    }
                    android.util.Log.i("OnlineRadio", "Appended ${nextBatch.size} tracks after ${seed.title}")
                } else {
                    shouldAutoPlayOnlineQueue = false
                    wantsPlayback = false
                    isPlaying = false
                    currentPositionMs = 0L
                    syncMediaService(currentTrack, currentMetadata, false)
                    Toast.makeText(context, "Не удалось подобрать продолжение. Попробуй обновить волну.", Toast.LENGTH_SHORT).show()
                }
            } catch (error: Throwable) {
                android.util.Log.w("OnlineRadio", "Could not append more online tracks", error)
                shouldAutoPlayOnlineQueue = false
                wantsPlayback = false
                isPlaying = false
            } finally {
                isAutoLoadingOnlineQueue = false
            }
        }
    }

    fun playNextTrack() {
        val cur = currentTrack ?: return
        if (currentQueue.isEmpty()) currentQueue = deviceTracks
        val idx = currentQueue.indexOfFirst { it.id == cur.id }
        if (idx != -1 && idx + 1 < currentQueue.size) {
            playTrack(currentQueue[idx + 1])
        } else if (repeatMode == RepeatMode.ALL && currentQueue.isNotEmpty()) {
            playTrack(currentQueue.first())
        } else {
            continueOnlineQueue()
        }
    }

    fun playPrevTrack() {
        val cur = currentTrack ?: return
        if (currentPositionMs > 4000L && isMediaPlayerPrepared) {
            try {
                if (exoPlayer.playbackState == Player.STATE_READY) {
                    exoPlayer.seekTo(0L)
                    currentPositionMs = 0L
                    syncMediaService(cur, currentMetadata, isPlaying)
                    return
                }
            } catch (error: Throwable) { android.util.Log.w("MMP", "Could not recover the current queue after playback error", error); Unit }
        }
        if (currentQueue.isEmpty()) currentQueue = deviceTracks
        val idx = currentQueue.indexOfFirst { it.id == cur.id }
        if (idx > 0) {
            playTrack(currentQueue[idx - 1])
        } else if (repeatMode == RepeatMode.ALL && currentQueue.isNotEmpty()) {
            playTrack(currentQueue.last())
        }
    }

    fun safeSeekTo(targetMs: Long) {
        val cur = currentTrack ?: return
        val maxDur = cur.durationMs.coerceAtLeast(1L)
        val clamped = targetMs.coerceIn(0L, (maxDur - 300L).coerceAtLeast(0L))
        currentPositionMs = clamped
        PlayerBridge.currentPositionMs = clamped
        syncWidgetLyrics(cur, currentMetadata, clamped)
        StorageHelper.saveLastPlayedState(prefs, cur, clamped)

        try {
            when (exoPlayer.playbackState) {
                Player.STATE_READY, Player.STATE_BUFFERING -> {
                    // ExoPlayer supports seeking while buffering. Do not restart URL
                    // extraction for a seek; that adds a needless network delay.
                    PlayerBridge.seekRequestedAtMs = SystemClock.elapsedRealtime()
                    exoPlayer.seekTo(clamped)
                }
                Player.STATE_IDLE, Player.STATE_ENDED -> {
                    // During URL resolution, playTrack consumes the updated position
                    // immediately before it installs the new MediaItem.
                    if (activePlayJob?.isActive != true) playTrack(cur, null, clamped)
                }
                else -> exoPlayer.seekTo(clamped)
            }
            syncMediaService(cur, currentMetadata, isPlaying)
        } catch (_: Throwable) {
            if (activePlayJob?.isActive != true) playTrack(cur, null, clamped)
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                val cur = currentTrack
                if (cur != null) {
                    syncMediaService(cur, currentMetadata, playing)
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                activeAudioSessionId = audioSessionId
                applySystemEqualizer(audioSessionId)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                when (reason) {
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> {
                        wantsPlayback = playWhenReady
                    }
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> {
                        // A transient focus loss is represented by playback suppression and
                        // must retain the user's play intent so playback can resume after a call.
                        if (exoPlayer.playbackSuppressionReason !=
                            Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
                        ) {
                            wantsPlayback = playWhenReady
                        }
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    isStreamLoading = false
                    streamErrorMessage = null
                    isMediaPlayerPrepared = true
                    streamRetryCount = 0
                    // playWhenReady is already driven by user intent and system audio events.
                    // Only reconcile if it genuinely differs; never force a play/pause here.
                    if (exoPlayer.playWhenReady != wantsPlayback) {
                        exoPlayer.playWhenReady = wantsPlayback
                    }
                    applySystemEqualizer(activeAudioSessionId)
                    currentTrack?.let { trk ->
                        val realDur = exoPlayer.duration
                        if (realDur > 1000L && (
                                trk.durationMs <= 0L ||
                                    trk.folderName == "SoundCloud" ||
                                    trk.folderName == "YouTube Music"
                            )
                        ) {
                            currentTrack = trk.copy(durationMs = realDur)
                        }
                        syncMediaService(currentTrack, currentMetadata, isPlaying)
                    }
                } else if (playbackState == Player.STATE_BUFFERING) {
                    if (currentTrack?.filePath?.startsWith("ytm://") == true || currentTrack?.filePath?.contains("soundcloud.com/") == true) isStreamLoading = true
                } else if (playbackState == Player.STATE_ENDED) {
                    if (stopAfterCurrentTrack) {
                        stopAfterCurrentTrack = false
                        wantsPlayback = false
                        isPlaying = false
                        currentPositionMs = 0L
                        syncMediaService(currentTrack, currentMetadata, false)
                        return
                    }
                    when (repeatMode) {
                        RepeatMode.ONE -> {
                            try {
                                exoPlayer.seekTo(0L)
                                exoPlayer.volume = playerVolume
                                exoPlayer.play()
                                currentPositionMs = 0L
                            } catch (error: Throwable) { android.util.Log.w("MMP", "Could not restart the current track in repeat-one mode", error); Unit }
                        }
                        RepeatMode.ALL -> {
                            val cur = currentTrack
                            val idx = currentQueue.indexOfFirst { it.id == cur?.id }
                            if (idx != -1 && idx + 1 < currentQueue.size) {
                                playTrack(currentQueue[idx + 1])
                            } else if (currentQueue.isNotEmpty()) {
                                playTrack(currentQueue.first())
                            }
                        }
                        RepeatMode.OFF -> {
                            val cur = currentTrack
                            val idx = currentQueue.indexOfFirst { it.id == cur?.id }
                            if (idx != -1 && idx + 1 < currentQueue.size) {
                                playTrack(currentQueue[idx + 1])
                            } else if (
                                currentTrack?.filePath?.startsWith("ytm://") == true ||
                                currentTrack?.filePath?.contains("soundcloud.com") == true ||
                                currentTrack?.folderName == "YouTube Music" ||
                                currentTrack?.folderName == "SoundCloud"
                            ) {
                                continueOnlineQueue()
                            } else {
                                wantsPlayback = false
                                isPlaying = false
                                currentPositionMs = 0L
                                syncMediaService(currentTrack, currentMetadata, false)
                            }
                        }
                    }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isMediaPlayerPrepared = false
                val cur = currentTrack
                val isLocalOfflineFile = cur == null || cur.uri.scheme == "file" || cur.uri.scheme == "content"
                if (isLocalOfflineFile) {
                    isStreamLoading = false
                    streamErrorMessage = "Не удалось открыть локальный аудиофайл."
                    isPlaying = false
                    Toast.makeText(context, "Не удалось открыть локальный файл", Toast.LENGTH_SHORT).show()
                    return
                }

                val httpStatus = generateSequence(error as Throwable?) { it.cause }
                    .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()?.responseCode
                if (cur != null && cur.filePath.startsWith("ytm://") && streamRetryCount < 2) {
                    streamRetryCount += 1
                    YouTubeMusicClient.clearCache()
                    val nextPreference = if (httpStatus == 403) {
                        if (streamRetryCount == 1) "m4a" else "hls"
                    } else {
                        "best"
                    }
                    PlaybackDiagnostics.log("ytm-error retry=$streamRetryCount httpStatus=" + (httpStatus?.toString() ?: "n/a") + " preference=$nextPreference; cleared NewPipe and YouTube stream caches")
                    playTrack(cur, null, currentPositionMs, isRetry = true, streamPreference = nextPreference)
                    return
                }
                if (cur != null && !cur.filePath.startsWith("ytm://") && streamRetryCount < 1) {
                    streamRetryCount += 1
                    SoundCloudClient.clearCache()
                    playTrack(cur, null, currentPositionMs, isRetry = true)
                } else {
                    isStreamLoading = false
                    streamErrorMessage = when {
                        cur?.filePath?.startsWith("ytm://") == true && httpStatus == 403 -> "YouTube Music отклонил ссылку (HTTP 403). Можно попробовать ещё раз."
                        generateSequence(error as Throwable?) { it.cause }.any { it is java.net.SocketTimeoutException } -> "Сервер не ответил вовремя. Проверь соединение и повтори."
                        cur?.filePath?.contains("soundcloud.com/") == true -> "SoundCloud не смог открыть аудиопоток. Попробуй ещё раз."
                        else -> "Не удалось загрузить аудиопоток. Проверь интернет и повтори."
                    }
                    wantsPlayback = false
                    isPlaying = false
                    Toast.makeText(context, streamErrorMessage, Toast.LENGTH_LONG).show()
                }
            }
        }
        exoPlayer.addListener(listener)
        // Reconcile Compose state immediately when the Activity/Composition is recreated.
        // The MediaSession may have continued playing while no UI was attached.
        isPlaying = exoPlayer.isPlaying
        wantsPlayback = exoPlayer.playWhenReady
        currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        isMediaPlayerPrepared = exoPlayer.playbackState == Player.STATE_READY
        onDispose { exoPlayer.removeListener(listener) }
    }

    fun setPlayingState(wantPlay: Boolean) {
        wantsPlayback = wantPlay
        val cur = currentTrack
        if (cur != null) {
            if (!wantPlay) {
                // Pause intent is remembered even if the stream URL is still resolving.
                isPlaying = false
                try {
                    if (exoPlayer.currentMediaItem != null) exoPlayer.pause()
                } catch (error: Throwable) { android.util.Log.w("MMP", "Could not pause player after playback state change", error); Unit }
                StorageHelper.saveLastPlayedState(prefs, cur, currentPositionMs)
                syncMediaService(cur, currentMetadata, false)
                return
            }

            try {
                when {
                    exoPlayer.currentMediaItem != null -> {
                        if (exoPlayer.playbackState == Player.STATE_ENDED) {
                            exoPlayer.seekTo(0L)
                            currentPositionMs = 0L
                        }
                        exoPlayer.volume = playerVolume
                        exoPlayer.play()
                        syncMediaService(cur, currentMetadata, true)
                    }
                    activePlayJob?.isActive == true -> {
                        // URL extraction is already in progress; its completion will
                        // apply wantsPlayback. Do not restart the network request.
                        isPlaying = false
                    }
                    else -> playTrack(cur, null, currentPositionMs)
                }
            } catch (error: Throwable) { android.util.Log.w("MMP", "Could not restore the previous playback session", error); Unit }
        } else if (wantPlay && deviceTracks.isNotEmpty()) {
            playTrack(deviceTracks.first(), deviceTracks)
        }
    }

    fun togglePlayPause() {
        setPlayingState(!wantsPlayback)
    }

    fun setShuffleEnabled(enabled: Boolean) {
        if (isShuffleEnabled == enabled) return
        isShuffleEnabled = enabled
        prefs.edit().putBoolean("saved_shuffle_enabled", enabled).apply()
        val cur = currentTrack
        if (enabled) {
            if (currentQueue.isNotEmpty()) {
                StorageHelper.saveUnshuffledQueue(prefs, currentQueue)
            }
            if (currentQueue.size > 1) {
                val shuffled = if (cur != null) {
                    listOf(cur) + currentQueue.filter { it.id != cur.id }.shuffled()
                } else {
                    currentQueue.shuffled()
                }
                currentQueue = shuffled
                StorageHelper.saveLastQueue(prefs, shuffled)
            }
        } else {
            val restoredOrder = StorageHelper.loadUnshuffledQueue(prefs)
            if (restoredOrder.isNotEmpty()) {
                currentQueue = restoredOrder
                StorageHelper.saveLastQueue(prefs, restoredOrder)
            }
            StorageHelper.clearUnshuffledQueue(prefs)
        }
        syncMediaService(cur, currentMetadata, isPlaying)
    }

    fun toggleShuffle() {
        setShuffleEnabled(!isShuffleEnabled)
    }

    fun setRepeatMode(mode: RepeatMode) {
        if (repeatMode == mode) return
        repeatMode = mode
        prefs.edit().putInt("saved_repeat_mode", mode.ordinal).apply()
        syncMediaService(currentTrack, currentMetadata, isPlaying)
    }

    fun cycleRepeatMode() {
        val nextMode = when (repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        setRepeatMode(nextMode)
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    MediaPlaybackService.ACTION_REQUEST_NEXT -> playNextTrack()
                    MediaPlaybackService.ACTION_REQUEST_PREVIOUS -> playPrevTrack()
                    MediaPlaybackService.ACTION_REQUEST_SHUFFLE -> toggleShuffle()
                    MediaPlaybackService.ACTION_REQUEST_REPEAT -> cycleRepeatMode()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(MediaPlaybackService.ACTION_REQUEST_NEXT)
            addAction(MediaPlaybackService.ACTION_REQUEST_PREVIOUS)
            addAction(MediaPlaybackService.ACTION_REQUEST_SHUFFLE)
            addAction(MediaPlaybackService.ACTION_REQUEST_REPEAT)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            try { context.unregisterReceiver(receiver) } catch (error: IllegalArgumentException) {
                android.util.Log.w("MMPPlayer", "Playback command receiver already unregistered", error)
            }
        }
    }

    fun waveFavoriteArtists(): List<String> {
        val mostListened = artistSecondsAllTime.entries
            .sortedByDescending { it.value }
            .take(4)
            .map { it.key }
        return buildList {
            currentTrack?.let { addAll(splitArtists(it.artist)) }
            addAll(likedScTracks.map { it.artist })
            addAll(mostListened.take(4))
        }.map { it.trim() }
            .filter { it.isNotBlank() && normalizeWaveArtist(it) != "unknown" }
            .distinctBy { normalizeWaveArtist(it) }
            .take(4)
    }

    fun loadYtRecommendations() {
        if (isLoadingYtRecommendations) return
        isLoadingYtRecommendations = true
        scope.launch {
            try {
                val favorites = waveFavoriteArtists()
                val favoriteKeys = favorites.map { normalizeWaveArtist(it) }.toSet()
                val familiar = linkedMapOf<String, YtMusicTrack>()
                val discovery = linkedMapOf<String, YtMusicTrack>()

                for (artist in favorites) {
                    val expected = normalizeWaveArtist(artist)
                    try {
                        YouTubeMusicClient.searchTracks(artist, limit = 20)
                            .filter { it.durationMs in 45_000L..900_000L }
                            .filter { expected in waveArtistCredits(it.artist) }
                            .take(4)
                            .forEach { familiar.putIfAbsent(it.videoId, it) }
                    } catch (error: Throwable) {
                        android.util.Log.w("YtRecommendations", "Favourite artist lookup failed: ${artist}", error)
                    }
                }

                val relatedArtists = waveRelatedArtists(favorites, activeWaveMood)
                    .filter { normalizeWaveArtist(it) !in favoriteKeys }
                    .take(7)
                for (artist in relatedArtists) {
                    val expected = normalizeWaveArtist(artist)
                    try {
                        YouTubeMusicClient.searchTracks(artist, limit = 18)
                            .filter { it.durationMs in 45_000L..900_000L }
                            .filter { expected in waveArtistCredits(it.artist) }
                            .take(3)
                            .forEach { discovery.putIfAbsent(it.videoId, it) }
                    } catch (error: Throwable) {
                        android.util.Log.w("YtRecommendations", "Related artist lookup failed: ${artist}", error)
                    }
                }

                // Do not inject generic "experimental/popular" search results.
                // A smaller, taste-consistent feed is preferable to unrelated songs.
                val familiarList = familiar.values.toMutableList()
                val discoveryList = discovery.values.toMutableList()
                val ordered = mutableListOf<YtMusicTrack>()
                while (familiarList.isNotEmpty() || discoveryList.isNotEmpty()) {
                    repeat(2) {
                        if (familiarList.isNotEmpty()) ordered.add(familiarList.removeAt(0))
                    }
                    if (discoveryList.isNotEmpty()) ordered.add(discoveryList.removeAt(0))
                }
                ytRecommendedTracks = ordered.distinctBy { it.videoId }.take(30)
            } catch (error: Throwable) {
                android.util.Log.e("YtRecommendations", "Could not load YouTube Music recommendations", error)
            } finally {
                isLoadingYtRecommendations = false
            }
        }
    }

    fun startMyWave5050(mood: String = "Любое") {
        activeWaveMood = mood
        Toast.makeText(context, "Собираем твою волну…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val favoriteArtists = waveFavoriteArtists()
            if (favoriteArtists.isEmpty()) {
                Toast.makeText(context, "Сначала послушай или сохрани несколько любимых треков — так волна поймёт твой вкус.", Toast.LENGTH_LONG).show()
                return@launch
            }
            val favoriteKeys = favoriteArtists.map { normalizeWaveArtist(it) }.toSet()
            val relatedArtists = waveRelatedArtists(favoriteArtists, mood)
                .filter { normalizeWaveArtist(it) !in favoriteKeys }
                .take(8)

            val familiarTracks = linkedMapOf<Long, Track>()
            val discoveryTracks = linkedMapOf<Long, Track>()

            if (activeStreamingProvider == StreamingProvider.YOUTUBE_MUSIC) {
                for (artist in favoriteArtists) {
                    val expected = normalizeWaveArtist(artist)
                    try {
                        YouTubeMusicClient.searchTracks(artist, limit = 24)
                            .asSequence()
                            .filter { it.durationMs in 45_000L..900_000L }
                            .filter { expected in waveArtistCredits(it.artist) }
                            .take(5)
                            .forEach { candidate ->
                                val track = YouTubeMusicClient.toTrack(candidate, "ytm://" + candidate.videoId)
                                familiarTracks.putIfAbsent(track.id, track)
                            }
                    } catch (error: Throwable) {
                        android.util.Log.w("MyWave", "Favourite artist lookup failed: ${artist}", error)
                    }
                }
                for (artist in relatedArtists) {
                    val expected = normalizeWaveArtist(artist)
                    try {
                        YouTubeMusicClient.searchTracks(artist, limit = 18)
                            .asSequence()
                            .filter { it.durationMs in 45_000L..900_000L }
                            .filter { expected in waveArtistCredits(it.artist) }
                            .take(3)
                            .forEach { candidate ->
                                val track = YouTubeMusicClient.toTrack(candidate, "ytm://" + candidate.videoId)
                                discoveryTracks.putIfAbsent(track.id, track)
                            }
                    } catch (error: Throwable) {
                        android.util.Log.w("MyWave", "Related artist lookup failed: ${artist}", error)
                    }
                }
            } else {
                for (artist in favoriteArtists) {
                    val expected = normalizeWaveArtist(artist)
                    try {
                        SoundCloudClient.searchTracks(artist, limit = 24)
                            .filter { it.durationMs in 45_000L..900_000L }
                            .filter { expected in waveArtistCredits(it.artist) }
                            .take(5)
                            .forEach { candidate ->
                                val stream = candidate.streamProgressiveUrl ?: return@forEach
                                val track = SoundCloudClient.toTrack(candidate, stream)
                                familiarTracks.putIfAbsent(track.id, track)
                            }
                    } catch (error: Throwable) {
                        android.util.Log.w("MyWave", "SoundCloud favourite lookup failed: ${artist}", error)
                    }
                }
                for (artist in relatedArtists) {
                    val expected = normalizeWaveArtist(artist)
                    try {
                        SoundCloudClient.searchTracks(artist, limit = 18)
                            .filter { it.durationMs in 45_000L..900_000L }
                            .filter { expected in waveArtistCredits(it.artist) }
                            .take(3)
                            .forEach { candidate ->
                                val stream = candidate.streamProgressiveUrl ?: return@forEach
                                val track = SoundCloudClient.toTrack(candidate, stream)
                                discoveryTracks.putIfAbsent(track.id, track)
                            }
                    } catch (error: Throwable) {
                        android.util.Log.w("MyWave", "SoundCloud related artist lookup failed: ${artist}", error)
                    }
                }
            }

            val familiar = familiarTracks.values.toMutableList()
            val discovery = discoveryTracks.values.toMutableList()
            val wave = mutableListOf<Track>()
            while (familiar.isNotEmpty() || discovery.isNotEmpty()) {
                repeat(2) {
                    if (familiar.isNotEmpty()) wave.add(familiar.removeAt(0))
                }
                if (discovery.isNotEmpty()) wave.add(discovery.removeAt(0))
            }

            val queue = wave.distinctBy { it.id }.take(40)
            if (queue.isNotEmpty()) {
                playTrack(queue.first(), queue, sourceLabel = "Моя волна")
                Toast.makeText(context, "Волна запущена • ${mood} • ${queue.size} треков", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "Не получилось найти треки любимых артистов. Попробуй ещё раз после проверки интернета.", Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(currentTrack?.id, currentPositionMs, currentQueue.size, wantsPlayback) {
        val active = currentTrack ?: return@LaunchedEffect
        val onlineTrack = active.filePath.startsWith("ytm://") ||
            active.filePath.contains("soundcloud.com") ||
            active.folderName == "YouTube Music" ||
            active.folderName == "SoundCloud"
        if (!wantsPlayback || !onlineTrack || isAutoLoadingOnlineQueue) return@LaunchedEffect

        val index = currentQueue.indexOfFirst { it.id == active.id }
        val remainingInQueue = if (index >= 0) currentQueue.size - index - 1 else Int.MAX_VALUE
        val remainingTrackMs = (active.durationMs - currentPositionMs).coerceAtLeast(0L)
        if (remainingInQueue <= 1 && remainingTrackMs in 1L..30_000L) {
            continueOnlineQueue(waitForQueueEnd = true)
        }
    }

    LaunchedEffect(sleepTimerRemainingSec) {
        if (sleepTimerRemainingSec > 0) {
            delay(1000L)
            sleepTimerRemainingSec -= 1
            if (sleepTimerRemainingSec == 0 && isPlaying) {
                setPlayingState(false)
                Toast.makeText(context, "Таймер сна остановил музыку", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(isPlaying, currentTrack, loopPointAMs, loopPointBMs) {
        var tickCounter = 0
        while (isPlaying && currentTrack != null) {
            delay(200L)
            if (isMediaPlayerPrepared && (try { exoPlayer.isPlaying } catch (_: Throwable) { false })) {
                val trk = currentTrack ?: break
                currentPositionMs = try { exoPlayer.currentPosition.coerceAtLeast(0L) } catch (_: Throwable) { currentPositionMs }
                PlayerBridge.currentPositionMs = currentPositionMs
                syncWidgetLyrics(trk, currentMetadata, currentPositionMs)

                val ptA = loopPointAMs
                val ptB = loopPointBMs
                if (ptA != null && ptB != null && ptB > ptA + 400L) {
                    if (currentPositionMs >= ptB) {
                        exoPlayer.seekTo(ptA)
                        currentPositionMs = ptA
                    }
                }

                try {
                    val cfSec = prefs.getInt("crossfade_sec", 0)
                    val playerDur = exoPlayer.duration
                    val dur = if (playerDur > 1000L) playerDur else trk.durationMs.coerceAtLeast(1L)
                    if (cfSec > 0 && dur > cfSec * 2000L) {
                        val cfMs = cfSec * 1000f
                        val pos = currentPositionMs.toFloat()
                        val rem = (dur - currentPositionMs).toFloat()
                        val targetVol = when {
                            pos < cfMs -> (pos / cfMs).coerceIn(0.15f, 1f)
                            rem < cfMs -> (rem / cfMs).coerceIn(0.05f, 1f)
                            else -> 1f
                        }
                        exoPlayer.volume = playerVolume * targetVol

                        if (rem in 1f..350f && crossfadeTriggeredForTrackId != trk.id && !stopAfterCurrentTrack) {
                            crossfadeTriggeredForTrackId = trk.id
                            when (repeatMode) {
                                RepeatMode.ONE -> {
                                    exoPlayer.seekTo(0L)
                                    currentPositionMs = 0L
                                    crossfadeTriggeredForTrackId = null
                                }
                                RepeatMode.ALL -> {
                                    val idx = currentQueue.indexOfFirst { it.id == trk.id }
                                    if (idx != -1 && idx + 1 < currentQueue.size) playTrack(currentQueue[idx + 1])
                                    else if (currentQueue.isNotEmpty()) playTrack(currentQueue.first())
                                }
                                RepeatMode.OFF -> {
                                    val idx = currentQueue.indexOfFirst { it.id == trk.id }
                                    if (idx != -1 && idx + 1 < currentQueue.size) playTrack(currentQueue[idx + 1])
                                }
                            }
                        }
                    } else if (kotlin.math.abs(exoPlayer.volume - playerVolume) > 0.001f) {
                        exoPlayer.volume = playerVolume
                    }
                } catch (error: Throwable) { android.util.Log.w("MMP", "Could not update playback volume during crossfade", error); Unit }

                tickCounter += 1
                if (tickCounter >= 10) {
                    tickCounter = 0
                    currentTrackPlayedSeconds += 1
                    val shouldRecordPlay = currentTrackPlayedSeconds >= 20 && !currentTrackRecorded20Sec
                    if (shouldRecordPlay) currentTrackRecorded20Sec = true
                    listeningStatsViewModel.recordListenedSecond(trk, currentPositionMs, shouldRecordPlay)
                }
            }
        }
    }

    var selectedBottomTab by remember { mutableIntStateOf(0) }
    var showCreateStep2Dialog by remember { mutableStateOf(false) }
    var pendingPlaylistCoverUri by remember { mutableStateOf<String?>(null) }
    var tracksToAddToPlaylist by remember { mutableStateOf<List<Track>>(emptyList()) }
    var playlistTrackPickerTarget by remember { mutableStateOf<PlaylistItem?>(null) }
    var playlistToEdit by remember { mutableStateOf<PlaylistItem?>(null) }

    val coverPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            try { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (error: Throwable) { android.util.Log.w("MMP", "Could not persist playlist cover URI permission", error); Unit }
            pendingPlaylistCoverUri = it.toString()
        }
    }

    val tagCoverPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            try { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (error: Throwable) { android.util.Log.w("MMP", "Could not persist track cover URI permission", error); Unit }
            pendingTagCoverUri = it.toString()
        }
    }

    val isAdaptiveMode = themeConfig.themeMode == ThemeMode.ADAPTIVE ||
        themeConfig.themeMode == ThemeMode.ADAPTIVE_LIGHT
    val isLightMode = themeConfig.themeMode == ThemeMode.LIGHT ||
        themeConfig.themeMode == ThemeMode.ADAPTIVE_LIGHT
    LaunchedEffect(isLightMode) { onThemeLightChanged(isLightMode) }
    val themeTokens = LompeedThemeTokens.resolve(themeConfig, isLightMode)
    val cardShape = remember(themeConfig.visualStyle, themeConfig.cornerRadiusDp) {
        RoundedCornerShape(themeTokens.cardCornerRadiusDp.dp)
    }
    val expressiveShape = remember(themeConfig.visualStyle, themeConfig.cornerRadiusDp) {
        RoundedCornerShape(themeTokens.innerCornerRadiusDp.dp)
    }
    val neutralBackgroundHex = themeTokens.backgroundHex
    val effectiveMotionScale = if (themeConfig.visualStyle == LompeedVisualStyle.EXPRESSIVE) {
        themeConfig.motionScale.coerceIn(0f, 2f)
    } else {
        1f
    }
    val resolvedMotionDuration = (
        themeConfig.motionDurationMs * effectiveMotionScale
    ).toInt().coerceIn(0, 1000)
    val effectivePrimaryHex = remember(
        themeConfig.themeMode,
        themeConfig.primaryHex,
        currentTrack?.id,
        currentMetadata.coverArt,
        neutralBackgroundHex
    ) {
        val artworkAccent = if (isAdaptiveMode) {
            extractDominantColor(currentMetadata.coverArt, themeConfig.primaryHex)
        } else {
            themeConfig.primaryHex
        }
        if (isAdaptiveMode) ensureAccentContrast(artworkAccent, neutralBackgroundHex) else artworkAccent
    }
    val primaryColor by animateColorAsState(
        Color(effectivePrimaryHex),
        tween(320, easing = FastOutSlowInEasing),
        label = "adaptive-accent"
    )
    val secondaryColor = Color(if (isAdaptiveMode) effectivePrimaryHex else themeConfig.secondaryHex)
    val bgColor by animateColorAsState(
        Color(neutralBackgroundHex),
        tween(420, easing = FastOutSlowInEasing),
        label = "lompeed-background"
    )
    val textColor = themeTokens.textColor
    val surfaceColor = themeTokens.surfaceColor

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { selectedUri ->
            val themeJson = themeConfig.toJson()
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(selectedUri)
                            ?: error("Не удалось открыть файл для записи")
                        output.use { it.write(themeJson.toByteArray(Charsets.UTF_8)) }
                    }
                }
                Toast.makeText(context, if (result.isSuccess) "Тема сохранена!" else "Не удалось сохранить тему", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selectedUri ->
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(selectedUri)
                            ?: error("Не удалось открыть файл")
                        val json = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        MMPThemeConfig.fromJson(json) ?: error("Файл темы повреждён")
                    }
                }
                result.onSuccess { loaded ->
                    pendingImportedTheme = loaded
                }.onFailure {
                    Toast.makeText(context, "Не удалось импортировать тему", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun requestIgnoreBatteryOptimizations() {
        prefs.edit().putBoolean("battery_opt_dismissed", true).apply()
        isBatteryIgnored = true
        try { if (!powerManager.isIgnoringBatteryOptimizations(context.packageName)) { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:${context.packageName}") }) } } catch (error: Throwable) { android.util.Log.w("MMP", "Could not open battery optimization settings", error); Unit }
    }

    val allMergedTracks = remember(deviceTracks, savedOnlineTracks) { (deviceTracks + savedOnlineTracks).distinctBy { it.filePath.ifBlank { it.id.toString() } } }

    val onPrimaryColor = if (primaryColor.luminance() > 0.45f) Color.Black else Color.White
    val onSecondaryColor = if (secondaryColor.luminance() > 0.45f) Color.Black else Color.White

    val appColorScheme = if (isLightMode) {
        lightColorScheme(
            primary = primaryColor,
            onPrimary = onPrimaryColor,
            secondary = secondaryColor,
            onSecondary = onSecondaryColor,
            tertiary = Color(0xFF6C648F),
            onTertiary = Color.White,
            background = bgColor,
            onBackground = textColor,
            surface = surfaceColor,
            onSurface = textColor,
            surfaceVariant = surfaceColor.copy(0.78f),
            onSurfaceVariant = textColor.copy(0.72f),
            outline = textColor.copy(0.28f),
            outlineVariant = textColor.copy(0.14f),
            surfaceTint = primaryColor
        )
    } else {
        darkColorScheme(
            primary = primaryColor,
            onPrimary = Color(0xFF21152D),
            secondary = secondaryColor,
            onSecondary = Color(0xFF21152D),
            tertiary = Color(0xFFB8A8E8),
            onTertiary = Color(0xFF251C3A),
            background = bgColor,
            onBackground = textColor,
            surface = surfaceColor,
            onSurface = textColor,
            surfaceVariant = surfaceColor.copy(1f),
            onSurfaceVariant = textColor.copy(0.72f),
            outline = textColor.copy(0.28f),
            outlineVariant = textColor.copy(0.14f),
            surfaceTint = primaryColor
        )
    }
    val expressiveShapes = when (themeConfig.visualStyle) {
        LompeedVisualStyle.EXPRESSIVE -> Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(36.dp)
        )
        LompeedVisualStyle.APPLE -> Shapes(
            extraSmall = RoundedCornerShape(6.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(28.dp)
        )
        LompeedVisualStyle.MINIMALISM -> Shapes(
            extraSmall = RoundedCornerShape(4.dp),
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(16.dp),
            extraLarge = RoundedCornerShape(20.dp)
        )
        LompeedVisualStyle.IOS_15 -> Shapes(
            extraSmall = RoundedCornerShape(6.dp),
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(18.dp),
            extraLarge = RoundedCornerShape(22.dp)
        )
    }

    val appTypography = remember(themeConfig.typographyScale, themeConfig.visualStyle) {
        val base = Typography()
        val scale = themeConfig.typographyScale.coerceIn(0.8f, 1.3f)
        val expressive = themeConfig.visualStyle == LompeedVisualStyle.EXPRESSIVE
        Typography(
            displayLarge = base.displayLarge.copy(fontSize = base.displayLarge.fontSize * scale, fontWeight = if (expressive) FontWeight.Bold else base.displayLarge.fontWeight),
            displayMedium = base.displayMedium.copy(fontSize = base.displayMedium.fontSize * scale, fontWeight = if (expressive) FontWeight.Bold else base.displayMedium.fontWeight),
            displaySmall = base.displaySmall.copy(fontSize = base.displaySmall.fontSize * scale, fontWeight = if (expressive) FontWeight.Bold else base.displaySmall.fontWeight),
            headlineLarge = base.headlineLarge.copy(fontSize = base.headlineLarge.fontSize * scale, fontWeight = if (expressive) FontWeight.Bold else base.headlineLarge.fontWeight, letterSpacing = if (expressive) (-0.35f).sp else base.headlineLarge.letterSpacing),
            headlineMedium = base.headlineMedium.copy(fontSize = base.headlineMedium.fontSize * scale, fontWeight = if (expressive) FontWeight.SemiBold else base.headlineMedium.fontWeight, letterSpacing = if (expressive) (-0.2f).sp else base.headlineMedium.letterSpacing),
            headlineSmall = base.headlineSmall.copy(fontSize = base.headlineSmall.fontSize * scale, fontWeight = if (expressive) FontWeight.SemiBold else base.headlineSmall.fontWeight),
            titleLarge = base.titleLarge.copy(fontSize = base.titleLarge.fontSize * scale, fontWeight = if (expressive) FontWeight.SemiBold else base.titleLarge.fontWeight),
            titleMedium = base.titleMedium.copy(fontSize = base.titleMedium.fontSize * scale, fontWeight = if (expressive) FontWeight.Medium else base.titleMedium.fontWeight),
            titleSmall = base.titleSmall.copy(fontSize = base.titleSmall.fontSize * scale, fontWeight = if (expressive) FontWeight.Medium else base.titleSmall.fontWeight),
            bodyLarge = base.bodyLarge.copy(fontSize = base.bodyLarge.fontSize * scale),
            bodyMedium = base.bodyMedium.copy(fontSize = base.bodyMedium.fontSize * scale),
            bodySmall = base.bodySmall.copy(fontSize = base.bodySmall.fontSize * scale),
            labelLarge = base.labelLarge.copy(fontSize = base.labelLarge.fontSize * scale, fontWeight = if (expressive) FontWeight.SemiBold else base.labelLarge.fontWeight),
            labelMedium = base.labelMedium.copy(fontSize = base.labelMedium.fontSize * scale, fontWeight = if (expressive) FontWeight.Medium else base.labelMedium.fontWeight),
            labelSmall = base.labelSmall.copy(fontSize = base.labelSmall.fontSize * scale)
        )
    }

    val liveGlassBackdrop = rememberPrismalGlassLayer()

    CompositionLocalProvider(LocalLompeedGlassBackdrop provides liveGlassBackdrop) {
    MaterialTheme(colorScheme = appColorScheme, shapes = expressiveShapes, typography = appTypography) {
        Box(modifier = Modifier.fillMaxSize().background(bgColor)) {
            val hideDock = selectedBottomTab == 1 && (openedPlaylist != null || openedArtist != null || openedAlbum != null)

            Column(modifier = Modifier.fillMaxSize().prismalGlassLayer(liveGlassBackdrop).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = if (hideDock) 84.dp else 150.dp)) {
                AnimatedContent(
                    targetState = selectedBottomTab,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(bottomStart = MMPShapeRadii.large, bottomEnd = MMPShapeRadii.large)),
                    transitionSpec = { fadeIn(tween(resolvedMotionDuration)) togetherWith fadeOut(tween((resolvedMotionDuration * 0.72f).toInt())) },
                    label = ""
                ) { tab ->
                    when (tab) {
                        0, 3 -> HomeScreen(
                            allRawTracks = rawDeviceTracks,
                            deviceTracks = deviceTracks,
                            trackPlaysAllTime = trackPlaysAllTime,
                            artistSecondsAllTime = artistSecondsAllTime,
                            dailyStats = dailyStats,
                            listenedMinutesTotal = listenedSecondsTotal / 60,
                            firstLaunchDate = firstLaunchDate,
                            hasPermission = hasAudioPermission,
                            isBatteryIgnored = isBatteryIgnored,
                            minDurationSec = minDurationSec,
                            excludedFolders = excludedFolders,
                            activeStreamingProvider = selectedProviderInUi,
                            cardShape = cardShape,
                            expressiveShape = expressiveShape,
                            themeConfig = themeConfig,
                            primaryColor = primaryColor,
                            textColor = textColor,
                            surfaceColor = surfaceColor,
                            onRequestPermission = { permissionLauncher.launch(audioPermission) },
                            onRequestBatteryIgnore = { requestIgnoreBatteryOptimizations() },
                            onMinDurationChange = {
                                minDurationSec = it
                                StorageHelper.saveMinDurationSec(prefs, it)
                            },
                            onToggleFolderExclusion = { folder ->
                                val next = if (excludedFolders.contains(folder)) excludedFolders - folder else excludedFolders + folder
                                excludedFolders = next
                                StorageHelper.saveExcludedFolders(prefs, next)
                            },
                            onStreamingProviderSelected = { chosen ->
                                selectedProviderInUi = chosen
                                StorageHelper.saveStreamingProvider(prefs, chosen)
                            },
                            onRestartAppClick = { onRestartApp() },
                            onThemeChange = { incoming ->
                                val styleChanged = incoming.visualStyle != themeConfig.visualStyle
                                val normalized = when {
                                    incoming.visualStyle != LompeedVisualStyle.EXPRESSIVE -> incoming.copy(motionScale = 0f)
                                    styleChanged -> incoming.copy(motionScale = rememberedExpressiveMotionScale)
                                    else -> incoming
                                }
                                if (normalized.visualStyle == LompeedVisualStyle.EXPRESSIVE) {
                                    rememberedExpressiveMotionScale = normalized.motionScale
                                }
                                themeConfig = normalized
                                StorageHelper.saveTheme(prefs, normalized)
                            },
                            onTrackClick = { playTrack(it, deviceTracks, sourceLabel = "Моя Медиатека") },
                            onAddTrackToPlaylistClick = { tracksToAddToPlaylist = listOf(it) },
                            onStartMyWaveClick = { mood -> startMyWave5050(mood) },
                            onExportTheme = {
                                val safeThemeName = themeConfig.themeName
                                    .replace(Regex("[^A-Za-z0-9А-Яа-я_-]+"), "-")
                                    .trim('-')
                                    .ifBlank { "Lompeed-Theme" }
                                exportLauncher.launch("$safeThemeName.mmpui")
                            },
                            onImportTheme = { importLauncher.launch(arrayOf("*/*")) },
                            settingsOnly = tab == 3
                        )
                        1 -> LibraryScreen(
                            tracks = allMergedTracks,
                            playlists = playlists,
                            cardShape = cardShape,
                            expressiveShape = expressiveShape,
                            visualStyle = themeConfig.visualStyle,
                            primaryColor = primaryColor,
                            textColor = textColor,
                            surfaceColor = surfaceColor,
                            bgColor = bgColor,
                            currentTrack = currentTrack,
                            isPlaying = isPlaying,
                            isShuffleEnabled = isShuffleEnabled,
                            openedPlaylist = openedPlaylist,
                            openedArtist = openedArtist,
                            openedAlbum = openedAlbum,
                            onPlayContext = { queue, track ->
                                val source = openedPlaylist?.name?.let { "Плейлист • $it" }
                                    ?: openedArtist?.let { "Исполнитель • $it" }
                                    ?: openedAlbum?.let { "Альбом • $it" }
                                    ?: "Моя Медиатека"
                                playTrack(track, queue, sourceLabel = source)
                            },
                            onTogglePlay = { togglePlayPause() },
                            onToggleShuffle = { toggleShuffle() },
                            albumRepeatEnabled = repeatMode != RepeatMode.OFF,
                            onToggleAlbumRepeat = { setRepeatMode(if (repeatMode == RepeatMode.OFF) RepeatMode.ALL else RepeatMode.OFF) },
                            onAddTrackToPlaylistClick = { tracksToAddToPlaylist = listOf(it) },
                            onAddMultipleTracksToPlaylist = { tracksToAddToPlaylist = it },
                            onOpenPlaylistTrackPicker = { playlistTrackPickerTarget = it },
                            onToggleTrackInPlaylist = { target, track ->
                                val updated = playlists.map { pl ->
                                    if (pl.id != target.id) pl else {
                                        val exists = pl.trackIds.contains(track.id) || (track.filePath.isNotBlank() && pl.trackFilePaths.contains(track.filePath))
                                        val ids = if (exists) pl.trackIds - track.id else (pl.trackIds + track.id).distinct()
                                        val paths = if (exists) pl.trackFilePaths - track.filePath else if (track.filePath.isNotBlank()) (pl.trackFilePaths + track.filePath).distinct() else pl.trackFilePaths
                                        pl.copy(trackIds = ids, trackFilePaths = paths)
                                    }
                                }
                                playlists = updated
                                StorageHelper.savePlaylists(prefs, updated)
                            },
                            onSetOpenedPlaylist = { openedPlaylist = it },
                            onSetOpenedArtist = { openedArtist = it },
                            onSetOpenedAlbum = { openedAlbum = it },
                            onEditPlaylist = { pl ->
                                pendingPlaylistCoverUri = pl.coverUri
                                playlistToEdit = pl
                            },
                            onCreateNewPlaylistClick = {
                                pendingPlaylistCoverUri = null
                                showCreateStep2Dialog = true
                            },
                            onRescanClick = {
                                Toast.makeText(context, "Обновляем медиатеку...", Toast.LENGTH_SHORT).show()
                                scope.launch {
                                    refreshDeviceLibraryNow()
                                    Toast.makeText(context, "Медиатека обновлена!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        2 -> if (activeStreamingProvider == StreamingProvider.YOUTUBE_MUSIC) {
                            YouTubeMusicScreen(
                                cardShape = cardShape,
                                expressiveShape = expressiveShape,
                                primaryColor = primaryColor,
                                textColor = textColor,
                                surfaceColor = surfaceColor,
                                likedTracks = likedScTracks,
                                searchResults = ytSearchResults,
                                recommendedTracks = ytRecommendedTracks,
                                isLoadingRecommendations = isLoadingYtRecommendations,
                                isSearching = isSearchingYt,
                                searchQuery = ytSearchQuery,
                                onQueryChange = {
                                    ytSearchQuery = it
                                    if (it.isBlank()) {
                                        ytSearchRequestId += 1
                                        isSearchingYt = false
                                        ytSearchResults = emptyList()
                                    }
                                    prefs.edit().putString("yt_saved_query", it).apply()
                                },
                                onSearchCommit = { q ->
                                    val requestId = ++ytSearchRequestId
                                    isSearchingYt = true
                                    ytSearchResults = emptyList()
                                    scope.launch {
                                        try {
                                            val results = YouTubeMusicClient.searchTracks(q)
                                            if (requestId == ytSearchRequestId && ytSearchQuery.trim() == q.trim()) {
                                                ytSearchResults = results
                                            }
                                        } finally {
                                            if (requestId == ytSearchRequestId) isSearchingYt = false
                                        }
                                    }
                                },
                                onLoadRecommendations = { loadYtRecommendations() },
                                onPlayYtTrack = { ytTrack, allResults ->
                                    // playTrack resolves the signed audio URL itself and consumes the
                                    // existing pre-resolved queue cache. Resolving it here first caused
                                    // every first tap to perform the same network extraction twice.
                                    val playable = YouTubeMusicClient.toTrack(ytTrack, "ytm://${ytTrack.videoId}")
                                    val queueTracks = allResults.map { item ->
                                        if (item.videoId == ytTrack.videoId) playable
                                        else YouTubeMusicClient.toTrack(item, "ytm://${item.videoId}")
                                    }
                                    onlineLibraryViewModel.saveTrackIfMissing(playable)
                                    playTrack(playable, queueTracks.ifEmpty { listOf(playable) }, sourceLabel = "YouTube Music")
                                },
                                onPlaySavedTrack = { savedTrk ->
                                    playTrack(savedTrk, likedScTracks.ifEmpty { listOf(savedTrk) }, sourceLabel = if (savedTrk.folderName == "YouTube Music") "YouTube Music" else "SoundCloud")
                                },
                                onDownloadYtTrack = { ytTrack ->
                                    Toast.makeText(context, "Скачиваем «${ytTrack.title}»...", Toast.LENGTH_SHORT).show()
                                    scope.launch {
                                        val file = YouTubeMusicClient.downloadTrackToDevice(context, ytTrack)
                                        if (file != null) {
                                            Toast.makeText(context, "Сохранено: ${file.name}", Toast.LENGTH_LONG).show()
                                            delay(700)
                                            refreshDeviceLibraryNow()
                                        } else {
                                            Toast.makeText(context, "Ошибка скачивания", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                onToggleLikeYtTrack = { ytTrack ->
                                    val trkObj = YouTubeMusicClient.toTrack(ytTrack, "ytm://${ytTrack.videoId}")
                                    onlineLibraryViewModel.toggleLike(trkObj)
                                },
                                onAddYtToPlaylist = { ytTrack ->
                                    val trkObj = YouTubeMusicClient.toTrack(ytTrack, "ytm://${ytTrack.videoId}")
                                    onlineLibraryViewModel.saveTrackIfMissing(trkObj)
                                    tracksToAddToPlaylist = listOf(trkObj)
                                },
                                visualStyle = themeConfig.visualStyle
                            )
                        } else {
                            SoundCloudScreen(
                                cardShape = cardShape,
                                expressiveShape = expressiveShape,
                                primaryColor = primaryColor,
                                textColor = textColor,
                                surfaceColor = surfaceColor,
                                likedScTracks = likedScTracks,
                                searchResults = scSearchResults,
                                searchQuery = scSearchQuery,
                                onQueryChange = {
                                    scSearchQuery = it
                                    prefs.edit().putString("sc_saved_query", it).apply()
                                },
                                onSearchCommit = { q, _ ->
                                    scope.launch {
                                        val found = SoundCloudClient.searchTracks(q)
                                        scSearchResults = found
                                        saveScSearchResults(found)
                                    }
                                },
                                onPlaySoundCloudTrack = { scTrack, allResults ->
                                    val progUrl = scTrack.streamProgressiveUrl ?: return@SoundCloudScreen
                                    scope.launch {
                                        val directUrl = SoundCloudClient.resolveStreamUrl(progUrl)
                                        if (directUrl != null) {
                                            val playable = SoundCloudClient.toTrack(scTrack, progUrl).copy(uri = Uri.parse(directUrl))
                                            val queueTracks = allResults.mapNotNull { item ->
                                                val itemUrl = item.streamProgressiveUrl ?: return@mapNotNull null
                                                if (item.id == scTrack.id) playable else SoundCloudClient.toTrack(item, itemUrl)
                                            }
                                            onlineLibraryViewModel.saveTrackIfMissing(playable)
                                            playTrack(playable, queueTracks.ifEmpty { listOf(playable) })
                                        } else {
                                            Toast.makeText(context, "Не удалось получить аудиопоток", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                onPlaySavedScTrack = { savedTrk ->
                                    scope.launch {
                                        val metaUrl = savedTrk.filePath.ifBlank { savedTrk.uri.toString() }
                                        val freshDirect = if (metaUrl.contains("soundcloud.com/")) SoundCloudClient.resolveStreamUrl(metaUrl) else metaUrl
                                        if (freshDirect != null) {
                                            val readyTrack = savedTrk.copy(uri = Uri.parse(freshDirect))
                                            playTrack(readyTrack, likedScTracks.ifEmpty { listOf(readyTrack) })
                                        } else {
                                            Toast.makeText(context, "Ошибка обновления ссылки", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                onDownloadScTrack = { scTrack ->
                                    val progUrl = scTrack.streamProgressiveUrl ?: return@SoundCloudScreen
                                    Toast.makeText(context, "Скачиваем «${scTrack.title}»...", Toast.LENGTH_SHORT).show()
                                    scope.launch {
                                        val file = SoundCloudClient.downloadTrackToDevice(context, scTrack.title, scTrack.artist, progUrl)
                                        if (file != null) {
                                            Toast.makeText(context, "Сохранено: ${file.name}", Toast.LENGTH_LONG).show()
                                            delay(700)
                                            refreshDeviceLibraryNow()
                                        } else {
                                            Toast.makeText(context, "Не удалось скачать трек", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                onDownloadScPlaylist = { scPl ->
                                    if (downloadingPlaylistTitle != null) {
                                        Toast.makeText(context, "Дождитесь завершения текущего скачивания", Toast.LENGTH_SHORT).show()
                                        return@SoundCloudScreen
                                    }
                                    downloadingPlaylistTitle = scPl.title
                                    downloadPlaylistCurrent = 0
                                    downloadPlaylistTotal = scPl.trackCount

                                    val cleanPlName = scPl.title.replace(Regex("[^a-zA-Z0-9а-яА-ЯёЁ _-]"), "").trim().ifBlank { "Playlist_${scPl.id}" }
                                    var createdPl = playlists.find { it.name == cleanPlName }
                                    if (createdPl == null) {
                                        createdPl = PlaylistItem(name = cleanPlName, coverUri = scPl.artworkUrl, trackIds = emptyList(), description = "SoundCloud: ${scPl.author}", trackFilePaths = emptyList())
                                        playlists = playlists + createdPl
                                        StorageHelper.savePlaylists(prefs, playlists)
                                    }

                                    scope.launch {
                                        Toast.makeText(context, "Скачивание плейлиста началось...", Toast.LENGTH_SHORT).show()
                                        val count = SoundCloudClient.downloadEntirePlaylist(context, scPl) { newTrk, cur, tot ->
                                            downloadPlaylistCurrent = cur
                                            downloadPlaylistTotal = tot
                                            val currentList = StorageHelper.loadPlaylists(prefs)
                                            val updated = currentList.map { pl ->
                                                if (pl.name == cleanPlName) {
                                                    val mergedIds = (pl.trackIds + newTrk.id).distinct()
                                                    val mergedPaths = if (newTrk.filePath.isNotBlank()) (pl.trackFilePaths + newTrk.filePath).distinct() else pl.trackFilePaths
                                                    pl.copy(trackIds = mergedIds, trackFilePaths = mergedPaths, coverUri = pl.coverUri ?: newTrk.customCoverUri)
                                                } else pl
                                            }
                                            playlists = updated
                                            StorageHelper.savePlaylists(prefs, updated)
                                            deviceLibraryViewModel.addTrack(newTrk)
                                        }
                                        downloadingPlaylistTitle = null
                                        Toast.makeText(context, "Плейлист сохранён: $count треков в Медиатеке!", Toast.LENGTH_LONG).show()
                                        delay(800)
                                        refreshDeviceLibraryNow()
                                    }
                                },
                                downloadingPlaylistTitle = downloadingPlaylistTitle,
                                downloadPlaylistCurrent = downloadPlaylistCurrent,
                                downloadPlaylistTotal = downloadPlaylistTotal,
                                onToggleLikeScTrack = { scTrack ->
                                    val progUrl = scTrack.streamProgressiveUrl ?: ""
                                    val trkObj = SoundCloudClient.toTrack(scTrack, progUrl)
                                    onlineLibraryViewModel.toggleLike(trkObj)
                                },
                                onAddScToPlaylist = { scTrack ->
                                    val progUrl = scTrack.streamProgressiveUrl ?: ""
                                    val trkObj = SoundCloudClient.toTrack(scTrack, progUrl)
                                    onlineLibraryViewModel.saveTrackIfMissing(trkObj)
                                    tracksToAddToPlaylist = listOf(trkObj)
                                },
                                visualStyle = themeConfig.visualStyle
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp)
                    .then(if (hideDock) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiniPlayerBar(
                    track = currentTrack,
                    metadata = currentMetadata,
                    isPlaying = isPlaying,
                    currentPosMs = currentPositionMs,
                    cardShape = cardShape,
                    expressiveShape = expressiveShape,
                    primaryColor = primaryColor,
                    textColor = textColor,
                    surfaceColor = surfaceColor,
                    visualStyle = themeConfig.visualStyle,
                    onBarClick = { if (currentTrack != null) showFullPlayerSheet = true },
                    onPlayPause = { togglePlayPause() },
                    onSwipeNext = { playNextTrack() },
                    onSwipePrev = { playPrevTrack() }
                )

                if (!hideDock) {
                    ExpressiveNavigationBar(
                        selectedTab = selectedBottomTab,
                        primaryColor = primaryColor,
                        textColor = textColor,
                        surfaceColor = surfaceColor,
                        isLightMode = isLightMode,
                        visualStyle = themeConfig.visualStyle,
                        glassBend = themeConfig.glassBend,
                        glassDepth = themeConfig.glassDepth,
                        glassDispersion = themeConfig.glassDispersion,
                        rimShine = themeConfig.rimShine,
                        glassZoom = themeConfig.glassZoom,
                        blurIntensity = themeConfig.blurIntensity,
                        motionScale = effectiveMotionScale,
                        motionDurationMs = themeConfig.motionDurationMs,
                        onTabSelected = { selectedBottomTab = it }
                    )
                }
            }

            AnimatedVisibility(
                visible = showFullPlayerSheet && currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(resolvedMotionDuration)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(resolvedMotionDuration)) + fadeOut(tween((resolvedMotionDuration * 0.8f).toInt()))
            ) {
                currentTrack?.let { activeTrack ->
                    val qIdx = currentQueue.indexOfFirst { it.id == activeTrack.id }
                    FullScreenPlayerOverlay(
                        track = activeTrack,
                        playbackSource = currentPlaybackSource,
                        metadata = currentMetadata,
                        isPlaying = isPlaying,
                        isStreamLoading = isStreamLoading,
                        streamErrorMessage = streamErrorMessage,
                        onRetryStream = {
                            streamRetryCount = 0
                            YouTubeMusicClient.clearCache()
                            SoundCloudClient.clearCache()
                            playTrack(
                                activeTrack,
                                null,
                                currentPositionMs,
                                isRetry = true,
                                streamPreference = if (activeTrack.filePath.startsWith("ytm://")) "m4a" else "best"
                            )
                        },
                        currentPosMs = currentPositionMs,
                        queueIndex = qIdx,
                        queueSize = currentQueue.size,
                        playbackSpeed = playbackSpeed,
                        playbackPitch = playbackPitch,
                        volume = playerVolume,
                        onSpeedPitchChange = { spd, ptc ->
                            playbackSpeed = spd
                            playbackPitch = ptc
                            prefs.edit().putFloat("saved_speed", spd).putFloat("saved_pitch", ptc).apply()
                            try { exoPlayer.playbackParameters = PlaybackParameters(spd, ptc) } catch (error: Throwable) { android.util.Log.w("MMP", "Could not apply playback speed and pitch", error); Unit }
                        },
                        onVolumeChange = { value ->
                            playerVolume = value.coerceIn(0f, 1f)
                            prefs.edit().putFloat("player_volume", playerVolume).apply()
                            exoPlayer.volume = playerVolume
                        },
                        isShuffleEnabled = isShuffleEnabled,
                        repeatMode = repeatMode,
                        sleepTimerRemainingSec = sleepTimerRemainingSec,
                        stopAfterCurrentTrack = stopAfterCurrentTrack,
                        isSearchingOnlineLyrics = isSearchingOnlineLyrics,
                        loopPointAMs = loopPointAMs,
                        loopPointBMs = loopPointBMs,
                        onSetLoopPointA = { loopPointAMs = it },
                        onSetLoopPointB = { loopPointBMs = it },
                        cardShape = cardShape,
                        expressiveShape = expressiveShape,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        bgColor = when (themeConfig.visualStyle) {
                        LompeedVisualStyle.APPLE -> Color(0xFF100C0A)
                        LompeedVisualStyle.IOS_15 -> Color(0xFF111827)
                        else -> bgColor
                    },
                        textColor = if (themeConfig.visualStyle == LompeedVisualStyle.APPLE || themeConfig.visualStyle == LompeedVisualStyle.IOS_15) Color.White else textColor,
                        surfaceColor = when (themeConfig.visualStyle) {
                            LompeedVisualStyle.APPLE -> Color(0xAA2B201B)
                            LompeedVisualStyle.IOS_15 -> Color(0xCC20243A)
                            else -> surfaceColor
                        },
                        visualStyle = themeConfig.visualStyle,
                        onDismiss = { showFullPlayerSheet = false },
                        onAddToPlaylistClick = {
                            if (activeTrack.folderName == "SoundCloud" || activeTrack.folderName == "YouTube Music") onlineLibraryViewModel.saveTrackIfMissing(activeTrack)
                            tracksToAddToPlaylist = listOf(activeTrack)
                        },
                        onEditTagsClick = {
                            pendingTagCoverUri = activeTrack.customCoverUri
                            trackToEditTags = activeTrack
                        },
                        onOpenSleepTimerClick = { showSleepTimerDialog = true },
                        onDownloadCurrentScTrack = {
                            val rawFp = activeTrack.filePath
                            Toast.makeText(context, "Скачиваем трек...", Toast.LENGTH_SHORT).show()
                            scope.launch {
                                val file = if (rawFp.startsWith("ytm://")) {
                                    val vid = rawFp.removePrefix("ytm://")
                                    YouTubeMusicClient.downloadTrackToDevice(
                                        context,
                                        YtMusicTrack(vid, activeTrack.title, activeTrack.artist, activeTrack.customCoverUri, activeTrack.durationMs)
                                    )
                                } else {
                                    val savedMatch = savedOnlineTracks.firstOrNull { it.id == activeTrack.id || (it.title == activeTrack.title && it.artist == activeTrack.artist) }
                                    val candidateUrl = listOf(
                                        savedMatch?.filePath,
                                        activeTrack.filePath,
                                        activeTrack.uri.toString()
                                    ).firstOrNull { !it.isNullOrBlank() && it.contains("api-v2.soundcloud.com") }
                                        ?: savedMatch?.filePath?.takeIf { it.isNotBlank() }
                                        ?: activeTrack.filePath.ifBlank { activeTrack.uri.toString() }
                                    SoundCloudClient.downloadTrackToDevice(context, activeTrack.title, activeTrack.artist, candidateUrl)
                                }
                                if (file != null) {
                                    Toast.makeText(context, "Трек сохранён: ${file.name}", Toast.LENGTH_LONG).show()
                                    delay(700)
                                    refreshDeviceLibraryNow()
                                } else {
                                    Toast.makeText(context, "Ошибка скачивания", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onSearchOnlineLyricsClick = { customQuery ->
                            searchAndCacheOnlineLyrics(activeTrack, customQuery, true)
                        },
                        onOpenQueueClick = { showQueueSheet = true },
                        onToggleShuffle = { toggleShuffle() },
                        onToggleRepeat = { cycleRepeatMode() },
                        onPlayPause = { togglePlayPause() },
                        onSeek = { newPos -> safeSeekTo(newPos) },
                        onNext = { playNextTrack() },
                        onPrev = { playPrevTrack() }
                    )
                }
            }

            if (showSleepTimerDialog) {
                CurvedSleepTimerDialog(
                    currentMinutes = (sleepTimerRemainingSec + 59) / 60,
                    stopAfterCurrentTrack = stopAfterCurrentTrack,
                    cardShape = cardShape,
                    primaryColor = primaryColor,
                    textColor = textColor,
                    surfaceColor = surfaceColor,
                    visualStyle = themeConfig.visualStyle,
                    onDismiss = { showSleepTimerDialog = false },
                    onApplyTimer = { mins, stopEnd ->
                        sleepTimerRemainingSec = mins * 60
                        stopAfterCurrentTrack = stopEnd
                        showSleepTimerDialog = false
                        val msg = when {
                            mins > 0 -> "Таймер сна запущен на $mins мин"
                            stopEnd -> "Плеер остановится после конца трека"
                            else -> "Таймер сна отключён"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                )
            }

            AnimatedVisibility(
                visible = showQueueSheet,
                enter = fadeIn(tween(220)) + slideInVertically(initialOffsetY = { it / 3 }, animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy)),
                exit = fadeOut(tween(170)) + slideOutVertically(targetOffsetY = { it / 3 })
            ) {
                QueueManagementSheet(
                    queue = currentQueue,
                    currentTrack = currentTrack,
                    cardShape = cardShape,
                    primaryColor = primaryColor,
                    textColor = textColor,
                    surfaceColor = surfaceColor,
                    visualStyle = themeConfig.visualStyle,
                    onDismiss = { showQueueSheet = false },
                    onSelectTrack = { playTrack(it); showQueueSheet = false },
                    onMoveTrack = { from, to ->
                        if (from in currentQueue.indices && to in currentQueue.indices && from != to) {
                            val mutable = currentQueue.toMutableList()
                            val item = mutable.removeAt(from)
                            val insertAt = to
                            mutable.add(insertAt.coerceIn(0, mutable.size), item)
                            currentQueue = mutable
                            android.util.Log.d("QueueDrag", "queue moved from=$from to=$to")
                            StorageHelper.saveLastQueue(prefs, mutable)
                        }
                    },
                    onRemoveTrack = { idx ->
                        val target = currentQueue.getOrNull(idx)
                        if (target != null && target.id != currentTrack?.id) {
                            val mutable = currentQueue.toMutableList()
                            mutable.removeAt(idx)
                            currentQueue = mutable
                            StorageHelper.saveLastQueue(prefs, mutable)
                        }
                    }
                )
            }

            if (trackToEditTags != null) {
                val target = trackToEditTags!!
                EditTrackTagsDialog(
                    track = target,
                    cardShape = cardShape,
                    expressiveShape = expressiveShape,
                    primaryColor = primaryColor,
                    textColor = textColor,
                    surfaceColor = surfaceColor,
                    visualStyle = themeConfig.visualStyle,
                    selectedCoverUri = pendingTagCoverUri,
                    onPickCoverClick = { tagCoverPickerLauncher.launch(arrayOf("image/*")) },
                    onDismiss = { trackToEditTags = null },
                    onSave = { newTitle, newArtist, newAlbum, newCover, newLyrics ->
                        val updatedMap = tagOverrides.toMutableMap()
                        updatedMap[target.id] = TrackTagOverride(newTitle, newArtist, newAlbum, newCover, newLyrics)
                        tagOverrides = updatedMap
                        StorageHelper.saveTagOverrides(prefs, updatedMap)
                        CoverCache.remove(target.id)
                        val updatedTrack = applyOverridesToTrack(target, updatedMap)
                        if (currentTrack?.id == target.id) {
                            currentTrack = updatedTrack
                            scope.launch { currentMetadata = extractTrackMetadata(context, updatedTrack) }
                        }
                        currentQueue = currentQueue.map { if (it.id == target.id) updatedTrack else it }
                        StorageHelper.saveLastQueue(prefs, currentQueue)
                        trackToEditTags = null
                        Toast.makeText(context, "Сведения о треке обновлены!", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            if (playlistToEdit != null) {
                val targetPl = playlistToEdit!!
                EditPlaylistDialog(
                    playlist = targetPl,
                    cardShape = cardShape,
                    expressiveShape = expressiveShape,
                    primaryColor = primaryColor,
                    textColor = textColor,
                    surfaceColor = surfaceColor,
                    visualStyle = themeConfig.visualStyle,
                    selectedCoverUri = pendingPlaylistCoverUri,
                    onPickCoverClick = { coverPickerLauncher.launch(arrayOf("image/*")) },
                    onDismiss = { playlistToEdit = null },
                    onSave = { newName, newDesc, newCover ->
                        val updated = playlists.map { pl ->
                            if (pl.id == targetPl.id) pl.copy(name = newName, description = newDesc, coverUri = newCover) else pl
                        }
                        playlists = updated
                        StorageHelper.savePlaylists(prefs, updated)
                        if (openedPlaylist?.id == targetPl.id) {
                            openedPlaylist = targetPl.copy(name = newName, description = newDesc, coverUri = newCover)
                        }
                        playlistToEdit = null
                        Toast.makeText(context, "Плейлист обновлён!", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            AnimatedVisibility(
                visible = playlistTrackPickerTarget != null,
                enter = fadeIn(tween(220)) + slideInVertically(initialOffsetY = { it / 3 }, animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy)),
                exit = fadeOut(tween(170)) + slideOutVertically(targetOffsetY = { it / 3 })
            ) {
                playlistTrackPickerTarget?.let { target ->
                    PlaylistTrackPickerSheet(
                        playlist = playlists.find { it.id == target.id } ?: target,
                        allTracks = allMergedTracks,
                        currentTracks = resolvePlaylistTracks(playlists.find { it.name == target.name } ?: target, allMergedTracks),
                        cardShape = cardShape, expressiveShape = expressiveShape, primaryColor = primaryColor,
                        textColor = textColor, surfaceColor = surfaceColor,
                        onDismiss = { playlistTrackPickerTarget = null },
                        onToggleTrack = { track ->
                            val updated = playlists.map { pl ->
                                if (pl.id != target.id) pl else {
                                    val exists = pl.trackIds.contains(track.id) || (track.filePath.isNotBlank() && pl.trackFilePaths.contains(track.filePath))
                                    val ids = if (exists) pl.trackIds - track.id else (pl.trackIds + track.id).distinct()
                                    val paths = if (exists) pl.trackFilePaths - track.filePath else if (track.filePath.isNotBlank()) (pl.trackFilePaths + track.filePath).distinct() else pl.trackFilePaths
                                    pl.copy(trackIds = ids, trackFilePaths = paths)
                                }
                            }
                            playlists = updated
                            StorageHelper.savePlaylists(prefs, updated)
                        }
                    )
                }
            }

            AnimatedVisibility(
                visible = tracksToAddToPlaylist.isNotEmpty(),
                enter = fadeIn(tween(220)) + slideInVertically(initialOffsetY = { it / 2 }, animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy)),
                exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { it / 2 })
            ) {
                AddToPlaylistSheet(
                    tracks = tracksToAddToPlaylist,
                    allTracks = allMergedTracks,
                    playlists = playlists,
                    cardShape = cardShape,
                    expressiveShape = expressiveShape,
                    primaryColor = primaryColor,
                    textColor = textColor,
                    surfaceColor = surfaceColor,
                    onDismiss = { tracksToAddToPlaylist = emptyList() },
                    onSelectPlaylist = { selectedPl ->
                        val selectedTracks = tracksToAddToPlaylist
                        val alreadyContainsAll = selectedTracks.isNotEmpty() && selectedTracks.all { track ->
                            selectedPl.trackIds.contains(track.id) || (track.filePath.isNotBlank() && selectedPl.trackFilePaths.contains(track.filePath))
                        }
                        val newIds = selectedTracks.map { it.id }
                        val newPaths = selectedTracks.mapNotNull { it.filePath.takeIf { p -> p.isNotBlank() } }
                        val updatedList = playlists.map { pl ->
                            if (pl.id != selectedPl.id) pl else if (alreadyContainsAll) {
                                pl.copy(
                                    trackIds = pl.trackIds.filterNot { it in newIds },
                                    trackFilePaths = pl.trackFilePaths.filterNot { it in newPaths }
                                )
                            } else {
                                pl.copy(
                                    trackIds = (pl.trackIds + newIds).distinct(),
                                    trackFilePaths = (pl.trackFilePaths + newPaths).distinct()
                                )
                            }
                        }
                        playlists = updatedList
                        StorageHelper.savePlaylists(prefs, updatedList)
                        Toast.makeText(
                            context,
                            if (alreadyContainsAll) "Удалено из «${selectedPl.name}»" else "Добавлено в «${selectedPl.name}»!",
                            Toast.LENGTH_SHORT
                        ).show()
                        tracksToAddToPlaylist = emptyList()
                    },
                    onCreateNewPlaylistClick = {
                        pendingPlaylistCoverUri = null
                        showCreateStep2Dialog = true
                    }
                )
            }

            if (showCreateStep2Dialog) {
                CreatePlaylistDetailsDialog(cardShape, expressiveShape, primaryColor, textColor, surfaceColor, themeConfig.visualStyle, pendingPlaylistCoverUri, { coverPickerLauncher.launch(arrayOf("image/*")) }, { showCreateStep2Dialog = false }, { name, desc, coverUri ->
                    if (name.isNotBlank()) {
                        val initIds = tracksToAddToPlaylist.map { it.id }
                        val initPaths = tracksToAddToPlaylist.mapNotNull { it.filePath.takeIf { p -> p.isNotBlank() } }
                        val newPl = PlaylistItem(name.trim(), coverUri, initIds, desc.trim(), initPaths)
                        val updated = playlists + newPl
                        playlists = updated
                        StorageHelper.savePlaylists(prefs, updated)
                        if (initIds.isNotEmpty()) {
                            Toast.makeText(context, "Плейлист «${name.trim()}» создан, треки добавлены!", Toast.LENGTH_SHORT).show()
                        }
                        tracksToAddToPlaylist = emptyList()
                    }
                    showCreateStep2Dialog = false
                })
            }

            pendingImportedTheme?.let { imported ->
                AlertDialog(
                    onDismissRequest = { pendingImportedTheme = null },
                    title = { Text("Предпросмотр темы") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(imported.themeName, fontWeight = FontWeight.SemiBold)
                            Text(imported.visualStyle.title, color = MaterialTheme.colorScheme.primary)
                            Text(
                                when (imported.visualStyle) {
                                    LompeedVisualStyle.EXPRESSIVE -> "Material 3 Expressive с расширяющейся навигацией"
                                    LompeedVisualStyle.APPLE -> "Apple Music: крупные обложки, тёплый динамический фон и лаконичное управление"
                                    LompeedVisualStyle.MINIMALISM -> "Минималистичный интерфейс"
                                    LompeedVisualStyle.IOS_15 -> "Классический стиль iOS 15"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf(imported.primaryHex, imported.secondaryHex, imported.bgHex).forEach { colorHex ->
                                    Box(
                                        Modifier.size(30.dp)
                                            .clip(CircleShape)
                                            .background(Color(colorHex))
                                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    )
                                }
                                Text("Палитра", style = MaterialTheme.typography.labelMedium)
                            }
                            Text(
                                "Тема будет применена ко всему интерфейсу. Настройки воспроизведения не изменятся.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val normalizedImported = if (imported.visualStyle == LompeedVisualStyle.EXPRESSIVE) {
                                imported.also { rememberedExpressiveMotionScale = it.motionScale }
                            } else {
                                imported.copy(motionScale = 0f)
                            }
                            themeConfig = normalizedImported
                            StorageHelper.saveTheme(prefs, normalizedImported)
                            pendingImportedTheme = null
                            Toast.makeText(context, "Тема применена!", Toast.LENGTH_SHORT).show()
                        }) { Text("Применить") }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingImportedTheme = null }) { Text("Отмена") }
                    }
                )
            }

            if (showOnboarding) {
                AimpStyleOnboardingOverlay(
                    selectedProvider = selectedProviderInUi,
                    cardShape = cardShape,
                    expressiveShape = expressiveShape,
                    primaryColor = primaryColor,
                    bgColor = bgColor,
                    textColor = textColor,
                    surfaceColor = surfaceColor,
                    onSelectProvider = { chosen ->
                        selectedProviderInUi = chosen
                        StorageHelper.saveStreamingProvider(prefs, chosen)
                    },
                    onFinishOnboarding = {
                        StorageHelper.setOnboardingCompleted(prefs, true)
                        showOnboarding = false
                        if (selectedProviderInUi != activeStreamingProvider) {
                            onRestartApp()
                        }
                    }
                )
            }
        }
    }
    }
}
