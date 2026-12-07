package com.example.musica

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

data class Playlist(val id: Long, val name: String, val songIds: List<Long>)

data class LibraryState(
    val favorites: Set<Long> = emptySet(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val playlists: List<Playlist> = emptyList(),
)

/**
 * Tus favoritas, cuántas veces escuchaste cada canción y tus listas.
 * Se guarda en un archivo JSON dentro de la app.
 */
object Library {

    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    private lateinit var file: File
    private val io = Executors.newSingleThreadExecutor()

    fun init(context: Context) {
        file = File(context.filesDir, "library.json")
        _state.value = runCatching { parse(file.readText()) }.getOrDefault(LibraryState())
    }

    // ---- Favoritas ----
    fun isFavorite(songId: Long) = songId in _state.value.favorites

    fun toggleFavorite(songId: Long) = update {
        it.copy(favorites = if (songId in it.favorites) it.favorites - songId else it.favorites + songId)
    }

    // ---- Más escuchadas ----
    fun recordPlay(songId: Long) = update {
        it.copy(playCounts = it.playCounts + (songId to (it.playCounts[songId] ?: 0) + 1))
    }

    // ---- Listas ----
    fun createPlaylist(name: String): Playlist {
        val p = Playlist(System.currentTimeMillis(), name, emptyList())
        update { it.copy(playlists = it.playlists + p) }
        return p
    }

    fun renamePlaylist(id: Long, name: String) = updatePlaylist(id) { it.copy(name = name) }

    fun deletePlaylist(id: Long) = update { s -> s.copy(playlists = s.playlists.filterNot { it.id == id }) }

    /** Devuelve false si la canción ya estaba en la lista. */
    fun addToPlaylist(id: Long, songId: Long): Boolean {
        val p = _state.value.playlists.find { it.id == id } ?: return false
        if (songId in p.songIds) return false
        updatePlaylist(id) { it.copy(songIds = it.songIds + songId) }
        return true
    }

    fun removeFromPlaylist(id: Long, songId: Long) =
        updatePlaylist(id) { it.copy(songIds = it.songIds - songId) }

    private fun updatePlaylist(id: Long, f: (Playlist) -> Playlist) = update { s ->
        s.copy(playlists = s.playlists.map { if (it.id == id) f(it) else it })
    }

    private fun update(f: (LibraryState) -> LibraryState) {
        val new = f(_state.value)
        _state.value = new
        val json = serialize(new)
        io.execute {
            val tmp = File(file.parentFile, "library.json.tmp")
            tmp.writeText(json)
            tmp.renameTo(file)
        }
    }

    private fun serialize(s: LibraryState): String = JSONObject().apply {
        put("favorites", JSONArray(s.favorites.toList()))
        put("playCounts", JSONObject().apply { s.playCounts.forEach { (k, v) -> put(k.toString(), v) } })
        put("playlists", JSONArray().apply {
            s.playlists.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("songs", JSONArray(p.songIds))
                })
            }
        })
    }.toString()

    private fun parse(text: String): LibraryState {
        val o = JSONObject(text)
        val fav = o.optJSONArray("favorites")?.let { a -> (0 until a.length()).map { a.getLong(it) }.toSet() }
        val counts = o.optJSONObject("playCounts")?.let { c ->
            c.keys().asSequence().associate { it.toLong() to c.getInt(it) }
        }
        val lists = o.optJSONArray("playlists")?.let { a ->
            (0 until a.length()).map { i ->
                val p = a.getJSONObject(i)
                val songs = p.getJSONArray("songs")
                Playlist(p.getLong("id"), p.getString("name"), (0 until songs.length()).map { songs.getLong(it) })
            }
        }
        return LibraryState(fav.orEmpty(), counts.orEmpty(), lists.orEmpty())
    }
}
