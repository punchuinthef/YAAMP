package com.punchuinthef.yaamp.library

import android.content.Context
import org.json.JSONArray
import java.util.Locale

internal enum class SearchCategory(val label: String) {
    ALL("All"), ARTISTS("Artists"), ALBUMS("Albums"), SONGS("Songs"), PLAYLISTS("Playlists")
}

internal data class SearchTarget(val category: SearchCategory, val id: String) {
    val tab: Int get() = when (category) {
        SearchCategory.ARTISTS -> 1
        SearchCategory.ALBUMS -> 2
        SearchCategory.PLAYLISTS -> 3
        else -> 0
    }
}

private fun String.searchNormalised() = trim().lowercase(Locale.ROOT)

private fun searchTerms(query: String) = query.searchNormalised().split(Regex("\\s+")).filter { it.isNotEmpty() }

private fun matchesTerms(words: List<String>, fields: List<String>) =
    words.isNotEmpty() && words.all { word -> fields.any { it.contains(word) } }

internal fun searchMatches(query: String, vararg fields: String): Boolean =
    matchesTerms(searchTerms(query), fields.map { it.searchNormalised() })

internal data class LibrarySearchResults(
    val artists: List<ArtistGroup> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
    val songs: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList()
) {
    val isEmpty get() = artists.isEmpty() && albums.isEmpty() && songs.isEmpty() && playlists.isEmpty()
}

// Build once for the current library snapshot; no file reads or database scans while typing.
internal class LibrarySearchIndex(tracks: List<Track>, playlists: List<Playlist>) {
    private data class Entry<T>(val value: T, val fields: List<String>)
    private fun <T> entry(value: T, fields: Iterable<String>) =
        Entry(value, fields.map { it.searchNormalised() }.filter { it.isNotEmpty() }.distinct())

    private val artists = tracks.artists().map { group ->
        entry(group, listOf(group.name) + group.tracks.flatMap { listOf(it.artist, it.albumArtist) })
    }
    private val albums = tracks.albums().map { group ->
        entry(group, listOf(group.name) + group.tracks.flatMap { listOf(it.artist, it.albumArtist) })
    }
    private val songs = tracks.map { entry(it, listOf(it.title, it.artist, it.album, it.albumArtist)) }
    private val collections = playlists.map { entry(it, listOf(it.name)) }

    fun search(query: String, category: SearchCategory = SearchCategory.ALL): LibrarySearchResults {
        val words = searchTerms(query)
        if (words.isEmpty()) return LibrarySearchResults()
        fun <T> matches(entries: List<Entry<T>>, type: SearchCategory): List<T> =
            if (category != SearchCategory.ALL && category != type) emptyList()
            else entries.filter { entry -> matchesTerms(words, entry.fields) }.map { it.value }
        return LibrarySearchResults(
            artists = matches(artists, SearchCategory.ARTISTS),
            albums = matches(albums, SearchCategory.ALBUMS),
            songs = matches(songs, SearchCategory.SONGS),
            playlists = matches(collections, SearchCategory.PLAYLISTS)
        )
    }
}

internal fun rememberSearch(history: List<String>, query: String, limit: Int = 20): List<String> {
    val clean = query.trim()
    if (clean.isEmpty()) return history
    return (listOf(clean) + history.filterNot { it.equals(clean, ignoreCase = true) }).take(limit)
}

internal fun removeSearch(history: List<String>, query: String): List<String> =
    history.filterNot { it.equals(query.trim(), ignoreCase = true) }

internal class SearchHistory(context: Context) {
    private val prefs = context.getSharedPreferences("yaamp_search", Context.MODE_PRIVATE)
    fun read(): List<String> = runCatching {
        val values = JSONArray(prefs.getString("recent", "[]"))
        (0 until values.length()).map { values.getString(it) }.filter { it.isNotBlank() }.take(20)
    }.getOrDefault(emptyList())
    fun write(history: List<String>) {
        prefs.edit().putString("recent", JSONArray(history).toString()).apply()
    }
}
