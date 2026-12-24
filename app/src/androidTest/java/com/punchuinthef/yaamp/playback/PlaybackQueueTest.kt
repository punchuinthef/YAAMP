package com.punchuinthef.yaamp.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackQueueTest {
    private fun item(id: String) = MediaItem.Builder().setMediaId(id)
        // No external music is needed: these tests assert immediate player timeline/command
        // state, not actual decoding or playback of an audio file.
        .setUri("file:///nonexistent-yaamp-test-$id")
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Track $id").build())
        .build()

    private fun withPlayer(block: (ExoPlayer) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var result: Result<Unit>? = null
        instrumentation.runOnMainSync {
            result = runCatching {
                val player = ExoPlayer.Builder(instrumentation.targetContext).build()
                try { block(player) } finally { player.release() }
            }
        }
        checkNotNull(result).getOrThrow()
    }

    private fun items(player: Player) =
        (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }

    @Test fun selectingDuplicateOccurrencePreservesQueueAndContinuesFromItsIndex() = withPlayer { player ->
        val duplicate = item("duplicate")
        val original = listOf(duplicate, item("second"), duplicate, item("last"))
        player.setMediaItems(original, 1, 0L)
        val snapshot = queueSnapshot(player)
        assertEquals(listOf(0, 1, 2, 3), snapshot.entries.map { it.mediaIndex })
        assertEquals(1, snapshot.activePosition)
        val entry = snapshot.entries.first { it.mediaIndex == 2 }
        assertTrue(playQueuedEntry(player, snapshot, entry))
        assertEquals(2, player.currentMediaItemIndex)
        assertEquals(3, player.nextMediaItemIndex)
        assertEquals(original, items(player))
        assertTrue(player.playWhenReady)
        assertEquals(0L, player.currentPosition)
    }

    @Test fun shuffleQueueShowsPlaybackOrderAndSelectionDoesNotReshuffle() = withPlayer { player ->
        val original = (0..3).map { item(it.toString()) }
        val order = listOf(2, 0, 3, 1)
        player.setMediaItems(original, 2, 0L)
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), 42L))
        player.shuffleModeEnabled = true
        val snapshot = queueSnapshot(player)
        assertEquals(order, snapshot.entries.map { it.mediaIndex })
        assertEquals(0, snapshot.activePosition)
        assertTrue(playQueuedEntry(player, snapshot, snapshot.entries[1]))
        assertEquals(0, player.currentMediaItemIndex)
        assertEquals(3, player.nextMediaItemIndex)
        assertEquals(original, items(player))
        assertEquals(order, queueSnapshot(player).entries.map { it.mediaIndex })
        assertTrue(player.shuffleModeEnabled)
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.seekTo(1, 0L)
        assertEquals(2, player.nextMediaItemIndex)
        assertEquals(order, queueSnapshot(player).entries.map { it.mediaIndex })
    }

    @Test fun repeatQueueWrapsExactlyOnceAndRepeatOffStopsAtEnd() = withPlayer { player ->
        val original = (0..3).map { item(it.toString()) }
        player.setMediaItems(original, 3, 0L)
        player.repeatMode = Player.REPEAT_MODE_OFF
        assertEquals(C.INDEX_UNSET, player.nextMediaItemIndex)

        player.repeatMode = nextRepeatMode(player.repeatMode)
        assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
        assertEquals(0, player.nextMediaItemIndex)
        val snapshot = queueSnapshot(player)
        assertEquals(listOf(0, 1, 2, 3), snapshot.entries.map { it.mediaIndex })
        assertEquals(3, snapshot.activePosition)
        player.seekToNextMediaItem()
        assertEquals(0, player.currentMediaItemIndex)
        assertEquals(original, items(player))

        player.repeatMode = nextRepeatMode(player.repeatMode)
        assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
        assertEquals(4, queueSnapshot(player).entries.size)
    }

    @Test fun emptyAndStaleQueuesCannotSeekToWrongItem() = withPlayer { player ->
        assertTrue(queueSnapshot(player).entries.isEmpty())
        player.setMediaItems(listOf(item("a"), item("b")), 0, 0L)
        val snapshot = queueSnapshot(player)
        player.addMediaItem(0, item("new"))
        val before = player.currentMediaItemIndex
        assertFalse(playQueuedEntry(player, snapshot, snapshot.entries[1]))
        assertEquals(before, player.currentMediaItemIndex)
        assertFalse(player.playWhenReady)
    }
}
