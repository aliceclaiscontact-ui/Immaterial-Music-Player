package com.clais.imma3.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.json.JSONObject
import org.junit.Test

class LompeedThemeConfigTest {
    @Test
    fun defaultStyleIsExpressive() {
        assertEquals(LompeedVisualStyle.EXPRESSIVE, MMPThemeConfig().visualStyle)
    }

    @Test
    fun everyVisualStyleIsAvailable() {
        assertEquals(
            listOf("EXPRESSIVE", "APPLE", "MINIMALISM", "IOS_15"),
            LompeedVisualStyle.entries.map { it.name }
        )
    }

    @Test
    fun versionedThemeRoundTrips() {
        val original = MMPThemeConfig(
            themeName = "Glass test",
            primaryHex = 0xFF54D9E6,
            secondaryHex = 0xFF7188A8,
            bgHex = 0xFF0C1420,
            visualStyle = LompeedVisualStyle.APPLE,
            blurIntensity = 24f,
            glassBend = 0.42f,
            glassDepth = 0.7f,
            glassDispersion = 0.08f,
            glassZoom = 1.06f,
            rimShine = 0.8f,
            motionScale = 0.9f,
            motionDurationMs = 280,
            typographyScale = 1.12f
        )

        val restored = MMPThemeConfig.fromJson(original.toJson())
        assertNotNull(restored)
        assertEquals(original.visualStyle, restored!!.visualStyle)
        assertEquals(original.primaryHex, restored.primaryHex)
        assertEquals(original.bgHex, restored.bgHex)
        assertEquals(original.blurIntensity, restored.blurIntensity)
        assertEquals(original.glassBend, restored.glassBend)
        assertEquals(original.glassDepth, restored.glassDepth)
        assertEquals(original.motionDurationMs, restored.motionDurationMs)
        assertEquals(original.typographyScale, restored.typographyScale)
    }

    @Test
    fun liquidGlassSavedThemesMigrateToApple() {
        val oldVersionedTheme = MMPThemeConfig(
            themeName = "Old Glass",
            visualStyle = LompeedVisualStyle.APPLE
        ).toJson()
            .replace("\"APPLE\"", "\"LIQUID_GLASS\"")

        val restored = MMPThemeConfig.fromJson(oldVersionedTheme)
        assertNotNull(restored)
        assertEquals(LompeedVisualStyle.APPLE, restored!!.visualStyle)
        assertEquals("Old Glass", restored.themeName)
    }

    @Test
    fun legacyThemeStillImports() {
        val legacy = """
            {
              "themeName": "Ocean",
              "primaryHex": 4284661976,
              "secondaryHex": 4284741848,
              "bgHex": 4279571738,
              "themeMode": "LIGHT",
              "blurIntensity": 12.0
            }
        """.trimIndent()

        val restored = MMPThemeConfig.fromJson(legacy)
        assertNotNull(restored)
        assertEquals("Ocean", restored!!.themeName)
        assertEquals(ThemeMode.LIGHT, restored.themeMode)
        assertEquals(LompeedVisualStyle.EXPRESSIVE, restored.visualStyle)
        assertEquals(12f, restored.blurIntensity)
        assertEquals(1f, restored.typographyScale)
    }

    @Test
    fun emptyOrUnknownThemeIsRejected() {
        assertNull(MMPThemeConfig.fromJson("{}"))
        assertNull(MMPThemeConfig.fromJson("""{"format":"not-lompeed","schemaVersion":2}"""))
        assertNull(MMPThemeConfig.fromJson("{broken"))
    }

    @Test
    fun versionedThemeRejectsMissingRequiredSections() {
        val incomplete = """{
            "format":"lompeed-theme",
            "schemaVersion":2,
            "theme":{"name":"Broken","style":"EXPRESSIVE","mode":"DARK"},
            "colors":{"primary":4284960932,"secondary":4284636017,"background":4279505432}
        }"""
        assertNull(MMPThemeConfig.fromJson(incomplete))
    }

    @Test
    fun versionedThemeRejectsOutOfRangeValuesAndInvalidColors() {
        val valid = MMPThemeConfig().toJson()
        val invalidBlur = JSONObject(valid).apply {
            getJSONObject("effects").put("blurIntensity", 99.0)
        }.toString()
        assertNull(MMPThemeConfig.fromJson(invalidBlur))

        val invalidColor = JSONObject(valid).apply {
            getJSONObject("colors").put("primary", -1)
        }.toString()
        assertNull(MMPThemeConfig.fromJson(invalidColor))
    }

    @Test
    fun legacyThemeRejectsInvalidColorAndOutOfRangeValues() {
        val invalidColor = """{
            "themeName":"Bad",
            "primaryHex":-1,
            "secondaryHex":4284636017,
            "bgHex":4279505432
        }"""
        val invalidBlur = """{
            "themeName":"Bad",
            "primaryHex":4284960932,
            "secondaryHex":4284636017,
            "bgHex":4279505432,
            "blurIntensity":90
        }"""
        assertNull(MMPThemeConfig.fromJson(invalidColor))
        assertNull(MMPThemeConfig.fromJson(invalidBlur))
    }
}
