package com.punchuinthef.yaamp.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.punchuinthef.yaamp.library.*
import com.punchuinthef.yaamp.artwork.Artwork

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ActionTrackRow(track: Track, store: PlaylistStore, canPlay: Boolean,
    selecting: Boolean, selected: Boolean, onToggle: () -> Unit,
    onSelect: () -> Unit, onPlay: () -> Unit, onQueue: (List<Track>, Boolean) -> Unit,
    removeFrom: String? = null) {
    var menu by remember { mutableStateOf(false) }
    ListItem(modifier = Modifier.combinedClickable(onClick = {
        if (selecting) onToggle() else if (canPlay) onPlay()
    }, onLongClick = { if (selecting) onToggle() else onSelect() }),
        leadingContent = {
            if (selecting) Checkbox(checked = selected, onCheckedChange = { onToggle() })
            else Artwork(track.uri)
        },
        headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text("${track.artist} • ${track.album}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            if (!selecting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val seconds = track.durationMs.coerceAtLeast(0) / 1000
                    Text(String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60),
                        style = MaterialTheme.typography.bodySmall)
                    IconButton(onClick = { menu = true }) {
                        androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                            val radius = 2.dp.toPx()
                            for (offset in -1..1) drawCircle(
                                color = androidx.compose.ui.graphics.Color.Gray, radius = radius,
                                center = center.copy(y = center.y + offset * 6.dp.toPx()))
                        }
                    }
                }
            }
        })
    HorizontalDivider()
    if (menu) TrackActionDialog(listOf(track), store, canPlay, onQueue,
        onClose = { menu = false },
        onPlay = { menu = false; onPlay() }, removeFrom = removeFrom)
}

@Composable
fun TrackActionDialog(tracks: List<Track>, store: PlaylistStore, canPlay: Boolean,
    onQueue: (List<Track>, Boolean) -> Unit, onClose: () -> Unit,
    onSelect: (() -> Unit)? = null, onPlay: (() -> Unit)? = null, removeFrom: String? = null) {
    val playlists by store.playlists.collectAsState()
    val ids = tracks.map { it.id }
    val liked = playlists.firstOrNull { it.id == PlaylistStore.LIKED }?.tracks.orEmpty().toSet()
    var choosing by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose,
        title = { Text(if (tracks.size == 1) tracks.first().title else "${tracks.size} selected tracks") },
        text = {
            Column {
                if (choosing) {
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(playlists.size) { i ->
                            val p = playlists[i]
                            TextButton(onClick = { store.addAll(p.id, ids); onClose() }) { Text(p.name) }
                        }
                    }
                } else {
                    if (onPlay != null) TextButton(enabled = canPlay, onClick = onPlay) { Text("Play") }
                    TextButton(enabled = canPlay, onClick = { onQueue(tracks, true); onClose() }) { Text("Play next") }
                    TextButton(enabled = canPlay, onClick = { onQueue(tracks, false); onClose() }) { Text("Add to queue") }
                    TextButton(onClick = { choosing = true }) { Text("Add") }
                    val allLiked = ids.all { it in liked }
                    TextButton(onClick = {
                        if (allLiked) store.removeAll(PlaylistStore.LIKED, ids) else store.addAll(PlaylistStore.LIKED, ids)
                        onClose()
                    }) { Text(if (allLiked) "Remove from Liked Songs" else "Add to Liked Songs") }
                    if (onSelect != null) TextButton(onClick = onSelect) { Text("Select multiple") }
                    if (removeFrom != null) TextButton(onClick = { store.removeAll(removeFrom, ids); onClose() }) { Text("Remove from playlist") }
                }
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text("Close") } })
}

@Composable
fun SelectionBar(count: Int, all: Boolean, onAll: () -> Unit, onCancel: () -> Unit, onActions: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            TextButton(onClick = onAll) { Text(if (all) "Deselect all" else "Select all") }
        }
        TextButton(enabled = count > 0, onClick = onActions) { Text("$count selected • Actions") }
    }
}
