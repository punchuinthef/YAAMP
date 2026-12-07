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
    val album: String, val durationMs: Long
)

internal suspend fun scanWatchMusic(context: Context): List<WatchTrack> = withContext(Dispatchers.IO) {
    val audio = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION)
    val tracks = mutableListOf<WatchTrack>()
    val cursor = context.contentResolver.query(audio, columns,
        "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null)
        ?: error("Music index unavailable")
    cursor.use {
        while (it.moveToNext()) {
            ensureActive()
            tracks.add(WatchTrack(ContentUris.withAppendedId(audio, it.getLong(0)),
                it.getString(1)?.takeIf { s -> s.isNotBlank() } ?: "Unknown title",
                it.getString(2)?.takeUnless { s -> s.isBlank() || s == "<unknown>" } ?: "Unknown artist",
                it.getString(3)?.takeUnless { s -> s.isBlank() || s == "<unknown>" } ?: "Unknown album",
                it.getLong(4).coerceAtLeast(0)))
        }
    }
    tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
}
