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
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.punchuinthef.yaamp.ui.theme.LocalAppearance
import com.punchuinthef.yaamp.ui.theme.ThemeMode

@Composable
fun SettingsScreen(onRescan: () -> Unit, modifier: Modifier = Modifier) {
    val appearance = LocalAppearance.current
    val context = LocalContext.current
    val config = rememberLyricsConfiguration(context)
    val lyricsDirectory = config.uri
    val accessible = rememberLyricsAccess(context, lyricsDirectory)
    var pickerError by rememberSaveable { mutableStateOf<String?>(null) }
    val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            if (LyricsDirectoryStore.save(context, uri)) {
                pickerError = null
            } else pickerError = "Unable to retain folder access. Please choose another directory."
        }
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
        Text(lyricsDirectory?.let { DocumentsContract.getTreeDocumentId(it) } ?: "Not configured", style = MaterialTheme.typography.bodySmall)
        if (lyricsDirectory != null && accessible == false) Text("Lyrics folder is no longer accessible.", color = MaterialTheme.colorScheme.error)
        pickerError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        TextButton(onClick = { lyricsPicker.launch(null) }) {
            Text(if (lyricsDirectory == null) "Choose lyrics directory" else "Change lyrics directory")
        }
        if (lyricsDirectory != null) TextButton(onClick = {
            LyricsDirectoryStore.remove(context)
            pickerError = null
        }) { Text("Remove lyrics directory") }
        HorizontalDivider()
        Text("About YAAMP", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text("Yet Another Android Music Player")
        Text("Local music. Your library, your device.", style = MaterialTheme.typography.bodySmall)
    }
}
}

internal data class LyricsConfiguration(val uri: Uri?, val declined: Boolean)

@Composable
internal fun rememberLyricsConfiguration(context: Context): LyricsConfiguration {
    var config by remember(context) { mutableStateOf(LyricsDirectoryStore.configuration(context)) }
    DisposableEffect(context) {
        val prefs = LyricsDirectoryStore.preferences(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            config = LyricsDirectoryStore.configuration(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        config = LyricsDirectoryStore.configuration(context)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return config
}

@Composable
internal fun rememberLyricsAccess(context: Context, uri: Uri?): Boolean? {
    val access by produceState<Boolean?>(null, context, uri) {
        value = null
        if (uri != null) {
            while (true) {
                value = withContext(Dispatchers.IO) { LyricsDirectoryStore.isAccessible(context, uri) }
                delay(3000)
            }
        }
    }
    return access
}

internal object LyricsDirectoryStore {
    private const val PREFS = "yaamp_lyrics"
    private const val KEY = "directory_uri"

    fun preferences(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun configuration(context: Context): LyricsConfiguration {
        val prefs = preferences(context)
        return LyricsConfiguration(prefs.getString(KEY, null)?.let(Uri::parse), prefs.getBoolean("setup_declined", false))
    }

    fun setupDeclined(context: Context) = configuration(context).declined
    fun read(context: Context) = configuration(context).uri

    fun declineSetup(context: Context) {
        preferences(context).edit().putBoolean("setup_declined", true).apply()
    }

    fun isAccessible(context: Context, uri: Uri): Boolean = try {
        val resolver = context.contentResolver
        resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission } &&
            resolver.query(DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)),
                arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use {
                it.moveToFirst() && it.getString(0) == DocumentsContract.Document.MIME_TYPE_DIR
            } == true
    } catch (_: Exception) { false }

    private fun release(context: Context, uri: Uri) {
        try {
            context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) { }
    }

    fun save(context: Context, uri: Uri): Boolean {
        val old = read(context)
        return try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            preferences(context).edit().putString(KEY, uri.toString()).putBoolean("setup_declined", true).apply()
            if (old != null && old != uri) release(context, old)
            true
        } catch (_: SecurityException) { false }
    }

    fun remove(context: Context) {
        val old = read(context)
        preferences(context).edit().remove(KEY).remove("setup_declined").apply()
        if (old != null) release(context, old)
    }
}
