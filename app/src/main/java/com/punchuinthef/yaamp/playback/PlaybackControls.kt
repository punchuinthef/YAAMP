package com.punchuinthef.yaamp.playback

import android.content.ComponentName
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.punchuinthef.yaamp.library.Track

@Composable
fun rememberPlaybackController(): MediaController? {
    val context = LocalContext.current.applicationContext
    var controller by remember { mutableStateOf<MediaController?>(null) }
    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        var disposed = false
        future.addListener({
            if (!disposed) controller = runCatching { future.get() }.getOrNull()
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            MediaController.releaseFuture(future)
        }
    }
    return controller
}

fun MediaController.playTrack(track: Track) {
    setMediaItem(MediaItem.Builder()
        .setMediaId(track.id.toString())
        .setUri(track.uri)
        .setMediaMetadata(MediaMetadata.Builder()
            .setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).build())
        .build())
    prepare()
    play()
}

@Composable
fun PlaybackControls(controller: MediaController?) {
    if (controller == null) return
    var title by remember(controller) { mutableStateOf(controller.mediaMetadata.title?.toString()) }
    var playing by remember(controller) { mutableStateOf(controller.playWhenReady) }
    var error by remember(controller) { mutableStateOf(controller.playerError?.message) }
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                title = player.mediaMetadata.title?.toString()
                playing = player.playWhenReady
                error = player.playerError?.message
            }
        }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }
    if (title != null || error != null) {
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            Text(title ?: "Playback", maxLines = 1)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row {
                Button(onClick = {
                    if (controller.playWhenReady) controller.pause() else {
                        if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                        if (controller.playbackState == Player.STATE_ENDED) controller.seekTo(0)
                        controller.play()
                    }
                }) { Text(if (playing) "Pause" else "Play") }
                TextButton(onClick = { controller.stop(); controller.clearMediaItems() }) { Text("Stop") }
            }
        }
    }
}
