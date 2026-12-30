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
    APPLE("Apple", "Интерфейс в стиле Apple Music: крупные обложки, динамический фон и лаконичное управление"),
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

        /**
         * Backward-compatible style migration. Saved themes and exported .mmpui
         * files created before the Apple redesign used LIQUID_GLASS as the enum key.
         */
        private fun parseVisualStyleName(name: String): LompeedVisualStyle? = when (name) {
            "LIQUID_GLASS" -> LompeedVisualStyle.APPLE
            else -> LompeedVisualStyle.entries.firstOrNull { it.name == name }
        }

        fun fromJson(jsonString: String): MMPThemeConfig? {
            return try {
                val root = JSONObject(jsonString)
                if (root.length() == 0) return null

                fun requiredObject(parent: JSONObject, key: String): JSONObject =
                    parent.optJSONObject(key) ?: throw IllegalArgumentException("Missing $key")

                fun requiredString(parent: JSONObject, key: String): String {
                    if (!parent.has(key) || parent.isNull(key)) throw IllegalArgumentException("Missing $key")
                    return parent.getString(key).trim().takeIf { it.isNotEmpty() }
                        ?: throw IllegalArgumentException("Empty $key")
                }

                fun requiredNumber(parent: JSONObject, key: String): Double {
                    if (!parent.has(key) || parent.isNull(key)) throw IllegalArgumentException("Missing $key")
                    val raw = parent.get(key)
                    val number = raw as? Number ?: throw IllegalArgumentException("Invalid $key")
                    return number.toDouble().takeIf { it.isFinite() }
                        ?: throw IllegalArgumentException("Non-finite $key")
                }

                fun requiredFloat(parent: JSONObject, key: String, minimum: Float, maximum: Float): Float {
                    val value = requiredNumber(parent, key)
                    if (value < minimum || value > maximum) throw IllegalArgumentException("Out of range $key")
                    return value.toFloat()
                }

                fun requiredInt(parent: JSONObject, key: String, minimum: Int, maximum: Int): Int {
                    val value = requiredNumber(parent, key)
                    if (value % 1.0 != 0.0 || value < minimum || value > maximum) {
                        throw IllegalArgumentException("Out of range $key")
                    }
                    return value.toInt()
                }

                fun requiredArgb(parent: JSONObject, key: String): Long {
                    val value = requiredNumber(parent, key)
                    if (value % 1.0 != 0.0 || value < 0.0 || value > 4294967295.0) {
                        throw IllegalArgumentException("Invalid ARGB $key")
                    }
                    return value.toLong()
                }

                if (root.has("format") && root.optString("format") != THEME_FORMAT) return null

                if (root.optString("format") == THEME_FORMAT) {
                    if (requiredInt(root, "schemaVersion", SCHEMA_VERSION, SCHEMA_VERSION) != SCHEMA_VERSION) return null
                    val theme = requiredObject(root, "theme")
                    val colors = requiredObject(root, "colors")
                    val shapes = requiredObject(root, "shapes")
                    val effects = requiredObject(root, "effects")
                    val navigation = requiredObject(root, "navigation")
                    val motion = requiredObject(root, "motion")
                    val typography = requiredObject(root, "typography")

                    val importedName = requiredString(theme, "name").takeIf { it.length <= 64 } ?: return null
                    val style = parseVisualStyleName(requiredString(theme, "style")) ?: return null
                    val mode = ThemeMode.entries.firstOrNull {
                        it.name == requiredString(theme, "mode")
                    } ?: return null

                    val navigationStyle = parseVisualStyleName(requiredString(navigation, "variant")) ?: return null
                    if (navigationStyle != style) return null
                    if (!navigation.has("expandSelected") || navigation.getBoolean("expandSelected") !=
                        (style == LompeedVisualStyle.EXPRESSIVE)
                    ) return null
                    val navigationDuration = requiredInt(navigation, "durationMs", 0, 1000)
                    val motionDuration = requiredInt(motion, "durationMs", 0, 1000)
                    if (navigationDuration != motionDuration) return null

                    return MMPThemeConfig(
                        themeName = importedName,
                        primaryHex = requiredArgb(colors, "primary"),
                        secondaryHex = requiredArgb(colors, "secondary"),
                        bgHex = requiredArgb(colors, "background"),
                        themeMode = mode,
                        visualStyle = style,
                        cornerRadiusDp = requiredFloat(shapes, "cornerRadiusDp", 8f, 36f),
                        blurIntensity = requiredFloat(effects, "blurIntensity", 0f, 32f),
                        glassBend = requiredFloat(effects, "glassBend", 0f, 1f),
                        glassDepth = requiredFloat(effects, "glassDepth", 0f, 1f),
                        glassDispersion = requiredFloat(effects, "glassDispersion", 0f, 0.2f),
                        glassZoom = requiredFloat(effects, "glassZoom", 1f, 1.2f),
                        rimShine = requiredFloat(effects, "rimShine", 0f, 1f),
                        motionScale = requiredFloat(motion, "scale", 0f, 2f),
                        motionDurationMs = motionDuration,
                        typographyScale = requiredFloat(typography, "scale", 0.8f, 1.3f)
                    )
                }

                // Legacy .mmpui files and saved_theme_v3 preferences remain importable.
                val requiredLegacyFields = listOf("themeName", "primaryHex", "secondaryHex", "bgHex")
                if (!requiredLegacyFields.all(root::has)) return null
                val legacyName = requiredString(root, "themeName").takeIf { it.length <= 64 } ?: return null
                val legacyStyleName = root.optString("visualStyle", LompeedVisualStyle.EXPRESSIVE.name)
                val legacyStyle = parseVisualStyleName(legacyStyleName) ?: return null
                val legacyModeName = root.optString("themeMode", ThemeMode.DARK.name)
                val legacyMode = ThemeMode.entries.firstOrNull { it.name == legacyModeName } ?: return null

                fun legacyFloat(key: String, default: Float, minimum: Float, maximum: Float): Float {
                    if (!root.has(key)) return default
                    val value = requiredNumber(root, key)
                    if (value < minimum || value > maximum) throw IllegalArgumentException("Out of range $key")
                    return value.toFloat()
                }

                MMPThemeConfig(
                    themeName = legacyName,
                    primaryHex = requiredArgb(root, "primaryHex"),
                    secondaryHex = requiredArgb(root, "secondaryHex"),
                    bgHex = requiredArgb(root, "bgHex"),
                    themeMode = legacyMode,
                    blurIntensity = legacyFloat("blurIntensity", 18f, 0f, 32f),
                    visualStyle = legacyStyle,
                    cornerRadiusDp = legacyFloat("cornerRadiusDp", 24f, 8f, 36f),
                    glassBend = legacyFloat("glassBend", 0.18f, 0f, 1f),
                    glassDepth = legacyFloat("glassDepth", 0.22f, 0f, 1f),
                    glassDispersion = legacyFloat("glassDispersion", 0.035f, 0f, 0.2f),
                    glassZoom = legacyFloat("glassZoom", 1.025f, 1f, 1.2f),
                    rimShine = legacyFloat("rimShine", 0.55f, 0f, 1f),
                    motionScale = legacyFloat("motionScale", 1f, 0f, 2f),
                    motionDurationMs = if (root.has("motionDurationMs")) {
                        val duration = requiredNumber(root, "motionDurationMs")
                        if (duration % 1.0 != 0.0 || duration < 0.0 || duration > 1000.0) return null
                        duration.toInt()
                    } else 220,
                    typographyScale = legacyFloat("typographyScale", 1f, 0.8f, 1.3f)
                )
            } catch (_: Exception) {
                null
            }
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