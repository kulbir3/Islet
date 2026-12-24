package com.islet.android.ui

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islet.android.youtube.AudioMeta
import com.islet.android.youtube.AudioMetaUtils
import com.islet.android.youtube.LocalSong
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.cover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * The song options sheet, laid out and worked like PixelPlay's (GPL-3.0-or-later,
 * https://github.com/theovilardo/PixelPlay): Play, like and share on top, the queue and playlist buttons,
 * delete, "set as sound", and an Options and an Info tab. The ringtone and delete steps follow PixelPlay's.
 */

private val PlayBlue = Color(0xFF2F4B82)
private val QueuePurple = Color(0xFF5A3B5D)
private val NextPink = Color(0xFFE3BAE0)
private val SlateButton = Color(0xFF3E465C)
private val DeleteRed = Color(0xFF8F1D1D)
private val RoundGray = Color(0xFF3A3A40)
private val TabSelected = Color(0xFFB9C8FF)

/** One song as the sheet shows it: the entry that goes in playlists and Liked, and its file when it has one. */
internal class SheetSong(
    val entry: YtSong,
    val local: LocalSong?,
    val album: String
)

private enum class Tone(val label: String, val type: Int, val flag: String, val icon: ImageVector) {
    Ringtone("Ringtone", RingtoneManager.TYPE_RINGTONE, MediaStore.Audio.Media.IS_RINGTONE, Icons.Rounded.RingVolume),
    Notification("Notification", RingtoneManager.TYPE_NOTIFICATION, MediaStore.Audio.Media.IS_NOTIFICATION, Icons.Rounded.NotificationsActive),
    Alarm("Alarm", RingtoneManager.TYPE_ALARM, MediaStore.Audio.Media.IS_ALARM, Icons.Rounded.Alarm)
}

@Composable
internal fun SongOptionsSheet(
    song: SheetSong,
    onDismiss: () -> Unit,
    onAddToPlaylist: (YtSong) -> Unit,
    onEdit: (() -> Unit)?
) {
    val context = LocalContext.current
    val services = remember(context) { YoutubeServices.get(context) }
    val player = services.player
    val liked by services.favorites.songs.collectAsStateWithLifecycle()
    val isLiked = liked.any { it.videoId == song.entry.videoId }
    val local = song.local
    // Only a file that isn't a downloaded YouTube song can be deleted from here
    val canDelete = local != null && local.videoId == null
    val canTone = local != null
    var tab by remember { mutableStateOf(0) }
    var askDelete by remember { mutableStateOf(false) }
    var askTone by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            services.localMusic.refresh()
            toast("Deleted")
            onDismiss()
        }
    }

    fun delete() {
        val uri = Uri.parse(local?.uri ?: return)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // Android asks the user once; the file goes to the trash and is deleted for good after 30 days
                val request = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            } else {
                try {
                    context.contentResolver.delete(uri, null, null)
                    services.localMusic.refresh()
                    toast("Deleted")
                    onDismiss()
                } catch (e: RecoverableSecurityException) {
                    deleteLauncher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
                }
            }
        }.onFailure { toast("Couldn't delete this song") }
    }

    fun setTone(tone: Tone) {
        val uri = Uri.parse(local?.uri ?: return)
        if (!Settings.System.canWrite(context)) {
            toast("Allow Islet to change system settings, then choose this again")
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        runCatching {
            // Same as PixelPlay: mark the file as a tone first, then make it the default
            runCatching {
                context.contentResolver.update(uri, ContentValues().apply { put(tone.flag, true) }, null, null)
            }
            RingtoneManager.setActualDefaultRingtoneUri(context, tone.type, uri)
            toast("\"${song.entry.title}\" is now your ${tone.label.lowercase()}")
        }.onFailure { toast("Couldn't set it: ${it.localizedMessage ?: "unknown error"}") }
    }

    fun share() {
        val intent = if (local != null) {
            Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, Uri.parse(local.uri))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "${song.entry.title} — ${song.entry.artist}\nhttps://music.youtube.com/watch?v=${song.entry.videoId}")
            }
        }
        context.startActivity(Intent.createChooser(intent, "Share song"))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = IsletColors.Card,
        contentColor = IsletColors.Text
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(song.entry.cover, 76, RoundedCornerShape(22.dp))
                Text(
                    song.entry.title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 16.dp)
                )
                if (onEdit != null) {
                    RoundButton(Icons.Rounded.Edit, "Edit song", size = 56) { onEdit() }
                }
            }
            Spacer(Modifier.height(16.dp))

            if (tab == 0) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        WideButton("Play", Icons.Rounded.PlayArrow, PlayBlue, Color.White, Modifier.weight(1f).height(62.dp)) {
                            if (local != null) player.playLocal(listOf(local), 0) else player.playSongs(listOf(song.entry), 0)
                            onDismiss()
                        }
                        RoundButton(
                            if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            "Like", size = 62, tint = if (isLiked) IsletColors.Accent else Color.White
                        ) { services.favorites.toggle(song.entry) }
                        RoundButton(Icons.Rounded.Share, "Share", size = 62) { share() }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WideButton("Add to queue", Icons.Rounded.QueueMusic, QueuePurple, Color(0xFFF3D9F1), Modifier.weight(1f).height(54.dp)) {
                            if (local != null) player.addLocalToQueue(local) else player.addToQueue(song.entry)
                            toast("Added to queue")
                            onDismiss()
                        }
                        WideButton("Next", Icons.Rounded.SkipNext, NextPink, Color(0xFF3A2438), Modifier.weight(0.8f).height(54.dp)) {
                            if (local != null) player.playNextLocal(local) else player.playNext(song.entry)
                            toast("Playing next")
                            onDismiss()
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WideButton("Playlist", Icons.Rounded.Add, SlateButton, Color(0xFFDDE3F5), Modifier.weight(1f).height(54.dp)) {
                            onDismiss()
                            onAddToPlaylist(song.entry)
                        }
                        if (canDelete) {
                            WideButton("Delete", Icons.Rounded.Delete, DeleteRed, Color(0xFFFFDAD6), Modifier.weight(1f).height(54.dp)) {
                                askDelete = true
                            }
                        }
                    }
                    if (canTone) {
                        WideButton("Set as sound", Icons.Rounded.NotificationsActive, SlateButton, Color(0xFFDDE3F5), Modifier.fillMaxWidth().height(54.dp)) {
                            askTone = true
                        }
                    }
                    SheetExtras(song)
                }
            } else {
                SongInfo(song)
            }

            Spacer(Modifier.height(16.dp))
            TabSwitch(tab) { tab = it }
        }
    }

    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            containerColor = IsletColors.Card,
            title = { Text("Delete song?") },
            text = { Text("\"${song.entry.title}\" will be deleted from your phone.") },
            confirmButton = { TextButton(onClick = { askDelete = false; delete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Cancel") } }
        )
    }

    if (askTone) {
        AlertDialog(
            onDismissRequest = { askTone = false },
            containerColor = IsletColors.Card,
            shape = RoundedCornerShape(32.dp),
            title = { Text("Set as sound") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tone.entries.forEach { tone ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(IsletColors.CardHigh)
                                .clickable { askTone = false; setTone(tone) }.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(tone.icon, contentDescription = null, modifier = Modifier.size(22.dp))
                            Text(tone.label, modifier = Modifier.padding(start = 14.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { askTone = false }) { Text("Cancel") } }
        )
    }
}

/** What Islet adds to PixelPlay's list: hide a song from the library, open it in YouTube Music. */
@Composable
private fun SheetExtras(song: SheetSong) {
    val context = LocalContext.current
    val local = song.local
    val youtubeId = local?.videoId ?: song.entry.videoId.takeIf { song.entry.localUri == null }

    if (local != null) {
        val prefs = remember { context.getSharedPreferences("islet_song_settings", Context.MODE_PRIVATE) }
        var hidden by remember(local.key) { mutableStateOf(prefs.getStringSet("hidden_songs", emptySet())?.contains(local.key) == true) }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(IsletColors.CardHigh).padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Hide from Library", modifier = Modifier.weight(1f))
            Switch(checked = hidden, onCheckedChange = { hide ->
                hidden = hide
                val current = prefs.getStringSet("hidden_songs", emptySet()).orEmpty().toMutableSet()
                if (hide) current.add(local.key) else current.remove(local.key)
                prefs.edit().putStringSet("hidden_songs", current).apply()
                YoutubeServices.get(context).localMusic.refresh()
            })
        }
    }
    if (youtubeId != null) {
        WideButton("Open in YouTube Music", Icons.Rounded.MusicNote, IsletColors.CardHigh, IsletColors.Text, Modifier.fillMaxWidth().height(50.dp)) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/watch?v=$youtubeId")))
        }
    }
}

@Composable
private fun SongInfo(song: SheetSong) {
    val context = LocalContext.current
    val local = song.local
    var meta by remember(song.entry.videoId) { mutableStateOf<AudioMeta?>(null) }
    var path by remember(song.entry.videoId) { mutableStateOf<String?>(null) }

    LaunchedEffect(local?.uri) {
        if (local == null) return@LaunchedEffect
        val uri = Uri.parse(local.uri)
        withContext(Dispatchers.IO) {
            meta = AudioMetaUtils.read(context, uri)
            path = locationOf(context, uri)
        }
    }

    val edit = remember(local?.key) { local?.let { YoutubeServices.get(context).songEdits.get(it.key) } }
    Column(Modifier.verticalScroll(rememberScrollState()).height(330.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InfoRow(Icons.Rounded.AccessTime, "Duration", formatDuration(song.entry.durationMs))
        if (song.album.isNotBlank()) InfoRow(Icons.Rounded.Album, "Album", song.album)
        InfoRow(Icons.Rounded.Person, "Artist", song.entry.artist.ifBlank { "<unknown>" })
        edit?.composer?.takeIf { it.isNotBlank() }?.let { InfoRow(Icons.Rounded.MusicNote, "Composer", it) }
        edit?.genre?.takeIf { it.isNotBlank() }?.let { InfoRow(Icons.Rounded.QueueMusic, "Genre", it) }
        meta?.label?.let { InfoRow(Icons.Rounded.Info, "Song info", it) }
        path?.let { InfoRow(Icons.Rounded.Description, "Path", it) }
    }
}

/** Where the file is on the phone, as far as Android tells us. */
private fun locationOf(context: Context, uri: Uri): String? {
    val resolver = context.contentResolver
    runCatching {
        @Suppress("DEPRECATION")
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { return it }
        }
    }
    return runCatching {
        resolver.query(
            uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME), null, null, null
        )?.use { c ->
            if (c.moveToFirst()) "${c.getString(0).orEmpty()}${c.getString(1).orEmpty()}".takeIf { it.isNotBlank() } else null
        }
    }.getOrNull()
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(total / 60, total % 60)
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(IsletColors.CardHigh).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = IsletColors.TextDim, modifier = Modifier.size(22.dp))
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, fontSize = 16.sp)
            Text(value, color = IsletColors.TextDim, fontSize = 14.sp)
        }
    }
}

@Composable
private fun WideButton(
    label: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier.clip(CircleShape).background(container).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
        Text(label, color = content, fontSize = 17.sp, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun RoundButton(icon: ImageVector, description: String, size: Int, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(RoundGray).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(26.dp)) }
}

@Composable
private fun TabSwitch(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(36.dp)).background(Color(0xFF2A2A2E)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf("OPTIONS" to Icons.Rounded.Menu, "INFO" to Icons.Rounded.Info).forEachIndexed { index, (label, icon) ->
            val on = index == selected
            Row(
                Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(28.dp))
                    .background(if (on) TabSelected else Color(0xFF111114))
                    .clickable { onSelect(index) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = if (on) Color(0xFF0F1B4D) else IsletColors.Text, modifier = Modifier.size(22.dp))
                Text(label, color = if (on) Color(0xFF0F1B4D) else IsletColors.Text, fontSize = 16.sp, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
}
