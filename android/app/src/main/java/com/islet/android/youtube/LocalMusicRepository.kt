package com.islet.android.youtube

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.islet.android.Permissions
import com.islet.android.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File

/**
 * The songs on this phone, read straight from its music storage, so they are there with no internet.
 *
 * With permission to read music it takes every song on the phone (all folders and memory cards),
 * and leaves out ringtones, notification sounds, alarms and clips shorter than the limit in the
 * settings. Without that permission it only sees the Music/Islet folder, which Islet itself writes
 * to, and [State.Ready.limited] is true so the app can ask for access. The download list adds the
 * YouTube id and the cover of downloaded songs.
 *
 * The list updates by itself when files are added or deleted, and when a download finishes.
 */
@OptIn(FlowPreview::class)
class LocalMusicRepository(
    private val context: Context,
    private val store: YoutubeDownloadStore,
    scope: CoroutineScope,
    private val http: OkHttpClient,
    private val edits: SongEditStore
) {
    sealed interface State {
        data object Loading : State
        /** [limited] is true when only Islet's own folder could be read, because access to the music on the phone wasn't given. */
        data class Ready(val songs: List<LocalSong>, val limited: Boolean = false) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    private val refreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val loadLock = Mutex()
    private val coverDirectory = File(context.filesDir, "covers")

    init {
        // Files added or removed anywhere on the phone
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshRequests.tryEmit(Unit)
            }
        }
        context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)

        // A download finishing or being removed from the list. Progress ticks don't count.
        val downloadsChanged = store.records
            .map { list -> list.filter { it.state == DownloadState.DONE }.map { it.videoId to it.fileUri } }
            .distinctUntilChanged()
            .map { }

        scope.launch(Dispatchers.IO) {
            merge(refreshRequests, downloadsChanged).debounce(300).collect { load() }
        }
        scope.launch(Dispatchers.IO) { load() }
    }

    /** Reads the storage again, e.g. after a permission was granted. */
    fun refresh() {
        refreshRequests.tryEmit(Unit)
    }

    private suspend fun load() {
        loadLock.withLock {
            val result = runCatching { query() }
            result.onFailure { Timber.w(it, "Could not read local songs") }
            _state.value = result.fold(
                onSuccess = { State.Ready(it.songs, it.limited) },
                onFailure = { State.Failed(it.message ?: "Couldn't read your songs") }
            )
            // Covers that were never saved can be fetched now that the list is up
            runCatching { backfillCovers() }
        }
    }

    private class Scan(val songs: List<LocalSong>, val limited: Boolean)

    private fun query(): Scan {
        val records = store.records.value.filter { it.state == DownloadState.DONE && it.fileUri != null }
        // Join by the file's number, so external and external_primary addresses both match
        val recordsById = records.mapNotNull { record ->
            runCatching { ContentUris.parseId(Uri.parse(record.fileUri)) }.getOrNull()?.let { it to record }
        }.toMap()

        // All volumes: the phone's memory and any memory card
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.RELATIVE_PATH
        )

        val permitted = Permissions.audioGranted(context)
        val ownFolder = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
        val ownFolderArg = Environment.DIRECTORY_MUSIC + "/" + YoutubeDownloadWorker.FOLDER + "%"
        val selection: String
        val selectionArgs: Array<String>
        if (permitted) {
            // Music, not ringtones or clips. Islet's own downloads always count, whatever their length.
            val minMs = Prefs.minSongSeconds(context) * 1000L
            selection = "((${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ? " +
                "AND COALESCE(${MediaStore.Audio.Media.IS_RINGTONE}, 0) = 0 " +
                "AND COALESCE(${MediaStore.Audio.Media.IS_NOTIFICATION}, 0) = 0 " +
                "AND COALESCE(${MediaStore.Audio.Media.IS_ALARM}, 0) = 0) OR $ownFolder) " +
                "AND COALESCE(${MediaStore.Audio.Media.TITLE}, '') != ''"
            selectionArgs = arrayOf(minMs.toString(), ownFolderArg)
        } else {
            selection = ownFolder
            selectionArgs = arrayOf(ownFolderArg)
        }
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_EXCLUDE)
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_EXCLUDE)
        }

        val genresByMediaId = HashMap<Long, MutableList<String>>()
        runCatching {
            val genreUri = MediaStore.Audio.Genres.getContentUri("external")
            context.contentResolver.query(
                genreUri,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
                null, null, null
            )?.use { genresCursor ->
                while (genresCursor.moveToNext()) {
                    val genreId = genresCursor.getLong(0)
                    val genreName = genresCursor.getString(1)?.trim().orEmpty()
                    if (genreName.isBlank()) continue
                    val membersUri = MediaStore.Audio.Genres.Members.getContentUri("external", genreId)
                    context.contentResolver.query(
                        membersUri,
                        arrayOf(MediaStore.Audio.Media._ID),
                        null, null, null
                    )?.use { members ->
                        while (members.moveToNext()) {
                            genresByMediaId.getOrPut(members.getLong(0)) { mutableListOf() }.add(genreName)
                        }
                    }
                }
            }
        }.onFailure { Timber.w(it, "Could not read music genres") }

        val songs = ArrayList<LocalSong>()
        context.contentResolver.query(collection, projection, args, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val record = recordsById[id]
                val displayName = cursor.getString(7).orEmpty()
                val names = SongNames.resolve(cursor.cleanText(1), cursor.cleanText(2), record?.title, record?.artist, displayName)
                val rawAlbum = cursor.cleanText(3).orEmpty()
                val album = if (SongNames.isFolderName(rawAlbum, cursor.getString(8))) "" else rawAlbum
                val duration = cursor.getLong(4).takeIf { it > 0 } ?: record?.durationMs ?: 0L
                val modified = cursor.getLong(6) * 1000L
                val added = cursor.getLong(5) * 1000L
                val uri = ContentUris.withAppendedId(collection, id).toString()
                // A downloaded song has its cover saved. Any other song shows the picture inside its own file.
                val saved = record?.artworkPath?.takeIf { File(it).isFile } ?: record?.thumbnailUrl
                val key = record?.videoId ?: uri
                // What the song was changed to in Islet's Edit song screen
                val edit = edits.get(key)
                songs += LocalSong(
                    key = key,
                    uri = uri,
                    title = edit?.title?.takeIf { it.isNotBlank() } ?: names.title,
                    artist = edit?.artist?.takeIf { it.isNotBlank() } ?: names.artist,
                    album = edit?.album?.takeIf { it.isNotBlank() } ?: album,
                    durationMs = duration,
                    addedAtMs = if (added > 0) added else if (modified > 0) modified else record?.updatedAt ?: 0L,
                    videoId = record?.videoId,
                    artwork = edit?.cover?.takeIf { File(it).isFile } ?: saved,
                    mediaId = id,
                    modifiedAtMs = modified,
                    folderPath = cursor.getString(8).orEmpty(),
                    genres = edit?.genre?.takeIf { it.isNotBlank() }?.let { listOf(it) }
                        ?: genresByMediaId[id].orEmpty().distinct()
                )
            }
        }
        val hiddenSongs = context.getSharedPreferences("islet_song_settings", Context.MODE_PRIVATE)
            .getStringSet("hidden_songs", emptySet()).orEmpty()
        return Scan(LocalSongs.dedupe(songs.filterNot { it.key in hiddenSongs }), limited = !permitted)
    }

    /** MediaStore writes "<unknown>" for a missing tag. */
    private fun android.database.Cursor.cleanText(column: Int): String? =
        getString(column)?.trim()?.takeIf { it.isNotEmpty() && it != "<unknown>" }

    // region Covers, kept on the phone so they show with no internet

    /** Saves the cover of one downloaded song. Does nothing if it is saved already or can't be fetched. */
    suspend fun cacheCover(videoId: String) {
        val record = store.get(videoId) ?: return
        if (record.artworkPath?.let { File(it).isFile } == true) return
        val url = record.thumbnailUrl ?: return
        val file = fetchCover(videoId, url) ?: return
        store.setArtwork(videoId, file.absolutePath)
    }

    private suspend fun backfillCovers() {
        val missing = store.records.value
            .filter { it.state == DownloadState.DONE && it.thumbnailUrl != null && it.artworkPath?.let { p -> File(p).isFile } != true }
            .take(BACKFILL_LIMIT)
        if (missing.isEmpty()) return
        var saved = 0
        for (record in missing) {
            val file = fetchCover(record.videoId, record.thumbnailUrl ?: continue) ?: continue
            store.setArtwork(record.videoId, file.absolutePath)
            saved++
        }
        if (saved > 0) {
            // Pick the saved covers up in the list
            val scan = runCatching { query() }.getOrNull() ?: return
            _state.value = State.Ready(scan.songs, scan.limited)
        }
    }

    private suspend fun fetchCover(videoId: String, url: String): File? = withContext(Dispatchers.IO) {
        runCatching {
            coverDirectory.mkdirs()
            val target = File(coverDirectory, "$videoId.jpg")
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val bytes = response.body?.bytes() ?: return@runCatching null
                if (bytes.isEmpty() || bytes.size > MAX_COVER_BYTES) return@runCatching null
                target.writeBytes(bytes)
                target
            }
        }.onFailure { Timber.w(it, "Could not save a cover") }.getOrNull()
    }

    // endregion

    private companion object {
        const val BACKFILL_LIMIT = 25
        const val MAX_COVER_BYTES = 3 * 1024 * 1024
    }
}
