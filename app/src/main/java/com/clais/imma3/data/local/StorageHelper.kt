package com.clais.imma3.data.local

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.clais.imma3.domain.model.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

object StorageHelper {
    fun getTodayDateString(): String = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())

    fun isOnboardingCompleted(prefs: SharedPreferences): Boolean {
        return prefs.getBoolean("onboarding_completed_v1", false)
    }

    fun setOnboardingCompleted(prefs: SharedPreferences, completed: Boolean) {
        prefs.edit().putBoolean("onboarding_completed_v1", completed).apply()
    }

    fun loadStreamingProvider(prefs: SharedPreferences): StreamingProvider {
        val raw = prefs.getString("active_streaming_provider", StreamingProvider.YOUTUBE_MUSIC.name)
        return StreamingProvider.entries.find { it.name == raw } ?: StreamingProvider.YOUTUBE_MUSIC
    }

    fun saveStreamingProvider(prefs: SharedPreferences, provider: StreamingProvider) {
        prefs.edit().putString("active_streaming_provider", provider.name).commit()
    }

    /**
     * Resets year-scoped counters synchronously before the stats ViewModel loads.
     * Returning whether a reset happened lets an already-retained ViewModel reload
     * instead of writing its stale in-memory snapshot back over the cleared data.
     */
    fun checkAndResetYearlyStats(prefs: SharedPreferences): Boolean {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val savedYear = prefs.getInt("stats_current_year", currentYear)
        if (currentYear > savedYear) {
            return prefs.edit()
                .putInt("stats_current_year", currentYear)
                .putInt("listened_seconds_total", 0)
                .remove("artist_listen_seconds")
                .remove("track_play_counts_all")
                .remove("daily_history_stats")
                .commit()
        }
        if (!prefs.contains("stats_current_year")) {
            prefs.edit().putInt("stats_current_year", currentYear).commit()
        }
        return false
    }

    fun getOrInitFirstLaunchDate(context: Context, prefs: SharedPreferences): String {
        checkAndResetYearlyStats(prefs)
        val existing = prefs.getString("first_launch_date_v2", null)
        if (!existing.isNullOrBlank()) return existing

        val dateStr = try {
            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val installTime = pkgInfo.firstInstallTime
            if (installTime > 0L) {
                SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(installTime))
            } else {
                getTodayDateString()
            }
        } catch (_: Throwable) {
            getTodayDateString()
        }
        prefs.edit().putString("first_launch_date_v2", dateStr).apply()
        return dateStr
    }

    fun saveLastPlayedState(prefs: SharedPreferences, track: Track, positionMs: Long) {
        val obj = JSONObject().apply {
            put("id", track.id)
            put("uri", track.uri.toString())
            put("title", track.title)
            put("artist", track.artist)
            put("album", track.album)
            put("durationMs", track.durationMs)
            put("mimeType", track.mimeType)
            put("sizeBytes", track.sizeBytes)
            put("filePath", track.filePath)
            put("folderPath", track.folderPath)
            put("folderName", track.folderName)
            if (track.customCoverUri != null) put("customCoverUri", track.customCoverUri)
            if (track.customLyrics != null) put("customLyrics", track.customLyrics)
            put("positionMs", positionMs)
        }
        prefs.edit().putString("last_played_track_state", obj.toString()).apply()
    }

    fun loadLastPlayedState(prefs: SharedPreferences): Pair<Track, Long>? {
        val raw = prefs.getString("last_played_track_state", null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val id = obj.getLong("id")
            val uriStr = obj.getString("uri")
            val trk = Track(
                id = id,
                uri = Uri.parse(uriStr),
                title = obj.optString("title", "Неизвестный трек"),
                artist = obj.optString("artist", "Неизвестный исполнитель"),
                album = obj.optString("album", "Без альбома"),
                durationMs = obj.optLong("durationMs", 0L),
                mimeType = obj.optString("mimeType", "audio/mpeg"),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                filePath = obj.optString("filePath", ""),
                folderPath = obj.optString("folderPath", ""),
                folderName = obj.optString("folderName", "Память"),
                customCoverUri = obj.optString("customCoverUri", "").ifBlank { null },
                customLyrics = obj.optString("customLyrics", "").ifBlank { null }
            )
            val pos = obj.optLong("positionMs", 0L)
            trk to pos
        } catch (_: Throwable) {
            null
        }
    }

    private fun encodeQueue(queue: List<Track>): String {
        val arr = JSONArray()
        queue.forEach { track ->
            arr.put(JSONObject().apply {
                put("id", track.id)
                put("uri", track.uri.toString())
                put("title", track.title)
                put("artist", track.artist)
                put("album", track.album)
                put("durationMs", track.durationMs)
                put("mimeType", track.mimeType)
                put("sizeBytes", track.sizeBytes)
                put("filePath", track.filePath)
                put("folderPath", track.folderPath)
                put("folderName", track.folderName)
                if (track.customCoverUri != null) put("customCoverUri", track.customCoverUri)
                if (track.customLyrics != null) put("customLyrics", track.customLyrics)
            })
        }
        return arr.toString()
    }

    private fun decodeQueue(raw: String): List<Track> {
        val tracks = mutableListOf<Track>()
        val arr = JSONArray(raw)
        for (index in 0 until arr.length()) {
            val obj = arr.getJSONObject(index)
            val uri = obj.optString("uri", "")
            if (uri.isBlank()) continue
            tracks.add(
                Track(
                    id = obj.optLong("id"),
                    uri = Uri.parse(uri),
                    title = obj.optString("title", "Неизвестный трек"),
                    artist = obj.optString("artist", "Неизвестный исполнитель"),
                    album = obj.optString("album", "Без альбома"),
                    durationMs = obj.optLong("durationMs", 0L),
                    mimeType = obj.optString("mimeType", "audio/mpeg"),
                    sizeBytes = obj.optLong("sizeBytes", 0L),
                    filePath = obj.optString("filePath", ""),
                    folderPath = obj.optString("folderPath", ""),
                    folderName = obj.optString("folderName", "Память"),
                    customCoverUri = obj.optString("customCoverUri", "").ifBlank { null },
                    customLyrics = obj.optString("customLyrics", "").ifBlank { null }
                )
            )
        }
        return tracks
    }

    private fun saveQueueToKey(prefs: SharedPreferences, key: String, queue: List<Track>) {
        prefs.edit().putString(key, encodeQueue(queue)).apply()
    }

    private fun loadQueueFromKey(prefs: SharedPreferences, key: String): List<Track> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            decodeQueue(raw)
        } catch (error: Throwable) {
            android.util.Log.w("MMP", "Could not decode legacy queue key=$key", error)
            emptyList()
        }
    }

    private fun saveQueueToFile(context: Context, fileName: String, queue: List<Track>): Boolean {
        val atomicFile = android.util.AtomicFile(File(context.filesDir, fileName))
        return try {
            val output = atomicFile.startWrite()
            try {
                output.write(encodeQueue(queue).toByteArray(Charsets.UTF_8))
                atomicFile.finishWrite(output)
                true
            } catch (error: Throwable) {
                atomicFile.failWrite(output)
                throw error
            }
        } catch (error: Throwable) {
            // If file persistence fails, prefer the SharedPreferences fallback on
            // the next read rather than an older atomic-file snapshot.
            runCatching { atomicFile.delete() }
            android.util.Log.w("MMP", "Could not persist queue file=$fileName", error)
            false
        }
    }

    private fun loadQueueFromFile(context: Context, fileName: String): List<Track>? {
        val atomicFile = android.util.AtomicFile(File(context.filesDir, fileName))
        return try {
            // Always use openRead(): AtomicFile restores its backup after an
            // interrupted write, even when the base file is temporarily absent.
            val raw = atomicFile.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            decodeQueue(raw)
        } catch (_: java.io.FileNotFoundException) {
            null
        } catch (error: Throwable) {
            android.util.Log.w("MMP", "Could not decode queue file=$fileName; trying legacy preferences", error)
            null
        }
    }

    private fun saveQueue(
        context: Context,
        prefs: SharedPreferences,
        legacyKey: String,
        fileName: String,
        queue: List<Track>
    ) {
        if (saveQueueToFile(context, fileName, queue)) {
            prefs.edit().remove(legacyKey).apply()
        } else {
            // Keep the previous persistence path as a fallback if storage is unavailable.
            saveQueueToKey(prefs, legacyKey, queue)
        }
    }

    private fun loadQueue(
        context: Context,
        prefs: SharedPreferences,
        legacyKey: String,
        fileName: String
    ): List<Track> {
        loadQueueFromFile(context, fileName)?.let { return it }

        // One-time migration from the previous SharedPreferences representation.
        val legacy = loadQueueFromKey(prefs, legacyKey)
        if (saveQueueToFile(context, fileName, legacy)) {
            prefs.edit().remove(legacyKey).apply()
        }
        return legacy
    }

    fun saveLastQueue(context: Context, prefs: SharedPreferences, queue: List<Track>) =
        saveQueue(context, prefs, "last_saved_queue_v1", "last_saved_queue_v2.json", queue)

    fun loadLastQueue(context: Context, prefs: SharedPreferences): List<Track> =
        loadQueue(context, prefs, "last_saved_queue_v1", "last_saved_queue_v2.json")

    fun saveUnshuffledQueue(context: Context, prefs: SharedPreferences, queue: List<Track>) =
        saveQueue(context, prefs, "unshuffled_queue_v1", "unshuffled_queue_v2.json", queue)

    fun loadUnshuffledQueue(context: Context, prefs: SharedPreferences): List<Track> =
        loadQueue(context, prefs, "unshuffled_queue_v1", "unshuffled_queue_v2.json")

    fun clearUnshuffledQueue(context: Context, prefs: SharedPreferences) {
        runCatching {
            android.util.AtomicFile(File(context.filesDir, "unshuffled_queue_v2.json")).delete()
        }
        prefs.edit().remove("unshuffled_queue_v1").apply()
    }

    fun saveDeviceLibraryCache(context: Context, tracks: List<Track>) {
        val atomicFile = android.util.AtomicFile(File(context.filesDir, "device_library_cache_v1.json"))
        try {
            val array = JSONArray()
            tracks.forEach { track ->
                array.put(JSONObject().apply {
                    put("id", track.id)
                    put("uri", track.uri.toString())
                    put("title", track.title)
                    put("artist", track.artist)
                    put("album", track.album)
                    put("durationMs", track.durationMs)
                    put("mimeType", track.mimeType)
                    put("sizeBytes", track.sizeBytes)
                    put("filePath", track.filePath)
                    put("folderPath", track.folderPath)
                    put("folderName", track.folderName)
                    put("dateAdded", track.dateAdded)
                    if (track.customCoverUri != null) put("customCoverUri", track.customCoverUri)
                    if (track.customLyrics != null) put("customLyrics", track.customLyrics)
                })
            }
            val output = atomicFile.startWrite()
            try {
                output.write(array.toString().toByteArray(Charsets.UTF_8))
                atomicFile.finishWrite(output)
            } catch (_: Throwable) {
                atomicFile.failWrite(output)
            }
        } catch (_: Throwable) {
            // The in-memory library remains usable if disk caching is temporarily unavailable.
        }
    }

    fun loadDeviceLibraryCache(context: Context): List<Track> {
        val atomicFile = android.util.AtomicFile(File(context.filesDir, "device_library_cache_v1.json"))
        return try {
            val raw = atomicFile.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            val array = JSONArray(raw)
            val tracks = mutableListOf<Track>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val uri = item.optString("uri", "")
                if (uri.isBlank()) continue
                tracks.add(
                    Track(
                        id = item.optLong("id"),
                        uri = Uri.parse(uri),
                        title = item.optString("title", "Неизвестный трек"),
                        artist = item.optString("artist", "Неизвестный исполнитель"),
                        album = item.optString("album", "Без альбома"),
                        durationMs = item.optLong("durationMs", 0L),
                        mimeType = item.optString("mimeType", "audio/mpeg"),
                        sizeBytes = item.optLong("sizeBytes", 0L),
                        filePath = item.optString("filePath", ""),
                        folderPath = item.optString("folderPath", ""),
                        folderName = item.optString("folderName", "Music"),
                        customCoverUri = item.optString("customCoverUri", "").ifBlank { null },
                        customLyrics = item.optString("customLyrics", "").ifBlank { null },
                        dateAdded = item.optLong("dateAdded", 0L)
                    )
                )
            }
            tracks
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveTheme(prefs: SharedPreferences, config: MMPThemeConfig) {
        prefs.edit().putString("saved_theme_v3", config.toJson()).apply()
    }

    fun loadTheme(prefs: SharedPreferences): MMPThemeConfig {
        val stored = MMPThemeConfig.fromJson(prefs.getString("saved_theme_v3", null) ?: "") ?: MMPThemeConfig()
        val isUntouchedLegacyDefault =
            stored.themeName == "Expressive Pink" &&
            stored.primaryHex == 0xFFFF66C4L &&
            stored.secondaryHex == 0xFF7B61FFL &&
            stored.bgHex == 0xFF0D0D12L
        val isGeneratedPurpleImmaDefault =
            stored.themeName == "Imma U1" &&
            stored.primaryHex == 0xFFD9A1FAL &&
            stored.secondaryHex == 0xFFAD86E8L &&
            stored.bgHex == 0xFF2A1040L
        val isUntouchedImmaOneDefault =
            stored.themeName == "Imma 1" &&
            stored.primaryHex == 0xFF79D6C3L &&
            stored.secondaryHex == 0xFF4EAA9AL &&
            stored.bgHex == 0xFF15191DL

        return if (isUntouchedLegacyDefault || isGeneratedPurpleImmaDefault || isUntouchedImmaOneDefault) {
            stored.copy(
                themeName = "Lompeed Expressive",
                primaryHex = 0xFF6750A4L,
                secondaryHex = 0xFF625B71L,
                bgHex = 0xFF141218L
            ).also { migrated -> saveTheme(prefs, migrated) }
        } else stored
    }

    fun saveMinDurationSec(prefs: SharedPreferences, sec: Int) {
        prefs.edit().putInt("min_track_duration_sec", sec.coerceIn(5, 60)).apply()
    }

    fun loadMinDurationSec(prefs: SharedPreferences): Int {
        return prefs.getInt("min_track_duration_sec", 10).coerceIn(5, 60)
    }

    fun saveExcludedFolders(prefs: SharedPreferences, folders: Set<String>) {
        val arr = JSONArray()
        folders.forEach { arr.put(it) }
        prefs.edit().putString("excluded_folders_json", arr.toString()).apply()
    }

    fun loadExcludedFolders(prefs: SharedPreferences): Set<String> {
        return try {
            val arr = JSONArray(prefs.getString("excluded_folders_json", "[]") ?: "[]")
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        } catch (_: Exception) { emptySet() }
    }

    private fun encodeTagOverrides(map: Map<Long, TrackTagOverride>): String {
        val root = JSONObject()
        map.forEach { (id, override) ->
            root.put(id.toString(), JSONObject().apply {
                put("title", override.title)
                put("artist", override.artist)
                put("album", override.album)
                if (override.coverUri != null) put("coverUri", override.coverUri)
                if (override.lyrics != null) put("lyrics", override.lyrics)
            })
        }
        return root.toString()
    }

    private fun decodeTagOverrides(raw: String): Map<Long, TrackTagOverride> {
        val root = JSONObject(raw)
        val map = mutableMapOf<Long, TrackTagOverride>()
        root.keys().forEach { key ->
            key.toLongOrNull()?.let { id ->
                val obj = root.getJSONObject(key)
                map[id] = TrackTagOverride(
                    title = obj.optString("title", ""),
                    artist = obj.optString("artist", ""),
                    album = obj.optString("album", ""),
                    coverUri = obj.optString("coverUri", "").ifBlank { null },
                    lyrics = obj.optString("lyrics", "").ifBlank { null }
                )
            }
        }
        return map
    }

    private fun saveTagOverridesToFile(context: Context, raw: String): Boolean {
        val atomicFile = android.util.AtomicFile(File(context.filesDir, "track_tag_overrides_v2.json"))
        return try {
            val output = atomicFile.startWrite()
            try {
                output.write(raw.toByteArray(Charsets.UTF_8))
                atomicFile.finishWrite(output)
                true
            } catch (error: Throwable) {
                atomicFile.failWrite(output)
                throw error
            }
        } catch (error: Throwable) {
            runCatching { atomicFile.delete() }
            android.util.Log.w("MMP", "Could not save track tag overrides", error)
            false
        }
    }

    fun saveTagOverrides(context: Context, prefs: SharedPreferences, map: Map<Long, TrackTagOverride>) {
        val raw = encodeTagOverrides(map)
        if (saveTagOverridesToFile(context, raw)) {
            prefs.edit().remove("track_tag_overrides").apply()
        } else {
            // Retain the previous format as a fallback if file storage is unavailable.
            prefs.edit().putString("track_tag_overrides", raw).apply()
        }
    }

    fun loadTagOverrides(context: Context, prefs: SharedPreferences): Map<Long, TrackTagOverride> {
        val atomicFile = android.util.AtomicFile(File(context.filesDir, "track_tag_overrides_v2.json"))
        val fileRaw = try {
            atomicFile.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: java.io.FileNotFoundException) {
            null
        } catch (error: Throwable) {
            android.util.Log.w("MMP", "Could not read track tag override file; trying legacy preferences", error)
            null
        }
        if (fileRaw != null) {
            return try {
                decodeTagOverrides(fileRaw)
            } catch (error: Throwable) {
                android.util.Log.w("MMP", "Could not decode track tag override file", error)
                emptyMap()
            }
        }

        val legacyRaw = prefs.getString("track_tag_overrides", null) ?: return emptyMap()
        val legacy = try {
            decodeTagOverrides(legacyRaw)
        } catch (error: Throwable) {
            android.util.Log.w("MMP", "Could not decode legacy track tag overrides", error)
            emptyMap()
        }
        if (saveTagOverridesToFile(context, legacyRaw)) {
            prefs.edit().remove("track_tag_overrides").apply()
        }
        return legacy
    }

    fun saveTrackPlayCounts(prefs: SharedPreferences, counts: Map<Long, Int>) {
        val obj = JSONObject()
        counts.forEach { (k, v) -> obj.put(k.toString(), v) }
        prefs.edit().putString("track_play_counts_all", obj.toString()).apply()
    }

    fun loadTrackPlayCounts(prefs: SharedPreferences): Map<Long, Int> {
        return try {
            val obj = JSONObject(prefs.getString("track_play_counts_all", "{}") ?: "{}")
            val map = mutableMapOf<Long, Int>()
            obj.keys().forEach { key ->
                key.toLongOrNull()?.let { id -> map[id] = obj.optInt(key, 0) }
            }
            map
        } catch (_: Exception) { emptyMap() }
    }

    fun saveArtistSeconds(prefs: SharedPreferences, secondsMap: Map<String, Int>) {
        val obj = JSONObject()
        secondsMap.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("artist_listen_seconds", obj.toString()).apply()
    }

    fun loadArtistSeconds(prefs: SharedPreferences): Map<String, Int> {
        return try {
            val obj = JSONObject(prefs.getString("artist_listen_seconds", "{}") ?: "{}")
            val map = mutableMapOf<String, Int>()
            obj.keys().forEach { key -> map[key] = obj.optInt(key, 0) }
            map
        } catch (e: Exception) { emptyMap() }
    }

    fun saveDailyStats(prefs: SharedPreferences, stats: Map<String, DailyStatRecord>) {
        val root = JSONObject()
        stats.forEach { (date, record) ->
            val dateObj = JSONObject()
            val artObj = JSONObject()
            record.artistSeconds.forEach { (a, s) -> artObj.put(a, s) }
            val trkObj = JSONObject()
            record.trackPlays.forEach { (id, c) -> trkObj.put(id.toString(), c) }
            dateObj.put("artists", artObj)
            dateObj.put("tracks", trkObj)
            dateObj.put("totalSeconds", record.totalListenedSeconds)
            root.put(date, dateObj)
        }
        prefs.edit().putString("daily_history_stats", root.toString()).apply()
    }

    fun loadDailyStats(prefs: SharedPreferences): MutableMap<String, DailyStatRecord> {
        return try {
            val root = JSONObject(prefs.getString("daily_history_stats", "{}") ?: "{}")
            val result = mutableMapOf<String, DailyStatRecord>()
            root.keys().forEach { date ->
                val dObj = root.getJSONObject(date)
                val artMap = mutableMapOf<String, Int>()
                val trkMap = mutableMapOf<Long, Int>()
                dObj.optJSONObject("artists")?.let { aObj -> aObj.keys().forEach { k -> artMap[k] = aObj.optInt(k, 0) } }
                dObj.optJSONObject("tracks")?.let { tObj -> tObj.keys().forEach { k -> k.toLongOrNull()?.let { id -> trkMap[id] = tObj.optInt(k, 0) } } }
                val fallbackTotal = artMap.values.maxOrNull() ?: 0
                result[date] = DailyStatRecord(artMap, trkMap, dObj.optInt("totalSeconds", fallbackTotal))
            }
            result
        } catch (e: Exception) { mutableMapOf() }
    }

    fun savePlaylists(prefs: SharedPreferences, list: List<PlaylistItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("name", item.name)
            if (item.coverUri != null) obj.put("coverUri", item.coverUri)
            obj.put("description", item.description)
            val idsArr = JSONArray()
            item.trackIds.forEach { idsArr.put(it) }
            obj.put("trackIds", idsArr)
            val pathsArr = JSONArray()
            item.trackFilePaths.forEach { pathsArr.put(it) }
            obj.put("trackFilePaths", pathsArr)
            arr.put(obj)
        }
        prefs.edit().putString("user_playlists_v3", arr.toString()).commit()
    }

    fun loadPlaylists(prefs: SharedPreferences): List<PlaylistItem> {
        return try {
            val arr = JSONArray(prefs.getString("user_playlists_v3", "[]") ?: "[]")
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val uri = obj.optString("coverUri", "").ifBlank { null }
                val desc = obj.optString("description", "")
                val idsArr = obj.optJSONArray("trackIds")
                val ids = if (idsArr != null) (0 until idsArr.length()).map { idx -> idsArr.getLong(idx) } else emptyList()
                val pathsArr = obj.optJSONArray("trackFilePaths")
                val paths = if (pathsArr != null) (0 until pathsArr.length()).map { idx -> pathsArr.getString(idx) } else emptyList()
                PlaylistItem(
                    name = obj.optString("name", "Плейлист"),
                    coverUri = uri,
                    trackIds = ids,
                    description = desc,
                    trackFilePaths = paths,
                    id = obj.optString("id", "").ifBlank { java.util.UUID.randomUUID().toString() }
                )
            }.also { loaded ->
                // Persist generated IDs for playlists created by an older app version.
                if ((0 until arr.length()).any { arr.getJSONObject(it).optString("id", "").isBlank() }) {
                    savePlaylists(prefs, loaded)
                }
            }
        } catch (e: Exception) { emptyList() }
    }

    fun saveSoundCloudTracks(prefs: SharedPreferences, tracks: List<Track>) {
        val arr = JSONArray()
        tracks.forEach { t ->
            val obj = JSONObject()
            obj.put("id", t.id)
            obj.put("uri", t.uri.toString())
            obj.put("title", t.title)
            obj.put("artist", t.artist)
            obj.put("album", t.album)
            obj.put("durationMs", t.durationMs)
            obj.put("customCoverUri", t.customCoverUri ?: "")
            obj.put("filePath", t.filePath)
            arr.put(obj)
        }
        prefs.edit().putString("saved_sc_tracks_v1", arr.toString()).apply()
    }

    fun loadSoundCloudTracks(prefs: SharedPreferences): List<Track> {
        val raw = prefs.getString("saved_sc_tracks_v1", null) ?: return emptyList()
        val list = mutableListOf<Track>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val fp = o.optString("filePath", "").ifBlank { o.optString("uri") }
                list.add(
                    Track(
                        id = o.optLong("id"),
                        uri = Uri.parse(o.optString("uri")),
                        title = o.optString("title", "Online Track"),
                        artist = o.optString("artist", "Streaming"),
                        album = o.optString("album", "Streaming"),
                        durationMs = o.optLong("durationMs", 0L),
                        mimeType = "audio/mpeg",
                        sizeBytes = 0L,
                        filePath = fp,
                        folderPath = "Streaming",
                        folderName = o.optString("album", "Streaming"),
                        customCoverUri = o.optString("customCoverUri").takeIf { it.isNotBlank() }
                    )
                )
            }
        } catch (error: Throwable) { android.util.Log.w("MMP", "Could not decode saved online track", error); Unit }
        return list
    }
}