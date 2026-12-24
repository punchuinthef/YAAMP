package com.punchuinthef.yaamp.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.punchuinthef.yaamp.library.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class GlobalSearchTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val navigationPrefs = instrumentation.targetContext.getSharedPreferences("yaamp_navigation", Context.MODE_PRIVATE)
    private val historyStore = SearchHistory(instrumentation.context)
    private val playlists = PlaylistStore(instrumentation.context)
    private var previousTab: Int? = null
    private var previousHistory: List<String> = emptyList()
    private var existingPlaylists: Set<String> = emptySet()
    private val request = mutableStateOf<Pair<Int, Long>?>(1 to 1L)

    @Before fun setup() {
        previousTab = if (navigationPrefs.contains("last_library_tab")) navigationPrefs.getInt("last_library_tab", 0) else null
        previousHistory = historyStore.read()
        existingPlaylists = playlists.playlists.value.map { it.id }.toSet()
        historyStore.write(emptyList())
    }

    @After fun cleanup() {
        val edit = navigationPrefs.edit()
        previousTab?.let { edit.putInt("last_library_tab", it) } ?: edit.remove("last_library_tab")
        edit.commit()
        historyStore.write(previousHistory)
        playlists.playlists.value.filter { it.id !in existingPlaylists }.forEach { playlists.delete(it.id) }
    }

    private fun track(id: Int, artist: String = "Performing Artist", albumArtist: String = "Album Artist",
        album: String = "Shared Album ${String.format(Locale.ROOT, "%03d", id)}", title: String = "Track $id") =
        Track(id.toLong(), Uri.parse("content://yaamp.test/$id"), title, artist, album, 180_000L,
            artistId = 10L, albumId = id.toLong(), albumArtist = albumArtist)

    private fun input() = compose.onNodeWithTag("global-search-input")
    private fun back() = compose.onNodeWithContentDescription("Back").performClick()
    private fun search() = compose.onNodeWithContentDescription("Search library").performClick()
    private fun resultsPosition(): Float = compose.onNodeWithTag("global-search-results")
        .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test fun indexMatchesTitlesPerformersAlbumArtistsAlbumsAndPlaylists() {
        val a = track(1, title = "Test Song")
        val b = track(2, artist = "Other Performer", title = "Another Song")
        val playlist = Playlist("test", "Road Trip", listOf(a.id))
        val index = LibrarySearchIndex(listOf(a, b), listOf(playlist))
        assertEquals(listOf(a), index.search("TEST SO", SearchCategory.SONGS).songs)
        assertEquals(listOf(a), index.search("performing artist", SearchCategory.SONGS).songs)
        assertEquals(listOf(a, b), index.search("ALBUM ARTIST", SearchCategory.SONGS).songs)
        assertEquals(1, index.search("Other Performer", SearchCategory.ARTISTS).artists.size)
        assertEquals(listOf(2L), index.search("Shared Album 002", SearchCategory.ALBUMS).albums.map { it.id })
        assertEquals(listOf(playlist), index.search("road tr", SearchCategory.PLAYLISTS).playlists)
        assertTrue(index.search("").isEmpty)
        assertTrue(index.search("no such track").isEmpty)
    }

    @Test fun albumResultReturnsToQueryFilterAndScrollAndOriginalLibraryTab() {
        val tracks = (0..99).map {
            track(it).copy(artistId = it.toLong(), albumArtist = String.format(Locale.ROOT, "Artist %03d", it))
        }
        compose.setContent {
            MaterialTheme {
                LibraryBrowser(tracks, true, { _, _ -> }, Modifier.fillMaxSize(), { _, _ -> },
                    navigationRequest = request.value, playlistStore = playlists, searchHistory = historyStore)
            }
        }
        val libraryList = compose.onNodeWithTag("library-root-1")
        libraryList.performScrollToIndex(40)
        val libraryPosition = libraryList.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue(libraryPosition > 0f)
        search()
        input().performTextInput("shared album")
        compose.onNode(hasText("Albums") and hasClickAction()).performClick()
        compose.onNodeWithTag("global-search-results").performScrollToIndex(61)
        val position = resultsPosition()
        assertTrue(position > 0f)
        compose.onNodeWithText("Shared Album 060").performClick()
        compose.onNodeWithTag("album-tracks-2-60").assertExists()
        back()
        input().assertTextContains("shared album")
        compose.onNode(hasText("Albums") and hasClickAction()).assertIsSelected()
        assertEquals(position, resultsPosition(), 0.01f)
        back()
        assertEquals(libraryPosition, libraryList.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value(), 0.01f)
        search()
        compose.onNodeWithText("shared album").assertExists()
        compose.onNodeWithContentDescription("Remove shared album").performClick()
        compose.onNodeWithText("shared album").assertDoesNotExist()
    }

    @Test fun artistPlaylistAndSongResultsUseExistingDestinationsAndPlayback() {
        val song = track(7, title = "Unique Song")
        val other = track(8, title = "Other Song")
        playlists.create("YAAMP Search Fixture", listOf(song.id))
        val playlist = playlists.playlists.value.last { it.name == "YAAMP Search Fixture" }
        var played: Track? = null
        var queue: List<Track> = emptyList()
        compose.setContent {
            MaterialTheme {
                LibraryBrowser(listOf(song, other), true, { list, selected -> queue = list; played = selected },
                    Modifier.fillMaxSize(), { _, _ -> }, navigationRequest = request.value,
                    playlistStore = playlists, searchHistory = historyStore)
            }
        }

        // Exercise the same navigation request used by the tablet's Ctrl+F shortcut.
        compose.runOnIdle { request.value = 6 to 2L }
        input().performTextInput("album artist")
        compose.onNode(hasText("Artists") and hasClickAction()).performClick()
        compose.onNodeWithText("Album Artist", substring = false).performClick()
        compose.onNodeWithTag("artist-grid-10").assertExists()
        back()
        input().assertTextContains("album artist")
        input().performTextReplacement("YAAMP Search Fixture")
        compose.onNode(hasText("Playlists") and hasClickAction()).performClick()
        compose.onNodeWithText("YAAMP Search Fixture").performClick()
        compose.onNodeWithTag("playlist-tracks-${playlist.id}").assertExists()
        back()
        input().assertTextContains("YAAMP Search Fixture")
        input().performTextReplacement("unique")
        compose.onNode(hasText("Songs") and hasClickAction()).performClick()
        compose.onNodeWithText("Unique Song").performClick()
        compose.runOnIdle {
            assertEquals(song, played)
            assertEquals(listOf(song), queue)
        }
        input().assertTextContains("unique")
        back()
        compose.onNodeWithTag("library-root-1").assertExists()
        search()
        compose.onNodeWithText("unique").assertExists()
        compose.onNodeWithText("Clear all").performClick()
        compose.onNodeWithText("unique").assertDoesNotExist()
        assertTrue(historyStore.read().isEmpty())
    }
}
