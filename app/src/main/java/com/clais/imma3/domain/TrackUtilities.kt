package com.clais.imma3.domain

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import com.clais.imma3.domain.model.*
import java.io.File
import java.io.StringReader
import java.security.MessageDigest
import java.util.Locale
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.pow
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
        .split(' ')
        .filterNot { it == "." || it == ".." }
        .joinToString(" ")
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
    return digest.take(8).joinToString("") { byte ->
        val value = byte.toInt() and 0xff
        "${hex[value ushr 4]}${hex[value and 0x0f]}"
    }
}
object CoverCache {
    // Keep the artwork cache bounded by actual bitmap memory, not entry count.
    // 8 MiB minimum and 32 MiB maximum avoid starving low-memory devices while
    // preventing a handful of large covers from occupying hundreds of MiB.
    private val maxCacheSizeKb = (Runtime.getRuntime().maxMemory() / 1024L / 8L)
        .coerceIn(8L * 1024L, 32L * 1024L)
        .toInt()
    private val cache = object : LruCache<Triple<Long, Int, String?>, Bitmap>(maxCacheSizeKb) {
        override fun sizeOf(key: Triple<Long, Int, String?>, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun get(id: Long, maxSide: Int = 256, sourceUri: String? = null): Bitmap? =
        cache.get(Triple(id, maxSide, sourceUri))

    fun put(id: Long, bmp: Bitmap) = put(id, 256, null, bmp)

    fun put(id: Long, maxSide: Int, bmp: Bitmap) = put(id, maxSide, null, bmp)

    fun put(id: Long, maxSide: Int, sourceUri: String?, bmp: Bitmap) {
        if (!bmp.isRecycled) cache.put(Triple(id, maxSide, sourceUri), bmp)
    }

    fun remove(id: Long) {
        cache.snapshot().keys.filter { it.first == id }.forEach(cache::remove)
    }
}

fun normalizeYouTubeArtworkUrl(url: String?): String? {
    val value = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val host = runCatching { Uri.parse(value).host?.lowercase() }.getOrNull().orEmpty()

    return when {
        host == "i.ytimg.com" -> value.replace(
            Regex("""/(?:default|mqdefault|sddefault|hqdefault|maxresdefault|hq720|\d+)(\.(?:jpe?g|webp|png))(?=\?|$)"""),
            "/hq720$1"
        )
        host == "ggpht.com" || host.endsWith(".ggpht.com") ||
            host == "googleusercontent.com" || host.endsWith(".googleusercontent.com") ->
            value.replace(Regex("""=w\d+-h\d+"""), "=w1080-h1080")
        else -> value
    }
}

fun youtubeArtworkUrlCandidates(url: String): List<String> {
    val normalized = normalizeYouTubeArtworkUrl(url) ?: return emptyList()
    val host = runCatching { Uri.parse(normalized).host?.lowercase() }.getOrNull()
    return if (host == "i.ytimg.com" && normalized.contains("/hq720.")) {
        listOf(normalized, normalized.replace("/hq720.", "/hqdefault.")).distinct()
    } else {
        listOf(normalized)
    }
}

fun trackStableKey(track: Track): String = "${track.id}|${track.uri}|${track.filePath}|${track.customCoverUri.orEmpty()}"

fun normalizeArtistIdentity(name: String): String =
    name.trim().replace(Regex("""\s+"""), " ").lowercase(Locale.ROOT)

fun splitArtists(rawArtist: String): List<String> {
    if (rawArtist.isBlank() || rawArtist == "<unknown>") return listOf("Неизвестный исполнитель")
    val delimiters = Regex("""(?i)\s*(?:,|&|;|/|\bfeat\.?|\bft\.?|\bwith\b)\s*""")
    return rawArtist.split(delimiters)
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .ifEmpty { listOf(rawArtist.trim()) }
}

fun getTopArtistsOver25(artistSeconds: Map<String, Int>): List<Pair<String, Int>> {
    val totalSec = artistSeconds.values.sum()
    if (totalSec <= 0) return emptyList()
    return artistSeconds.entries
        .map { it.key to (((it.value.toFloat() / totalSec) * 100).toInt()) }
        .filter { it.second > 25 }
        .sortedByDescending { it.second }
}

fun buildTrackFromLocalFile(file: File, fallbackAlbum: String = "Playlists", fallbackCover: String? = null): Track {
    val rawName = file.nameWithoutExtension
    val parts = rawName.split(" - ", limit = 2)
    val artist = if (parts.size == 2) parts[0].trim() else "SoundCloud"
    val title = if (parts.size == 2) parts[1].trim() else rawName
    var durationMs = 0L
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(file.absolutePath)
        durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } catch (_: Throwable) {
        // Corrupt or temporarily unreadable files are skipped without aborting the library scan.
    } finally {
        try { retriever.release() } catch (error: Throwable) { android.util.Log.w("MMP", "Could not release local-file metadata retriever", error); Unit }
    }
    val stableId = (file.absolutePath.hashCode().toLong() and 0x7FFFFFFFL) + 900_000_000L
    val parent = file.parentFile
    return Track(
        id = stableId,
        uri = Uri.fromFile(file),
        title = title.ifBlank { rawName },
        artist = artist.ifBlank { "SoundCloud" },
        album = parent?.name ?: fallbackAlbum,
        durationMs = durationMs.coerceAtLeast(5000L),
        mimeType = when (file.extension.lowercase()) {
            "m4a", "mp4" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg", "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "ts" -> "video/mp2t"
            else -> "audio/mpeg"
        },
        sizeBytes = file.length(),
        filePath = file.absolutePath,
        folderPath = parent?.absolutePath ?: "/Music",
        folderName = parent?.name ?: fallbackAlbum,
        customCoverUri = fallbackCover,
        dateAdded = (file.lastModified() / 1000L).coerceAtLeast(0L)
    )
}

fun resolvePlaylistTracks(playlist: PlaylistItem, allTracks: List<Track>): List<Track> {
    val byId = allTracks.associateBy { it.id }
    val byPath = allTracks.filter { it.filePath.isNotBlank() }.associateBy { it.filePath }
    val result = mutableListOf<Track>()
    val seenKeys = mutableSetOf<String>()

    for (id in playlist.trackIds) {
        byId[id]?.let { trk ->
            val key = trk.filePath.ifBlank { trk.id.toString() }
            if (seenKeys.add(key)) result.add(trk)
        }
    }
    for (path in playlist.trackFilePaths) {
        if (path.isBlank()) continue
        val existing = byPath[path]
        if (existing != null) {
            if (seenKeys.add(path)) result.add(existing)
        } else {
            val f = File(path)
            if (f.exists() && f.length() > 1024L && seenKeys.add(path)) {
                result.add(buildTrackFromLocalFile(f, playlist.name, playlist.coverUri))
            }
        }
    }
    return result
}

suspend fun shareTrackCardImage(
    context: Context,
    track: Track,
    metadata: DetailedMetadata,
    primaryColorInt: Int
) = withContext(Dispatchers.IO) {
    try {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFF0D0D14.toInt(), primaryColorInt, 0xFF141422.toInt()),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xD912121C.toInt()
        }
        val cardRect = RectF(80f, 120f, w - 80f, h - 120f)
        canvas.drawRoundRect(cardRect, 64f, 64f, cardPaint)

        val artSize = 760
        val artLeft = (w - artSize) / 2f
        val artTop = 200f
        val artBmp = metadata.coverArt?.takeIf { !it.isRecycled }
        if (artBmp != null) {
            val scaled = Bitmap.createScaledBitmap(artBmp, artSize, artSize, true)
            val saveCount = canvas.save()
            val clipPath = android.graphics.Path().apply {
                addRoundRect(RectF(artLeft, artTop, artLeft + artSize, artTop + artSize), 48f, 48f, android.graphics.Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
            canvas.drawBitmap(scaled, artLeft, artTop, null)
            canvas.restoreToCount(saveCount)
        } else {
            val phPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primaryColorInt }
            canvas.drawRoundRect(RectF(artLeft, artTop, artLeft + artSize, artTop + artSize), 48f, 48f, phPaint)
        }

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 56f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val safeTitle = if (track.title.length > 26) track.title.take(25) + "…" else track.title
        canvas.drawText(safeTitle, 160f, 1050f, titlePaint)

        val artistPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt()
            textSize = 40f
        }
        val safeArtist = if (track.artist.length > 32) track.artist.take(31) + "…" else track.artist
        canvas.drawText(safeArtist, 160f, 1115f, artistPaint)

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColorInt
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("Imma3 • ${metadata.formatName} • ${metadata.bitrateKbps}", 160f, 1185f, badgePaint)

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Imma3_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Imma3")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            withContext(Dispatchers.Main) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, "Слушаю «${track.title}» — ${track.artist} в Imma3")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Поделиться карточкой трека").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        Unit
    } catch (error: Throwable) { android.util.Log.w("MMP", "Could not create or share track artwork card", error); Unit }
}

fun ensureAccentContrast(accentHex: Long, backgroundHex: Long, minContrast: Double = 3.0): Long {
    val foreground = accentHex.toInt()
    val background = backgroundHex.toInt()

    fun luminance(color: Int): Double {
        fun linear(channel: Int): Double {
            val value = channel / 255.0
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(android.graphics.Color.red(color)) +
            0.7152 * linear(android.graphics.Color.green(color)) +
            0.0722 * linear(android.graphics.Color.blue(color))
    }

    val backgroundLuminance = luminance(background)
    fun contrast(color: Int): Double {
        val foregroundLuminance = luminance(color)
        val lighter = maxOf(foregroundLuminance, backgroundLuminance)
        val darker = minOf(foregroundLuminance, backgroundLuminance)
        return (lighter + 0.05) / (darker + 0.05)
    }

    if (contrast(foreground) >= minContrast) return accentHex and 0xFFFFFFFFL

    val targetChannel = if (backgroundLuminance > 0.5) 0 else 255
    val startRed = android.graphics.Color.red(foreground)
    val startGreen = android.graphics.Color.green(foreground)
    val startBlue = android.graphics.Color.blue(foreground)

    for (step in 1..100) {
        val amount = step / 100.0
        val red = (startRed + (targetChannel - startRed) * amount).toInt().coerceIn(0, 255)
        val green = (startGreen + (targetChannel - startGreen) * amount).toInt().coerceIn(0, 255)
        val blue = (startBlue + (targetChannel - startBlue) * amount).toInt().coerceIn(0, 255)
        val candidate = android.graphics.Color.rgb(red, green, blue)
        if (contrast(candidate) >= minContrast) {
            return candidate.toLong() and 0xFFFFFFFFL
        }
    }

    return android.graphics.Color.rgb(targetChannel, targetChannel, targetChannel).toLong() and 0xFFFFFFFFL
}

fun extractDominantColor(bitmap: Bitmap?, fallbackHex: Long): Long {
    if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return fallbackHex
    var scaled: Bitmap? = null
    return try {
        // Preserve the source aspect ratio so the algorithm does not artificially
        // amplify edges or large background areas in non-square cover artwork.
        val scale = minOf(64f / bitmap.width, 64f / bitmap.height)
        val sampleWidth = maxOf(1, (bitmap.width * scale).toInt())
        val sampleHeight = maxOf(1, (bitmap.height * scale).toInt())
        val sample = Bitmap.createScaledBitmap(bitmap, sampleWidth, sampleHeight, true).also { scaled = it }
        val binCount = 36 // 10-degree hue buckets.
        val weights = DoubleArray(binCount)
        val hueSin = DoubleArray(binCount)
        val hueCos = DoubleArray(binCount)
        val saturationSum = DoubleArray(binCount)
        val valueSum = DoubleArray(binCount)

        for (y in 0 until sample.height) {
            for (x in 0 until sample.width) {
                val pixel = sample.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) < 160) continue
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(pixel, hsv)
                val saturation = hsv[1]
                val value = hsv[2]

                // Ignore neutrals, deep shadows and glare. A stronger chroma curve
                // helps vivid purple/blue pigments beat broad, muted brown/beige areas.
                if (saturation < 0.28f || value < 0.16f || value > 0.985f) continue

                val bin = (hsv[0] / 10f).toInt().coerceIn(0, binCount - 1)
                val weight = saturation.toDouble().pow(3.0) * (0.45 + 0.55 * value)
                val radians = Math.toRadians(hsv[0].toDouble())
                weights[bin] += weight
                hueSin[bin] += kotlin.math.sin(radians) * weight
                hueCos[bin] += kotlin.math.cos(radians) * weight
                saturationSum[bin] += saturation * weight
                valueSum[bin] += value * weight
            }
        }

        if (weights.sum() <= 0.0) return fallbackHex

        // Merge neighbouring hue bins to avoid abrupt changes at bucket boundaries.
        val dominant = (0 until binCount).maxByOrNull { index ->
            weights[(index - 1 + binCount) % binCount] +
                weights[index] * 2.2 +
                weights[(index + 1) % binCount]
        } ?: return fallbackHex
        val selected = listOf(
            (dominant - 1 + binCount) % binCount,
            dominant,
            (dominant + 1) % binCount
        )
        val totalWeight = selected.sumOf { weights[it] }
        if (totalWeight <= 0.0) return fallbackHex

        val sinTotal = selected.sumOf { hueSin[it] }
        val cosTotal = selected.sumOf { hueCos[it] }
        val hue = ((Math.toDegrees(kotlin.math.atan2(sinTotal, cosTotal)) + 360.0) % 360.0).toFloat()
        val saturation = (selected.sumOf { saturationSum[it] } / totalWeight).toFloat().coerceIn(0.52f, 0.94f)
        val value = (selected.sumOf { valueSum[it] } / totalWeight).toFloat().coerceIn(0.58f, 0.92f)

        android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)).toLong() and 0xFFFFFFFFL
    } catch (_: Exception) {
        fallbackHex
    } finally {
        scaled?.takeIf { it !== bitmap && !it.isRecycled }?.recycle()
    }
}

private fun splitLyricBackgroundVocal(text: String): Pair<String, String?> {
    val vocalPattern = Regex("""\(([^()]*)\)""")
    val vocals = vocalPattern.findAll(text).map { it.groupValues[1].trim() }
        .filter { it.isNotBlank() }.toList()
    // Parenthetical backing vocals are rendered on their own line. Remove the
    // punctuation separator left beside them as well, otherwise "(pony), boy"
    // becomes ", boy" and can produce doubled commas after normalization.
    val main = text.replace(vocalPattern, " ")
        .replace(Regex("""\s+([,，])"""), "$1")
        .replace(Regex("""([,，])\s*([,，])+"""), "$1")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
        .trimStart(',', '，')
        .replace(Regex("""\s+"""), " ")
        .trim()
    return main to vocals.takeIf { it.isNotEmpty() }?.joinToString(" ")
}

private fun parseLyricTimeMs(rawValue: String, parentStartMs: Long = 0L): Long? {
    val value = rawValue.trim()
    if (value.isEmpty()) return null
    val offset = Regex("""^(\d+(?:\.\d+)?)(h|m|s|ms)$""", RegexOption.IGNORE_CASE).matchEntire(value)
    if (offset != null) {
        val amount = offset.groupValues[1].toDoubleOrNull() ?: return null
        val unit = offset.groupValues[2].lowercase(Locale.ROOT)
        val millis = when (unit) {
            "h" -> amount * 3_600_000.0
            "m" -> amount * 60_000.0
            "s" -> amount * 1_000.0
            "ms" -> amount
            else -> return null
        }
        return parentStartMs + millis.toLong()
    }
    val clock = Regex("""^(?:(\d+):)?(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?$""").matchEntire(value)
        ?: return null
    val hours = clock.groupValues[1].toLongOrNull() ?: 0L
    val minutes = clock.groupValues[2].toLongOrNull() ?: 0L
    val seconds = clock.groupValues[3].toLongOrNull() ?: return null
    val fraction = clock.groupValues[4]
    val millis = when (fraction.length) {
        1 -> (fraction.toLongOrNull() ?: 0L) * 100L
        2 -> (fraction.toLongOrNull() ?: 0L) * 10L
        3 -> fraction.toLongOrNull() ?: 0L
        else -> 0L
    }
    return hours * 3_600_000L + minutes * 60_000L + seconds * 1_000L + millis
}

/** Parses TTML paragraphs and timestamped spans. It never assigns guessed word times. */
fun parseTtmlText(raw: String): List<LyricLine>? {
    if (!raw.trimStart().startsWith("<") || !raw.contains("<tt", ignoreCase = true)) return null

    return try {
        val parser = android.util.Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(raw))

        data class SpanFrame(
            val startMs: Long?,
            val isBackground: Boolean,
            val isAuxiliary: Boolean,
            val text: StringBuilder = StringBuilder()
        )

        val result = mutableListOf<LyricLine>()
        val spanStack = mutableListOf<SpanFrame>()
        var inParagraph = false
        var paragraphStartMs: Long? = null
        var mainText = StringBuilder()
        var backgroundText = StringBuilder()
        var paragraphWords = mutableListOf<LyricWord>()

        fun attribute(localName: String): String? {
            for (index in 0 until parser.attributeCount) {
                if (parser.getAttributeName(index).substringAfter(':') == localName) {
                    return parser.getAttributeValue(index)
                }
            }
            return null
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                    "p" -> {
                        inParagraph = true
                        paragraphStartMs = attribute("begin")?.let { parseLyricTimeMs(it) }
                        mainText = StringBuilder()
                        backgroundText = StringBuilder()
                        paragraphWords = mutableListOf()
                        spanStack.clear()
                    }
                    "span" -> if (inParagraph) {
                        val role = attribute("role")?.substringAfter(':')
                        val parent = spanStack.lastOrNull()
                        val isBackground = parent?.isBackground == true || role == "x-bg"
                        val isAuxiliary = parent?.isAuxiliary == true ||
                            role == "x-translation" || role == "x-roman"
                        val startMs = if (isBackground || isAuxiliary) {
                            null
                        } else {
                            attribute("begin")?.let { parseLyricTimeMs(it, paragraphStartMs ?: 0L) }
                        }
                        spanStack.add(SpanFrame(startMs, isBackground, isAuxiliary))
                    }
                }
                XmlPullParser.TEXT -> if (inParagraph) {
                    val piece = parser.text.orEmpty()
                    val activeSpan = spanStack.lastOrNull()
                    if (activeSpan?.isAuxiliary != true) {
                        if (activeSpan?.isBackground == true) {
                            backgroundText.append(piece)
                        } else {
                            mainText.append(piece)
                        }
                    }
                    activeSpan?.text?.append(piece)
                }
                XmlPullParser.END_TAG -> when (parser.name.substringAfter(':')) {
                    "span" -> if (inParagraph && spanStack.isNotEmpty()) {
                        val completed = spanStack.removeAt(spanStack.lastIndex)
                        if (completed.startMs != null &&
                            !completed.isBackground &&
                            !completed.isAuxiliary &&
                            completed.text.isNotBlank()
                        ) {
                            paragraphWords.add(
                                LyricWord(completed.startMs, completed.text.toString())
                            )
                        }
                    }
                    "p" -> if (inParagraph) {
                        val mainRaw = mainText.toString().replace(Regex("""\s+"""), " ").trim()
                        val explicitBackground = backgroundText.toString()
                            .replace(Regex("""\s+"""), " ").trim()
                        val (cleanMain, parentheticalBackground) =
                            splitLyricBackgroundVocal(mainRaw)
                        val cleanWords = paragraphWords.mapNotNull { word ->
                            val (wordText, _) = splitLyricBackgroundVocal(word.text)
                            wordText.takeIf { it.isNotBlank() }?.let { word.copy(text = it) }
                        }.sortedBy { it.timeMs }
                        val mergedBackground = listOfNotNull(
                            explicitBackground.takeIf { it.isNotBlank() },
                            parentheticalBackground
                        ).joinToString(" ").ifBlank { null }

                        if (cleanMain.isNotBlank() || !mergedBackground.isNullOrBlank()) {
                            result.add(
                                LyricLine(
                                    timeMs = paragraphStartMs ?: cleanWords.firstOrNull()?.timeMs ?: 0L,
                                    text = cleanMain,
                                    words = cleanWords,
                                    backgroundText = mergedBackground
                                )
                            )
                        }
                        inParagraph = false
                        spanStack.clear()
                    }
                }
            }
            event = parser.next()
        }
        result.takeIf { it.isNotEmpty() }?.sortedBy { it.timeMs }
    } catch (error: Exception) {
        android.util.Log.w("LyricsParser", "Could not parse TTML lyrics", error)
        null
    }
}

const val UNSYNCED_LYRICS_TIMESTAMP_MS: Long = Long.MAX_VALUE

fun parseLrcText(raw: String): List<LyricLine> {
    if (raw.isBlank()) return emptyList()
    parseTtmlText(raw)?.let { return it }
    val lines = mutableListOf<LyricLine>()
    val lineRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?](.*)""")
    val wordRegex = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>([^<]*)""")
    for (sourceLine in raw.lines()) {
        val match = lineRegex.find(sourceLine.trim()) ?: continue
        val min = match.groupValues[1].toLongOrNull() ?: 0L
        val sec = match.groupValues[2].toLongOrNull() ?: 0L
        val fraction = match.groupValues[3]
        val millis = when (fraction.length) {
            1 -> (fraction.toLongOrNull() ?: 0L) * 100L
            2 -> (fraction.toLongOrNull() ?: 0L) * 10L
            3 -> fraction.toLongOrNull() ?: 0L
            else -> 0L
        }
        val lineTime = min * 60_000L + sec * 1_000L + millis
        val content = match.groupValues[4].trim()
        val words = wordRegex.findAll(content).map { wordMatch ->
            val wordMin = wordMatch.groupValues[1].toLongOrNull() ?: 0L
            val wordSec = wordMatch.groupValues[2].toLongOrNull() ?: 0L
            val wordFraction = wordMatch.groupValues[3]
            val wordMillis = when (wordFraction.length) {
                1 -> (wordFraction.toLongOrNull() ?: 0L) * 100L
                2 -> (wordFraction.toLongOrNull() ?: 0L) * 10L
                3 -> wordFraction.toLongOrNull() ?: 0L
                else -> 0L
            }
            LyricWord(wordMin * 60_000L + wordSec * 1_000L + wordMillis, wordMatch.groupValues[4])
        }.toList()
        val cleanText = if (words.isNotEmpty()) content.replace(Regex("""<[^>]+>"""), "") else content
        val (mainText, backgroundText) = splitLyricBackgroundVocal(cleanText)
        // Keep empty timestamped rows: some LRC files use them to mark instrumental gaps.
        if (mainText.isNotBlank() || !backgroundText.isNullOrBlank() || content.isBlank()) {
            val mainWords = words.mapNotNull { word ->
                val (mainWord, _) = splitLyricBackgroundVocal(word.text)
                mainWord.takeIf { it.isNotBlank() }?.let { word.copy(text = it) }
            }
            lines.add(LyricLine(lineTime, mainText, mainWords, backgroundText))
        }
    }
    if (lines.isNotEmpty()) return lines.sortedBy { it.timeMs }
    // Plain lyrics have no synchronization metadata. Never fabricate timestamps:
    // doing so creates a fake karaoke highlight that drifts away from the recording.
    return raw.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
        val (mainText, backgroundText) = splitLyricBackgroundVocal(line)
        LyricLine(UNSYNCED_LYRICS_TIMESTAMP_MS, mainText, backgroundText = backgroundText)
    }
}

fun getOfflineLyricsFile(context: Context, artist: String, title: String): File {
    val dir = File(context.filesDir, "lyrics_offline")
    if (!dir.exists()) dir.mkdirs()
    val cleanArtist = safeMediaFileComponent(artist, 28, "Unknown artist")
    val cleanTitle = safeMediaFileComponent(title, 36, "Untitled")
    val suffix = stableMediaFileSuffix("$artist\n$title")
    return File(dir, "${cleanArtist}_${cleanTitle}_$suffix.lrc")
}

fun saveOfflineLyrics(context: Context, artist: String, title: String, lrcText: String) {
    try {
        val f = getOfflineLyricsFile(context, artist, title)
        f.writeText(lrcText)
    } catch (error: Throwable) { android.util.Log.w("MMP", "Could not save offline lyrics", error); Unit }
}

fun loadOfflineLyrics(context: Context, artist: String, title: String): String? {
    return try {
        val currentFile = getOfflineLyricsFile(context, artist, title)
        if (currentFile.exists() && currentFile.canRead()) return currentFile.readText()

        // Read the legacy ASCII/Cyrillic-only cache key once, then migrate it to
        // the Unicode-safe, collision-resistant filename on the next successful read.
        val dir = currentFile.parentFile ?: return null
        val rawLegacyName = "${artist}_$title".trim().take(60)
        val legacyName = rawLegacyName
            .replace(Regex("[^a-zA-Z0-9а-яА-ЯёЁ _-]"), "")
            .trim()
            .take(60)
        // Older filenames discarded Japanese, Chinese, accented, and many other
        // Unicode characters. Never migrate from a lossy key: several tracks could
        // have collapsed to the same empty or shortened filename.
        if (legacyName.isBlank() || legacyName != rawLegacyName) return null
        val legacyFile = File(dir, "$legacyName.lrc")
        if (!legacyFile.exists() || !legacyFile.canRead()) return null
        legacyFile.readText().also { legacyText ->
            runCatching { currentFile.writeText(legacyText) }
        }
    } catch (_: Throwable) { null }
}

fun applyOverridesToTrack(track: Track, overrides: Map<Long, TrackTagOverride>): Track {
    val ov = overrides[track.id] ?: return track
    return track.copy(
        title = ov.title.ifBlank { track.title },
        artist = ov.artist.ifBlank { track.artist },
        album = ov.album.ifBlank { track.album },
        customCoverUri = ov.coverUri ?: track.customCoverUri,
        customLyrics = ov.lyrics ?: track.customLyrics
    )
}

suspend fun fetchLyricsFromLrclib(
    artist: String,
    title: String,
    durationMs: Long,
    customQuery: String? = null
): String? = withContext(Dispatchers.IO) {
    try {
        val cleanArtist = if (artist.contains("Неизвестный", ignoreCase = true)) "" else artist.trim()
        val targetSec = (durationMs / 1000L).coerceAtLeast(1L)

        if (customQuery.isNullOrBlank() && cleanArtist.isNotEmpty()) {
            val exactUrl = "https://lrclib.net/api/get?artist_name=" +
                URLEncoder.encode(cleanArtist, "UTF-8") +
                "&track_name=" + URLEncoder.encode(title.trim(), "UTF-8") +
                "&duration=$targetSec"
            val conn = (URL(exactUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "MMP-Android/2.6")
            }
            if (conn.responseCode == 200) {
                val resp = conn.inputStream.bufferedReader().use { it.readText() }
                val obj = JSONObject(resp)
                val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                if (synced != null) return@withContext synced
                if (plain != null) return@withContext plain
            }
        }

        val query = customQuery?.takeIf { it.isNotBlank() } ?: "$cleanArtist $title".trim()
        val searchUrl = "https://lrclib.net/api/search?q=" + URLEncoder.encode(query, "UTF-8")
        val searchConn = (URL(searchUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("User-Agent", "MMP-Android/2.6")
        }
        if (searchConn.responseCode == 200) {
            val resp = searchConn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(resp)
            var bestSynced: String? = null
            var bestPlain: String? = null
            var minDiff = Long.MAX_VALUE

            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val dur = item.optLong("duration", 0L)
                val diff = abs(dur - targetSec)
                val synced = item.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                val plain = item.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }

                if (diff < minDiff && diff <= 3) {
                    minDiff = diff
                    if (synced != null) bestSynced = synced
                    if (plain != null) bestPlain = plain
                }
            }
            if (bestSynced != null) return@withContext bestSynced
            if (bestPlain != null) return@withContext bestPlain
        }
        null
    } catch (_: Throwable) {
        null
    }
}


fun selectArtistCoverTrack(artistTracks: List<Track>): Track? =
    artistTracks.firstOrNull { !it.customCoverUri.isNullOrBlank() } ?: artistTracks.firstOrNull()
