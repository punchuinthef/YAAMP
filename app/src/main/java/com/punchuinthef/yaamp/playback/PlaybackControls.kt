package com.punchuinthef.yaamp.playback

import com.punchuinthef.yaamp.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import android.content.ComponentName
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import android.media.AudioManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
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
fun PlaybackControls(controller: MediaController?, expanded: Boolean, lyrics: Boolean, onExpand: () -> Unit, onLyrics: () -> Unit, onCollapse: () -> Unit, modifier: Modifier = Modifier) {
    if (controller == null) {
        if (expanded || lyrics) TextButton(onClick = onCollapse) { Text("Back") }
        return
    }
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
    if (snapshot.count == 0 && snapshot.error == null) {
        if (expanded || lyrics) TextButton(onClick = onCollapse) { Text("Back") }
        return
    }
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var volumeOpen by remember { mutableStateOf(false) }
    var volume by remember { mutableFloatStateOf(0f) }
    val artworkUri = controller.currentMediaItem?.mediaId?.toLongOrNull()?.let {
        android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)
    }
    val togglePlay = {
        if (controller.playWhenReady) controller.pause() else {
            if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
            if (controller.playbackState == Player.STATE_ENDED) controller.seekTo(0)
            controller.play()
        }
    }
    val openVolume = {
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
        volumeOpen = true
    }
    var dragOffset by remember(expanded, lyrics) { mutableFloatStateOf(0f) }
    val dragScope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onCollapse)
    val density = LocalDensity.current
    val dragGesture = Modifier.pointerInput(expanded, lyrics) {
        detectVerticalDragGestures(
            onDragStart = { dragOffset = 0f },
            onVerticalDrag = { change, amount -> change.consume(); dragOffset = (dragOffset + amount).coerceAtLeast(0f) },
            onDragCancel = {
                dragScope.launch { Animatable(dragOffset).animateTo(0f, tween(180)) { dragOffset = value } }
            },
            onDragEnd = {
                val close = dragOffset > 80.dp.toPx()
                val target = if (close) size.height.toFloat() + 1000.dp.toPx() else 0f
                dragScope.launch {
                    Animatable(dragOffset).animateTo(target, tween(200)) { dragOffset = value }
                    if (close) dismiss()
                    dragOffset = 0f
                }
            })
    }
    if (!expanded && !lyrics) {
        Row(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.weight(1f), shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(interactionSource = null, indication = null, onClick = onExpand), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Artwork(artworkUri, 44, shape = androidx.compose.foundation.shape.CircleShape)
                        Column(Modifier.weight(1f)) {
                            Text(snapshot.title ?: "Playback", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(snapshot.artist.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    PlaybackIcon(if (snapshot.playing) R.drawable.ic_pause else R.drawable.ic_play, if (snapshot.playing) "Pause" else "Play", togglePlay, size = 20)
                    PlaybackIcon(R.drawable.ic_eighth_note, "Lyrics", onLyrics, size = 20)
                    VolumePopup(volumeOpen, { volumeOpen = false }, volume, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat(), openVolume) { volume = it; audio.setStreamVolume(AudioManager.STREAM_MUSIC, it.toInt(), 0) }
                }
            }
        }
    } else Column(modifier.fillMaxWidth().graphicsLayer { translationY = dragOffset }.verticalScroll(rememberScrollState()).padding(8.dp)) {
        Row(Modifier.fillMaxWidth().then(dragGesture), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (lyrics) "Lyrics" else "Now Playing", style = MaterialTheme.typography.titleMedium)
            PlaybackIcon(R.drawable.ic_chevron_down, "Collapse", onCollapse)
        }
        if (!lyrics) {
            BoxWithConstraints(Modifier.fillMaxWidth().then(dragGesture), contentAlignment = Alignment.Center) {
                val artSize = minOf(maxWidth.value.toInt(), 360).coerceAtLeast(48)
                val cardShape = RoundedCornerShape(32.dp)
                Box(Modifier.size(artSize.dp).clip(cardShape)) {
                    Artwork(artworkUri, artSize, resolution = 1024, shape = cardShape)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                        0f to Color.Transparent, 0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.82f))))
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 18.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Icon(painterResource(if (snapshot.playing) R.drawable.ic_pause else R.drawable.ic_play),
                                contentDescription = if (snapshot.playing) "Playing" else "Paused",
                                tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(snapshot.title ?: "Playback", color = Color.White,
                                style = MaterialTheme.typography.titleLarge, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                        Text(snapshot.artist.orEmpty(), color = Color.White,
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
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
        if (lyrics) {
            Text("Synced lyrics will be available in Phase 8.", modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp).then(dragGesture).padding(vertical = 24.dp))
        } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            PlaybackIcon(R.drawable.ic_skip_back, "Previous", { controller.seekToPrevious() }, size = 26)
            FilledIconButton(onClick = togglePlay, modifier = Modifier.size(64.dp)) {
                Icon(painterResource(if (snapshot.playing) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = if (snapshot.playing) "Pause" else "Play", modifier = Modifier.size(32.dp))
            }
            PlaybackIcon(R.drawable.ic_skip_forward, "Next", { controller.seekToNextMediaItem() }, size = 26, enabled = snapshot.next)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            PlaybackIcon(R.drawable.ic_shuffle, if (snapshot.shuffle) "Shuffle on" else "Shuffle off",
                { controller.shuffleModeEnabled = !snapshot.shuffle }, active = snapshot.shuffle, size = 22)
            PlaybackIcon(when (snapshot.repeat) {
                Player.REPEAT_MODE_ALL -> R.drawable.ic_repeat
                Player.REPEAT_MODE_ONE -> R.drawable.ic_repeat_1
                else -> R.drawable.ic_repeat_off
            }, when (snapshot.repeat) {
                Player.REPEAT_MODE_ALL -> "Repeat all"
                Player.REPEAT_MODE_ONE -> "Repeat one"
                else -> "Repeat off"
            }, {
                controller.repeatMode = when (snapshot.repeat) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            }, active = snapshot.repeat != Player.REPEAT_MODE_OFF, size = 22)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            PlaybackIcon(R.drawable.ic_list, "Queue", { queueOpen = true })
            VolumePopup(volumeOpen, { volumeOpen = false }, volume, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat(), openVolume) { volume = it; audio.setStreamVolume(AudioManager.STREAM_MUSIC, it.toInt(), 0) }
            PlaybackIcon(R.drawable.ic_eighth_note, "Lyrics", onLyrics)
        }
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

@Composable
private fun PlaybackIcon(resource: Int, description: String, onClick: () -> Unit,
    size: Int = 24, enabled: Boolean = true, active: Boolean = false) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (active) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent,
            contentColor = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
        )) {
        Icon(painterResource(resource), contentDescription = description, modifier = Modifier.size(size.dp))
    }
}

@Composable
private fun VolumePopup(open: Boolean, close: () -> Unit, volume: Float, maximum: Float,
    show: () -> Unit, change: (Float) -> Unit) {
    Box {
        PlaybackIcon(R.drawable.ic_volume, "Volume", show, size = 20)
        if (open) androidx.compose.ui.window.Popup(
            alignment = Alignment.TopCenter,
            offset = androidx.compose.ui.unit.IntOffset(0, -with(LocalDensity.current) { 184.dp.roundToPx() }),
            onDismissRequest = close,
            properties = androidx.compose.ui.window.PopupProperties(focusable = true)
        ) {
            Surface(shape = RoundedCornerShape(24.dp), tonalElevation = 6.dp, shadowElevation = 4.dp) {
                Box(Modifier.size(44.dp, 176.dp), contentAlignment = Alignment.Center) {
                    Slider(value = volume, onValueChange = change, valueRange = 0f..maximum.coerceAtLeast(1f),
                        modifier = Modifier.layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0,
                                maxWidth = constraints.maxHeight, maxHeight = constraints.maxWidth))
                            layout(placeable.height, placeable.width) {
                                placeable.placeWithLayer((placeable.height - placeable.width) / 2,
                                    (placeable.width - placeable.height) / 2) { rotationZ = -90f; scaleY = 0.45f }
                            }
                        })
                }
            }
        }
    }
}
