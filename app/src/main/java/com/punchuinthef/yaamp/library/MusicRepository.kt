package com.punchuinthef.yaamp.library

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import android.media.MediaMetadataRetriever
import android.os.Build
import java.util.UUID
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
        ) + if (Build.VERSION.SDK_INT >= 30) arrayOf("album_artist", "disc_number") else emptyArray<String>()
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
                val uri = ContentUris.withAppendedId(audio, it.getLong(id))
                fun optional(column: String): String = it.getColumnIndex(column).let { index ->
                    if (index >= 0) it.getString(index).orEmpty().trim() else ""
                }
                var albumArtist = optional("album_artist")
                var disc = optional("disc_number").substringBefore('/').toIntOrNull() ?: 0
                val encodedTrack = it.getInt(it.getColumnIndexOrThrow(projection[7]))
                if (disc == 0 && encodedTrack >= 1000) disc = encodedTrack / 1000
                if (albumArtist.isBlank() || disc == 0) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        if (albumArtist.isBlank()) albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).orEmpty().trim()
                        if (disc == 0) disc = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER).orEmpty().substringBefore('/').trim().toIntOrNull() ?: 0
                    } catch (_: Exception) {
                        // Keep indexed metadata when direct extraction is unavailable.
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
                val artistName = it.getString(artist).orEmpty().trim().ifBlank { albumArtist.ifBlank { "Unknown Artist" } }
                val groupArtist = albumArtist.ifBlank { artistName }
                val albumName = it.getString(album).orEmpty().trim().ifBlank { "Unknown Album" }
                tracks.add(Track(
                    id = it.getLong(id),
                    uri = uri,
                    title = it.getString(title).orEmpty().ifBlank { "Unknown title" },
                    artist = artistName,
                    album = albumName,
                    durationMs = it.getLong(duration),
                    artistId = groupingId(groupArtist),
                    albumId = groupingId(groupArtist, albumName),
                    trackNumber = encodedTrack % 1000,
                    albumArtist = groupArtist,
                    discNumber = disc,
                    filePath = it.getString(it.getColumnIndexOrThrow(projection[8])).orEmpty()
                ))
            }
        }
        tracks
    }
}

private fun groupingId(vararg parts: String): Long = UUID.nameUUIDFromBytes(
    parts.joinToString("") { "${it.length}:$it" }.toByteArray(Charsets.UTF_8)
).mostSignificantBits
