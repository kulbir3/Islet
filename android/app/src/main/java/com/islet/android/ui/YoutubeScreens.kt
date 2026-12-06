package com.islet.android.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.islet.android.youtube.DownloadRecord
import com.islet.android.youtube.DownloadState
import com.islet.android.youtube.PlayerConnection
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtSong
import kotlinx.coroutines.launch

// region App shell

@Composable
fun YoutubeApp(startOnDownloads: Boolean) {
    val context = LocalContext.current
    val services = remember { YoutubeServices.get(context) }
    var tab by rememberSaveable { mutableIntStateOf(if (startOnDownloads) 1 else 0) }
    val records by services.downloads.records.collectAsStateWithLifecycle()
    val now by services.player.now.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { text -> scope.launch { snackbar.showSnackbar(text) } }

    // Downloads and playback both show a notification, which needs permission on Android 13+
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val activeCount = records.count { it.isActive }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                now?.let { MiniPlayer(it, services.player) }
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        label = { Text("Search") }
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                        label = { Text(if (activeCount > 0) "Downloads ($activeCount)" else "Downloads") }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (tab == 0) SearchScreen(showMessage) else DownloadsScreen(showMessage)
        }
    }
}

@Composable
private fun MiniPlayer(now: PlayerConnection.Now, player: PlayerConnection) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(now.artworkUrl, 40)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(now.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(
                    now.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { player.togglePlayPause() }) {
                Icon(if (now.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play or pause")
            }
            IconButton(onClick = { player.next() }) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next")
            }
        }
    }
}

// endregion

// region Search

@Composable
fun SearchScreen(onMessage: (String) -> Unit, vm: SearchViewModel = viewModel()) {
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = vm.query,
            onValueChange = vm::onQueryChange,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            singleLine = true,
            placeholder = { Text("Search YouTube Music, or paste a playlist link") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (vm.query.isNotEmpty()) {
                    IconButton(onClick = { vm.onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                vm.submit()
            })
        )

        when (val ui = vm.ui) {
            SearchUi.Idle -> Centered("Search for a song, or paste a playlist link.")
            SearchUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            is SearchUi.Error -> Centered(ui.message)
            is SearchUi.Songs -> {
                if (ui.songs.isEmpty()) {
                    Centered("No songs found.")
                } else {
                    SongList(
                        songs = ui.songs,
                        downloads = downloads,
                        header = null,
                        onPlay = { index -> vm.play(ui.songs, index) },
                        onDownload = { onMessage(vm.download(it)) }
                    )
                }
            }
            is SearchUi.Playlist -> {
                val playlist = ui.playlist
                SongList(
                    songs = playlist.tracks,
                    downloads = downloads,
                    header = {
                        PlaylistHeader(
                            title = playlist.title,
                            creator = playlist.creator,
                            thumbnailUrl = playlist.thumbnailUrl,
                            count = playlist.tracks.size,
                            truncated = playlist.isTruncated,
                            onDownloadAll = { vm.downloadAll(playlist.tracks, onMessage) }
                        )
                    },
                    onPlay = { index -> vm.play(playlist.tracks, index) },
                    onDownload = { onMessage(vm.download(it)) }
                )
            }
        }
    }
}

@Composable
private fun SongList(
    songs: List<YtSong>,
    downloads: Map<String, DownloadRecord>,
    header: (@Composable () -> Unit)?,
    onPlay: (Int) -> Unit,
    onDownload: (YtSong) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (header != null) item(key = "header") { header() }
        items(songs.size, key = { songs[it].videoId }) { index ->
            val song = songs[index]
            SongRow(song, downloads[song.videoId], onClick = { onPlay(index) }, onDownload = { onDownload(song) })
        }
    }
}

@Composable
private fun SongRow(song: YtSong, record: DownloadRecord?, onClick: () -> Unit, onDownload: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(song.thumbnailUrl, 52)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                listOfNotNull(song.artist.ifBlank { null }, formatDuration(song.durationMs)).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        when {
            record?.isActive == true -> {
                if (record.state == DownloadState.RUNNING && record.percent > 0) {
                    CircularProgressIndicator(progress = { record.percent / 100f }, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
                Spacer(Modifier.size(12.dp))
            }
            record?.state == DownloadState.DONE -> {
                Icon(Icons.Rounded.DownloadDone, contentDescription = "Downloaded", tint = Color(0xFF4CAF50), modifier = Modifier.padding(12.dp))
            }
            else -> IconButton(onClick = onDownload) {
                Icon(Icons.Rounded.Download, contentDescription = "Download")
            }
        }
    }
}

@Composable
private fun PlaylistHeader(
    title: String,
    creator: String,
    thumbnailUrl: String?,
    count: Int,
    truncated: Boolean,
    onDownloadAll: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(thumbnailUrl, 72)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(creator.ifBlank { null }, "$count tracks").joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onDownloadAll) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Download all")
        }
        if (truncated) {
            Text(
                "Only the first tracks of this long playlist are shown.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

// endregion

// region Downloads

@Composable
fun DownloadsScreen(onMessage: (String) -> Unit, vm: DownloadsViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val message by vm.messages.collectAsStateWithLifecycle()

    LaunchedEffect(message) {
        message?.let {
            onMessage(it)
            vm.clearMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Downloads", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            val canClear = state.completed.isNotEmpty() || state.failed.isNotEmpty() || state.cancelled.isNotEmpty()
            TextButton(onClick = vm::clearFinished, enabled = canClear) { Text("Clear history") }
        }

        if (state.summary.total == 0) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text("No downloads yet", style = MaterialTheme.typography.titleMedium)
                Text("Songs you download from YouTube Music show up here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "summary") {
                Text(
                    buildString {
                        append("${state.summary.active} downloading")
                        append(" · ${state.summary.done + state.summary.skipped} saved")
                        if (state.summary.failed > 0) append(" · ${state.summary.failed} failed")
                        if (state.summary.cancelled > 0) append(" · ${state.summary.cancelled} cancelled")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            if (state.inProgress.isNotEmpty()) {
                item(key = "h_active") { SectionHeader("In progress", "Cancel all") { vm.cancelAll() } }
                items(state.inProgress, key = { "a_" + it.videoId }) { record ->
                    DownloadRow(record, onClick = null) {
                        IconButton(onClick = { vm.cancel(record) }) { Icon(Icons.Rounded.Cancel, contentDescription = "Cancel download") }
                    }
                }
            }
            if (state.failed.isNotEmpty()) {
                item(key = "h_failed") { SectionHeader("Failed", "Retry all") { vm.retryAllFailed() } }
                items(state.failed, key = { "f_" + it.videoId }) { record ->
                    DownloadRow(record, onClick = null) {
                        Row {
                            IconButton(onClick = { vm.retry(record) }) { Icon(Icons.Rounded.Refresh, contentDescription = "Retry download") }
                            IconButton(onClick = { vm.remove(record) }) { Icon(Icons.Rounded.Close, contentDescription = "Remove from list") }
                        }
                    }
                }
            }
            if (state.cancelled.isNotEmpty()) {
                item(key = "h_cancelled") { SectionHeader("Cancelled", "Restart all") { vm.retryAllCancelled() } }
                items(state.cancelled, key = { "c_" + it.videoId }) { record ->
                    DownloadRow(record, onClick = null) {
                        Row {
                            IconButton(onClick = { vm.retry(record) }) { Icon(Icons.Rounded.Refresh, contentDescription = "Download again") }
                            IconButton(onClick = { vm.remove(record) }) { Icon(Icons.Rounded.Close, contentDescription = "Remove from list") }
                        }
                    }
                }
            }
            if (state.completed.isNotEmpty()) {
                item(key = "h_done") { SectionHeader("Downloaded", null) {} }
                items(state.completed, key = { "d_" + it.videoId }) { record ->
                    DownloadRow(record, onClick = { vm.play(record) }) {
                        IconButton(onClick = { vm.remove(record) }) { Icon(Icons.Rounded.Close, contentDescription = "Remove from list") }
                    }
                }
                item(key = "location_hint") {
                    Text(
                        "Files are saved in Music/Islet. Removing an entry here keeps the file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, actionLabel: String?, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (actionLabel != null) OutlinedButton(onClick = onAction) { Text(actionLabel) }
    }
}

@Composable
private fun DownloadRow(record: DownloadRecord, onClick: (() -> Unit)?, trailing: @Composable () -> Unit) {
    val rowModifier = Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }
    Column(rowModifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(record.thumbnailUrl, 48)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(record.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(
                    statusText(record),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (record.state == DownloadState.FAILED) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            trailing()
        }
        if (record.state == DownloadState.RUNNING) {
            Spacer(Modifier.height(6.dp))
            if (record.percent > 0) {
                LinearProgressIndicator(progress = { record.percent / 100f }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private fun statusText(record: DownloadRecord): String = when (record.state) {
    DownloadState.QUEUED -> "Waiting…"
    DownloadState.RUNNING -> buildString {
        append("${record.percent}%")
        if (record.speedBytesPerSec > 0) append(" · ${formatSpeed(record.speedBytesPerSec)}")
    }
    DownloadState.DONE -> if (record.skipped) "Already on your device" else "Saved to Music/Islet"
    DownloadState.FAILED -> record.error ?: "Download failed"
    DownloadState.CANCELLED -> "Cancelled"
}

private fun formatSpeed(bytesPerSec: Long): String =
    if (bytesPerSec >= 1_000_000) "%.1f MB/s".format(bytesPerSec / 1_000_000.0) else "${bytesPerSec / 1000} KB/s"

// endregion

// region Shared bits

@Composable
private fun Cover(url: String?, sizeDp: Int) {
    val shape = RoundedCornerShape(8.dp)
    if (url.isNullOrBlank()) {
        Box(
            Modifier.size(sizeDp.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(sizeDp.dp).clip(shape)
        )
    }
}

@Composable
private fun Centered(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatDuration(ms: Long): String? {
    if (ms <= 0) return null
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

// endregion
