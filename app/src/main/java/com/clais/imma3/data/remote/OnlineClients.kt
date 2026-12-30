package com.clais.imma3.data.remote

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import com.clais.imma3.domain.*
import com.clais.imma3.domain.model.*
import com.clais.imma3.playback.PlaybackDiagnostics
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds a filesystem-safe component without discarding non-Latin writing systems.
 * Keep letters and digits from every Unicode script; replace path separators,
 * control characters, and unsupported punctuation rather than stripping whole words.
 */
internal fun safeMediaFileComponent(value: String, maxLength: Int, fallback: String): String {
    val cleaned = buildString(value.length) {
        value.trim().forEach { character ->
            when {
                character.isLetterOrDigit() -> append(character)
                character.isWhitespace() -> append(' ')
                character in " _-().&'[]," -> append(character)
                else -> append(' ')
            }
        }
    }.replace(Regex("""\s+"""), " ")
        .trim()
        .trim('.', ' ')
        .take(maxLength.coerceAtLeast(1))
        .trim()
        .trim('.', ' ')

    return cleaned.ifBlank { fallback }
}

/** Stable short suffix prevents distinct tracks with identical visible metadata overwriting each other. */
internal fun stableMediaFileSuffix(identity: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
    val hex = "0123456789abcdef"
    return digest.take(4).joinToString("") { byte ->
        val value = byte.toInt() and 0xff
        "${hex[value ushr 4]}${hex[value and 0x0f]}"
    }
}
data class SoundCloudTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val durationMs: Long,
    val streamProgressiveUrl: String?
)

data class SoundCloudPlaylist(
    val id: Long,
    val title: String,
    val author: String,
    val artworkUrl: String?,
    val trackCount: Int,
    val tracks: List<SoundCloudTrack>
)

object SoundCloudClient {
    private var cachedClientId: String? = null
    private var lastClientIdTimeMs: Long = 0L
    private val resolvedUrlCache = ConcurrentHashMap<String, Pair<Long, String>>()

    fun clearCache() {
        NewPipeExtractorClient.clearCache()
        resolvedUrlCache.clear()
        cachedClientId = null
        lastClientIdTimeMs = 0L
    }

    private fun httpGet(urlStr: String, timeoutMs: Int = 4500): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/133.0.0.0 Safari/537.36")
            setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            throw IllegalStateException("SC_HTTP_$code")
        }
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    private fun invalidateClientId(reason: String) {
        cachedClientId = null
        lastClientIdTimeMs = 0L
        SoundCloudDiagnostics.warn("client-id cache cleared; reason=$reason")
    }

    private fun httpStatusFrom(error: Throwable): Int? =
        Regex("""SC_HTTP_(\d{3})""").find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()

    private suspend fun clientIdGet(urlForId: (String) -> String, timeoutMs: Int): String {
        var id = getClientId()
        return try {
            httpGet(urlForId(id), timeoutMs)
        } catch (error: Throwable) {
            val status = httpStatusFrom(error)
            if (status != 401 && status != 403) throw error
            invalidateClientId("http-$status")
            id = getClientId(forceRefresh = true)
            httpGet(urlForId(id), timeoutMs)
        }
    }

    suspend fun getClientId(forceRefresh: Boolean = false): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cachedClientId?.let {
                if (now - lastClientIdTimeMs < 7200_000L) {
                    SoundCloudDiagnostics.debug("client-id source=memory-cache")
                    return@withContext it
                }
            }
        }
        val mainHtml = httpGet("https://soundcloud.com", timeoutMs = 7000)
        val scriptRegex = Regex("""(?:src|href)=["\x27](https?://a-v2\.sndcdn\.com/assets/[^"\x27]+\.js)["\x27]""")
        val scripts = scriptRegex.findAll(mainHtml).map { it.groupValues[1] }.distinct().toList().asReversed()
        val idRegex = Regex("""client_id\s*[:=]\s*["\x27]([a-zA-Z0-9]{32})["\x27]""")
        var lastFailure: Throwable? = null
        for ((index, scriptUrl) in scripts.withIndex()) {
            try {
                val js = httpGet(scriptUrl, timeoutMs = 7000)
                val match = idRegex.find(js) ?: continue
                val found = match.groupValues[1]
                cachedClientId = found
                lastClientIdTimeMs = System.currentTimeMillis()
                SoundCloudDiagnostics.info("client-id source=asset-script index=$index scripts=${scripts.size} http=200")
                return@withContext found
            } catch (error: Throwable) {
                lastFailure = error
                SoundCloudDiagnostics.warn("client-id asset-script index=$index failed status=${httpStatusFrom(error) ?: "n/a"} type=${error.javaClass.simpleName}")
            }
        }
        SoundCloudDiagnostics.error("client-id extraction failed; scripts=${scripts.size}, main-page=http-200", lastFailure ?: IllegalStateException("No SoundCloud asset script exposed a client ID"))
        throw IllegalStateException("SC_CLIENT_ID_NOT_FOUND", lastFailure)
    }
    private fun parseTrackJson(item: JSONObject): SoundCloudTrack? {
        val id = item.optLong("id", 0L)
        if (id == 0L) return null
        val title = item.optString("title", "Без названия")
        val user = item.optJSONObject("user")
        val artist = user?.optString("username", "SoundCloud") ?: "SoundCloud"
        val rawArt = item.optString("artwork_url", "").ifBlank { user?.optString("avatar_url", "") ?: "" }
        val art = rawArt.takeIf { it.isNotBlank() && it != "null" }?.replace("-large", "-t500x500")
        // SoundCloud search can expose a 30-second preview duration while
        // full_duration contains the actual track length.
        val dur = item.optLong("full_duration", 0L).takeIf { it > 0L }
            ?: item.optLong("duration", 0L)

        var progUrl: String? = null
        var hlsUrl: String? = null
        val media = item.optJSONObject("media")
        val transcodings = media?.optJSONArray("transcodings")
        if (transcodings != null) {
            for (j in 0 until transcodings.length()) {
                val tc = transcodings.optJSONObject(j) ?: continue
                val url = tc.optString("url", "")
                val format = tc.optJSONObject("format")
                val protocol = format?.optString("protocol", "") ?: ""
                val mime = format?.optString("mime_type", "") ?: ""
                if (url.isBlank()) continue

                if (protocol == "progressive") {
                    progUrl = url
                    break
                } else if (protocol == "hls" && (mime.contains("mpeg") || hlsUrl == null)) {
                    hlsUrl = url
                }
            }
        }
        // Keep the API transcoding endpoint so resolveStreamUrl can exchange it
        // for the signed media URL. A permalink is not an audio stream and NewPipe's
        // SoundCloud page resolver can fail before the API fallback is reached.
        val finalStream = progUrl ?: hlsUrl
            ?: item.optString("permalink_url", "").takeIf { it.startsWith("https://soundcloud.com/") }
        return SoundCloudTrack(id, title, artist, art, dur, finalStream)
    }

    suspend fun searchTracks(query: String, limit: Int = 30): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val payload = JSONObject(clientIdGet(
                { cid -> "https://api-v2.soundcloud.com/search/tracks?q=" + encoded + "&client_id=" + cid + "&limit=" + limit.coerceIn(1, 50) + "&offset=0" },
                9000
            ))
            val collection = payload.optJSONArray("collection") ?: JSONArray()
            val tracks = buildList {
                for (index in 0 until collection.length()) {
                    val item = collection.optJSONObject(index) ?: continue
                    val access = item.optString("access", "").lowercase()
                    val policy = item.optString("policy", "").uppercase()
                    val monetization = item.optJSONArray("monetization_model")
                    val subscriptionOnly = (0 until (monetization?.length() ?: 0)).any {
                        monetization?.optString(it)?.contains("SUB_HIGH_TIER", ignoreCase = true) == true
                    }
                    val hasFullDuration = item.optLong("full_duration", 0L) > 0L
                    val previewOnlyByDuration = !hasFullDuration && item.optLong("duration", 0L) in 29_000L..31_000L
                    // Exclude preview/snippet and the characteristic 30-second preview when no full duration is supplied.
                    if (access == "preview" || policy == "SNIP" || subscriptionOnly || previewOnlyByDuration) continue
                    parseTrackJson(item)?.let { track ->
                        if (track.title.isNotBlank() && track.durationMs > 0L) add(track)
                    }
                }
            }
            android.util.Log.i(
                "SoundCloudSearch",
                "API search completed: query=${query.take(100)}, results=${tracks.size}, " +
                    "elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt}"
            )
            tracks
        } catch (error: Throwable) {
            android.util.Log.e(
                "SoundCloudSearch",
                "API search failed; no extractor fallback. query=${query.take(100)}, httpStatus=${httpStatusFrom(error) ?: "n/a"}",
                error
            )
            emptyList()
        }
    }

    suspend fun searchPlaylists(query: String, limit: Int = 20): List<SoundCloudPlaylist> = withContext(Dispatchers.IO) {
        val results = mutableListOf<SoundCloudPlaylist>()
        val encoded = URLEncoder.encode(query, "UTF-8")
        try {
            val json = JSONObject(clientIdGet(
                { cid -> "https://api-v2.soundcloud.com/search/playlists?q=" + encoded + "&client_id=" + cid + "&limit=" + limit + "&offset=0" },
                5000
            ))
            val collection = json.optJSONArray("collection") ?: return@withContext results
            for (i in 0 until collection.length()) {
                val item = collection.optJSONObject(i) ?: continue
                val id = item.optLong("id", 0L)
                if (id == 0L) continue
                val title = item.optString("title", "Плейлист")
                val user = item.optJSONObject("user")
                val author = user?.optString("username", "SoundCloud") ?: "SoundCloud"
                val rawArt = item.optString("artwork_url", "").ifBlank { user?.optString("avatar_url", "") ?: "" }
                val art = rawArt.takeIf { it.isNotBlank() && it != "null" }?.replace("-large", "-t500x500")
                val trackCount = item.optInt("track_count", 0)

                val tracksList = mutableListOf<SoundCloudTrack>()
                val tracksArr = item.optJSONArray("tracks")
                if (tracksArr != null) {
                    for (t in 0 until tracksArr.length()) {
                        val tObj = tracksArr.optJSONObject(t) ?: continue
                        parseTrackJson(tObj)?.let { tracksList.add(it) }
                    }
                }
                results.add(SoundCloudPlaylist(id, title, author, art, trackCount, tracksList))
            }
        } catch (error: Throwable) { android.util.Log.w("MMP", "Could not parse SoundCloud playlist response", error); Unit }
        results
    }

    suspend fun fetchFullPlaylist(playlistId: Long): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        val fullTracks = mutableListOf<SoundCloudTrack>()
        try {
            val plJson = JSONObject(clientIdGet({ cid -> "https://api-v2.soundcloud.com/playlists/" + playlistId + "?client_id=" + cid }, 6000))
            val tracksArr = plJson.optJSONArray("tracks") ?: return@withContext fullTracks
            val missingIds = mutableListOf<Long>()

            for (i in 0 until tracksArr.length()) {
                val tObj = tracksArr.optJSONObject(i) ?: continue
                val parsed = parseTrackJson(tObj)
                if (parsed != null && parsed.streamProgressiveUrl != null) {
                    fullTracks.add(parsed)
                } else {
                    val tid = tObj.optLong("id", 0L)
                    if (tid != 0L) missingIds.add(tid)
                }
            }

            if (missingIds.isNotEmpty()) {
                for (chunk in missingIds.chunked(25)) {
                    try {
                        val idsParam = chunk.joinToString(",")
                        val batchResp = clientIdGet({ cid -> "https://api-v2.soundcloud.com/tracks?ids=" + idsParam + "&client_id=" + cid }, 6000)
                        val arr = org.json.JSONArray(batchResp)
                        for (k in 0 until arr.length()) {
                            val item = arr.optJSONObject(k) ?: continue
                            parseTrackJson(item)?.let { fullTracks.add(it) }
                        }
                    } catch (error: Throwable) { android.util.Log.w("MMP", "Could not parse SoundCloud playlist track list", error); Unit }
                }
            }
        } catch (error: Throwable) { android.util.Log.w("MMP", "Could not parse SoundCloud track response", error); Unit }
        fullTracks
    }

    suspend fun resolveStreamUrl(transcodingUrl: String, forceRefresh: Boolean = false): String? =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                resolvedUrlCache[transcodingUrl]?.let { cached ->
                    if (now - cached.first < 5 * 60 * 1000L) return@withContext cached.second
                    resolvedUrlCache.remove(transcodingUrl, cached)
                }
            }

            // SoundCloud API transcoding endpoints return the signed media URL.
            // Resolve these directly instead of asking NewPipe to treat an API URL
            // as a public track page (which can fail before the API path is tried).
            if (transcodingUrl.contains("api-v2.soundcloud.com")) {
                try {
                    val parsed = Uri.parse(transcodingUrl)
                    val response = JSONObject(clientIdGet({ cid ->
                        val builder = parsed.buildUpon().clearQuery()
                        parsed.queryParameterNames.filterNot { it.equals("client_id", ignoreCase = true) }.forEach { name ->
                            parsed.getQueryParameters(name).forEach { value -> builder.appendQueryParameter(name, value) }
                        }
                        builder.appendQueryParameter("client_id", cid).build().toString()
                    }, 6500))
                    response.optString("url", "").takeIf { it.isNotBlank() }?.let { mediaUrl ->
                        resolvedUrlCache[transcodingUrl] = System.currentTimeMillis() to mediaUrl
                        return@withContext mediaUrl
                    }
                } catch (error: Exception) {
                    android.util.Log.w("MMP", "Could not resolve SoundCloud API transcoding endpoint", error)
                }
            }

            NewPipeExtractorClient.resolveAudioUrl(transcodingUrl, forceRefresh)?.let { mediaUrl ->
                resolvedUrlCache[transcodingUrl] = System.currentTimeMillis() to mediaUrl
                return@withContext mediaUrl
            }
            null
        }

    private fun downloadBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 12000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/133.0.0.0")
        }
        if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP_${conn.responseCode}")
        return conn.inputStream.use { it.readBytes() }
    }

    private fun downloadHlsToMp3(m3u8Url: String, outFile: File): Boolean {
        return try {
            val playlistText = httpGet(m3u8Url, timeoutMs = 8000)
            val baseUrl = m3u8Url.substringBeforeLast("/") + "/"
            val segmentUrls = playlistText.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { if (it.startsWith("http")) it else "$baseUrl$it" }

            if (segmentUrls.isEmpty()) return false
            val buffer = ByteArrayOutputStream()
            for (segUrl in segmentUrls) {
                buffer.write(downloadBytes(segUrl))
            }
            val allBytes = buffer.toByteArray()
            if (allBytes.size < 2048) return false
            FileOutputStream(outFile).use { it.write(allBytes) }
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun downloadTrackToDevice(
        context: Context,
        title: String,
        artist: String,
        transcodingUrl: String,
        subFolderName: String? = null
    ): File? = withContext(Dispatchers.IO) {
        try {
            val directUrl = if (transcodingUrl.contains("soundcloud.com/")) {
                resolveStreamUrl(transcodingUrl, forceRefresh = true) ?: return@withContext null
            } else {
                transcodingUrl
            }

            val musicRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            val baseDir = if (subFolderName != null) {
                val safeFolder = safeMediaFileComponent(subFolderName, 80, "Playlist")
                File(File(musicRoot, "Playlists"), safeFolder)
            } else {
                File(musicRoot, "MMP_SoundCloud")
            }
            if (!baseDir.exists()) baseDir.mkdirs()

            val cleanArtist = safeMediaFileComponent(artist, 30, "Unknown artist")
            val cleanTitle = safeMediaFileComponent(title, 40, "Unknown title")
            val identity = stableMediaFileSuffix("$artist\n$title\n${transcodingUrl.substringBefore('?')}")
            val fileName = "$cleanArtist - $cleanTitle [$identity]"
            val outFile = File(baseDir, "$fileName.mp3")

            if (directUrl.contains(".m3u8")) {
                val ok = downloadHlsToMp3(directUrl, outFile)
                if (!ok) {
                    outFile.delete()
                    return@withContext null
                }
            } else {
                val bytes = downloadBytes(directUrl)
                if (bytes.size < 2048) return@withContext null
                FileOutputStream(outFile).use { it.write(bytes) }
            }

            if (!outFile.exists() || outFile.length() < 2048L) {
                outFile.delete()
                return@withContext null
            }

            MediaScannerConnection.scanFile(
                context,
                arrayOf(outFile.absolutePath),
                arrayOf("audio/mpeg"),
                null
            )
            outFile
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun downloadEntirePlaylist(
        context: Context,
        playlist: SoundCloudPlaylist,
        onTrackDownloaded: (Track, Int, Int) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val tracksToDownload = if (playlist.tracks.size >= playlist.trackCount && playlist.tracks.isNotEmpty()) {
            playlist.tracks
        } else {
            fetchFullPlaylist(playlist.id).ifEmpty { playlist.tracks }
        }
        val cleanPlFolder = safeMediaFileComponent(playlist.title, 56, "Playlist") + "_${playlist.id}"
        var successCount = 0
        val total = tracksToDownload.size

        for ((index, scTrk) in tracksToDownload.withIndex()) {
            val streamUrl = scTrk.streamProgressiveUrl ?: continue
            val file = downloadTrackToDevice(context, scTrk.title, scTrk.artist, streamUrl, cleanPlFolder)
            if (file != null && file.exists()) {
                successCount++
                val stableId = (file.absolutePath.hashCode().toLong() and 0x7FFFFFFFL) + 900_000_000L
                val localTrack = Track(
                    id = stableId,
                    uri = Uri.fromFile(file),
                    title = scTrk.title,
                    artist = scTrk.artist,
                    album = playlist.title,
                    durationMs = scTrk.durationMs.coerceAtLeast(5000L),
                    mimeType = "audio/mpeg",
                    sizeBytes = file.length(),
                    filePath = file.absolutePath,
                    folderPath = file.parentFile?.absolutePath ?: "",
                    folderName = cleanPlFolder,
                    customCoverUri = scTrk.artworkUrl ?: playlist.artworkUrl
                )
                withContext(Dispatchers.Main) {
                    onTrackDownloaded(localTrack, index + 1, total)
                }
            }
        }
        successCount
    }

    fun toTrack(scTrack: SoundCloudTrack, transcodingUrl: String): Track {
        return Track(
            id = -scTrack.id,
            uri = Uri.parse(transcodingUrl),
            title = scTrack.title,
            artist = scTrack.artist,
            album = "SoundCloud",
            durationMs = scTrack.durationMs,
            mimeType = "audio/mpeg",
            sizeBytes = 0L,
            filePath = transcodingUrl,
            folderPath = "SoundCloud",
            folderName = "SoundCloud",
            customCoverUri = scTrack.artworkUrl
        )
    }
}


data class YtMusicTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val durationMs: Long,
    val albumTitle: String = ""
)

object YouTubeMusicClient {
    const val STREAM_USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
    const val STREAM_ACCEPT_LANGUAGE = "ru-RU,ru;q=0.9,en;q=0.8"
    private val streamCache = mutableMapOf<String, String>()
    private var cachedVisitorData: String? = null

    private val cobaltInstances = listOf(
        "https://cobalt-api.kwiatekmiki.com/",
        "https://cobalt.canine.tools/",
        "https://api.cobalt.tools/"
    )

    private val pipedInstances = listOf(
        "https://pipedapi.adminforge.de",
        "https://api.piped.private.coffee",
        "https://pipedapi.kavin.rocks"
    )

    fun clearCache() {
        NewPipeExtractorClient.clearCache()
        streamCache.clear()
        cachedVisitorData = null
    }

    private fun getVisitorData(): String {
        cachedVisitorData?.let { return it }
        try {
            val conn = (URL("https://music.youtube.com").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", STREAM_USER_AGENT)
            }
            val html = conn.inputStream.bufferedReader().use { it.readText() }
            val match = Regex(""""VISITOR_DATA":"([^"]+)"""").find(html)
            if (match != null) {
                cachedVisitorData = match.groupValues[1]
                return cachedVisitorData!!
            }
        } catch (error: Throwable) { android.util.Log.w("MMP", "Could not read YouTube Music visitor data; using fallback", error); Unit }
        return "Cgt0VjRfX19fX19fXyjh9_65BjIKCgJVUxIEGgAgSw%3D%3D"
    }

    private fun httpPostJson(
        urlStr: String,
        bodyJson: String,
        extraHeaders: Map<String, String> = emptyMap(),
        timeoutMs: Int = 2500
    ): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", STREAM_USER_AGENT)
            for ((k, v) in extraHeaders) {
                setRequestProperty(k, v)
            }
        }
        conn.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("HTTP_${conn.responseCode}")
        }
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    private fun httpGet(urlStr: String, timeoutMs: Int = 2500): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", STREAM_USER_AGENT)
        }
        if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP_${conn.responseCode}")
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    suspend fun searchTracks(query: String, limit: Int = 30): List<YtMusicTrack> =
        NewPipeExtractorClient.searchYouTubeMusic(query, limit)

    private fun parseInnerTubeSearch(jsonStr: String): List<YtMusicTrack> {
        val results = mutableListOf<YtMusicTrack>()
        val seenIds = mutableSetOf<String>()
        try {
            val root = JSONObject(jsonStr)
            findMusicItemsRecursive(root, results, seenIds)
        } catch (error: Throwable) { android.util.Log.w("MMP", "Could not parse YouTube Music search response", error); Unit }
        return results
    }

    private fun findMusicItemsRecursive(node: Any?, out: MutableList<YtMusicTrack>, seen: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                if (node.has("musicResponsiveListItemRenderer")) {
                    val renderer = node.getJSONObject("musicResponsiveListItemRenderer")
                    parseResponsiveItem(renderer)?.let {
                        if (seen.add(it.videoId)) out.add(it)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    findMusicItemsRecursive(node.opt(k), out, seen)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findMusicItemsRecursive(node.opt(i), out, seen)
                }
            }
        }
    }

    private fun parseResponsiveItem(renderer: JSONObject): YtMusicTrack? {
        val playlistData = renderer.optJSONObject("playlistItemData")
        val videoId = playlistData?.optString("videoId", "")?.takeIf { it.isNotBlank() } ?: return null

        val flexCols = renderer.optJSONArray("flexColumns") ?: return null
        var title = "Без названия"
        var artist = "YouTube Music"
        var durationMs = 0L
        var albumTitle = ""

        if (flexCols.length() > 0) {
            val col0 = flexCols.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            val runs0 = col0?.optJSONObject("text")?.optJSONArray("runs")
            if (runs0 != null && runs0.length() > 0) {
                title = runs0.optJSONObject(0)?.optString("text", title) ?: title
            }
        }
        if (flexCols.length() > 1) {
            val col1 = flexCols.optJSONObject(1)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            val runs1 = col1?.optJSONObject("text")?.optJSONArray("runs")
            if (runs1 != null && runs1.length() > 0) {
                val parts = mutableListOf<String>()
                for (i in 0 until runs1.length()) {
                    val txt = runs1.optJSONObject(i)?.optString("text", "")?.trim() ?: ""
                    if (txt.isNotBlank() && txt != "•") parts.add(txt)
                }
                if (parts.isNotEmpty()) artist = parts.first()

                val durationIndex = parts.indexOfLast { Regex("""^\d{1,2}:\d{2}$""").matches(it) }
                if (durationIndex >= 0) {
                    val split = parts[durationIndex].split(":")
                    if (split.size == 2) {
                        val minutes = split[0].toLongOrNull() ?: 0L
                        val seconds = split[1].toLongOrNull() ?: 0L
                        durationMs = (minutes * 60L + seconds) * 1000L
                    }
                }

                val nonAlbumLabels = setOf(
                    "песня", "видео", "song", "video", "album", "single",
                    "официальное видео", "official video", "official audio"
                )
                albumTitle = parts.drop(1).firstOrNull { part ->
                    val normalized = part.lowercase(Locale.ROOT).trim()
                    !Regex("""^\d{1,2}:\d{2}$""").matches(normalized) &&
                        !Regex("""^\d{4}$""").matches(normalized) &&
                        normalized !in nonAlbumLabels &&
                        !normalized.contains("просмотр") &&
                        !normalized.contains("views")
                }.orEmpty()
            }
        }

        val thumbs = renderer.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
        var bestThumb: String? = null
        if (thumbs != null && thumbs.length() > 0) {
            bestThumb = normalizeYouTubeArtworkUrl(
                thumbs.optJSONObject(thumbs.length() - 1)?.optString("url", "")
            )
        }

        return YtMusicTrack(videoId, title, artist, bestThumb, durationMs, albumTitle)
    }

    suspend fun resolveAudioStreamUrl(
        videoId: String,
        forceRefresh: Boolean = false,
        fallbackArtist: String = "",
        fallbackTitle: String = "",
        streamPreference: String = "best"
    ): String? = NewPipeExtractorClient.resolveAudioUrl(
        "https://www.youtube.com/watch?v=$videoId",
        forceRefresh,
        streamPreference
    )

    private fun downloadCompleteAudio(
        stream: DownloadAudioStream,
        outputFile: File,
        durationMs: Long
    ): Boolean {
        val partFile = File(outputFile.parentFile, outputFile.name + ".part")
        partFile.delete()
        var offset = 0L
        var totalBytes = -1L
        var attempt = 0

        return try {
            while (attempt++ < 64) {
                val requestedEnd = offset + 512L * 1024L - 1L
                val connection = (URL(stream.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12000
                    readTimeout = 20000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", STREAM_USER_AGENT)
                    setRequestProperty("Accept-Encoding", "identity")
                    setRequestProperty("Range", "bytes=" + offset + "-" + requestedEnd)
                }

                try {
                    val status = connection.responseCode
                    val contentRange = connection.getHeaderField("Content-Range").orEmpty()
                    if (status == 206) {
                        val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE).find(contentRange)
                            ?: throw java.io.IOException("Missing or invalid Content-Range")
                        val rangeStart = match.groupValues[1].toLong()
                        val rangeEnd = match.groupValues[2].toLong()
                        val reportedTotal = match.groupValues[3].toLong()
                        if (rangeStart != offset || rangeEnd < rangeStart || reportedTotal <= rangeEnd) {
                            throw java.io.IOException("Non-contiguous audio range")
                        }
                        if (totalBytes < 0L) totalBytes = reportedTotal
                        if (totalBytes != reportedTotal) throw java.io.IOException("Audio size changed during download")

                        val expectedChunk = rangeEnd - rangeStart + 1L
                        val received = FileOutputStream(partFile, offset > 0L).use { output ->
                            connection.inputStream.use { input -> input.copyTo(output) }
                        }
                        if (received != expectedChunk) throw java.io.IOException("Incomplete audio range")
                        offset += received
                        PlaybackDiagnostics.log(
                            "yt-download-range bytes=" + offset + "/" + totalBytes +
                                " response=206 chunk=" + received + " format=" + stream.extension
                        )
                        if (offset >= totalBytes) break
                    } else if (status == 200 && offset == 0L) {
                        val expectedLength = connection.contentLengthLong
                        val received = FileOutputStream(partFile, false).use { output ->
                            connection.inputStream.use { input -> input.copyTo(output) }
                        }
                        offset = received
                        totalBytes = if (expectedLength > 0L) expectedLength else received
                        PlaybackDiagnostics.log(
                            "yt-download-response status=200 bytes=" + received +
                                " contentLength=" + expectedLength + " format=" + stream.extension
                        )
                        if (expectedLength > 0L && received != expectedLength) {
                            throw java.io.IOException("Audio response ended before Content-Length")
                        }
                        break
                    } else {
                        throw java.io.IOException("Audio HTTP status " + status)
                    }
                } finally {
                    connection.disconnect()
                }
            }

            if (totalBytes <= 0L || offset != totalBytes || !partFile.isFile) {
                throw java.io.IOException("Audio download incomplete: " + offset + "/" + totalBytes)
            }

            val expectedBitrate = stream.bitrateKbps.coerceAtLeast(64)
            val minimumExpectedBytes = if (durationMs > 0L) {
                (durationMs / 1000.0 * expectedBitrate * 1000.0 / 8.0 * 0.42).toLong()
            } else 2048L
            if (partFile.length() < maxOf(2048L, minimumExpectedBytes)) {
                throw java.io.IOException(
                    "Audio file too small for duration: bytes=" + partFile.length() +
                        " minimum=" + minimumExpectedBytes + " durationMs=" + durationMs
                )
            }

            if (outputFile.exists() && !outputFile.delete()) {
                throw java.io.IOException("Could not replace previous audio file")
            }
            if (!partFile.renameTo(outputFile)) {
                partFile.copyTo(outputFile, overwrite = true)
                partFile.delete()
            }
            PlaybackDiagnostics.log(
                "yt-download-complete bytes=" + outputFile.length() +
                    " durationMs=" + durationMs + " extension=" + stream.extension
            )
            true
        } catch (error: Throwable) {
            partFile.delete()
            PlaybackDiagnostics.log(
                "yt-download-failed extension=" + stream.extension +
                    " bytesReceived=" + offset + " expectedBytes=" + totalBytes +
                    " error=" + error.javaClass.simpleName + ": " + error.message
            )
            false
        }
    }

    suspend fun downloadTrackToDevice(
        context: Context,
        ytTrack: YtMusicTrack
    ): File? = withContext(Dispatchers.IO) {
        try {
            val stream = NewPipeExtractorClient.resolveAudioForDownload(
                "https://www.youtube.com/watch?v=" + ytTrack.videoId
            ) ?: return@withContext null

            if (stream.url.contains(".m3u8")) {
                return@withContext SoundCloudClient.downloadTrackToDevice(
                    context,
                    ytTrack.title,
                    ytTrack.artist,
                    stream.url,
                    "Imma3_YTMusic"
                )
            }

            val baseDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                "Imma3_YTMusic"
            )
            if (!baseDir.exists()) baseDir.mkdirs()

            val cleanArtist = safeMediaFileComponent(ytTrack.artist, 30, "Unknown artist")
            val cleanTitle = safeMediaFileComponent(ytTrack.title, 40, "Unknown title")
            val fileName = "$cleanArtist - $cleanTitle [${safeMediaFileComponent(ytTrack.videoId, 16, stableMediaFileSuffix(ytTrack.videoId))}]"
            val outFile = File(baseDir, fileName + "." + stream.extension)

            if (!downloadCompleteAudio(stream, outFile, ytTrack.durationMs)) return@withContext null

            listOf("mp3", "m4a", "webm", "opus")
                .filter { it != stream.extension }
                .forEach { oldExtension ->
                    val oldCopy = File(baseDir, fileName + "." + oldExtension)
                    if (oldCopy.isFile) oldCopy.delete()
                }

            MediaScannerConnection.scanFile(
                context,
                arrayOf(outFile.absolutePath),
                arrayOf(stream.mimeType),
                null
            )
            outFile
        } catch (error: Throwable) {
            PlaybackDiagnostics.log(
                "yt-download-method-failed track=" + ytTrack.title.take(80) +
                    " error=" + error.javaClass.simpleName + ": " + error.message
            )
            null
        }
    }


    fun toTrack(ytTrack: YtMusicTrack, directUrl: String): Track {
        return Track(
            id = ytTrack.videoId.hashCode().toLong(),
            uri = Uri.parse("ytm://${ytTrack.videoId}"),
            title = ytTrack.title,
            artist = ytTrack.artist,
            album = ytTrack.albumTitle.ifBlank { "YouTube Music" },
            durationMs = ytTrack.durationMs,
            mimeType = "audio/mpeg",
            sizeBytes = 0L,
            filePath = "ytm://${ytTrack.videoId}",
            folderPath = "YouTube Music",
            folderName = "YouTube Music",
            customCoverUri = normalizeYouTubeArtworkUrl(ytTrack.artworkUrl)
        )
    }
}
