package com.punchuinthef.yaamp.playback

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController

@Composable
fun QueueDialog(controller: MediaController, revision: Int, onClose: () -> Unit) {
    val snapshot = remember(controller, revision) { queueSnapshot(controller) }
    AlertDialog(onDismissRequest = onClose, title = { Text("Queue") },
        text = {
            Column {
                QueueSummary(snapshot)
                Spacer(Modifier.height(8.dp))
                QueueTrackList(snapshot, visible = true,
                    onSelect = { playQueuedEntry(controller, snapshot, it) },
                    modifier = Modifier.heightIn(max = 320.dp))
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text("Close") } })
}
