package com.islet.android.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.youtube.YtAlbum
import com.islet.android.youtube.YtArtist
import com.islet.android.youtube.YtSong

/**
 * One artist: their photo and name, then their songs, albums, playlists and videos, each in a row
 * that scrolls sideways. Opening an album or a playlist shows its tracks, where the whole thing
 * can be downloaded at once.
 */
@Composable
fun ArtistScreen(
    artist: YtArtist,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    onOpenAlbum: (YtAlbum) -> Unit,
    vm: ArtistViewModel = viewModel()
) {
    LaunchedEffect(artist.name) { vm.load(artist) }
    val ui = vm.ui
    val page = ui.page
    val downloads by vm.downloads.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFFFF0033).copy(alpha = 0.12f), IsletColors.Midnight), endY = 1000f)
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircleButton(onClick = onBack, size = 44.dp) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)) {
            item(key = "head") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Cover(page?.artist?.thumbnailUrl ?: artist.thumbnailUrl, 132, CircleShape)
                    Text(
                        artist.name,
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 14.dp)
                    )
                    Text(
                        "Artist",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val songs = page?.songs.orEmpty()
            if (songs.isNotEmpty()) {
                item(key = "actions") {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccentPill("Play all", Icons.Rounded.PlayArrow) { vm.play(songs, 0) }
                        SoftPill("Shuffle", Icons.Rounded.Shuffle) { vm.play(songs.shuffled(), 0) }
                        SoftPill("Download", Icons.Rounded.Download) { vm.downloadAll(songs, onMessage) }
                    }
                }
            }

            when {
                ui.loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = IsletColors.Accent)
                    }
                }
                page == null -> item(key = "error") {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            ui.error ?: "Couldn't load this artist",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        AccentPill("Try again", Icons.Rounded.Refresh) { vm.retry(artist) }
                    }
                }
                else -> {
                    if (page.songs.isNotEmpty()) {
                        item(key = "songs") {
                            YtShelfRow(
                                shelf = YtShelf.SongsShelf("Songs & singles", page.songs.take(12)),
                                downloads = downloads,
                                onPlaySongs = { list, index -> vm.play(list, index) }
                            )
                        }
                    }
                    if (page.albums.isNotEmpty()) {
                        item(key = "albums") {
                            YtShelfRow(
                                shelf = YtShelf.AlbumsShelf("Albums", page.albums.take(12)),
                                downloads = downloads,
                                onOpenAlbum = onOpenAlbum
                            )
                        }
                    }
                    if (page.playlists.isNotEmpty()) {
                        item(key = "playlists") {
                            YtShelfRow(
                                shelf = YtShelf.AlbumsShelf("Playlists", page.playlists.take(12), isPlaylist = true),
                                downloads = downloads,
                                onOpenAlbum = onOpenAlbum
                            )
                        }
                    }
                    if (page.videos.isNotEmpty()) {
                        item(key = "videos") {
                            YtShelfRow(
                                shelf = YtShelf.SongsShelf("Videos", page.videos.take(12)),
                                downloads = downloads,
                                onPlaySongs = { list, index -> vm.play(list, index) }
                            )
                        }
                    }
                }
            }
        }
    }
}
