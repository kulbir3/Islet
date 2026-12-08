package com.islet.android.ui

import android.net.Uri
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.font.FontWeight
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

/** The chips under the search box on the home page. */
private enum class HomeFilter(val label: String) {
    ALL("All"), SONGS("Songs"), ALBUMS("Albums"), ARTISTS("Artists"), PLAYLISTS("Playlists")
}

/**
 * YouTube Music, laid out like the reference screens: the YouTube Music bar with its search field,
 * a row of chips, and then either the home page or the results for what was typed.
 */
@Composable
fun YoutubeMusicScreen(
    onMessage: (String) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    onOpenArtist: (YtArtist) -> Unit,
    onOpenAlbum: (YtAlbum) -> Unit,
    onOpenOwnPlaylist: (String) -> Unit,
    onOpenPlaylistLink: (String) -> Unit,
    onOpenLibrary: () -> Unit = {},
    vm: SearchViewModel = viewModel()
) {
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    var tab by rememberSaveable { mutableStateOf(SearchTab.ALL) }
    var homeFilter by rememberSaveable { mutableStateOf(HomeFilter.ALL) }
    val link = vm.playlistLink

    // A pasted playlist link is not a search: it opens its own page
    LaunchedEffect(link) {
        if (link != null) {
            onOpenPlaylistLink(link)
            vm.consumePlaylistLink()
        }
    }

    Column(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF7C0C21).copy(alpha = 0.62f), IsletColors.Midnight), endY = 620f)
        )
    ) {
        YtTopBar()
        YtSearchField(vm, keyboard)

        if (vm.query.isBlank()) {
            YtChips(HomeFilter.entries.map { it.label }, homeFilter.label) { label ->
                HomeFilter.entries.firstOrNull { it.label == label }?.let { homeFilter = it }
            }
            YtHomeRows(
                filter = homeFilter,
                downloads = downloads,
                onPlay = vm::play,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
                onOpenOwnPlaylist = onOpenOwnPlaylist,
                onOpenLibrary = onOpenLibrary
            )
            return@Column
        }

        YtChips(SearchTab.entries.map { it.label }, tab.label) { label ->
            SearchTab.entries.firstOrNull { it.label == label }?.let { tab = it }
        }

        when (val ui = vm.ui) {
            SearchUi.Idle -> Centered("Search songs, videos, albums, artists and playlists.")
            SearchUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = IsletColors.Accent) }
            is SearchUi.Error -> Centered(ui.message)
            is SearchUi.Results -> ResultsView(
                results = ui.results,
                tab = tab,
                downloads = downloads,
                onPlay = vm::play,
                onDownload = { onMessage(vm.download(it)) },
                onAddToPlaylist = onAddToPlaylist,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum
            )
        }
    }
}

/** The YouTube Music bar: the logo, the app name, and the account circle. */
@Composable
private fun YtTopBar() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Box(
            Modifier.align(Alignment.CenterStart).size(42.dp).clip(CircleShape).background(Color(0xFF1E1E22)),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(R.drawable.ic_ytmusic), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(28.dp))
        }
        Text(
            "Youtube Music",
            style = MaterialTheme.typography.headlineSmall,
            color = IsletColors.Text,
            modifier = Modifier.align(Alignment.Center)
        )
        Box(
            Modifier.align(Alignment.CenterEnd).size(40.dp).clip(CircleShape).background(Color(0xFF2C2C2E)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = IsletColors.TextDim, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun YtSearchField(vm: SearchViewModel, keyboard: androidx.compose.ui.platform.SoftwareKeyboardController?) {
    TextField(
        value = vm.query,
        onValueChange = vm::onQueryChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        singleLine = true,
        shape = CircleShape,
        placeholder = { Text("Search songs, albums, artists", color = IsletColors.TextDim) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = IsletColors.Text) },
        trailingIcon = {
            if (vm.query.isNotEmpty()) {
                CircleButton(onClick = { vm.onQueryChange("") }, size = 34.dp) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                }
            }
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Black.copy(alpha = 0.35f),
            unfocusedContainerColor = Color.Black.copy(alpha = 0.35f),
            focusedTextColor = IsletColors.Text,
            unfocusedTextColor = IsletColors.Text,
            cursorColor = IsletColors.Accent,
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
}

/** A row of chips: the chosen one is white, like the reference screens. */
@Composable
private fun YtChips(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(labels, key = { it }) { label ->
            YtChip(label, selected = label == selected) { onSelect(label) }
        }
    }
}

@Composable
private fun YtChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0xFFF2F2F2) else Color(0xFF2C2C2E))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(
            label,
            color = if (selected) Color(0xFF111111) else IsletColors.Text,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

/** The home page: the rows of the reference screens, in their order. */
@Composable
private fun YtHomeRows(
    filter: HomeFilter,
    downloads: Map<String, DownloadRecord>,
    onPlay: (List<YtSong>, Int) -> Unit,
    onOpenArtist: (YtArtist) -> Unit,
    onOpenAlbum: (YtAlbum) -> Unit,
    onOpenOwnPlaylist: (String) -> Unit,
    onOpenLibrary: () -> Unit,
    vm: YtHomeViewModel = viewModel()
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val shelves = ui.shelves.filter { filter == HomeFilter.ALL || it.matches(filter) }

    if (shelves.isEmpty()) {
        if (ui.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IsletColors.Accent)
            }
        } else {
            Centered("Nothing to show yet. Search for a song to get started.")
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp)) {
        items(shelves, key = { it.title }) { shelf ->
            HomeShelf(
                shelf = shelf,
                downloads = downloads,
                onPlay = onPlay,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
                onOpenOwnPlaylist = onOpenOwnPlaylist,
                onSeeAll = onOpenLibrary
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

/** Which home rows a chip keeps. */
private fun YtShelf.matches(filter: HomeFilter): Boolean = when (filter) {
    HomeFilter.ALL -> true
    HomeFilter.SONGS -> this is YtShelf.SongsShelf
    HomeFilter.ALBUMS -> this is YtShelf.AlbumsShelf && !title.startsWith(MORE_LIKE)
    HomeFilter.ARTISTS -> this is YtShelf.ArtistsShelf
    HomeFilter.PLAYLISTS -> this is YtShelf.PlaylistsShelf
}

private const val RECENTS = "Recents"
private const val MORE_LIKE = "More like"

/** One home row, drawn the way that kind of row is drawn on the reference screens. */
@Composable
private fun HomeShelf(
    shelf: YtShelf,
    downloads: Map<String, DownloadRecord>,
    onPlay: (List<YtSong>, Int) -> Unit,
    onOpenArtist: (YtArtist) -> Unit,
    onOpenAlbum: (YtAlbum) -> Unit,
    onOpenOwnPlaylist: (String) -> Unit,
    onSeeAll: () -> Unit
) {
    when (shelf) {
        is YtShelf.SongsShelf -> if (shelf.title == RECENTS) {
            RecentsShelf(shelf.songs, downloads, onPlay, onSeeAll)
        } else {
            RecommendedShelf(shelf.songs, downloads, onPlay)
        }
        is YtShelf.AlbumsShelf -> if (shelf.title.startsWith(MORE_LIKE)) {
            MoreLikeShelf(shelf, onOpenAlbum)
        } else {
            MixesShelf(shelf, onOpenAlbum)
        }
        is YtShelf.ArtistsShelf -> ArtistsShelfRow(shelf, onOpenArtist)
        is YtShelf.PlaylistsShelf -> JumpBackInShelf(shelf, onOpenOwnPlaylist)
    }
}

/**
 * The results of one search, laid out like the reference screens: two columns of numbered song
 * rows for songs and videos, and sideways rows of covers for albums, artists and playlists.
 */
@Composable
private fun ResultsView(
    results: YtSearchResults,
    tab: SearchTab,
    downloads: Map<String, DownloadRecord>,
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
        SearchTab.ALL -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (results.songs.isNotEmpty()) {
                item(key = "songs_head") {
                    YtSectionHeader("Songs", action = {
                        YtShuffleButton { onPlay(results.songs.shuffled(), 0) }
                    })
                }
                item(key = "songs") {
                    YtSongColumns(
                        songs = results.songs.take(6),
                        downloads = downloads,
                        onPlay = onPlay,
                        onDownload = onDownload,
                        onAddToPlaylist = onAddToPlaylist
                    )
                }
            }
            if (results.videos.isNotEmpty()) {
                item(key = "videos_head") {
                    YtSectionHeader("Videos", action = {
                        YtShuffleButton { onPlay(results.videos.shuffled(), 0) }
                    })
                }
                item(key = "videos") {
                    YtSongColumns(
                        songs = results.videos.take(6),
                        downloads = downloads,
                        onPlay = onPlay,
                        onDownload = onDownload,
                        onAddToPlaylist = onAddToPlaylist
                    )
                }
            }
            if (results.albums.isNotEmpty()) {
                item(key = "albums_head") { YtSectionHeader("Albums") }
                item(key = "albums") { YtCardRow(results.albums, isPlaylist = false, onOpenAlbum) }
            }
            if (results.artists.isNotEmpty()) {
                item(key = "artists_head") { YtSectionHeader("Artists") }
                item(key = "artists") { YtArtistRow(results.artists, onOpenArtist) }
            }
            if (results.playlists.isNotEmpty()) {
                item(key = "playlists_head") { YtSectionHeader("Playlists") }
                item(key = "playlists") { YtCardRow(results.playlists, isPlaylist = true, onOpenAlbum) }
            }
        }
        SearchTab.SONGS -> SongColumnsPage(results.songs, downloads, onPlay, onDownload, onAddToPlaylist)
        SearchTab.VIDEOS -> SongColumnsPage(results.videos, downloads, onPlay, onDownload, onAddToPlaylist)
        SearchTab.ALBUMS -> GridPage { YtAlbumGrid(results.albums, isPlaylist = false, onOpenAlbum) }
        SearchTab.ARTISTS -> GridPage { YtArtistGrid(results.artists, onOpenArtist) }
        SearchTab.PLAYLISTS -> GridPage { YtAlbumGrid(results.playlists, isPlaylist = true, onOpenAlbum) }
    }
}

/** A page of numbered songs in two columns, for the Songs and Videos tabs. */
@Composable
private fun SongColumnsPage(
    songs: List<YtSong>,
    downloads: Map<String, DownloadRecord>,
    onPlay: (List<YtSong>, Int) -> Unit,
    onDownload: (YtSong) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        item(key = "list") {
            YtSongColumns(songs, downloads, onPlay, onDownload, onAddToPlaylist)
        }
    }
}

/** A page that scrolls, holding one block of cards. */
@Composable
private fun GridPage(content: @Composable () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        item(key = "grid") { content() }
    }
}

/** The two-column list of numbered songs, as on the reference search screen. */
@Composable
private fun YtSongColumns(
    songs: List<YtSong>,
    downloads: Map<String, DownloadRecord>,
    onPlay: (List<YtSong>, Int) -> Unit,
    onDownload: (YtSong) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit
) {
    Column(Modifier.padding(horizontal = 10.dp)) {
        songs.withIndex().chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { (index, song) ->
                    YtSongGridItem(
                        song = song,
                        number = index + 1,
                        record = downloads[song.videoId],
                        modifier = Modifier.weight(1f),
                        onClick = { onPlay(songs, index) },
                        onDownload = { onDownload(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) }
                    )
                }
                repeat(2 - pair.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** One numbered song: cover, "1. Title", the artist, and a menu. */
@Composable
private fun YtSongGridItem(
    song: YtSong,
    number: Int,
    record: DownloadRecord?,
    modifier: Modifier,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val downloaded = record?.state == DownloadState.DONE
    val busy = record?.isActive == true

    Row(
        modifier.padding(4.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(song.thumbnailUrl, 56, RoundedCornerShape(8.dp))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(
                "$number. ${song.title}",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = IsletColors.Text
            )
            if (song.artist.isNotBlank()) {
                Text(
                    song.artist,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = IsletColors.TextDim
                )
            }
        }
        Box {
            Box(
                Modifier.size(30.dp).clip(CircleShape).clickable { menu = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = IsletColors.TextDim, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Play") },
                    onClick = { menu = false; onClick() },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text(if (downloaded) "Downloaded" else if (busy) "Downloading" else "Download") },
                    enabled = !downloaded && !busy,
                    onClick = { menu = false; onDownload() },
                    leadingIcon = { Icon(if (downloaded) Icons.Rounded.Check else Icons.Rounded.Download, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text("Add to playlist") },
                    onClick = { menu = false; onAddToPlaylist() },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) }
                )
            }
        }
    }
}

/** The sideways row of albums or playlists on the search page. */
@Composable
private fun YtCardRow(albums: List<YtAlbum>, isPlaylist: Boolean, onOpen: (YtAlbum) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(albums, key = { it.id }) { album -> YtAlbumCard(album, isPlaylist) { onOpen(album) } }
    }
}

@Composable
private fun YtArtistRow(artists: List<YtArtist>, onOpen: (YtArtist) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(artists, key = { it.channelUrl ?: it.name }) { artist -> YtArtistCard(artist) { onOpen(artist) } }
    }
}

/** A two-column page of albums or playlists, for their own tab. */
@Composable
private fun YtAlbumGrid(albums: List<YtAlbum>, isPlaylist: Boolean, onOpen: (YtAlbum) -> Unit) {
    Column(Modifier.padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        albums.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { album ->
                    YtAlbumCard(album, isPlaylist, Modifier.weight(1f)) { onOpen(album) }
                }
                repeat(2 - pair.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A two-column page of artists, for their own tab. */
@Composable
private fun YtArtistGrid(artists: List<YtArtist>, onOpen: (YtArtist) -> Unit) {
    Column(Modifier.padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        artists.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { artist ->
                    YtArtistCard(artist, Modifier.weight(1f)) { onOpen(artist) }
                }
                repeat(2 - pair.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A row title, with an optional button on the right. */
@Composable
private fun YtSectionHeader(title: String, action: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 22.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = IsletColors.Text,
            modifier = Modifier.weight(1f)
        )
        action?.invoke()
    }
}

@Composable
private fun YtShuffleButton(onClick: () -> Unit) {
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(IsletColors.Accent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle", tint = IsletColors.OnAccent, modifier = Modifier.size(19.dp))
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
private fun YtAlbumCard(
    album: YtAlbum,
    isPlaylist: Boolean,
    modifier: Modifier = Modifier.width(150.dp),
    onClick: () -> Unit
) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        Box {
            WideCover(album.thumbnailUrl, RoundedCornerShape(8.dp), Modifier.fillMaxWidth().aspectRatio(1f))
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
            fontWeight = FontWeight.SemiBold,
            color = IsletColors.Text,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            album.artist.ifBlank { if (album.trackCount > 0) "${album.trackCount} tracks" else "Album" },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = IsletColors.TextDim
        )
    }
}

@Composable
private fun YtArtistCard(artist: YtArtist, modifier: Modifier = Modifier.width(140.dp), onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        WideCover(artist.thumbnailUrl, CircleShape, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(
            artist.name,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = IsletColors.Text,
            modifier = Modifier.padding(top = 10.dp)
        )
    }
}

// region Home rows

/** Recents: two columns of the shortcut cards from the reference home screen. */
@Composable
private fun RecentsShelf(
    songs: List<YtSong>,
    downloads: Map<String, DownloadRecord>,
    onPlay: (List<YtSong>, Int) -> Unit,
    onSeeAll: () -> Unit
) {
    Column {
        YtSectionHeader(RECENTS, action = {
            TextButton(onClick = onSeeAll) {
                Text("Show all", color = IsletColors.TextDim, style = MaterialTheme.typography.labelLarge)
            }
        })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            songs.take(6).withIndex().chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (index, song) ->
                        RecentsShortcut(
                            song = song,
                            downloaded = downloads[song.videoId]?.state == DownloadState.DONE,
                            modifier = Modifier.weight(1f),
                            onClick = { onPlay(songs, index) }
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun RecentsShortcut(song: YtSong, downloaded: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(64.dp).clip(RoundedCornerShape(8.dp)).background(IsletColors.CardHigh).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Cover(song.thumbnailUrl, 64, RoundedCornerShape(0.dp))
            if (downloaded) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape)
                        .background(IsletColors.Green.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Downloaded", tint = IsletColors.Midnight, modifier = Modifier.size(13.dp))
                }
            }
        }
        Text(
            song.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = IsletColors.Text,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
    }
}

/** Recommended for today: square covers with the kind of track above the title. */
@Composable
private fun RecommendedShelf(
    songs: List<YtSong>,
    downloads: Map<String, DownloadRecord>,
    onPlay: (List<YtSong>, Int) -> Unit
) {
    Column {
        YtSectionHeader("Recommended for today")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(songs, key = { _, song -> song.videoId }) { index, song ->
                TypeCard(
                    url = song.thumbnailUrl,
                    type = "Song",
                    title = song.title,
                    subtitle = song.artist.ifBlank { "Unknown artist" },
                    downloaded = downloads[song.videoId]?.state == DownloadState.DONE,
                    onClick = { onPlay(songs, index) }
                )
            }
        }
    }
}

/** A card with a small kind above its title, as on the recommendation row. */
@Composable
private fun TypeCard(
    url: String?,
    type: String,
    title: String,
    subtitle: String,
    downloaded: Boolean,
    onClick: () -> Unit
) {
    Column(Modifier.width(164.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        Box {
            WideCover(url, RoundedCornerShape(8.dp), Modifier.fillMaxWidth().aspectRatio(1f))
            if (downloaded) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(8.dp).size(24.dp).clip(CircleShape)
                        .background(IsletColors.Green.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Downloaded", tint = IsletColors.Midnight, modifier = Modifier.size(15.dp))
                }
            }
        }
        Text(
            type,
            maxLines = 1,
            style = MaterialTheme.typography.bodySmall,
            color = IsletColors.TextDim,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = IsletColors.Text
        )
        Text(
            subtitle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = IsletColors.TextDim
        )
    }
}

/** Your top mixes: covers with the mix name on a strip across the bottom. */
@Composable
private fun MixesShelf(shelf: YtShelf.AlbumsShelf, onOpenAlbum: (YtAlbum) -> Unit) {
    Column {
        YtSectionHeader("Your top mixes")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shelf.albums, key = { it.id }) { album ->
                MixCard(album) { onOpenAlbum(album) }
            }
        }
    }
}

@Composable
private fun MixCard(album: YtAlbum, onClick: () -> Unit) {
    Column(Modifier.width(168.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        Box {
            WideCover(album.thumbnailUrl, RoundedCornerShape(8.dp), Modifier.fillMaxWidth().aspectRatio(1f))
            Box(
                Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(4.dp))
                    .background(IsletColors.Accent).padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    album.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = IsletColors.OnAccent
                )
            }
        }
        Text(
            album.artist.ifBlank { "Mix" },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            color = IsletColors.TextDim,
            modifier = Modifier.padding(top = 10.dp)
        )
    }
}

/** More like ‹artist›: the artist's circle and name, then albums by artists nearby. */
@Composable
private fun MoreLikeShelf(shelf: YtShelf.AlbumsShelf, onOpenAlbum: (YtAlbum) -> Unit) {
    val artist = shelf.title.removePrefix(MORE_LIKE).trim()
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(shelf.albums.firstOrNull()?.thumbnailUrl, 44, CircleShape)
            Column(Modifier.padding(start = 12.dp)) {
                Text("More like", style = MaterialTheme.typography.bodySmall, color = IsletColors.TextDim)
                Text(
                    artist.ifBlank { "this artist" },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.headlineSmall,
                    color = IsletColors.Text
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shelf.albums, key = { it.id }) { album ->
                YtAlbumCard(album, isPlaylist = false) { onOpenAlbum(album) }
            }
        }
    }
}

/** Your favourite artists: large circles with the name under them. */
@Composable
private fun ArtistsShelfRow(shelf: YtShelf.ArtistsShelf, onOpenArtist: (YtArtist) -> Unit) {
    Column {
        YtSectionHeader("Your favourite artists")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shelf.artists, key = { it.channelUrl ?: it.name }) { artist ->
                YtArtistCard(artist, Modifier.width(152.dp)) { onOpenArtist(artist) }
            }
        }
    }
}

/** Jump back in: the playlists made in Islet. */
@Composable
private fun JumpBackInShelf(shelf: YtShelf.PlaylistsShelf, onOpen: (String) -> Unit) {
    Column {
        YtSectionHeader("Jump back in")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shelf.playlists, key = { it.id }) { playlist ->
                Column(Modifier.width(164.dp).clip(RoundedCornerShape(10.dp)).clickable { onOpen(playlist.id) }) {
                    WideCover(
                        playlist.tracks.firstOrNull()?.thumbnailUrl,
                        RoundedCornerShape(8.dp),
                        Modifier.fillMaxWidth().aspectRatio(1f)
                    )
                    Text(
                        playlist.name,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = IsletColors.Text,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Text(
                        if (playlist.tracks.size == 1) "Playlist • 1 song" else "Playlist • ${playlist.tracks.size} songs",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = IsletColors.TextDim
                    )
                }
            }
        }
    }
}

// endregion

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
