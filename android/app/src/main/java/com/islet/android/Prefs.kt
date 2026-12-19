package com.islet.android

import android.content.Context
import android.content.SharedPreferences
import com.islet.android.youtube.SongSort

object Prefs {
    const val KEY_ENABLED = "enabled"
    const val KEY_RECHECK = "recheck"
    const val KEY_THEME = "island_theme"
    const val KEY_MODE = "island_mode"
    const val KEY_SORT = "song_sort"
    const val KEY_MIN_SECONDS = "min_song_seconds"
    const val KEY_ASKED_AUDIO = "asked_audio_permission"
    const val KEY_LYRICS_PREFETCH = "lyrics_prefetch"

    fun of(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences("islet", Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = of(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, value: Boolean) {
        of(context).edit().putBoolean(KEY_ENABLED, value).apply()
    }

    /** Wakes the island so it checks its permissions again (used when the app comes back to the front). */
    fun poke(context: Context) {
        of(context).edit().putLong(KEY_RECHECK, System.currentTimeMillis()).apply()
    }

    fun theme(context: Context): IslandTheme =
        IslandTheme.entries.getOrElse(of(context).getInt(KEY_THEME, 0)) { IslandTheme.MIDNIGHT }

    fun setTheme(context: Context, theme: IslandTheme) {
        of(context).edit().putInt(KEY_THEME, theme.ordinal).apply()
    }

    fun mode(context: Context): IslandMode =
        IslandMode.entries.getOrElse(of(context).getInt(KEY_MODE, 0)) { IslandMode.AUTO }

    fun setMode(context: Context, mode: IslandMode) {
        of(context).edit().putInt(KEY_MODE, mode.ordinal).apply()
    }

    fun sort(context: Context): SongSort =
        SongSort.entries.getOrElse(of(context).getInt(KEY_SORT, 0)) { SongSort.ADDED_NEWEST }

    fun setSort(context: Context, sort: SongSort) {
        of(context).edit().putInt(KEY_SORT, sort.ordinal).apply()
    }

    /** Audio shorter than this is left out of the song list (ringtones, clips, voice notes). 0 shows everything. */
    fun minSongSeconds(context: Context): Int = of(context).getInt(KEY_MIN_SECONDS, 30)

    fun setMinSongSeconds(context: Context, seconds: Int) {
        of(context).edit().putInt(KEY_MIN_SECONDS, seconds).apply()
    }

    fun lyricsPrefetch(context: Context): Boolean = of(context).getBoolean(KEY_LYRICS_PREFETCH, true)

    fun setLyricsPrefetch(context: Context, enabled: Boolean) {
        of(context).edit().putBoolean(KEY_LYRICS_PREFETCH, enabled).apply()
    }

    /** True once Islet has asked for access to the music on the phone, so it asks on its own only once. */
    fun askedAudioPermission(context: Context): Boolean = of(context).getBoolean(KEY_ASKED_AUDIO, false)

    fun setAskedAudioPermission(context: Context) {
        of(context).edit().putBoolean(KEY_ASKED_AUDIO, true).apply()
    }
}
