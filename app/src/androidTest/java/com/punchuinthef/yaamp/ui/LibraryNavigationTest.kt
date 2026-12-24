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
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.punchuinthef.yaamp.library.PlaylistStore
import com.punchuinthef.yaamp.library.Track
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LibraryNavigationTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val navigationPrefs = instrumentation.targetContext.getSharedPreferences(
        "yaamp_navigation", Context.MODE_PRIVATE
    )
    private var previousTab: Int? = null
    private val request = mutableStateOf<Pair<Int, Long>?>(1 to 1L)

    @Before fun savePreference() {
        previousTab = if (navigationPrefs.contains("last_library_tab"))
            navigationPrefs.getInt("last_library_tab", 0) else null
    }

    @After fun restorePreference() {
        val edit = navigationPrefs.edit()
        previousTab?.let { edit.putInt("last_library_tab", it) } ?: edit.remove("last_library_tab")
        edit.commit()
    }

    private fun label(prefix: String, number: Int) =
        String.format(Locale.ROOT, "%s %03d", prefix, number)

    private fun track(artist: Int, album: Int, song: Int): Track {
        val albumId = artist * 1000L + album
        val id = albumId * 1000 + song
        return Track(id, Uri.parse("content://yaamp.test/$id"), label("Track", song),
            label("Artist", artist), label("Album", album), 180_000L,
            artistId = artist.toLong(), albumId = albumId, trackNumber = song)
    }

    private fun position(tag: String): Float {
        compose.waitForIdle()
        return compose.onNodeWithTag(tag).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
    }

    private fun scroll(tag: String, index: Int): Float {
        compose.onNodeWithTag(tag).performScrollToIndex(index)
        val result = position(tag)
        assertTrue("Expected $tag to scroll", result > 0f)
        return result
    }

    private fun back() = compose.onNodeWithContentDescription("Back").performClick()

    @Test fun nestedArtistAndAlbumRestoreTheirOwnScrollPositions() {
        val tracks = buildList {
            for (artist in 0..99) {
                if (artist == 60) {
                    for (album in 0..99) {
                        for (song in 0..(if (album == 60) 99 else 0)) add(track(artist, album, song))
                    }
                } else add(track(artist, 0, 0))
            }
        }
        compose.setContent {
            MaterialTheme {
                LibraryBrowser(tracks, true, { _, _ -> }, Modifier.fillMaxSize(),
                    { _, _ -> }, navigationRequest = request.value)
            }
        }

        val artists = scroll("library-root-1", 60)
        compose.onNodeWithText("Artist 060").performClick()
        val gridTag = "artist-grid-60"
        val albums = scroll(gridTag, 60)
        compose.onNodeWithText("Album 060").performClick()
        val trackTag = "album-tracks-1-60060"
        val songs = scroll(trackTag, 60)

        back()
        assertEquals(albums, position(gridTag), 0.01f)
        compose.onNodeWithText("Album 060").performClick()
        assertEquals(songs, position(trackTag), 0.01f)
        back()
        pressBack()
        assertEquals(artists, position("library-root-1"), 0.01f)

        // Leaving the library tab entirely should not discard its list state.
        compose.runOnIdle { request.value = 4 to 2L }
        compose.waitForIdle()
        compose.runOnIdle { request.value = 1 to 3L }
        assertEquals(artists, position("library-root-1"), 0.01f)
    }

    @Test fun rootAlbumGridRestoresAfterOpeningAlbum() {
        val tracks = (0..99).map { track(1, it, 0) }
        request.value = 2 to 1L
        compose.setContent {
            MaterialTheme {
                LibraryBrowser(tracks, true, { _, _ -> }, Modifier.fillMaxSize(),
                    { _, _ -> }, navigationRequest = request.value)
            }
        }
        val albums = scroll("root-album-grid", 60)
        compose.onNodeWithText("Album 060").performClick()
        back()
        assertEquals(albums, position("root-album-grid"), 0.01f)
    }

    @Test fun playlistRootAndTrackListRestoreTheirOwnScrollPositions() {
        // Use the instrumentation app's preferences, not the user's YAAMP playlists.
        val store = PlaylistStore(instrumentation.context)
        val tracks = (0..99).map { track(1, 1, it) }
        val prefix = UUID.randomUUID().toString()
        val before = store.playlists.value.map { it.id }.toSet()
        try {
            repeat(70) { store.create("$prefix $it", tracks.map { t -> t.id }) }
            val playlist = store.playlists.value.first { it.name == "$prefix 60" }
            compose.setContent {
                MaterialTheme {
                    PlaylistBrowser(tracks, store, true, { _, _ -> }, Modifier.fillMaxSize(), { _, _ -> })
                }
            }
            val root = scroll("playlist-root", store.playlists.value.indexOf(playlist))
            compose.onNodeWithText(playlist.name).performClick()
            val trackTag = "playlist-tracks-${playlist.id}"
            val songs = scroll(trackTag, 60)
            back()
            assertEquals(root, position("playlist-root"), 0.01f)
            compose.onNodeWithText(playlist.name).performClick()
            assertEquals(songs, position(trackTag), 0.01f)
        } finally {
            store.playlists.value.filter { it.id !in before }.forEach { store.delete(it.id) }
        }
    }
}
