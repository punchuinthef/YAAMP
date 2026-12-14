package com.punchuinthef.yaamp.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Playlist(val id: String, val name: String, val tracks: List<Long> = emptyList())

class PlaylistStore(context: Context) {
    private val prefs = context.getSharedPreferences("playlists", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val playlists = state.asStateFlow()

    private fun read(): List<Playlist> {
        val saved = runCatching {
            val array = JSONArray(prefs.getString("collections", "[]"))
            (0 until array.length()).map { i ->
                val obj = array.getJSONObject(i)
                val ids = obj.getJSONArray("tracks")
                Playlist(obj.getString("id"), obj.getString("name"),
                    (0 until ids.length()).map { ids.getLong(it) })
            }
        }.getOrDefault(emptyList())
        return listOf(saved.firstOrNull { it.id == LIKED } ?: Playlist(LIKED, "Liked Songs")) +
            saved.filter { it.id != LIKED }
    }

    private fun save(items: List<Playlist>) {
        val array = JSONArray()
        items.forEach { p -> array.put(JSONObject().put("id", p.id).put("name", p.name)
            .put("tracks", JSONArray(p.tracks))) }
        prefs.edit().putString("collections", array.toString()).apply()
        state.value = items
    }

    fun create(name: String, tracks: List<Long> = emptyList()) {
        if (name.isNotBlank()) save(state.value + Playlist(UUID.randomUUID().toString(), name.trim(), tracks.distinct()))
    }
    fun rename(id: String, name: String) {
        if (id != LIKED && name.isNotBlank()) save(state.value.map { if (it.id == id) it.copy(name = name.trim()) else it })
    }
    fun delete(id: String) { if (id != LIKED) save(state.value.filterNot { it.id == id }) }
    fun add(id: String, track: Long) = save(state.value.map {
        if (it.id == id && track !in it.tracks) it.copy(tracks = it.tracks + track) else it
    })
    fun remove(id: String, track: Long) = save(state.value.map {
        if (it.id == id) it.copy(tracks = it.tracks.filterNot { t -> t == track }) else it
    })
    fun addAll(id: String, tracks: List<Long>) = save(state.value.map {
        if (it.id == id) it.copy(tracks = (it.tracks + tracks).distinct()) else it
    })
    fun paste(id: String, tracks: List<Long>, allowDuplicates: Boolean): Int {
        val playlist = state.value.firstOrNull { it.id == id && it.id != LIKED } ?: return 0
        val seen = playlist.tracks.toMutableSet()
        val added = if (allowDuplicates) tracks else tracks.filter { seen.add(it) }
        if (added.isNotEmpty()) save(state.value.map {
            if (it.id == id) it.copy(tracks = it.tracks + added) else it
        })
        return added.size
    }
    fun removeAll(id: String, tracks: List<Long>) {
        val ids = tracks.toSet()
        save(state.value.map { if (it.id == id) it.copy(tracks = it.tracks.filterNot { t -> t in ids }) else it })
    }
    fun move(id: String, track: Long, delta: Int) = save(state.value.map { p ->
        if (p.id != id) p else {
            val from = p.tracks.indexOf(track)
            val to = from + delta
            if (from < 0 || to !in p.tracks.indices) p else p.copy(tracks = p.tracks.toMutableList().apply {
                add(to, removeAt(from))
            })
        }
    })
    companion object { const val LIKED = "liked" }
}
