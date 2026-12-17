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

    @Test fun sameSongOnDifferentAlbums() {
        val files = mapOf(
            "Evanescence/Evanescence (Deluxe)/my heart is broken" to listOf("deluxe"),
            "Evanescence/Synthesis/my heart is broken" to listOf("synthesis")
        )
        assertEquals(listOf("deluxe"), findLyricsMatches("My Heart Is Broken.mp3", files, "Evanescence", "Evanescence (Deluxe)", "My Heart Is Broken"))
        assertEquals(listOf("synthesis"), findLyricsMatches("My Heart Is Broken.mp3", files, "Evanescence", "Synthesis", "My Heart Is Broken"))
    }

    @Test fun correctAlbumOutranksExactFilenameFromAnotherAlbum() {
        val files = mapOf(
            "Evanescence/Evanescence (Deluxe)/04 my heart is broken" to listOf("deluxe"),
            "Evanescence/Synthesis/08 my heart is broken" to listOf("synthesis")
        )
        assertEquals(listOf("synthesis"), findLyricsMatches("04 My Heart Is Broken.mp3", files, "Evanescence", "Synthesis", "My Heart Is Broken"))
    }

    @Test fun normalisedAlbumAndNestedDiscFolder() {
        val files = mapOf(
            "EVANESCENCE/SYNTHESIS/Disc 1/8 my heart is broken" to listOf("correct"),
            "Evanescence/Other/08 my heart is broken" to listOf("other")
        )
        assertEquals(listOf("correct"), findLyricsMatches("08 My Heart Is Broken.mp3", files, "Evanescence", " Synthesis ", "My Heart Is Broken"))
    }

    @Test fun albumArtistDisambiguatesIdenticalAlbumNames() {
        val files = mapOf(
            "Various Artists/Greatest Hits/song" to listOf("compilation"),
            "Different Artist/Greatest Hits/song" to listOf("other")
        )
        assertEquals(listOf("compilation"), findLyricsMatches("Song.mp3", files, "Track Artist", "Greatest Hits", "Song", "Various Artists"))
    }

    @Test fun sameAlbumDuplicatesRemainAmbiguous() {
        val files = mapOf("Artist/Album/song" to listOf("lrc", "txt"), "Artist/Other/song" to listOf("other"))
        assertEquals(setOf("lrc", "txt"), findLyricsMatches("Song.mp3", files, "Artist", "Album", "Song")?.toSet())
    }

    @Test fun flatLibraryFallbackRemainsAvailable() {
        assertEquals(listOf("flat"), findLyricsMatches("01 Song.mp3", mapOf("1 song" to listOf("flat")), "Artist", "Album", "Song"))
        assertNull(findLyricsMatches("01 Song.mp3", mapOf("2 song" to listOf("flat")), "Artist", "Album", "Song"))
    }

    @Test fun missingAlbumDoesNotGuessBetweenVersions() {
        val files = mapOf("Artist/Album A/song" to listOf("a"), "Artist/Album B/song" to listOf("b"))
        assertEquals(setOf("a", "b"), findLyricsMatches("Song.mp3", files, "Artist", "", "Song")?.toSet())
    }

    @Test fun titleFallbackDoesNotOverrideSameAlbumExactMatch() {
        val files = mapOf("Artist/Album/01 song" to listOf("exact"), "Artist/Album/02 song" to listOf("different"))
        assertEquals(listOf("exact"), findLyricsMatches("01 Song.mp3", files, "Artist", "Album", "Song"))
    }

    @Test fun albumOnlyFolderStillDisambiguates() {
        val files = mapOf("Album A/song" to listOf("a"), "Album B/song" to listOf("b"))
        assertEquals(listOf("b"), findLyricsMatches("Song.mp3", files, "Artist", "Album B", "Song"))
    }

    @Test fun artistFolderDisambiguatesWhenAlbumUnknown() {
        val files = mapOf("Artist A/Album/song" to listOf("a"), "Artist B/Album/song" to listOf("b"))
        assertEquals(listOf("a"), findLyricsMatches("Song.mp3", files, "Artist A"))
    }

    @Test fun titleOnlyFallbackNeverCrossesAlbums() {
        val files = mapOf("Artist/Other/02 song" to listOf("other"))
        assertNull(findLyricsMatches("01 Song.mp3", files, "Artist", "Album", "Song"))
    }

    @Test fun titleWithoutTrackPrefixMatchesInAlbum() {
        val files = mapOf("Artist/Album/song" to listOf("correct"), "Artist/Other/01 song" to listOf("other"))
        assertEquals(listOf("correct"), findLyricsMatches("01 Song.mp3", files, "Artist", "Album", "Song"))
    }
}
