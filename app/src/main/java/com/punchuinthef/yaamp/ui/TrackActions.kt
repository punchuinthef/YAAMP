package com.punchuinthef.yaamp.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    removeFrom: String? = null, onAlbum: (() -> Unit)? = null, onArtist: (() -> Unit)? = null) {
    var menu by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().combinedClickable(interactionSource = null, indication = null, onClick = {
        if (selecting) onToggle() else if (canPlay) onPlay()
    }, onLongClick = { if (selecting) onToggle() else onSelect() }).padding(vertical = 6.dp)) {
        Box {
            if (selecting) Checkbox(checked = selected, onCheckedChange = { onToggle() })
            else Artwork(track.uri)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        Box {
            if (!selecting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { menu = true }, modifier = Modifier.semantics { contentDescription = "Track actions" }) {
                        androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                            val radius = 2.dp.toPx()
                            for (offset in -1..1) drawCircle(
                                color = androidx.compose.ui.graphics.Color.Gray, radius = radius,
                                center = center.copy(y = center.y + offset * 6.dp.toPx()))
                        }
                    }
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    TrackMenuItems(listOf(track), store, canPlay, onQueue, { menu = false },
                        onPlay = onPlay, removeFrom = removeFrom, onAlbum = onAlbum, onArtist = onArtist,
                        onDetails = { details = true }, onSelect = onSelect)
                }
            }
        }
    }
    HorizontalDivider()
    if (details) TrackDetails(track) { details = false }
}

@Composable
fun TrackActionDialog(tracks: List<Track>, store: PlaylistStore, canPlay: Boolean,
    onQueue: (List<Track>, Boolean) -> Unit, onClose: () -> Unit,
    onSelect: (() -> Unit)? = null, onPlay: (() -> Unit)? = null, removeFrom: String? = null,
    onAlbum: (() -> Unit)? = null, onArtist: (() -> Unit)? = null, onDetails: (() -> Unit)? = null) {
    val playlists by store.playlists.collectAsState()
    val ids = tracks.map { it.id }
    val liked = playlists.firstOrNull { it.id == PlaylistStore.LIKED }?.tracks.orEmpty().toSet()
    var choosing by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose,
        title = { Text(if (tracks.size == 1) tracks.first().title else "${tracks.size} selected tracks") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (choosing) {
                    MenuAction("Back") { choosing = false }
                    Column {
                        playlists.forEach { p ->
                            MenuAction(if (p.id == PlaylistStore.LIKED && ids.all { it in liked }) "Remove from Liked Songs" else p.name) {
                                if (p.id == PlaylistStore.LIKED && ids.all { it in liked }) store.removeAll(p.id, ids) else store.addAll(p.id, ids); onClose()
                            }
                        }
                    }
                } else {
                    if (onPlay != null) MenuAction("Play", canPlay, onPlay)
                    MenuAction("Play next", canPlay) { onQueue(tracks, true); onClose() }
                    MenuAction("Add to queue", canPlay) { onQueue(tracks, false); onClose() }
                    MenuAction("Add") { choosing = true }
                    if (onAlbum != null) MenuAction("Album") { onClose(); onAlbum() }
                    if (onArtist != null) MenuAction("Artist") { onClose(); onArtist() }
                    if (onDetails != null) MenuAction("Track details", action = onDetails)
                    if (onSelect != null) MenuAction("Select multiple", action = onSelect)
                    if (removeFrom != null) MenuAction("Remove from playlist") { store.removeAll(removeFrom, ids); onClose() }
                }
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text("Close") } })
}

@Composable
fun SelectionBar(count: Int, all: Boolean, onAll: () -> Unit, onCancel: () -> Unit,
    tracks: List<Track>, store: PlaylistStore, canPlay: Boolean, onQueue: (List<Track>, Boolean) -> Unit,
    removeFrom: String? = null, extra: @Composable ColumnScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onCancel) { Text("Cancel") }
        Text("$count selected", modifier = Modifier.weight(1f))
        ContextOverflow {
            SelectionMenuItems(tracks, store, canPlay, onQueue, all, onAll, removeFrom, it)
            extra()
        }
    }
}

@Composable
fun ContextOverflow(content: @Composable ColumnScope.(() -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = "More actions" }) {
            val color = MaterialTheme.colorScheme.onSurface
            androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                for (i in -1..1) drawCircle(color, radius = 1.7.dp.toPx(),
                    center = center.copy(y = center.y + i * 6.dp.toPx()))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            content { open = false }
        }
    }
}

@Composable
fun SelectionMenuItems(tracks: List<Track>, store: PlaylistStore, canPlay: Boolean,
    onQueue: (List<Track>, Boolean) -> Unit, all: Boolean, onAll: () -> Unit,
    removeFrom: String?, close: () -> Unit) {
    TrackMenuItems(tracks, store, canPlay, onQueue, close, removeFrom = removeFrom)
    MenuAction(if (all) "Deselect all" else "Select all") { onAll(); close() }
}

@Composable
private fun MenuAction(label: String, enabled: Boolean = true, action: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = action, enabled = enabled)
}

@Composable
private fun TrackDetails(track: Track, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val extra by produceState<Map<String, String>>(emptyMap(), track.uri) {
        value = withContext(Dispatchers.IO) {
            val result = linkedMapOf<String, String>()
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, track.uri)
                listOf("Year" to android.media.MediaMetadataRetriever.METADATA_KEY_YEAR,
                    "Genre" to android.media.MediaMetadataRetriever.METADATA_KEY_GENRE,
                    "MIME type" to android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE,
                    "Bitrate (bps)" to android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE).forEach { (label, key) ->
                    result[label] = retriever.extractMetadata(key) ?: "Unavailable"
                }
            } catch (_: Exception) { } finally { runCatching { retriever.release() } }
            runCatching { context.contentResolver.openAssetFileDescriptor(track.uri, "r")?.use {
                if (it.length >= 0) result["File size (bytes)"] = it.length.toString()
            } }
            result
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text("Track details") }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            (linkedMapOf("Title" to track.title, "Artist" to track.artist, "Album" to track.album,
                "Track number" to (if (track.trackNumber > 0) track.trackNumber.toString() else "Unavailable"),
                "Duration" to String.format(java.util.Locale.ROOT, "%d:%02d", track.durationMs / 60000, track.durationMs / 1000 % 60),
                "Location" to track.filePath.ifBlank { track.uri.toString() }) + extra).forEach { (label, value) ->
                Text(label, style = MaterialTheme.typography.labelMedium)
                Text(value, modifier = Modifier.padding(bottom = 12.dp))
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Close") } })
}

@Composable
private fun TrackMenuItems(tracks: List<Track>, store: PlaylistStore, canPlay: Boolean,
    onQueue: (List<Track>, Boolean) -> Unit, close: () -> Unit,
    onPlay: (() -> Unit)? = null, removeFrom: String? = null,
    onAlbum: (() -> Unit)? = null, onArtist: (() -> Unit)? = null,
    onDetails: (() -> Unit)? = null, onSelect: (() -> Unit)? = null) {
    val playlists by store.playlists.collectAsState()
    val ids = tracks.map { it.id }
    var choosing by remember { mutableStateOf(false) }
    if (choosing) {
        MenuAction("Back") { choosing = false }
        playlists.forEach { p ->
            val unlike = p.id == PlaylistStore.LIKED && ids.all { it in p.tracks }
            MenuAction(if (unlike) "Remove from Liked Songs" else p.name) {
                if (unlike) store.removeAll(p.id, ids) else store.addAll(p.id, ids)
                close()
            }
        }
    } else {
        if (onPlay != null) MenuAction("Play", canPlay) { close(); onPlay() }
        MenuAction("Play next", canPlay && tracks.isNotEmpty()) { onQueue(tracks, true); close() }
        MenuAction("Add to queue", canPlay && tracks.isNotEmpty()) { onQueue(tracks, false); close() }
        MenuAction("Add", tracks.isNotEmpty()) { choosing = true }
        if (onAlbum != null) MenuAction("Album") { close(); onAlbum() }
        if (onArtist != null) MenuAction("Artist") { close(); onArtist() }
        if (onDetails != null) MenuAction("Track details") { close(); onDetails() }
        if (removeFrom != null) MenuAction("Remove from playlist", tracks.isNotEmpty()) { store.removeAll(removeFrom, ids); close() }
        if (onSelect != null) MenuAction("Select multiple") { close(); onSelect() }
    }
}
