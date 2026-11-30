package com.punchuinthef.yaamp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.punchuinthef.yaamp.library.*
import com.punchuinthef.yaamp.artwork.Artwork

@Composable
fun PlaylistBrowser(tracks: List<Track>, store: PlaylistStore, canPlay: Boolean,
                    onPlay: (List<Track>, Track) -> Unit, modifier: Modifier = Modifier, onQueue: (List<Track>, Boolean) -> Unit) {
    val playlists by store.playlists.collectAsState()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val playlist = playlists.firstOrNull { it.id == selected }
    val index = remember(tracks) { tracks.associateBy { it.id } }
    val songs = remember(playlist, index) { playlist?.tracks?.mapNotNull { index[it] }.orEmpty() }
    var selecting by rememberSaveable(selected) { mutableStateOf(false) }
    var chosen by rememberSaveable(selected) { mutableStateOf(arrayListOf<Long>()) }
    var actions by remember { mutableStateOf(false) }
    fun cancel() { selecting = false; chosen = arrayListOf() }
    BackHandler(playlist != null) { if (selecting) cancel() else selected = null }
    Column(modifier) {
        if (playlist == null) {
            TextButton(onClick = { name = ""; naming = true }) { Text("New playlist") }
            LazyColumn {
                items(playlists, key = { it.id }) { p ->
                    ListItem(modifier = Modifier.clickable { selected = p.id },
                        headlineContent = { Text(p.name) },
                        supportingContent = { Text("${p.tracks.count { it in index }} tracks") })
                    HorizontalDivider()
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { if (selecting) cancel() else selected = null }) { Text("Back") }
                if (playlist.id != PlaylistStore.LIKED) {
                    TextButton(onClick = { name = playlist.name; naming = true }) { Text("Rename") }
                    TextButton(onClick = { deleting = true }) { Text("Delete") }
                }
            }
            Text(playlist.name, style = MaterialTheme.typography.titleLarge)
            Text("${songs.size} tracks")
            if (songs.size != playlist.tracks.size) Text("Some saved tracks are unavailable.")
            if (selecting) SelectionBar(chosen.size, chosen.size == songs.size,
                { chosen = if (chosen.size == songs.size) arrayListOf() else ArrayList(songs.map { it.id }) },
                { cancel() }, { actions = true })
            if (actions && chosen.isNotEmpty()) TrackActionDialog(songs.filter { it.id in chosen }, store, canPlay, onQueue,
                onClose = { actions = false; cancel() }, removeFrom = playlist.id)
            LazyColumn {
                items(songs, key = { it.id }) { track ->
                    ActionTrackRow(track, store, canPlay, selecting, track.id in chosen,
                        { chosen = ArrayList(if (track.id in chosen) chosen.filterNot { it == track.id } else chosen + track.id) },
                        { selecting = true; chosen = arrayListOf(track.id) },
                        { onPlay(songs, track) }, onQueue, playlist.id)
                }
            }
        }
    }
    if (naming) AlertDialog(onDismissRequest = { naming = false },
        title = { Text(if (playlist == null) "New playlist" else "Rename playlist") },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
            if (playlist == null) store.create(name) else store.rename(playlist.id, name)
            naming = false
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } })
    if (deleting && playlist != null) AlertDialog(onDismissRequest = { deleting = false },
        title = { Text("Delete ${playlist.name}?") },
        text = { Text("Your music files will not be deleted.") },
        confirmButton = { TextButton(onClick = { store.delete(playlist.id); selected = null; deleting = false }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
}

@Composable
fun TrackCollectionActions(track: Track, store: PlaylistStore) {
    val playlists by store.playlists.collectAsState()
    val liked = playlists.firstOrNull { it.id == PlaylistStore.LIKED }?.tracks?.contains(track.id) == true
    var open by remember { mutableStateOf(false) }
    Row {
        TextButton(onClick = {
            if (liked) store.remove(PlaylistStore.LIKED, track.id) else store.add(PlaylistStore.LIKED, track.id)
        }, contentPadding = PaddingValues(4.dp)) { Text(if (liked) "♥" else "♡") }
        Box {
            TextButton(onClick = { open = true }, contentPadding = PaddingValues(4.dp)) { Text("+") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (playlists.none { it.id != PlaylistStore.LIKED })
                    DropdownMenuItem(text = { Text("Create a playlist first") }, onClick = { open = false })
                playlists.filter { it.id != PlaylistStore.LIKED }.forEach { p ->
                    DropdownMenuItem(text = { Text(if (track.id in p.tracks) "✓ ${p.name}" else p.name) },
                        onClick = { store.add(p.id, track.id); open = false })
                }
            }
        }
    }
}
