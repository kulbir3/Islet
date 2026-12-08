package com.islet.android.local

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.islet.android.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

/** One audio file that is already on the phone, found through MediaStore. */
data class LocalSong(
    /** MediaStore's id for the file. */
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** When the file was added to the phone, in milliseconds. */
    val addedAtMs: Long,
    /** content:// Uri the player opens. */
    val uri: String,
    /** content:// Uri of the cover, when the phone has one for this album. */
    val artworkUri: String?
) {
    /** The id this song is played and listed under, kept apart from YouTube ids. */
    val playerId: String get() = DeviceMusic.ID_PREFIX + id
}

/**
 * The music that is already on the phone: anything MediaStore calls audio, whichever app put it
 * there. This is what makes songs downloaded before Islet (or by another app) show up. Reading
 * needs the audio permission on Android 13+, and storage permission before that.
 */
object DeviceMusic {
    const val ID_PREFIX = "local:"

    /** Anything shorter than this is a notification or a recording, not a song. */
    private const val MIN_DURATION_MS = 5_000L

    /** Where this app saves the songs it downloads, as it appears inside a file path. */
    private const val OWN_DOWNLOADS_SEGMENT = "/Music/Islet/"

    private val ALBUM_ART_BASE: Uri = Uri.parse("content://media/external/audio/albumart")

    private val MIDI_MIME_TYPES = arrayOf("audio/midi", "audio/x-midi", "audio/sp-midi", "audio/x-mid")
    private val MIDI_EXTENSIONS = arrayOf("%.mid", "%.midi")

    fun isLocalId(id: String): Boolean = id.startsWith(ID_PREFIX)

    /** The content:// Uri a local id plays from, or null when [id] is not a local one. */
    fun uriFor(id: String): String? =
        id.removePrefix(ID_PREFIX).toLongOrNull()
            ?.let { ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it).toString() }

    /**
     * The rows worth showing as songs.
     *
     * The length is not trusted on its own: a downloaded stream is often indexed with no duration
     * at all (or with `IS_MUSIC` left at 0, which is why that column is not used), and a song the
     * user chose to download must never be hidden by a length filter. Files in this app's own
     * folder and MIDI files always pass; everything else has to be long enough to be music.
     */
    private fun selection(): Pair<String, Array<String>> {
        val mimePlaceholders = MIDI_MIME_TYPES.joinToString(",") { "?" }
        val extensions = MIDI_EXTENSIONS.joinToString(" OR ") { "LOWER(${MediaStore.Audio.Media.DATA}) LIKE ?" }
        val selection = buildString {
            append("(")
            append("${MediaStore.Audio.Media.DURATION} >= ?")
            append(" OR LOWER(COALESCE(${MediaStore.Audio.Media.MIME_TYPE}, '')) IN ($mimePlaceholders)")
            append(" OR $extensions")
            append(" OR ${MediaStore.Audio.Media.DATA} LIKE '%$OWN_DOWNLOADS_SEGMENT%'")
            append(")")
            append(" AND COALESCE(${MediaStore.Audio.Media.TITLE}, '') != ''")
            append(" AND ${MediaStore.Audio.Media.DATA} IS NOT NULL")
        }
        return selection to (arrayOf(MIN_DURATION_MS.toString()) + MIDI_MIME_TYPES + MIDI_EXTENSIONS)
    }

    /** Every song on the phone, newest first. Empty without the permission. */
    fun load(context: Context): List<LocalSong> {
        if (!Permissions.canReadAudio(context)) return emptyList()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.ALBUM_ID
        )
        val (where, whereArgs) = selection()
        val found = ArrayList<LocalSong>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                where,
                whereArgs,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val albumId = cursor.getLong(albumIdCol)
                    val addedSeconds = cursor.getLong(addedCol)
                    found += LocalSong(
                        id = id,
                        title = cursor.getString(titleCol)?.cleanTag() ?: "Unknown song",
                        artist = cursor.getString(artistCol)?.cleanTag().orEmpty(),
                        album = cursor.getString(albumCol)?.cleanTag().orEmpty(),
                        durationMs = cursor.getLong(durationCol),
                        addedAtMs = if (addedSeconds > 0) addedSeconds * 1000 else 0L,
                        uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString(),
                        artworkUri = if (albumId > 0) {
                            ContentUris.withAppendedId(ALBUM_ART_BASE, albumId).toString()
                        } else {
                            null
                        }
                    )
                }
            }
        }.onFailure { Timber.w(it, "Could not read the music on this phone") }
        return found
    }

    /** MediaStore writes "<unknown>" for missing tags; that is not worth showing. */
    private fun String.cleanTag(): String = if (this == MediaStore.UNKNOWN_STRING) "" else trim()
}

/** Keeps the songs found on the phone, and looks again when the phone's music changes. */
class DeviceMusicRepository(context: Context, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    private val _songs = MutableStateFlow<List<LocalSong>>(emptyList())
    val songs: StateFlow<List<LocalSong>> = _songs.asStateFlow()

    private var scan: Job? = null
    private var pending: Job? = null

    init {
        // A song saved by any app, this one included, becomes part of the library on its own
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) = scheduleRefresh()
        }
        runCatching {
            app.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        }.onFailure { Timber.w(it, "Could not watch the phone's music") }
    }

    /** Reads the phone's music again. Cheap to call often: a scan already running is reused. */
    fun refresh() {
        if (!Permissions.canReadAudio(app)) {
            _songs.value = emptyList()
            return
        }
        if (scan?.isActive == true) return
        scan = scope.launch(Dispatchers.IO) { _songs.value = DeviceMusic.load(app) }
    }

    /** MediaStore reports every file of a download one by one, so wait for it to settle. */
    private fun scheduleRefresh() {
        pending?.cancel()
        pending = scope.launch {
            delay(SCAN_SETTLE_MS)
            refresh()
        }
    }

    private companion object {
        const val SCAN_SETTLE_MS = 2_000L
    }
}
