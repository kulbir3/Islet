package com.islet.android.youtube

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.islet.android.LyricLine
import com.islet.android.LyricsResult
import com.islet.android.LyricsService
import com.islet.android.LyricsRomanizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Lyrics for every part of the app: the lyrics screen, the island, and the quiet look-up done
 * when a download finishes. Whatever is found is kept on the phone, so the next time it opens at
 * once, with no internet. A song with no lyrics is remembered for a few days, so it isn't searched
 * again on every play, but a failed search (no connection) is never remembered as "none".
 */
class LyricsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val directory = File(context.filesDir, "lyrics")
    private val offsets = context.getSharedPreferences("islet_lyrics", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val memory = object : LinkedHashMap<String, LyricsResult>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsResult>?) = size > 150
    }

    /** What is saved on disk for a song. Plain data, so Gson can read it back. */
    private class Saved(val lines: List<Line>, val plain: String?, val missingAt: Long? = null, val method: Int? = null)
    private class Line(val timeMs: Long, val text: String, val romanized: String? = null)

    /**
     * @param key identifies the song, see [keyFor]. A manual search is saved under the same key, so it replaces a bad match.
     * @param force ignore what is saved and search again.
     */
    suspend fun load(
        key: String,
        artist: String,
        title: String,
        album: String,
        durationMs: Long,
        force: Boolean = false,
        /** The song's own file, if it has one: lyrics written inside it, or in a .lrc file beside it, come before any search. */
        fileUri: String? = null
    ): LyricsResult = withContext(Dispatchers.IO) {
        locks.getOrPut(key) { Mutex() }.withLock {
            if (!force) {
                synchronized(memory) { memory[key] }?.let { return@withLock it }
                val saved = readFromDisk(key)
                val missingAt = saved?.missingAt
                if (saved != null && missingAt == null) {
                    val result = LyricsResult(LyricsRomanizer.fill(saved.lines.map { LyricLine(it.timeMs, it.text, it.romanized) }), saved.plain)
                    synchronized(memory) { memory[key] = result }
                    return@withLock result
                }
                // Lyrics that came with the song beat anything searched, and beat an earlier "nothing found"
                if (fileUri != null) {
                    EmbeddedLyrics.read(appContext, Uri.parse(fileUri))?.let { text ->
                        val synced = LyricsService.parse(text)
                        val result = if (synced.isNotEmpty()) {
                            LyricsResult(LyricsRomanizer.fill(synced), null)
                        } else {
                            LyricsResult(emptyList(), text)
                        }
                        synchronized(memory) { memory[key] = result }
                        save(key, Saved(result.synced.map { Line(it.timeMs, it.text, it.romanized) }, result.plain))
                        return@withLock result
                    }
                }
                // Searched before and found nothing: don't ask again for a few days, unless the search has got better since
                if (saved != null && missingAt != null && saved.method == SEARCH_METHOD && System.currentTimeMillis() - missingAt < MISSING_FOR_MS) {
                    return@withLock LyricsResult(emptyList(), null, note = "Nothing was found when it was last searched.")
                }
            }

            // A song with no tags is looked up by what its file name says
            var searchArtist = artist
            var searchTitle = title
            if (SongNames.isUnknown(searchArtist)) {
                SongNames.splitArtistTitle(searchTitle)?.let {
                    searchArtist = it.artist
                    searchTitle = it.title
                }
            }

            var result = LyricsService.fetchFull(searchArtist, searchTitle, album, durationMs)
            if (result.isEmpty && !result.failed) {
                // Once more without the album: a wrong album name hides a right match
                if (album.isNotEmpty()) result = LyricsService.fetchFull(searchArtist, searchTitle, "", durationMs)
            }
            when {
                !result.isEmpty -> {
                    synchronized(memory) { memory[key] = result }
                    save(key, Saved(result.synced.map { Line(it.timeMs, it.text, it.romanized) }, result.plain))
                }
                !result.failed -> save(key, Saved(emptyList(), null, missingAt = System.currentTimeMillis(), method = SEARCH_METHOD))
            }
            result
        }
    }

    /** What is already saved for a song, without asking the internet. Null if nothing. */
    fun saved(key: String): LyricsResult? {
        synchronized(memory) { memory[key] }?.let { return it }
        val saved = readFromDisk(key) ?: return null
        if (saved.missingAt != null) return null
        return LyricsResult(saved.lines.map { LyricLine(it.timeMs, it.text) }, saved.plain)
    }

    /** The text of a song's saved lyrics for editing: timed lines as [mm:ss.xx] text, or the plain text. */
    fun savedText(key: String): String {
        val result = saved(key) ?: return ""
        if (result.synced.isNotEmpty()) {
            return result.synced.joinToString("\n") { line ->
                val total = line.timeMs / 10
                "[%02d:%02d.%02d]%s".format(total / 6000, (total / 100) % 60, total % 100, line.text)
            }
        }
        return result.plain.orEmpty()
    }

    /** Saves lyrics typed or pasted by hand: timed when the text has [mm:ss.xx] stamps, otherwise plain. Empty text forgets them. */
    fun saveManual(key: String, text: String) {
        val trimmed = text.trim()
        synchronized(memory) { memory.remove(key) }
        if (trimmed.isEmpty()) {
            runCatching { fileFor(key).delete() }
            return
        }
        val synced = LyricsService.parse(trimmed)
        val result = if (synced.isNotEmpty()) LyricsResult(synced, null) else LyricsResult(emptyList(), trimmed)
        synchronized(memory) { memory[key] = result }
        save(key, Saved(synced.map { Line(it.timeMs, it.text, it.romanized) }, result.plain))
    }

    /** Clears saved lyrics and per-song timing offsets from this device. */
    fun clearCache() {
        runCatching { directory.deleteRecursively() }
        offsets.edit().clear().apply()
        synchronized(memory) { memory.clear() }
    }

    /** Looks lyrics up quietly, so they are ready when the song plays, even with no internet then. */
    suspend fun prefetch(artist: String, title: String, album: String, durationMs: Long) {
        runCatching { load(keyFor(artist, title), artist, title, album, durationMs) }
            .onFailure { Timber.w(it, "Lyrics prefetch failed") }
    }

    // region How far a song's lyrics are shifted, kept per song

    fun offset(key: String): Long = offsets.getLong("offset:$key", 0L)

    fun setOffset(key: String, ms: Long) {
        offsets.edit().apply { if (ms == 0L) remove("offset:$key") else putLong("offset:$key", ms) }.apply()
    }

    // endregion

    private fun fileFor(key: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(directory, "$hash.json")
    }

    private fun readFromDisk(key: String): Saved? = runCatching {
        val file = fileFor(key)
        if (!file.isFile) return null
        gson.fromJson(file.readText(), Saved::class.java)
    }.getOrElse {
        Timber.w(it, "Could not read saved lyrics")
        null
    }

    private fun save(key: String, saved: Saved) {
        runCatching {
            directory.mkdirs()
            fileFor(key).writeText(gson.toJson(saved))
        }.onFailure { Timber.w(it, "Could not save lyrics") }
    }

    companion object {
        private const val MISSING_FOR_MS = 3L * 24 * 60 * 60 * 1000

        /** Raised whenever the search gets better, so songs that had no lyrics are tried again. */
        private const val SEARCH_METHOD = 2

        /**
         * The same song gets the same key wherever it plays from (the lyrics screen, the island,
         * a download), so one lookup serves them all. Extras like "(Official Video)" don't change it.
         */
        fun keyFor(artist: String, title: String): String {
            val a = if (SongNames.isUnknown(artist)) "" else SongNames.normalize(SongNames.simplifyArtist(artist))
            // A live take or a remix is a different recording, with its own timing
            val version = LyricsMatcher.versionTag(title).let { if (it.isEmpty()) "" else "|$it" }
            return a + "|" + SongNames.normalize(SongNames.simplifyTitle(title)) + version
        }
    }
}
