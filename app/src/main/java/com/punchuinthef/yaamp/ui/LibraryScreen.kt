package com.punchuinthef.yaamp.ui

import android.Manifest
import com.punchuinthef.yaamp.BuildConfig
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.media3.common.Player
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import com.punchuinthef.yaamp.playback.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity

import androidx.core.content.ContextCompat
import com.punchuinthef.yaamp.library.MusicRepository
import com.punchuinthef.yaamp.library.Track
import kotlinx.coroutines.CancellationException
import java.util.Locale

internal val LocalMediaPillInset = compositionLocalOf { 0.dp }

@Composable
fun LibraryScreen(modifier: Modifier = Modifier) {
    val controller = rememberPlaybackController()
    val context = LocalContext.current
    val repository = remember(context) { MusicRepository(context.applicationContext) }
    val permission = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) }
    var tracks by remember { mutableStateOf(if (granted) MusicRepository.cachedTracks().orEmpty() else emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var rebuild by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(granted, refresh) {
        if (granted) {
            loading = true
            error = null
            try {
                tracks = repository.scan(force = refresh > 0, rebuild = rebuild)
                rebuild = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Unable to scan music. Check media permissions and try again."
            } finally {
                loading = false
            }
        }
    }
    var page by rememberSaveable { mutableIntStateOf(0) }
    fun collapse() { page = 0 }
    var pillHeight by remember { mutableIntStateOf(0) }
    val pillInset = with(LocalDensity.current) { pillHeight.toDp() }
    var navigationRequest by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    var navigationSequence by rememberSaveable { mutableLongStateOf(0L) }
    var selectionRequest by remember { mutableStateOf<Pair<PlaybackShortcut, Long>?>(null) }
    var searchInputFocused by remember { mutableStateOf(false) }
    val shortcutFocus = remember { FocusRequester() }
    val shortcutModifier = if (BuildConfig.DESKTOP_EDITION) {
        Modifier.onPreviewKeyEvent { event ->
            val modifiers = (if (event.isCtrlPressed) 1 else 0) or
                (if (event.isShiftPressed) 2 else 0) or
                (if (event.isAltPressed) 4 else 0) or
                (if (event.isMetaPressed) 8 else 0)
            val pressed = ShortcutBinding(event.nativeKeyEvent.keyCode, modifiers)
            val action = PlaybackShortcut.entries.firstOrNull {
                val binding = ShortcutStore.read(context, it)
                binding.key != 0 && binding == pressed
            } ?: return@onPreviewKeyEvent false
            // Let the text field handle native text-editing shortcuts while it has focus.
            if (searchInputFocused && action != PlaybackShortcut.SEARCH) return@onPreviewKeyEvent false
            if (action == PlaybackShortcut.SELECT_ALL || action == PlaybackShortcut.COPY || action == PlaybackShortcut.PASTE) {
                if (page != 0) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0)
                    selectionRequest = action to ++navigationSequence
                return@onPreviewKeyEvent true
            }
            val destination = when (action) {
                PlaybackShortcut.ARTISTS -> 1
                PlaybackShortcut.ALBUMS -> 2
                PlaybackShortcut.SONGS -> 0
                PlaybackShortcut.PLAYLISTS -> 3
                PlaybackShortcut.NEW_PLAYLIST -> 5
                PlaybackShortcut.SETTINGS -> 4
                PlaybackShortcut.SEARCH -> 6
                else -> null
            }
            if (destination != null || action == PlaybackShortcut.PLAYER) {
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                    if (destination != null) {
                        page = 0
                        navigationRequest = destination to ++navigationSequence
                    } else page = if (page == 0) 1 else 0
                }
                return@onPreviewKeyEvent true
            }
            val player = controller ?: return@onPreviewKeyEvent false
            if (player.mediaItemCount == 0) return@onPreviewKeyEvent false
            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                when (action) {
                    PlaybackShortcut.PLAY_PAUSE -> {
                        if (player.playWhenReady) player.pause() else {
                            if (player.playbackState == Player.STATE_IDLE) player.prepare()
                            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                            player.play()
                        }
                    }
                    PlaybackShortcut.NEXT -> if (player.hasNextMediaItem()) player.seekToNextMediaItem()
                    PlaybackShortcut.PREVIOUS -> player.seekToPrevious()
                    PlaybackShortcut.SEEK_FORWARD -> player.seekTo((player.currentPosition + 5000L).coerceAtMost(player.duration.takeIf { it >= 0 } ?: Long.MAX_VALUE))
                    PlaybackShortcut.SEEK_BACK -> player.seekTo((player.currentPosition - 5000L).coerceAtLeast(0L))
                    PlaybackShortcut.SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                    PlaybackShortcut.REPEAT -> player.repeatMode = when (player.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    else -> Unit
                }
            }
            true
        }.focusRequester(shortcutFocus).focusable()
    } else Modifier
    LaunchedEffect(searchInputFocused) {
        if (BuildConfig.DESKTOP_EDITION && !searchInputFocused) shortcutFocus.requestFocus()
    }
    Box(modifier.fillMaxSize().then(shortcutModifier).padding(horizontal = 16.dp)) {
        CompositionLocalProvider(LocalMediaPillInset provides pillInset) {
        Column(Modifier.fillMaxSize()) {
        if (currentInterfaceMode() != InterfaceMode.DESKTOP || !granted || (tracks.isEmpty() && (loading || error != null)))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("YAAMP", style = MaterialTheme.typography.headlineMedium)
        }
        when {
            !granted -> {
                Text("Allow audio access to discover music stored on this device.")
                Button(onClick = { launcher.launch(permission) }) { Text("Allow audio access") }
                Text("If access was permanently denied, enable it in Android app settings.")
            }
            loading && tracks.isEmpty() -> CircularProgressIndicator()
            error != null && tracks.isEmpty() -> Column { Text(error.orEmpty()); TextButton(onClick = { refresh++ }) { Text("Retry") } }
            else -> {
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error != null) Text(error.orEmpty())
                if (tracks.isEmpty()) Text("No indexed music found.")
                LibraryBrowser(tracks, controller != null, { queue, track -> controller?.playQueue(queue, track) }, Modifier.weight(1f), { songs, next -> controller?.enqueueTracks(songs, next) }, onRescan = { refresh++ }, onRebuild = { rebuild = true; refresh++ }, navigationRequest = navigationRequest, selectionRequest = selectionRequest, onSelectionHandled = { selectionRequest = null }, onSearchInputFocus = { searchInputFocused = it })
            }
        }
        }
        }
        if (page != 0) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            PlaybackControls(controller, true, false, { page = 1 },
                {}, { collapse() }, Modifier.fillMaxSize())
        }
        if (page == 0) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { pillHeight = it.height }) {
            PlaybackControls(controller, false, false, { page = 1 }, {}, { collapse() })
        }
    }
    BackHandler(page != 0) { collapse() }
}
