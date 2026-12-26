package com.islet.android.ui

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islet.android.youtube.PlayerConnection
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/*
 * "Next up", laid out like PixelPlay's queue sheet (GPL-3.0-or-later, https://github.com/theovilardo/PixelPlay):
 * the playing song on top in a pill, then the songs lined up, each with a handle to drag it to a new place
 * and a button to take it out of the queue.
 */

@Composable
internal fun QueueSheet(player: PlayerConnection, tint: Color, onDismiss: () -> Unit) {
    val queue by player.queue.collectAsStateWithLifecycle()
    val position by player.queuePosition.collectAsStateWithLifecycle()
    val current = queue.getOrNull(position)
    val upcoming = remember(queue, position) { queue.drop(position + 1) }

    // The list as it is being dragged; it follows the player again as soon as the player reports the move
    var shown by remember(upcoming) { mutableStateOf(upcoming) }
    val keys = remember(shown) {
        val seen = HashMap<String, Int>()
        shown.map { entry ->
            val n = seen.merge(entry.mediaId, 1, Int::plus) ?: 1
            "${entry.mediaId}#$n"
        }
    }

    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val a = from.index
        val b = to.index
        if (a in shown.indices && b in shown.indices) {
            shown = shown.toMutableList().apply { add(b, removeAt(a)) }
            player.moveInQueue(position + 1 + a, position + 1 + b)
        }
    }

    val panel = lerp(Color(0xFF14151A), tint, 0.10f)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = panel,
        contentColor = Color.White
    ) {
        Column(Modifier.fillMaxWidth().height(620.dp).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Text("Next up", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 6.dp))
            Text(
                "${queue.size} ${if (queue.size == 1) "track" else "tracks"} lined up.",
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 14.dp)
            )

            current?.let { song ->
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cover(song.artworkUrl, 52, CircleShape)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(song.title, color = lerp(tint, Color.White, 0.5f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(song.artist, color = lerp(tint, Color.White, 0.5f).copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Box(Modifier.height(10.dp))
            }

            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nothing is lined up after this song.", color = Color.White.copy(alpha = 0.6f))
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(shown, key = { i, _ -> keys[i] }) { i, entry ->
                        ReorderableItem(reorder, key = keys[i]) { dragging ->
                            val container by animateColorAsState(
                                if (dragging) lerp(Color.Black, tint, 0.3f) else Color.Black.copy(alpha = 0.5f),
                                label = "queue row"
                            )
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(container)
                                    .clickable { player.skipTo(entry.index) }.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.DragIndicator,
                                    contentDescription = "Drag to move",
                                    tint = Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier.size(34.dp).draggableHandle()
                                )
                                Cover(entry.artworkUrl, 54, RoundedCornerShape(14.dp))
                                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                    Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        entry.artist.ifBlank { "<unknown>" },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = Color.White.copy(alpha = 0.65f),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                Box(
                                    Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))
                                        .clickable { player.removeFromQueue(entry.index) },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Rounded.Close, contentDescription = "Remove from queue", modifier = Modifier.size(20.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
