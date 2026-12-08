package com.islet.android

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

data class LyricLine(val timeMs: Long, val text: String)

/** What was found for a song: timed lines, static text, or neither. */
data class LyricsResult(val synced: List<LyricLine>, val plain: String?) {
    val isEmpty: Boolean get() = synced.isEmpty() && plain.isNullOrBlank()
}

/** Synced lyrics from LRCLIB (https://lrclib.net). Call off the main thread. */
object LyricsService {

    /** A result this close in length is taken as the same song. */
    private const val CLOSE_ENOUGH_MS = 5_000L

    /** Beyond this, only a last resort: the name matched but the length did not. */
    private const val FAR_ENOUGH_MS = 30_000L

    /** Synced lines only. Used by the island. */
    fun fetch(artist: String, title: String, album: String, durationMs: Long): List<LyricLine> =
        fetchFull(artist, title, album, durationMs).synced

    /** Sync lines, plain lyrics, or nothing. */
    fun fetchFull(artist: String, title: String, album: String, durationMs: Long): LyricsResult {
        val track = title.trim()
        if (track.isEmpty()) return LyricsResult(emptyList(), null)
        val singer = artist.trim().takeUnless { it.isBlank() || it.startsWith("Unknown", ignoreCase = true) }.orEmpty()

        // The exact record first: one request, and right when the tags match LRCLIB
        exact(singer, track, album, durationMs)?.let { return it }

        // Then a search. A download's length is often a few seconds off what LRCLIB has, so
        // results are ranked by distance instead of being dropped, and the track alone is
        // searched when the file carries no artist tag (common for downloaded files).
        search(singer, track, durationMs)?.let { return it }
        if (singer.isNotEmpty()) search("", track, durationMs)?.let { return it }

        return LyricsResult(emptyList(), null)
    }

    /** Lyrics from text that came out of a file: timed lines when it is LRC, else plain text. */
    fun fromText(text: String): LyricsResult {
        val timed = parse(text)
        if (timed.isNotEmpty()) return LyricsResult(timed, text.ifBlank { null })
        val plain = text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") }
            .joinToString("\n")
        return LyricsResult(emptyList(), plain.ifBlank { null })
    }

    /** LRCLIB's exact record. The album is a hint: it is often wrong on downloads. */
    private fun exact(artist: String, track: String, album: String, durationMs: Long): LyricsResult? {
        if (artist.isEmpty()) return null
        for (albumName in listOf(album, "").distinctBy { it.trim() }) {
            val query = buildString {
                append("artist_name=").append(Uri.encode(artist))
                append("&track_name=").append(Uri.encode(track))
                if (albumName.isNotBlank()) append("&album_name=").append(Uri.encode(albumName))
                if (durationMs > 0) append("&duration=").append((durationMs / 1000.0).roundToInt())
            }
            val result = runCatching {
                Net.get("https://lrclib.net/api/get?$query")?.let { JSONObject(String(it)).toResult() }
            }.getOrNull()
            if (result != null && !result.isEmpty) return result
        }
        return null
    }

    /** The closest search result: synced lines win, then plain text, by length and name. */
    private fun search(artist: String, track: String, durationMs: Long): LyricsResult? {
        val query = buildString {
            append("track_name=").append(Uri.encode(track))
            if (artist.isNotEmpty()) append("&artist_name=").append(Uri.encode(artist))
        }
        val results = runCatching {
            Net.get("https://lrclib.net/api/search?$query")?.let { JSONArray(String(it)) }
        }.getOrNull() ?: return null

        var synced: LyricsResult? = null
        var syncedDelta = Long.MAX_VALUE
        var plain: LyricsResult? = null
        var plainDelta = Long.MAX_VALUE
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val seconds = item.optDouble("duration", 0.0)
            val delta = if (durationMs > 0 && seconds > 0) abs((seconds * 1000).toLong() - durationMs) else Long.MAX_VALUE
            val syncedText = item.text("syncedLyrics")
            if (syncedText.isNotEmpty()) {
                if (delta < syncedDelta) {
                    syncedDelta = delta
                    synced = LyricsResult(parse(syncedText), item.text("plainLyrics").ifBlank { null })
                }
            } else {
                val plainText = item.text("plainLyrics").ifBlank { null } ?: continue
                if (delta < plainDelta) {
                    plainDelta = delta
                    plain = LyricsResult(emptyList(), plainText)
                }
            }
        }
        // A length far from this song's is most likely another version or another song
        if (synced != null && syncedDelta <= CLOSE_ENOUGH_MS) return synced
        if (plain != null && plainDelta <= CLOSE_ENOUGH_MS) return plain
        if (synced != null && syncedDelta <= FAR_ENOUGH_MS) return synced
        if (plain != null && plainDelta <= FAR_ENOUGH_MS) return plain
        return synced ?: plain
    }

    private fun JSONObject.toResult(): LyricsResult {
        val synced = text("syncedLyrics")
        return LyricsResult(
            if (synced.isEmpty()) emptyList() else parse(synced),
            text("plainLyrics").ifBlank { null }
        )
    }

    private fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name, "")

    /** Turns "[01:23.45] some words" lines into timed lyrics. A line can have several timestamps. */
    fun parse(lrc: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        for (raw in lrc.lineSequence()) {
            var line = raw
            val times = ArrayList<Long>()
            while (line.startsWith("[")) {
                val close = line.indexOf(']')
                if (close < 0) break
                val tag = line.substring(1, close)
                val colon = tag.indexOf(':')
                if (colon > 0) {
                    val minutes = tag.substring(0, colon).toLongOrNull()
                    val seconds = tag.substring(colon + 1).toDoubleOrNull()
                    // Tags like [ar:Artist] fail the number check and are dropped
                    if (minutes != null && seconds != null) times.add(minutes * 60_000 + (seconds * 1000).toLong())
                }
                line = line.substring(close + 1)
            }
            val text = line.trim()
            for (t in times) out.add(LyricLine(t, text))
        }
        out.sortBy { it.timeMs }
        return out
    }

    /** Index of the last line that has started by [timeMs], or -1 (binary search). */
    fun indexAt(lines: List<LyricLine>, timeMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var answer = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= timeMs) {
                answer = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return answer
    }
}
