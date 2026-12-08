package com.islet.android.ui

import android.net.Uri
import android.util.Size
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.islet.android.R
import com.islet.android.youtube.DownloadRecord
import com.islet.android.youtube.DownloadState
import com.islet.android.youtube.Playlist
import com.islet.android.youtube.YtAlbum
import com.islet.android.youtube.YtArtist
import com.islet.android.youtube.YtSearchResults
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.toSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// region YouTube Music

/** The tabs across the top of the search results. */
private enum class SearchTab(val label: String) {
    ALL("All"), SONGS("Songs"), VIDEOS("Videos"), ALBUMS("Albums"), ARTISTS("Artists"), PLAYLISTS("Playlists")
}

/**
 * YouTube Music: the home rows while the box is empty, and the results for what is typed in it.
 * Every row scrolls sideways.
 */
@Composable
fun YoutubeMusicScreen(
    onMessage: (String) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    onOpenArtist: (YtArtist) -> Unit,
    onOpenAlbum: (YtAlbum) -> Unit,
    onOpenOwnPlaylist: (String) -> Unit,
    onOpenPlaylistLink: (String) -> Unit,
    vm: SearchViewModel = viewModel()
) {
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    var tab by rememberSaveable { mutableStateOf(SearchTab.ALL) }
    val link = vm.playlistLink

    // A pasted playlist link is not a search: it opens its own page
    LaunchedEffect(link) {
        if (link != null) {
            onOpenPlaylistLink(link)
            vm.consumePlaylistLink()
        }
    }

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
            placeholder = { Text("Search songs, albums, artists, or paste a playlist link") },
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

        if (vm.query.isBlank()) {
            YtHomeRows(
                downloads = downloads,
                onPlay = vm::play,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
                onOpenOwnPlaylist = onOpenOwnPlaylist
            )
            return@Column
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SearchTab.entries.toList(), key = { it.name }) { option ->
                PillChip(option.label, selected = option == tab, onClick = { tab = option })
            }
        }

        when (val ui = vm.ui) {
            SearchUi.Idle -> Centered("Search songs, videos, albums, artists and playlists.")
            SearchUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = IsletColors.Accent) }
            is SearchUi.Error -> Centered(ui.message)
            is SearchUi.Results -> ResultsView(
                results = ui.results,
                tab = tab,
                downloads = downloads,
                onShowTab = { tab = it },
                onPlay = vm::play,
                onDownload = { onMessage(vm.download(it)) },
                onAddToPlaylist = onAddToPlaylist,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum
            )
        }
    }
}

/** The home rows of YouTube Music, each one a shelf that scrolls sideways. */
@Composable
private fun YtHomeRows(
    downloads: Map<String, DownloadRecord>,
    onPlay: (List<YtSong>, Int) -> Unit,
    onOpenArtist: (YtArtist) -> Unit,
    onOpenAlbum: (YtAlbum) -> Unit,
    onOpenOwnPlaylist: (String) -> Unit,
    vm: YtHomeViewModel = viewModel()
) {
    val ui by vm.state.collectAsStateWithLifecycle()

    if (ui.shelves.isEmpty()) {
        if (ui.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IsletColors.Accent)
            }
        } else {
            Centered("Nothing to show yet. Search for a song to get started.")
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
        items(ui.shelves, key = { it.title }) { shelf ->
            YtShelfRow(
                shelf = shelf,
                downloads = downloads,
                onPlaySongs = onPlay,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
                onOpenOwnPlaylist = onOpenOwnPlaylist
            )
        }
        if (ui.loading) {
            item(key = "more_loading") {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = IsletColors.Accent, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                }
            }
        }
    }
}

/** The results of one search: everything in the All tab, one list for any other tab. */
@Composable
private fun ResultsView(
    results: YtSearchResults,
    tab: SearchTab,
    downloads: Map<String, DownloadRecord>,
    onShowTab: (SearchTab) -> Unit,
    onPlay: (List<YtSong>, Int) -> Unit,
    onDownload: (YtSong) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    onOpenArtist: (YtArtist) -> Unit,
    onOpenAlbum: (YtAlbum) -> Unit
) {
    if (results.isEmpty) {
        Centered("Nothing found. Try another spelling, or paste a playlist link.")
        return
    }

    when (tab) {
        SearchTab.ALL -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
            if (results.songs.isNotEmpty()) {
                item(key = "songs") {
                    YtShelfRow(
                        shelf = YtShelf.SongsShelf("Songs", results.songs.take(12)),
                        downloads = downloads,
                        onPlaySongs = onPlay,
                        onShowAll = { onShowTab(SearchTab.SONGS) },
                        trailing = {
                            CircleButton(onClick = { onPlay(results.songs.shuffled(), 0) }, size = 40.dp) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle songs", modifier = Modifier.size(20.dp))
                            }
                        }
                    )
                }
            }
            if (results.videos.isNotEmpty()) {
                item(key = "videos") {
                    YtShelfRow(
                        shelf = YtShelf.SongsShelf("Videos", results.videos.take(12)),
                        downloads = downloads,
                        onPlaySongs = onPlay,
                        onShowAll = { onShowTab(SearchTab.VIDEOS) }
                    )
                }
            }
            if (results.albums.isNotEmpty()) {
                item(key = "albums") {
                    YtShelfRow(
                        shelf = YtShelf.AlbumsShelf("Albums", results.albums),
                        downloads = downloads,
                        onShowAll = { onShowTab(SearchTab.ALBUMS) },
                        onOpenAlbum = onOpenAlbum
                    )
                }
            }
            if (results.artists.isNotEmpty()) {
                item(key = "artists") {
                    YtShelfRow(
                        shelf = YtShelf.ArtistsShelf("Artists", results.artists),
                        downloads = downloads,
                        onShowAll = { onShowTab(SearchTab.ARTISTS) },
                        onOpenArtist = onOpenArtist
                    )
                }
            }
            if (results.playlists.isNotEmpty()) {
                item(key = "playlists") {
                    YtShelfRow(
                        shelf = YtShelf.AlbumsShelf("Playlists", results.playlists, isPlaylist = true),
                        downloads = downloads,
                        onShowAll = { onShowTab(SearchTab.PLAYLISTS) },
                        onOpenAlbum = onOpenAlbum
                    )
                }
            }
        }
        SearchTab.SONGS -> SongList(
            songs = results.songs,
            downloads = downloads,
            header = null,
            onPlay = { index -> onPlay(results.songs, index) },
            onDownload = onDownload,
            onAddToPlaylist = onAddToPlaylist
        )
        SearchTab.VIDEOS -> SongList(
            songs = results.videos,
            downloads = downloads,
            header = null,
            onPlay = { index -> onPlay(results.videos, index) },
            onDownload = onDownload,
            onAddToPlaylist = onAddToPlaylist
        )
        SearchTab.ALBUMS -> YtAlbumList(results.albums, isPlaylist = false, onOpen = onOpenAlbum)
        SearchTab.ARTISTS -> YtArtistList(results.artists, onOpen = onOpenArtist)
        SearchTab.PLAYLISTS -> YtAlbumList(results.playlists, isPlaylist = true, onOpen = onOpenAlbum)
    }
}

@Composable
internal fun SongList(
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
        extraAction?.let {
            Spacer(Modifier.size(6.dp))
            it()
        }
    }
}

@Composable
internal fun PlaylistHeader(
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

// region Shelves and cards

/**
 * One row on the home or search page: a title, an optional action, and the cards scrolling
 * sideways under it.
 */
@Composable
internal fun YtShelfRow(
    shelf: YtShelf,
    downloads: Map<String, DownloadRecord> = emptyMap(),
    onShowAll: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onPlaySongs: (List<YtSong>, Int) -> Unit = { _, _ -> },
    onOpenArtist: (YtArtist) -> Unit = {},
    onOpenAlbum: (YtAlbum) -> Unit = {},
    onOpenOwnPlaylist: (String) -> Unit = {}
) {
    Column(Modifier.fillMaxWidth()) {
        ShelfHeader(shelf.title, onShowAll = onShowAll, trailing = trailing)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (shelf) {
                is YtShelf.SongsShelf -> itemsIndexed(shelf.songs, key = { _, song -> song.videoId }) { index, song ->
                    SongCard(song, downloads[song.videoId]) { onPlaySongs(shelf.songs, index) }
                }
                is YtShelf.AlbumsShelf -> items(shelf.albums, key = { it.id }) { album ->
                    YtAlbumCard(album, shelf.isPlaylist) { onOpenAlbum(album) }
                }
                is YtShelf.ArtistsShelf -> items(shelf.artists, key = { it.channelUrl ?: it.name }) { artist ->
                    YtArtistCard(artist) { onOpenArtist(artist) }
                }
                is YtShelf.PlaylistsShelf -> items(shelf.playlists, key = { it.id }) { playlist ->
                    OwnPlaylistCard(playlist) { onOpenOwnPlaylist(playlist.id) }
                }
            }
        }
    }
}

@Composable
private fun ShelfHeader(title: String, onShowAll: (() -> Unit)?, trailing: (@Composable () -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            trailing()
            Spacer(Modifier.size(6.dp))
        }
        if (onShowAll != null) {
            TextButton(onClick = onShowAll) {
                Text(
                    "Show all",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** A song as a square card, with a tick on its cover once it is on the phone. */
@Composable
private fun SongCard(song: YtSong, record: DownloadRecord?, onClick: () -> Unit) {
    Box {
        Column(
            Modifier.width(152.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick)
        ) {
            Cover(song.thumbnailUrl, 152, RoundedCornerShape(18.dp))
            Text(
                song.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                song.artist.ifBlank { "Unknown artist" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (record?.state == DownloadState.DONE) {
            Box(
                Modifier.padding(8.dp).size(26.dp).clip(CircleShape).background(IsletColors.Green.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Downloaded", tint = IsletColors.Midnight, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** An album, or a playlist when [isPlaylist] is set: cover, name and who made it. */
@Composable
private fun YtAlbumCard(album: YtAlbum, isPlaylist: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(148.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick)) {
        Box {
            Cover(album.thumbnailUrl, 148, RoundedCornerShape(18.dp))
            if (isPlaylist) {
                Box(
                    Modifier.align(Alignment.BottomStart).padding(8.dp).size(26.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.QueueMusic, contentDescription = "Playlist", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
        Text(
            album.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            album.artist.ifBlank { if (album.trackCount > 0) "${album.trackCount} tracks" else "Album" },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun YtArtistCard(artist: YtArtist, onClick: () -> Unit) {
    Column(
        Modifier.width(120.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Cover(artist.thumbnailUrl, 112, CircleShape)
        Text(
            artist.name,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

/** A playlist made in Islet: its cover is the cover of its first song. */
@Composable
private fun OwnPlaylistCard(playlist: Playlist, onClick: () -> Unit) {
    Column(Modifier.width(148.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick)) {
        Box {
            Cover(playlist.tracks.firstOrNull()?.thumbnailUrl, 148, RoundedCornerShape(18.dp))
            Box(
                Modifier.align(Alignment.BottomStart).padding(8.dp).size(26.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.LibraryMusic, contentDescription = "Playlist", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
        Text(
            playlist.name,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            if (playlist.tracks.size == 1) "1 song" else "${playlist.tracks.size} songs",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun YtAlbumList(albums: List<YtAlbum>, isPlaylist: Boolean, onOpen: (YtAlbum) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
        items(albums, key = { it.id }) { album ->
            YtAlbumRow(album, isPlaylist, onClick = { onOpen(album) })
        }
    }
}

@Composable
private fun YtAlbumRow(album: YtAlbum, isPlaylist: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(album.thumbnailUrl, 56, RoundedCornerShape(16.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(album.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                listOfNotNull(
                    album.artist.ifBlank { null },
                    if (album.trackCount > 0) "${album.trackCount} tracks" else null
                ).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            if (isPlaylist) Icons.Rounded.QueueMusic else Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = IsletColors.TextDim,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun YtArtistList(artists: List<YtArtist>, onOpen: (YtArtist) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
        items(artists, key = { it.channelUrl ?: it.name }) { artist ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(24.dp)).background(IsletColors.Card).clickable { onOpen(artist) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Cover(artist.thumbnailUrl, 56, CircleShape)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(artist.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Artist",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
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

/** Where MediaStore keeps the audio files themselves, as opposed to its album-art links. */
private const val MEDIA_STORE_AUDIO = "content://media/external/audio/media/"

@Composable
internal fun Cover(url: String?, sizeDp: Int, shape: Shape = RoundedCornerShape(12.dp), songUri: String? = null) {
    val targetPx = with(LocalDensity.current) { sizeDp.dp.roundToPx() }
    CoverBox(url, songUri, Modifier.size(sizeDp.dp), shape, targetPx, (sizeDp * 0.5f).dp)
}

/** A cover that takes its width from the layout, for the cards on Home. */
@Composable
internal fun WideCover(url: String?, shape: Shape, modifier: Modifier, songUri: String? = null) {
    // The size is not known until layout, so a square large enough for any card is asked for.
    CoverBox(url, songUri, modifier, shape, GRID_ART_PX, 32.dp)
}

private const val GRID_ART_PX = 512

/**
 * A song already on the phone: the cover is read out of its own file. The album-art link MediaStore
 * also offers hands back one shared picture for every album on newer Android versions, which is how
 * the same cover ended up on songs that have nothing in common.
 */
@Composable
private fun rememberFileArt(uri: String?, targetPx: Int): ImageBitmap? {
    val resolver = LocalContext.current.contentResolver
    return produceState<ImageBitmap?>(null, uri, targetPx) {
        val source = uri?.takeIf { it.startsWith(MEDIA_STORE_AUDIO) && targetPx > 0 }
        value = if (source == null) null else withContext(Dispatchers.IO) {
            runCatching {
                resolver.loadThumbnail(Uri.parse(source), Size(targetPx, targetPx), null).asImageBitmap()
            }.getOrNull()
        }
    }.value
}

@Composable
private fun CoverBox(
    url: String?,
    songUri: String?,
    modifier: Modifier,
    shape: Shape,
    targetPx: Int,
    iconSize: Dp
) {
    val fromFile = rememberFileArt(songUri ?: url, targetPx)
    val phoneSong = songUri != null || url?.startsWith(MEDIA_STORE_AUDIO) == true
    when {
        fromFile != null -> Image(
            bitmap = fromFile,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape)
        )
        // No art inside the file: a music note, never the shared album-art picture
        phoneSong || url.isNullOrBlank() -> Box(
            modifier.clip(shape).background(IsletColors.CardHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = IsletColors.TextDim, modifier = Modifier.size(iconSize))
        }
        else -> AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape)
        )
    }
}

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
