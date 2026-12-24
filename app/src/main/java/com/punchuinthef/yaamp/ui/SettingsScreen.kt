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
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import com.punchuinthef.yaamp.playback.LyricsCache
import com.punchuinthef.yaamp.library.MusicRepository
import com.punchuinthef.yaamp.playback.buildLyricsIndex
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
fun SettingsScreen(onRescan: () -> Unit, modifier: Modifier = Modifier, onRebuild: () -> Unit = onRescan) {
    val appearance = LocalAppearance.current
    val context = LocalContext.current
    var musicRevision by remember { mutableStateOf(0) }
    var confirmMusic by remember { mutableStateOf<String?>(null) }
    val config = rememberLyricsConfiguration(context)
    val lyricsDirectory = config.uri
    val accessible = rememberLyricsAccess(context, lyricsDirectory)
    var pickerError by rememberSaveable { mutableStateOf<String?>(null) }
    val cache = remember(context) { LyricsCache.shared(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val revision by cache.revision.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var cacheMessage by remember { mutableStateOf<String?>(null) }
    val stats by produceState<LyricsCache.Stats?>(null, revision, busy) {
        if (!busy) value = withContext(Dispatchers.IO) { runCatching { cache.stats() }.getOrNull() }
    }
    fun manageCache(refresh: Boolean) {
        scope.launch {
            busy = true
            cacheMessage = null
            try {
                cache.clear()
                if (refresh && lyricsDirectory != null) {
                    withContext(Dispatchers.IO) {
                        cache.index(lyricsDirectory, false) { buildLyricsIndex(context, lyricsDirectory) }
                    }
                }
                cacheMessage = if (refresh) "Lyrics database refreshed." else "Lyrics database cleared."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { cacheMessage = "Unable to manage lyrics database." }
            finally { cache.invalidate(); busy = false }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear lyrics database?") },
        text = { Text("Cached lyrics and the file index will be removed. Original LRC and TXT files will not be deleted.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; manageCache(false) }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
    )
    val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            if (LyricsDirectoryStore.save(context, uri)) {
                pickerError = null
                manageCache(false)
            } else pickerError = "Unable to retain folder access. Please choose another directory."
        }
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = LocalMediaPillInset.current).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        if (com.punchuinthef.yaamp.BuildConfig.DESKTOP_EDITION) {
            KeyboardShortcutSettings()
            HorizontalDivider()
        }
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
        Text("Media pill alignment", style = MaterialTheme.typography.titleSmall)
        Text("Applies to wide displays only", style = MaterialTheme.typography.bodySmall)
        val pillRight = rememberMediaPillRight(context)
        Column(Modifier.selectableGroup()) {
            listOf(false, true).forEach { right ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                    selected = pillRight == right, role = Role.RadioButton,
                    onClick = { mediaPillPreferences(context).edit().putBoolean("align_right", right).apply() }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(selected = pillRight == right, onClick = null)
                    Text(if (right) "Right" else "Left")
                }
            }
        }
        HorizontalDivider()
        Text("Library", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        TextButton(onClick = onRescan) { Text("Rescan music library") }
        Text("Discover new music on this device", style = MaterialTheme.typography.bodySmall)
        Text("Music library database", style = MaterialTheme.typography.titleSmall)
        val musicStats by produceState<Pair<Long, Long>?>(null, musicRevision) {
            while (true) {
                value = runCatching { MusicRepository.cacheStats(context.applicationContext) }.getOrNull()
                delay(2000)
            }
        }
        musicStats?.let { (count, bytes) ->
            Text("Cached tracks: $count")
            Text("Database size: ${android.text.format.Formatter.formatFileSize(context, bytes)}")
        }
        TextButton(onClick = { confirmMusic = "rebuild" }) { Text("Rebuild music database") }
        TextButton(onClick = { confirmMusic = "clear" }) { Text("Clear music database") }
        confirmMusic?.let { action ->
            AlertDialog(onDismissRequest = { confirmMusic = null },
                title = { Text(if (action == "clear") "Clear music database?" else "Rebuild music database?") },
                text = { Text("Original music files, playlists and liked songs will not be deleted.") },
                confirmButton = { TextButton(onClick = {
                    confirmMusic = null
                    if (action == "rebuild") onRebuild()
                    else scope.launch { MusicRepository.clearCache(context.applicationContext); musicRevision++ }
                }) { Text("Confirm") } },
                dismissButton = { TextButton(onClick = { confirmMusic = null }) { Text("Cancel") } })
        }
        HorizontalDivider()
        Text("Lyrics", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text("Lyrics directory")
        Text(lyricsDirectory?.let { DocumentsContract.getTreeDocumentId(it) } ?: "Not configured", style = MaterialTheme.typography.bodySmall)
        if (lyricsDirectory != null && accessible == false) Text("Lyrics folder is no longer accessible.", color = MaterialTheme.colorScheme.error)
        pickerError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        TextButton(enabled = !busy, onClick = { lyricsPicker.launch(null) }) {
            Text(if (lyricsDirectory == null) "Choose lyrics directory" else "Change lyrics directory")
        }
        if (lyricsDirectory != null) TextButton(enabled = !busy, onClick = {
            LyricsDirectoryStore.remove(context)
            pickerError = null
            manageCache(false)
        }) { Text("Remove lyrics directory") }
        HorizontalDivider()
        Text("Lyrics cache", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        stats?.let {
            Text("Indexed files: ${it.files}")
            Text("Cached lyrics: ${it.parsed}")
            Text("Database size: ${android.text.format.Formatter.formatFileSize(context, it.bytes)}")
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton(enabled = !busy && lyricsDirectory != null && accessible == true, onClick = { manageCache(true) }) {
            Text("Refresh lyrics database")
        }
        TextButton(enabled = !busy, onClick = { confirmClear = true }) {
            Text("Clear lyrics database", color = MaterialTheme.colorScheme.error)
        }
        cacheMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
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

private fun mediaPillPreferences(context: Context) =
    context.getSharedPreferences("yaamp_media_pill", Context.MODE_PRIVATE)

@Composable
internal fun rememberMediaPillRight(context: Context): Boolean {
    val prefs = remember(context) { mediaPillPreferences(context) }
    var right by remember(prefs) { mutableStateOf(prefs.getBoolean("align_right", true)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "align_right") right = prefs.getBoolean("align_right", true)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        right = prefs.getBoolean("align_right", true)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return right
}


internal enum class PlaybackShortcut(val label: String, val defaultKey: Int, val defaultModifiers: Int = 1) {
    PLAY_PAUSE("Play / Pause", android.view.KeyEvent.KEYCODE_SPACE),
    NEXT("Next track", android.view.KeyEvent.KEYCODE_DPAD_RIGHT),
    PREVIOUS("Previous track", android.view.KeyEvent.KEYCODE_DPAD_LEFT),
    ARTISTS("Artists", android.view.KeyEvent.KEYCODE_1),
    ALBUMS("Albums", android.view.KeyEvent.KEYCODE_2),
    SONGS("Songs", android.view.KeyEvent.KEYCODE_3),
    PLAYLISTS("Playlists", android.view.KeyEvent.KEYCODE_4),
    SETTINGS("Settings", android.view.KeyEvent.KEYCODE_COMMA),
    SEEK_FORWARD("Seek forward 5 seconds", android.view.KeyEvent.KEYCODE_DPAD_RIGHT, 3),
    SEEK_BACK("Seek backward 5 seconds", android.view.KeyEvent.KEYCODE_DPAD_LEFT, 3),
    SHUFFLE("Toggle shuffle", android.view.KeyEvent.KEYCODE_S),
    REPEAT("Cycle repeat", android.view.KeyEvent.KEYCODE_R),
    PLAYER("Expand / collapse player", android.view.KeyEvent.KEYCODE_E),
    NEW_PLAYLIST("New playlist", android.view.KeyEvent.KEYCODE_N),
    SELECT_ALL("Select all songs", android.view.KeyEvent.KEYCODE_A),
    COPY("Copy selected songs", android.view.KeyEvent.KEYCODE_C),
    PASTE("Paste songs into playlist", android.view.KeyEvent.KEYCODE_V),
    SEARCH("Search library", android.view.KeyEvent.KEYCODE_F)
}

internal data class ShortcutBinding(val key: Int, val modifiers: Int) {
    val label: String get() {
        if (key == 0) return "Disabled"
        val parts = mutableListOf<String>()
        if (modifiers and 1 != 0) parts.add("Ctrl")
        if (modifiers and 2 != 0) parts.add("Shift")
        if (modifiers and 4 != 0) parts.add("Alt")
        if (modifiers and 8 != 0) parts.add("Meta")
        parts.add(android.view.KeyEvent.keyCodeToString(key).removePrefix("KEYCODE_").removePrefix("DPAD_"))
        return parts.joinToString(" + ")
    }
}

internal object ShortcutStore {
    fun prefs(context: Context) = context.getSharedPreferences("yaamp_shortcuts", Context.MODE_PRIVATE)
    fun default(action: PlaybackShortcut) = ShortcutBinding(action.defaultKey, action.defaultModifiers)
    fun read(context: Context, action: PlaybackShortcut): ShortcutBinding {
        val p = prefs(context)
        return ShortcutBinding(p.getInt(action.name + "_key", action.defaultKey), p.getInt(action.name + "_mods", action.defaultModifiers))
    }
    fun save(context: Context, action: PlaybackShortcut, binding: ShortcutBinding) {
        prefs(context).edit().putInt(action.name + "_key", binding.key)
            .putInt(action.name + "_mods", binding.modifiers).apply()
    }
    fun reset(context: Context) { prefs(context).edit().clear().apply() }
}

@Composable
private fun KeyboardShortcutSettings() {
    val context = LocalContext.current
    var revision by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<PlaybackShortcut?>(null) }
    val bindings = remember(revision) { PlaybackShortcut.entries.associateWith { ShortcutStore.read(context, it) } }
    Text("Keyboard shortcuts", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Text("Some combinations are reserved by Android. Choose an alternative if a shortcut does not respond.", style = MaterialTheme.typography.bodySmall)
    PlaybackShortcut.entries.forEach { action ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(action.label, Modifier.weight(1f))
            TextButton(onClick = { editing = action }) { Text(bindings.getValue(action).label) }
        }
    }
    TextButton(onClick = { ShortcutStore.reset(context); revision++ }) { Text("Reset all shortcuts") }
    editing?.let { action ->
        val original = bindings.getValue(action)
        var keyCode by remember(action) { mutableStateOf(original.key) }
        var modifiers by remember(action) { mutableStateOf(original.modifiers) }
        var menu by remember(action) { mutableStateOf(false) }
        val keys = listOf(0, android.view.KeyEvent.KEYCODE_COMMA, android.view.KeyEvent.KEYCODE_SPACE,
            android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
            android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN) +
            (android.view.KeyEvent.KEYCODE_A..android.view.KeyEvent.KEYCODE_Z).toList() +
            (android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9).toList() +
            (android.view.KeyEvent.KEYCODE_F1..android.view.KeyEvent.KEYCODE_F12).toList()
        val candidate = ShortcutBinding(keyCode, modifiers)
        val conflict = keyCode != 0 && bindings.any { (other, binding) -> other != action && binding == candidate }
        AlertDialog(onDismissRequest = { editing = null },
            title = { Text(action.label) },
            text = {
                Column {
                    Box {
                        TextButton(onClick = { menu = true }) { Text("Key: " + ShortcutBinding(keyCode, 0).label) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.heightIn(max = 280.dp)) {
                            keys.forEach { code ->
                                DropdownMenuItem(text = { Text(ShortcutBinding(code, 0).label) }, onClick = { keyCode = code; menu = false })
                            }
                        }
                    }
                    listOf("Ctrl" to 1, "Shift" to 2, "Alt" to 4, "Meta" to 8).forEach { (label, bit) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = modifiers and bit != 0, onCheckedChange = { checked ->
                                modifiers = if (checked) modifiers or bit else modifiers and bit.inv()
                            })
                            Text(label)
                        }
                    }
                    Text(candidate.label)
                    if (conflict) Text("Already assigned to another action.", color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { val d = ShortcutStore.default(action); keyCode = d.key; modifiers = d.modifiers }) { Text("Restore default") }
                }
            },
            confirmButton = { TextButton(enabled = !conflict, onClick = {
                ShortcutStore.save(context, action, candidate); revision++; editing = null
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } })
    }
}
