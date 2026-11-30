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
import androidx.compose.ui.text.style.TextOverflow
import com.punchuinthef.yaamp.library.*
import java.util.Locale
import com.punchuinthef.yaamp.artwork.Artwork
import android.net.Uri
import androidx.compose.ui.platform.LocalContext

@Composable
fun LibraryBrowser(tracks: List<Track>, canPlay: Boolean, onPlay: (List<Track>, Track) -> Unit, modifier: Modifier = Modifier) {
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
    val back: () -> Unit = { if (albumId != null) albumId = null else artistId = null }
    BackHandler(enabled = artistId != null || albumId != null, onBack = back)
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("Songs", "Artists", "Albums", "Lists").forEachIndexed { index, name ->
                if (tab == index) Button(onClick = { artistId = null; albumId = null }) { Text(name) }
                else TextButton(onClick = { tab = index; artistId = null; albumId = null }) { Text(name) }
            }
        }
        if (tab == 3) {
            PlaylistBrowser(tracks, store, canPlay, onPlay, Modifier.weight(1f))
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
        Text(heading, style = MaterialTheme.typography.titleMedium)
        key(tab, artistId, albumId) {
            LazyColumn(Modifier.weight(1f)) {
                when {
                    album != null -> items(album.tracks, key = { it.id }) { TrackRow(it, canPlay, store) { track -> onPlay(album.tracks, track) } }
                    artist != null -> {
                        item { Text("Albums", style = MaterialTheme.typography.titleSmall) }
                        items(artistAlbums, key = { "album-${it.id}" }) { group ->
                            GroupRow(group.name, "${group.tracks.size} tracks", group.tracks.first().uri) { albumId = group.id }
                        }
                        item { Text("Songs", style = MaterialTheme.typography.titleSmall) }
                        items(artist.tracks, key = { "song-${it.id}" }) { TrackRow(it, canPlay, store) { track -> onPlay(artist.tracks, track) } }
                    }
                    tab == 1 -> items(artists, key = { it.id }) { group ->
                        GroupRow(group.name, "${group.tracks.size} tracks") { artistId = group.id }
                    }
                    tab == 2 -> items(albums, key = { it.id }) { group ->
                        val names = group.tracks.map { it.artist }.distinct()
                        GroupRow(group.name, "${if (names.size == 1) names.first() else "Various artists"} • ${group.tracks.size} tracks", group.tracks.first().uri) { albumId = group.id }
                    }
                    else -> items(tracks, key = { it.id }) { TrackRow(it, canPlay, store) { track -> onPlay(tracks, track) } }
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
