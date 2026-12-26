package com.islet.android.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.R
import com.islet.android.youtube.LocalAlbum
import com.islet.android.youtube.LocalArtist
import com.islet.android.youtube.LocalMusicRepository
import com.islet.android.youtube.LocalSong
import com.islet.android.youtube.SongSort
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtSong

private const val RECENT_ROWS = 3
private const val RECENT_LIMIT = 18
private const val SONG_PREVIEW = 30

/**
 * Home: the songs saved on this phone. Recently Added, Albums and Artists scroll sideways, and the
 * songs follow below. It reads from the phone's storage, so it works with no internet.
 */
@Composable
fun HomeScreen(
    onOpenSearch: () -> Unit,
    onOpenLibrary: (section: Int, sort: SongSort?) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    vm: LibraryViewModel = viewModel()
) {
    val context = LocalContext.current
    val player = remember(context) { YoutubeServices.get(context).player }
    val state by vm.local.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val byTitle by vm.byTitle.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val artists by vm.artists.collectAsStateWithLifecycle()
    val now by player.now.collectAsStateWithLifecycle()
    val nowKey = now?.videoId
    val audio = rememberAudioPermission(onResult = { vm.refreshLocal() })

    LazyColumn(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.07f), IsletColors.Midnight), endY = 900f)),
        contentPadding = PaddingValues(top = 20.dp, bottom = 24.dp + LocalBarClearance.current)
    ) {
        item(key = "title") {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource(R.drawable.islet_logo),
                    contentDescription = "Islet",
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(15.dp))
                )
                Spacer(Modifier.width(14.dp))
                Column {
                    ScreenTitle("Islet")
                    Text(
                        "Your music, ready offline",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        when (val current = state) {
            LocalMusicRepository.State.Loading -> item(key = "loading") { HomeSkeleton() }
            is LocalMusicRepository.State.Failed -> item(key = "failed") {
                Column(Modifier.fillMaxWidth().height(360.dp)) { ErrorBlock(current.message) { vm.refreshLocal() } }
            }
            is LocalMusicRepository.State.Ready -> {
                if (current.songs.isEmpty()) {
                    item(key = "empty") {
                        Column(Modifier.fillMaxWidth().height(420.dp)) {
                            // Without access to the music on the phone there is nothing to list yet
                            if (current.limited) AudioPermissionPrompt(audio) else EmptySongs(onOpenSearch)
                        }
                    }
                    item(key = "hint") {
                        Text(
                            "To set up the island, open Library and tap the gear in the top right corner.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp)
                        )
                    }
                } else {
                    if (current.limited) {
                        item(key = "permission") { AudioPermissionCard(audio, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp)) }
                    }
                    // Recently Added
                    item(key = "h_recent") {
                        SectionTitle("Recently Added", onShuffle = { vm.playLocal(recent.shuffled(), 0) }) {
                            onOpenLibrary(LibrarySection.SONGS, SongSort.ADDED_NEWEST)
                        }
                    }
                    item(key = "recent") {
                        RecentGrid(
                            songs = recent.take(RECENT_LIMIT),
                            nowKey = nowKey,
                            onPlay = { index -> vm.playLocal(recent, index) },
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }

                    // Albums
                    item(key = "h_albums") { SectionTitle("Albums") { onOpenLibrary(LibrarySection.ALBUMS, null) } }
                    item(key = "albums") { AlbumRow(albums, onOpenAlbum) }

                    // Artists
                    item(key = "h_artists") { SectionTitle("Artists") { onOpenLibrary(LibrarySection.ARTISTS, null) } }
                    item(key = "artists") { ArtistRow(artists, onOpenArtist) }

                    // Songs
                    item(key = "h_songs") { SectionTitle("Songs") { onOpenLibrary(LibrarySection.SONGS, SongSort.TITLE_AZ) } }
                    val preview = byTitle.take(SONG_PREVIEW)
                    items(preview, key = { "s_" + it.key }) { song ->
                        LocalSongRow(
                            song = song,
                            isCurrent = song.key == nowKey,
                            onClick = { vm.playLocal(byTitle, byTitle.indexOf(song)) },
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }
                    if (byTitle.size > SONG_PREVIEW) {
                        item(key = "all") {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                SoftPill("Show all ${byTitle.size} songs", Icons.AutoMirrored.Rounded.ArrowForward) {
                                    onOpenLibrary(LibrarySection.SONGS, SongSort.TITLE_AZ)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A heading with an arrow that opens the whole list, and optionally a shuffle button. */
@Composable
private fun SectionTitle(title: String, onShuffle: (() -> Unit)? = null, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 28.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        if (onShuffle != null) {
            CircleButton(onClick = onShuffle, size = 44.dp, container = IsletColors.Accent) {
                Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle recently added", tint = IsletColors.OnAccent)
            }
            Spacer(Modifier.width(6.dp))
        }
        CircleButton(onClick = onOpen, size = 44.dp, container = androidx.compose.ui.graphics.Color.Transparent) {
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Open $title")
        }
    }
}

/** Songs in columns of three that scroll sideways, with the next column peeking in from the right. */
@Composable
private fun RecentGrid(
    songs: List<LocalSong>,
    nowKey: String?,
    onPlay: (Int) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit
) {
    val columns = songs.chunked(RECENT_ROWS)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columnWidth = recentColumnWidth(maxWidth)
        val listState = rememberLazyListState()
        LazyRow(
            state = listState,
            flingBehavior = rememberSnapFlingBehavior(listState),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(columns) { columnIndex, chunk ->
                Column(Modifier.width(columnWidth)) {
                    chunk.forEachIndexed { row, song ->
                        val index = columnIndex * RECENT_ROWS + row
                        RecentItem(
                            number = index + 1,
                            song = song,
                            isCurrent = song.key == nowKey,
                            onClick = { onPlay(index) },
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }
                }
            }
        }
    }
}

/** On a phone a column takes most of the width, so the next one peeks in. On a tablet it stays a fixed size. */
internal fun recentColumnWidth(available: Dp): Dp = if (available < 600.dp) available * 0.86f else 380.dp

/** The size of an album or artist card for the width the screen has. */
internal fun cardSize(available: Dp): Dp = (available * 0.38f).coerceIn(124.dp, 180.dp)

@Composable
private fun RecentItem(
    number: Int,
    song: LocalSong,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(song.cover, 72, RoundedCornerShape(18.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                "$number. ${song.title}",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) IsletColors.Accent else IsletColors.Text
            )
            Text(
                listOfNotNull(formatDuration(song.durationMs), song.artistLabel).joinToString(" • "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        SongMenu(song, onAddToPlaylist, size = 36)
    }
}

@Composable
private fun AlbumRow(albums: List<LocalAlbum>, onOpen: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val size = cardSize(maxWidth)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(albums, key = { "al_" + it.name }) { album ->
                Column(Modifier.width(size).clickable { onOpen(album.name) }) {
                    Cover(album.cover, size.value.toInt(), RoundedCornerShape(24.dp))
                    Text(
                        album.name,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge,
                        color = IsletColors.Text,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Text(
                        album.artist,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = IsletColors.TextDim,
                        modifier = Modifier.heightIn(min = 38.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistRow(artists: List<LocalArtist>, onOpen: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val size = cardSize(maxWidth)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(artists, key = { "ar_" + it.name }) { artist ->
                Column(
                    Modifier.width(size).clickable { onOpen(artist.name) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Cover(artist.cover, size.value.toInt(), CircleShape)
                    Text(
                        artist.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Text(
                        "${artist.songs.size} ${if (artist.songs.size == 1) "song" else "songs"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = IsletColors.TextDim
                    )
                }
            }
        }
    }
}

/** Grey blocks where the songs will be, while they load. */
@Composable
private fun HomeSkeleton() {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val pulse by transition.animateFloat(0.35f, 0.75f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    Column(Modifier.padding(horizontal = 20.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(3) {
            Row(Modifier.alpha(pulse), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).background(IsletColors.CardHigh))
                Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.width(180.dp).height(14.dp).clip(CircleShape).background(IsletColors.CardHigh))
                    Spacer(Modifier.width(110.dp).height(10.dp).clip(CircleShape).background(IsletColors.CardHigh))
                }
            }
        }
    }
}
