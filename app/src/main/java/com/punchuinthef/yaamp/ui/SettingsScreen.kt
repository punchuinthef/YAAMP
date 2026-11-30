package com.punchuinthef.yaamp.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import android.provider.DocumentsContract
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.punchuinthef.yaamp.ui.theme.LocalAppearance
import com.punchuinthef.yaamp.ui.theme.ThemeMode

@Composable
fun SettingsScreen(onRescan: () -> Unit, modifier: Modifier = Modifier) {
    val appearance = LocalAppearance.current
    var lyricsDirectory by rememberSaveable { mutableStateOf<String?>(null) }
    val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) lyricsDirectory = DocumentsContract.getTreeDocumentId(uri)
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        Text("Appearance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text("Theme", style = MaterialTheme.typography.titleSmall)
        Column(Modifier.selectableGroup()) {
            ThemeMode.entries.forEach { mode ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(
                    selected = appearance.mode == mode, role = Role.RadioButton,
                    onClick = { appearance.select(mode) }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(selected = appearance.mode == mode, onClick = null)
                    Column {
                        Text(mode.label)
                        Text(when (mode) {
                            ThemeMode.LIGHT -> "Always use light mode"
                            ThemeMode.DARK -> "Always use dark mode"
                            ThemeMode.SYSTEM -> "Match Android appearance"
                            ThemeMode.OLED -> "Pure black background"
                        }, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        HorizontalDivider()
        Text("Library", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        TextButton(onClick = onRescan) { Text("Rescan music library") }
        Text("Discover new music on this device", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text("Lyrics", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text("Lyrics directory")
        Text(lyricsDirectory ?: "Not configured", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { lyricsPicker.launch(null) }) {
            Text(if (lyricsDirectory == null) "Choose lyrics directory" else "Change lyrics directory")
        }
        HorizontalDivider()
        Text("About YAAMP", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text("Yet Another Android Music Player")
        Text("Local music. Your library, your device.", style = MaterialTheme.typography.bodySmall)
    }
}
}
