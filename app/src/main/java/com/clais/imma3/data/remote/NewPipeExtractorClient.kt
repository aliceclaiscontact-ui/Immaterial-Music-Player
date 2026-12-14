package com.clais.imma3.data.remote

import android.os.SystemClock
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
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal data class DownloadAudioStream(
    val url: String,
    val extension: String,
    val mimeType: String,
    val bitrateKbps: Int
)

internal object NewPipeExtractorClient {
    private val streamCache = ConcurrentHashMap<String, Pair<Long, String>>()
    @Volatile private var initialized = false

    private val downloader = object : Downloader() {
        override fun execute(request: Request): Response {
            val connection = (URL(request.url()).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                requestMethod = request.httpMethod()
                connectTimeout = 12_000
                readTimeout = 18_000
                request.headers().forEach { (name, values) -> values.forEach { addRequestProperty(name, it) } }
                // Override extractor defaults last so the signed stream is fetched with
                // exactly the same UA and language headers as the Media3 player.
                setRequestProperty("User-Agent", YouTubeMusicClient.STREAM_USER_AGENT)
                setRequestProperty("Accept-Language", YouTubeMusicClient.STREAM_ACCEPT_LANGUAGE)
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
        SoundCloudDiagnostics.debug("searchSoundCloud started; query=${query.take(120)}, limit=$limit")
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
            SoundCloudDiagnostics.info(
                "searchSoundCloud completed in ${SystemClock.elapsedRealtime() - startedAt}ms; " +
                    "results=${tracks.size}, query=${query.take(120)}"
            )
            tracks
        } catch (error: Exception) {
            SoundCloudDiagnostics.error(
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

    suspend fun resolveAudioForDownload(pageUrl: String): DownloadAudioStream? = withContext(Dispatchers.IO) {
        try {
            ensureInitialized()
            val info = StreamInfo.getInfo(pageUrl)
            val usable = info.audioStreams.filter { it.isUrl && it.content.isNotBlank() }
            val selected = usable
                .filter { it.format?.name?.contains("m4a", ignoreCase = true) == true }
                .maxByOrNull { it.averageBitrate }
                ?: usable.maxByOrNull { it.averageBitrate }
                ?: return@withContext null
            val formatName = selected.format?.name.orEmpty().lowercase(Locale.ROOT)
            val details = when {
                formatName.contains("m4a") || formatName.contains("mp4") -> Pair("m4a", "audio/mp4")
                formatName.contains("webm") -> Pair("webm", "audio/webm")
                formatName.contains("opus") -> Pair("opus", "audio/ogg")
                formatName.contains("mp3") -> Pair("mp3", "audio/mpeg")
                else -> Pair("m4a", "audio/mp4")
            }
            val resolved = DownloadAudioStream(selected.content, details.first, details.second, selected.averageBitrate.coerceAtLeast(0))
            SoundCloudDiagnostics.info(
                "download stream selected; format=" + (selected.format?.name ?: "unknown") +
                    ", bitrate=" + selected.averageBitrate + ", extension=" + details.first +
                    ", delivery=" + selected.deliveryMethod
            )
            resolved
        } catch (error: Exception) {
            SoundCloudDiagnostics.error("download stream extraction failed: " + error.javaClass.simpleName + ": " + error.message, error)
            null
        }
    }

    suspend fun resolveAudioUrl(pageUrl: String, forceRefresh: Boolean = false, streamPreference: String = "best"): String? = withContext(Dispatchers.IO) {
        val startedAt = SystemClock.elapsedRealtime()
        val loggedPageUrl = safeUrlForLog(pageUrl)
        val cacheKey = "$pageUrl|$streamPreference"
        if (!forceRefresh) {
            streamCache[cacheKey]?.let { cached ->
                if (System.currentTimeMillis() - cached.first < 10 * 60 * 1000L) {
                    SoundCloudDiagnostics.debug("resolveAudioUrl cache hit in ${SystemClock.elapsedRealtime() - startedAt}ms; page=$loggedPageUrl")
                    return@withContext cached.second
                }
            }
        }

        SoundCloudDiagnostics.debug("resolveAudioUrl started; forceRefresh=$forceRefresh, page=$loggedPageUrl")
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
            SoundCloudDiagnostics.info(
                "resolveAudioUrl extracted in ${SystemClock.elapsedRealtime() - startedAt}ms; " +
                    "page=$loggedPageUrl, audioStreams=${streams.size}, " +
                    "hlsUrl=${safeUrlForLog(info.hlsUrl)}, streams=${streamDiagnostics.joinToString()}"
            )

            val usableStreams = streams.filter { it.isUrl && it.content.isNotBlank() }
            val selected: AudioStream? = when (streamPreference.lowercase()) {
                "m4a" -> usableStreams.filter {
                    val name = it.format?.name.orEmpty()
                    name.contains("m4a", true) || name.contains("mp4", true)
                }.maxByOrNull { it.averageBitrate }
                "hls" -> null
                else -> usableStreams.maxByOrNull { it.averageBitrate }
            } ?: if (streamPreference == "best") usableStreams.firstOrNull() else null

            val selectedUrl = if (streamPreference == "hls") {
                info.hlsUrl?.takeIf { it.isNotBlank() }
                    ?: usableStreams.filter {
                        val name = it.format?.name.orEmpty()
                        name.contains("m4a", true) || name.contains("mp4", true)
                    }.maxByOrNull { it.averageBitrate }?.content
                    ?: usableStreams.maxByOrNull { it.averageBitrate }?.content
            } else if (streamPreference == "m4a") selected?.content ?: info.hlsUrl?.takeIf { it.isNotBlank() } else selected?.content
            if (selectedUrl.isNullOrBlank()) {
                SoundCloudDiagnostics.warn(
                    "resolveAudioUrl found no usable audio stream; page=$loggedPageUrl, " +
                        "audioStreams=${streams.size}, hlsAvailable=${!info.hlsUrl.isNullOrBlank()}, " +
                        "hlsUrl=${safeUrlForLog(info.hlsUrl)}"
                )
                null
            } else {
                selectedUrl.also {
                    streamCache[cacheKey] = System.currentTimeMillis() to it
                    SoundCloudDiagnostics.info(
                        "resolveAudioUrl selected stream in ${SystemClock.elapsedRealtime() - startedAt}ms; " +
                            "page=$loggedPageUrl, preference=$streamPreference, " +
                            "format=${selected?.format?.name ?: if (streamPreference == "hls") "HLS" else "unknown"}, " +
                            "delivery=${selected?.deliveryMethod ?: "HLS"}, bitrate=${selected?.averageBitrate ?: 0}, " +
                            "content=${safeUrlForLog(it)}"
                    )
                }
            }
        } catch (error: Exception) {
            SoundCloudDiagnostics.error(
                "resolveAudioUrl failed in ${SystemClock.elapsedRealtime() - startedAt}ms; " +
                    "page=$loggedPageUrl, exception=${error.javaClass.name}, message=${error.message}",
                error
            )
            null
        }
    }

    fun clearCache() = streamCache.clear()
}
