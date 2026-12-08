package com.punchuinthef.yaamp.wear

import android.Manifest
import android.content.ComponentName
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.compose.foundation.clickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.flow.first
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.*
import kotlinx.coroutines.CancellationException
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { MusicScreen() } }
    }
}

@Composable
private fun MusicScreen() {
    val context = LocalContext.current
    var nativeTest by remember { mutableStateOf(false) }
    var nativePlayer by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var nativeStatus by remember { mutableStateOf("") }
    DisposableEffect(Unit) {
        onDispose { nativePlayer?.release(); nativePlayer = null }
    }
    androidx.compose.runtime.DisposableEffect(context) {
        val owner = context as? ComponentActivity
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                nativePlayer?.release()
                nativePlayer = null
                nativeStatus = ""
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var currentArtist by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    var currentTitle by remember { mutableStateOf("") }
    var playbackError by remember { mutableStateOf<String?>(null) }
    DisposableEffect(context) {
        val future = MediaController.Builder(context, SessionToken(context,
            ComponentName(context, WatchPlaybackService::class.java))).buildAsync()
        var disposed = false
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                playing = player.isPlaying
                currentTitle = player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
                currentArtist = player.currentMediaItem?.mediaMetadata?.artist?.toString().orEmpty()
            }
            override fun onPlayerError(error: PlaybackException) {
                playbackError = "Playback failed: " + error.errorCodeName
            }
        }
        future.addListener({
            if (!disposed) {
                try {
                    val connected = future.get()
                    controller = connected
                    connected.addListener(listener)
                    playing = connected.isPlaying
                    currentTitle = connected.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
                    currentArtist = connected.currentMediaItem?.mediaMetadata?.artist?.toString().orEmpty()
                } catch (_: Exception) { playbackError = "Playback service unavailable." }
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            controller?.removeListener(listener)
            MediaController.releaseFuture(future)
        }
    }
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
    var tracks by remember { mutableStateOf(emptyList<WatchTrack>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(granted, refresh) {
        if (granted) {
            loading = true
            error = null
            try {
                tracks = scanWatchMusic(context.applicationContext)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Unable to scan music." }
            finally { loading = false }
        } else tracks = emptyList()
    }
    var category by remember { mutableStateOf("Library") }
    var selectedArtist by remember { mutableStateOf<String?>(null) }
    var selectedAlbum by remember { mutableStateOf<Pair<String, String>?>(null) }
    val artists = remember(tracks) { tracks.groupBy { it.albumArtist }.toSortedMap(compareBy<String> { it.lowercase(Locale.ROOT) }.thenBy { it }) }
    val albums = remember(tracks) { tracks.groupBy { it.albumArtist to it.album }.entries.sortedWith(compareBy({ it.key.second.lowercase(Locale.ROOT) }, { it.key.first.lowercase(Locale.ROOT) })) }
    val visibleTracks = remember(tracks, selectedAlbum) {
        val album = selectedAlbum
        if (album == null) tracks else tracks.filter { it.albumArtist == album.first && it.album == album.second }
            .sortedWith(compareBy<WatchTrack> { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title.lowercase(Locale.ROOT) })
    }
    val queueItems by produceState<List<MediaItem>>(emptyList(), visibleTracks) {
        value = emptyList()
        value = withContext(Dispatchers.Default) {
            visibleTracks.map { song ->
                MediaItem.Builder().setUri(song.uri).setMediaId(song.uri.toString())
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(song.title)
                        .setArtist(song.artist).setAlbumTitle(song.album).build()).build()
            }
        }
    }
    val pager = rememberPagerState(pageCount = { if (!granted) 1 else if (currentTitle.isEmpty()) 2 else 3 })
    val scope = rememberCoroutineScope()
    val libraryState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val trackState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    fun openPage(page: Int) { scope.launch { pager.scrollToPage(page) } }
    fun browse(next: String, artist: String? = null) {
        category = next
        selectedArtist = artist
        scope.launch { libraryState.scrollToItem(0) }
    }
    fun openTracks(album: Pair<String, String>?) {
        selectedAlbum = album
        scope.launch { trackState.scrollToItem(0); pager.scrollToPage(1) }
    }
    BackHandler(pager.currentPage > 0 || category != "Library") {
        if (pager.currentPage > 0) openPage(pager.currentPage - 1)
        else if (selectedArtist != null) browse("Artists")
        else browse("Library")
    }
    Scaffold(positionIndicator = {
        when (pager.currentPage) {
            0 -> PositionIndicator(scalingLazyListState = libraryState)
            1 -> PositionIndicator(scalingLazyListState = trackState)
        }
    }) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize().background(Color.Black)) { page ->
            when (page) {
                0 -> ScalingLazyColumn(state = libraryState, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    item { Text("YAAMP", style = MaterialTheme.typography.title2) }
                    if (!granted) {
                        item { Text("Allow audio access to find music on your watch.", textAlign = TextAlign.Center) }
                        item { Chip(label = { Text("Allow access") }, onClick = { launcher.launch(permission) }) }
                        item { Text("If denied permanently, enable access in system settings.", textAlign = TextAlign.Center) }
                    } else {
                        if (category == "Library") {
                            item { Chip(label = { Text(if (nativeTest) "Engine: MediaPlayer" else "Engine: ExoPlayer") }, onClick = {
                                controller?.stop()
                                nativePlayer?.release()
                                nativePlayer = null
                                nativeStatus = ""
                                nativeTest = !nativeTest
                            }) }
                            item { LibraryEntry("Artists", "${artists.size} artists") { browse("Artists") } }
                            item { LibraryEntry("Albums", "${albums.size} albums") { browse("Albums") } }
                            item { LibraryEntry("All songs", "${tracks.size} songs") { openTracks(null) } }
                        } else {
                            item { Text(selectedArtist ?: category, textAlign = TextAlign.Center) }

                            if (category == "Artists" && selectedArtist == null) {
                                val entries = artists.entries.toList()
                                items(entries.size) { index ->
                                    val entry = entries[index]
                                    LibraryEntry(entry.key, "${entry.value.size} songs") { browse("Albums", entry.key) }
                                }
                            } else {
                                val entries = albums.filter { selectedArtist == null || it.key.first == selectedArtist }
                                items(entries.size) { index ->
                                    val entry = entries[index]
                                    LibraryEntry(entry.key.second, entry.key.first) { openTracks(entry.key) }
                                }
                            }
                        }
                        if (currentTitle.isNotEmpty()) item { Chip(label = { Text("Now playing") }, onClick = { openPage(2) }) }
                        item { Chip(label = { Text(if (loading) "Scanning…" else "Rescan") }, enabled = !loading, onClick = { refresh++ }) }
                        error?.let { message -> item { Text(message, textAlign = TextAlign.Center) } }
                    }
                }
                1 -> ScalingLazyColumn(state = trackState, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    item { Text(selectedAlbum?.second ?: "All songs", style = MaterialTheme.typography.title2, textAlign = TextAlign.Center) }
                    if (nativeTest) item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("MediaPlayer benchmark", textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.caption1)
                            if (nativeStatus.isNotEmpty()) Text(nativeStatus, textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.caption2, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            Chip(label = { Text("Stop test") }, onClick = {
                                nativePlayer?.release()
                                nativePlayer = null
                                nativeStatus = "Stopped"
                            })
                        }
                    }
                    if (loading) item { CircularProgressIndicator(modifier = Modifier.size(24.dp)) }
                    if (!loading && visibleTracks.isEmpty()) item { Text("No music found on this watch.", textAlign = TextAlign.Center) }
                    items(visibleTracks.size) { index ->
                        val track = visibleTracks[index]
                        Column(Modifier.fillMaxWidth().clickable(enabled = controller != null && queueItems.size == visibleTracks.size && queueItems.getOrNull(index)?.mediaId == track.uri.toString()) {
                            if (nativeTest) {
                                controller?.stop()
                                nativePlayer?.release()
                                nativePlayer = null
                                val started = SystemClock.elapsedRealtime()
                                val p = android.media.MediaPlayer()
                                nativePlayer = p
                                nativeStatus = "Preparing…"
                                Log.d("YAAMPNative", "select t=$started")
                                try {
                                    p.setAudioAttributes(android.media.AudioAttributes.Builder()
                                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
                                    p.setDataSource(context, track.uri)
                                    p.setOnPreparedListener { ready ->
                                        if (nativePlayer === ready) {
                                            Log.d("YAAMPNative", "prepared elapsed=${SystemClock.elapsedRealtime()-started}ms")
                                            try {
                                                ready.start()
                                                nativeStatus = "Playing: " + track.title
                                                Log.d("YAAMPNative", "start returned elapsed=${SystemClock.elapsedRealtime()-started}ms")
                                            } catch (_: Exception) {
                                                nativeStatus = "Start failed"
                                                ready.release()
                                                nativePlayer = null
                                            }
                                        }
                                    }
                                    p.setOnCompletionListener { finished ->
                                        if (nativePlayer === finished) {
                                            finished.release()
                                            nativePlayer = null
                                            nativeStatus = "Finished"
                                        }
                                    }
                                    p.setOnErrorListener { failed, what, extra ->
                                        if (nativePlayer === failed) {
                                            nativeStatus = "Error: $what / $extra"
                                            failed.release()
                                            nativePlayer = null
                                        }
                                        true
                                    }
                                    p.prepareAsync()
                                } catch (_: Exception) {
                                    p.release()
                                    nativePlayer = null
                                    nativeStatus = "Unable to play"
                                }
                            } else controller?.let { player ->
                                playbackError = null
                                val started = SystemClock.elapsedRealtime()
                                Log.d("YAAMPPlayback", "select t=$started index=$index count=${queueItems.size}")
                                val sameQueue = player.mediaItemCount == queueItems.size &&
                                    queueItems.indices.all { player.getMediaItemAt(it).mediaId == queueItems[it].mediaId }
                                if (sameQueue) player.seekTo(index, 0L)
                                else player.setMediaItems(queueItems, index, 0L)
                                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                                player.play()
                                Log.d("YAAMPPlayback", "command returned t=${SystemClock.elapsedRealtime()} reused=$sameQueue")
                                currentTitle = track.title
                                currentArtist = track.artist
                                scope.launch {
                                    snapshotFlow { pager.pageCount }.first { it >= 3 }
                                    pager.scrollToPage(2)
                                }
                            }
                        }.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, style = MaterialTheme.typography.caption1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val seconds = track.durationMs / 1000
                            Text(String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60),
                                style = MaterialTheme.typography.caption2, color = Color.LightGray)
                        }
                    }
                }
                2 -> Column(Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(currentTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.title2)
                    Text(currentArtist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.caption1)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { Log.d("YAAMPPlayback", "previous t=${SystemClock.elapsedRealtime()}"); controller?.seekToPreviousMediaItem() }, modifier = Modifier.size(42.dp)) { Text("⏮") }
                        Button(onClick = { controller?.let { if (it.playWhenReady) it.pause() else { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } } }, modifier = Modifier.size(48.dp)) { Text(if (playing) "Ⅱ" else "▶") }
                        Button(onClick = { Log.d("YAAMPPlayback", "next t=${SystemClock.elapsedRealtime()}"); controller?.seekToNextMediaItem() }, modifier = Modifier.size(42.dp)) { Text("⏭") }
                    }
                    playbackError?.let { Text(it, textAlign = TextAlign.Center, style = MaterialTheme.typography.caption2) }
                }
            }
        }
    }
}

@Composable
private fun LibraryEntry(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF242424)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.body1, color = Color.White)
        Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.caption1, color = Color.LightGray)
    }
}
