package com.punchuinthef.yaamp.playback

import android.net.Uri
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
import com.punchuinthef.yaamp.artwork.ArtworkLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

private sealed interface LyricsPreview {
    object Loading : LyricsPreview
    object Missing : LyricsPreview
    object Unavailable : LyricsPreview
    object Ambiguous : LyricsPreview
    object TooLarge : LyricsPreview
    data class Found(val lines: List<String>) : LyricsPreview
}

@Composable
fun LyricsSection(uri: Uri?) {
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
    var refreshVersion by remember { mutableStateOf(0) }
    var scanFailed by remember(directory, accessible, refreshVersion) { mutableStateOf(false) }
    val index by produceState<Map<String, List<Uri>>?>(null, directory, accessible, refreshVersion) {
        value = null
        if (directory != null && accessible == true) {
            try {
                value = withContext(Dispatchers.IO) { buildLyricsIndex(context, directory) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { scanFailed = true }
        }
    }
    val result by produceState<LyricsPreview>(LyricsPreview.Loading, uri, index, directory) {
        value = LyricsPreview.Loading
        val files = index
        if (uri != null && files != null) {
            value = withContext(Dispatchers.IO) {
                try {
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    val matches = name?.let { files[lyricsKey(it)] }
                    when {
                        name == null -> LyricsPreview.Unavailable
                        matches.isNullOrEmpty() -> LyricsPreview.Missing
                        matches.size != 1 -> LyricsPreview.Ambiguous
                        else -> readLyricsPreview(context, matches.single())
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { LyricsPreview.Unavailable }
            }
        } else if (uri == null) value = LyricsPreview.Unavailable
    }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = tint,
        contentColor = if (tint == fallback) MaterialTheme.colorScheme.onSurfaceVariant else Color.White) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Lyrics", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (directory != null && accessible == true) {
                    TextButton(onClick = { refreshVersion++ }) { Text("Refresh lyrics") }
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
                Text("Checking lyrics folder…")
            } else if (accessible == false) {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Uh oh! Your lyrics folder is no longer accessible!", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Text("It may have been moved or deleted. Head to Settings to set up Lyrics again!", textAlign = TextAlign.Center)
                }
            } else if (index == null) {
                Text(if (scanFailed) "Unable to scan lyrics folder." else "Scanning lyrics folder…")
            } else when (val state = result) {
                LyricsPreview.Loading -> Text("Checking for lyrics…")
                LyricsPreview.Missing -> Column(Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Uh oh! No lyrics file detected!", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Text("Guess you're memorising this one.", textAlign = TextAlign.Center)
                }
                LyricsPreview.Unavailable -> Text("Unable to read lyrics. Check that the file is accessible and try refreshing.")
                LyricsPreview.Ambiguous -> Text("Multiple matching lyrics files found. Check for duplicate filenames and refresh lyrics.")
                LyricsPreview.TooLarge -> Text("Lyrics file is too large to display.")
                is LyricsPreview.Found -> state.lines.forEach { Text(it, style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

private fun lyricsKey(name: String): String = name.substringBeforeLast('.').lowercase(Locale.ROOT)

private suspend fun buildLyricsIndex(context: Context, tree: Uri): Map<String, List<Uri>> {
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
                else if (name.endsWith(".lrc", ignoreCase = true)) {
                    found.getOrPut(lyricsKey(name)) { mutableListOf() }
                        .add(DocumentsContract.buildDocumentUriUsingTree(tree, id))
                }
            }
        } ?: throw java.io.IOException("Unable to list lyrics folder")
    }
    return found
}

private fun readLyricsPreview(context: Context, uri: Uri): LyricsPreview {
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
    val lines = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").lineSequence()
        .map { it.replace(Regex("""^(\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?\])+"""), "").trim() }
        .filter { it.isNotBlank() && !it.startsWith("[") }.toList()
    return if (lines.isEmpty()) LyricsPreview.Missing else LyricsPreview.Found(lines)
}
