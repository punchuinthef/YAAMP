package com.punchuinthef.yaamp.wear

import android.Manifest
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
                if (loading) item { CircularProgressIndicator(modifier = Modifier.size(24.dp)) }
                error?.let { message -> item { Text(message, textAlign = TextAlign.Center) } }
                if (!loading && error == null && tracks.isEmpty()) item {
                    Text("No music found on this watch.", textAlign = TextAlign.Center)
                }
                items(tracks.size) { index ->
                    val track = tracks[index]
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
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
