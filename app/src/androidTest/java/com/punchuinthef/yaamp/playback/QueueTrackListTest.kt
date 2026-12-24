package com.punchuinthef.yaamp.playback

import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class QueueTrackListTest {
    @get:Rule val compose = createComposeRule()

    private val entries = (0..99).map { index ->
        QueueEntry(index, MediaItem.Builder().setMediaId("duplicate")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Song").setArtist("Artist").build()).build())
    }
    private fun snapshot(current: Int, canSelect: Boolean = true) =
        QueueSnapshot(Timeline.EMPTY, entries, current, false, Player.REPEAT_MODE_OFF, canSelect)

    @Test fun openingAndReopeningQueueScrollsToActiveOccurrenceAndUpdatesHighlight() {
        val current = mutableStateOf(35)
        val visible = mutableStateOf(true)
        var tapped = -1
        compose.setContent {
            MaterialTheme {
                QueueTrackList(snapshot(current.value), visible.value, onSelect = {
                    tapped = it.mediaIndex
                    current.value = it.mediaIndex
                }, modifier = Modifier.height(280.dp))
            }
        }
        compose.onNodeWithTag("queue-track-35").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithTag("queue-track-list").performScrollToIndex(47)
        compose.onNodeWithTag("queue-track-47").assertIsNotSelected().performClick()
        compose.runOnIdle { assertEquals(47, tapped) }
        compose.onNodeWithTag("queue-track-47").assertIsSelected()

        compose.runOnIdle { visible.value = false }
        compose.onNodeWithTag("queue-track-list").performScrollToIndex(0)
        compose.runOnIdle { current.value = 73; visible.value = true }
        compose.onNodeWithTag("queue-track-73").assertIsDisplayed().assertIsSelected()
    }

    @Test fun unavailablePlayerCommandDisablesQueueSelection() {
        var tapped = -1
        compose.setContent {
            MaterialTheme {
                QueueTrackList(snapshot(0, canSelect = false), true,
                    onSelect = { tapped = it.mediaIndex }, modifier = Modifier.height(280.dp))
            }
        }
        compose.onNodeWithTag("queue-track-0").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(-1, tapped) }
    }
}
