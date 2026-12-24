package com.islet.android.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.islet.android.youtube.LocalSong
import com.islet.android.youtube.LyricsRepository
import com.islet.android.youtube.SongEdit
import com.islet.android.youtube.YoutubeServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/*
 * Edit song, laid out like PixelPlay's (GPL-3.0-or-later, https://github.com/theovilardo/PixelPlay):
 * cover art on top, then the tag fields, then lyrics with a search button. What is changed here is kept
 * in Islet and shown everywhere in it; the audio file's own tags are left alone.
 */

@Composable
internal fun SongEditorDialog(song: LocalSong, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val services = remember(context) { YoutubeServices.get(context) }
    val scope = rememberCoroutineScope()
    val edit = remember(song.key) { services.songEdits.get(song.key) }
    val lyricsKey = remember(song.key) { LyricsRepository.keyFor(song.artist, song.title) }

    var title by remember { mutableStateOf(edit?.title ?: song.title) }
    var artist by remember { mutableStateOf(edit?.artist ?: song.artist) }
    var album by remember { mutableStateOf(edit?.album ?: song.album) }
    var albumArtist by remember { mutableStateOf(edit?.albumArtist.orEmpty()) }
    var genre by remember { mutableStateOf(edit?.genre ?: song.genres.firstOrNull().orEmpty()) }
    var composer by remember { mutableStateOf(edit?.composer.orEmpty()) }
    var track by remember { mutableStateOf(edit?.trackNumber?.toString().orEmpty()) }
    var disc by remember { mutableStateOf(edit?.discNumber?.toString().orEmpty()) }
    var lyrics by remember { mutableStateOf(services.lyrics.savedText(lyricsKey)) }
    var cover by remember { mutableStateOf(edit?.cover?.takeIf { File(it).isFile }) }
    var searching by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) { saveCover(context, uri, services.songEdits.coverFile(song.key)) }
            if (saved != null) cover = saved.absolutePath else Toast.makeText(context, "Couldn't use that picture", Toast.LENGTH_SHORT).show()
        }
    }

    fun save() {
        val saved = SongEdit(
            title = title.trim().takeIf { it.isNotEmpty() && it != song.title },
            artist = artist.trim().takeIf { it.isNotEmpty() && it != song.artist },
            album = album.trim().takeIf { it.isNotEmpty() && it != song.album },
            albumArtist = albumArtist.trim().ifEmpty { null },
            genre = genre.trim().ifEmpty { null },
            composer = composer.trim().ifEmpty { null },
            trackNumber = track.trim().toIntOrNull()?.takeIf { it > 0 },
            discNumber = disc.trim().toIntOrNull()?.takeIf { it > 0 },
            cover = cover
        )
        services.songEdits.put(song.key, saved)
        if (cover == null) services.songEdits.coverFile(song.key).delete()
        if (lyrics != services.lyrics.savedText(lyricsKey)) services.lyrics.saveManual(lyricsKey, lyrics)
        services.localMusic.refresh()
        onDismiss()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF111116))) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(bottom = 120.dp)
            ) {
                Text("Edit song", style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(vertical = 20.dp))

                Column(
                    Modifier.fillMaxWidth().background(IsletColors.Card, RoundedCornerShape(28.dp)).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Cover art", style = MaterialTheme.typography.titleLarge)
                    Cover(cover ?: song.artwork ?: song.songArt, 220, RoundedCornerShape(34.dp))
                    Text(
                        "Pick a picture to use as this song's cover in Islet.",
                        color = IsletColors.TextDim,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = { picker.launch("image/*") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3E465C), contentColor = Color(0xFFDDE3F5))
                    ) { Text("Change cover art") }
                    if (cover != null) {
                        Button(
                            onClick = { cover = null },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8F1D1D), contentColor = Color(0xFFFFDAD6))
                        ) { Text("Delete cover art") }
                    }
                }

                Field("Title", title, Color(0xFFE3BAE0)) { title = it }
                Field("Artist", artist, Color(0xFFB9C8FF)) { artist = it }
                Field("Album", album, Color(0xFFE3BAE0)) { album = it }
                Field("Album artist", albumArtist) { albumArtist = it }
                Field("Genre", genre) { genre = it }
                Field("Composer", composer, Color(0xFFE3BAE0)) { composer = it }
                Field("Track number", track, keyboard = KeyboardType.Number) { track = it.filter(Char::isDigit).take(4) }
                Field("Disc number", disc, keyboard = KeyboardType.Number) { disc = it.filter(Char::isDigit).take(3) }

                Text("Lyrics", color = Color(0xFFB9C8FF), modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
                Row(verticalAlignment = Alignment.Top) {
                    OutlinedTextField(
                        value = lyrics,
                        onValueChange = { lyrics = it },
                        placeholder = { Text("Lyrics, or timed lines like [01:23.45]words") },
                        minLines = 5,
                        maxLines = 10,
                        colors = fieldColors(),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        Modifier.padding(start = 12.dp, top = 8.dp).size(56.dp).background(Color(0xFF3E465C), CircleShape)
                            .clickable(enabled = !searching) {
                                searching = true
                                scope.launch {
                                    val found = runCatching {
                                        services.lyrics.load(lyricsKey, artist, title, album, song.durationMs, force = true)
                                    }.getOrNull()
                                    searching = false
                                    when {
                                        found == null || found.isEmpty ->
                                            Toast.makeText(context, found?.note?.ifBlank { null } ?: "No lyrics found", Toast.LENGTH_LONG).show()
                                        else -> {
                                            lyrics = if (found.synced.isNotEmpty()) {
                                                found.synced.joinToString("\n") { l ->
                                                    val t = l.timeMs / 10
                                                    "[%02d:%02d.%02d]%s".format(t / 6000, (t / 100) % 60, t % 100, l.text)
                                                }
                                            } else found.plain.orEmpty()
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search lyrics", tint = Color.White)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Changes stay in Islet. The song's own file is not changed.",
                    color = IsletColors.TextDim,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)
                    .background(Color(0xFF1B1B20), RoundedCornerShape(40.dp)).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3E465C), contentColor = Color(0xFFDDE3F5)),
                    modifier = Modifier.height(54.dp)
                ) { Text("Cancel") }
                Button(
                    onClick = { save() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB9C8FF), contentColor = Color(0xFF0F1B4D)),
                    modifier = Modifier.height(54.dp)
                ) { Text("Save") }
            }
        }
    }
}

@Composable
private fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color(0xFF26262B),
    unfocusedContainerColor = Color(0xFF26262B),
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent
)

@Composable
private fun Field(
    label: String,
    value: String,
    labelColor: Color = IsletColors.Text,
    keyboard: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit
) {
    Text(label, color = labelColor, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        colors = fieldColors(),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

/** Reads the picked picture, shrinks it to at most 1024 px and saves it as JPEG. */
private fun saveCover(context: android.content.Context, uri: Uri, target: File): File? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return@runCatching null
    val scale = 1024f / maxOf(bitmap.width, bitmap.height)
    val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
    target.parentFile?.mkdirs()
    target.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    target
}.getOrNull()
