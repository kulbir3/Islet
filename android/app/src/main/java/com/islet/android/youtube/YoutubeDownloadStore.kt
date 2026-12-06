package com.islet.android.youtube

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

/** Where download records are kept between launches. */
interface DownloadPersistence {
    fun load(): List<DownloadRecord>
    fun save(records: List<DownloadRecord>)
}

/**
 * Single source of truth for the Downloads page. Workers and view models read and write it;
 * everything is thread-safe. State changes are saved to disk, but progress percentages are not,
 * since they change many times a second and are meaningless after a restart.
 */
class YoutubeDownloadStore(
    private val persistence: DownloadPersistence,
    private val clock: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(SharedPrefsDownloadPersistence(context))

    private val lock = Any()
    private val _records = MutableStateFlow(persistence.load().sortedByDescending { it.updatedAt })

    /** Newest activity first. */
    val records: StateFlow<List<DownloadRecord>> = _records.asStateFlow()

    fun get(videoId: String): DownloadRecord? = _records.value.firstOrNull { it.videoId == videoId }

    /** A track to be queued. */
    data class Entry(
        val videoId: String,
        val title: String,
        val artist: String,
        val thumbnailUrl: String?,
        val durationMs: Long
    )

    /** Adds or replaces a record as QUEUED. */
    fun queue(videoId: String, title: String, artist: String, thumbnailUrl: String?, durationMs: Long) =
        queueAll(listOf(Entry(videoId, title, artist, thumbnailUrl, durationMs)))

    /** Queues many tracks with one state change and one disk write, so big playlists stay cheap. */
    fun queueAll(entries: List<Entry>) = mutate(persist = true) { list ->
        val ids = entries.map { it.videoId }.toSet()
        val now = clock()
        list.filterNot { it.videoId in ids } + entries.map {
            DownloadRecord(
                videoId = it.videoId, title = it.title, artist = it.artist, thumbnailUrl = it.thumbnailUrl,
                durationMs = it.durationMs, state = DownloadState.QUEUED, updatedAt = now
            )
        }
    }

    fun markQueued(videoId: String) = change(videoId, persist = true) {
        it.copy(state = DownloadState.QUEUED, percent = 0, error = null, updatedAt = clock())
    }

    fun markRunning(videoId: String) = change(videoId, persist = true) {
        it.copy(state = DownloadState.RUNNING, percent = 0, error = null, skipped = false, speedBytesPerSec = 0L, updatedAt = clock())
    }

    /** Memory only, and ignored unless the download is still running. */
    fun setProgress(videoId: String, percent: Int, speedBytesPerSec: Long = 0L) = change(videoId, persist = false) {
        if (it.state == DownloadState.RUNNING) {
            it.copy(percent = percent.coerceIn(0, 100), speedBytesPerSec = speedBytesPerSec.coerceAtLeast(0L))
        } else it
    }

    /** [skipped] means the file was already on the device and nothing was downloaded. */
    fun markDone(videoId: String, fileUri: String?, skipped: Boolean = false) = change(videoId, persist = true) {
        it.copy(
            state = DownloadState.DONE, percent = 100, error = null, fileUri = fileUri,
            skipped = skipped, speedBytesPerSec = 0L, updatedAt = clock()
        )
    }

    /** Remembers where this song's cover is saved. Survives restarts. */
    fun setArtwork(videoId: String, path: String) = change(videoId, persist = true) {
        if (it.artworkPath == path) it else it.copy(artworkPath = path)
    }

    fun markFailed(videoId: String, error: String) = change(videoId, persist = true) {
        it.copy(state = DownloadState.FAILED, percent = 0, error = error, speedBytesPerSec = 0L, updatedAt = clock())
    }

    /** Only affects downloads still in progress, so a finished download is never relabelled. */
    fun markCancelled(videoId: String) = change(videoId, persist = true) {
        if (it.isActive) {
            it.copy(state = DownloadState.CANCELLED, percent = 0, error = null, speedBytesPerSec = 0L, updatedAt = clock())
        } else it
    }

    fun remove(videoId: String) = mutate(persist = true) { list -> list.filterNot { it.videoId == videoId } }

    /** Removes completed, failed and cancelled entries, keeping anything still in progress. */
    fun clearFinished() = mutate(persist = true) { list -> list.filter { it.isActive } }

    private fun change(videoId: String, persist: Boolean, transform: (DownloadRecord) -> DownloadRecord) =
        mutate(persist) { list ->
            list.map { if (it.videoId == videoId) transform(it) else it }
        }

    private fun mutate(persist: Boolean, transform: (List<DownloadRecord>) -> List<DownloadRecord>) {
        synchronized(lock) {
            val updated = trim(transform(_records.value)).sortedByDescending { it.updatedAt }
            if (updated == _records.value) return
            _records.value = updated
            if (persist) {
                runCatching { persistence.save(updated) }
                    .onFailure { Timber.w(it, "Could not save downloads") }
            }
        }
    }

    /** Keeps history bounded: oldest finished entries go first, active ones are never dropped. */
    private fun trim(list: List<DownloadRecord>): List<DownloadRecord> {
        if (list.size <= MAX_RECORDS) return list
        val overflow = list.size - MAX_RECORDS
        val dropIds = list.filter { !it.isActive }
            .sortedBy { it.updatedAt }
            .take(overflow)
            .map { it.videoId }
            .toSet()
        return list.filterNot { it.videoId in dropIds }
    }

    companion object {
        const val MAX_RECORDS = 500
    }
}
