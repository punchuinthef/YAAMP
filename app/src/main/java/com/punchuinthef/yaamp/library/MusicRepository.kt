package com.punchuinthef.yaamp.library

import android.content.ContentUris
import android.content.ContentValues
import android.database.sqlite.SQLiteOpenHelper
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import android.content.Context
import android.provider.MediaStore
import android.media.MediaMetadataRetriever
import android.os.Build
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MusicRepository(private val context: Context) {
    suspend fun scan(force: Boolean = false, rebuild: Boolean = false): List<Track> = withContext(Dispatchers.IO) {
        lock.withLock {
        if (!force && !rebuild) memory?.let { return@withLock it }
        val cache = MetadataCache(context)
        try {
        val db = cache.writableDatabase
        db.beginTransaction()
        val tracks = mutableListOf<Track>()
        try {
        if (rebuild) db.delete("metadata", null, null)
        db.execSQL("UPDATE metadata SET seen=0")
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
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.SIZE
        ) + if (Build.VERSION.SDK_INT >= 30) arrayOf("album_artist", "disc_number") else emptyArray<String>()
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
                coroutineContext.ensureActive()
                val uri = ContentUris.withAppendedId(audio, it.getLong(id))
                fun optional(column: String): String = it.getColumnIndex(column).let { index ->
                    if (index >= 0) it.getString(index).orEmpty().trim() else ""
                }
                var albumArtist = optional("album_artist")
                var disc = optional("disc_number").substringBefore('/').toIntOrNull() ?: 0
                val encodedTrack = it.getInt(it.getColumnIndexOrThrow(projection[7]))
                if (disc == 0 && encodedTrack >= 1000) disc = encodedTrack / 1000
                val key = uri.toString()
                val stamp = listOf(optional("_data"), optional("date_modified"), optional("_size"),
                    optional("album_artist"), optional("disc_number"), encodedTrack.toString(),
                    optional("artist"), optional("album"), optional("title")).joinToString("") { "${it.length}:$it" }
                val cached = db.query("metadata", arrayOf("album_artist", "disc"), "uri=? AND stamp=?",
                    arrayOf(key, stamp), null, null, null).use { row ->
                    if (row.moveToFirst()) row.getString(0) to row.getInt(1) else null
                }
                if (cached != null) {
                    albumArtist = cached.first
                    disc = cached.second
                } else if (albumArtist.isBlank() || disc == 0) {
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
                db.insertWithOnConflict("metadata", null, ContentValues().apply {
                    put("uri", key); put("stamp", stamp); put("album_artist", albumArtist)
                    put("disc", disc); put("seen", 1)
                }, SQLiteDatabase.CONFLICT_REPLACE)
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
        db.delete("metadata", "seen=0", null)
        db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        tracks.also { memory = it }
        } finally { cache.close() }
        }
    }

    companion object {
        private val lock = Mutex()
        @Volatile private var memory: List<Track>? = null
        fun cachedTracks(): List<Track>? = memory
        suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
            lock.withLock {
                MetadataCache(context).use { cache ->
                    cache.writableDatabase.delete("metadata", null, null)
                    cache.writableDatabase.execSQL("VACUUM")
                }
                memory = null
            }
        }
        suspend fun cacheStats(context: Context): Pair<Long, Long> = withContext(Dispatchers.IO) {
            lock.withLock {
                MetadataCache(context).use { cache ->
                    val count = cache.readableDatabase.rawQuery("SELECT COUNT(*) FROM metadata", null).use {
                        it.moveToFirst(); it.getLong(0)
                    }
                    count to context.getDatabasePath("music_metadata.db").length()
                }
            }
        }
    }
}

private class MetadataCache(context: Context) : SQLiteOpenHelper(context, "music_metadata.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE metadata (uri TEXT PRIMARY KEY, stamp TEXT NOT NULL, album_artist TEXT NOT NULL, disc INTEGER NOT NULL, seen INTEGER NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
}

private fun groupingId(vararg parts: String): Long = UUID.nameUUIDFromBytes(
    parts.joinToString("") { "${it.length}:$it" }.toByteArray(Charsets.UTF_8)
).mostSignificantBits
