package com.punchuinthef.yaamp.playback

import android.content.ContentUris
import android.provider.MediaStore
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.punchuinthef.yaamp.artwork.Artwork

@Composable
internal fun QueueSummary(snapshot: QueueSnapshot) {
    Text(
        buildString {
            append(if (snapshot.entries.size == 1) "1 track" else "${snapshot.entries.size} tracks")
            append(" • ")
            append(repeatModeLabel(snapshot.repeatMode))
            if (snapshot.shuffle) append(" • Shuffle on")
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
internal fun QueueTrackList(snapshot: QueueSnapshot, visible: Boolean, onSelect: (QueueEntry) -> Unit,
    modifier: Modifier = Modifier) {
    val activePosition = snapshot.activePosition
    val state = rememberLazyListState(initialFirstVisibleItemIndex = activePosition.coerceAtLeast(0))
    // Re-centre on the active track when opening the queue, including when the pager was
    // precomposed before it became visible. Do not yank the list away during manual browsing.
    LaunchedEffect(visible, activePosition >= 0) {
        if (visible && activePosition >= 0) state.scrollToItem(activePosition)
    }
    if (snapshot.entries.isEmpty()) {
        Text("Queue is empty", modifier.padding(8.dp))
        return
    }
    LazyColumn(modifier.fillMaxWidth().testTag("queue-track-list"), state = state) {
        items(snapshot.entries, key = { it.mediaIndex }) { entry ->
            val current = entry.mediaIndex == snapshot.currentIndex
            val metadata = entry.item.mediaMetadata
            ListItem(
                modifier = Modifier.testTag("queue-track-${entry.mediaIndex}")
                    .selectable(selected = current, enabled = snapshot.canSelect, role = Role.Button,
                        onClick = { onSelect(entry) }),
                colors = ListItemDefaults.colors(
                    containerColor = if (current) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surface,
                    headlineColor = if (current) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurface,
                    supportingColor = if (current) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                leadingContent = {
                    Artwork(entry.item.mediaId.toLongOrNull()?.let {
                        ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)
                    }, 40)
                },
                headlineContent = {
                    Text(metadata.title?.toString() ?: "Unknown title", maxLines = 1,
                        overflow = TextOverflow.Ellipsis, fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                },
                supportingContent = {
                    val artist = metadata.artist?.toString() ?: "Unknown artist"
                    Text(if (current) "Now playing • $artist" else artist,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            )
        }
    }
}
