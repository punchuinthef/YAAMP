package com.punchuinthef.yaamp.ui

import androidx.activity.compose.BackHandler
import com.punchuinthef.yaamp.R
import androidx.compose.ui.res.painterResource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.clickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.flow.collect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import com.punchuinthef.yaamp.library.*
import com.punchuinthef.yaamp.artwork.Artwork

@Composable
internal fun PlaylistBrowser(tracks: List<Track>, store: PlaylistStore, canPlay: Boolean,
                    onPlay: (List<Track>, Track) -> Unit, modifier: Modifier = Modifier, onQueue: (List<Track>, Boolean) -> Unit, onAlbum: (Track) -> Unit = {}, onArtist: (Track) -> Unit = {}, onDetailChanged: (Boolean) -> Unit = {}, onEditingChanged: (Boolean) -> Unit = {}, createRequest: Long? = null, onCreateRequestHandled: () -> Unit = {}, selectionRequest: Pair<PlaybackShortcut, Long>? = null, onSelectionHandled: () -> Unit = {}, onCopy: (List<Long>) -> Unit = {}, clipboardIds: List<Long> = emptyList(), isActive: Boolean = true, initialSelectedId: String? = null, onExitDetail: (() -> Unit)? = null) {
    val playlists by store.playlists.collectAsState()
    val scrollStates = rememberSaveableStateHolder()
    var selected by rememberSaveable { mutableStateOf(initialSelectedId) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val playlist = playlists.firstOrNull { it.id == selected }
    SideEffect { onDetailChanged(playlist != null) }
    DisposableEffect(Unit) { onDispose { onDetailChanged(false) } }
    val index = remember(tracks) { tracks.associateBy { it.id } }
    val songs = remember(playlist, index) { playlist?.tracks?.mapNotNull { index[it] }.orEmpty() }
    val context = LocalContext.current.applicationContext
    val coroutine = rememberCoroutineScope()
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    var imported by remember { mutableStateOf<ImportedPlaylist?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reorder by rememberSaveable(selected) { mutableStateOf(false) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) coroutine.launch {
            busy = true
            try { imported = PlaylistFiles.importFile(context, uri, tracks) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = "Unable to import playlist." }
            finally { busy = false }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        val p = playlists.firstOrNull { it.id == exportId }
        if (uri != null && p != null) coroutine.launch {
            busy = true
            try {
                PlaylistFiles.export(context, uri, p.tracks.mapNotNull { index[it] })
                notice = "Exported ${p.tracks.count { it in index }} tracks. Unavailable tracks were skipped."
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = "Unable to export playlist." }
            finally { busy = false }
        }
    }
    var selecting by rememberSaveable(selected) { mutableStateOf(false) }
    var chosen by rememberSaveable(selected) { mutableStateOf(arrayListOf<Long>()) }
    var actions by remember { mutableStateOf(false) }
    var pendingPaste by remember { mutableStateOf<Pair<String, List<Long>>?>(null) }
    fun paste(id: String, ids: List<Long>, allowDuplicates: Boolean) {
        val count = store.paste(id, ids, allowDuplicates)
        val message = if (count == 1) "1 song pasted" else "$count songs pasted"
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }
    LaunchedEffect(selectionRequest) {
        if (selectionRequest != null) {
            if (playlist != null && !reorder && !busy && !naming && !deleting) {
                when (selectionRequest.first) {
                    PlaybackShortcut.SELECT_ALL -> if (songs.isNotEmpty()) {
                        selecting = true
                        chosen = ArrayList(songs.map { it.id })
                    }
                    PlaybackShortcut.COPY -> if (chosen.isNotEmpty()) onCopy(songs.filter { it.id in chosen }.map { it.id })
                    PlaybackShortcut.PASTE -> if (clipboardIds.isNotEmpty() && playlist.id != PlaylistStore.LIKED) {
                        val seen = playlist.tracks.toMutableSet()
                        if (clipboardIds.any { !seen.add(it) }) pendingPaste = playlist.id to clipboardIds.toList()
                        else paste(playlist.id, clipboardIds, false)
                    }
                    else -> Unit
                }
            }
            onSelectionHandled()
        }
    }
    SideEffect { onEditingChanged(playlist != null && (selecting || reorder || busy || naming || deleting)) }
    DisposableEffect(Unit) { onDispose { onEditingChanged(false) } }
    fun cancel() { selecting = false; chosen = arrayListOf() }
    fun back() {
        if (selecting) cancel()
        else if (onExitDetail != null) onExitDetail()
        else selected = null
    }
    BackHandler(isActive && playlist != null, onBack = ::back)
    var menuOpen by remember(selected) { mutableStateOf(false) }
    LaunchedEffect(createRequest) {
        if (createRequest != null) {
            if (!busy && !naming && !deleting && imported == null && notice == null) {
                cancel()
                selected = null
                menuOpen = false
                name = ""
                naming = true
            }
            onCreateRequestHandled()
        }
    }
    Column(modifier) {
        if (playlist == null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (onExitDetail != null) {
                    IconButton(onClick = onExitDetail) { Icon(painterResource(R.drawable.ic_arrow_left), contentDescription = "Back") }
                    Spacer(Modifier.weight(1f))
                }
                PlaylistOverflow(menuOpen, { menuOpen = it }) {
                    DropdownMenuItem(text = { Text("New playlist") }, onClick = { menuOpen = false; name = ""; naming = true })
                    DropdownMenuItem(text = { Text("Import M3U") }, enabled = !busy, onClick = { menuOpen = false; importer.launch(arrayOf("*/*")) })
                }
            }
            scrollStates.SaveableStateProvider("playlist-root") {
                LazyColumn(Modifier.testTag("playlist-root"), state = rememberLazyListState(), contentPadding = PaddingValues(bottom = LocalMediaPillInset.current)) {
                    items(playlists, key = { it.id }) { p ->
                        ListItem(modifier = Modifier.clickable(interactionSource = null, indication = null) { selected = p.id },
                            headlineContent = { Text(p.name) },
                            supportingContent = { Text("${p.tracks.count { it in index }} tracks") })
                        HorizontalDivider()
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = ::back) { Icon(painterResource(R.drawable.ic_arrow_left), contentDescription = "Back") }
                if (!selecting) PlaylistOverflow(menuOpen, { menuOpen = it }) {
                    if (playlist.id != PlaylistStore.LIKED) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; name = playlist.name; naming = true })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; deleting = true })
                    }
                    DropdownMenuItem(text = { Text("Export M3U8") }, enabled = !busy, onClick = {
                        menuOpen = false; exportId = playlist.id
                        exporter.launch(playlist.name.replace('/', '_') + ".m3u8")
                    })
                    DropdownMenuItem(text = { Text(if (reorder) "Done" else "Reorder") }, onClick = { menuOpen = false; cancel(); reorder = !reorder })
                }
            }
            if (selecting) Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton(onClick = { cancel() }) { Text("Cancel") }
                Text("${chosen.size} selected", modifier = Modifier.weight(1f))
                ContextOverflow { close ->
                    if (playlist.id != PlaylistStore.LIKED) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { close(); name = playlist.name; naming = true })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { close(); deleting = true })
                    }
                    SelectionMenuItems(songs.filter { it.id in chosen }, store, canPlay, onQueue,
                        chosen.size == songs.size, { chosen = if (chosen.size == songs.size) arrayListOf() else ArrayList(songs.map { it.id }) },
                        playlist.id, close)
                    DropdownMenuItem(text = { Text("Export M3U8") }, enabled = !busy, onClick = {
                        close(); exportId = playlist.id; exporter.launch(playlist.name.replace('/', '_') + ".m3u8")
                    })
                    DropdownMenuItem(text = { Text("Reorder") }, onClick = { close(); cancel(); reorder = true })
                }
            }
            if (actions && chosen.isNotEmpty()) TrackActionDialog(songs.filter { it.id in chosen }, store, canPlay, onQueue,
                onClose = { actions = false; cancel() }, removeFrom = playlist.id)
            key(playlists.map { it.id }) {
                val detailPager = rememberPagerState(initialPage = playlists.indexOfFirst { it.id == selected }.coerceAtLeast(0)) { playlists.size }
                LaunchedEffect(detailPager) {
                    snapshotFlow { detailPager.settledPage }.collect { page ->
                        playlists.getOrNull(page)?.let { selected = it.id }
                    }
                }
                HorizontalPager(state = detailPager, modifier = Modifier.weight(1f).fillMaxWidth(),
                    userScrollEnabled = !selecting && !reorder && !busy && !naming && !deleting && !menuOpen && playlists.size > 1,
                    key = { playlists[it].id }) { page ->
                    val pagePlaylist = playlists[page]
                    val pageSongs = remember(pagePlaylist, index) { pagePlaylist.tracks.mapNotNull { index[it] } }
                    Column(Modifier.fillMaxSize()) {
                        Text(pagePlaylist.name, style = MaterialTheme.typography.titleLarge)
                        Text("${pageSongs.size} tracks")
                        if (pageSongs.size != pagePlaylist.tracks.size) Text("Some saved tracks are unavailable.")
                        scrollStates.SaveableStateProvider("playlist-tracks-${pagePlaylist.id}") {
                            LazyColumn(Modifier.weight(1f).testTag("playlist-tracks-${pagePlaylist.id}"), state = rememberLazyListState(), contentPadding = PaddingValues(bottom = LocalMediaPillInset.current)) {
                                items(pageSongs.size, key = { position -> position }) { rowIndex ->
                                    val track = pageSongs[rowIndex]
                                    if (reorder) {
                                        val position = pagePlaylist.tracks.indexOf(track.id)
                                        ListItem(headlineContent = { Text(track.title) },
                                            supportingContent = { Text(track.artist) },
                                            trailingContent = {
                                                Row {
                                                    TextButton(enabled = position > 0, onClick = { store.move(pagePlaylist.id, track.id, -1) }) { Text("↑") }
                                                    TextButton(enabled = position < pagePlaylist.tracks.lastIndex, onClick = { store.move(pagePlaylist.id, track.id, 1) }) { Text("↓") }
                                                }
                                            })
                                        HorizontalDivider()
                                    } else ActionTrackRow(track, store, canPlay, selecting && pagePlaylist.id == selected, pagePlaylist.id == selected && track.id in chosen,
                                        { chosen = ArrayList(if (track.id in chosen) chosen.filterNot { it == track.id } else chosen + track.id) },
                                        { if (pagePlaylist.id == selected) { selecting = true; chosen = arrayListOf(track.id) } },
                                        { onPlay(pageSongs, track) }, onQueue, pagePlaylist.id, { onAlbum(track) }, { onArtist(track) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pendingPaste?.let { (id, ids) ->
        AlertDialog(onDismissRequest = { pendingPaste = null },
            title = { Text("Duplicate songs") },
            text = { Text("There are duplicate songs in this playlist. Are you sure you want to add these?") },
            confirmButton = { TextButton(onClick = { paste(id, ids, true); pendingPaste = null }) { Text("Yes") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingPaste = null }) { Text("No") }
                    TextButton(onClick = { paste(id, ids, false); pendingPaste = null }) { Text("Only paste original songs") }
                }
            })
    }
    if (busy) LinearProgressIndicator()
    imported?.let { result ->
        AlertDialog(onDismissRequest = { imported = null },
            title = { Text("Import ${result.name}?") },
            text = { Text("${result.ids.size} matched • ${result.missing} unmatched • ${result.duplicates} duplicates skipped") },
            confirmButton = { TextButton(enabled = result.ids.isNotEmpty(), onClick = {
                store.create(result.name, result.ids); imported = null
            }) { Text("Import") } },
            dismissButton = { TextButton(onClick = { imported = null }) { Text("Cancel") } })
    }
    notice?.let { message ->
        AlertDialog(onDismissRequest = { notice = null }, title = { Text("Playlist files") },
            text = { Text(message) }, confirmButton = { TextButton(onClick = { notice = null }) { Text("OK") } })
    }
    if (naming) {
        val nameFocus = remember { FocusRequester() }
        val saveName = {
            if (name.isNotBlank()) {
                if (playlist == null) store.create(name) else store.rename(playlist.id, name)
                naming = false
            }
        }
        AlertDialog(onDismissRequest = { naming = false },
        title = { Text(if (playlist == null) "New playlist" else "Rename playlist") },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") },
                modifier = Modifier.focusRequester(nameFocus).onPreviewKeyEvent { event ->
                    if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) saveName()
                        true
                    } else false
                })
            LaunchedEffect(Unit) { if (com.punchuinthef.yaamp.BuildConfig.DESKTOP_EDITION) nameFocus.requestFocus() }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = saveName) { Text("Save") } },
        dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } })
    }
    if (deleting && playlist != null) AlertDialog(onDismissRequest = { deleting = false },
        title = { Text("Delete ${playlist.name}?") },
        text = { Text("Your music files will not be deleted.") },
        confirmButton = { TextButton(onClick = { store.delete(playlist.id); scrollStates.removeState("playlist-tracks-${playlist.id}"); selected = null; deleting = false; onExitDetail?.invoke() }) { Text("Delete") } },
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

@Composable
private fun PlaylistOverflow(open: Boolean, onOpen: (Boolean) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box {
        IconButton(onClick = { onOpen(true) }) {
            val color = MaterialTheme.colorScheme.onSurface
            androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                for (i in -1..1) drawCircle(color, radius = 1.7.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2 + i * 6.dp.toPx()))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { onOpen(false) }, content = content)
    }
}
