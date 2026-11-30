package com.punchuinthef.yaamp.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class ImportedPlaylist(val name: String, val ids: List<Long>, val missing: Int, val duplicates: Int)

object PlaylistFiles {
    private fun norm(s: String) = s.trim().lowercase(Locale.ROOT)
    private fun path(s: String) = s.replace('\\', '/')
    private fun clean(s: String) = s.replace('\n', ' ').replace('\r', ' ')
    private fun label(t: Track) = "${t.artist} - ${t.title}"

    suspend fun export(context: Context, uri: Uri, songs: List<Track>) = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open file")
        stream.bufferedWriter(Charsets.UTF_8).use { out ->
            out.appendLine("#EXTM3U")
            songs.forEach { t ->
                out.appendLine("#EXTINF:${t.durationMs / 1000},${clean(label(t))}")
                out.appendLine(clean(t.filePath.ifBlank { t.uri.toString() }))
            }
        }
    }

    suspend fun importFile(context: Context, uri: Uri, tracks: List<Track>): ImportedPlaylist = withContext(Dispatchers.IO) {
        val filename = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Imported playlist"
        val paths = tracks.filter { it.filePath.isNotBlank() }.groupBy { norm(path(it.filePath)) }
        val names = tracks.filter { it.filePath.isNotBlank() }.groupBy { norm(path(it.filePath).substringAfterLast('/')) }
        val labels = tracks.groupBy { norm(label(it)) }
        val uris = tracks.groupBy { it.uri.toString() }
        val found = linkedSetOf<Long>()
        var missing = 0
        var duplicates = 0
        var metadata = ""
        val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot open file")
        stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { raw ->
                val line = raw.trim().removePrefix("\uFEFF")
                when {
                    line.startsWith("#EXTINF:", true) -> metadata = line.substringAfter(',', "")
                    line.isBlank() || line.startsWith("#") -> Unit
                    else -> {
                        val local = if (line.startsWith("file:", true)) Uri.parse(line).path.orEmpty() else line
                        val key = norm(path(local))
                        val byName = names[key.substringAfterLast('/')].orEmpty()
                        val byLabel = labels[norm(metadata)].orEmpty()
                        val match = uris[line]?.singleOrNull()
                            ?: paths[key]?.singleOrNull()
                            ?: byName.filter { it in byLabel }.singleOrNull()
                            ?: byLabel.singleOrNull()
                            ?: byName.singleOrNull()
                        if (match == null) missing++ else if (!found.add(match.id)) duplicates++
                        metadata = ""
                    }
                }
            }
        }
        ImportedPlaylist(filename.substringBeforeLast('.').ifBlank { "Imported playlist" }, found.toList(), missing, duplicates)
    }
}
