package com.clais.imma3.data.remote

import com.clais.imma3.domain.safeMediaFileComponent
import com.clais.imma3.domain.stableMediaFileSuffix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFileNamingTest {
    @Test
    fun sanitizerPreservesJapaneseCyrillicAndLatinLetters() {
        assertEquals(
            "坂本龍一 - музыка - music",
            safeMediaFileComponent("坂本龍一 / музыка - music", 80, "fallback")
        )
    }

    @Test
    fun sanitizerRemovesPathTraversalAndUnsafeSeparators() {
        val result = safeMediaFileComponent("../../安全な曲: remix", 80, "fallback")
        assertEquals("安全な曲 remix", result)
        assertTrue('/' !in result)
        assertTrue('\\' !in result)
        assertTrue(':' !in result)
    }

    @Test
    fun sanitizerUsesFallbackForEmptyOrUnsupportedNames() {
        assertEquals("Unknown track", safeMediaFileComponent("🔥🎧", 40, "Unknown track"))
        assertEquals("A", safeMediaFileComponent("A".repeat(100), 1, "fallback"))
    }

    @Test
    fun suffixIsStableAndSeparatesDifferentTrackSources() {
        val first = stableMediaFileSuffix("artist\ntitle\nsource-a")
        assertEquals(first, stableMediaFileSuffix("artist\ntitle\nsource-a"))
        assertNotEquals(first, stableMediaFileSuffix("artist\ntitle\nsource-b"))
        assertEquals(8, first.length)
    }
}
