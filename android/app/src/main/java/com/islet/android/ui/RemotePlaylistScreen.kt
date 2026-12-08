package com.islet.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.youtube.YtSong

/**
 * An album or a public playlist from YouTube Music. Its tracks are listed with the usual download
 * and playlist buttons, and the panel at the top downloads the whole thing at once.
 */
@Composable
fun RemotePlaylistScreen(
    playlistId: String,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    vm: RemotePlaylistViewModel = viewModel()
) {
    LaunchedEffect(playlistId) { vm.load(playlistId) }
    val ui = vm.ui
    val playlist = ui.playlist
    val downloads by vm.downloads.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFFFF0033).copy(alpha = 0.14f), IsletColors.Midnight), endY = 800f)
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircleButton(onClick = onBack, size = 44.dp) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.size(14.dp))
            Text(
                playlist?.title ?: "Playlist",
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        when {
            ui.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IsletColors.Accent)
            }
            playlist == null -> Column(
                Modifier.fillMaxWidth().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    ui.error ?: "Couldn't open this playlist",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                AccentPill("Try again", Icons.Rounded.Refresh) { vm.retry(playlistId) }
            }
            else -> SongList(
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
                onPlay = { index -> vm.play(playlist, index) },
                onDownload = { onMessage(vm.download(it)) },
                onAddToPlaylist = onAddToPlaylist
            )
        }
    }
}
