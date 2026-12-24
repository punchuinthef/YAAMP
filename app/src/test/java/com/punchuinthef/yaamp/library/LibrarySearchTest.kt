package com.punchuinthef.yaamp.library

import org.junit.Assert.*
import org.junit.Test

class LibrarySearchTest {
    @Test fun matchingIsCaseInsensitivePartialAndSupportsMultipleFields() {
        assertTrue(searchMatches("  eVaN  BroK  ", "Evanescence", "My Heart Is Broken"))
        assertTrue(searchMatches("album", "Album Artist"))
        assertFalse(searchMatches("missing", "Artist", "Song"))
        assertFalse(searchMatches("   ", "Anything"))
        assertFalse(searchMatches("artist missing", "Artist", "Song"))
    }

    @Test fun historyIsTrimmedDeduplicatedAndMostRecentFirst() {
        assertEquals(listOf("Other", "Album"), rememberSearch(listOf("Album", "other"), " Other "))
        assertEquals(listOf("Album"), removeSearch(listOf("Other", "Album"), "OTHER"))
        assertEquals(listOf("Album"), rememberSearch(listOf("Album"), " "))
        assertEquals(listOf("New", "0", "1"), rememberSearch((0..4).map { it.toString() }, "New", 3))
        assertEquals(20, rememberSearch((0..49).map { it.toString() }, "New").size)
    }
}
