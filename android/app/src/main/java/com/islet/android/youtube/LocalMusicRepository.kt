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
 * The songs saved on this phone, read straight from its music storage (the Music/Islet folder),
 * so they are there with no internet. The download list adds the cover and the YouTube id.
 *
 * The list updates by itself when files are added or deleted, and when a download finishes.
 */
@OptIn(FlowPreview::class)
class LocalMusicRepository(
    private val context: Context,
    private val store: YoutubeDownloadStore,
    scope: CoroutineScope,
    private val http: OkHttpClient
) {
    sealed interface State {
        data object Loading : State
        data class Ready(val songs: List<LocalSong>) : State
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
                onSuccess = { State.Ready(it) },
                onFailure = { State.Failed(it.message ?: "Couldn't read your songs") }
            )
            // Covers that were never saved can be fetched now that the list is up
            runCatching { backfillCovers() }
        }
    }

    private fun query(): List<LocalSong> {
        val records = store.records.value.filter { it.state == DownloadState.DONE && it.fileUri != null }
        // Join by the file's number, so external and external_primary addresses both match
        val recordsById = records.mapNotNull { record ->
            runCatching { ContentUris.parseId(Uri.parse(record.fileUri)) }.getOrNull()?.let { it to record }
        }.toMap()

        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DISPLAY_NAME
        )
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(Environment.DIRECTORY_MUSIC + "/" + YoutubeDownloadWorker.FOLDER + "%"))
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_EXCLUDE)
        }

        val songs = ArrayList<LocalSong>()
        context.contentResolver.query(collection, projection, args, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val record = recordsById[id]
                val displayName = cursor.getString(6).orEmpty().substringBeforeLast('.')
                val title = cursor.cleanText(1) ?: record?.title ?: displayName
                val artist = cursor.cleanText(2) ?: record?.artist.orEmpty()
                val album = cursor.cleanText(3).orEmpty()
                val duration = cursor.getLong(4).takeIf { it > 0 } ?: record?.durationMs ?: 0L
                val added = cursor.getLong(5) * 1000L
                val uri = ContentUris.withAppendedId(collection, id).toString()
                val cover = record?.artworkPath?.takeIf { File(it).isFile } ?: record?.thumbnailUrl
                songs += LocalSong(
                    key = record?.videoId ?: uri,
                    uri = uri,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = duration,
                    addedAtMs = if (added > 0) added else record?.updatedAt ?: 0L,
                    videoId = record?.videoId,
                    artwork = cover
                )
            }
        }
        return LocalSongs.dedupe(songs)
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
            val songs = runCatching { query() }.getOrNull() ?: return
            _state.value = State.Ready(songs)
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
