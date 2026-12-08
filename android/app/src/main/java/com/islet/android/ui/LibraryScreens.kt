package com.islet.android.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.youtube.DownloadRecord
import com.islet.android.youtube.Playlist
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.toSong

// region Library

/** How the songs in the Library are ordered. */
enum class SongSort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    TITLE("Name"),
    ARTIST("Artist"),
    LONGEST("Longest first")
}

/** Sorts the saved songs the way the Library's sort button was last set to. */
internal fun List<DownloadRecord>.sortedFor(sort: SongSort): List<DownloadRecord> = when (sort) {
    SongSort.NEWEST -> sortedByDescending { it.updatedAt }
    SongSort.OLDEST -> sortedBy { it.updatedAt }
    SongSort.TITLE -> sortedBy { it.title.lowercase() }
    SongSort.ARTIST -> sortedBy { it.artist.lowercase() }
    SongSort.LONGEST -> sortedByDescending { it.durationMs }
}

@Composable
fun LibraryScreen(
    onOpenPlaylist: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    needsAudioAccess: Boolean = false,
    onAllowAudio: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    vm: LibraryViewModel = viewModel()
) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val songs by vm.downloadedSongs.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val active by vm.activeDownloads.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableIntStateOf(0) } // 0 songs, 1 playlists
    var sort by rememberSaveable { mutableStateOf(SongSort.NEWEST) }
    var creating by remember { mutableStateOf(false) }
    val ordered = remember(songs, sort) { songs.sortedFor(sort) }

    Column(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.16f), IsletColors.Midnight), endY = 800f)
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ScreenTitle("Library", Modifier.weight(1f))
            // The way to the Downloads page
            CircleButton(onClick = onOpenDownloads, size = 48.dp) {
                BadgedBox(badge = { if (active > 0) Badge { Text("$active") } }) {
                    Icon(Icons.Rounded.Download, contentDescription = "Downloads")
                }
            }
            Spacer(Modifier.size(8.dp))
            // Settings live here now
            CircleButton(onClick = onOpenSettings, size = 48.dp) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings")
            }
        }

        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PillChip("Songs", selected = section == 0, onClick = { section = 0 })
            PillChip("Playlists", selected = section == 1, onClick = { section = 1 })
        }

        // The content sits in a big rounded panel, like in PixelPlay
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(IsletColors.Surface)
        ) {
            if (section == 0) {
                SongsPanel(
                    songs = ordered,
                    downloads = downloads,
                    needsAudioAccess = needsAudioAccess,
                    onAllowAudio = onAllowAudio,
                    onOpenSettings = onOpenAppSettings,
                    sort = sort,
                    onSort = { sort = it },
                    onPlay = { index -> vm.play(ordered.map { it.toSong() }, index) },
                    onShuffle = { if (ordered.isNotEmpty()) vm.play(ordered.shuffled().map { it.toSong() }, 0) },
                    onAddToPlaylist = onAddToPlaylist
                )
            } else {
                PlaylistsPanel(playlists = playlists, onCreate = { creating = true }, onOpen = onOpenPlaylist)
            }
        }
    }

    if (creating) {
        NameDialog(
            title = "New playlist",
            initial = "",
            confirmLabel = "Create",
            onConfirm = {
                vm.createPlaylist(it)
                creating = false
            },
            onDismiss = { creating = false }
        )
    }
}

@Composable
private fun SongsPanel(
    songs: List<DownloadRecord>,
    downloads: Map<String, DownloadRecord>,
    needsAudioAccess: Boolean,
    onAllowAudio: () -> Unit,
    onOpenSettings: () -> Unit,
    sort: SongSort,
    onSort: (SongSort) -> Unit,
    onPlay: (Int) -> Unit,
    onShuffle: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit
) {
    var sortMenu by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
        item(key = "bar") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (songs.isNotEmpty()) {
                    AccentPill("Play all", Icons.Rounded.PlayArrow) { onPlay(0) }
                    Spacer(Modifier.size(8.dp))
                    SoftPill("Shuffle", Icons.Rounded.Shuffle) { onShuffle() }
                }
                Spacer(Modifier.weight(1f))
                Box {
                    CircleButton(onClick = { sortMenu = true }, size = 48.dp) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort songs", modifier = Modifier.size(22.dp))
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        SongSort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    sortMenu = false
                                    onSort(option)
                                },
                                trailingIcon = {
                                    if (option == sort) Icon(Icons.Rounded.Check, contentDescription = null)
                                }
                            )
                        }
                    }
                }
            }
        }
        if (needsAudioAccess) {
            item(key = "audio_access") {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    AudioAccessCard(onAllow = onAllowAudio, onOpenSettings = onOpenSettings)
                }
            }
        }

        if (songs.isNotEmpty()) {
            item(key = "count") {
                Text(
                    "${songs.size} songs · ${sort.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 4.dp)
                )
            }
        }

        if (songs.isEmpty()) {
            item(key = "empty") {
                Text(
                    "Allow access to the music on your phone to see the songs that are already there, or download one from YouTube Music.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                )
            }
        } else {
            itemsIndexed(songs, key = { _, record -> "s_" + record.videoId }) { index, record ->
                SongRow(
                    song = record.toSong(),
                    // The row itself is already on the phone, so it shows as downloaded
                    record = downloads[record.videoId] ?: record,
                    onClick = { onPlay(index) },
                    onDownload = {},
                    onAddToPlaylist = { onAddToPlaylist(record.toSong()) }
                )
            }
        }
    }
}

@Composable
private fun PlaylistsPanel(playlists: List<Playlist>, onCreate: () -> Unit, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
        item(key = "new") {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                AccentPill("New playlist", Icons.Rounded.Add) { onCreate() }
            }
        }
        if (playlists.isEmpty()) {
            item(key = "empty") {
                Text(
                    "Make a playlist, then add songs with the playlist button next to any song.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                )
            }
        } else {
            items(playlists, key = { "p_" + it.id }) { playlist ->
                PlaylistRow(playlist, onClick = { onOpen(playlist.id) })
            }
        }
    }
}

@Composable
internal fun AccentPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(IsletColors.Accent).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = IsletColors.OnAccent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(label, color = IsletColors.OnAccent, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun SoftPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(IsletColors.CardHigh).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PlaylistRow(playlist: Playlist, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(playlist.tracks.firstOrNull()?.thumbnailUrl, 56, RoundedCornerShape(16.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (playlist.tracks.size == 1) "1 song" else "${playlist.tracks.size} songs",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// endregion

// region One playlist

@Composable
fun PlaylistScreen(
    id: String,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    vm: LibraryViewModel = viewModel()
) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val playlist = playlists.firstOrNull { it.id == id }

    var menuOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    if (playlist == null) {
        // Deleted, or never existed
        LaunchedEffect(Unit) { onBack() }
        return
    }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.14f), IsletColors.Midnight), endY = 800f))
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleButton(onClick = onBack, size = 44.dp) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Spacer(Modifier.size(14.dp))
            Text(
                playlist.name,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box {
                CircleButton(onClick = { menuOpen = true }, size = 44.dp) { Icon(Icons.Rounded.MoreVert, contentDescription = "More options") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; renaming = true })
                    DropdownMenuItem(text = { Text("Delete playlist") }, onClick = { menuOpen = false; deleting = true })
                }
            }
        }

        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentPill("Play", Icons.Rounded.PlayArrow) { if (playlist.tracks.isNotEmpty()) vm.play(playlist.tracks, 0) }
            SoftPill("Shuffle", Icons.Rounded.Shuffle) { if (playlist.tracks.isNotEmpty()) vm.play(playlist.tracks.shuffled(), 0) }
            SoftPill("Download", Icons.Rounded.Download) { if (playlist.tracks.isNotEmpty()) vm.downloadAll(playlist.tracks, onMessage) }
        }

        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(IsletColors.Surface)
        ) {
            if (playlist.tracks.isEmpty()) {
                Centered("This playlist is empty. Use the playlist button next to a song to add it.")
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp)) {
                    items(playlist.tracks.size, key = { playlist.tracks[it].videoId }) { index ->
                        val song = playlist.tracks[index]
                        SongRow(
                            song = song,
                            record = downloads[song.videoId],
                            onClick = { vm.play(playlist.tracks, index) },
                            onDownload = { onMessage(vm.download(song)) },
                            onAddToPlaylist = { onAddToPlaylist(song) },
                            extraAction = {
                                CircleButton(onClick = { vm.removeFromPlaylist(playlist.id, song.videoId) }, size = 40.dp) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove from playlist", modifier = Modifier.size(20.dp))
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (renaming) {
        NameDialog(
            title = "Rename playlist",
            initial = playlist.name,
            confirmLabel = "Rename",
            onConfirm = {
                vm.rename(playlist.id, it)
                renaming = false
            },
            onDismiss = { renaming = false }
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            containerColor = IsletColors.Card,
            shape = RoundedCornerShape(32.dp),
            title = { Text("Delete \"${playlist.name}\"?") },
            text = { Text("The songs themselves are not deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    vm.delete(playlist.id)
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } }
        )
    }
}

// endregion

// region Add to playlist

@Composable
fun AddToPlaylistDialog(
    song: YtSong,
    playlists: List<Playlist>,
    onPick: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(playlists.isEmpty()) }
    var name by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IsletColors.Card,
        shape = RoundedCornerShape(32.dp),
        title = { Text(if (creating) "New playlist" else "Add to playlist") },
        text = {
            if (creating) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    singleLine = true,
                    label = { Text("Name") }
                )
            } else {
                Column {
                    Text(
                        song.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    LazyColumn(Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(playlists, key = { it.id }) { playlist ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(IsletColors.CardHigh)
                                    .clickable { onPick(playlist) }.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(
                                    "${playlist.tracks.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name.trim()) }) { Text("Create and add") }
            } else {
                TextButton(onClick = { creating = true }) { Text("New playlist") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// endregion
