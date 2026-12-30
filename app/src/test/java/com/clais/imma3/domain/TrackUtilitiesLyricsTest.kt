package com.clais.imma3.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackUtilitiesLyricsTest {
    @Test
    fun plainLyricsDoNotInventSynchronizationTimestamps() {
        val parsed = parseLrcText("First line\nSecond line\nThird line")
        assertEquals(3, parsed.size)
        assertTrue(parsed.all { it.timeMs == UNSYNCED_LYRICS_TIMESTAMP_MS })
    }

    @Test
    fun timestampedLyricsKeepTheirRealTimestamps() {
        val parsed = parseLrcText("[00:01.25]First line\n[00:03.50]Second line")
        assertEquals(listOf(1_250L, 3_500L), parsed.map { it.timeMs })
    }

    @Test
    fun generatedDownloadSuffixIsHiddenFromFallbackTrackTitles() {
        assertEquals(
            "Future Starts Now",
            stripGeneratedDownloadFileSuffix("Future Starts Now [a1b2c3d4e5f60718]")
        )
        assertEquals(
            "Future Starts Now",
            stripGeneratedDownloadFileSuffix("Future Starts Now [dQw4w9WgXcQ]")
        )
        assertEquals(
            "Future Starts Now [Live]",
            stripGeneratedDownloadFileSuffix("Future Starts Now [Live]")
        )
    }

    @Test
    fun japaneseOfflineLyricsNamesRemainDistinct() {
        val first = safeMediaFileComponent("坂本龍一", 28, "Unknown artist")
        val second = safeMediaFileComponent("坂本龍一", 36, "Untitled")
        assertEquals("坂本龍一", first)
        assertEquals("坂本龍一", second)
        assertTrue(stableMediaFileSuffix("坂本龍一\nasync").isNotBlank())
    }
}
