package com.punchuinthef.yaamp.playback

import android.content.ComponentName
import android.net.Uri
import com.punchuinthef.yaamp.artwork.Artwork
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

fun MediaController.playQueue(tracks: List<Track>, selected: Track) {
    val index = tracks.indexOfFirst { it.id == selected.id }
    if (index < 0) return
    val items = tracks.map { track ->
        MediaItem.Builder().setMediaId(track.id.toString()).setUri(track.uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title)
                .setArtist(track.artist).setAlbumTitle(track.album).build()).build()
    }
    setMediaItems(items, index, 0L)
    prepare()
    play()
}

fun MediaController.enqueueTracks(tracks: List<Track>, next: Boolean) {
    if (tracks.isEmpty()) return
    // Bound each IPC payload; reverse chunks for insertion immediately after current.
    val chunks = tracks.chunked(100)
    (if (next) chunks.asReversed() else chunks).forEach { chunk ->
        val args = android.os.Bundle().apply {
            putLongArray("ids", chunk.map { it.id }.toLongArray())
            putStringArrayList("titles", ArrayList(chunk.map { it.title }))
            putStringArrayList("artists", ArrayList(chunk.map { it.artist }))
            putStringArrayList("albums", ArrayList(chunk.map { it.album }))
            putBoolean("next", next)
        }
        sendCustomCommand(androidx.media3.session.SessionCommand("yaamp.queue", android.os.Bundle.EMPTY), args)
    }
}

@Composable
fun PlaybackControls(controller: MediaController?) {
    if (controller == null) return
    var revision by remember(controller) { mutableIntStateOf(0) }
    var position by remember(controller) { mutableLongStateOf(controller.currentPosition) }
    var dragging by remember(controller) { mutableStateOf(false) }
    var seek by remember(controller) { mutableFloatStateOf(0f) }
    var queueOpen by remember(controller) { mutableStateOf(false) }
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                revision++
                if (!dragging) position = player.currentPosition
            }
        }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }
    LaunchedEffect(controller) {
        while (true) {
            if (!dragging) position = controller.currentPosition
            kotlinx.coroutines.delay(500)
        }
    }
    val snapshot = remember(controller, revision) {
        PlaybackSnapshot(controller.mediaMetadata.title?.toString(),
            controller.mediaMetadata.artist?.toString(), controller.playWhenReady,
            controller.duration.coerceAtLeast(0L), controller.shuffleModeEnabled,
            controller.repeatMode, controller.hasNextMediaItem(), controller.playerError?.message,
            controller.mediaItemCount)
    }
    if (snapshot.count == 0 && snapshot.error == null) return
    HorizontalDivider()
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Artwork(controller.currentMediaItem?.mediaId?.toLongOrNull()?.let {
                android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)
            }, 56)
            Column(Modifier.weight(1f)) {
                Text(snapshot.title ?: "Playback", maxLines = 1)
                snapshot.artist?.let { Text(it, maxLines = 1, style = MaterialTheme.typography.bodySmall) }
            }
        }
        snapshot.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val duration = snapshot.duration
        val fraction = if (duration > 0) (position.toDouble() / duration).toFloat().coerceIn(0f, 1f) else 0f
        Slider(value = if (dragging) seek else fraction, enabled = duration > 0 && controller.isCurrentMediaItemSeekable,
            onValueChange = { dragging = true; seek = it },
            onValueChangeFinished = {
                if (dragging && duration > 0) {
                    position = (seek * duration).toLong()
                    controller.seekTo(position)
                }
                dragging = false
            })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(if (dragging) (seek * duration).toLong() else position))
            Text(formatTime(duration))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = { controller.seekToPrevious() }) { Text("Prev") }
            Button(onClick = {
                if (controller.playWhenReady) controller.pause() else {
                    if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                    if (controller.playbackState == Player.STATE_ENDED) controller.seekTo(0)
                    controller.play()
                }
            }) { Text(if (snapshot.playing) "Pause" else "Play") }
            TextButton(onClick = { controller.seekToNextMediaItem() }, enabled = snapshot.next) { Text("Next") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = { controller.shuffleModeEnabled = !snapshot.shuffle }) {
                Text(if (snapshot.shuffle) "Shuffle on" else "Shuffle off")
            }
            TextButton(onClick = {
                controller.repeatMode = when (snapshot.repeat) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            }) { Text(when (snapshot.repeat) {
                Player.REPEAT_MODE_ALL -> "Repeat all"
                Player.REPEAT_MODE_ONE -> "Repeat one"
                else -> "Repeat off"
            }) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = { queueOpen = true }) { Text("Queue") }
            TextButton(onClick = { controller.stop(); controller.clearMediaItems(); queueOpen = false }) { Text("Stop") }
        }
    }
    if (queueOpen) QueueDialog(controller, revision) { queueOpen = false }
}

private data class PlaybackSnapshot(val title: String?, val artist: String?, val playing: Boolean,
    val duration: Long, val shuffle: Boolean, val repeat: Int, val next: Boolean,
    val error: String?, val count: Int)

private fun formatTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000
    return java.lang.String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
