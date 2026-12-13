package com.islet.android.youtube

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException

/**
 * Downloads one YouTube Music track into Music/Islet via MediaStore, so it shows up in any music
 * app like any other file.
 *
 * - Skips tracks that are already in the folder.
 * - Writes into a pending MediaStore entry that only becomes visible once the whole file arrived;
 *   failed, interrupted or cancelled downloads remove their partial entry.
 * - Retries network failures a couple of times, but gives up immediately on unavailable tracks.
 */
class YoutubeDownloadWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val services get() = YoutubeServices.get(appContext)
    private val repository get() = services.repository
    private val store get() = services.store

    override suspend fun doWork(): Result {
        val videoId = inputData.getString(KEY_VIDEO_ID)
        if (videoId.isNullOrBlank() || !YoutubeIds.isValidVideoId(videoId)) {
            return Result.failure(Data.Builder().putString(KEY_ERROR, "That track link isn't valid").build())
        }
        val title = inputData.getString(KEY_TITLE).orEmpty().ifBlank { videoId }
        val artist = inputData.getString(KEY_ARTIST).orEmpty()
        val notificationId = videoId.hashCode()

        // Only a few tracks transfer at once. The rest wait here, still listed as queued, so a big
        // playlist can't flood the connection or starve the music that is playing.
        return transferGate.withPermit { runDownload(videoId, title, artist, notificationId) }
    }

    private suspend fun runDownload(videoId: String, title: String, artist: String, notificationId: Int): Result {
        store.markRunning(videoId)
        setForegroundSafely(notificationId, title, 0, indeterminate = true)

        val audio = repository.getAudio(videoId, priority = ResolvePriority.BACKGROUND).getOrElse { error ->
            Timber.w(error, "YouTube download: could not resolve stream for $videoId")
            return failOrRetry(videoId, error.toOnlineException())
        }

        val baseName = sanitize(if (artist.isBlank()) title else "$artist - $title")
        val displayName = "$baseName.${audio.extension}"
        val resolver = appContext.contentResolver
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        val alreadySaved = existingEntries(resolver, collection, displayName, pending = false)
        if (alreadySaved.isNotEmpty()) {
            store.markDone(videoId, alreadySaved.first().toString(), skipped = true)
            runCatching { services.localMusic.cacheCover(videoId) }
            // Lyrics too, quietly, so they are there when the song plays with no internet
            services.appScope.launch(Dispatchers.IO) {
                services.lyrics.prefetch(artist, title, "", store.get(videoId)?.durationMs ?: 0L)
            }
            return Result.success(Data.Builder().putBoolean(KEY_ALREADY_DOWNLOADED, true).build())
        }
        // Leftovers from an earlier run that was killed before it could clean up.
        existingEntries(resolver, collection, displayName, pending = true)
            .forEach { resolver.delete(it, null, null) }

        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, audio.mimeType)
            put(MediaStore.Audio.Media.TITLE, title)
            if (artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, artist)
            put(MediaStore.Audio.Media.ALBUM, "YouTube Music")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/" + FOLDER)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val itemUri = resolver.insert(collection, values)
            ?: return failure(videoId, "Couldn't create the file. Is storage full?")

        return try {
            copyStream(itemUri, resolver, videoId, notificationId, title, audio)
            resolver.update(
                itemUri,
                ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                null,
                null
            )
            store.markDone(videoId, itemUri.toString())
            runCatching { services.localMusic.cacheCover(videoId) }
            // Lyrics too, quietly, so they are there when the song plays with no internet
            services.appScope.launch(Dispatchers.IO) {
                services.lyrics.prefetch(artist, title, "", store.get(videoId)?.durationMs ?: 0L)
            }
            Result.success()
        } catch (e: CancellationException) {
            discard(resolver, itemUri)
            store.markCancelled(videoId)
            throw e
        } catch (e: Exception) {
            Timber.w(e, "YouTube download failed for $videoId")
            discard(resolver, itemUri)
            failOrRetry(videoId, e.toOnlineException())
        }
    }

    /**
     * Copies the track into [target] as a series of bounded range requests.
     *
     * YouTube throttles one long request for a whole file, but serves bounded ranges at full
     * speed, which is how its own players and yt-dlp fetch media. If a request is refused (the
     * link expired), a fresh link is looked up and the copy carries on from the byte it reached.
     */
    private suspend fun copyStream(
        target: Uri,
        resolver: ContentResolver,
        videoId: String,
        notificationId: Int,
        title: String,
        audio: YoutubeAudio
    ) = withContext(Dispatchers.IO) {
        val client = repository.downloadClient
        var currentUrl = audio.url
        val stream = ChunkedRangeStream(
            source = OkHttpRangeSource(audio.url, client, audio.userAgent),
            chunkSize = DOWNLOAD_CHUNK_BYTES,
            onRejected = { code ->
                Timber.w("YouTube download: link rejected (HTTP $code) for $videoId, looking up a fresh one")
                // We are on an IO thread inside a blocking read, so waiting here is fine.
                val fresh = runBlocking {
                    repository.getAudio(videoId, ResolvePriority.BACKGROUND, rejectedUrl = currentUrl).getOrNull()
                }
                fresh?.takeIf { it.url != currentUrl }?.let {
                    currentUrl = it.url
                    OkHttpRangeSource(it.url, client, it.userAgent)
                }
            }
        )
        // A cancelled job must abort the blocked network read, not wait for it to time out.
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) stream.cancel()
        }
        try {
            val output = resolver.openOutputStream(target) ?: throw IOException("Couldn't open the file")
            var lastTickNanos = System.nanoTime()
            var lastTickBytes = 0L
            var speed = 0L
            output.use { out ->
                try {
                    val totalWritten = RangeCopier.copy(
                        stream = stream,
                        out = out,
                        ensureActive = { ensureActive() },
                        onProgress = { written, total ->
                            val now = System.nanoTime()
                            if (now - lastTickNanos >= PROGRESS_INTERVAL_NANOS) {
                                val instant = (written - lastTickBytes) * 1_000_000_000L / (now - lastTickNanos)
                                // Smooth the reading so the number on screen doesn't jump around.
                                speed = if (speed == 0L) instant else (speed * 7 + instant * 3) / 10
                                lastTickNanos = now
                                lastTickBytes = written
                                val percent = if (total > 0) (written * 100 / total).toInt() else 0
                                store.setProgress(videoId, percent, speed)
                                updateNotification(notificationId, title, percent, indeterminate = total <= 0)
                            }
                        }
                    )
                    if (totalWritten == 0L) throw OnlineException("The download came back empty", retryable = true)
                } catch (e: StreamRejectedException) {
                    throw OnlineException(
                        "YouTube refused this download (HTTP ${e.code}). Try again later.",
                        retryable = true,
                        cause = e
                    )
                }
            }
        } finally {
            cancelHandle?.dispose()
            stream.close()
        }
    }

    /** The copy loop is not a coroutine, so progress goes straight to the notification manager. */
    private fun updateNotification(id: Int, title: String, percent: Int, indeterminate: Boolean) {
        runCatching {
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(id, createForegroundInfo(id, title, percent, indeterminate).notification)
        }
    }

    /** Removes a partial entry. Runs even while the coroutine is being cancelled. */
    private suspend fun discard(resolver: ContentResolver, uri: Uri) = withContext(NonCancellable) {
        runCatching { resolver.delete(uri, null, null) }
            .onFailure { Timber.w(it, "Could not remove partial download") }
    }

    private fun existingEntries(
        resolver: ContentResolver,
        collection: Uri,
        displayName: String,
        pending: Boolean
    ): List<Uri> {
        val args = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            )
            putStringArray(
                ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(displayName, Environment.DIRECTORY_MUSIC + "/" + FOLDER + "%")
            )
            putInt(
                MediaStore.QUERY_ARG_MATCH_PENDING,
                if (pending) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE
            )
        }
        val result = mutableListOf<Uri>()
        runCatching {
            resolver.query(collection, arrayOf(MediaStore.Audio.Media._ID), args, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    result += ContentUris.withAppendedId(collection, cursor.getLong(0))
                }
            }
        }.onFailure { Timber.w(it, "MediaStore lookup failed") }
        return result
    }

    private fun failure(videoId: String, message: String): Result {
        store.markFailed(videoId, message)
        return Result.failure(Data.Builder().putString(KEY_ERROR, message).build())
    }

    private fun failOrRetry(videoId: String, error: OnlineException): Result =
        if (error.retryable && runAttemptCount < MAX_RETRIES) {
            store.markQueued(videoId)
            Result.retry()
        } else {
            failure(videoId, error.message ?: "Download failed")
        }

    private suspend fun setForegroundSafely(id: Int, title: String, percent: Int, indeterminate: Boolean) {
        try {
            setForeground(createForegroundInfo(id, title, percent, indeterminate))
        } catch (e: Exception) {
            // Foreground promotion can be refused (e.g. app in background); the download still runs.
            Timber.w(e, "Could not promote download to foreground")
        }
    }

    private fun createForegroundInfo(id: Int, title: String, percent: Int, indeterminate: Boolean): ForegroundInfo {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading")
            .setContentText(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, indeterminate)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    private fun sanitize(name: String) =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(100)

    companion object {
        const val KEY_VIDEO_ID = "video_id"
        const val KEY_TITLE = "title"
        const val KEY_ARTIST = "artist"
        const val KEY_ERROR = "error"
        const val KEY_ALREADY_DOWNLOADED = "already_downloaded"
        const val FOLDER = "Islet"
        private const val CHANNEL_ID = "youtube_downloads"
        private const val MAX_RETRIES = 2
        private const val PROGRESS_INTERVAL_NANOS = 500_000_000L

        /** Range size per request: big enough to keep the connection busy, small enough to resume cheaply. */
        private const val DOWNLOAD_CHUNK_BYTES = 16L * 1024 * 1024

        /** Tracks that may transfer at the same time, leaving capacity for playback streams. */
        private const val MAX_PARALLEL_TRANSFERS = 6
        private val transferGate = Semaphore(MAX_PARALLEL_TRANSFERS)

        fun uniqueWorkName(videoId: String) = "yt_download_$videoId"
    }
}
