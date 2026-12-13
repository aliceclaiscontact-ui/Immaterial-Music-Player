package com.clais.imma3.playback

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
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

object PlayerBridge {
    var currentTitle: String = "MMP"
    var currentArtist: String = "Готов к воспроизведению"
    var currentLyricsText: String = "Текст песни появится здесь"
    var motionBlurEnabled: Boolean = true
    var currentBitmap: Bitmap? = null
    var isPlaying: Boolean = false
    var currentPositionMs: Long = 0L
    @Volatile var seekRequestedAtMs: Long = 0L
    var durationMs: Long = 0L
    var isShuffleEnabled: Boolean = false
    var repeatModeOrdinal: Int = 0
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
                views.setTextViewText(R.id.widget_title, "${PlayerBridge.currentArtist} — ${PlayerBridge.currentTitle}")
                val density = context.resources.displayMetrics.density
                val lyricWidthPx = (210f * density).toInt().coerceAtLeast(160)
                val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    textSize = 17f * density
                    typeface = Typeface.create("sans-serif", Typeface.BOLD)
                    if (PlayerBridge.motionBlurEnabled) {
                        setShadowLayer(8f * density, 0f, 0f, android.graphics.Color.argb(145, 103, 80, 164))
                    }
                }
                val lyricText = PlayerBridge.currentLyricsText.ifBlank { "Текст песни появится здесь" }
                val lyricLayout = StaticLayout.Builder.obtain(
                    lyricText, 0, lyricText.length, lyricPaint, lyricWidthPx
                ).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setMaxLines(3)
                    .setEllipsize(android.text.TextUtils.TruncateAt.END)
                    .build()
                val lyricBitmap = Bitmap.createBitmap(
                    lyricWidthPx, (lyricLayout.height + 12f * density).toInt().coerceAtLeast(48),
                    Bitmap.Config.ARGB_8888
                )
                Canvas(lyricBitmap).apply {
                    save()
                    translate(0f, 6f * density)
                    lyricLayout.draw(this)
                    restore()
                }
                views.setImageViewBitmap(R.id.widget_lyrics, lyricBitmap)

                val bmp = PlayerBridge.currentBitmap?.takeIf { !it.isRecycled }
                if (bmp != null) {
                    views.setImageViewBitmap(R.id.widget_cover, bmp)
                } else {
                    views.setImageViewResource(R.id.widget_cover, R.drawable.ic_widget_cover_placeholder)
                }

                val playIcon = if (PlayerBridge.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
                views.setImageViewResource(R.id.widget_play_pause, playIcon)

                val openAppIntent = PendingIntent.getActivity(
                    context, 10, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val prevPending = PendingIntent.getService(
                    context, 11, Intent(context, MediaPlaybackService::class.java).setAction("ACTION_PREV"),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val togglePending = PendingIntent.getService(
                    context, 12, Intent(context, MediaPlaybackService::class.java).setAction("ACTION_TOGGLE"),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val nextPending = PendingIntent.getService(
                    context, 13, Intent(context, MediaPlaybackService::class.java).setAction("ACTION_NEXT"),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )

                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
                views.setOnClickPendingIntent(R.id.widget_prev, prevPending)
                views.setOnClickPendingIntent(R.id.widget_play_pause, togglePending)
                views.setOnClickPendingIntent(R.id.widget_next, nextPending)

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

    override fun onCreate() {
        super.onCreate()
        PlaybackDiagnostics.initialize(applicationContext)
        PlaybackDiagnostics.log("service-created android=${android.os.Build.VERSION.RELEASE} sdk=${android.os.Build.VERSION.SDK_INT}")

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(com.clais.imma3.data.remote.YouTubeMusicClient.STREAM_USER_AGENT)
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
        mediaSession = MediaSession.Builder(this, player)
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
                            sendAppCommand(ACTION_REQUEST_NEXT)
                            return SessionResult.RESULT_ERROR_NOT_SUPPORTED
                        }
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                            sendAppCommand(ACTION_REQUEST_PREVIOUS)
                            return SessionResult.RESULT_ERROR_NOT_SUPPORTED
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
            override fun onIsPlayingChanged(isPlaying: Boolean) = updateWidgetState()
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

    private fun sendAppCommand(action: String) {
        sendBroadcast(Intent(action).setPackage(packageName))
    }

    private fun updateWidgetState() {
        if (!::player.isInitialized) return
        val metadata = player.mediaMetadata
        metadata.title?.toString()?.takeIf { it.isNotBlank() }?.let { PlayerBridge.currentTitle = it }
        metadata.artist?.toString()?.takeIf { it.isNotBlank() }?.let { PlayerBridge.currentArtist = it }
        PlayerBridge.isPlaying = player.isPlaying
        PlayerBridge.currentPositionMs = player.currentPosition.coerceAtLeast(0L)
        PlayerBridge.durationMs = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
        PlayerBridge.isShuffleEnabled = player.shuffleModeEnabled
        PlayerBridge.repeatModeOrdinal = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> 1
            Player.REPEAT_MODE_ONE -> 2
            else -> 0
        }
        MMPWidgetProvider.updateAllWidgets(this)
    }

    override fun onDestroy() {
        PlaybackDiagnostics.log("service-destroyed finalPosition=${if (::player.isInitialized) player.currentPosition else -1}ms")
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

        const val ACTION_REQUEST_NEXT = "com.clais.imma3.ACTION_REQUEST_NEXT"
        const val ACTION_REQUEST_PREVIOUS = "com.clais.imma3.ACTION_REQUEST_PREVIOUS"
        const val ACTION_REQUEST_SHUFFLE = "com.clais.imma3.ACTION_REQUEST_SHUFFLE"
        const val ACTION_REQUEST_REPEAT = "com.clais.imma3.ACTION_REQUEST_REPEAT"
    }
}
