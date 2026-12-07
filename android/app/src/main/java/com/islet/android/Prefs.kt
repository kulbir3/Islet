package com.islet.android

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val KEY_ENABLED = "enabled"
    const val KEY_RECHECK = "recheck"
    const val KEY_THEME = "island_theme"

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
}
