package com.punchuinthef.yaamp.playback

import androidx.compose.foundation.layout.*
import com.punchuinthef.yaamp.artwork.Artwork
import android.content.ContentUris
import android.provider.MediaStore
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun QueueDialog(controller: MediaController, revision: Int, onClose: () -> Unit) {
    val upcoming = remember(controller, revision) {
        val timeline = controller.currentTimeline
        val indices = mutableListOf<Int>()
        if (!timeline.isEmpty) {
            var index = controller.currentMediaItemIndex
            val repeat = if (controller.repeatMode == Player.REPEAT_MODE_ALL)
                Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
            repeat(timeline.windowCount - 1) {
                val next = timeline.getNextWindowIndex(index, repeat, controller.shuffleModeEnabled)
                if (next != C.INDEX_UNSET && next != controller.currentMediaItemIndex) {
                    indices.add(next)
                    index = next
                }
            }
        }
        indices.map { controller.getMediaItemAt(it) }
    }
    AlertDialog(onDismissRequest = onClose, title = { Text("Queue") },
        text = {
            Column {
                Text("Now playing: ${controller.mediaMetadata.title ?: "Unknown"}")
                if (controller.repeatMode == Player.REPEAT_MODE_ONE) Text("Repeating current track")
                Text("${upcoming.size} upcoming tracks")
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(upcoming) { item ->
                        val metadata = item.mediaMetadata
                        ListItem(leadingContent = { Artwork(item.mediaId.toLongOrNull()?.let {
                            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)
                        }) }, headlineContent = { Text(metadata.title?.toString() ?: "Unknown title") },
                            supportingContent = { Text(metadata.artist?.toString() ?: "Unknown artist") })
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text("Close") } })
}
