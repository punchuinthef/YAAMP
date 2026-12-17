package com.punchuinthef.yaamp.playback

import java.util.Locale

internal fun lyricsKey(name: String): String = name.substringBeforeLast('.').lowercase(Locale.ROOT)

private val paddedTrackNumber = Regex("""^0+(?=\d+\s)""")
private val lyricsWhitespace = Regex("""[\s\p{Z}]+""")
private val embeddedUnderscore = Regex("""(?<=[\p{L}\p{N}])_(?=[\p{L}\p{N}])""")

private fun normaliseText(key: String): String =
    java.text.Normalizer.normalize(key, java.text.Normalizer.Form.NFC)
        .replace('\u2018', '\'')
        .replace('\u2019', '\'')
        .replace(embeddedUnderscore, "'")
        .replace(lyricsWhitespace, " ")
        .trim()

private fun normaliseLyricsKey(key: String): String =
    normaliseText(key).replace(paddedTrackNumber, "")

private fun contextKey(value: String): String =
    normaliseText(value.lowercase(Locale.ROOT))

private val trackPrefix = Regex("""^\d+\s+""")

/**
 * Index keys are relative folder paths followed by the lower-case filename stem.
 * Flat (filename-only) keys retain the original matching precedence.
 * Album/artist context outranks filename similarity when available.
 */
internal fun <T> findLyricsMatches(
    name: String,
    files: Map<String, List<T>>,
    artist: String = "",
    album: String = "",
    title: String = "",
    albumArtist: String = ""
): List<T>? {
    val key = lyricsKey(name)
    val unpadded = key.replace(paddedTrackNumber, "")
    val normalised = normaliseLyricsKey(key)
    val albumKey = contextKey(album).takeUnless { it.isBlank() || it == "unknown album" || it == "<unknown>" }
    val artistKeys = listOf(artist, albumArtist).map(::contextKey)
        .filterNot { it.isBlank() || it == "unknown artist" || it == "<unknown>" }.toSet()
    val titleKey = contextKey(title).takeUnless { it.isBlank() || it == "unknown title" || it == "<unknown>" }

    var best = -1
    val matches = linkedSetOf<T>()
    for ((path, candidates) in files) {
        val stem = path.substringAfterLast('/')
        val filenameRank = when {
            stem == key -> 3
            stem.replace(paddedTrackNumber, "") == unpadded -> 2
            normaliseLyricsKey(stem) == normalised -> 1
            // Track numbers may differ between releases or be absent in lyrics.
            // Only broaden to title matching within the requested album.
            albumKey != null && titleKey != null &&
                (contextKey(stem) == titleKey || contextKey(stem).replace(trackPrefix, "") == titleKey) -> 0
            else -> continue
        }
        val folders = path.substringBeforeLast('/', "").split('/').map(::contextKey)
        val albumIndex = if (albumKey == null) -1 else folders.indexOfLast { it == albumKey }
        if (filenameRank == 0 && albumIndex < 0) continue
        val artistMatch = folders.any { it in artistKeys }
        val artistBeforeAlbum = albumIndex >= 0 && folders.take(albumIndex).any { it in artistKeys }
        val locationRank = when {
            artistBeforeAlbum -> 3
            albumIndex >= 0 -> 2
            artistMatch -> 1
            else -> 0
        }
        val rank = locationRank * 4 + filenameRank
        if (rank > best) {
            matches.clear()
            best = rank
        }
        if (rank == best) matches.addAll(candidates)
    }
    return matches.toList().takeIf { it.isNotEmpty() }
}
