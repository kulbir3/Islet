package com.islet.android

import android.net.Uri
import com.islet.android.youtube.LyricsMatcher
import com.islet.android.youtube.SongNames
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

data class LyricLine(val timeMs: Long, val text: String)

/**
 * What was found for a song: timed lines, static text, or neither.
 * [failed] means the search could not be made (no connection, a busy server), so "nothing" is not the final answer.
 */
data class LyricsResult(
    val synced: List<LyricLine>,
    val plain: String?,
    val failed: Boolean = false,
    /** When nothing was found: what was searched and why the closest result was not used. For the "no lyrics" screen. */
    val note: String = ""
) {
    val isEmpty: Boolean get() = synced.isEmpty() && plain.isNullOrBlank()
}

/**
 * Looks lyrics up on LRCLIB (https://lrclib.net).
 *
 * It asks for the exact song first, and then tries a series of searches, from the exact words to
 * simpler and simpler ones. Every result is checked against the song (title, artist, length), so a
 * wrong song's lyrics are dropped. Call it off the main thread.
 */
object LyricsService {
    private const val API = "https://lrclib.net/api"

    /** Synced lines only. */
    fun fetch(artist: String, title: String, album: String, durationMs: Long): List<LyricLine> =
        fetchFull(artist, title, album, durationMs).synced

    fun fetchFull(artist: String, title: String, album: String, durationMs: Long): LyricsResult {
        val song = LyricsMatcher.Song(title, artist, durationMs / 1000.0)
        var couldNotAsk = false
        var plain: String? = null
        var searches = 0
        var seen = 0
        var closest: LyricsMatcher.Candidate? = null

        try {
            // 1. The exact song, by its details
            val exact = StringBuilder("artist_name=${Uri.encode(artist)}&track_name=${Uri.encode(title)}")
            if (album.isNotEmpty()) exact.append("&album_name=${Uri.encode(album)}")
            if (durationMs > 0) exact.append("&duration=${(durationMs / 1000.0).roundToInt()}")
            if (!SongNames.isUnknown(artist)) {
                val response = call("get?$exact")
                if (response.transient) couldNotAsk = true
                response.body?.let { bytes ->
                    val obj = JSONObject(String(bytes))
                    val synced = obj.text("syncedLyrics")
                    if (synced.isNotEmpty()) return LyricsResult(parse(synced), obj.text("plainLyrics").ifBlank { null })
                    plain = obj.text("plainLyrics").ifBlank { null }
                }
            }

            // 2. Searches, from the exact words to simpler ones. The first good match wins.
            for (query in searchQueries(artist, title)) {
                val response = call("search?$query")
                searches++
                if (response.transient) {
                    couldNotAsk = true
                    continue
                }
                val body = response.body ?: continue
                val results = JSONArray(String(body))
                val candidates = ArrayList<LyricsMatcher.Candidate>()
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i)
                    candidates += if (item == null) {
                        LyricsMatcher.Candidate("", "", 0.0, hasSynced = false, hasPlain = false)
                    } else {
                        LyricsMatcher.Candidate(
                            title = item.text("trackName").ifEmpty { item.text("name") },
                            artist = item.text("artistName"),
                            durationSec = item.optDouble("duration", 0.0),
                            hasSynced = item.text("syncedLyrics").isNotEmpty(),
                            hasPlain = item.text("plainLyrics").isNotEmpty()
                        )
                    }
                }
                seen += candidates.size
                if (closest == null) closest = candidates.firstOrNull { it.hasSynced || it.hasPlain }
                val best = LyricsMatcher.bestIndex(song, candidates) ?: continue
                val item = results.getJSONObject(best)
                val synced = item.text("syncedLyrics")
                if (synced.isNotEmpty()) return LyricsResult(parse(synced), item.text("plainLyrics").ifBlank { null })
                if (plain == null) plain = item.text("plainLyrics").ifBlank { null }
            }
        } catch (e: Exception) {
            couldNotAsk = true
        }
        val note = buildString {
            append("Looked for \"$title\"")
            if (!SongNames.isUnknown(artist)) append(" by $artist")
            if (durationMs > 0) append(" (${durationMs / 60000}:${"%02d".format(durationMs / 1000 % 60)})")
            append(". $searches ${if (searches == 1) "search" else "searches"}, $seen results")
            val near = closest
            if (couldNotAsk) {
                append(". The server could not be reached")
            } else if (near != null) {
                val reason = LyricsMatcher.rejectReason(song, near)
                append(". Closest: \"${near.title}\" by ${near.artist}")
                if (reason != null) append(", not used: $reason")
            }
            append(".")
        }
        return LyricsResult(emptyList(), plain, failed = plain == null && couldNotAsk, note = note)
    }

    /** The search requests to try, in order. Repeats are left out. */
    internal fun searchQueries(artist: String, title: String): List<String> {
        val known = !SongNames.isUnknown(artist)
        val queries = LinkedHashSet<String>()
        fun add(vararg pairs: Pair<String, String>) {
            val usable = pairs.filter { it.second.isNotBlank() }
            if (usable.isNotEmpty()) queries += usable.joinToString("&") { "${it.first}=${Uri.encode(it.second)}" }
        }
        if (known) {
            add("track_name" to title, "artist_name" to artist)
            add("q" to "$artist $title")
            add("track_name" to SongNames.simplifyTitle(title), "artist_name" to SongNames.simplifyArtist(artist))
        }
        add("track_name" to SongNames.smartTitle(title), *(if (known) arrayOf("artist_name" to SongNames.simplifyArtist(artist)) else emptyArray<Pair<String, String>>()))
        // A last try with the title alone. The matcher still has to agree on title and length.
        add("track_name" to SongNames.smartTitle(title))
        return queries.toList()
    }

    /** Makes one API call. Calls are spaced out, so a long playlist doesn't hammer the server. */
    private fun call(path: String): Net.Response {
        synchronized(this) {
            val wait = lastCall + MIN_GAP_MS - System.currentTimeMillis()
            if (wait > 0) Thread.sleep(wait)
            lastCall = System.currentTimeMillis()
        }
        return Net.request("$API/$path")
    }

    private const val MIN_GAP_MS = 150L
    private var lastCall = 0L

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

    /** Synced lines as text, "[01:23.45] words" per line. The reverse of [parse]. */
    fun toLrc(lines: List<LyricLine>): String = lines.joinToString("\n") { line ->
        val total = line.timeMs
        "[%02d:%02d.%02d] %s".format(total / 60_000, total / 1000 % 60, total % 1000 / 10, line.text)
    }

    /** Text with timestamps is synced lyrics, anything else is plain lyrics. */
    fun fromText(text: String): LyricsResult {
        val lines = parse(text)
        return if (lines.isNotEmpty()) LyricsResult(lines, null) else LyricsResult(emptyList(), text.trim().ifBlank { null })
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
