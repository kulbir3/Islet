package com.islet.android.youtube

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The songs you liked, kept on the phone. A song is identified by [LocalSong.key], the id the player uses. */
class FavoritesStore(context: Context) {
    private val prefs = context.getSharedPreferences("islet_favorites", Context.MODE_PRIVATE)
    private val _keys = MutableStateFlow<Set<String>>(prefs.getStringSet(KEY, emptySet()).orEmpty().toSet())
    val keys: StateFlow<Set<String>> = _keys.asStateFlow()

    fun isFavorite(key: String): Boolean = key in _keys.value

    /** Likes or un-likes a song. Returns true when it is liked now. */
    fun toggle(key: String): Boolean {
        val liked = key !in _keys.value
        replaceAll(if (liked) _keys.value + key else _keys.value - key)
        return liked
    }

    /** Replaces everything, for restoring a backup. */
    fun replaceAll(keys: Set<String>) {
        _keys.value = keys
        prefs.edit().putStringSet(KEY, keys).apply()
    }

    private companion object {
        const val KEY = "keys"
    }
}
