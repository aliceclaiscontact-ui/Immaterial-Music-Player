package com.clais.imma3.data.remote

import android.util.Log
import com.clais.imma3.domain.normalizeArtistIdentity
import com.clais.imma3.domain.splitArtists
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Optional AMLL TTML lookup.
 *
 * AMLL indexes provider IDs for NetEase, QQ, Apple Music and Spotify, but also
 * exposes a title/artist search endpoint. Results are accepted only when the
 * returned metadata exactly matches the requested normalized title and artist.
 */
internal object AmllLyricsClient {
    private const val TAG = "AmllLyricsClient"
    private const val BASE_URL = "https://api.amll.dev"
    private val lyricsCache = ConcurrentHashMap<String, String>()

    suspend fun findExactLyrics(
        artist: String,
        title: String,
        album: String? = null
    ): String? = withContext(Dispatchers.IO) {
        val normalizedTitle = normalizeArtistIdentity(title)
        val requestedArtists = splitArtists(artist)
            .map(::normalizeArtistIdentity)
            .filter(String::isNotBlank)
            .toSet()
        if (normalizedTitle.isBlank() || requestedArtists.isEmpty()) return@withContext null

        val cacheKey = "$normalizedTitle|${requestedArtists.sorted().joinToString("|")}"
        lyricsCache[cacheKey]?.let { return@withContext it }

        try {
            val query = buildList {
                add("musicName=" + encode(title))
                add("artistName=" + encode(artist))
                add("pageSize=20")
            }.joinToString("&")

            val searchJson = requestJson("$BASE_URL/v1/lyrics/search?$query")
            if (searchJson.optInt("status") != 200) return@withContext null
            val items = searchJson.optJSONObject("data")?.optJSONArray("items")
                ?: return@withContext null

            val exactMatches = (0 until items.length()).mapNotNull { index ->
                val item = items.optJSONObject(index) ?: return@mapNotNull null
                val musicNames = item.optJSONArray("musicNames").asStringList()
                val artistNames = item.optJSONArray("artistNames").asStringList()
                    .map(::normalizeArtistIdentity)
                    .toSet()

                val titleMatches = musicNames.any { normalizeArtistIdentity(it) == normalizedTitle }
                val artistMatches = requestedArtists.any { it in artistNames }
                if (titleMatches && artistMatches) item else null
            }

            if (exactMatches.isEmpty()) return@withContext null

            val normalizedAlbum = normalizeArtistIdentity(album.orEmpty())
            val selected = exactMatches.maxWithOrNull(
                compareBy<JSONObject> {
                    if (normalizedAlbum.isNotBlank() &&
                        it.optJSONArray("albumNames").asStringList().any {
                            normalizeArtistIdentity(it) == normalizedAlbum
                        }
                    ) 1 else 0
                }.thenBy { it.optLong("createdAt", 0L) }
            ) ?: return@withContext null

            val id = selected.optLong("id", 0L)
            if (id <= 0L) return@withContext null

            val lyricJson = requestJson("$BASE_URL/v1/lyrics/get?id=$id")
            if (lyricJson.optInt("status") != 200) return@withContext null
            val ttml = lyricJson.optJSONObject("data")
                ?.optString("lyrics")
                ?.takeIf { it.isNotBlank() }
                ?: return@withContext null

            lyricsCache[cacheKey] = ttml
            ttml
        } catch (error: Exception) {
            Log.w(TAG, "AMLL TTML lookup failed; using the next lyrics provider", error)
            null
        }
    }

    private fun requestJson(url: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7_000
            readTimeout = 9_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Imma3/1.1 Android")
        }
        return try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IllegalStateException("AMLL API returned HTTP $status")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun org.json.JSONArray?.asStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            optString(index).takeIf { it.isNotBlank() }
        }
    }
}
