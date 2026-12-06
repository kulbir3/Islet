package com.islet.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.islet.android.LyricLine
import com.islet.android.LyricsService
import com.islet.android.youtube.PlayerConnection
import com.islet.android.youtube.YoutubeServices
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What the lyrics area is showing. */
private sealed interface LyricsUi {
    data object Loading : LyricsUi
    data class Synced(val lines: List<LyricLine>) : LyricsUi
    data class Plain(val text: String) : LyricsUi
    data object None : LyricsUi
}

/** The full-screen player: cover, controls and lyrics. */
@Composable
fun NowPlayingScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val services = remember { YoutubeServices.get(context) }
    val now by services.player.now.collectAsStateWithLifecycle()
    BackHandler(onBack = onClose)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val current = now
        if (current == null) {
            // Playback ended while this was open
            LaunchedEffect(Unit) { onClose() }
        } else {
            NowPlayingContent(current, services, onClose)
        }
    }
}

@Composable
private fun NowPlayingContent(now: PlayerConnection.Now, services: YoutubeServices, onClose: () -> Unit) {
    val player = services.player
    val scope = rememberCoroutineScope()

    var showLyrics by rememberSaveable { mutableStateOf(true) }
    var offsetMs by remember(now.videoId) { mutableLongStateOf(0L) }
    var reload by remember { mutableStateOf(0) }
    var manualSearch by remember { mutableStateOf<ManualSearch?>(null) }
    // Used by a manual search: replaces the artist and title that were looked up
    var override by remember(now.videoId) { mutableStateOf<ManualSearch?>(null) }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(now.durationMs) }
    LaunchedEffect(now.videoId) {
        while (true) {
            position = player.positionMs()
            player.durationMs().let { if (it > 0) duration = it }
            delay(250)
        }
    }

    val lyrics by produceState<LyricsUi>(LyricsUi.Loading, now.videoId, reload, override) {
        value = LyricsUi.Loading
        val artist = override?.artist ?: now.artist
        val title = override?.title ?: now.title
        val result = services.lyrics.load(
            key = now.videoId,
            artist = artist,
            title = title,
            album = if (override == null) now.album.takeUnless { it == "YouTube Music" }.orEmpty() else "",
            durationMs = duration.takeIf { it > 0 } ?: now.durationMs,
            force = reload > 0 || override != null
        )
        value = when {
            result.synced.isNotEmpty() -> LyricsUi.Synced(result.synced)
            !result.plain.isNullOrBlank() -> LyricsUi.Plain(result.plain!!)
            else -> LyricsUi.None
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { showLyrics = !showLyrics }) { Text(if (showLyrics) "Show cover" else "Show lyrics") }
        }

        if (showLyrics) {
            // A small header, so the lyrics get the room
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                Cover(now.artworkUrl, 52)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(now.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(
                        now.artist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LyricsPanel(
                    lyrics = lyrics,
                    positionMs = position + offsetMs,
                    onSeek = { ms -> player.seekTo(ms - offsetMs) },
                    onRetry = { reload++ },
                    onManualSearch = { manualSearch = ManualSearch(override?.artist ?: now.artist, override?.title ?: now.title) }
                )
            }
            if (lyrics is LyricsUi.Synced) {
                SyncControls(offsetMs = offsetMs, onChange = { offsetMs = it })
            }
        } else {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(8.dp))
                BigCover(now.artworkUrl)
                Spacer(Modifier.height(24.dp))
                Text(
                    now.title,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    now.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        SeekRow(positionMs = position, durationMs = duration, onSeek = { player.seekTo(it) })
        PlayerControls(now.isPlaying, player)
        Spacer(Modifier.height(16.dp))
    }

    manualSearch?.let { search ->
        ManualSearchDialog(
            initial = search,
            onSearch = {
                override = it
                manualSearch = null
            },
            onDismiss = { manualSearch = null }
        )
    }
}

private data class ManualSearch(val artist: String, val title: String)

@Composable
private fun BigCover(url: String?) {
    val shape = RoundedCornerShape(16.dp)
    if (url.isNullOrBlank()) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape), contentAlignment = Alignment.Center) {
            Cover(null, 120)
        }
    } else {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
        )
    }
}

@Composable
private fun LyricsPanel(
    lyrics: LyricsUi,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    onManualSearch: () -> Unit
) {
    when (lyrics) {
        LyricsUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

        LyricsUi.None -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("No lyrics found for this song.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onManualSearch) { Text("Search manually") }
                TextButton(onClick = onRetry) { Text("Try again") }
            }
        }

        is LyricsUi.Plain -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text(
                lyrics.text,
                fontSize = 18.sp,
                lineHeight = 28.sp,
                modifier = Modifier.padding(vertical = 8.dp)
            )
            TextButton(onClick = onManualSearch) { Text("Wrong lyrics? Search manually") }
        }

        is LyricsUi.Synced -> {
            val listState = rememberLazyListState()
            val index = LyricsService.indexAt(lyrics.lines, positionMs)
            // Keep the current line near the top third of the list
            LaunchedEffect(index) {
                if (index >= 0) listState.animateScrollToItem((index - 2).coerceAtLeast(0))
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 48.dp)
            ) {
                itemsIndexed(lyrics.lines) { i, line ->
                    val isCurrent = i == index
                    Text(
                        text = line.text.ifBlank { "♪" },
                        fontSize = if (isCurrent) 24.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isCurrent) Color.White else Color.White.copy(alpha = 0.4f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSeek(line.timeMs) }
                            .padding(vertical = 8.dp)
                    )
                }
                item {
                    TextButton(onClick = onManualSearch) { Text("Wrong lyrics? Search manually") }
                }
            }
        }
    }
}

/** Moves the lyrics earlier or later, for songs where they don't line up. */
@Composable
private fun SyncControls(offsetMs: Long, onChange: (Long) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = { onChange(offsetMs - 500) }) { Text("−0.5 s") }
        TextButton(onClick = { onChange(0) }, enabled = offsetMs != 0L) {
            Text(if (offsetMs == 0L) "Lyrics sync" else "%+.1f s".format(offsetMs / 1000.0))
        }
        TextButton(onClick = { onChange(offsetMs + 500) }) { Text("+0.5 s") }
    }
}

@Composable
private fun SeekRow(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = dragging ?: fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { if (durationMs > 0) onSeek((it * durationMs).toLong()) }
                dragging = null
            },
            enabled = durationMs > 0
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val shown = dragging?.let { (it * durationMs).toLong() } ?: positionMs
            Text(formatDuration(shown) ?: "0:00", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatDuration(durationMs) ?: "–:––", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlayerControls(isPlaying: Boolean, player: PlayerConnection) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { player.previous() }, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(36.dp))
        }
        IconButton(onClick = { player.togglePlayPause() }, modifier = Modifier.size(72.dp)) {
            Icon(
                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = "Play or pause",
                modifier = Modifier.size(56.dp)
            )
        }
        IconButton(onClick = { player.next() }, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
private fun ManualSearchDialog(initial: ManualSearch, onSearch: (ManualSearch) -> Unit, onDismiss: () -> Unit) {
    var artist by remember { mutableStateOf(initial.artist) }
    var title by remember { mutableStateOf(initial.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search lyrics") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, label = { Text("Song title") })
                OutlinedTextField(value = artist, onValueChange = { artist = it }, singleLine = true, label = { Text("Artist") })
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { onSearch(ManualSearch(artist.trim(), title.trim())) }) { Text("Search") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
