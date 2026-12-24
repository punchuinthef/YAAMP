package com.punchuinthef.yaamp.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline

// Media IDs are not unique when a song appears more than once in a playlist.
// Keep the actual timeline index for every occurrence.
internal data class QueueEntry(val mediaIndex: Int, val item: MediaItem)

internal data class QueueSnapshot(
    val timeline: Timeline,
    val entries: List<QueueEntry>,
    val currentIndex: Int,
    val shuffle: Boolean,
    val repeatMode: Int,
    val canSelect: Boolean
) {
    val activePosition: Int get() = entries.indexOfFirst { it.mediaIndex == currentIndex }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun queueSnapshot(player: Player): QueueSnapshot {
    val shuffle = player.shuffleModeEnabled
    if (!player.isCommandAvailable(Player.COMMAND_GET_TIMELINE)) {
        return QueueSnapshot(Timeline.EMPTY, emptyList(), C.INDEX_UNSET, shuffle, player.repeatMode, false)
    }
    val timeline = player.currentTimeline
    val count = timeline.windowCount
    val entries = ArrayList<QueueEntry>(count)
    // Walk once from the first window in playback order, even with Repeat Queue enabled.
    // This includes earlier tracks and never duplicates the current track when wrapping.
    if (count > 0) {
        val seen = HashSet<Int>()
        var index = timeline.getFirstWindowIndex(shuffle)
        while (index != C.INDEX_UNSET && index in 0 until count &&
            index < player.mediaItemCount && seen.add(index)) {
            entries.add(QueueEntry(index, player.getMediaItemAt(index)))
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffle)
        }
    }
    return QueueSnapshot(timeline, entries, player.currentMediaItemIndex, shuffle, player.repeatMode,
        player.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM) &&
            player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE) &&
            (player.playbackState != Player.STATE_IDLE || player.isCommandAvailable(Player.COMMAND_PREPARE)))
}

/** Jump to this occurrence in the existing queue. Never replace the playlist or shuffle order. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun playQueuedEntry(player: Player, snapshot: QueueSnapshot, entry: QueueEntry): Boolean {
    if (!player.isCommandAvailable(Player.COMMAND_GET_TIMELINE) ||
        !player.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM) ||
        !player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE) ||
        (player.playbackState == Player.STATE_IDLE && !player.isCommandAvailable(Player.COMMAND_PREPARE))) return false

    val index = entry.mediaIndex
    // If the queue changed before the user tapped, wait for the refreshed list instead of
    // seeking to a different song that now happens to occupy the old index.
    if (player.currentTimeline != snapshot.timeline ||
        index !in 0 until player.mediaItemCount ||
        player.getMediaItemAt(index) != entry.item) return false

    player.seekTo(index, 0L)
    if (player.playbackState == Player.STATE_IDLE) player.prepare()
    player.play()
    return true
}

internal fun nextRepeatMode(mode: Int): Int = when (mode) {
    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
    else -> Player.REPEAT_MODE_OFF
}

internal fun repeatModeLabel(mode: Int): String = when (mode) {
    Player.REPEAT_MODE_ALL -> "Repeat queue"
    Player.REPEAT_MODE_ONE -> "Repeat song"
    else -> "Repeat off"
}
