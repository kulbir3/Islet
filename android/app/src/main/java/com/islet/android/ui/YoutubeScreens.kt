package com.islet.android.ui

import android.content.Intent
import android.net.Uri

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.islet.android.R
import com.islet.android.youtube.DownloadRecord
import com.islet.android.youtube.DownloadState
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.toSong

// region Search

@Composable
fun SearchScreen(
    onMessage: (String) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    vm: SearchViewModel = viewModel()
) {
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFFF0033).copy(alpha = 0.16f), IsletColors.Midnight), endY = 700f))
    ) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_ytmusic), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(34.dp))
            Spacer(Modifier.size(12.dp))
            Text("YouTube Music", style = MaterialTheme.typography.headlineMedium)
        }

        TextField(
            value = vm.query,
            onValueChange = vm::onQueryChange,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            singleLine = true,
            shape = CircleShape,
            placeholder = { Text("Search songs, or paste a playlist link") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (vm.query.isNotEmpty()) {
                    CircleButton(onClick = { vm.onQueryChange("") }, size = 34.dp, container = IsletColors.CardHigh) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                    }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = IsletColors.Card,
                unfocusedContainerColor = IsletColors.Card,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                vm.submit()
            })
        )

        when (val ui = vm.ui) {
            SearchUi.Idle -> Centered("Search for a song, or paste a playlist link.")
            SearchUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = IsletColors.Accent) }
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
                        onDownload = { onMessage(vm.download(it)) },
                        onAddToPlaylist = onAddToPlaylist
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
                    onDownload = { onMessage(vm.download(it)) },
                    onAddToPlaylist = onAddToPlaylist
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
    onDownload: (YtSong) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (header != null) item(key = "header") { header() }
        items(songs.size, key = { songs[it].videoId }) { index ->
            val song = songs[index]
            SongRow(
                song = song,
                record = downloads[song.videoId],
                onClick = { onPlay(index) },
                onDownload = { onDownload(song) },
                onAddToPlaylist = { onAddToPlaylist(song) }
            )
        }
    }
}

/** One song as a rounded card: cover, title, artist and length, and its download and playlist buttons. */
@Composable
internal fun SongRow(
    song: YtSong,
    record: DownloadRecord?,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onAddToPlaylist: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val player = remember(context) { YoutubeServices.get(context).player }
    val favoritesStore = remember(context) { YoutubeServices.get(context).favorites }
    val likedSongs by favoritesStore.songs.collectAsStateWithLifecycle()
    val isLiked = likedSongs.any { it.videoId == song.videoId }
    var menuOpen by remember(song.videoId) { mutableStateOf(false) }
    var showInfo by remember(song.videoId) { mutableStateOf(false) }
    var showSettings by remember(song.videoId) { mutableStateOf(false) }
    val songSettings = remember(song.videoId) { context.getSharedPreferences("islet_song_settings", android.content.Context.MODE_PRIVATE) }
    var hiddenFromLibrary by remember(song.videoId) { mutableStateOf(songSettings.getStringSet("hidden_songs", emptySet())?.contains(song.videoId) == true) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(song.thumbnailUrl, 56, RoundedCornerShape(16.dp))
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
            record?.isActive == true -> Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                if (record.state == DownloadState.RUNNING && record.percent > 0) {
                    CircularProgressIndicator(progress = { record.percent / 100f }, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = IsletColors.Accent)
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = IsletColors.Accent)
                }
            }
            record?.state == DownloadState.DONE -> Box(
                Modifier.size(40.dp).clip(CircleShape).background(IsletColors.Green.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Check, contentDescription = "Downloaded", tint = IsletColors.Green, modifier = Modifier.size(20.dp)) }
            else -> CircleButton(onClick = onDownload, size = 40.dp) {
                Icon(Icons.Rounded.Download, contentDescription = "Download", modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.size(6.dp))
        CircleButton(onClick = onAddToPlaylist, size = 40.dp) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to playlist", modifier = Modifier.size(20.dp))
        }
        Box {
            CircleButton(onClick = { menuOpen = true }, size = 40.dp) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More song options", modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text("Play next") }, onClick = { menuOpen = false; player.playNext(song) })
                DropdownMenuItem(text = { Text("Add to queue") }, onClick = { menuOpen = false; player.addToQueue(song) })
                DropdownMenuItem(text = { Text("Download") }, onClick = { menuOpen = false; onDownload() })
                DropdownMenuItem(
                    text = { Text(if (isLiked) "Remove from liked songs" else "Add to liked songs") },
                    onClick = { menuOpen = false; favoritesStore.toggle(song) }
                )
                DropdownMenuItem(text = { Text("Open in YouTube Music") }, onClick = {
                    menuOpen = false
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/watch?v=${song.videoId}")))
                })
                DropdownMenuItem(text = { Text("Song settings") }, onClick = { menuOpen = false; showSettings = true })
                DropdownMenuItem(text = { Text("Song info") }, onClick = { menuOpen = false; showInfo = true })
                DropdownMenuItem(text = { Text("Share") }, onClick = {
                    menuOpen = false
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "${song.title} — ${song.artist}\nhttps://music.youtube.com/watch?v=${song.videoId}")
                    }
                    context.startActivity(Intent.createChooser(share, "Share song"))
                })
            }
        }
        extraAction?.let {
            Spacer(Modifier.size(6.dp))
            it()
        }
    }
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = IsletColors.Card,
            title = { Text("Song settings") },
            text = {
                Column {
                    Text("Control how this song appears in your Islet library. This does not delete the audio file.")
                    Row(
                        Modifier.fillMaxWidth().padding(top = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Hide from Library", modifier = Modifier.weight(1f))
                        Switch(
                            checked = hiddenFromLibrary,
                            onCheckedChange = { hide ->
                                hiddenFromLibrary = hide
                                val current = songSettings.getStringSet("hidden_songs", emptySet()).orEmpty().toMutableSet()
                                if (hide) current.add(song.videoId) else current.remove(song.videoId)
                                songSettings.edit().putStringSet("hidden_songs", current).apply()
                                YoutubeServices.get(context).localMusic.refresh()
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Done") } }
        )
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            containerColor = IsletColors.Card,
            title = { Text(song.title) },
            text = { Text("Artist: ${song.artist}\nDuration: ${formatDuration(song.durationMs) ?: "Unknown"}\nYouTube ID: ${song.videoId}") },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Close") } }
        )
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
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(28.dp)).background(IsletColors.Card).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(thumbnailUrl, 76, RoundedCornerShape(18.dp))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(creator.ifBlank { null }, "$count tracks").joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.clip(CircleShape).background(IsletColors.Accent).clickable(onClick = onDownloadAll).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, tint = IsletColors.OnAccent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Download all", color = IsletColors.OnAccent, style = MaterialTheme.typography.labelLarge)
        }
        if (truncated) {
            Text(
                "Only the first tracks of this long playlist are shown.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

// endregion

// region Downloads

@Composable
fun DownloadsScreen(
    onMessage: (String) -> Unit,
    onBack: (() -> Unit)?,
    onAddToPlaylist: (YtSong) -> Unit,
    vm: DownloadsViewModel = viewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val message by vm.messages.collectAsStateWithLifecycle()

    LaunchedEffect(message) {
        message?.let {
            onMessage(it)
            vm.clearMessage()
        }
    }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.14f), IsletColors.Midnight), endY = 800f))
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                CircleButton(onClick = onBack, size = 44.dp) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Spacer(Modifier.size(14.dp))
            }
            ScreenTitle("Downloads", Modifier.weight(1f))
            val canClear = state.completed.isNotEmpty() || state.failed.isNotEmpty() || state.cancelled.isNotEmpty()
            if (canClear) SmallPill("Clear history") { vm.clearFinished() }
        }

        if (state.summary.total == 0) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(48.dp), tint = IsletColors.Accent)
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
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }

            if (state.inProgress.isNotEmpty()) {
                item(key = "h_active") { Section("In progress", "Cancel all") { vm.cancelAll() } }
                items(state.inProgress, key = { "a_" + it.videoId }) { record ->
                    DownloadRow(record, onClick = null) {
                        CircleButton(onClick = { vm.cancel(record) }, size = 40.dp) { Icon(Icons.Rounded.Cancel, contentDescription = "Cancel download", modifier = Modifier.size(20.dp)) }
                    }
                }
            }
            if (state.failed.isNotEmpty()) {
                item(key = "h_failed") { Section("Failed", "Retry all") { vm.retryAllFailed() } }
                items(state.failed, key = { "f_" + it.videoId }) { record ->
                    DownloadRow(record, onClick = null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CircleButton(onClick = { vm.retry(record) }, size = 40.dp) { Icon(Icons.Rounded.Refresh, contentDescription = "Retry download", modifier = Modifier.size(20.dp)) }
                            CircleButton(onClick = { vm.remove(record) }, size = 40.dp) { Icon(Icons.Rounded.Close, contentDescription = "Remove from list", modifier = Modifier.size(20.dp)) }
                        }
                    }
                }
            }
            if (state.cancelled.isNotEmpty()) {
                item(key = "h_cancelled") { Section("Cancelled", "Restart all") { vm.retryAllCancelled() } }
                items(state.cancelled, key = { "c_" + it.videoId }) { record ->
                    DownloadRow(record, onClick = null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CircleButton(onClick = { vm.retry(record) }, size = 40.dp) { Icon(Icons.Rounded.Refresh, contentDescription = "Download again", modifier = Modifier.size(20.dp)) }
                            CircleButton(onClick = { vm.remove(record) }, size = 40.dp) { Icon(Icons.Rounded.Close, contentDescription = "Remove from list", modifier = Modifier.size(20.dp)) }
                        }
                    }
                }
            }
            if (state.completed.isNotEmpty()) {
                item(key = "h_done") { Section("Downloaded", null) {} }
                items(state.completed, key = { "d_" + it.videoId }) { record ->
                    DownloadRow(record, onClick = { vm.play(record) }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CircleButton(onClick = { onAddToPlaylist(record.toSong()) }, size = 40.dp) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to playlist", modifier = Modifier.size(20.dp))
                            }
                            CircleButton(onClick = { vm.remove(record) }, size = 40.dp) { Icon(Icons.Rounded.Close, contentDescription = "Remove from list", modifier = Modifier.size(20.dp)) }
                        }
                    }
                }
                item(key = "location_hint") {
                    Text(
                        "Files are saved in Music/Islet. Removing an entry here keeps the file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, actionLabel: String?, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (actionLabel != null) SmallPill(actionLabel, onAction)
    }
}

@Composable
internal fun SmallPill(label: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape).background(IsletColors.CardHigh).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp)
    ) { Text(label, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun DownloadRow(record: DownloadRecord, onClick: (() -> Unit)?, trailing: @Composable () -> Unit) {
    val base = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(24.dp)).background(IsletColors.Card)
    Column((if (onClick != null) base.clickable(onClick = onClick) else base).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(record.thumbnailUrl, 52, RoundedCornerShape(14.dp))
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
            Spacer(Modifier.height(10.dp))
            if (record.percent > 0) {
                LinearProgressIndicator(
                    progress = { record.percent / 100f },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = IsletColors.Accent,
                    trackColor = IsletColors.CardHigh,
                    strokeCap = StrokeCap.Round
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = IsletColors.Accent,
                    trackColor = IsletColors.CardHigh,
                    strokeCap = StrokeCap.Round
                )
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

/** A cover. [model] is an https address, a File, a song's own picture, or null for the placeholder. A picture that can't be read shows the placeholder too. */
@Composable
internal fun Cover(model: Any?, sizeDp: Int, shape: Shape = RoundedCornerShape(12.dp)) {
    var failed by remember(model) { mutableStateOf(false) }
    val empty = failed || model == null || (model is String && model.isBlank())
    if (empty) {
        Box(
            Modifier.size(sizeDp.dp).clip(shape).background(IsletColors.CardHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = IsletColors.TextDim, modifier = Modifier.size((sizeDp * 0.5f).dp))
        }
    } else {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onError = { failed = true },
            modifier = Modifier.size(sizeDp.dp).clip(shape)
        )
    }
}

/** A saved song's cover: a file on the phone if there is one, otherwise its address. */
internal fun coverModel(artwork: String?): Any? = artwork?.let { if (it.startsWith("/")) java.io.File(it) else it }

@Composable
internal fun Centered(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun formatDuration(ms: Long): String? {
    if (ms <= 0) return null
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

/** A one-line text box in a dialog, for naming or renaming a playlist. */
@Composable
internal fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IsletColors.Card,
        shape = RoundedCornerShape(32.dp),
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                singleLine = true,
                label = { Text("Name") }
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim()) }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// endregion
