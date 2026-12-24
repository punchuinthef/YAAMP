package com.punchuinthef.yaamp.playback

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import com.punchuinthef.yaamp.artwork.Artwork

@Composable
fun ArtworkQueuePager(uri: Uri?, controller: MediaController, revision: Int, maxArtworkSize: Int = 360) {
    val pager = rememberPagerState(pageCount = { 2 })
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth.value.toInt(), maxArtworkSize).coerceAtLeast(1)
        HorizontalPager(state = pager, modifier = Modifier.size(size.dp)) { page ->
            if (page == 0) {
                Artwork(uri, size, resolution = 1024, shape = RoundedCornerShape(32.dp))
            } else {
                val snapshot = remember(controller, revision) { queueSnapshot(controller) }
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Text("Queue", style = MaterialTheme.typography.titleLarge)
                    QueueSummary(snapshot)
                    Spacer(Modifier.height(8.dp))
                    QueueTrackList(snapshot, visible = pager.settledPage == 1,
                        onSelect = { playQueuedEntry(controller, snapshot, it) }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
