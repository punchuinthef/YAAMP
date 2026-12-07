package com.punchuinthef.yaamp.wear

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class WatchTrack(
    val uri: Uri, val title: String, val artist: String,
    val album: String, val durationMs: Long,
    val albumArtist: String, val discNumber: Int, val trackNumber: Int
)

internal suspend fun scanWatchMusic(context: Context): List<WatchTrack> = withContext(Dispatchers.IO) {
    val audio = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.TRACK)
    val extended = columns + arrayOf("album_artist", "disc_number")
    val tracks = mutableListOf<WatchTrack>()
    val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
    val cursor = try { context.contentResolver.query(audio, extended, selection, null, null) }
        catch (_: IllegalArgumentException) { context.contentResolver.query(audio, columns, selection, null, null) }
        ?: error("Music index unavailable")
    cursor.use {
        while (it.moveToNext()) {
            ensureActive()
            fun tag(name: String): String = it.getColumnIndex(name).let { col ->
                if (col < 0) "" else it.getString(col).orEmpty().trim().takeUnless { s -> s == "<unknown>" }.orEmpty()
            }
            val albumArtist = tag("album_artist").ifBlank { tag("artist").ifBlank { "Unknown artist" } }
            val encoded = it.getInt(5).coerceAtLeast(0)
            val disc = tag("disc_number").substringBefore('/').trim().toIntOrNull()?.takeIf { n -> n > 0 } ?: (encoded / 1000).coerceAtLeast(1)
            tracks.add(WatchTrack(ContentUris.withAppendedId(audio, it.getLong(0)),
                it.getString(1)?.takeIf { s -> s.isNotBlank() } ?: "Unknown title",
                it.getString(2)?.takeUnless { s -> s.isBlank() || s == "<unknown>" } ?: albumArtist,
                it.getString(3)?.takeUnless { s -> s.isBlank() || s == "<unknown>" } ?: "Unknown album",
                it.getLong(4).coerceAtLeast(0), albumArtist, disc, encoded % 1000))
        }
    }
    tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
}
