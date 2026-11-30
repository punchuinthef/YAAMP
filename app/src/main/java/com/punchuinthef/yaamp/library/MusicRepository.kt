package com.punchuinthef.yaamp.library

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MusicRepository(private val context: Context) {
    suspend fun scan(): List<Track> = withContext(Dispatchers.IO) {
        val audio = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ARTIST_ID,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATA
        )
        val tracks = mutableListOf<Track>()
        val cursor = context.contentResolver.query(
            audio, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        ) ?: error("MediaStore is unavailable")
        cursor.use {
            val id = it.getColumnIndexOrThrow(projection[0])
            val title = it.getColumnIndexOrThrow(projection[1])
            val artist = it.getColumnIndexOrThrow(projection[2])
            val album = it.getColumnIndexOrThrow(projection[3])
            val duration = it.getColumnIndexOrThrow(projection[4])
            while (it.moveToNext()) {
                tracks.add(Track(
                    id = it.getLong(id),
                    uri = ContentUris.withAppendedId(audio, it.getLong(id)),
                    title = it.getString(title).orEmpty().ifBlank { "Unknown title" },
                    artist = it.getString(artist).orEmpty().ifBlank { "Unknown artist" },
                    album = it.getString(album).orEmpty().ifBlank { "Unknown album" },
                    durationMs = it.getLong(duration),
                    artistId = it.getLong(it.getColumnIndexOrThrow(projection[5])),
                    albumId = it.getLong(it.getColumnIndexOrThrow(projection[6])),
                    trackNumber = it.getInt(it.getColumnIndexOrThrow(projection[7])),
                    filePath = it.getString(it.getColumnIndexOrThrow(projection[8])).orEmpty()
                ))
            }
        }
        tracks
    }
}
