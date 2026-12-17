package com.punchuinthef.yaamp.playback

import com.punchuinthef.yaamp.R
import com.punchuinthef.yaamp.ui.rememberMediaPillRight
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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
import com.punchuinthef.yaamp.library.MusicRepository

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
    val lifecycle = (LocalContext.current as? androidx.lifecycle.LifecycleOwner)?.lifecycle
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> foreground = lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(controller, expanded, lyrics, foreground) {
        if (!foreground) return@LaunchedEffect
        while (true) {
            if (!dragging) position = controller.currentPosition
            kotlinx.coroutines.delay(if (expanded || lyrics) 100 else 500)
        }
    }
    val snapshot = remember(controller, revision) {
        PlaybackSnapshot(controller.mediaMetadata.title?.toString(),
            controller.mediaMetadata.artist?.toString(), controller.playWhenReady,
            controller.duration.coerceAtLeast(0L), controller.shuffleModeEnabled,
            controller.repeatMode, controller.hasNextMediaItem(), controller.playerError?.message,
            controller.mediaItemCount, controller.mediaMetadata.albumTitle?.toString())
    }
    if (snapshot.count == 0 && snapshot.error == null) {
        if (expanded || lyrics) TextButton(onClick = onCollapse) { Text("Back") }
        return
    }
    val artworkUri = controller.currentMediaItem?.mediaId?.toLongOrNull()?.let {
        android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)
    }
    val lyricsTrack = remember(artworkUri) { MusicRepository.cachedTracks()?.firstOrNull { it.uri == artworkUri } }
    val togglePlay = {
        if (controller.playWhenReady) controller.pause() else {
            if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
            if (controller.playbackState == Player.STATE_ENDED) controller.seekTo(0)
            controller.play()
        }
    }
    var dragOffset by remember(expanded, lyrics) { mutableFloatStateOf(0f) }
    val dragScope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onCollapse)
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    val dragGesture = Modifier.pointerInput(expanded, lyrics) {
        detectVerticalDragGestures(
            onDragStart = { dragOffset = 0f },
            onVerticalDrag = { change, amount -> if (scroll.value == 0 && (amount > 0 || dragOffset > 0)) { change.consume(); dragOffset = (dragOffset + amount).coerceAtLeast(0f) } },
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
        val alignRight = rememberMediaPillRight(LocalContext.current)
        BoxWithConstraints(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
            contentAlignment = if (alignRight) Alignment.CenterEnd else Alignment.CenterStart) {
            val pillWidth = if (maxWidth >= 600.dp) maxWidth * 0.48f else maxWidth
            Surface(Modifier.width(pillWidth), shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 8.dp) {
                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(interactionSource = null, indication = null, onClick = onExpand), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Artwork(artworkUri, 44, shape = androidx.compose.foundation.shape.CircleShape)
                        Column(Modifier.weight(1f)) {
                            Text(snapshot.title ?: "Playback", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(snapshot.artist.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    PlaybackIcon(R.drawable.ic_skip_back, "Previous", { controller.seekToPrevious() }, size = 20)
                    PlaybackIcon(if (snapshot.playing) R.drawable.ic_pause else R.drawable.ic_play, if (snapshot.playing) "Pause" else "Play", togglePlay, size = 20)
                    PlaybackIcon(R.drawable.ic_skip_forward, "Next", { controller.seekToNextMediaItem() }, size = 20, enabled = snapshot.next)
                }
            }
        }
    } else BoxWithConstraints(modifier.fillMaxSize().graphicsLayer { translationY = dragOffset }.padding(8.dp)) {
        val wide = maxWidth >= 600.dp && maxHeight >= 400.dp && !lyrics
        Column(Modifier.fillMaxSize().then(if (wide) Modifier else Modifier.verticalScroll(scroll))) {
        Row(Modifier.fillMaxWidth().then(dragGesture), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Now Playing", style = MaterialTheme.typography.titleMedium)
            PlaybackIcon(R.drawable.ic_chevron_down, "Collapse", onCollapse)
        }
        val controls: @Composable () -> Unit = {
        if (!lyrics && !wide) {
            Text(snapshot.title ?: "Playback", style = MaterialTheme.typography.headlineSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(snapshot.artist.orEmpty(), style = MaterialTheme.typography.bodyMedium)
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            PlaybackIcon(R.drawable.ic_shuffle, if (snapshot.shuffle) "Shuffle on" else "Shuffle off",
                { controller.shuffleModeEnabled = !snapshot.shuffle }, active = snapshot.shuffle, size = 22)
            PlaybackIcon(R.drawable.ic_skip_back, "Previous", { controller.seekToPrevious() }, size = 26)
            FilledIconButton(onClick = togglePlay, modifier = Modifier.size(64.dp)) {
                Icon(painterResource(if (snapshot.playing) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = if (snapshot.playing) "Pause" else "Play", modifier = Modifier.size(32.dp))
            }
            PlaybackIcon(R.drawable.ic_skip_forward, "Next", { controller.seekToNextMediaItem() }, size = 26, enabled = snapshot.next)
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

        }
        val lyricsPreview: @Composable () -> Unit = {
            if (foreground) LyricsSection(artworkUri, snapshot.title.orEmpty(), snapshot.artist.orEmpty(), positionMs = position, inline = wide, album = snapshot.album.orEmpty().ifBlank { lyricsTrack?.album.orEmpty() },
                albumArtist = lyricsTrack?.albumArtist.orEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    PlaybackIcon(R.drawable.ic_skip_back, "Previous", { controller.seekToPrevious() })
                    PlaybackIcon(if (snapshot.playing) R.drawable.ic_pause else R.drawable.ic_play,
                        if (snapshot.playing) "Pause" else "Play", togglePlay)
                    PlaybackIcon(R.drawable.ic_skip_forward, "Next", { controller.seekToNextMediaItem() }, enabled = snapshot.next)
                }
            }
        }
        if (wide) {
            Row(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    val artworkSize = minOf(maxWidth.value, (maxHeight - 100.dp).value).toInt().coerceAtLeast(1)
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        ArtworkQueuePager(artworkUri, controller, revision, maxArtworkSize = artworkSize)
                        Spacer(Modifier.height(12.dp))
                        Text(snapshot.title ?: "Playback", style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(snapshot.artist.orEmpty(), style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter) { lyricsPreview() }
                    Spacer(Modifier.height(12.dp))
                    controls()
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 600.dp && !lyrics) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { ArtworkQueuePager(artworkUri, controller, revision) }
                        Column(Modifier.weight(1f)) { controls() }
                    }
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        if (!lyrics) {
                            ArtworkQueuePager(artworkUri, controller, revision)
                            Spacer(Modifier.height(16.dp))
                        }
                        controls()
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            lyricsPreview()
            Spacer(Modifier.height(16.dp))
        }
        }

    }
}

private data class PlaybackSnapshot(val title: String?, val artist: String?, val playing: Boolean,
    val duration: Long, val shuffle: Boolean, val repeat: Int, val next: Boolean,
    val error: String?, val count: Int, val album: String?)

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
