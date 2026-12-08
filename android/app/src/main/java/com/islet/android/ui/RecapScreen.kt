package com.islet.android.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.Prefs
import com.islet.android.stats.ListeningPeriod
import com.islet.android.stats.ListeningStats
import com.islet.android.stats.Ranked
import com.islet.android.youtube.YoutubeServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The month's listening for the recap screen. */
class RecapViewModel(app: Application) : AndroidViewModel(app) {
    private val context = app.applicationContext
    private val stats: ListeningStats = YoutubeServices.get(app).listening

    var months by mutableStateOf<List<String>>(emptyList())
        private set
    var selected by mutableStateOf<String?>(null)
        private set
    var period by mutableStateOf<ListeningPeriod?>(null)
        private set
    var loading by mutableStateOf(true)
        private set

    init {
        viewModelScope.launch { show(null) }
    }

    fun select(month: String) {
        viewModelScope.launch { show(month) }
    }

    private suspend fun show(month: String?) {
        loading = true
        val all = withContext(Dispatchers.IO) { stats.months() }
        val chosen = month ?: all.firstOrNull()
        val data = withContext(Dispatchers.IO) { chosen?.let { stats.period(it) } }
        months = all
        selected = chosen
        period = data
        loading = false
        if (chosen != null) Prefs.markRecapOpened(context, chosen)
    }
}

/**
 * A month in music, drawn the way Islet on the PC draws its recap: the top song large, the time
 * listened, plays and peak hour, and the top artists, over a wash of the cover's colour.
 */
@Composable
fun RecapScreen(onBack: () -> Unit, vm: RecapViewModel = viewModel()) {
    val period = vm.period
    val tint = rememberCoverColor(period?.topSong?.coverUrl)
    val top = tint ?: IsletColors.Accent
    val background = Brush.verticalGradient(
        listOf(lerp(Color(0xFF0C0C0F), top, 0.34f), lerp(Color(0xFF0A0A0C), top, 0.10f), IsletColors.Midnight),
        endY = 1200f
    )

    Column(Modifier.fillMaxSize().background(background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircleButton(onClick = onBack, size = 40.dp) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = IsletColors.Text, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "ISLET",
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp),
                color = IsletColors.Text.copy(alpha = 0.5f)
            )
        }

        if (vm.months.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(vm.months, key = { it }) { month ->
                    val chosen = month == vm.selected
                    Box(
                        Modifier.clip(RoundedCornerShape(10.dp))
                            .background(if (chosen) Color(0xFFF2F2F2) else IsletColors.CardHigh)
                            .clickable { vm.select(month) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            ListeningStats.monthName(month, short = true),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (chosen) Color(0xFF111111) else IsletColors.Text
                        )
                    }
                }
            }
        }

        when {
            vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IsletColors.Accent)
            }
            period == null || period.songs.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Nothing played this month.",
                    color = IsletColors.TextDim,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            else -> {
                val scenes = scenes(period)
                val pager = rememberPagerState(pageCount = { scenes.size })
                VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                    Box(Modifier.fillMaxSize()) {
                        scenes[page]()
                        if (page < scenes.lastIndex) {
                            Text(
                                "Swipe up",
                                style = MaterialTheme.typography.labelMedium,
                                color = IsletColors.Text.copy(alpha = 0.45f),
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The pages of one month: what it added up to, then what was played. */
private fun scenes(period: ListeningPeriod): List<@Composable () -> Unit> = buildList {
    add { RecapIntro(period) }
    if (period.songs.isNotEmpty()) add { RecapTopSong(period) }
    add { RecapNumbers(period) }
    if (period.artists.isNotEmpty()) add { RecapArtists(period.artists) }
    if (period.albums.isNotEmpty()) add { RecapAlbums(period.albums) }
    add { RecapClosing(period) }
}

@Composable
private fun SceneColumn(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        content = content
    )
}

@Composable
private fun Label(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
        color = IsletColors.Text.copy(alpha = 0.45f)
    )
}

@Composable
private fun RecapIntro(period: ListeningPeriod) {
    SceneColumn {
        Label("Your month in music")
        Text(
            ListeningStats.monthName(period.month),
            style = MaterialTheme.typography.displaySmall,
            color = IsletColors.Text
        )
        Spacer(Modifier.height(30.dp))
        Text(
            ListeningStats.shortDuration(period.totalSeconds),
            style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold),
            color = IsletColors.Accent
        )
        Text("of music", style = MaterialTheme.typography.bodyLarge, color = IsletColors.TextDim)
        if (period.artists.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            Text(
                "Mostly ${period.artists.first().name}",
                style = MaterialTheme.typography.titleMedium,
                color = IsletColors.Text
            )
        }
        if (period.busiestDay != null) {
            Text(
                "${ListeningStats.shortDuration(period.busiestDaySeconds)} on ${period.busiestDay}",
                style = MaterialTheme.typography.bodyMedium,
                color = IsletColors.TextDim
            )
        }
    }
}

@Composable
private fun RecapTopSong(period: ListeningPeriod) {
    val song = period.topSong ?: return
    SceneColumn {
        Label("Top song")
        Spacer(Modifier.height(16.dp))
        Cover(song.coverUrl, 220, RoundedCornerShape(24.dp))
        Spacer(Modifier.height(22.dp))
        Text(
            song.name,
            style = MaterialTheme.typography.headlineMedium,
            color = IsletColors.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!song.artist.isNullOrBlank()) {
            Text(
                song.artist,
                style = MaterialTheme.typography.bodyLarge,
                color = IsletColors.TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (song.plays > 0) "${song.plays} plays · ${ListeningStats.shortDuration(song.seconds)}"
            else ListeningStats.shortDuration(song.seconds),
            style = MaterialTheme.typography.bodyMedium,
            color = IsletColors.Text.copy(alpha = 0.6f)
        )
    }
}

@Composable
private fun RecapNumbers(period: ListeningPeriod) {
    SceneColumn {
        Label("The month in numbers")
        Spacer(Modifier.height(20.dp))
        RecapNumber(period.plays.toString(), if (period.plays == 1) "play" else "plays")
        RecapNumber(period.uniqueSongs.toString(), if (period.uniqueSongs == 1) "song" else "songs")
        period.peakHour?.let { hour -> RecapNumber(ListeningStats.clockHour(hour), "peak hour") }
        if (period.busiestDay != null) RecapNumber(period.busiestDay, "busiest day")
    }
}

@Composable
private fun RecapNumber(value: String, label: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text(
            value,
            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
            color = IsletColors.Text
        )
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = IsletColors.TextDim, modifier = Modifier.padding(bottom = 4.dp))
    }
}

@Composable
private fun RecapArtists(artists: List<Ranked>) {
    SceneColumn {
        Label("Top artists")
        Spacer(Modifier.height(18.dp))
        artists.take(3).forEachIndexed { index, artist ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    color = IsletColors.Text.copy(alpha = 0.45f),
                    modifier = Modifier.width(22.dp)
                )
                Cover(artist.coverUrl, 56, CircleShape)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        artist.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = IsletColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        ListeningStats.duration(artist.seconds),
                        style = MaterialTheme.typography.bodySmall,
                        color = IsletColors.TextDim
                    )
                }
            }
        }
    }
}

@Composable
private fun RecapAlbums(albums: List<Ranked>) {
    SceneColumn {
        Label("Top albums")
        Spacer(Modifier.height(18.dp))
        albums.take(3).forEachIndexed { index, album ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    color = IsletColors.Text.copy(alpha = 0.45f),
                    modifier = Modifier.width(22.dp)
                )
                Cover(album.coverUrl, 56, RoundedCornerShape(10.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        album.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = IsletColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    album.artist?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = IsletColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(
                    ListeningStats.duration(album.seconds),
                    style = MaterialTheme.typography.bodySmall,
                    color = IsletColors.TextDim
                )
            }
        }
    }
}

@Composable
private fun RecapClosing(period: ListeningPeriod) {
    SceneColumn {
        Label("That was ${ListeningStats.monthName(period.month)}")
        Spacer(Modifier.height(14.dp))
        Text(
            "See you next month",
            style = MaterialTheme.typography.headlineMedium,
            color = IsletColors.Text
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "A new recap is ready at the start of every month, made on this phone from what you play.",
            style = MaterialTheme.typography.bodyMedium,
            color = IsletColors.TextDim,
            textAlign = TextAlign.Start
        )
        Spacer(Modifier.height(26.dp))
        Text(
            "Made with Islet",
            style = MaterialTheme.typography.labelLarge,
            color = IsletColors.Accent
        )
    }
}
