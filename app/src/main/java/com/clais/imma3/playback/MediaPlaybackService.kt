package com.clais.imma3.playback

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import java.io.IOException
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import java.io.File
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionResult
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.RemoteViews
import com.clais.imma3.MainActivity
import com.clais.imma3.R
import android.net.Uri
import com.clais.imma3.data.local.StorageHelper
import com.clais.imma3.domain.model.RepeatMode
import com.clais.imma3.domain.model.Track
import com.clais.imma3.data.remote.SoundCloudClient
import com.clais.imma3.data.remote.YouTubeMusicClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object PlayerBridge {
    @Volatile var currentTrackId: Long = Long.MIN_VALUE
    @Volatile var currentLyricsText: String = ""
    @Volatile var previousLyricsText: String = ""
    @Volatile var nextLyricsText: String = ""
    @Volatile var motionBlurEnabled: Boolean = true
    @Volatile var widgetVisiblePanel: Int = 0
    @Volatile var currentPositionMs: Long = 0L
    @Volatile var seekRequestedAtMs: Long = 0L
}

class MMPWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }

    companion object {
        fun updateAllWidgets(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, MMPWidgetProvider::class.java))
                if (ids.isEmpty()) return

                val views = RemoteViews(context.packageName, R.layout.mmp_widget)
                val targetPanel = 1 - PlayerBridge.widgetVisiblePanel
                val currentId = if (targetPanel == 0) R.id.widget_current_0 else R.id.widget_current_1
                views.setTextViewText(currentId, PlayerBridge.currentLyricsText)
                views.setDisplayedChild(R.id.widget_lyrics_flipper, targetPanel)
                PlayerBridge.widgetVisiblePanel = targetPanel
                manager.updateAppWidget(ids, views)
            } catch (error: Throwable) { android.util.Log.w("MMP", "Could not update playback widget", error); Unit }
        }
    }
}

class MediaPlaybackService : MediaSessionService() {

    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession
    private lateinit var mediaCache: SimpleCache
    private var bufferingStartedAtMs: Long = 0L
    private lateinit var playbackPreferences: SharedPreferences
    private var sessionEqualizer: Equalizer? = null
    private var sessionBassBoost: BassBoost? = null
    private var audioEffectsSessionId: Int = -1
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var detachedQueueJob: Job? = null

    private val playbackPreferencesListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != null && (key.startsWith("eq_") || key == "bass_boost_level")) {
                applyAudioEffects()
            }
        }

    private fun applyAudioEffects(sessionId: Int = if (::player.isInitialized) player.audioSessionId else 0) {
        if (sessionId <= 0 || !::playbackPreferences.isInitialized) return
        try {
            if (audioEffectsSessionId != sessionId || sessionEqualizer == null || sessionBassBoost == null) {
                runCatching { sessionEqualizer?.release() }
                runCatching { sessionBassBoost?.release() }
                sessionEqualizer = Equalizer(0, sessionId)
                sessionBassBoost = BassBoost(0, sessionId)
                audioEffectsSessionId = sessionId
            }

            val enabled = playbackPreferences.getBoolean("eq_enabled", false)
            val equalizer = sessionEqualizer
            val bassBoost = sessionBassBoost
            equalizer?.enabled = enabled
            bassBoost?.enabled = enabled

            if (enabled && equalizer != null) {
                val range = equalizer.bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                val savedBands = listOf(
                    playbackPreferences.getFloat("eq_b0", 0f),
                    playbackPreferences.getFloat("eq_b1", 0f),
                    playbackPreferences.getFloat("eq_b2", 0f),
                    playbackPreferences.getFloat("eq_b3", 0f),
                    playbackPreferences.getFloat("eq_b4", 0f)
                )
                val bandCount = minOf(equalizer.numberOfBands.toInt(), savedBands.size)
                for (band in 0 until bandCount) {
                    val milliBel = (savedBands[band] * 100f)
                        .toInt()
                        .coerceIn(minLevel, maxLevel)
                        .toShort()
                    equalizer.setBandLevel(band.toShort(), milliBel)
                }
            }

            if (bassBoost != null && bassBoost.strengthSupported) {
                val strength = if (enabled) {
                    playbackPreferences.getInt("bass_boost_level", 0) * 10
                } else 0
                bassBoost.setStrength(strength.coerceIn(0, 1000).toShort())
            }
        } catch (error: Throwable) {
            android.util.Log.w("MMP", "Could not apply audio effects to the playback session", error)
        }
    }

    override fun onCreate() {
        super.onCreate()
        playbackPreferences = getSharedPreferences("mmp_prefs_v3", Context.MODE_PRIVATE)
        playbackPreferences.registerOnSharedPreferenceChangeListener(playbackPreferencesListener)
        PlaybackDiagnostics.initialize(applicationContext)
        PlaybackDiagnostics.log("service-created android=${android.os.Build.VERSION.RELEASE} sdk=${android.os.Build.VERSION.SDK_INT}")

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(com.clais.imma3.data.remote.YouTubeMusicClient.STREAM_USER_AGENT)
            .setDefaultRequestProperties(mapOf("Accept-Language" to com.clais.imma3.data.remote.YouTubeMusicClient.STREAM_ACCEPT_LANGUAGE))
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12000)
            .setReadTimeoutMs(12000)
        mediaCache = SimpleCache(
            File(cacheDir, "media3_stream_cache"),
            LeastRecentlyUsedCacheEvictor(192L * 1024L * 1024L),
            StandaloneDatabaseProvider(this)
        )
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(mediaCache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val dataSourceFactory = DefaultDataSource.Factory(this, cacheDataSourceFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,
                60_000,
                2_500,
                5_500
            )
            .build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // ExoPlayer advertises next/previous only when its timeline already
        // contains adjacent items. This app resolves one stream at a time, so
        // expose transport commands explicitly and route them through the
        // MediaSession callback below.
        val sessionPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean =
                getAvailableCommands().contains(command)
        }

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(object : MediaSession.Callback {
                @Deprecated("Use player command customization APIs in a future migration.")
                override fun onPlayerCommandRequest(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    playerCommand: Int
                ): Int {
                    when (playerCommand) {
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                            return if (sendAppCommand(ACTION_REQUEST_NEXT)) SessionResult.RESULT_SUCCESS
                                else SessionResult.RESULT_ERROR_NOT_SUPPORTED
                        }
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                            return if (sendAppCommand(ACTION_REQUEST_PREVIOUS)) SessionResult.RESULT_SUCCESS
                                else SessionResult.RESULT_ERROR_NOT_SUPPORTED
                        }
                    }
                    return SessionResult.RESULT_SUCCESS
                }
            })
            .build()

        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onLoadStarted(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
                val uri = loadEventInfo.dataSpec.uri
                PlaybackDiagnostics.log("load-start type=${mediaLoadData.dataType} uri=${uri.scheme}://${uri.host}${uri.path} position=${eventTime.currentPlaybackPositionMs}ms requestLength=${loadEventInfo.dataSpec.length}")
            }
            override fun onLoadCompleted(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
                val uri = loadEventInfo.dataSpec.uri
                PlaybackDiagnostics.log("load-complete type=${mediaLoadData.dataType} uri=${uri.scheme}://${uri.host}${uri.path} bytes=${loadEventInfo.bytesLoaded} elapsed=${loadEventInfo.loadDurationMs}ms position=${eventTime.currentPlaybackPositionMs}ms")
            }
            override fun onLoadError(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData, error: IOException, wasCanceled: Boolean) {
                val http = generateSequence(error as Throwable?) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
                val uri = loadEventInfo.dataSpec.uri
                PlaybackDiagnostics.log("load-error type=${mediaLoadData.dataType} uri=${uri.scheme}://${uri.host}${uri.path} bytes=${loadEventInfo.bytesLoaded} elapsed=${loadEventInfo.loadDurationMs}ms canceled=$wasCanceled httpStatus=${http?.responseCode ?: "n/a"} exception=${error.javaClass.name}: ${error.message}")
            }
        })

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                applyAudioEffects(audioSessionId)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val cause = generateSequence(error as Throwable?) { it.cause }
                    .take(8)
                    .joinToString(" -> ") { causeItem ->
                        "${causeItem.javaClass.simpleName}: ${causeItem.message.orEmpty()}"
                    }
                val http = generateSequence(error as Throwable?) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
                PlaybackDiagnostics.log("player-error code=${error.errorCode} name=${error.errorCodeName} message=${error.message.orEmpty()} httpStatus=${http?.responseCode ?: "n/a"} position=${player.currentPosition}ms buffered=${player.bufferedPosition}ms duration=${player.duration} playWhenReady=${player.playWhenReady} causes=$cause")
            }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                val uri = mediaItem?.localConfiguration?.uri
                PlaybackDiagnostics.log("media-item-transition reason=$reason scheme=${uri?.scheme} host=${uri?.host} title=${player.mediaMetadata.title} artist=${player.mediaMetadata.artist}")
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    val requestedAt = PlayerBridge.seekRequestedAtMs
                    if (requestedAt > 0L) {
                        val elapsed = android.os.SystemClock.elapsedRealtime() - requestedAt
                        android.util.Log.i(
                            "PlaybackTiming",
                            "Seek completed in ${elapsed}ms; from=${oldPosition.positionMs}ms, to=${newPosition.positionMs}ms"
                        )
                        PlayerBridge.seekRequestedAtMs = 0L
                    }
                }
                updateWidgetState()
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) applyAudioEffects()
                if (playbackState == Player.STATE_ENDED && !isPlaybackUiAttached()) {
                    val repeat = playbackPreferences.getInt("saved_repeat_mode", RepeatMode.OFF.ordinal)
                        .coerceIn(RepeatMode.OFF.ordinal, RepeatMode.ONE.ordinal)
                    if (RepeatMode.entries[repeat] == RepeatMode.ONE) {
                        player.seekTo(0L)
                        player.play()
                    } else {
                        skipSavedQueueTrack(next = true)
                    }
                }
                val stateName = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "UNKNOWN($playbackState)"
                }
                PlaybackDiagnostics.log("state=$stateName playWhenReady=${player.playWhenReady} isPlaying=${player.isPlaying} position=${player.currentPosition}ms buffered=${player.bufferedPosition}ms duration=${player.duration}ms speed=${player.playbackParameters.speed}")
                when (playbackState) {
                    Player.STATE_BUFFERING -> if (bufferingStartedAtMs == 0L) bufferingStartedAtMs = android.os.SystemClock.elapsedRealtime()
                    Player.STATE_READY -> {
                        if (bufferingStartedAtMs != 0L) {
                            PlaybackDiagnostics.log("buffering-complete elapsed=${android.os.SystemClock.elapsedRealtime() - bufferingStartedAtMs}ms")
                            bufferingStartedAtMs = 0L
                        }
                    }
                    Player.STATE_IDLE, Player.STATE_ENDED -> bufferingStartedAtMs = 0L
                }
                updateWidgetState()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                PlaybackDiagnostics.log("is-playing=$isPlaying playWhenReady=${player.playWhenReady} state=${player.playbackState} position=${player.currentPosition}ms buffered=${player.bufferedPosition}ms duration=${player.duration}ms")
                updateWidgetState()
            }
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = updateWidgetState()
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = updateWidgetState()
            override fun onRepeatModeChanged(repeatMode: Int) = updateWidgetState()
        })
        updateWidgetState()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        PlaybackDiagnostics.log("service-command action=${intent?.action ?: "null"}")
        if (intent == null) {
            // Never recreate a blank, stale playback notification after a sticky restart.
            stopSelf(startId)
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_TOGGLE -> {
                if (player.isPlaying || player.playWhenReady) player.pause() else player.play()
            }
            ACTION_NEXT -> sendAppCommand(ACTION_REQUEST_NEXT)
            ACTION_PREVIOUS -> sendAppCommand(ACTION_REQUEST_PREVIOUS)
            ACTION_SHUFFLE -> sendAppCommand(ACTION_REQUEST_SHUFFLE)
            ACTION_REPEAT -> sendAppCommand(ACTION_REQUEST_REPEAT)
            ACTION_UPDATE -> updateWidgetState()
        }
        updateWidgetState()
        return super.onStartCommand(intent, flags, startId)
    }

    private fun isPlaybackUiAttached(): Boolean =
        ::playbackPreferences.isInitialized &&
            playbackPreferences.getInt(PREF_PLAYBACK_UI_PID, -1) == android.os.Process.myPid()

    private fun sendAppCommand(action: String): Boolean {
        if (isPlaybackUiAttached()) {
            sendBroadcast(Intent(action).setPackage(packageName))
            return true
        }

        return when (action) {
            ACTION_REQUEST_NEXT -> {
                skipSavedQueueTrack(next = true)
                true
            }
            ACTION_REQUEST_PREVIOUS -> {
                skipSavedQueueTrack(next = false)
                true
            }
            ACTION_REQUEST_SHUFFLE -> {
                toggleSavedQueueShuffle()
                true
            }
            ACTION_REQUEST_REPEAT -> {
                cycleSavedRepeatMode()
                true
            }
            else -> false
        }
    }

    private fun toggleSavedQueueShuffle() {
        val enabled = !playbackPreferences.getBoolean("saved_shuffle_enabled", false)
        val queue = StorageHelper.loadLastQueue(this@MediaPlaybackService, playbackPreferences)
        val current = StorageHelper.loadLastPlayedState(playbackPreferences)?.first
        if (enabled) {
            if (queue.isNotEmpty()) StorageHelper.saveUnshuffledQueue(this@MediaPlaybackService, playbackPreferences, queue)
            if (queue.size > 1) {
                val shuffled = if (current != null && queue.any { it.id == current.id }) {
                    listOf(current) + queue.filter { it.id != current.id }.shuffled()
                } else queue.shuffled()
                StorageHelper.saveLastQueue(this@MediaPlaybackService, playbackPreferences, shuffled)
            }
        } else {
            val original = StorageHelper.loadUnshuffledQueue(this@MediaPlaybackService, playbackPreferences)
            if (original.isNotEmpty()) StorageHelper.saveLastQueue(this@MediaPlaybackService, playbackPreferences, original)
            StorageHelper.clearUnshuffledQueue(this@MediaPlaybackService, playbackPreferences)
        }
        playbackPreferences.edit().putBoolean("saved_shuffle_enabled", enabled).apply()
    }

    private fun cycleSavedRepeatMode() {
        val current = playbackPreferences.getInt("saved_repeat_mode", RepeatMode.OFF.ordinal)
            .coerceIn(RepeatMode.OFF.ordinal, RepeatMode.ONE.ordinal)
        playbackPreferences.edit()
            .putInt("saved_repeat_mode", (current + 1) % RepeatMode.entries.size)
            .apply()
    }

    private fun skipSavedQueueTrack(next: Boolean) {
        if (!::player.isInitialized || !::playbackPreferences.isInitialized) return

        if (!next && player.currentMediaItem != null && player.currentPosition > 4_000L) {
            player.seekTo(0L)
            player.play()
            StorageHelper.loadLastPlayedState(playbackPreferences)?.first?.let {
                StorageHelper.saveLastPlayedState(playbackPreferences, it, 0L)
            }
            PlayerBridge.currentPositionMs = 0L
            return
        }

        val queue = StorageHelper.loadLastQueue(this@MediaPlaybackService, playbackPreferences)
        if (queue.isEmpty()) return
        val current = StorageHelper.loadLastPlayedState(playbackPreferences)?.first
            ?: return
        val index = queue.indexOfFirst { it.id == current.id }
        if (index < 0) return

        val repeatOrdinal = playbackPreferences.getInt("saved_repeat_mode", RepeatMode.OFF.ordinal)
            .coerceIn(RepeatMode.OFF.ordinal, RepeatMode.ONE.ordinal)
        val repeatMode = RepeatMode.entries.getOrElse(repeatOrdinal) { RepeatMode.OFF }
        val targetIndex = if (next) {
            when {
                index + 1 < queue.size -> index + 1
                repeatMode == RepeatMode.ALL -> 0
                else -> -1
            }
        } else {
            when {
                index > 0 -> index - 1
                repeatMode == RepeatMode.ALL -> queue.lastIndex
                else -> -1
            }
        }
        val target = queue.getOrNull(targetIndex) ?: return

        detachedQueueJob?.cancel()
        detachedQueueJob = serviceScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) { resolveSavedTrackUri(target) }
                    ?: return@launch
                val metadata = MediaMetadata.Builder()
                    .setTitle(target.title)
                    .setArtist(target.artist)
                    .setAlbumTitle(target.album)
                    .apply {
                        target.customCoverUri?.takeIf { it.isNotBlank() }?.let {
                            setArtworkUri(Uri.parse(it))
                        }
                    }
                    .build()
                val item = MediaItem.Builder()
                    .setMediaId(target.id.toString())
                    .setUri(uri)
                    .setMediaMetadata(metadata)
                    .build()

                player.setMediaItem(item, 0L)
                player.prepare()
                player.play()
                StorageHelper.saveLastPlayedState(playbackPreferences, target, 0L)
                PlayerBridge.currentTrackId = target.id
                PlayerBridge.currentLyricsText = ""
                PlayerBridge.currentPositionMs = 0L
                PlayerBridge.seekRequestedAtMs = 0L
                MMPWidgetProvider.updateAllWidgets(this@MediaPlaybackService)
            } catch (error: Throwable) {
                PlaybackDiagnostics.log("detached-queue-skip failed next=$next type=${error.javaClass.simpleName} message=${error.message}")
            }
        }
    }

    private suspend fun resolveSavedTrackUri(track: Track): Uri? {
        val raw = track.filePath.ifBlank { track.uri.toString() }
        return when {
            raw.startsWith("ytm://") -> {
                val videoId = raw.removePrefix("ytm://").substringBefore('?').substringBefore('/')
                YouTubeMusicClient.resolveAudioStreamUrl(
                    videoId,
                    fallbackArtist = track.artist,
                    fallbackTitle = track.title
                )?.let(Uri::parse)
            }
            raw.contains("soundcloud.com/") -> {
                SoundCloudClient.resolveStreamUrl(raw, forceRefresh = true)?.let(Uri::parse)
            }
            else -> track.uri
        }
    }

    private fun updateWidgetState() {
        // Lyrics are forwarded by the UI only when the active line changes.
        // Avoid rebuilding RemoteViews during player state/buffering callbacks.
        if (!::player.isInitialized) return
    }

    override fun onDestroy() {
        PlaybackDiagnostics.log("service-destroyed finalPosition=${if (::player.isInitialized) player.currentPosition else -1}ms")
        if (::playbackPreferences.isInitialized) {
            playbackPreferences.unregisterOnSharedPreferenceChangeListener(playbackPreferencesListener)
        }
        runCatching { sessionEqualizer?.release() }
        runCatching { sessionBassBoost?.release() }
        sessionEqualizer = null
        sessionBassBoost = null
        detachedQueueJob?.cancel()
        serviceScope.cancel()
        if (::mediaSession.isInitialized) mediaSession.release()
        if (::player.isInitialized) player.release()
        if (::mediaCache.isInitialized) mediaCache.release()
        super.onDestroy()
    }

    companion object {
        const val ACTION_TOGGLE = "ACTION_TOGGLE"
        const val ACTION_NEXT = "ACTION_NEXT"
        const val ACTION_PREVIOUS = "ACTION_PREV"
        const val ACTION_SHUFFLE = "ACTION_SHUFFLE"
        const val ACTION_REPEAT = "ACTION_REPEAT"
        const val ACTION_UPDATE = "ACTION_UPDATE"
        const val PREF_PLAYBACK_UI_PID = "playback_ui_pid"

        const val ACTION_REQUEST_NEXT = "com.clais.imma3.ACTION_REQUEST_NEXT"
        const val ACTION_REQUEST_PREVIOUS = "com.clais.imma3.ACTION_REQUEST_PREVIOUS"
        const val ACTION_REQUEST_SHUFFLE = "com.clais.imma3.ACTION_REQUEST_SHUFFLE"
        const val ACTION_REQUEST_REPEAT = "com.clais.imma3.ACTION_REQUEST_REPEAT"
    }
}
