package com.punchuinthef.yaamp.playback

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.punchuinthef.yaamp.artwork.Artwork

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun ArtworkQueuePager(uri: Uri?, controller: MediaController, revision: Int, maxArtworkSize: Int = 360) {
    val pager = rememberPagerState(pageCount = { 2 })
    val upcoming = remember(controller, revision) {
        val timeline = controller.currentTimeline
        val indices = mutableListOf<Int>()
        if (!timeline.isEmpty && controller.currentMediaItemIndex in 0 until timeline.windowCount) {
            val current = controller.currentMediaItemIndex
            var index = current
            val mode = if (controller.repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
            for (i in 0 until timeline.windowCount - 1) {
                val next = timeline.getNextWindowIndex(index, mode, controller.shuffleModeEnabled)
                if (next == C.INDEX_UNSET || next == current) break
                indices.add(next)
                index = next
            }
        }
        indices.map { controller.getMediaItemAt(it) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth.value.toInt(), maxArtworkSize).coerceAtLeast(1)
        HorizontalPager(state = pager, modifier = Modifier.size(size.dp)) { page ->
            if (page == 0) {
                Artwork(uri, size, resolution = 1024, shape = RoundedCornerShape(32.dp))
            } else {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Text("Up Next", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = when {
                            controller.repeatMode == Player.REPEAT_MODE_ONE -> "Repeating current track"
                            upcoming.size == 1 -> "1 upcoming track"
                            else -> "${upcoming.size} upcoming tracks"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    if (upcoming.isEmpty()) Text("No upcoming tracks")
                    else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(upcoming) { item ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Artwork(item.mediaId.toLongOrNull()?.let {
                                    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)
                                }, 40)
                                Column(Modifier.weight(1f)) {
                                    Text(item.mediaMetadata.title?.toString() ?: "Unknown title", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.mediaMetadata.artist?.toString() ?: "Unknown artist",
                                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
