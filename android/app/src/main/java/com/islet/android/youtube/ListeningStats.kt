package com.islet.android.youtube

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale

data class DailyTrackStats(
    val videoId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val album: String? = null,
    val seconds: Long = 0,
    val plays: Int = 0
)

data class ListeningDay(
    val date: String,
    val seconds: Long = 0,
    val tracks: Map<String, DailyTrackStats> = emptyMap(),
    val countedPlays: Set<String> = emptySet(),
    val hours: Map<Int, Long> = emptyMap()
)

/** Private, on-device listening history for Islet's year-in-review. */
class ListeningStats(context: Context) {
    private val prefs = context.getSharedPreferences("islet_listening_stats", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val type = object : TypeToken<List<ListeningDay>>() {}.type
    private val lock = Any()
    private val _days = MutableStateFlow(load())
    val days: StateFlow<List<ListeningDay>> = _days.asStateFlow()
    private var ticksSinceSave = 0
    private var activeTrackId: String? = null
    private var activePlayCounted = false
    private var lastPositionMs = 0L

    fun record(song: PlayerConnection.Now, positionMs: Long) {
        if (!song.isPlaying || song.videoId.isBlank()) return
        synchronized(lock) {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val old = _days.value.firstOrNull { it.date == today } ?: ListeningDay(today)
            val previous = old.tracks[song.videoId] ?: DailyTrackStats(song.videoId, song.title, song.artist, song.artworkUrl)
            if (activeTrackId != song.videoId || positionMs + 5_000L < lastPositionMs) {
                activeTrackId = song.videoId
                activePlayCounted = false
            }
            val countsPlay = positionMs >= 30_000L && !activePlayCounted
            if (countsPlay) activePlayCounted = true
            lastPositionMs = positionMs
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val updatedTrack = previous.copy(
                title = song.title.ifBlank { previous.title },
                artist = song.artist.ifBlank { previous.artist },
                artworkUrl = song.artworkUrl ?: previous.artworkUrl,
                album = song.album.takeUnless { it.isBlank() || it == "YouTube Music" } ?: previous.album,
                seconds = previous.seconds + 1,
                plays = previous.plays + if (countsPlay) 1 else 0
            )
            val updatedDay = old.copy(
                seconds = old.seconds + 1,
                tracks = old.tracks + (song.videoId to updatedTrack),
                countedPlays = if (countsPlay) old.countedPlays + song.videoId else old.countedPlays,
                hours = old.hours + (hour to ((old.hours[hour] ?: 0L) + 1))
            )
            _days.value = (_days.value.filterNot { it.date == today } + updatedDay).sortedByDescending { it.date }.take(730)
            ticksSinceSave++
            if (ticksSinceSave >= 10) persist()
        }
    }

    fun save() = synchronized(lock) { persist() }

    private fun persist() {
        ticksSinceSave = 0
        runCatching { prefs.edit().putString(KEY, gson.toJson(_days.value)).apply() }
    }

    private fun load(): List<ListeningDay> = runCatching {
        gson.fromJson<List<ListeningDay>>(prefs.getString(KEY, null), type).orEmpty().sortedByDescending { it.date }.take(730)
    }.getOrDefault(emptyList())

    private companion object { const val KEY = "days" }
}
