package com.punchuinthef.yaamp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import com.punchuinthef.yaamp.library.*
import java.util.Locale
import com.punchuinthef.yaamp.artwork.Artwork
import android.net.Uri
import com.punchuinthef.yaamp.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun LibraryBrowser(tracks: List<Track>, canPlay: Boolean, onPlay: (List<Track>, Track) -> Unit, modifier: Modifier = Modifier, onQueue: (List<Track>, Boolean) -> Unit, onRescan: () -> Unit = {}, onRebuild: () -> Unit = onRescan, navigationRequest: Pair<Int, Long>? = null, selectionRequest: Pair<PlaybackShortcut, Long>? = null, onSelectionHandled: () -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { PlaylistStore(context) }
    val tabOrder = listOf(1, 2, 0, 3, 4)
    val navigationPreferences = remember(context) {
        context.getSharedPreferences("yaamp_navigation", android.content.Context.MODE_PRIVATE)
    }
    val initialTab = remember(navigationPreferences) {
        navigationPreferences.getInt("last_library_tab", 0).takeIf { it in 0..3 } ?: 0
    }
    val pager = rememberPagerState(initialPage = tabOrder.indexOf(initialTab)) { tabOrder.size }
    val tab = tabOrder[pager.currentPage]
    LaunchedEffect(pager, navigationPreferences) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val settledTab = tabOrder[page]
            if (settledTab != 4) {
                navigationPreferences.edit().putInt("last_library_tab", settledTab).apply()
            }
        }
    }
    val coroutineScope = rememberCoroutineScope()
    val pageStates = rememberSaveableStateHolder()
    // Own scroll state above both pagers so closing a detail or changing tabs cannot discard it.
    val destinationStates = rememberSaveableStateHolder()
    var playlistDetail by remember { mutableStateOf(false) }
    var playlistEditing by remember { mutableStateOf(false) }
    var savedArtistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedArtistAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    val artistId = if (tab == 1) savedArtistId else null
    val albumId = when (tab) { 1 -> savedArtistAlbumId; 2 -> savedAlbumId; else -> null }
    fun setArtist(id: Long?) { savedArtistId = id }
    fun setAlbum(pageTab: Int, id: Long?) {
        if (pageTab == 1) savedArtistAlbumId = id else if (pageTab == 2) savedAlbumId = id
    }
    val artists = remember(tracks) { tracks.artists() }
    val albums = remember(tracks) { tracks.albums() }
    val artist = artists.firstOrNull { it.id == artistId }
    val artistAlbums = remember(artist) { artist?.tracks?.albums().orEmpty() }
    val album = (if (artist != null) artistAlbums else albums).firstOrNull { it.id == albumId }
    var selecting by rememberSaveable(tab, artistId, albumId) { mutableStateOf(false) }
    var chosen by rememberSaveable(tab, artistId, albumId) { mutableStateOf(arrayListOf<Long>()) }
    var actions by remember { mutableStateOf(false) }
    val scope = album?.tracks ?: artist?.tracks ?: if (tab == 0) tracks else emptyList()
    val clipboard = remember { mutableStateOf<List<Long>>(emptyList()) }
    fun copySongs(ids: List<Long>) {
        if (ids.isEmpty()) return
        clipboard.value = ids
        val message = if (ids.size == 1) "1 song copied" else "${ids.size} songs copied"
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }
    LaunchedEffect(selectionRequest) {
        if (tab != 3 && selectionRequest != null) {
            when (selectionRequest.first) {
                PlaybackShortcut.SELECT_ALL -> if (scope.isNotEmpty()) {
                    selecting = true
                    chosen = ArrayList(scope.map { it.id })
                }
                PlaybackShortcut.COPY -> if (chosen.isNotEmpty()) {
                    copySongs(scope.filter { it.id in chosen }.map { it.id })
                }
                else -> Unit
            }
            onSelectionHandled()
        }
    }
    fun toggle(id: Long) { chosen = ArrayList(if (id in chosen) chosen.filterNot { it == id } else chosen + id) }
    fun cancel() { selecting = false; chosen = arrayListOf() }
    fun openAlbum(track: Track) { cancel(); coroutineScope.launch { savedAlbumId = track.albumId; pager.scrollToPage(1) } }
    fun openArtist(track: Track) { cancel(); coroutineScope.launch { savedArtistId = track.artistId; savedArtistAlbumId = null; pager.scrollToPage(0) } }
    val back: () -> Unit = { if (selecting) cancel() else if (albumId != null) setAlbum(tab, null) else setArtist(null) }
    BackHandler(enabled = selecting || artistId != null || albumId != null, onBack = back)
    var headerDrag by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 48.dp.toPx() }
    val headerState = rememberDraggableState { delta -> headerDrag += delta }
    val desktop = currentInterfaceMode() == InterfaceMode.DESKTOP
    val sections = listOf(1 to "Artists", 2 to "Albums", 0 to "Songs", 3 to "Playlists", 4 to "Settings")
    val menuIconColor = MaterialTheme.colorScheme.onSurface
    fun navigate(index: Int) {
        cancel()
        coroutineScope.launch { if (desktop) pager.scrollToPage(tabOrder.indexOf(index)) else pager.animateScrollToPage(tabOrder.indexOf(index)) }
    }
    var menuOpen by remember { mutableStateOf(false) }
    val navigationEnabled = !(tab == 3 && playlistEditing)
    var createPlaylistRequest by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(navigationRequest) {
        if (navigationEnabled) navigationRequest?.let {
            if (it.first == 5) {
                navigate(3)
                createPlaylistRequest = it.second
            } else navigate(it.first)
        }
    }
    LaunchedEffect(navigationEnabled) { if (!navigationEnabled) menuOpen = false }
    Column(modifier.fillMaxHeight()) {
        if (desktop) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { menuOpen = !menuOpen }, enabled = navigationEnabled) {
                        androidx.compose.foundation.Canvas(Modifier.size(24.dp).semantics {
                            contentDescription = if (menuOpen) "Close navigation menu" else "Open navigation menu"
                        }) {
                            val stroke = 2.dp.toPx()
                            val left = size.width * .18f
                            val right = size.width * .82f
                            val top = size.height * .25f
                            val bottom = size.height * .75f
                            if (menuOpen) {
                                drawLine(menuIconColor, Offset(left, top), Offset(right, bottom), stroke, StrokeCap.Round)
                                drawLine(menuIconColor, Offset(right, top), Offset(left, bottom), stroke, StrokeCap.Round)
                            } else {
                                listOf(top, size.height / 2, bottom).forEach { y ->
                                    drawLine(menuIconColor, Offset(left, y), Offset(right, y), stroke, StrokeCap.Round)
                                }
                            }
                        }
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false },
                        modifier = Modifier.width(224.dp), shape = RoundedCornerShape(20.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 3.dp, shadowElevation = 8.dp) {
                        Column(Modifier.padding(horizontal = 8.dp)) {
                            sections.filter { it.first != 4 }.forEach { (index, name) ->
                                DesktopNavigationItem(index, name, tab == index, false, navigationEnabled) {
                                    menuOpen = false
                                    navigate(index)
                                }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            DesktopNavigationItem(4, "Settings", tab == 4, false, navigationEnabled) {
                                menuOpen = false
                                navigate(4)
                            }
                        }
                    }
                }
                Text("YAAMP", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(12.dp))
                Text(sections.first { it.first == tab }.second,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!desktop) {
        Box(Modifier.fillMaxWidth().height(24.dp).draggable(
            state = headerState, orientation = Orientation.Horizontal,
            enabled = !selecting && !(tab == 3 && playlistEditing),
            onDragStarted = { headerDrag = 0f },
            onDragStopped = { velocity ->
                val direction = when {
                    headerDrag < -threshold || velocity < -900f -> 1
                    headerDrag > threshold || velocity > 900f -> -1
                    else -> 0
                }
                if (direction != 0) pager.animateScrollToPage((pager.currentPage + direction).coerceIn(0, tabOrder.lastIndex))
                headerDrag = 0f
            }
        ), contentAlignment = Alignment.Center) {
            Text("‹  Swipe between sections  ›", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(1 to "Artists", 2 to "Albums", 0 to "Songs", 3 to "Playlists", 4 to "Settings").forEach { (index, name) ->
                FilterChip(selected = tab == index, onClick = {
                    cancel()
                    coroutineScope.launch { pager.animateScrollToPage(tabOrder.indexOf(index)) }
                }, label = { Text(name) })
            }
        }
        HorizontalDivider()
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(),
            userScrollEnabled = !desktop && !selecting && artistId == null && albumId == null && !(tab == 3 && playlistDetail)) { page ->
            val pageTab = tabOrder[page]
            pageStates.SaveableStateProvider(pageTab) {
            Column(Modifier.fillMaxSize()) pageContent@{
        if (pageTab == 4) {
            SettingsScreen(onRescan, Modifier.weight(1f), onRebuild)
            return@pageContent
        }
        if (pageTab == 3) {
            PlaylistBrowser(tracks, store, canPlay, onPlay, Modifier.weight(1f), onQueue, ::openAlbum, ::openArtist, onDetailChanged = { playlistDetail = it }, onEditingChanged = { playlistEditing = it }, createRequest = if (tab == 3) createPlaylistRequest else null, onCreateRequestHandled = { createPlaylistRequest = null }, selectionRequest = if (tab == 3) selectionRequest else null, onSelectionHandled = onSelectionHandled, onCopy = ::copySongs, clipboardIds = clipboard.value, isActive = pageTab == tab)
            return@pageContent
        }
        val artist = if (pageTab == 1) artists.firstOrNull { it.id == savedArtistId } else null
        val artistAlbums = remember(artist) { artist?.tracks?.albums().orEmpty() }
        val album = when (pageTab) {
            1 -> artistAlbums.firstOrNull { it.id == savedArtistAlbumId }
            2 -> albums.firstOrNull { it.id == savedAlbumId }
            else -> null
        }
        if (pageTab == tab && (artistId != null || albumId != null)) IconButton(onClick = back) { Icon(painterResource(R.drawable.ic_arrow_left), contentDescription = "Back") }
        if (pageTab == tab && selecting) SelectionBar(chosen.size, chosen.size == scope.size,
            { chosen = if (chosen.size == scope.size) arrayListOf() else ArrayList(scope.map { it.id }) },
            { cancel() }, scope.filter { it.id in chosen }, store, canPlay, onQueue)
        if (pageTab == tab && actions && chosen.isNotEmpty()) TrackActionDialog(scope.filter { it.id in chosen }, store, canPlay, onQueue,
            onClose = { actions = false })
        if (album != null) {
            val siblings = if (artist != null) artistAlbums else albums
            key(artist?.id, siblings.map { it.id }) {
                val detailPager = rememberPagerState(initialPage = siblings.indexOfFirst { it.id == album.id }.coerceAtLeast(0)) { siblings.size }
                LaunchedEffect(detailPager) {
                    snapshotFlow { detailPager.settledPage }.collect { index ->
                        siblings.getOrNull(index)?.let { setAlbum(pageTab, it.id) }
                    }
                }
                HorizontalPager(state = detailPager, modifier = Modifier.weight(1f).fillMaxWidth(),
                    userScrollEnabled = !selecting && siblings.size > 1, key = { siblings[it].id }) { index ->
                    val item = siblings[index]
                    Column(Modifier.fillMaxSize()) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        destinationStates.SaveableStateProvider("album-tracks-$pageTab-${artist?.id}-${item.id}") {
                            LazyColumn(Modifier.weight(1f).testTag("album-tracks-$pageTab-${item.id}"), state = rememberLazyListState(), contentPadding = PaddingValues(bottom = LocalMediaPillInset.current)) {
                                items(item.tracks, key = { it.id }) { track ->
                                    ActionTrackRow(track, store, canPlay, selecting && item.id == albumId,
                                        item.id == albumId && track.id in chosen, { toggle(track.id) },
                                        { if (item.id == albumId) { selecting = true; chosen = arrayListOf(track.id) } },
                                        { onPlay(item.tracks, track) }, onQueue, onAlbum = { openAlbum(track) }, onArtist = { openArtist(track) })
                                }
                            }
                        }
                    }
                }
            }
            return@pageContent
        }
        if (artist != null) {
            key(artists.map { it.id }) {
                val detailPager = rememberPagerState(initialPage = artists.indexOfFirst { it.id == artist.id }.coerceAtLeast(0)) { artists.size }
                LaunchedEffect(detailPager) {
                    snapshotFlow { detailPager.settledPage }.collect { index ->
                        artists.getOrNull(index)?.let { setArtist(it.id) }
                    }
                }
                HorizontalPager(state = detailPager, modifier = Modifier.weight(1f).fillMaxWidth(),
                    userScrollEnabled = artists.size > 1, key = { artists[it].id }) { index ->
                    val item = artists[index]
                    val groups = remember(item) { item.tracks.albums() }
                    Column(Modifier.fillMaxSize()) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        destinationStates.SaveableStateProvider("artist-grid-${item.id}") {
                            AlbumGrid(groups, Modifier.weight(1f), gridTag = "artist-grid-${item.id}") {
                                setArtist(item.id)
                                setAlbum(pageTab, it.id)
                            }
                        }
                    }
                }
            }
            return@pageContent
        }
        key(pageTab) {
            if (pageTab == 2) {
                destinationStates.SaveableStateProvider("root-album-grid") {
                    AlbumGrid(albums, Modifier.weight(1f), gridTag = "root-album-grid") { setAlbum(pageTab, it.id) }
                }
            } else destinationStates.SaveableStateProvider("root-list-$pageTab") {
                LazyColumn(Modifier.weight(1f).testTag("library-root-$pageTab"), state = rememberLazyListState(), contentPadding = PaddingValues(bottom = LocalMediaPillInset.current)) {
                    if (pageTab == 1) items(artists, key = { it.id }) { group ->
                        GroupRow(group.name, "${group.tracks.size} tracks", artistPlaceholder = true) { setArtist(group.id) }
                    } else items(tracks, key = { it.id }) { ActionTrackRow(it, store, canPlay, selecting, it.id in chosen, { toggle(it.id) }, { selecting = true; chosen = arrayListOf(it.id) }, { onPlay(tracks, it) }, onQueue, onAlbum = { openAlbum(it) }, onArtist = { openArtist(it) }) }
                }
            }
        }
            }
            }
        }
    }
}

@Composable
private fun GroupRow(title: String, subtitle: String, uri: Uri? = null, artistPlaceholder: Boolean = false, onClick: () -> Unit) {
    ListItem(modifier = Modifier.clickable(interactionSource = null, indication = null, onClick = onClick),
        leadingContent = {
            if (artistPlaceholder) Surface(Modifier.size(48.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                Box(contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_user_round), contentDescription = null, modifier = Modifier.size(24.dp)) }
            } else Artwork(uri)
        },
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


@Composable
private fun DesktopNavigationItem(index: Int, name: String, selected: Boolean, narrow: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val icon = when (index) {
        1 -> R.drawable.ic_user_round
        2 -> R.drawable.ic_disc_3
        0 -> R.drawable.ic_eighth_note
        3 -> R.drawable.ic_list
        else -> R.drawable.ic_settings_sliders
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        shape = RoundedCornerShape(6.dp),
        color = if (selected) colors.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(24.dp)) {
                if (selected) Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(2.dp), color = colors.primary) {}
            }
            Spacer(Modifier.width(if (narrow) 4.dp else 12.dp))
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(if (narrow) 16.dp else 20.dp))
            Spacer(Modifier.width(if (narrow) 4.dp else 10.dp))
            Text(name, Modifier.weight(1f).padding(end = 4.dp),
                style = if (narrow) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
