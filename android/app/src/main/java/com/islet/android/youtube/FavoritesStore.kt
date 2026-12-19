package com.islet.android.youtube

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tracks the user's liked YouTube songs. Kept locally and available offline. */
class FavoritesStore(context: Context) {
    private val prefs = context.getSharedPreferences("islet_favorites", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val type = object : TypeToken<List<YtSong>>() {}.type
    private val lock = Any()
    private val _songs = MutableStateFlow(load())
    val songs: StateFlow<List<YtSong>> = _songs.asStateFlow()

    fun contains(videoId: String): Boolean = _songs.value.any { it.videoId == videoId }

    /** Returns true when the song is now liked, false when it was removed. */
    fun toggle(song: YtSong): Boolean = synchronized(lock) {
        val exists = contains(song.videoId)
        val updated = if (exists) _songs.value.filterNot { it.videoId == song.videoId }
        else listOf(song) + _songs.value
        _songs.value = updated
        prefs.edit().putString(KEY, gson.toJson(updated)).apply()
        !exists
    }

    private fun load(): List<YtSong> = runCatching {
        gson.fromJson<List<YtSong>>(prefs.getString(KEY, null), type).orEmpty()
            .filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
    }.getOrDefault(emptyList())

    private companion object { const val KEY = "liked_songs" }
}
