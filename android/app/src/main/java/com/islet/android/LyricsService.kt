package com.islet.android

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

data class LyricLine(val timeMs: Long, val text: String)

/** Synced lyrics from LRCLIB (https://lrclib.net). Call off the main thread. */
object LyricsService {

    fun fetch(artist: String, title: String, album: String, durationMs: Long): List<LyricLine> {
        val query = StringBuilder("artist_name=${Uri.encode(artist)}&track_name=${Uri.encode(title)}")
        if (album.isNotEmpty()) query.append("&album_name=${Uri.encode(album)}")
        if (durationMs > 0) query.append("&duration=${(durationMs / 1000.0).roundToInt()}")

        try {
            Net.get("https://lrclib.net/api/get?$query")?.let { bytes ->
                val synced = JSONObject(String(bytes)).text("syncedLyrics")
                if (synced.isNotEmpty()) return parse(synced)
            }

            // No exact match: search and take the closest one that has synced lyrics
            val search = "artist_name=${Uri.encode(artist)}&track_name=${Uri.encode(title)}"
            Net.get("https://lrclib.net/api/search?$search")?.let { bytes ->
                val results = JSONArray(String(bytes))
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val synced = item.text("syncedLyrics")
                    if (synced.isEmpty()) continue
                    val seconds = item.optDouble("duration", 0.0)
                    if (durationMs > 0 && seconds > 0 && abs(seconds * 1000 - durationMs) > 3000) continue
                    return parse(synced)
                }
            }
        } catch (e: Exception) {
            // fall through: no lyrics
        }
        return emptyList()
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
