package com.islet.android.stats

import android.content.Context
import com.google.gson.Gson
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One song, artist or album in a top list: how long it played, how often, and its cover. */
data class Ranked(
    val name: String,
    val artist: String?,
    val seconds: Long,
    val plays: Int,
    val coverUrl: String?
)

/** What one month of listening adds up to. */
data class ListeningPeriod(
    val month: String,
    val totalSeconds: Long = 0,
    val plays: Int = 0,
    val uniqueSongs: Int = 0,
    val peakHour: Int? = null,
    val songs: List<Ranked> = emptyList(),
    val artists: List<Ranked> = emptyList(),
    val albums: List<Ranked> = emptyList(),
    val busiestDay: String? = null,
    val busiestDaySeconds: Long = 0
) {
    /** Under a minute is not worth a recap. */
    val hasSomething: Boolean get() = totalSeconds >= 60
    val topSong: Ranked? get() = songs.firstOrNull()
}

/**
 * The monthly record, the way Islet on the PC keeps it: every day's playing time by song, artist,
 * album and hour of the day, with plays counted once a song has gone on for half a minute, saved
 * a month to a file (listening/2026-11.json). Only playing time counts, and nothing leaves the phone.
 */
class ListeningStats internal constructor(
    private val directory: File,
    private val clock: () -> Long
) {
    constructor(context: Context) : this(File(context.filesDir, MONTH_FOLDER), System::currentTimeMillis)

    private val gson = Gson()
    private val lock = Any()

    /** One day's count. Gson reads it back field by field, so every field has a default. */
    private class Day {
        var seconds: Double = 0.0
        var songs: MutableMap<String, Double> = linkedMapOf()
        var artists: MutableMap<String, Double> = linkedMapOf()
        var albums: MutableMap<String, Double> = linkedMapOf()
        var plays: MutableMap<String, Int> = linkedMapOf()
        var covers: MutableMap<String, String> = linkedMapOf()
        var artistCovers: MutableMap<String, String> = linkedMapOf()
        var hours: DoubleArray = DoubleArray(24)
    }

    private class Month {
        var days: MutableMap<String, Day> = linkedMapOf()
    }

    // Months read from disk or counted since the app started, by "2026-11"
    private val months = LinkedHashMap<String, Month>()
    private var dirty = false
    private var lastSaved = 0L

    // The song playing now, and how long without a break, to count a play
    private var runSong: String? = null
    private var runSeconds = 0.0
    private var runCounted = false

    /** Counts [playedMs] of the song that is playing. Safe to call often. */
    fun add(
        whenMs: Long,
        title: String,
        artist: String,
        album: String,
        coverUrl: String?,
        playedMs: Long
    ) {
        val name = title.trim()
        if (playedMs <= 0 || name.isBlank()) return
        synchronized(lock) {
            val seconds = playedMs / 1000.0
            val dayKey = dayKey(whenMs)
            val month = month(dayKey.substring(0, 7), create = true) ?: return
            val day = month.days.getOrPut(dayKey) { Day() }

            day.seconds += seconds
            val hour = hourOf(whenMs)
            if (day.hours.size == 24) day.hours[hour] += seconds else day.hours = DoubleArray(24).also { it[hour] = seconds }

            val singer = artist.trim()
            val key = songKey(name, singer)
            day.songs[key] = (day.songs[key] ?: 0.0) + seconds
            if (singer.isNotEmpty()) {
                day.artists[singer] = (day.artists[singer] ?: 0.0) + seconds
                if (!coverUrl.isNullOrBlank()) day.artistCovers[singer] = coverUrl
            }
            val record = album.trim()
            if (record.isNotEmpty()) {
                val albumKey = if (singer.isNotEmpty()) "$record$SEPARATOR$singer" else record
                day.albums[albumKey] = (day.albums[albumKey] ?: 0.0) + seconds
            }
            if (!coverUrl.isNullOrBlank()) day.covers[key] = coverUrl

            // A play counts once the song has gone on for half a minute, like Islet on the PC
            if (key != runSong) {
                runSong = key
                runSeconds = 0.0
                runCounted = false
            }
            runSeconds += seconds
            if (!runCounted && runSeconds >= PLAY_AFTER_SECONDS) {
                runCounted = true
                day.plays[key] = (day.plays[key] ?: 0) + 1
            }

            dirty = true
            if (clock() - lastSaved > SAVE_EVERY_MS) saveLocked()
        }
    }

    /** Months with listening in them, newest first. */
    fun months(): List<String> = synchronized(lock) {
        loadAll()
        months.filterValues { it.days.isNotEmpty() }.keys.sortedDescending()
    }

    /** The newest month with a recap worth showing, or null when there is nothing yet. */
    fun latestMonth(): String? = months().firstOrNull { period(it).hasSomething }

    /** Everything that played in [month] ("2026-11"), longest first. */
    fun period(month: String): ListeningPeriod {
        synchronized(lock) {
            val counted = month(month, create = false)
                ?: return ListeningPeriod(month)
            if (counted.days.isEmpty()) return ListeningPeriod(month)

            val songs = HashMap<String, Double>()
            val artists = HashMap<String, Double>()
            val albums = HashMap<String, Double>()
            val plays = HashMap<String, Int>()
            val covers = HashMap<String, String>()
            val artistCovers = HashMap<String, String>()
            val hours = DoubleArray(24)
            var total = 0.0
            var busiest: String? = null
            var busiestSeconds = 0.0

            for ((dayOfMonth, day) in counted.days) {
                total += day.seconds
                if (day.seconds > busiestSeconds) {
                    busiestSeconds = day.seconds
                    busiest = dayOfMonth
                }
                merge(songs, day.songs)
                merge(artists, day.artists)
                merge(albums, day.albums)
                for ((song, count) in day.plays) plays[song] = (plays[song] ?: 0) + count
                covers.putAll(day.covers)
                artistCovers.putAll(day.artistCovers)
                if (day.hours.size == 24) {
                    for (hour in 0 until 24) hours[hour] += day.hours[hour]
                }
            }

            val songList = rank(songs, plays) { covers[it] }
            return ListeningPeriod(
                month = month,
                totalSeconds = total.toLong(),
                plays = songList.sumOf { it.plays },
                uniqueSongs = songs.size,
                peakHour = if (hours.any { it > 0 }) hours.indices.maxByOrNull { hours[it] } else null,
                songs = songList,
                artists = rank(artists, emptyMap()) { artistCovers[it] },
                albums = rank(albums, emptyMap()) { null },
                busiestDay = busiest?.let { dayLabel(it) },
                busiestDaySeconds = busiestSeconds.toLong()
            )
        }
    }

    /** Writes what has been counted since the last save. */
    fun flush() = synchronized(lock) { saveLocked() }

    // region Reading and writing

    private fun loadAll() {
        val files = directory.listFiles { file -> MONTH_FILE.matches(file.name) } ?: return
        for (file in files) {
            val key = file.name.removeSuffix(".json")
            if (months.containsKey(key)) continue
            val month = runCatching { gson.fromJson(file.readText(), Month::class.java) }.getOrElse {
                Timber.w(it, "Could not read listening stats for $key")
                null
            } ?: continue
            months[key] = month
        }
    }

    private fun month(key: String, create: Boolean): Month? {
        months[key]?.let { return it }
        loadAll()
        months[key]?.let { return it }
        if (!create) return null
        val fresh = Month()
        months[key] = fresh
        return fresh
    }

    private fun saveLocked() {
        if (!dirty) return
        runCatching {
            directory.mkdirs()
            for ((key, month) in months) {
                if (month.days.isEmpty()) continue
                File(directory, "$key.json").writeText(gson.toJson(month))
            }
            dirty = false
            lastSaved = clock()
        }.onFailure { Timber.w(it, "Could not save the listening stats") }
    }

    // endregion

    private fun rank(
        counts: Map<String, Double>,
        plays: Map<String, Int>,
        cover: (String) -> String?
    ): List<Ranked> = counts.entries
        .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
        .map { (key, seconds) ->
            val (name, artist) = split(key)
            Ranked(name, artist, seconds.toLong(), plays[key] ?: 0, cover(key))
        }

    private fun merge(into: HashMap<String, Double>, from: Map<String, Double>) {
        for ((key, seconds) in from) into[key] = (into[key] ?: 0.0) + seconds
    }

    private fun split(key: String): Pair<String, String?> {
        val at = key.lastIndexOf(SEPARATOR)
        return if (at < 0) key to null else key.substring(0, at) to key.substring(at + SEPARATOR.length)
    }

    companion object {
        /** A song counts as played once it has gone on this long. */
        const val PLAY_AFTER_SECONDS = 30.0

        private const val SEPARATOR = " — "
        private const val MONTH_FOLDER = "listening"
        private const val SAVE_EVERY_MS = 60_000L
        private val MONTH_FILE = Regex("\\d{4}-\\d{2}\\.json")

        /** The stats kept in [folder], for tools and checks outside the app. */
        internal fun inFolder(folder: File): ListeningStats = ListeningStats(folder, System::currentTimeMillis)

        private fun songKey(title: String, artist: String): String =
            if (artist.isEmpty()) title else "$title$SEPARATOR$artist"

        private fun dayKey(whenMs: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(whenMs))

        private fun hourOf(whenMs: Long): Int =
            Calendar.getInstance().apply { timeInMillis = whenMs }.get(Calendar.HOUR_OF_DAY)

        private fun dayLabel(dayKey: String): String =
            runCatching { SimpleDateFormat("d MMM", Locale.ENGLISH).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dayKey)!!) }
                .getOrNull() ?: dayKey

        /** "2026-11" as "November 2026", and "2026-11" as "Nov 2026" when short. */
        fun monthName(month: String, short: Boolean = false): String {
            val parsed = runCatching { SimpleDateFormat("yyyy-MM", Locale.US).parse(month) }.getOrNull() ?: return month
            return SimpleDateFormat(if (short) "MMM yyyy" else "MMMM yyyy", Locale.ENGLISH).format(parsed)
        }

        /** "2 h 14 min", "45 min", "under a minute", like the PC app. */
        fun duration(seconds: Long): String {
            val minutes = seconds / 60
            return when {
                minutes < 1 -> "under a minute"
                minutes < 60 -> "$minutes min"
                minutes % 60 == 0L -> "${minutes / 60} h"
                else -> "${minutes / 60} h ${minutes % 60} min"
            }
        }

        /** "2 h 14 min", "45 min", "0 min": the same where space is short. */
        fun shortDuration(seconds: Long): String {
            val minutes = seconds / 60
            return if (minutes < 60) "$minutes min" else duration(seconds)
        }

        /** "3 PM" from an hour of the day. */
        fun clockHour(hour: Int): String = when {
            hour == 0 -> "12 AM"
            hour < 12 -> "$hour AM"
            hour == 12 -> "12 PM"
            else -> "${hour - 12} PM"
        }
    }
}
