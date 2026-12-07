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
    var controller by remember { mutableStateOf<MediaController?>(null) }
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
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    Scaffold(positionIndicator = { PositionIndicator(scalingLazyListState = state) }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize().background(Color.Black),
            state = state,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item { Text("YAAMP", style = MaterialTheme.typography.title2) }
            if (!granted) {
                item { Text("Allow audio access to find music on your watch.", textAlign = TextAlign.Center) }
                item { Chip(label = { Text("Allow access") }, onClick = { launcher.launch(permission) }) }
                item { Text("If denied permanently, enable access in system settings.", style = MaterialTheme.typography.caption2, textAlign = TextAlign.Center) }
            } else {
                item { Text(if (loading) "Scanning…" else "${tracks.size} songs", style = MaterialTheme.typography.caption1) }
                item { Chip(label = { Text("Rescan") }, enabled = !loading, onClick = { refresh++ }) }
                if (currentTitle.isNotEmpty()) {
                    item { Text(currentTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { controller?.seekToPreviousMediaItem() }, modifier = Modifier.size(42.dp)) { Text("⏮") }
                            Button(onClick = { controller?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } } }, modifier = Modifier.size(48.dp)) { Text(if (playing) "Ⅱ" else "▶") }
                            Button(onClick = { controller?.seekToNextMediaItem() }, modifier = Modifier.size(42.dp)) { Text("⏭") }
                        }
                    }
                }
                playbackError?.let { message -> item { Text(message, textAlign = TextAlign.Center) } }
                if (loading) item { CircularProgressIndicator(modifier = Modifier.size(24.dp)) }
                error?.let { message -> item { Text(message, textAlign = TextAlign.Center) } }
                if (!loading && error == null && tracks.isEmpty()) item {
                    Text("No music found on this watch.", textAlign = TextAlign.Center)
                }
                items(tracks.size) { index ->
                    val track = tracks[index]
                    Column(Modifier.fillMaxWidth().clickable(enabled = controller != null) {
                        controller?.let { player ->
                            playbackError = null
                            val queue = tracks.map { song ->
                                MediaItem.Builder().setUri(song.uri).setMediaId(song.uri.toString())
                                    .setMediaMetadata(MediaMetadata.Builder().setTitle(song.title)
                                        .setArtist(song.artist).setAlbumTitle(song.album).build()).build()
                            }
                            player.setMediaItems(queue, index, 0L)
                            player.prepare()
                            player.play()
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
        }
    }
}
