package com.islet.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.R
import com.islet.android.local.DeviceMusic
import com.islet.android.stats.ListeningStats
import com.islet.android.youtube.DownloadRecord
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.toSong

/** Home's secondary text: lighter than the theme's dim colour, so it reads on the tinted gradient. */
private val HomeDim = IsletColors.Text.copy(alpha = 0.86f)

/** How many songs the grid shows: three across, two rows. */
private const val GRID_COLUMNS = 3
private const val GRID_SIZE = 6

/**
 * Home: the music that is on the phone. Recently added songs, the albums they belong to and the
 * artists they come from, each in a row you can flick through. Nothing here needs the internet.
 */
@Composable
fun HomeScreen(
    onOpenDownloads: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    needsAudioAccess: Boolean = false,
    onAllowAudio: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenRecap: (String) -> Unit = {},
    vm: HomeViewModel = viewModel()
) {
    val ui by vm.state.collectAsStateWithLifecycle()

    LazyColumn(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(IsletColors.Accent.copy(alpha = 0.14f), IsletColors.Midnight), endY = 900f)
        ),
        contentPadding = PaddingValues(top = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header") {
            HomeHeader(active = ui.active, onOpenDownloads = onOpenDownloads)
        }

        // The music already on the phone only shows up once Islet is allowed to read it
        if (needsAudioAccess) {
            item(key = "audio_access") {
                AudioAccessCard(onAllow = onAllowAudio, onOpenSettings = onOpenSettings)
            }
        }

        // A new month brings a new recap, so this card changes at the start of every month
        ui.recap?.let { recap ->
            item(key = "recap") { RecapCard(recap = recap, onClick = { onOpenRecap(recap.month) }) }
        }

        when {
            ui.loading -> item(key = "loading") { LoadingBlock() }
            ui.songs.isEmpty() -> item(key = "empty") { EmptyHome(onOpenSearch) }
            else -> {
                item(key = "recent_head") {
                    SectionHeader(
                        title = "Recently Added",
                        actionLabel = "Shuffle",
                        onAction = { vm.shuffle(ui.songs) },
                        onSeeAll = onOpenLibrary
                    )
                }
                item(key = "recent") {
                    RecentGrid(
                        songs = ui.songs,
                        onPlay = { index -> vm.play(ui.songs, index) },
                        onAddToPlaylist = { onAddToPlaylist(it.toSong()) },
                        onOpenDownloads = onOpenDownloads
                    )
                }

                if (ui.albums.isNotEmpty()) {
                    item(key = "albums_head") { SectionHeader(title = "Albums", onSeeAll = onOpenLibrary) }
                    item(key = "albums") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(ui.albums, key = { "al_" + it.name }) { album ->
                                AlbumCard(album = album, onClick = { vm.play(album.songs, 0) })
                            }
                        }
                    }
                }

                if (ui.artists.isNotEmpty()) {
                    item(key = "artists_head") { SectionHeader(title = "Artists", onSeeAll = onOpenLibrary) }
                    item(key = "artists") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(ui.artists, key = { "ar_" + it.name }) { artist ->
                                ArtistCard(artist = artist, onClick = { vm.play(artist.songs, 0) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(active: Int, onOpenDownloads: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painterResource(R.drawable.islet_logo),
            contentDescription = "Islet",
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Islet", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Your music, offline",
                style = MaterialTheme.typography.bodySmall,
                color = HomeDim
            )
        }
        CircleButton(onClick = onOpenDownloads, size = 48.dp) {
            BadgedBox(badge = { if (active > 0) Badge { Text("$active") } }) {
                Icon(Icons.Rounded.Download, contentDescription = "Downloads")
            }
        }
    }
}

/** The month's recap, tinted by its top song's cover. */
@Composable
private fun RecapCard(recap: HomeRecap, onClick: () -> Unit) {
    val tint = rememberCoverColor(recap.coverUrl) ?: IsletColors.Accent
    val shape = RoundedCornerShape(26.dp)
    var opened by rememberSaveable { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(lerp(Color(0xFF141418), tint, 0.42f), lerp(Color(0xFF101013), tint, 0.12f))
                )
            )
            .border(1.dp, GlassRim, shape)
            .clickable { opened = true; onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(recap.coverUrl, 58, RoundedCornerShape(16.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${ListeningStats.monthName(recap.month)} recap",
                    style = MaterialTheme.typography.titleMedium,
                    color = IsletColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (recap.isNew && !opened) {
                    Box(
                        Modifier.padding(start = 8.dp).clip(CircleShape).background(IsletColors.Accent)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("New", style = MaterialTheme.typography.labelSmall, color = IsletColors.OnAccent)
                    }
                }
            }
            Text(
                listOfNotNull(recap.topArtist, ListeningStats.shortDuration(recap.totalSeconds))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = HomeDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = "Open the recap",
            tint = IsletColors.Text,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** A row title, with an optional shuffle button and a way to see everything. */
@Composable
private fun SectionHeader(
    title: String,
    onSeeAll: (() -> Unit)?,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
            Text(
        title, style = MaterialTheme.typography.titleLarge, color = IsletColors.Text, modifier = Modifier.weight(1f)
    )
        if (actionLabel != null && onAction != null) {
            CircleButton(onClick = onAction, size = 40.dp) {
                Icon(Icons.Rounded.Shuffle, contentDescription = actionLabel, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
        }
        if (onSeeAll != null) {
            CircleButton(onClick = onSeeAll, size = 40.dp) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "See all $title",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/** The newest songs on the phone: three across, two rows. */
@Composable
private fun RecentGrid(
    songs: List<DownloadRecord>,
    onPlay: (Int) -> Unit,
    onAddToPlaylist: (DownloadRecord) -> Unit,
    onOpenDownloads: () -> Unit
) {
    val rows = songs.take(GRID_SIZE).withIndex().chunked(GRID_COLUMNS)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (index, record) ->
                    RecentCard(
                        record = record,
                        modifier = Modifier.weight(1f),
                        onPlay = { onPlay(index) },
                        onAddToPlaylist = { onAddToPlaylist(record) },
                        onOpenDownloads = onOpenDownloads
                    )
                }
                // Fewer than three songs: keep the row flush with the one above it
                repeat(GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RecentCard(
    record: DownloadRecord,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }

    Column(modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onPlay)) {
        Box {
            WideCover(
                url = record.thumbnailUrl,
                // Phone songs carry the cover in their own file; the album-art link they also
                // have hands back one picture for every album, so it is not used for them.
                songUri = record.fileUri.takeIf { DeviceMusic.isLocalId(record.videoId) },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().aspectRatio(1f)
            )
            CircleButton(
                onClick = { menu = true },
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                size = 30.dp,
                container = IsletColors.Midnight.copy(alpha = 0.55f)
            ) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = IsletColors.Text, modifier = Modifier.size(16.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Play") },
                    onClick = { menu = false; onPlay() },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text("Add to playlist") },
                    onClick = { menu = false; onAddToPlaylist() },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text("Downloads") },
                    onClick = { menu = false; onOpenDownloads() },
                    leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) }
                )
            }
        }
        Text(
            record.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            color = IsletColors.Text,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            listOfNotNull(record.artist.ifBlank { "Unknown artist" }, formatDuration(record.durationMs))
                .joinToString(" · "),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = HomeDim
        )
    }
}

@Composable
private fun AlbumCard(album: AlbumGroup, onClick: () -> Unit) {
    Column(
        Modifier.width(144.dp).clip(RoundedCornerShape(22.dp)).clickable(onClick = onClick).padding(bottom = 4.dp)
    ) {
        Cover(album.coverUrl, 144, RoundedCornerShape(20.dp))
        Text(
            album.name,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            if (album.songs.size == 1) "1 song" else "${album.songs.size} songs",
            style = MaterialTheme.typography.bodySmall,
            color = HomeDim
        )
    }
}

@Composable
private fun ArtistCard(artist: ArtistGroup, onClick: () -> Unit) {
    Column(
        Modifier.width(104.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Cover(artist.coverUrl, 96, CircleShape)
        Text(
            artist.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun LoadingBlock() {
    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = IsletColors.Accent)
    }
}

/**
 * Shown while Islet may not read the music already on the phone, which is why songs downloaded by
 * other apps (or before Islet was installed) are missing.
 */
@Composable
internal fun AudioAccessCard(onAllow: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth()
            .clip(RoundedCornerShape(28.dp)).background(IsletColors.Card).padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = IsletColors.Accent,
                modifier = Modifier.size(26.dp)
            )
            Text(
                "Songs on this phone",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        Text(
            "Allow access to the music already on your phone, whichever app downloaded it, and it shows up here ready to play offline.",
            style = MaterialTheme.typography.bodySmall,
            color = HomeDim,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentPill("Allow access", Icons.Rounded.LibraryMusic) { onAllow() }
            Spacer(Modifier.width(6.dp))
            TextButton(onClick = onOpenSettings) { Text("App settings") }
        }
    }
}

/** Nothing on the phone yet: explain where songs come from. */
@Composable
private fun EmptyHome(onOpenSearch: () -> Unit) {
    Column(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth()
            .clip(RoundedCornerShape(28.dp)).background(IsletColors.Card).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.Download, contentDescription = null, tint = IsletColors.Accent, modifier = Modifier.size(40.dp))
        Text(
            "Nothing downloaded yet",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 12.dp)
        )
        Text(
            "Allow access to the music on your phone, or download a song from YouTube Music, and it shows up here ready to play without internet.",
            style = MaterialTheme.typography.bodySmall,
            color = HomeDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
        )
        AccentPill("Open YouTube Music", Icons.Rounded.PlayArrow, onClick = onOpenSearch)
    }
}
