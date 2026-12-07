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

    @Test fun apostropheAndUnderscore() {
        assertEquals(listOf("a"), findLyricsMatches("09 Things I_ll Never Say.mp3", mapOf("9 things i'll never say" to listOf("a"))))
    }
    @Test fun curlyApostropheAndWhitespace() {
        assertEquals(listOf("a"), findLyricsMatches("01 Don’t  Stop.mp3", mapOf("1 don't stop" to listOf("a"))))
    }
    @Test fun unicodeComposition() {
        assertEquals(listOf("a"), findLyricsMatches("01 Cafe\u0301.mp3", mapOf("1 café" to listOf("a"))))
    }
    @Test fun trackNumberMatchWinsOverPunctuationFallback() {
        assertEquals(listOf("a"), findLyricsMatches("01 I_ll.mp3", mapOf("1 i_ll" to listOf("a"), "1 i'll" to listOf("b"))))
    }
    @Test fun punctuationAmbiguityIsPreserved() {
        assertEquals(setOf("a", "b"), findLyricsMatches("01 I’ll.mp3", mapOf("1 i'll" to listOf("a"), "1 i_ll" to listOf("b")))?.toSet())
    }
    @Test fun unrelatedPunctuationIsNotRemoved() {
        assertNull(findLyricsMatches("01 A-B.mp3", mapOf("1 ab" to listOf("a"))))
    }
}
