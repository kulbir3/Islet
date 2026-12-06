package com.islet.android.youtube

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * Starts, cancels and retries downloads, and keeps the [YoutubeDownloadStore] in step.
 * Every call can be made from a background thread; large batches should be.
 */
class YoutubeDownloadManager(
    private val context: Context,
    private val store: YoutubeDownloadStore
) {
    val records: StateFlow<List<DownloadRecord>> = store.records

    private val workManager get() = WorkManager.getInstance(context)

    fun enqueue(song: YtSong): EnqueueSummary = enqueueAll(listOf(song))

    /**
     * Queues every song that isn't already queued, running or saved. A track that failed or was
     * cancelled earlier is started again. One failing track never stops the others, because each
     * track is its own background job.
     */
    fun enqueueAll(songs: List<YtSong>): EnqueueSummary {
        var active = 0
        var done = 0
        var invalid = 0
        val toStart = ArrayList<YoutubeDownloadStore.Entry>()
        for (song in songs.distinctBy { it.videoId }) {
            if (!YoutubeIds.isValidVideoId(song.videoId)) {
                invalid++
                continue
            }
            when (store.get(song.videoId)?.state) {
                DownloadState.QUEUED, DownloadState.RUNNING -> active++
                DownloadState.DONE -> done++
                DownloadState.FAILED, DownloadState.CANCELLED, null ->
                    toStart += YoutubeDownloadStore.Entry(song.videoId, song.title, song.artist, song.thumbnailUrl, song.durationMs)
            }
        }
        start(toStart)
        return EnqueueSummary(started = toStart.size, alreadyActive = active, alreadyDone = done, invalid = invalid)
    }

    /** Downloads a track again, e.g. after a failure or cancel, or when its file was deleted. */
    fun redownload(videoId: String) {
        val record = store.get(videoId) ?: return
        if (record.isActive) return
        start(listOf(entryOf(record)))
    }

    fun retryFailed(): Int {
        val failed = store.records.value.filter { it.state == DownloadState.FAILED }
        start(failed.map(::entryOf))
        return failed.size
    }

    fun retryCancelled(): Int {
        val cancelled = store.records.value.filter { it.state == DownloadState.CANCELLED }
        start(cancelled.map(::entryOf))
        return cancelled.size
    }

    /** Stops one download and removes its partial file (the worker cleans up when it is cancelled). */
    fun cancel(videoId: String) {
        workManager.cancelUniqueWork(YoutubeDownloadWorker.uniqueWorkName(videoId))
        store.markCancelled(videoId)
    }

    /** Cancels every unfinished download among [videoIds]. Returns how many were cancelled. */
    fun cancel(videoIds: Collection<String>): Int {
        val active = videoIds.filter { store.get(it)?.isActive == true }
        active.forEach { cancel(it) }
        return active.size
    }

    fun cancelAllActive(): Int = cancel(store.records.value.filter { it.isActive }.map { it.videoId })

    /** Removes the entry from the list. An active download is cancelled first. */
    fun remove(videoId: String) {
        if (store.get(videoId)?.isActive == true) {
            workManager.cancelUniqueWork(YoutubeDownloadWorker.uniqueWorkName(videoId))
        }
        store.remove(videoId)
    }

    fun clearFinished() = store.clearFinished()

    /**
     * Records still marked active whose background job no longer exists (the app was killed and
     * the job was lost) would sit in the list forever, so they are flagged as failed.
     */
    suspend fun reconcile() {
        store.records.value.filter { it.isActive }.forEach { record ->
            val infos = workManager
                .getWorkInfosForUniqueWorkFlow(YoutubeDownloadWorker.uniqueWorkName(record.videoId))
                .first()
            if (infos.none { !it.state.isFinished }) {
                store.markFailed(record.videoId, "The download was interrupted. Tap retry.")
            }
        }
    }

    private fun entryOf(r: DownloadRecord) =
        YoutubeDownloadStore.Entry(r.videoId, r.title, r.artist, r.thumbnailUrl, r.durationMs)

    private fun start(entries: List<YoutubeDownloadStore.Entry>) {
        if (entries.isEmpty()) return
        store.queueAll(entries)
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        for (entry in entries) {
            val request = OneTimeWorkRequestBuilder<YoutubeDownloadWorker>()
                .setConstraints(constraints)
                .setInputData(
                    workDataOf(
                        YoutubeDownloadWorker.KEY_VIDEO_ID to entry.videoId,
                        YoutubeDownloadWorker.KEY_TITLE to entry.title,
                        YoutubeDownloadWorker.KEY_ARTIST to entry.artist
                    )
                )
                .build()
            // REPLACE is safe: callers only start tracks that are not currently active.
            workManager.enqueueUniqueWork(
                YoutubeDownloadWorker.uniqueWorkName(entry.videoId),
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
