package com.islet.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.islet.android.youtube.LocalMusicRepository
import com.islet.android.youtube.LocalSongs
import com.islet.android.youtube.YoutubeServices

@Composable
internal fun FoldersPanel(vm: LibraryViewModel = viewModel()) {
    val state by vm.local.collectAsStateWithLifecycle()
    when (val current = state) {
        LocalMusicRepository.State.Loading -> Centered("Loading folders…")
        is LocalMusicRepository.State.Failed -> Centered(current.message)
        is LocalMusicRepository.State.Ready -> {
            val folders = remember(current.songs) { LocalSongs.folders(current.songs) }
            if (folders.isEmpty()) Centered("No music folders found.")
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp + LocalBarClearance.current)) {
                items(folders, key = { it.path }) { folder ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                            .clip(RoundedCornerShape(20.dp)).background(IsletColors.Card)
                            .clickable { vm.playLocal(folder.songs, 0) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = IsletColors.Accent)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(folder.name, style = MaterialTheme.typography.titleMedium)
                            Text(folder.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${folder.songs.size} songs", style = MaterialTheme.typography.labelSmall, color = IsletColors.Accent)
                        }
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play folder")
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenresPanel(vm: LibraryViewModel = viewModel()) {
    val state by vm.local.collectAsStateWithLifecycle()
    when (val current = state) {
        LocalMusicRepository.State.Loading -> Centered("Loading genres…")
        is LocalMusicRepository.State.Failed -> Centered(current.message)
        is LocalMusicRepository.State.Ready -> {
            val genres = remember(current.songs) { LocalSongs.genres(current.songs) }
            if (genres.isEmpty()) Centered("No genre tags found in your music files.")
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp + LocalBarClearance.current)) {
                items(genres, key = { it.name }) { genre ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                            .clip(RoundedCornerShape(20.dp)).background(IsletColors.Card)
                            .clickable { vm.playLocal(genre.songs, 0) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(genre.name, style = MaterialTheme.typography.titleMedium)
                            Text("${genre.songs.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play genre")
                    }
                }
            }
        }
    }
}
