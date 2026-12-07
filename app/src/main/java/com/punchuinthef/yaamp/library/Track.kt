package com.punchuinthef.yaamp.library

import android.net.Uri

data class Track(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artistId: Long = 0,
    val albumId: Long = 0,
    val trackNumber: Int = 0,
    val filePath: String = "",
    val albumArtist: String = "",
    val discNumber: Int = 0
)
