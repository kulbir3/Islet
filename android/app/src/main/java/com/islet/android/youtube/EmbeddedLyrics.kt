package com.islet.android.youtube

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.MetadataRetriever
import androidx.media3.extractor.metadata.id3.CommentFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.concurrent.TimeUnit

/*
 * Lyrics that come with the song: written inside the audio file, or in a .lrc file next to it.
 * Which tag fields count as lyrics, and which is preferred, follows PixelPlay's EmbeddedLyricsInspector
 * (GPL-3.0-or-later, https://github.com/theovilardo/PixelPlay); the tags are read with Media3 here.
 */
object EmbeddedLyrics {
    // The historical order first: it decides which field wins ties.
    private val CANONICAL_KEYS = listOf("LYRICS", "SYNCEDLYRICS", "TTML", "UNSYNCEDLYRICS")

    // ID3 frames with a description surface as LYRICS:<DESC>; Vorbis comments carry LYRICS-ENG, UNSYNCED LYRICS and so on.
    private val LYRICS_KEY_REGEX =
        Regex("^(?:(?:UN)?SYNCED[ _-]?)?LYRICS(?:[:\\-_ ].*)?$|^TTML(?:[:\\-_ ].*)?$")

    private val TIMESTAMP_REGEX = Regex("""\[\d{1,2}:\d{2}|<\d{1,2}:\d{2}""")
    private val XML_OR_JSON = Regex("""^(?:<\?xml\b|<!doctype\b|<(?:html|tt|lyrics?|transcript|subtitles?)\b|\{\s*"|\[\s*\{)""", RegexOption.IGNORE_CASE)

    fun isLyricsKey(key: String): Boolean = LYRICS_KEY_REGEX.matches(key.trim().uppercase())

    /** The lyrics text of a song: from its file's tags, or from a .lrc file beside it. Null when it has none. Slow: call off the main thread. */
    suspend fun read(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        sidecar(context, uri) ?: tags(context, uri)
    }

    private fun tags(context: Context, uri: Uri): String? = runCatching {
        val groups = MetadataRetriever.retrieveMetadata(context, MediaItem.fromUri(uri)).get(10, TimeUnit.SECONDS)
        val found = ArrayList<Pair<String, String>>()
        for (g in 0 until groups.length) {
            val group = groups[g]
            for (t in 0 until group.length) {
                val metadata = group.getFormat(t).metadata ?: continue
                for (i in 0 until metadata.length()) {
                    when (val entry = metadata[i]) {
                        // MP3: both USLT (lyrics) and COMM (comments) are read as comment frames, so only text that looks like lyrics counts
                        is CommentFrame -> if (looksLikeLyrics(entry.text)) found += (entry.description.ifBlank { "LYRICS" }) to entry.text
                        // M4A: the lyrics atom arrives as USLT; MP3: TXXX:LYRICS
                        is TextInformationFrame -> {
                            val key = if (entry.id == "TXXX") (entry.description ?: "") else entry.id
                            if (entry.id == "USLT" || isLyricsKey(key)) {
                                entry.values.forEach { found += key.ifBlank { "LYRICS" } to it }
                            }
                        }
                        // FLAC and Ogg
                        is VorbisComment -> if (isLyricsKey(entry.key)) found += entry.key to entry.value
                        else -> Unit
                    }
                }
            }
        }
        pick(found)
    }.onFailure { Timber.w("Could not read tags of $uri: ${it.message}") }.getOrNull()

    /** The best readable field: ranked by key, then one that looks timed, otherwise the first. */
    internal fun pick(fields: List<Pair<String, String>>): String? {
        val readable = fields
            .sortedWith(
                compareBy<Pair<String, String>> {
                    CANONICAL_KEYS.indexOf(it.first.trim().uppercase()).let { index -> if (index >= 0) index else CANONICAL_KEYS.size }
                }.thenBy { it.first.trim().uppercase() }
            )
            .map { it.second.trim() }
            .filter { it.isNotBlank() && !XML_OR_JSON.containsMatchIn(it) }
        return readable.firstOrNull { TIMESTAMP_REGEX.containsMatchIn(it) } ?: readable.firstOrNull()
    }

    private fun looksLikeLyrics(text: String): Boolean =
        text.isNotBlank() && (TIMESTAMP_REGEX.containsMatchIn(text) || text.count { it == '\n' } >= 3)

    /** A .lrc (or .txt) file with the song's name, in the song's folder. Reading it may be refused by Android; that is not an error. */
    private fun sidecar(context: Context, uri: Uri): String? = runCatching {
        val path = pathOf(context, uri) ?: return@runCatching null
        val song = File(path)
        val directory = song.parentFile ?: return@runCatching null
        for (extension in listOf("lrc", "txt")) {
            val file = File(directory, "${song.nameWithoutExtension}.$extension")
            if (!file.isFile || !file.canRead() || file.length() > 512 * 1024) continue
            val text = file.readText().trim()
            if (text.isNotBlank() && !XML_OR_JSON.containsMatchIn(text)) return@runCatching text
        }
        null
    }.getOrNull()

    private fun pathOf(context: Context, uri: Uri): String? = runCatching {
        if (uri.scheme == "file") return uri.path
        @Suppress("DEPRECATION")
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull()
}
