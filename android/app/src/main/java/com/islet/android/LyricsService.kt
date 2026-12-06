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

    /** Synced lines only. Used by the island. */
    fun fetch(artist: String, title: String, album: String, durationMs: Long): List<LyricLine> =
        fetchFull(artist, title, album, durationMs).synced

    /** Synced lyrics when LRCLIB has them, otherwise plain (static) lyrics, otherwise nothing. */
    fun fetchFull(artist: String, title: String, album: String, durationMs: Long): LyricsResult {
        val query = StringBuilder("artist_name=${Uri.encode(artist)}&track_name=${Uri.encode(title)}")
        if (album.isNotEmpty()) query.append("&album_name=${Uri.encode(album)}")
        if (durationMs > 0) query.append("&duration=${(durationMs / 1000.0).roundToInt()}")

        var plain: String? = null
        try {
            Net.get("https://lrclib.net/api/get?$query")?.let { bytes ->
                val obj = JSONObject(String(bytes))
                val synced = obj.text("syncedLyrics")
                if (synced.isNotEmpty()) return LyricsResult(parse(synced), obj.text("plainLyrics").ifBlank { null })
                plain = obj.text("plainLyrics").ifBlank { null }
            }

            // No exact match: search and take the closest one with synced lyrics, else one with plain lyrics
            val search = "artist_name=${Uri.encode(artist)}&track_name=${Uri.encode(title)}"
            Net.get("https://lrclib.net/api/search?$search")?.let { bytes ->
                val results = JSONArray(String(bytes))
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val seconds = item.optDouble("duration", 0.0)
                    if (durationMs > 0 && seconds > 0 && abs(seconds * 1000 - durationMs) > 3000) continue
                    val synced = item.text("syncedLyrics")
                    if (synced.isNotEmpty()) return LyricsResult(parse(synced), item.text("plainLyrics").ifBlank { null })
                    if (plain == null) plain = item.text("plainLyrics").ifBlank { null }
                }
            }
        } catch (e: Exception) {
            // fall through with whatever was found
        }
        return LyricsResult(emptyList(), plain)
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
