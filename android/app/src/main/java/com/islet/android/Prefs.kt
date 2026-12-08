package com.islet.android

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val KEY_ENABLED = "enabled"
    const val KEY_RECHECK = "recheck"
    const val KEY_THEME = "island_theme"
    const val KEY_AUDIO_ASKED = "audio_asked"
    const val KEY_RECAP_MONTH = "recap_month"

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

    /** True once the phone's music permission has been asked for, so the app only asks by itself once. */
    fun askedForAudio(context: Context): Boolean = of(context).getBoolean(KEY_AUDIO_ASKED, false)

    fun markAskedForAudio(context: Context) {
        of(context).edit().putBoolean(KEY_AUDIO_ASKED, true).apply()
    }

    /** The last month's recap that was opened, so only a new one is marked as new. */
    fun recapMonth(context: Context): String? = of(context).getString(KEY_RECAP_MONTH, null)

    fun markRecapOpened(context: Context, month: String) {
        of(context).edit().putString(KEY_RECAP_MONTH, month).apply()
    }

    fun theme(context: Context): IslandTheme =
        IslandTheme.entries.getOrElse(of(context).getInt(KEY_THEME, 0)) { IslandTheme.MIDNIGHT }

    fun setTheme(context: Context, theme: IslandTheme) {
        of(context).edit().putInt(KEY_THEME, theme.ordinal).apply()
    }
}
