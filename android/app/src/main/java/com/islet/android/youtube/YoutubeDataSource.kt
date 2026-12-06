package com.islet.android.youtube

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import java.io.IOException

/**
 * Lets the player open `ytmusic://VIDEO_ID` addresses. The real audio link is looked up when the
 * player asks for it (links expire, so the queue keeps the stable address), and the bytes are read
 * as bounded range requests, which YouTube does not throttle the way it throttles one long request.
 */
class YoutubeDataSource(private val context: Context) : BaseDataSource(/* isNetwork = */ true) {

    private var stream: ChunkedRangeStream? = null
    private var uri: Uri? = null
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val videoId = YoutubeIds.videoIdFromPlaybackUri(dataSpec.uri.toString())
            ?: throw IOException("Not a YouTube track: ${dataSpec.uri}")
        transferInitializing(dataSpec)

        val repository = YoutubeServices.get(context).repository
        val audio = try {
            runBlocking { repository.getAudio(videoId).getOrThrow() }
        } catch (e: Exception) {
            throw IOException(e.message ?: "Couldn't load this track", e)
        }

        var currentUrl = audio.url
        val end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.position + dataSpec.length - 1 else null
        val chunked = ChunkedRangeStream(
            source = OkHttpRangeSource(audio.url, repository.httpClient, audio.userAgent),
            startOffset = dataSpec.position,
            requestedEnd = end,
            chunkSize = PLAYBACK_CHUNK_BYTES,
            onRejected = { code ->
                Timber.w("YouTube playback: link rejected (HTTP $code) for $videoId, looking up a fresh one")
                val fresh = runBlocking { repository.getAudio(videoId, rejectedUrl = currentUrl).getOrNull() }
                fresh?.takeIf { it.url != currentUrl }?.let {
                    currentUrl = it.url
                    OkHttpRangeSource(it.url, repository.httpClient, it.userAgent)
                }
            }
        )
        stream = chunked
        val head = try {
            chunked.open()
        } catch (e: IOException) {
            chunked.close()
            stream = null
            throw e
        }
        opened = true
        transferStarted(dataSpec)
        return if (head.length >= 0) head.length else C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val s = stream ?: return C.RESULT_END_OF_INPUT
        val n = s.read(buffer, offset, length)
        if (n < 0) return C.RESULT_END_OF_INPUT
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        try {
            stream?.close()
        } finally {
            stream = null
            uri = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    class Factory(private val context: Context) : DataSource.Factory {
        override fun createDataSource(): DataSource = YoutubeDataSource(context)
    }

    private companion object {
        const val PLAYBACK_CHUNK_BYTES = 1024L * 1024
    }
}
