package com.punchuinthef.yaamp.ui

import android.Manifest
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
import androidx.core.content.ContextCompat
import com.punchuinthef.yaamp.library.MusicRepository
import com.punchuinthef.yaamp.library.Track
import kotlinx.coroutines.CancellationException
import java.util.Locale

@Composable
fun LibraryScreen(modifier: Modifier = Modifier) {
    val controller = rememberPlaybackController()
    val context = LocalContext.current
    val repository = remember(context) { MusicRepository(context.applicationContext) }
    val permission = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) }
    var tracks by remember { mutableStateOf(emptyList<Track>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(granted, refresh) {
        if (granted) {
            loading = true
            error = null
            try {
                tracks = repository.scan()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Unable to scan music. Check media permissions and try again."
            } finally {
                loading = false
            }
        }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("YAAMP", style = MaterialTheme.typography.headlineMedium)
            if (granted) TextButton(onClick = { refresh++ }, enabled = !loading) { Text("Rescan") }
        }
        when {
            !granted -> {
                Text("Allow audio access to discover music stored on this device.")
                Button(onClick = { launcher.launch(permission) }) { Text("Allow audio access") }
                Text("If access was permanently denied, enable it in Android app settings.")
            }
            loading -> CircularProgressIndicator()
            error != null -> Text(error.orEmpty())
            else -> {
                Text("${tracks.size} tracks", style = MaterialTheme.typography.titleMedium)
                if (tracks.isEmpty()) Text("No indexed music found.")
                LazyColumn(Modifier.weight(1f)) {
                    items(tracks, key = { it.id }) { track ->
                        ListItem(
                            modifier = Modifier.clickable(enabled = controller != null) { controller?.playTrack(track) },
                            headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text("${track.artist} • ${track.album}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingContent = {
                                val seconds = track.durationMs.coerceAtLeast(0) / 1000
                                Text(String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60))
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
        PlaybackControls(controller)
    }
}
