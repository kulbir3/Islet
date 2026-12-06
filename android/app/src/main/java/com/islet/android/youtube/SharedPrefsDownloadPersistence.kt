package com.islet.android.youtube

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import timber.log.Timber

/** Saves records as JSON in SharedPreferences. Corrupt data is dropped rather than crashing. */
class SharedPrefsDownloadPersistence(context: Context) : DownloadPersistence {
    private val prefs = context.getSharedPreferences("youtube_downloads", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val type = object : TypeToken<List<DownloadRecord>>() {}.type

    override fun load(): List<DownloadRecord> = runCatching {
        val json = prefs.getString(KEY, null) ?: return emptyList()
        gson.fromJson<List<DownloadRecord>>(json, type).orEmpty().filter { it.videoId.isNotBlank() }
    }.getOrElse {
        Timber.w(it, "Could not read saved downloads")
        emptyList()
    }

    override fun save(records: List<DownloadRecord>) {
        prefs.edit().putString(KEY, gson.toJson(records)).apply()
    }

    private companion object {
        const val KEY = "records"
    }
}
