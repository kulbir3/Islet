package com.islet.android.youtube

enum class DownloadState { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

/** One entry on the Downloads page. Survives app restarts. */
data class DownloadRecord(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
    val state: DownloadState,
    /** 0-100 while running. */
    val percent: Int = 0,
    /** User-facing reason when [state] is FAILED. */
    val error: String? = null,
    /** content:// Uri of the saved file when [state] is DONE. */
    val fileUri: String? = null,
    /** True when [state] is DONE because the file was already on the device, so nothing was downloaded. */
    val skipped: Boolean = false,
    /** Current speed while running. Never saved to disk. */
    @Transient val speedBytesPerSec: Long = 0L,
    val updatedAt: Long = 0L,
    /** Saved square cover (a file path) for this song, or null if none has been saved yet. */
    val artworkPath: String? = null
) {
    val isActive: Boolean get() = state == DownloadState.QUEUED || state == DownloadState.RUNNING
}

data class DownloadSummary(
    val active: Int,
    val done: Int,
    val failed: Int,
    val cancelled: Int = 0,
    val skipped: Int = 0
) {
    val total: Int get() = active + done + failed + cancelled + skipped
}

fun List<DownloadRecord>.summary() = DownloadSummary(
    active = count { it.isActive },
    done = count { it.state == DownloadState.DONE && !it.skipped },
    failed = count { it.state == DownloadState.FAILED },
    cancelled = count { it.state == DownloadState.CANCELLED },
    skipped = count { it.state == DownloadState.DONE && it.skipped }
)

/** What happened when a batch of songs was submitted for download. */
data class EnqueueSummary(
    val started: Int,
    /** Already queued or running. */
    val alreadyActive: Int,
    /** Already downloaded earlier. */
    val alreadyDone: Int,
    /** Couldn't be downloaded at all (not a YouTube track, bad id). */
    val invalid: Int
) {
    /** A short sentence for a snackbar. [singleTitle] is used when exactly one song was submitted. */
    fun message(singleTitle: String? = null): String {
        fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"
        if (started > 0) {
            val base = if (started == 1 && singleTitle != null) "Downloading \"$singleTitle\""
            else "Downloading ${songs(started)}"
            val extras = buildList {
                if (alreadyActive > 0) add("$alreadyActive already downloading")
                if (alreadyDone > 0) add("$alreadyDone already downloaded")
                if (invalid > 0) add("$invalid can't be downloaded")
            }
            return if (extras.isEmpty()) base else "$base (${extras.joinToString(", ")})"
        }
        return when {
            alreadyActive > 0 && alreadyDone == 0 && invalid == 0 ->
                if (alreadyActive == 1 && singleTitle != null) "\"$singleTitle\" is already downloading"
                else "Already downloading"
            alreadyDone > 0 && alreadyActive == 0 && invalid == 0 ->
                if (alreadyDone == 1 && singleTitle != null) "\"$singleTitle\" is already downloaded"
                else "Already downloaded"
            invalid > 0 && alreadyActive == 0 && alreadyDone == 0 -> "These tracks can't be downloaded"
            else -> "Nothing new to download"
        }
    }
}

/** How far along the downloads for one playlist are. Built from the per-track records. */
data class PlaylistDownloadProgress(
    val total: Int,
    val done: Int,
    val skipped: Int,
    val failed: Int,
    val cancelled: Int,
    val running: Int,
    val queued: Int
) {
    /** Tracks that are safely on the device (downloaded now or already there). */
    val finished: Int get() = done + skipped
    val inFlight: Int get() = running + queued
    val isActive: Boolean get() = inFlight > 0
    /** True once something was started for this playlist, so the panel is worth showing. */
    val hasActivity: Boolean get() = finished + failed + cancelled + inFlight > 0
    val fraction: Float get() = if (total == 0) 0f else finished.toFloat() / total
}

fun playlistProgress(videoIds: List<String>, records: Map<String, DownloadRecord>): PlaylistDownloadProgress {
    var done = 0; var skipped = 0; var failed = 0; var cancelled = 0; var running = 0; var queued = 0
    for (id in videoIds) {
        val record = records[id] ?: continue
        when (record.state) {
            DownloadState.DONE -> if (record.skipped) skipped++ else done++
            DownloadState.FAILED -> failed++
            DownloadState.CANCELLED -> cancelled++
            DownloadState.RUNNING -> running++
            DownloadState.QUEUED -> queued++
        }
    }
    return PlaylistDownloadProgress(videoIds.size, done, skipped, failed, cancelled, running, queued)
}
