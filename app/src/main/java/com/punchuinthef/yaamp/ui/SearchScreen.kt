package com.punchuinthef.yaamp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.punchuinthef.yaamp.R
import com.punchuinthef.yaamp.artwork.Artwork
import com.punchuinthef.yaamp.library.*

@Composable
internal fun SearchScreen(
    tracks: List<Track>, playlists: List<Playlist>, canPlay: Boolean,
    query: String, category: SearchCategory, history: List<String>, listState: LazyListState,
    onQuery: (String) -> Unit, onCategory: (SearchCategory) -> Unit,
    onRecord: (String) -> Unit, onRemove: (String) -> Unit, onClear: () -> Unit,
    onOpen: (SearchTarget) -> Unit, onPlay: (List<Track>, Track) -> Unit,
    onBack: () -> Unit, focusRequest: Long, onFocusHandled: () -> Unit,
    onInputFocus: (Boolean) -> Unit, modifier: Modifier = Modifier
) {
    val index = remember(tracks, playlists) { LibrarySearchIndex(tracks, playlists) }
    val results = remember(index, query, category) { index.search(query, category) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val currentOnInputFocus by rememberUpdatedState(onInputFocus)
    DisposableEffect(Unit) { onDispose { currentOnInputFocus(false) } }
    LaunchedEffect(focusRequest) {
        if (focusRequest != 0L) {
            focus.requestFocus()
            onFocusHandled()
        }
    }
    fun finishQuery() {
        onRecord(query)
        focusManager.clearFocus()
        keyboard?.hide()
    }

    Column(modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { keyboard?.hide(); onBack() }) {
                Icon(painterResource(R.drawable.ic_arrow_left), contentDescription = "Back")
            }
            OutlinedTextField(
                value = query, onValueChange = onQuery,
                modifier = Modifier.weight(1f).testTag("global-search-input")
                    .focusRequester(focus).onFocusChanged { onInputFocus(it.isFocused) },
                singleLine = true, label = { Text("Search library") },
                placeholder = { Text("Songs, artists, albums, playlists") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { finishQuery() }),
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
                        Icon(painterResource(R.drawable.ic_x), contentDescription = "Clear query")
                    }
                }
            )
        }
        if (query.isNotBlank()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SearchCategory.entries.forEach { type ->
                    FilterChip(selected = category == type, onClick = { onCategory(type) },
                        label = { Text(type.label) })
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("global-search-results"),
            state = listState, contentPadding = PaddingValues(bottom = LocalMediaPillInset.current + 8.dp)) {
            if (query.isBlank()) {
                item("history-header") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent searches", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (history.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear all") }
                    }
                }
                if (history.isEmpty()) item("history-empty") {
                    Text("Search your music library.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(history, key = { "history-$it" }) { recent ->
                    ListItem(
                        modifier = Modifier.clickable { onQuery(recent) },
                        leadingContent = { Icon(painterResource(R.drawable.ic_rotate_ccw_clock), contentDescription = null) },
                        headlineContent = { Text(recent) },
                        trailingContent = {
                            IconButton(onClick = { onRemove(recent) }) {
                                Icon(painterResource(R.drawable.ic_x), contentDescription = "Remove $recent")
                            }
                        }
                    )
                }
            } else if (results.isEmpty) {
                item("empty") { Text("No results found.", Modifier.padding(16.dp)) }
            } else {
                if (results.artists.isNotEmpty()) {
                    item("artists-header") { SearchHeading("Artists") }
                    items(results.artists, key = { "artist-${it.id}" }) { group ->
                        SearchResultRow(group.name, "${group.tracks.size} tracks", icon = R.drawable.ic_user_round) {
                            finishQuery(); onOpen(SearchTarget(SearchCategory.ARTISTS, group.id.toString()))
                        }
                    }
                }
                if (results.albums.isNotEmpty()) {
                    item("albums-header") { SearchHeading("Albums") }
                    items(results.albums, key = { "album-${it.id}" }) { group ->
                        SearchResultRow(group.name, group.tracks.firstOrNull()?.let { it.albumArtist.ifBlank { it.artist } }.orEmpty(),
                            artwork = group.tracks.firstOrNull()) {
                            finishQuery(); onOpen(SearchTarget(SearchCategory.ALBUMS, group.id.toString()))
                        }
                    }
                }
                if (results.playlists.isNotEmpty()) {
                    item("playlists-header") { SearchHeading("Playlists") }
                    items(results.playlists, key = { "playlist-${it.id}" }) { playlist ->
                        SearchResultRow(playlist.name, "${playlist.tracks.size} tracks", icon = R.drawable.ic_list) {
                            finishQuery(); onOpen(SearchTarget(SearchCategory.PLAYLISTS, playlist.id))
                        }
                    }
                }
                if (results.songs.isNotEmpty()) {
                    item("songs-header") { SearchHeading("Songs") }
                    items(results.songs, key = { "song-${it.id}" }) { track ->
                        SearchResultRow(track.title, "${track.artist} • ${track.album}", artwork = track, enabled = canPlay) {
                            finishQuery(); onPlay(results.songs, track)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHeading(text: String) {
    Text(text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun SearchResultRow(title: String, subtitle: String, artwork: Track? = null,
    icon: Int = R.drawable.ic_disc_3, enabled: Boolean = true, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        leadingContent = {
            if (artwork != null) Artwork(artwork.uri)
            else Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp))
            }
        },
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    )
    HorizontalDivider()
}
