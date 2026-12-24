package com.islet.android.youtube

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.util.UUID

/** A playlist you made. Tracks are kept in the order they were added. */
data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<YtSong>,
    val updatedAt: Long,
    /** How the playlist is shown: see [PlaylistSortKey]. Null is the custom order. */
    val sortKey: String? = null,
    val sortDescending: Boolean = false
)

/** Your playlists, saved on the device. Thread-safe; every change is written to disk. */
class PlaylistStore(context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    private val prefs = context.getSharedPreferences("islet_playlists", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val type = object : TypeToken<List<Playlist>>() {}.type
    private val lock = Any()
    private val _playlists = MutableStateFlow(load())

    /** Most recently changed first. */
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    fun get(id: String): Playlist? = _playlists.value.firstOrNull { it.id == id }

    fun create(name: String): Playlist {
        val playlist = Playlist(UUID.randomUUID().toString(), cleanName(name), emptyList(), clock())
        mutate { it + playlist }
        return playlist
    }

    fun rename(id: String, name: String) = mutate { list ->
        list.map { if (it.id == id) it.copy(name = cleanName(name), updatedAt = clock()) else it }
    }

    fun delete(id: String) = mutate { list -> list.filterNot { it.id == id } }

    /** Adds songs that are not in the playlist yet. Returns how many were added. */
    fun add(id: String, songs: List<YtSong>): Int {
        var added = 0
        mutate { list ->
            list.map { playlist ->
                if (playlist.id != id) {
                    playlist
                } else {
                    val known = playlist.tracks.map { it.videoId }.toHashSet()
                    val now = clock()
                    val fresh = songs.filter { known.add(it.videoId) }.map { if (it.addedAtMs == 0L) it.copy(addedAtMs = now) else it }
                    added = fresh.size
                    if (fresh.isEmpty()) playlist else playlist.copy(tracks = playlist.tracks + fresh, updatedAt = clock())
                }
            }
        }
        return added
    }

    fun remove(id: String, videoId: String) = mutate { list ->
        list.map {
            if (it.id == id) it.copy(tracks = it.tracks.filterNot { t -> t.videoId == videoId }, updatedAt = clock()) else it
        }
    }

    /** Moves a track in the custom order. [from] and [to] are positions in the stored order. */
    fun move(id: String, from: Int, to: Int) = mutate { list ->
        list.map { playlist ->
            if (playlist.id != id || from !in playlist.tracks.indices || to !in playlist.tracks.indices || from == to) {
                playlist
            } else {
                val tracks = playlist.tracks.toMutableList()
                tracks.add(to, tracks.removeAt(from))
                playlist.copy(tracks = tracks, updatedAt = clock())
            }
        }
    }

    fun setSort(id: String, key: PlaylistSortKey, descending: Boolean) = mutate { list ->
        list.map { if (it.id == id) it.copy(sortKey = key.id, sortDescending = descending) else it }
    }

    private fun cleanName(name: String) = name.trim().take(60).ifBlank { "New playlist" }

    private fun mutate(transform: (List<Playlist>) -> List<Playlist>) {
        synchronized(lock) {
            val updated = transform(_playlists.value).sortedByDescending { it.updatedAt }
            if (updated == _playlists.value) return
            _playlists.value = updated
            runCatching { prefs.edit().putString(KEY, gson.toJson(updated)).apply() }
                .onFailure { Timber.w(it, "Could not save playlists") }
        }
    }

    private fun load(): List<Playlist> = runCatching {
        val json = prefs.getString(KEY, null) ?: return emptyList()
        gson.fromJson<List<Playlist>>(json, type).orEmpty()
            .filter { it.id.isNotBlank() }
            .sortedByDescending { it.updatedAt }
    }.getOrElse {
        Timber.w(it, "Could not read saved playlists")
        emptyList()
    }

    private companion object {
        const val KEY = "playlists"
    }
}
