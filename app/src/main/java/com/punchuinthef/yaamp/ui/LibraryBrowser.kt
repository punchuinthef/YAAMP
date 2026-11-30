package com.punchuinthef.yaamp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.punchuinthef.yaamp.library.*
import java.util.Locale
import com.punchuinthef.yaamp.artwork.Artwork
import android.net.Uri
import androidx.compose.ui.platform.LocalContext

@Composable
fun LibraryBrowser(tracks: List<Track>, canPlay: Boolean, onPlay: (List<Track>, Track) -> Unit, modifier: Modifier = Modifier, onQueue: (List<Track>, Boolean) -> Unit, onRescan: () -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { PlaylistStore(context) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var artistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var albumId by rememberSaveable { mutableStateOf<Long?>(null) }
    val artists = remember(tracks) { tracks.artists() }
    val albums = remember(tracks) { tracks.albums() }
    val artist = artists.firstOrNull { it.id == artistId }
    val artistAlbums = remember(artist) { artist?.tracks?.albums().orEmpty() }
    val album = (if (artist != null) artistAlbums else albums).firstOrNull { it.id == albumId }
    var selecting by rememberSaveable(tab, artistId, albumId) { mutableStateOf(false) }
    var chosen by rememberSaveable(tab, artistId, albumId) { mutableStateOf(arrayListOf<Long>()) }
    var actions by remember { mutableStateOf(false) }
    val scope = album?.tracks ?: artist?.tracks ?: if (tab == 0) tracks else emptyList()
    fun toggle(id: Long) { chosen = ArrayList(if (id in chosen) chosen.filterNot { it == id } else chosen + id) }
    fun cancel() { selecting = false; chosen = arrayListOf() }
    fun openAlbum(track: Track) { cancel(); tab = 2; artistId = null; albumId = track.albumId }
    fun openArtist(track: Track) { cancel(); tab = 1; artistId = track.artistId; albumId = null }
    val back: () -> Unit = { if (selecting) cancel() else if (albumId != null) albumId = null else artistId = null }
    BackHandler(enabled = selecting || artistId != null || albumId != null, onBack = back)
    Column(modifier) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(1 to "Artists", 2 to "Albums", 0 to "Songs", 3 to "Playlists", 4 to "Settings").forEach { (index, name) ->
                FilterChip(selected = tab == index, onClick = {
                    cancel(); tab = index; artistId = null; albumId = null
                }, label = { Text(name) })
            }
        }
        HorizontalDivider()
        if (tab == 4) {
            Column(Modifier.weight(1f).padding(16.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineMedium)
                Text("Library", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onRescan) { Text("Rescan music library") }
                HorizontalDivider()
                Text("About YAAMP", style = MaterialTheme.typography.titleMedium)
                Text("Yet Another Android Music Player")
                Spacer(Modifier.height(12.dp))
                Text("Local music. Your library, your device.")
            }
            return@Column
        }
        if (tab == 3) {
            PlaylistBrowser(tracks, store, canPlay, onPlay, Modifier.weight(1f), onQueue, ::openAlbum, ::openArtist)
            return@Column
        }
        if (artistId != null || albumId != null) TextButton(onClick = back) { Text("Back") }
        val heading = when {
            album != null -> album.name
            artist != null -> artist.name
            tab == 1 -> "${artists.size} artists"
            tab == 2 -> "${albums.size} albums"
            else -> "${tracks.size} tracks"
        }
        if (artist == null || album != null) Text(heading, style = MaterialTheme.typography.titleMedium)
        if (selecting) SelectionBar(chosen.size, chosen.size == scope.size,
            { chosen = if (chosen.size == scope.size) arrayListOf() else ArrayList(scope.map { it.id }) },
            { cancel() }, { actions = true })
        if (actions && chosen.isNotEmpty()) TrackActionDialog(scope.filter { it.id in chosen }, store, canPlay, onQueue,
            onClose = { actions = false })
        key(tab, artistId, albumId) {
            LazyColumn(Modifier.weight(1f)) {
                when {
                    album != null -> items(album.tracks, key = { it.id }) { ActionTrackRow(it, store, canPlay, selecting, it.id in chosen, { toggle(it.id) }, { selecting = true; chosen = arrayListOf(it.id) }, { onPlay(album.tracks, it) }, onQueue, onAlbum = { openAlbum(it) }, onArtist = { openArtist(it) }) }
                    artist != null -> {
                        items(artistAlbums, key = { "album-${it.id}" }) { group ->
                            GroupRow(group.name, "${group.tracks.size} tracks", group.tracks.first().uri) { albumId = group.id }
                        }
                    }
                    tab == 1 -> items(artists, key = { it.id }) { group ->
                        GroupRow(group.name, "${group.tracks.size} tracks") { artistId = group.id }
                    }
                    tab == 2 -> items(albums, key = { it.id }) { group ->
                        val names = group.tracks.map { it.artist }.distinct()
                        GroupRow(group.name, "${if (names.size == 1) names.first() else "Various artists"} • ${group.tracks.size} tracks", group.tracks.first().uri) { albumId = group.id }
                    }
                    else -> items(tracks, key = { it.id }) { ActionTrackRow(it, store, canPlay, selecting, it.id in chosen, { toggle(it.id) }, { selecting = true; chosen = arrayListOf(it.id) }, { onPlay(tracks, it) }, onQueue, onAlbum = { openAlbum(it) }, onArtist = { openArtist(it) }) }
                }
            }
        }
    }
}

@Composable
private fun GroupRow(title: String, subtitle: String, uri: Uri? = null, onClick: () -> Unit) {
    ListItem(modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Artwork(uri) },
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) })
    HorizontalDivider()
}

@Composable
private fun TrackRow(track: Track, canPlay: Boolean, store: PlaylistStore, onPlay: (Track) -> Unit) {
    ListItem(modifier = Modifier.clickable(enabled = canPlay) { onPlay(track) },
        leadingContent = { Artwork(track.uri) },
        headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text("${track.artist} • ${track.album}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            val seconds = track.durationMs.coerceAtLeast(0) / 1000
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                Text(String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60))
                TrackCollectionActions(track, store)
            }
        })
    HorizontalDivider()
}
