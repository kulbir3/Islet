package com.islet.android.youtube

import android.content.Context
import com.google.gson.Gson
import com.islet.android.EmbeddedLyrics
import com.islet.android.LyricLine
import com.islet.android.LyricsResult
import com.islet.android.LyricsService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.security.MessageDigest

/**
 * Lyrics for the lyrics screen. A song's lyrics are saved on the device after the first lookup,
 * so they open instantly and work offline afterwards.
 */
class LyricsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val directory = File(context.filesDir, "lyrics")
    private val gson = Gson()
    private val memory = object : LinkedHashMap<String, LyricsResult>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsResult>?) = size > 30
    }

    /** What is saved on disk for a song. Plain data, so Gson can read it back. */
    private class Saved(val lines: List<Line>, val plain: String?)
    private class Line(val timeMs: Long, val text: String)

    /**
     * @param key identifies the song (its video id), so a manual search can replace a bad match.
     * @param force skip what is saved and ask LRCLIB again.
     * @param fileUri the song file, when it plays from the device. Lyrics already written into
     * the file are used before anything is asked for online, the way PixelPlay does it.
     */
    suspend fun load(
        key: String,
        artist: String,
        title: String,
        album: String,
        durationMs: Long,
        force: Boolean = false,
        fileUri: String? = null
    ): LyricsResult = withContext(Dispatchers.IO) {
        if (!force) {
            synchronized(memory) { memory[key] }?.let { return@withContext it }
            readFromDisk(key)?.let {
                synchronized(memory) { memory[key] = it }
                return@withContext it
            }
            readEmbedded(fileUri)?.let { embedded ->
                synchronized(memory) { memory[key] = embedded }
                writeToDisk(key, embedded)
                return@withContext embedded
            }
        }
        var result = LyricsService.fetchFull(artist, title, album, durationMs)
        if (result.isEmpty) {
            // YouTube titles carry extras ("Official Video", "Remastered") that LRCLIB does not
            val cleaned = cleanTitle(title)
            if (cleaned.isNotBlank() && cleaned != title) {
                result = LyricsService.fetchFull(artist, cleaned, "", durationMs)
            }
        }
        if (!result.isEmpty) {
            synchronized(memory) { memory[key] = result }
            writeToDisk(key, result)
        }
        result
    }

    /** Lyrics that the app which downloaded the song put inside the file itself. */
    private fun readEmbedded(fileUri: String?): LyricsResult? {
        if (fileUri.isNullOrBlank()) return null
        return runCatching {
            EmbeddedLyrics.read(appContext, fileUri)?.let { LyricsService.fromText(it) }
        }.getOrNull()?.takeIf { !it.isEmpty }
    }

    private fun fileFor(key: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(directory, "$hash.json")
    }

    private fun readFromDisk(key: String): LyricsResult? = runCatching {
        val file = fileFor(key)
        if (!file.isFile) return null
        val saved = gson.fromJson(file.readText(), Saved::class.java)
        LyricsResult(saved.lines.map { LyricLine(it.timeMs, it.text) }, saved.plain)
    }.getOrElse {
        Timber.w(it, "Could not read saved lyrics")
        null
    }

    private fun writeToDisk(key: String, result: LyricsResult) {
        runCatching {
            directory.mkdirs()
            val saved = Saved(result.synced.map { Line(it.timeMs, it.text) }, result.plain)
            fileFor(key).writeText(gson.toJson(saved))
        }.onFailure { Timber.w(it, "Could not save lyrics") }
    }

    companion object {
        private val EXTRAS = Regex(
            "\\s*[(\\[][^)\\]]*(official|video|audio|lyric|visuali[sz]er|remaster|hd|4k|mv)[^)\\]]*[)\\]]",
            RegexOption.IGNORE_CASE
        )

        /** "Song (Official Video) [HD]" becomes "Song". */
        fun cleanTitle(title: String): String = title.replace(EXTRAS, "").trim()
    }
}
