package com.clais.imma3.data.local

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import android.provider.MediaStore
import com.clais.imma3.domain.*
import com.clais.imma3.domain.model.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class DeviceMusicScanResult(
    val tracks: List<Track>,
    val isComplete: Boolean
)

private val deviceMusicScanMutex = Mutex()

suspend fun scanDeviceMusicResult(context: Context): DeviceMusicScanResult = deviceMusicScanMutex.withLock {
    withContext(Dispatchers.IO) {
        val byPath = LinkedHashMap<String, Track>()
        var mediaStoreQuerySucceeded = false
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_ADDED
        )
        try {
            val mediaStoreCursor = context.contentResolver.query(
                collection,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )
            if (mediaStoreCursor != null) {
                mediaStoreQuerySucceeded = true
                mediaStoreCursor.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)

                if (idCol >= 0 && durCol >= 0) {
                    while (cursor.moveToNext()) {
                        try {
                            val id = cursor.getLong(idCol)
                            val title = if (titleCol >= 0 && !cursor.isNull(titleCol)) cursor.getString(titleCol) else "Неизвестный трек"
                            val rawArtist = if (artistCol >= 0 && !cursor.isNull(artistCol)) cursor.getString(artistCol) else null
                            val rawAlbum = if (albumCol >= 0 && !cursor.isNull(albumCol)) cursor.getString(albumCol) else null
                            val artist = rawArtist?.takeIf { it != "<unknown>" && it.isNotBlank() } ?: "Неизвестный исполнитель"
                            val album = rawAlbum?.takeIf { it != "<unknown>" && it.isNotBlank() } ?: "Без альбома"
                            val duration = cursor.getLong(durCol)
                            val mime = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) cursor.getString(mimeCol) else "audio/mpeg"
                            val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                            val dateAdded = if (dateAddedCol >= 0 && !cursor.isNull(dateAddedCol)) cursor.getLong(dateAddedCol) else 0L
                            val path = if (dataCol >= 0 && !cursor.isNull(dataCol)) cursor.getString(dataCol) ?: "" else ""
                            val parentFile = path.takeIf { it.isNotBlank() }?.let { File(it).parentFile }
                            val folderPath = parentFile?.absolutePath ?: "/Music"
                            val folderName = parentFile?.name ?: "Music"

                            if (duration >= 5000L) {
                                val contentUri = ContentUris.withAppendedId(collection, id)
                                val key = path.ifBlank { "mediastore:$id" }
                                byPath[key] = Track(
                                    id, contentUri, title, artist, album, duration, mime, size, path, folderPath, folderName,
                                    dateAdded = dateAdded
                                )
                            }
                        } catch (error: Exception) {
                            Log.w("MMPMediaLibrary", "Skipping malformed MediaStore row", error)
                        }
                    }
                }
                }
            }
        } catch (error: SecurityException) {
            Log.i("MMPMediaLibrary", "Media access permission was revoked during scan", error)
        } catch (error: Exception) {
            Log.w("MMPMediaLibrary", "MediaStore query failed; retaining discovered tracks", error)
        }

        DeviceMusicScanResult(byPath.values.toList(), mediaStoreQuerySucceeded)
    }
}

suspend fun scanUnindexedDownloadTracks(context: Context): List<Track> = withContext(Dispatchers.IO) {
    val byPath = LinkedHashMap<String, Track>()
    try {
        val musicRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        val subDirs = listOf(
            File(musicRoot, "Playlists"),
            File(musicRoot, "MMP_SoundCloud"),
            File(musicRoot, "Imma3_YTMusic")
        )
        val supportedExtensions = setOf("mp3", "m4a", "flac", "wav", "ogg", "opus", "webm")
        for (dir in subDirs) {
            try {
                if (!dir.isDirectory) continue
                dir.walkTopDown().maxDepth(7).forEach { file ->
                    try {
                        if (
                            file.isFile &&
                            file.length() > 2048L &&
                            file.extension.lowercase(Locale.ROOT) in supportedExtensions
                        ) {
                            val path = file.absolutePath
                            if (!byPath.containsKey(path)) {
                                byPath[path] = buildTrackFromLocalFile(file, file.parentFile?.name ?: "Playlists")
                            }
                        }
                    } catch (error: Exception) {
                        Log.d("MMPMediaLibrary", "Skipping inaccessible downloaded audio file", error)
                    }
                }
            } catch (error: Exception) {
                Log.d("MMPMediaLibrary", "Skipping inaccessible download directory: ${dir.name}", error)
            }
        }
    } catch (error: Exception) {
        Log.w("MMPMediaLibrary", "Public Music directory is unavailable", error)
    }

    byPath.values.toList()
}

suspend fun scanDeviceMusic(context: Context): List<Track> {
    val mediaStore = scanDeviceMusicResult(context)
    val fallback = scanUnindexedDownloadTracks(context)
    return (mediaStore.tracks + fallback).distinctBy {
        it.filePath.ifBlank { it.uri.toString() }
    }
}
private const val MAX_ARTWORK_BYTES = 16 * 1024 * 1024

private fun readArtworkBytes(input: InputStream): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        if (total > MAX_ARTWORK_BYTES) return null
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

fun decodeSampledBitmap(bytes: ByteArray, reqMaxSide: Int = 512): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxDim / (sampleSize * 2) >= reqMaxSide) sampleSize *= 2
        BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        )
    } catch (_: Throwable) {
        null
    }
}

private object UriArtworkMemoryCache {
    private const val MAX_ENTRIES = 24
    private val bitmaps = LinkedHashMap<String, Bitmap>(MAX_ENTRIES, 0.75f, true)

    @Synchronized
    fun get(key: String): Bitmap? = bitmaps[key]?.takeUnless { it.isRecycled }

    @Synchronized
    fun put(key: String, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        bitmaps[key] = bitmap
        while (bitmaps.size > MAX_ENTRIES) bitmaps.remove(bitmaps.keys.first())
    }
}

suspend fun loadBitmapFromUriOrHttp(context: Context, uriStr: String, maxSide: Int = 512): Bitmap? =
    withContext(Dispatchers.IO) {
        val cacheKey = "$maxSide|$uriStr"
        UriArtworkMemoryCache.get(cacheKey)?.let { return@withContext it }

        if (uriStr.startsWith("http://") || uriStr.startsWith("https://")) {
            // Try the enhanced YouTube thumbnail first, but retain the exact original URL
            // as a fallback because signed CDN URLs may be tied to their original path.
            val candidates = (youtubeArtworkUrlCandidates(uriStr) + uriStr).distinct()
            for (candidateUrl in candidates) {
                var connection: HttpURLConnection? = null
                val bitmap = try {
                    connection = (URL(candidateUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 6000
                        readTimeout = 6000
                        instanceFollowRedirects = true
                    }
                    val status = connection.responseCode
                    if (status !in 200..299) {
                        Log.w("ArtworkLoader", "HTTP $status loading artwork: ${candidateUrl.substringBefore('?')}")
                        null
                    } else if (connection.contentLengthLong > MAX_ARTWORK_BYTES) {
                        Log.w("ArtworkLoader", "Artwork exceeds size limit: ${candidateUrl.substringBefore('?')}")
                        null
                    } else {
                        val bytes = connection.inputStream.use { readArtworkBytes(it) }
                        bytes?.let { decodeSampledBitmap(it, maxSide) }
                    }
                } catch (error: Throwable) {
                    Log.w("ArtworkLoader", "Artwork request failed: ${candidateUrl.substringBefore('?')} (${error.javaClass.simpleName}: ${error.message})")
                    null
                } finally {
                    connection?.disconnect()
                }
                if (bitmap != null) {
                    UriArtworkMemoryCache.put(cacheKey, bitmap)
                    return@withContext bitmap
                }
            }
            null
        } else {
            try {
                val bytes = context.contentResolver.openInputStream(Uri.parse(uriStr))
                    ?.use { readArtworkBytes(it) } ?: return@withContext null
                decodeSampledBitmap(bytes, maxSide)?.also { UriArtworkMemoryCache.put(cacheKey, it) }
            } catch (error: Throwable) {
                Log.w("ArtworkLoader", "Local artwork could not be decoded: $uriStr", error)
                null
            }
        }
    }
suspend fun loadTrackThumbnail(context: Context, track: Track): Bitmap? = withContext(Dispatchers.IO) {
    CoverCache.get(track.id, 256, track.customCoverUri)?.takeIf { !it.isRecycled }?.let { return@withContext it }
    if (track.customCoverUri != null) {
        loadBitmapFromUriOrHttp(context, track.customCoverUri, 256)
            ?.also { CoverCache.put(track.id, 256, track.customCoverUri, it) }
            ?.let { return@withContext it }
    }
    if (track.uri.scheme?.startsWith("http") == true) return@withContext null
    val retriever = MediaMetadataRetriever()
    try {
        if (track.uri.scheme == "file" && track.filePath.isNotBlank()) {
            retriever.setDataSource(track.filePath)
        } else {
            retriever.setDataSource(context, track.uri)
        }
        retriever.embeddedPicture?.let { decodeSampledBitmap(it, 256)?.also { bmp -> CoverCache.put(track.id, 256, track.customCoverUri, bmp) } }
    } catch (_: Throwable) { null } finally { try { retriever.release() } catch (error: Throwable) { android.util.Log.w("MMP", "Could not release thumbnail metadata retriever", error); Unit } }
}

suspend fun loadArtistArtwork(
    context: Context,
    artistName: String,
    artistTracks: List<Track>,
    userPhotoUri: String? = null
): Bitmap? = withContext(Dispatchers.IO) {
    if (!userPhotoUri.isNullOrBlank()) {
        loadBitmapFromUriOrHttp(context, userPhotoUri, 768)?.let { return@withContext it }
    }

    val normalizedName = normalizeArtistIdentity(artistName)
    if (normalizedName.isBlank()) return@withContext null
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(normalizedName.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    val cacheFile = File(context.cacheDir, "artist-artwork/$digest.jpg")
    if (cacheFile.isFile && cacheFile.length() > 0L) {
        try {
            val cachedBytes = cacheFile.readBytes()
            decodeSampledBitmap(cachedBytes, 768)?.let { return@withContext it }
        } catch (error: Throwable) {
            Log.w("ArtistArtwork", "Cached artist image could not be read", error)
        }
    }

    // Deezer's public artist search is only accepted for an exact normalized name match.
    try {
        val query = java.net.URLEncoder.encode(artistName, "UTF-8")
        val apiUrl = URL("https://api.deezer.com/search/artist?q=$query&limit=25")
        val connection = (apiUrl.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6500
            readTimeout = 6500
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Imma3/1.1 Android")
            setRequestProperty("Accept", "application/json")
        }
        val response = try {
            if (connection.responseCode in 200..299) {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                ""
            }
        } finally {
            connection.disconnect()
        }
        val artists = org.json.JSONObject(response).optJSONArray("data")
        if (artists != null) {
            val exactMatches = (0 until artists.length()).mapNotNull { index ->
                artists.optJSONObject(index)?.takeIf {
                    normalizeArtistIdentity(it.optString("name")) == normalizedName
                }
            }
            val deezerPhoto = exactMatches
                .sortedByDescending { it.optLong("nb_fan", 0L) }
                .firstNotNullOfOrNull { it.optString("picture_xl").takeIf(String::isNotBlank) }
            if (!deezerPhoto.isNullOrBlank()) {
                val bitmap = loadBitmapFromUriOrHttp(context, deezerPhoto, 768)
                if (bitmap != null) {
                    try {
                        cacheFile.parentFile?.mkdirs()
                        cacheFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    } catch (error: Throwable) {
                        Log.w("ArtistArtwork", "Could not cache Deezer artist image", error)
                    }
                    return@withContext bitmap
                }
            }
        }
    } catch (error: Throwable) {
        Log.w("ArtistArtwork", "Deezer artist lookup failed for exact artist name", error)
    }

    // Fallback: use artwork from the album with the most tracks by this artist.
    val albumGroup = artistTracks
        .filter { it.album.isNotBlank() && it.album != "<unknown>" }
        .groupBy { normalizeArtistIdentity(it.album) }
        .maxByOrNull { it.value.size }
        ?.value
    val fallbackTrack = albumGroup?.firstOrNull { !it.customCoverUri.isNullOrBlank() }
        ?: albumGroup?.firstOrNull()
        ?: selectArtistCoverTrack(artistTracks)
    fallbackTrack?.let { loadTrackThumbnail(context, it) }
}

suspend fun extractTrackMetadata(context: Context, track: Track): DetailedMetadata = withContext(Dispatchers.IO) {
    // YouTube Music tracks use the synthetic ytm:// URI until the stream URL is resolved.
    // Never pass that URI to MediaMetadataRetriever: it throws and used to discard the
    // already-loaded remote artwork together with the rest of the metadata.
    val isHttpStream = track.uri.scheme?.startsWith("http") == true || track.filePath.startsWith("ytm://")
    val retriever = MediaMetadataRetriever()
    try {
        var bitmap: Bitmap? = CoverCache.get(track.id, 1080)?.takeIf { !it.isRecycled }
        if (bitmap == null && track.customCoverUri != null) {
            bitmap = loadBitmapFromUriOrHttp(context, track.customCoverUri, 1080)
                ?.also { CoverCache.put(track.id, 1080, it) }
        }

        if (!isHttpStream) {
            if (track.uri.scheme == "file" && track.filePath.isNotBlank()) {
                retriever.setDataSource(track.filePath)
            } else {
                retriever.setDataSource(context, track.uri)
            }
            if (bitmap == null) {
                val artBytes = retriever.embeddedPicture
                bitmap = if (artBytes != null) decodeSampledBitmap(artBytes, 1080)?.also { CoverCache.put(track.id, 1080, it) } else null
            }
        }

        val rawBitrate = if (!isHttpStream) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L else 160000L
        val sampleRateRaw = if (!isHttpStream && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toLongOrNull() else null
        val sampleRateStr = if (sampleRateRaw != null && sampleRateRaw > 0) String.format(Locale.US, "%.1f kHz", sampleRateRaw / 1000f) else "44.1 kHz"

        val durationSec = (track.durationMs / 1000L).coerceAtLeast(1L)
        val calculatedFromSizeKbps = if (track.sizeBytes > 0) ((track.sizeBytes * 8L) / (durationSec * 1000L)) else 0L
        var kbps = when {
            rawBitrate >= 64000L -> rawBitrate / 1000L
            rawBitrate in 64L..1411L -> rawBitrate
            else -> calculatedFromSizeKbps
        }
        if (kbps < 96L && calculatedFromSizeKbps >= 128L) kbps = calculatedFromSizeKbps
        val format = when {
            track.filePath.startsWith("ytm://") -> "YT STREAM"
            isHttpStream -> "SC STREAM"
            track.mimeType.contains("flac", true) -> "FLAC"
            track.mimeType.contains("wav", true) -> "WAV"
            track.mimeType.contains("mp2t", true) -> "MPEG-TS"
            track.mimeType.contains("aac", true) -> "AAC"
            track.mimeType.contains("ogg", true) || track.mimeType.contains("opus", true) -> "OGG"
            track.mimeType.contains("mp4", true) || track.mimeType.contains("m4a", true) -> "M4A"
            else -> "MP3"
        }
        val cleanKbps = when {
            track.filePath.startsWith("ytm://") -> 160L
            isHttpStream -> 128L
            format == "MP3" && kbps in 290L..340L -> 320L
            format == "MP3" && kbps in 235L..275L -> 256L
            format == "MP3" && kbps in 175L..210L -> 192L
            format == "MP3" && kbps in 115L..145L -> 128L
            kbps <= 0L -> if (format == "FLAC" || format == "WAV") 999L else 320L
            else -> kbps
        }

        var lyricsList = emptyList<LyricLine>()
        if (!track.customLyrics.isNullOrBlank()) {
            lyricsList = parseLrcText(track.customLyrics)
        } else {
            val offlineSaved = loadOfflineLyrics(context, track.artist, track.title)
            if (!offlineSaved.isNullOrBlank()) {
                lyricsList = parseLrcText(offlineSaved)
            } else if (track.filePath.isNotBlank()) {
                try {
                    val audioFile = File(track.filePath)
                    val lrcFile = File(audioFile.parentFile, audioFile.nameWithoutExtension + ".lrc")
                    if (lrcFile.exists() && lrcFile.canRead()) {
                        lyricsList = parseLrcText(lrcFile.readText())
                    }
                } catch (error: Throwable) { android.util.Log.w("MMP", "Could not read local lyrics file", error); Unit }
            }
        }

        DetailedMetadata(bitmap, if (cleanKbps == 999L) "Lossless" else "$cleanKbps kbps", sampleRateStr, format, lyricsList)
    } catch (e: Throwable) { DetailedMetadata() } finally { try { retriever.release() } catch (error: Throwable) { android.util.Log.w("MMP", "Could not release track metadata retriever", error); Unit } }
}

fun formatMillis(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}