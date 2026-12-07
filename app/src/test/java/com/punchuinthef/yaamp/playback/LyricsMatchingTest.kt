package com.punchuinthef.yaamp.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsMatchingTest {
    @Test fun leadingZeros() {
        assertEquals(listOf("a"), findLyricsMatches("01 Losing Grip.mp3", mapOf("1 losing grip" to listOf("a"))))
        assertEquals(listOf("a"), findLyricsMatches("1 Losing Grip.mp3", mapOf("01 losing grip" to listOf("a"))))
    }
    @Test fun exactMatchWins() {
        assertEquals(listOf("a"), findLyricsMatches("01 Song.mp3", mapOf("01 song" to listOf("a"), "1 song" to listOf("b"))))
    }
    @Test fun ambiguousFallbackIsPreserved() {
        assertEquals(setOf("a", "b"), findLyricsMatches("01 Song.mp3", mapOf("1 song" to listOf("a"), "001 song" to listOf("b")))?.toSet())
    }
    @Test fun differentTrackNumbersDoNotMatch() {
        assertNull(findLyricsMatches("01 Song.mp3", mapOf("2 song" to listOf("a"))))
    }
    @Test fun caseInsensitiveExactMatch() {
        assertEquals(listOf("a"), findLyricsMatches("01 SONG.MP3", mapOf("01 song" to listOf("a"))))
    }
}
