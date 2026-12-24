package com.punchuinthef.yaamp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.punchuinthef.yaamp.artwork.Artwork
import com.punchuinthef.yaamp.library.AlbumGroup

@Composable
fun AlbumGrid(albums: List<AlbumGroup>, modifier: Modifier = Modifier, gridTag: String = "album-grid", onAlbum: (AlbumGroup) -> Unit) {
    var sort by rememberSaveable { mutableStateOf("Artist") }
    var menu by remember { mutableStateOf(false) }
    fun artist(group: AlbumGroup): String {
        val names = group.tracks.map { it.artist }.distinct()
        return if (names.size == 1) names.first() else "Various artists"
    }
    val sorted = remember(albums, sort) {
        if (sort == "Artist") albums.sortedWith(compareBy<AlbumGroup, String>(String.CASE_INSENSITIVE_ORDER) { artist(it) }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        else albums.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 8.dp)) {
            Box {
                TextButton(onClick = { menu = true }) { Text("Sort: " + sort) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    listOf("Artist", "Album").forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = { sort = option; menu = false })
                    }
                }
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val columns = (maxWidth.value / 155).toInt().coerceAtLeast(2)
                LazyVerticalGrid(columns = GridCells.Fixed(columns),
                    modifier = Modifier.testTag(gridTag),
                    state = rememberLazyGridState(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(bottom = 16.dp + LocalMediaPillInset.current)) {
                    items(sorted, key = { it.id }) { group ->
                        Column(Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) { onAlbum(group) },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                Artwork(group.tracks.firstOrNull()?.uri, maxWidth.value.toInt().coerceAtLeast(1),
                                    resolution = 512, shape = RoundedCornerShape(22.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(group.name, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            Text(artist(group) + " | " + group.tracks.size + if (group.tracks.size == 1) " track" else " tracks",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
