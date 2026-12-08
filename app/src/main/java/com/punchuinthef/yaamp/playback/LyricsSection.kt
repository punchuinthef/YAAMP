package com.punchuinthef.yaamp.playback

import android.net.Uri
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import com.punchuinthef.yaamp.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.punchuinthef.yaamp.ui.LyricsDirectoryStore
import com.punchuinthef.yaamp.ui.rememberLyricsConfiguration
import com.punchuinthef.yaamp.ui.rememberLyricsAccess
import android.provider.MediaStore
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.punchuinthef.yaamp.artwork.ArtworkLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.Context
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

internal sealed interface LyricsPreview {
    object Loading : LyricsPreview
    object Missing : LyricsPreview
    object Unavailable : LyricsPreview
    object Ambiguous : LyricsPreview
    object TooLarge : LyricsPreview
    data class Found(val document: LrcDocument, val trackUri: Uri) : LyricsPreview {
        val lines = document.lines.map { it.text }.filter { it.isNotBlank() }
    }
}

@Composable
fun LyricsSection(uri: Uri?, trackTitle: String = "", artist: String = "", positionMs: Long = 0L, inline: Boolean = false, playbackControls: @Composable () -> Unit = {}) {
    var fullLyrics by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    val config = rememberLyricsConfiguration(context)
    val directory = config.uri
    val declined = config.declined
    val accessible = rememberLyricsAccess(context, directory)
    var pickerError by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { selected ->
        if (selected != null) {
            if (LyricsDirectoryStore.save(context, selected)) {
                pickerError = false
            } else pickerError = true
        }
    }
    val fallback = MaterialTheme.colorScheme.surfaceVariant
    val tint by produceState(fallback, uri, fallback) {
        value = fallback
        if (uri != null) {
            val bitmap = ArtworkLoader.load(context, uri, 64)
            if (bitmap != null) {
                val rgb = withContext(Dispatchers.Default) {
                    var r = 0L; var g = 0L; var b = 0L; var n = 0
                    for (y in 0 until bitmap.height step 4) for (x in 0 until bitmap.width step 4) {
                        val pixel = bitmap.getPixel(x, y)
                        r += android.graphics.Color.red(pixel)
                        g += android.graphics.Color.green(pixel)
                        b += android.graphics.Color.blue(pixel)
                        n++
                    }
                    if (n == 0) null else Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
                }
                if (rgb != null) value = androidx.compose.ui.graphics.lerp(rgb, Color.Black, 0.68f)
            }
        }
    }
    val cache = remember(context) { LyricsCache.shared(context) }
    val refreshVersion by cache.revision.collectAsState()
    var scanning by remember(directory, refreshVersion) { mutableStateOf(false) }
    val showLoading by produceState(false, uri, directory, refreshVersion) {
        value = false
        kotlinx.coroutines.delay(250)
        value = true
    }
    val refreshScope = rememberCoroutineScope()
    val requestRefresh: () -> Unit = { refreshScope.launch {
        cache.clear()
        cache.invalidate()
    } }
    var scanFailed by remember(directory, accessible, refreshVersion) { mutableStateOf(false) }
    val index by produceState<Map<String, List<Uri>>?>(null, directory, accessible, refreshVersion) {
        value = null
        if (directory != null && accessible == true) {
            try {
                value = withContext(Dispatchers.IO) {
                    cache.index(directory, false) {
                        withContext(Dispatchers.Main) { scanning = true }
                        try { buildLyricsIndex(context, directory) } finally { withContext(Dispatchers.Main) { scanning = false } }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { scanFailed = true }
        }
    }
    val result by produceState<LyricsPreview>(LyricsPreview.Loading, uri, index, directory, refreshVersion) {
        value = LyricsPreview.Loading
        val files = index
        if (uri != null && files != null) {
            value = withContext(Dispatchers.IO) {
                try {
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    val matches = name?.let { findLyricsMatches(it, files) }
                    when {
                        name == null -> LyricsPreview.Unavailable
                        matches.isNullOrEmpty() -> LyricsPreview.Missing
                        matches.size != 1 -> LyricsPreview.Ambiguous
                        else -> cache.lyrics(directory!!, matches.single(), uri) { readLyricsPreview(context, matches.single(), uri) }
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { LyricsPreview.Unavailable }
            }
        } else if (uri == null) value = LyricsPreview.Unavailable
    }
    val found = (result as? LyricsPreview.Found)?.takeIf { it.trackUri == uri }
    val activeIndex = found?.document?.activeLineIndex(positionMs) ?: -1
    val canOpen = directory != null && accessible == true && index != null && found != null
    if (inline && canOpen) {
        Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(24.dp), color = tint,
            contentColor = if (tint == fallback) MaterialTheme.colorScheme.onSurfaceVariant else Color.White) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Lyrics", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Box {
                        TextButton(onClick = { menuOpen = true }) { Text("⋮", color = LocalContentColor.current) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Refresh lyrics") }, onClick = {
                                menuOpen = false
                                requestRefresh()
                            })
                        }
                    }
                }
                SyncedLyricsList(uri, found?.document, positionMs, activeIndex, Modifier.weight(1f), inline = true)
            }
        }
        return
    }
    Surface(onClick = { fullLyrics = true }, enabled = canOpen && !inline, modifier = if (inline) Modifier.fillMaxSize() else Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = tint,
        contentColor = if (tint == fallback) MaterialTheme.colorScheme.onSurfaceVariant else Color.White) {
        Column(Modifier.then(if (inline) Modifier.fillMaxSize() else Modifier).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (canOpen) "Lyrics preview" else "Lyrics", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (directory != null && accessible == true && !canOpen) {
                    if (inline) { Box {
                        TextButton(onClick = { menuOpen = true }) { Text("⋮", color = LocalContentColor.current) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Refresh lyrics") }, onClick = {
                                menuOpen = false
                                requestRefresh()
                            })
                        }
                    } } else TextButton(onClick = { requestRefresh() }) { Text("Refresh lyrics") }
                }
            }
            if (directory == null) {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (declined) {
                        Text("Lyrics not set up!", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Text("Head to Settings to set up Lyrics!", textAlign = TextAlign.Center)
                    } else {
                        Text("Lyrics aren't set up!", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Text("Would you like to set them up now?", textAlign = TextAlign.Center)
                        Button(onClick = { picker.launch(null) }) { Text("Setup Lyrics") }
                        TextButton(onClick = {
                            LyricsDirectoryStore.declineSetup(context)
                        }) { Text("Not now") }
                    }
                    if (pickerError) Text("Unable to retain folder access. Please try another directory.", textAlign = TextAlign.Center)
                }
            } else if (accessible == null) {
                if (showLoading) Text("Checking lyrics folder…")
            } else if (accessible == false) {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Uh oh! Your lyrics folder is no longer accessible!", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Text("It may have been moved or deleted. Head to Settings to set up Lyrics again!", textAlign = TextAlign.Center)
                }
            } else if (index == null) {
                if (scanFailed || showLoading) Text(if (scanFailed) "Unable to scan lyrics folder." else if (scanning) "Scanning lyrics folder…" else "Loading lyrics…")
            } else when (val state = result) {
                LyricsPreview.Loading -> { if (showLoading) Text("Loading lyrics…") }
                LyricsPreview.Missing -> Column(Modifier.fillMaxWidth().then(if (inline) Modifier.weight(1f) else Modifier).padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = if (inline) Arrangement.spacedBy(12.dp, Alignment.CenterVertically) else Arrangement.spacedBy(12.dp)) {
                    Text("Uh oh! No lyrics file detected!", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Text("Supported file types include LRC and TXT.", textAlign = TextAlign.Center)
                }
                LyricsPreview.Unavailable -> Text("Unable to read lyrics. Check that the file is accessible and try refreshing.")
                LyricsPreview.Ambiguous -> Text("Multiple matching lyrics files found. Check for duplicate filenames and refresh lyrics.")
                LyricsPreview.TooLarge -> Text("Lyrics file is too large to display.")
                is LyricsPreview.Found -> if (found == null) { if (showLoading) Text("Loading lyrics…") } else Column(Modifier.heightIn(max = 156.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.lines.take(3).forEachIndexed { i, line ->
                        Text(line, style = MaterialTheme.typography.titleMedium,
                            color = LocalContentColor.current.copy(alpha = listOf(1f, 0.72f, 0.42f)[i]),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    if (fullLyrics && !inline) {
        Dialog(onDismissRequest = { fullLyrics = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = tint,
                contentColor = if (tint == fallback) MaterialTheme.colorScheme.onSurfaceVariant else Color.White) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { fullLyrics = false }) {
                            Icon(painterResource(R.drawable.ic_chevron_down), contentDescription = "Close lyrics")
                        }
                        Text("Lyrics", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Box {
                            TextButton(onClick = { menuOpen = true }) { Text("⋮", color = LocalContentColor.current) }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(text = { Text("Refresh lyrics") }, onClick = {
                                    menuOpen = false
                                    requestRefresh()
                                })
                            }
                        }
                    }
                    Text(trackTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(artist, style = MaterialTheme.typography.bodyMedium)
                    SyncedLyricsList(uri, found?.document, positionMs, activeIndex, Modifier.weight(1f))
                    playbackControls()
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricsList(uri: Uri?, document: LrcDocument?, positionMs: Long, activeIndex: Int, modifier: Modifier, inline: Boolean = false) {
                    key(uri) {
                        val timed = remember(document) { document?.lines?.any { it.timeMs != null && it.text.isNotBlank() } == true }
                        val visibleLines = remember(document) {
                            document?.lines?.withIndex()?.filter { it.value.text.isNotBlank() }.orEmpty()
                        }
                        val target = remember(visibleLines, activeIndex) {
                            visibleLines.indexOfFirst { it.index == activeIndex }
                        }
                        val listState = rememberLazyListState()
                        BoxWithConstraints(modifier.fillMaxWidth()) {
                            val anchor = if (inline) 0.15f else 0.30f
                            val topPadding = if (timed) maxHeight * anchor else 24.dp
                            val bottomPadding = if (timed) maxHeight * (1f - anchor) else 24.dp
                            val fontSize = if (inline) (maxWidth.value / 13f).coerceIn(18f, 28f) else 28f
                            LaunchedEffect(document, timed, target) {
                                if (timed && target >= 0) {
                                    listState.animateScrollToItem(target)
                                }
                            }
                            LazyColumn(Modifier.fillMaxSize(), state = listState,
                                contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
                                verticalArrangement = Arrangement.spacedBy(if (inline) 12.dp else 16.dp)) {
                            itemsIndexed(visibleLines) { _, entry ->
                                val index = entry.index
                                val line = entry.value
                                val alpha = when {
                                    !timed || line.timeMs == null -> 1f
                                    index == activeIndex -> 1f
                                    activeIndex >= 0 && index < activeIndex -> 0.4f
                                    activeIndex < 0 && line.timeMs <= positionMs -> 0.4f
                                    else -> 0.6f
                                }
                                Text(line.text,
                                    style = if (timed) MaterialTheme.typography.headlineSmall.copy(fontSize = fontSize.sp, lineHeight = (fontSize * 36f / 28f).sp)
                                        else MaterialTheme.typography.headlineSmall,
                                    color = LocalContentColor.current.copy(alpha = LocalContentColor.current.alpha * alpha),
                                    fontWeight = when {
                                        !timed || line.timeMs == null -> FontWeight.Normal
                                        index == activeIndex -> FontWeight.Bold
                                        else -> FontWeight.Medium
                                    })
                            }
                        }
                        }
                    }
}

private fun lyricsKey(name: String): String = name.substringBeforeLast('.').lowercase(Locale.ROOT)

private val paddedTrackNumber = Regex("""^0+(?=\d+\s)""")
private val lyricsWhitespace = Regex("""[\s\p{Z}]+""")
private val embeddedUnderscore = Regex("""(?<=[\p{L}\p{N}])_(?=[\p{L}\p{N}])""")

private fun normaliseLyricsKey(key: String): String =
    java.text.Normalizer.normalize(key, java.text.Normalizer.Form.NFC)
        .replace('\u2018', '\'')
        .replace('\u2019', '\'')
        .replace(embeddedUnderscore, "'")
        .replace(lyricsWhitespace, " ")
        .trim()
        .replace(paddedTrackNumber, "")

internal fun <T> findLyricsMatches(name: String, files: Map<String, List<T>>): List<T>? {
    val key = lyricsKey(name)
    files[key]?.let { return it }
    val unpadded = key.replace(paddedTrackNumber, "")
    val trackMatches = files.entries.filter { it.key.replace(paddedTrackNumber, "") == unpadded }
        .flatMap { it.value }
    if (trackMatches.isNotEmpty()) return trackMatches
    val normalised = normaliseLyricsKey(key)
    return files.entries.filter { normaliseLyricsKey(it.key) == normalised }
        .flatMap { it.value }.takeIf { it.isNotEmpty() }
}

internal suspend fun buildLyricsIndex(context: Context, tree: Uri): Map<String, List<Uri>> {
    val resolver = context.contentResolver
    val found = mutableMapOf<String, MutableList<Uri>>()
    val pending = ArrayDeque<String>()
    val visited = mutableSetOf<String>()
    pending.add(DocumentsContract.getTreeDocumentId(tree))
    while (pending.isNotEmpty()) {
        coroutineContext.ensureActive()
        val parent = pending.removeFirst()
        if (!visited.add(parent)) continue
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        resolver.query(children, arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        ), null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                coroutineContext.ensureActive()
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) pending.add(id)
                else if ((name.endsWith(".lrc", ignoreCase = true) || name.endsWith(".txt", ignoreCase = true))) {
                    found.getOrPut(lyricsKey(name)) { mutableListOf() }
                        .add(DocumentsContract.buildDocumentUriUsingTree(tree, id))
                }
            }
        } ?: throw java.io.IOException("Unable to list lyrics folder")
    }
    return found
}

private fun readLyricsPreview(context: Context, uri: Uri, trackUri: Uri): LyricsPreview {
    val stream = context.contentResolver.openInputStream(uri) ?: return LyricsPreview.Unavailable
    val bytes = stream.use {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = it.read(buffer)
            if (count < 0) break
            if (output.size() + count > 1024 * 1024) return LyricsPreview.TooLarge
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?: return LyricsPreview.Unavailable
    val source = bytes.toString(Charsets.UTF_8)
    val document = if (name.endsWith(".txt", ignoreCase = true)) {
        LrcDocument(staticLyricsLines(source, true).map { LrcLine(null, it) }, emptyMap())
    } else LrcParser.parse(source)
    return if (document.lines.none { it.text.isNotBlank() }) LyricsPreview.Missing
    else LyricsPreview.Found(document, trackUri)
}

 
// Disposable, app-private persistent cache. Original files are never modified.
internal class LyricsCache(private val context: Context) : android.database.sqlite.SQLiteOpenHelper(
    context.applicationContext, "lyrics_cache.db", null, 1
) {
    companion object {
        @Volatile private var instance: LyricsCache? = null
        fun shared(context: Context): LyricsCache = instance ?: synchronized(this) {
            instance ?: LyricsCache(context).also { instance = it }
        }
    }
    private val lock = kotlinx.coroutines.sync.Mutex()
    private val changes = kotlinx.coroutines.flow.MutableStateFlow(0)
    val revision: kotlinx.coroutines.flow.StateFlow<Int> = changes
    fun invalidate() { changes.value = changes.value + 1 }
    suspend fun clear() = withContext(Dispatchers.IO) {
        lock.lock()
        try {
            val db = writableDatabase
            db.beginTransaction()
            try {
                db.delete("parsed", null, null)
                db.delete("files", null, null)
                db.delete("roots", null, null)
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
            db.execSQL("VACUUM")
        } finally { lock.unlock() }
    }
    data class Stats(val files: Long, val parsed: Long, val bytes: Long)
    fun stats(): Stats {
        val db = readableDatabase
        fun count(table: String) = db.rawQuery("SELECT COUNT(*) FROM " + table, null).use { it.moveToFirst(); it.getLong(0) }
        return Stats(count("files"), count("parsed"), context.getDatabasePath("lyrics_cache.db").length())
    }
    override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
        db.execSQL("CREATE TABLE roots (root TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE files (root TEXT NOT NULL, name TEXT NOT NULL, uri TEXT NOT NULL, PRIMARY KEY(root,name,uri))")
        db.execSQL("CREATE TABLE parsed (root TEXT NOT NULL, uri TEXT NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(root,uri))")
    }
    override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS parsed")
        db.execSQL("DROP TABLE IF EXISTS files")
        db.execSQL("DROP TABLE IF EXISTS roots")
        onCreate(db)
    }

    suspend fun index(root: Uri, refresh: Boolean, scan: suspend () -> Map<String, List<Uri>>): Map<String, List<Uri>> {
        lock.lock()
        try {
        val key = root.toString()
        val db = writableDatabase
        if (!refresh && db.rawQuery("SELECT 1 FROM roots WHERE root=?", arrayOf(key)).use { it.moveToFirst() }) {
            val result = linkedMapOf<String, MutableList<Uri>>()
            db.rawQuery("SELECT name,uri FROM files WHERE root=?", arrayOf(key)).use {
                while (it.moveToNext()) result.getOrPut(it.getString(0)) { mutableListOf() }.add(Uri.parse(it.getString(1)))
            }
            return result
        }
        val result = scan()
        coroutineContext.ensureActive()
        db.beginTransaction()
        try {
            db.delete("parsed", null, null)
            db.delete("files", null, null)
            db.delete("roots", null, null)
            result.forEach { (name, uris) -> uris.forEach { uri ->
                db.execSQL("INSERT OR IGNORE INTO files VALUES (?,?,?)", arrayOf(key, name, uri.toString()))
            } }
            db.execSQL("INSERT INTO roots VALUES (?)", arrayOf(key))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return result
        } finally { lock.unlock() }
    }

    fun lyrics(root: Uri, file: Uri, track: Uri, load: () -> LyricsPreview): LyricsPreview {
        val key = root.toString()
        val uri = file.toString()
        val db = writableDatabase
        val payload = db.rawQuery("SELECT payload FROM parsed WHERE root=? AND uri=?", arrayOf(key, uri)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        if (payload != null) {
            try {
                val json = org.json.JSONObject(payload)
                val lines = json.getJSONArray("lines")
                val metadata = json.getJSONObject("metadata")
                val document = LrcDocument((0 until lines.length()).map { i ->
                    val line = lines.getJSONArray(i)
                    LrcLine(if (line.isNull(0)) null else line.getLong(0), line.getString(1))
                }, metadata.keys().asSequence().associateWith { metadata.getString(it) })
                return LyricsPreview.Found(document, track)
            } catch (_: org.json.JSONException) {
                db.delete("parsed", "root=? AND uri=?", arrayOf(key, uri))
            }
        }
        val result = load()
        if (result is LyricsPreview.Found) {
            val lines = org.json.JSONArray()
            result.document.lines.forEach {
                lines.put(org.json.JSONArray().put(it.timeMs ?: org.json.JSONObject.NULL).put(it.text))
            }
            val json = org.json.JSONObject().put("lines", lines).put("metadata", org.json.JSONObject(result.document.metadata))
            db.execSQL("INSERT OR REPLACE INTO parsed VALUES (?,?,?)", arrayOf(key, uri, json.toString()))
        }
        return result
    }
}
