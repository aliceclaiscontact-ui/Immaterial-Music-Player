package com.clais.imma3.domain.model

import android.graphics.Bitmap
import android.net.Uri
import java.util.UUID
import org.json.JSONObject

enum class StreamingProvider(val title: String) {
    YOUTUBE_MUSIC("YouTube Music"),
    SOUNDCLOUD("SoundCloud")
}

enum class RepeatMode {
    OFF, ALL, ONE
}

enum class TrackSortMode(val label: String) {
    DATE_ADDED("Сначала новые"),
    TITLE("По названию (А-Я)"),
    ARTIST("По исполнителю"),
    DURATION("По длительности")
}

enum class ThemeMode(val label: String) {
    DARK("Тёмная"),
    LIGHT("Светлая"),
    ADAPTIVE("Adaptive"),
    ADAPTIVE_LIGHT("Adaptive Светлая")
}

enum class LompeedVisualStyle(
    val title: String,
    val description: String
) {
    EXPRESSIVE("Expressive", "Material 3 Expressive: живые формы и расширяющаяся навигация"),
    LIQUID_GLASS("Liquid Glass", "Полупрозрачные поверхности, световые грани и многослойное стекло"),
    MINIMALISM("Minimalism", "Минимум декора, чистая типографика и спокойные поверхности"),
    IOS_15("iOS 15", "Классическая эстетика iOS 15 с группированными карточками")
}

data class MMPThemeConfig(
    val themeName: String = "Lompeed Expressive",
    val primaryHex: Long = 0xFF6750A4,
    val secondaryHex: Long = 0xFF625B71,
    val bgHex: Long = 0xFF141218,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val blurIntensity: Float = 18f,
    val visualStyle: LompeedVisualStyle = LompeedVisualStyle.EXPRESSIVE,
    val cornerRadiusDp: Float = 24f,
    val glassBend: Float = 0.18f,
    val glassDepth: Float = 0.22f,
    val glassDispersion: Float = 0.035f,
    val glassZoom: Float = 1.025f,
    val rimShine: Float = 0.55f,
    val motionScale: Float = 1f,
    val motionDurationMs: Int = 220,
    val typographyScale: Float = 1f
) {
    fun toJson(): String {
        return JSONObject().apply {
            put("format", THEME_FORMAT)
            put("schemaVersion", SCHEMA_VERSION)
            put("theme", JSONObject().apply {
                put("name", themeName)
                put("style", visualStyle.name)
                put("mode", themeMode.name)
            })
            put("colors", JSONObject().apply {
                put("primary", primaryHex)
                put("secondary", secondaryHex)
                put("background", bgHex)
            })
            put("shapes", JSONObject().apply {
                put("cornerRadiusDp", cornerRadiusDp.toDouble())
            })
            put("effects", JSONObject().apply {
                put("blurIntensity", blurIntensity.toDouble())
                put("glassBend", glassBend.toDouble())
                put("glassDepth", glassDepth.toDouble())
                put("glassDispersion", glassDispersion.toDouble())
                put("glassZoom", glassZoom.toDouble())
                put("rimShine", rimShine.toDouble())
            })
            put("navigation", JSONObject().apply {
                put("variant", visualStyle.name)
                put("expandSelected", visualStyle == LompeedVisualStyle.EXPRESSIVE)
                put("durationMs", motionDurationMs)
            })
            put("motion", JSONObject().apply {
                put("scale", motionScale.toDouble())
                put("durationMs", motionDurationMs)
            })
            put("typography", JSONObject().apply {
                put("scale", typographyScale.toDouble())
            })
        }.toString(4)
    }

    companion object {
        const val THEME_FORMAT = "lompeed-theme"
        const val SCHEMA_VERSION = 2

        fun fromJson(jsonString: String): MMPThemeConfig? {
            return try {
                val root = JSONObject(jsonString)
                if (root.length() == 0) return null

                if (root.optString("format") == THEME_FORMAT) {
                    if (root.optInt("schemaVersion", -1) != SCHEMA_VERSION) return null
                    val theme = root.optJSONObject("theme") ?: return null
                    val colors = root.optJSONObject("colors") ?: return null
                    if (!theme.has("name") || !theme.has("style") || !theme.has("mode") ||
                        !colors.has("primary") || !colors.has("secondary") || !colors.has("background")
                    ) return null

                    val importedName = theme.optString("name").trim()
                    if (importedName.isBlank() || importedName.length > 64) return null
                    fun validArgb(key: String): Long? {
                        val raw = colors.opt(key)
                        val number = raw as? Number ?: return null
                        val value = number.toLong()
                        if (value < 0L || value > 0xFFFFFFFFL || number.toDouble() != value.toDouble()) return null
                        return value
                    }
                    val importedPrimary = validArgb("primary") ?: return null
                    val importedSecondary = validArgb("secondary") ?: return null
                    val importedBackground = validArgb("background") ?: return null

                    val styleName = theme.optString("style")
                    val style = LompeedVisualStyle.entries.firstOrNull { it.name == styleName } ?: return null
                    val modeName = theme.optString("mode")
                    val mode = ThemeMode.entries.firstOrNull { it.name == modeName } ?: return null
                    val shapes = root.optJSONObject("shapes") ?: JSONObject()
                    val effects = root.optJSONObject("effects") ?: JSONObject()
                    val motion = root.optJSONObject("motion") ?: JSONObject()
                    val typography = root.optJSONObject("typography") ?: JSONObject()

                    return MMPThemeConfig(
                        themeName = importedName,
                        primaryHex = importedPrimary,
                        secondaryHex = importedSecondary,
                        bgHex = importedBackground,
                        themeMode = mode,
                        visualStyle = style,
                        cornerRadiusDp = effectsafe(shapes, "cornerRadiusDp", 24f, 8f, 36f),
                        blurIntensity = effectsafe(effects, "blurIntensity", 18f, 0f, 32f),
                        glassBend = effectsafe(effects, "glassBend", 0.18f, 0f, 1f),
                        glassDepth = effectsafe(effects, "glassDepth", 0.22f, 0f, 1f),
                        glassDispersion = effectsafe(effects, "glassDispersion", 0.035f, 0f, 0.2f),
                        glassZoom = effectsafe(effects, "glassZoom", 1.025f, 1f, 1.2f),
                        rimShine = effectsafe(effects, "rimShine", 0.55f, 0f, 1f),
                        motionScale = effectsafe(motion, "scale", 1f, 0f, 2f),
                        motionDurationMs = motion.optInt("durationMs", 220).takeIf { it in 0..1000 } ?: return null,
                        typographyScale = effectsafe(typography, "scale", 1f, 0.8f, 1.3f)
                    )
                }

                // Legacy .mmpui files (and saved_theme_v3 preferences) remain importable.
                val requiredLegacyFields = listOf("themeName", "primaryHex", "secondaryHex", "bgHex")
                if (!requiredLegacyFields.all(root::has)) return null
                val styleName = root.optString("visualStyle", LompeedVisualStyle.EXPRESSIVE.name)
                val style = LompeedVisualStyle.entries.firstOrNull { it.name == styleName }
                    ?: LompeedVisualStyle.EXPRESSIVE
                val modeName = root.optString("themeMode", ThemeMode.DARK.name)
                val mode = ThemeMode.entries.firstOrNull { it.name == modeName } ?: ThemeMode.DARK

                MMPThemeConfig(
                    themeName = root.optString("themeName", "Lompeed Expressive"),
                    primaryHex = root.optLong("primaryHex"),
                    secondaryHex = root.optLong("secondaryHex"),
                    bgHex = root.optLong("bgHex"),
                    themeMode = mode,
                    blurIntensity = effectsafe(root, "blurIntensity", 18f, 0f, 32f),
                    visualStyle = style,
                    typographyScale = effectsafe(root, "typographyScale", 1f, 0.8f, 1.3f)
                )
            } catch (_: Exception) {
                null
            }
        }

        private fun effectsafe(
            json: JSONObject,
            key: String,
            fallback: Float,
            minimum: Float,
            maximum: Float
        ): Float {
            val value = json.optDouble(key, fallback.toDouble())
            return if (value.isFinite()) value.toFloat().coerceIn(minimum, maximum) else fallback
        }
    }
}

data class PlaylistItem(
    val name: String,
    val coverUri: String? = null,
    val trackIds: List<Long> = emptyList(),
    val description: String = "",
    val trackFilePaths: List<String> = emptyList(),
    val id: String = UUID.randomUUID().toString()
)

data class Track(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val mimeType: String,
    val sizeBytes: Long,
    val filePath: String = "",
    val folderPath: String = "",
    val folderName: String = "Память",
    val customCoverUri: String? = null,
    val customLyrics: String? = null,
    val dateAdded: Long = 0L
)

data class TrackTagOverride(
    val title: String,
    val artist: String,
    val album: String,
    val coverUri: String? = null,
    val lyrics: String? = null
)

data class LyricWord(
    val timeMs: Long,
    val text: String
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val backgroundText: String? = null
)

data class DetailedMetadata(
    val coverArt: Bitmap? = null,
    val bitrateKbps: String = "—",
    val sampleRateStr: String = "44.1 kHz",
    val formatName: String = "AUDIO",
    val lyrics: List<LyricLine> = emptyList()
)

data class DailyStatRecord(
    val artistSeconds: MutableMap<String, Int> = mutableMapOf(),
    val trackPlays: MutableMap<Long, Int> = mutableMapOf(),
    val totalListenedSeconds: Int = 0
)