package com.clais.imma3.data.remote

import android.os.SystemClock
import android.util.Log
import com.clais.imma3.domain.normalizeYouTubeArtworkUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

internal object NewPipeExtractorClient {
    private const val TAG = "NewPipeExtractorClient"
    private val streamCache = ConcurrentHashMap<String, Pair<Long, String>>()
    @Volatile private var initialized = false

    private val downloader = object : Downloader() {
        override fun execute(request: Request): Response {
            val connection = (URL(request.url()).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                requestMethod = request.httpMethod()
                connectTimeout = 12_000
                readTimeout = 18_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
                request.headers().forEach { (name, values) -> values.forEach { addRequestProperty(name, it) } }
                request.dataToSend()?.let { body ->
                    doOutput = true
                    outputStream.use { it.write(body) }
                }
            }
            val status = connection.responseCode
            val bodyStream = if (status >= 400) connection.errorStream else connection.inputStream
            val body = bodyStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val headers = LinkedHashMap<String, List<String>>()
            connection.headerFields.forEach { (name, values) ->
                if (name != null && values != null) headers[name] = values
            }
            val response = Response(status, connection.responseMessage ?: "", headers, body, connection.url.toString())
            connection.disconnect()
            return response
        }
    }

    @Synchronized
    private fun ensureInitialized() {
        if (!initialized) {
            NewPipe.init(downloader)
            initialized = true
        }
    }

    private fun safeUrlForLog(value: String?): String {
        if (value.isNullOrBlank()) return "<none>"
        val queryIndex = value.indexOf('?')
        return if (queryIndex >= 0) value.substring(0, queryIndex) + "?<redacted>" else value
    }

    suspend fun searchSoundCloud(query: String, limit: Int): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        val startedAt = SystemClock.elapsedRealtime()
        Log.d(TAG, "searchSoundCloud started; query=${query.take(120)}, limit=$limit")
        try {
            ensureInitialized()
            val service = ServiceList.SoundCloud
            val handler = service.searchQHFactory.fromQuery(query, listOf("tracks"), "")
            val tracks = SearchInfo.getInfo(service, handler).relatedItems
                .filterIsInstance<StreamInfoItem>()
                .take(limit.coerceIn(1, 50))
                .mapNotNull { item ->
                    val url = item.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val rawId = url.hashCode().toLong()
                    SoundCloudTrack(
                        id = if (rawId == 0L) 1L else kotlin.math.abs(rawId),
                        title = item.name ?: "Без названия",
                        artist = item.uploaderName?.takeIf { it.isNotBlank() } ?: "SoundCloud",
                        artworkUrl = normalizeYouTubeArtworkUrl(item.thumbnails.lastOrNull()?.url),
                        durationMs = item.duration.coerceAtLeast(0L) * 1000L,
                        streamProgressiveUrl = url
                    )
                }
            Log.i(
                TAG,
                "searchSoundCloud completed in ${SystemClock.elapsedRealtime() - startedAt}ms; " +
                    "results=${tracks.size}, query=${query.take(120)}"
            )
            tracks
        } catch (error: Exception) {
            Log.e(
                TAG,
                "searchSoundCloud failed in ${SystemClock.elapsedRealtime() - startedAt}ms; " +
                    "query=${query.take(120)}, exception=${error.javaClass.name}, message=${error.message}",
                error
            )
            emptyList()
        }
    }

    suspend fun searchYouTubeMusic(query: String, limit: Int): List<YtMusicTrack> = withContext(Dispatchers.IO) {
        try {
            ensureInitialized()
            val service = ServiceList.YouTube
            val handler = service.searchQHFactory.fromQuery(query, listOf("music_songs"), "")
            SearchInfo.getInfo(service, handler).relatedItems
                .filterIsInstance<StreamInfoItem>()
                .take(limit.coerceIn(1, 50))
                .mapNotNull { item ->
                    val url = item.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val videoId = android.net.Uri.parse(url).getQueryParameter("v")
                        ?: url.substringAfterLast('/').substringBefore('?')
                    if (videoId.isBlank()) return@mapNotNull null
                    YtMusicTrack(
                        videoId = videoId,
                        title = item.name ?: "Без названия",
                        artist = item.uploaderName?.takeIf { it.isNotBlank() } ?: "YouTube Music",
                        artworkUrl = item.thumbnails.lastOrNull()?.url,
                        durationMs = item.duration.coerceAtLeast(0L) * 1000L
                    )
                }
        } catch (_: Exception) { emptyList() }
    }

    suspend fun resolveAudioUrl(pageUrl: String, forceRefresh: Boolean = false): String? = withContext(Dispatchers.IO) {
        val startedAt = SystemClock.elapsedRealtime()
        val loggedPageUrl = safeUrlForLog(pageUrl)
        if (!forceRefresh) {
            streamCache[pageUrl]?.let { cached ->
                if (System.currentTimeMillis() - cached.first < 10 * 60 * 1000L) {
                    Log.d(TAG, "resolveAudioUrl cache hit in ${SystemClock.elapsedRealtime() - startedAt}ms; page=$loggedPageUrl")
                    return@withContext cached.second
                }
            }
        }

        Log.d(TAG, "resolveAudioUrl started; forceRefresh=$forceRefresh, page=$loggedPageUrl")
        try {
            ensureInitialized()
            val info = StreamInfo.getInfo(pageUrl)
            val streams = info.audioStreams
            val streamDiagnostics = streams.mapIndexed { index, stream ->
                "stream[$index]{id=${stream.id}, format=${stream.format?.name ?: "unknown"}, " +
                    "delivery=${stream.deliveryMethod}, isUrl=${stream.isUrl}, " +
                    "bitrate=${stream.averageBitrate}, manifest=${safeUrlForLog(stream.manifestUrl)}, " +
                    "content=${safeUrlForLog(stream.content)}}"
            }
            Log.i(
                TAG,
                "resolveAudioUrl extracted in ${SystemClock.elapsedRealtime() - startedAt}ms; " +
                    "page=$loggedPageUrl, audioStreams=${streams.size}, " +
                    "hlsUrl=${safeUrlForLog(info.hlsUrl)}, streams=${streamDiagnostics.joinToString()}"
            )

            val selected: AudioStream? = streams
                .filter { it.isUrl && it.content.isNotBlank() }
                .maxByOrNull { it.averageBitrate }
                ?: streams.firstOrNull { it.content.isNotBlank() }

            if (selected == null) {
                Log.w(
                    TAG,
                    "resolveAudioUrl found no usable audio stream; page=$loggedPageUrl, " +
                        "audioStreams=${streams.size}, hlsAvailable=${!info.hlsUrl.isNullOrBlank()}, " +
                        "hlsUrl=${safeUrlForLog(info.hlsUrl)}"
                )
                null
            } else {
                selected.content.also {
                    streamCache[pageUrl] = System.currentTimeMillis() to it
                    Log.i(
                        TAG,
                        "resolveAudioUrl selected stream in ${SystemClock.elapsedRealtime() - startedAt}ms; " +
                            "page=$loggedPageUrl, format=${selected.format?.name ?: "unknown"}, " +
                            "delivery=${selected.deliveryMethod}, bitrate=${selected.averageBitrate}, " +
                            "content=${safeUrlForLog(selected.content)}"
                    )
                }
            }
        } catch (error: Exception) {
            Log.e(
                TAG,
                "resolveAudioUrl failed in ${SystemClock.elapsedRealtime() - startedAt}ms; " +
                    "page=$loggedPageUrl, exception=${error.javaClass.name}, message=${error.message}",
                error
            )
            null
        }
    }

    fun clearCache() = streamCache.clear()
}
