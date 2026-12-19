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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Badge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.youtube.LocalAlbum
import com.islet.android.youtube.LocalArtist
import com.islet.android.youtube.LocalMusicRepository
import com.islet.android.youtube.LocalSong
import com.islet.android.youtube.LocalSongs
import com.islet.android.youtube.SongSort
import com.islet.android.youtube.SortKey
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtSong
import kotlinx.coroutines.launch

/** The Library sections, in the order of the chips. */
object LibrarySection {
    const val SONGS = 0
    const val PLAYLISTS = 1
    const val ALBUMS = 2
    const val ARTISTS = 3
    const val FAVORITES = 4
    const val FOLDERS = 5
    const val GENRES = 6
}

// region Library

/**
 * The Library: Songs, Playlists, Albums and Artists. The Downloads page and the Settings are
 * reached with the two round buttons at the top right.
 */
@Composable
fun LibraryScreen(
    section: Int,
    onSectionChange: (Int) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWrapped: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    onMessage: (String) -> Unit,
    vm: LibraryViewModel = viewModel()
) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val active by vm.activeDownloads.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.16f), IsletColors.Midnight), endY = 800f))
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle("Library", Modifier.weight(1f))
            CircleButton(onClick = onOpenDownloads, size = 48.dp) {
                BadgedBox(badge = { if (active > 0) Badge { Text("$active") } }) {
                    Icon(Icons.Rounded.Download, contentDescription = "Downloads")
                }
            }
            Spacer(Modifier.size(10.dp))
            CircleButton(onClick = onOpenWrapped, size = 48.dp) {
                Icon(Icons.Rounded.BarChart, contentDescription = "Listening recap")
            }
            Spacer(Modifier.size(10.dp))
            CircleButton(onClick = onOpenSettings, size = 48.dp) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings")
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { PillChip("Songs", section == LibrarySection.SONGS, { onSectionChange(LibrarySection.SONGS) }) }
            item { PillChip("Playlists", section == LibrarySection.PLAYLISTS, { onSectionChange(LibrarySection.PLAYLISTS) }) }
            item { PillChip("Albums", section == LibrarySection.ALBUMS, { onSectionChange(LibrarySection.ALBUMS) }) }
            item { PillChip("Artists", section == LibrarySection.ARTISTS, { onSectionChange(LibrarySection.ARTISTS) }) }
            item { PillChip("Liked", section == LibrarySection.FAVORITES, { onSectionChange(LibrarySection.FAVORITES) }) }
            item { PillChip("Folders", section == LibrarySection.FOLDERS, { onSectionChange(LibrarySection.FOLDERS) }) }
            item { PillChip("Genres", section == LibrarySection.GENRES, { onSectionChange(LibrarySection.GENRES) }) }
        }

        // The content sits in a big rounded panel
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(IsletColors.Surface)
        ) {
            when (section) {
                LibrarySection.SONGS -> SongsPanel(vm, onOpenSearch, onAddToPlaylist, onMessage)
                LibrarySection.PLAYLISTS -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
                    item(key = "new") {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            AccentPill("New playlist", Icons.Rounded.Add) { creating = true }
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
                            PlaylistRow(playlist, onClick = { onOpenPlaylist(playlist.id) })
                        }
                    }
                }
                LibrarySection.ALBUMS -> AlbumsPanel(vm, onOpenAlbum)
                LibrarySection.ARTISTS -> ArtistsPanel(vm, onOpenArtist)
                LibrarySection.FOLDERS -> FoldersPanel(vm)
                LibrarySection.GENRES -> GenresPanel(vm)
                else -> FavoritesPanel(vm, onAddToPlaylist, onMessage)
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
    vm: LibraryViewModel,
    onOpenSearch: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    onMessage: (String) -> Unit
) {
    val state by vm.local.collectAsStateWithLifecycle()
    val songs by vm.songs.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val player = YoutubeServices.get(LocalContext.current).player
    val now by player.now.collectAsStateWithLifecycle()
    val audio = rememberAudioPermission(onResult = { vm.refreshLocal() })
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var sortOpen by remember { mutableStateOf(false) }

    when (val current = state) {
        LocalMusicRepository.State.Loading -> LoadingBlock()
        is LocalMusicRepository.State.Failed -> ErrorBlock(current.message) { vm.refreshLocal() }
        is LocalMusicRepository.State.Ready -> {
            if (current.songs.isEmpty()) {
                if (current.limited) AudioPermissionPrompt(audio) else EmptySongs(onOpenSearch)
            } else {
                // Items above the songs, so the locate button knows where the list really starts
                val headerItems = if (current.limited) 2 else 1
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
                    if (current.limited) {
                        item(key = "permission") { AudioPermissionCard(audio, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                    }
                    item(key = "actions") {
                        Column {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SoftPill("Shuffle", Icons.Rounded.Shuffle) { vm.playLocal(songs.shuffled(), 0) }
                                Spacer(Modifier.weight(1f))
                                // Jump to the song that is playing
                                CircleButton(onClick = {
                                    val index = songs.indexOfFirst { it.key == now?.videoId }
                                    if (index >= 0) scope.launch { listState.animateScrollToItem(index + headerItems) }
                                    else onMessage("Nothing from your saved songs is playing")
                                }, size = 48.dp) {
                                    Icon(Icons.Rounded.MyLocation, contentDescription = "Show the song that is playing")
                                }
                            }
                            // The sort order, with its name on the button
                            Row(
                                Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${songs.size} ${if (songs.size == 1) "song" else "songs"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Box {
                                    SoftPill("Sort: ${sort.short}", Icons.AutoMirrored.Rounded.Sort) { sortOpen = true }
                                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                                        Text("Sort by", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                                        SortKey.entries.forEach { option ->
                                            DropdownMenuItem(
                                                text = { Text(option.label) },
                                                trailingIcon = { if (option == sort.key) Icon(Icons.Rounded.Check, contentDescription = "Selected") },
                                                onClick = {
                                                    vm.setSort(SongSort.of(option, sort.ascending))
                                                    sortOpen = false
                                                    scope.launch { listState.scrollToItem(0) }
                                                }
                                            )
                                        }
                                        HorizontalDivider()
                                        listOf(true to "Ascending", false to "Descending").forEach { (ascending, label) ->
                                            DropdownMenuItem(
                                                text = { Text(label) },
                                                trailingIcon = { if (ascending == sort.ascending) Icon(Icons.Rounded.Check, contentDescription = "Selected") },
                                                onClick = {
                                                    vm.setSort(SongSort.of(sort.key, ascending))
                                                    sortOpen = false
                                                    scope.launch { listState.scrollToItem(0) }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    items(songs, key = { it.key }) { song ->
                        LocalSongRow(
                            song = song,
                            isCurrent = song.key == now?.videoId,
                            onClick = { vm.playLocal(songs, songs.indexOf(song)) },
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoritesPanel(
    vm: LibraryViewModel,
    onAddToPlaylist: (YtSong) -> Unit,
    onMessage: (String) -> Unit
) {
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    if (favorites.isEmpty()) {
        Centered("Songs you like from YouTube Music will appear here.")
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            itemsIndexed(favorites, key = { _, song -> song.videoId }) { index, song ->
                SongRow(
                    song = song,
                    record = downloads[song.videoId],
                    onClick = { vm.play(favorites, index) },
                    onDownload = { onMessage(vm.download(song)) },
                    onAddToPlaylist = { onAddToPlaylist(song) }
                )
            }
        }
    }
}

@Composable
private fun AlbumsPanel(vm: LibraryViewModel, onOpen: (String) -> Unit) {
    val state by vm.local.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    when (val current = state) {
        LocalMusicRepository.State.Loading -> LoadingBlock()
        is LocalMusicRepository.State.Failed -> ErrorBlock(current.message) { vm.refreshLocal() }
        is LocalMusicRepository.State.Ready ->
            if (albums.isEmpty()) {
                Centered("Albums of the songs you download show up here.")
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
                    items(albums, key = { "al_" + it.name }) { album -> AlbumRow(album) { onOpen(album.name) } }
                }
            }
    }
}

@Composable
private fun ArtistsPanel(vm: LibraryViewModel, onOpen: (String) -> Unit) {
    val state by vm.local.collectAsStateWithLifecycle()
    val artists by vm.artists.collectAsStateWithLifecycle()
    when (val current = state) {
        LocalMusicRepository.State.Loading -> LoadingBlock()
        is LocalMusicRepository.State.Failed -> ErrorBlock(current.message) { vm.refreshLocal() }
        is LocalMusicRepository.State.Ready ->
            if (artists.isEmpty()) {
                Centered("Artists of the songs you download show up here.")
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
                    items(artists, key = { "ar_" + it.name }) { artist -> ArtistRow(artist) { onOpen(artist.name) } }
                }
            }
    }
}

@Composable
private fun AlbumRow(album: LocalAlbum, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(album.cover, 56, RoundedCornerShape(16.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${album.artist} · ${album.songs.size} ${if (album.songs.size == 1) "song" else "songs"}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ArtistRow(artist: LocalArtist, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(artist.cover, 56, CircleShape)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(artist.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${artist.songs.size} ${if (artist.songs.size == 1) "song" else "songs"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// endregion

// region A song, and what to show instead of songs

/** A saved song as a rounded card. [isCurrent] marks the one that is playing. */
@Composable
internal fun LocalSongRow(
    song: LocalSong,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(song.cover, 56, RoundedCornerShape(16.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) IsletColors.Accent else IsletColors.Text
            )
            Text(
                listOfNotNull(song.artistLabel, formatDuration(song.durationMs)).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isCurrent) {
            PlayingBars(playing = true, color = IsletColors.Accent)
            Spacer(Modifier.size(8.dp))
        }
        SongMenu(song, onAddToPlaylist)
    }
}

/** The three-dot button. Only songs that came from YouTube can go in a playlist. */
@Composable
internal fun SongMenu(song: LocalSong, onAddToPlaylist: (YtSong) -> Unit, size: Int = 40) {
    val context = LocalContext.current
    val player = remember(context) { YoutubeServices.get(context).player }
    val favoritesStore = remember(context) { YoutubeServices.get(context).favorites }
    val likedSongs by favoritesStore.songs.collectAsStateWithLifecycle()
    val yt = song.videoId?.let { YtSong(it, song.title, song.artist, song.artwork?.takeIf { a -> a.startsWith("http") }, song.durationMs) }
    var open by remember { mutableStateOf(false) }
    var showInfo by remember(song.key) { mutableStateOf(false) }
    var showSettings by remember(song.key) { mutableStateOf(false) }
    val songSettings = remember(song.key) { context.getSharedPreferences("islet_song_settings", android.content.Context.MODE_PRIVATE) }
    var hiddenFromLibrary by remember(song.key) { mutableStateOf(songSettings.getStringSet("hidden_songs", emptySet())?.contains(song.key) == true) }
    Box {
        CircleButton(onClick = { open = true }, size = size.dp) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "More options", modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Play next") }, onClick = {
                open = false
                if (yt != null) player.playNext(yt) else player.playNextLocal(song)
            })
            DropdownMenuItem(text = { Text("Add to queue") }, onClick = {
                open = false
                if (yt != null) player.addToQueue(yt) else player.addLocalToQueue(song)
            })
            DropdownMenuItem(
                text = { Text("Add to playlist") },
                enabled = yt != null,
                onClick = { open = false; yt?.let(onAddToPlaylist) }
            )
            if (yt != null) {
                val liked = likedSongs.any { it.videoId == yt.videoId }
                DropdownMenuItem(
                    text = { Text(if (liked) "Remove from liked songs" else "Add to liked songs") },
                    onClick = { open = false; favoritesStore.toggle(yt) }
                )
            }
            if (yt != null) {
                DropdownMenuItem(text = { Text("Open in YouTube Music") }, onClick = {
                    open = false
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/watch?v=${yt.videoId}")))
                })
            }
            DropdownMenuItem(text = { Text("Song settings") }, onClick = { open = false; showSettings = true })
            DropdownMenuItem(text = { Text("Song info") }, onClick = { open = false; showInfo = true })
            DropdownMenuItem(text = { Text("Share") }, onClick = {
                open = false
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "${song.title} — ${song.artist}\n${song.uri}")
                }
                context.startActivity(Intent.createChooser(share, "Share song"))
            })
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
                                if (hide) current.add(song.key) else current.remove(song.key)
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
            text = { Text("Artist: ${song.artistLabel}\nAlbum: ${song.albumLabel}\nDuration: ${formatDuration(song.durationMs) ?: "Unknown"}\nFile: ${song.uri}") },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Close") } }
        )
    }
}

@Composable
internal fun LoadingBlock() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = IsletColors.Accent) }
}

@Composable
internal fun ErrorBlock(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Rounded.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(40.dp))
        Spacer(Modifier.size(12.dp))
        Text("Couldn't read your songs", style = MaterialTheme.typography.titleMedium)
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.size(16.dp))
        SmallPill("Try again", onRetry)
    }
}

@Composable
internal fun EmptySongs(onOpenSearch: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Rounded.Download, contentDescription = null, tint = IsletColors.Accent, modifier = Modifier.size(48.dp))
        Spacer(Modifier.size(12.dp))
        Text("No saved songs yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Songs you download from YouTube Music show up here, and play without internet.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.size(16.dp))
        AccentPill("Search YouTube Music", Icons.Rounded.Search, onOpenSearch)
    }
}

// endregion

// region An album or an artist

/** The songs of one album or artist. */
@Composable
fun CollectionScreen(
    title: String,
    subtitle: String,
    songs: List<LocalSong>,
    onBack: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    vm: LibraryViewModel = viewModel()
) {
    val player = YoutubeServices.get(LocalContext.current).player
    val now by player.now.collectAsStateWithLifecycle()

    if (songs.isEmpty()) {
        // Everything in it was deleted
        LaunchedEffect(Unit) { onBack() }
        return
    }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.14f), IsletColors.Midnight), endY = 800f))
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleButton(onClick = onBack, size = 44.dp) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentPill("Play", Icons.Rounded.PlayArrow) { vm.playLocal(songs, 0) }
            SoftPill("Shuffle", Icons.Rounded.Shuffle) { vm.playLocal(songs.shuffled(), 0) }
        }
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(IsletColors.Surface)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
                items(songs, key = { it.key }) { song ->
                    LocalSongRow(
                        song = song,
                        isCurrent = song.key == now?.videoId,
                        onClick = { vm.playLocal(songs, songs.indexOf(song)) },
                        onAddToPlaylist = onAddToPlaylist
                    )
                }
            }
        }
    }
}

// endregion
