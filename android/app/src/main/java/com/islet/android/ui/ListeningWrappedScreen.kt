package com.islet.android.ui

import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islet.android.youtube.DailyTrackStats
import com.islet.android.youtube.ListeningStats
import java.util.Calendar

/** The year in music: opens as the animated story, with the full lists a tap away. */
@Composable
fun ListeningWrappedScreen(stats: ListeningStats, onBack: () -> Unit) {
    var list by remember { mutableStateOf(false) }
    BackHandler(enabled = list) { list = false }
    if (list) {
        WrappedList(stats, onBack = { list = false })
    } else {
        WrappedStory(stats, onBack = onBack, onSeeAll = { list = true })
    }
}

/** Spotify Wrapped-inspired recap based on the PC edition's year-in-review idea. */
@Composable
private fun WrappedList(stats: ListeningStats, onBack: () -> Unit) {
    val days by stats.days.collectAsStateWithLifecycle()
    val thisYear = Calendar.getInstance().get(Calendar.YEAR)
    var year by remember { mutableIntStateOf(thisYear) }
    val selectedDays = days.filter { it.date.startsWith("$year-") }
    val totalSeconds = selectedDays.sumOf { it.seconds }
    val songs = selectedDays.flatMap { it.tracks.values }.groupBy { it.videoId }.map { (_, entries) ->
        entries.first().copy(seconds = entries.sumOf { it.seconds }, plays = entries.sumOf { it.plays })
    }.sortedByDescending { it.seconds }
    val artists = songs.groupBy { it.artist.ifBlank { "Unknown artist" } }
        .mapValues { (_, entries) -> entries.sumOf { it.seconds } }.entries.sortedByDescending { it.value }.take(5)
    val albums = songs.filter { !it.album.isNullOrBlank() }
        .groupBy { it.album!! }.mapValues { (_, entries) -> entries.sumOf { it.seconds } }
        .entries.sortedByDescending { it.value }.take(5)
    val hours = selectedDays.flatMap { it.hours.entries }
        .groupBy { it.key }.mapValues { (_, entries) -> entries.sumOf { it.value } }
    val peakHour = hours.maxByOrNull { it.value }?.key

    LazyColumn(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.25f), IsletColors.Midnight, IsletColors.Surface))),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 36.dp + LocalBarClearance.current),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleButton(onClick = onBack, size = 44.dp) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Spacer(Modifier.size(14.dp))
                ScreenTitle("Your year in music")
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillChip("$thisYear", year == thisYear, { year = thisYear })
                PillChip("${thisYear - 1}", year == thisYear - 1, { year = thisYear - 1 })
            }
        }
        item {
            Column(Modifier.fillMaxWidth().background(IsletColors.Card, RoundedCornerShape(30.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ISLET REPLAY", color = IsletColors.Accent, style = MaterialTheme.typography.labelLarge)
                Text("$year", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.ExtraBold)
                Text(if (totalSeconds == 0L) "Your listening story starts here." else "A year shaped by the music you played.", color = IsletColors.TextDim)
                Text(formatListeningTime(totalSeconds), style = MaterialTheme.typography.headlineMedium, color = IsletColors.Accent)
                Text("time spent listening", color = IsletColors.TextDim)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Songs", songs.size.toString(), Modifier.weight(1f))
                StatCard("Plays", songs.sumOf { it.plays }.toString(), Modifier.weight(1f))
                StatCard("Days", selectedDays.count { it.seconds > 0 }.toString(), Modifier.weight(1f))
            }
        }
        item { Text("Your top songs", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        if (songs.isEmpty()) {
            item { Text("No listening history for $year yet. Play music in Islet and your recap will build automatically. History stays on this device.", color = IsletColors.TextDim) }
        } else {
            items(songs.take(10), key = { it.videoId }) { RankedSong(it) }
        }
        item {
            Text(
                peakHour?.let { "Your peak hour was %02d:00".format(it) } ?: "No peak hour yet",
                style = MaterialTheme.typography.titleMedium,
                color = IsletColors.Accent
            )
        }
        item { Text("Your top artists", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        items(artists, key = { it.key }) { entry ->
            Row(Modifier.fillMaxWidth().background(IsletColors.Card, RoundedCornerShape(20.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(entry.key, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatListeningTime(entry.value), color = IsletColors.Accent)
            }
        }
        item { Text("Your top albums", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        items(albums, key = { it.key }) { entry ->
            Row(Modifier.fillMaxWidth().background(IsletColors.Card, RoundedCornerShape(20.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(entry.key, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatListeningTime(entry.value), color = IsletColors.Accent)
            }
        }
        item { Text("A play is counted after 30 seconds. Only time spent playing is included.", color = IsletColors.TextDim, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun RankedSong(song: DailyTrackStats) {
    Row(Modifier.fillMaxWidth().background(IsletColors.Card, RoundedCornerShape(20.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(song.artworkUrl, 52, RoundedCornerShape(14.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = IsletColors.TextDim, style = MaterialTheme.typography.bodySmall)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatListeningTime(song.seconds), color = IsletColors.Accent)
            Text("${song.plays} plays", color = IsletColors.TextDim, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.background(IsletColors.Card, RoundedCornerShape(20.dp)).padding(14.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, color = IsletColors.TextDim, style = MaterialTheme.typography.bodySmall)
    }
}

private fun formatListeningTime(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}
