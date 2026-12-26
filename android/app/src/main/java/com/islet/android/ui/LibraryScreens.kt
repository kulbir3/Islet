package com.islet.android.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.islet.android.youtube.YoutubeServices
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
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
import com.islet.android.youtube.Playlist
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.toSong

// region Library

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
internal fun PlaylistRow(playlist: Playlist, onClick: () -> Unit) {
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
    var adding by remember { mutableStateOf(false) }
    val appContext = LocalContext.current

    if (playlist == null) {
        // Deleted, or never existed
        LaunchedEffect(Unit) { onBack() }
        return
    }

    if (adding) {
        SongPickerSheet(
            alreadyIn = playlist.tracks.map { it.videoId }.toSet(),
            onDismiss = { adding = false },
            onConfirm = { songs ->
                adding = false
                val added = YoutubeServices.get(appContext).playlists.add(playlist.id, songs)
                onMessage(if (added == 1) "Added 1 song" else "Added $added songs")
            }
        )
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
                    DropdownMenuItem(text = { Text("Sort by title") }, onClick = { menuOpen = false; vm.sortPlaylist(playlist.id, false) })
                    DropdownMenuItem(text = { Text("Sort by artist") }, onClick = { menuOpen = false; vm.sortPlaylist(playlist.id, true) })
                    DropdownMenuItem(text = { Text("Sort by duration") }, onClick = { menuOpen = false; vm.sortPlaylistByDuration(playlist.id) })
                    DropdownMenuItem(text = { Text("Remove duplicates") }, onClick = { menuOpen = false; vm.removePlaylistDuplicates(playlist.id) })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; renaming = true })
                    DropdownMenuItem(text = { Text("Delete playlist") }, onClick = { menuOpen = false; deleting = true })
                }
            }
        }

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AccentPill("Play", Icons.Rounded.PlayArrow) { if (playlist.tracks.isNotEmpty()) vm.play(playlist.tracks, 0) }
            SoftPill("Shuffle", Icons.Rounded.Shuffle) { if (playlist.tracks.isNotEmpty()) vm.play(playlist.tracks.shuffled(), 0) }
            SoftPill("Add songs", Icons.Rounded.Add) { adding = true }
            SoftPill("Download", Icons.Rounded.Download) {
                // Songs that are already on the phone have nothing to download
                val online = playlist.tracks.filter { it.localUri == null }
                if (online.isNotEmpty()) vm.downloadAll(online, onMessage)
            }
        }

        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(IsletColors.Surface)
        ) {
            if (playlist.tracks.isEmpty()) {
                Centered("This playlist is empty. Tap Add songs, or use the playlist button next to a song.")
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp + LocalBarClearance.current)) {
                    items(playlist.tracks.size, key = { playlist.tracks[it].videoId }) { index ->
                        val song = playlist.tracks[index]
                        SongRow(
                            song = song,
                            record = downloads[song.videoId],
                            onClick = { vm.play(playlist.tracks, index) },
                            onDownload = { onMessage(vm.download(song)) },
                            onAddToPlaylist = { onAddToPlaylist(song) },
                            extraAction = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircleButton(
                                        onClick = { vm.movePlaylistSong(playlist.id, index, (index - 1).coerceAtLeast(0)) },
                                        size = 34.dp,
                                        container = IsletColors.CardHigh
                                    ) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up", modifier = Modifier.size(20.dp)) }
                                    Spacer(Modifier.size(4.dp))
                                    CircleButton(
                                        onClick = { vm.movePlaylistSong(playlist.id, index, (index + 1).coerceAtMost(playlist.tracks.lastIndex)) },
                                        size = 34.dp,
                                        container = IsletColors.CardHigh
                                    ) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down", modifier = Modifier.size(20.dp)) }
                                    Spacer(Modifier.size(4.dp))
                                    CircleButton(onClick = { vm.removeFromPlaylist(playlist.id, song.videoId) }, size = 34.dp) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove from playlist", modifier = Modifier.size(18.dp))
                                    }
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
