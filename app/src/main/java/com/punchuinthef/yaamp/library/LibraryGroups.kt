package com.punchuinthef.yaamp.library

data class ArtistGroup(val id: Long, val name: String, val tracks: List<Track>)
data class AlbumGroup(val id: Long, val name: String, val tracks: List<Track>)

fun List<Track>.artists(): List<ArtistGroup> =
    groupBy { it.artistId }.map { (id, songs) ->
        ArtistGroup(id, songs.first().albumArtist.ifBlank { songs.first().artist }, songs)
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

fun List<Track>.albums(): List<AlbumGroup> =
    groupBy { it.albumId }.map { (id, songs) ->
        AlbumGroup(id, songs.first().album, songs.sortedWith(
            compareBy<Track> { it.discNumber.coerceAtLeast(1) }
                .thenBy { it.trackNumber }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }))
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
