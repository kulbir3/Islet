package com.islet.android.youtube

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The cover of each song, taken from the picture inside that song's own file.
 *
 * Never from the album: songs with the same album name (or no album) would all show one cover.
 * A cover is read once, kept as a small JPEG, and a song with no picture is marked so it isn't
 * opened again. The change time of the file is part of the name, so an edited file gets its new cover.
 */
class SongArtworkStore(private val context: Context) {
    private val directory = File(context.filesDir, "art")

    fun jpegFor(art: SongArt): File = File(directory, "${art.mediaId}_${art.modifiedAtMs}.jpg")
    private fun markerFor(art: SongArt): File = File(directory, "${art.mediaId}_${art.modifiedAtMs}.none")

    private fun customFile(mediaId: Long) = File(directory, "${mediaId}_custom.jpg")
    private fun customNone(mediaId: Long) = File(directory, "${mediaId}_custom.none")

    /** Changes whenever the cover was set or removed by hand, so the image cache can tell. */
    fun customStamp(mediaId: Long): Long = maxOf(customFile(mediaId).lastModified(), customNone(mediaId).lastModified())

    /** The file to show as the cover: the one chosen by hand if there is one, otherwise the picture read from the song. */
    fun displayFileFor(art: SongArt): File = customFile(art.mediaId).takeIf { it.isFile } ?: jpegFor(art)

    /** Uses [bytes] (any picture) as this song's cover, in the app only. The audio file is not changed. */
    suspend fun setCustom(mediaId: Long, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val bounded = bound(bytes) ?: return@withContext false
        directory.mkdirs()
        customNone(mediaId).delete()
        runCatching { customFile(mediaId).writeBytes(bounded) }.isSuccess
    }

    /** Shows no cover for this song. */
    fun removeCover(mediaId: Long) {
        directory.mkdirs()
        customFile(mediaId).delete()
        runCatching { customNone(mediaId).createNewFile() }
        customNone(mediaId).setLastModified(System.currentTimeMillis())
    }

    /** Back to the picture inside the file. */
    fun resetCover(mediaId: Long) {
        customFile(mediaId).delete()
        customNone(mediaId).delete()
    }

    /** The saved cover file, reading it from the song the first time. Null if the song has no picture. */
    suspend fun get(art: SongArt): File? = withContext(Dispatchers.IO) {
        if (customNone(art.mediaId).exists()) return@withContext null
        customFile(art.mediaId).takeIf { it.isFile }?.let { return@withContext it }
        val jpeg = jpegFor(art)
        if (jpeg.isFile && jpeg.length() > 0) return@withContext jpeg
        if (markerFor(art).exists()) return@withContext null
        directory.mkdirs()

        val bytes = readPicture(art.uri)
        val bounded = bytes?.let { bound(it) }
        if (bounded == null) {
            runCatching { markerFor(art).createNewFile() }
            return@withContext null
        }
        runCatching { jpeg.writeBytes(bounded) }.onFailure { Timber.w(it, "Could not save a cover") }
        trimIfLarge()
        jpeg.takeIf { it.isFile }
    }

    private fun readPicture(uri: String): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(uri))
            retriever.embeddedPicture
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** A picture inside a song can be several megabytes. Shrunk to at most 1024 px it is quick to load and small to keep. */
    private fun bound(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return try {
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    /** Keeps the saved covers under a size limit, removing the oldest first. */
    private fun trimIfLarge() {
        val files = directory.listFiles { f -> f.extension == "jpg" } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_TOTAL_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            total -= file.length()
            file.delete()
            if (total <= MAX_TOTAL_BYTES * 0.8) break
        }
    }

    private companion object {
        const val MAX_EDGE = 1024
        const val MAX_TOTAL_BYTES = 200L * 1024 * 1024
    }
}

/** The song has no picture inside. The cover then shows a placeholder. */
class NoArtworkException : Exception("This song has no cover")

/** Lets the image loader show a [SongArt]. */
class SongArtFetcher(
    private val art: SongArt,
    private val store: SongArtworkStore,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val file = store.get(art) ?: throw NoArtworkException()
        val bitmap = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) } ?: throw NoArtworkException()
        return DrawableResult(
            drawable = BitmapDrawable(options.context.resources, bitmap),
            isSampled = false,
            dataSource = DataSource.DISK
        )
    }

    class Factory(private val store: SongArtworkStore) : Fetcher.Factory<SongArt> {
        override fun create(data: SongArt, options: Options, imageLoader: ImageLoader): Fetcher = SongArtFetcher(data, store, options)
    }
}

/** Each song's cover is cached under its own name. */
class SongArtKeyer(private val store: SongArtworkStore) : Keyer<SongArt> {
    override fun key(data: SongArt, options: Options): String =
        "songart:${data.mediaId}:${data.modifiedAtMs}:${store.customStamp(data.mediaId)}"
}
