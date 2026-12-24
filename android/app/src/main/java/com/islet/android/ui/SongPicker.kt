package com.islet.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islet.android.youtube.LocalMusicRepository
import com.islet.android.youtube.LocalSong
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.toSong

/*
 * "Add songs" for a playlist, the way PixelPlay does it (GPL-3.0-or-later, https://github.com/theovilardo/PixelPlay):
 * a sheet with a search box and every song on the phone, tap to pick as many as you like, then add them at once.
 */

@Composable
internal fun SongPickerSheet(
    alreadyIn: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<YtSong>) -> Unit
) {
    val context = LocalContext.current
    val state by remember(context) { YoutubeServices.get(context).localMusic.state }.collectAsStateWithLifecycle()
    val all: List<LocalSong> = (state as? LocalMusicRepository.State.Ready)?.songs.orEmpty()
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(linkedSetOf<String>()) }

    val shown = remember(all, query) {
        val q = query.trim()
        if (q.isEmpty()) all else all.filter {
            it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true) || it.album.contains(q, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = IsletColors.Card,
        contentColor = IsletColors.Text
    ) {
        Column(Modifier.fillMaxWidth().height(640.dp).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Text("Add songs", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search your songs") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = IsletColors.CardHigh,
                    unfocusedContainerColor = IsletColors.CardHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            )

            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                if (shown.isEmpty()) {
                    Text(
                        if (all.isEmpty()) "No songs on this phone yet." else "No songs match.",
                        color = IsletColors.TextDim,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(shown, key = { it.key }) { song ->
                            val inPlaylist = song.toSong().videoId in alreadyIn
                            val on = song.key in picked
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                                    .background(if (on) IsletColors.Accent.copy(alpha = 0.18f) else IsletColors.CardHigh)
                                    .clickable(enabled = !inPlaylist) {
                                        picked = LinkedHashSet(picked).also { if (!it.add(song.key)) it.remove(song.key) }
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Cover(song.artwork ?: song.songArt, 48, RoundedCornerShape(14.dp))
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if (inPlaylist) "Already in this playlist" else song.artist.ifBlank { "<unknown>" },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = IsletColors.TextDim
                                    )
                                }
                                if (on) {
                                    Box(
                                        Modifier.size(28.dp).clip(CircleShape).background(IsletColors.Accent),
                                        contentAlignment = Alignment.Center
                                    ) { Icon(Icons.Rounded.Check, contentDescription = "Picked", tint = IsletColors.OnAccent, modifier = Modifier.size(18.dp)) }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val chosen = all.filter { it.key in picked }.map { it.toSong() }
                    onConfirm(chosen)
                },
                enabled = picked.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = IsletColors.Accent, contentColor = IsletColors.OnAccent),
                modifier = Modifier.fillMaxWidth().height(54.dp).padding(vertical = 0.dp)
            ) { Text(if (picked.isEmpty()) "Pick songs to add" else "Add ${picked.size} ${if (picked.size == 1) "song" else "songs"}") }
        }
    }
}
