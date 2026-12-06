package com.islet.android.youtube

import java.io.Closeable
import java.io.IOException
import java.io.InputStream

/** One HTTP response to a byte-range request. */
interface RangeResponse : Closeable {
    val code: Int
    val contentType: String?

    /** The raw `Content-Range` header, or null. */
    val contentRange: String?

    /** `Content-Length` of this response body, or -1 when unknown. */
    val contentLength: Long
    val body: InputStream

    /** Aborts the request from another thread, unblocking a read in progress. */
    fun cancel()
}

/** Where bytes come from. */
fun interface RangeSource {
    /** Requests bytes [start]..[endInclusive], or to the end of the file when null. */
    @Throws(IOException::class)
    fun open(start: Long, endInclusive: Long?): RangeResponse
}

/** The server refused the URL (expired, forbidden, gone). A fresh URL may fix it. */
class StreamRejectedException(val code: Int) : IOException("Stream URL rejected (HTTP $code)")

/** The server answered in a way that cannot be recovered from by trying again. */
class RangeProtocolException(message: String) : IOException(message)

/**
 * Reads a file as a sequence of bounded range requests instead of one huge request.
 *
 * YouTube throttles a single open-ended request for a whole file; bounded range requests are not
 * throttled, which is how YouTube's own players and yt-dlp fetch media. On top of that:
 *
 * - A failed or truncated chunk is retried from the exact byte that was reached. Bytes already
 *   delivered are never read twice and never lost.
 * - When a chunk is rejected (HTTP 401/403/404/410) [onRejected] may supply a fresh [RangeSource]
 *   (for example a newly extracted URL) and reading continues where it stopped.
 * - A server that ignores `Range` and answers 200 is still handled: the stream skips to the
 *   start offset and reads on as one piece.
 *
 * Reads are blocking and must happen on one thread; [cancel] may be called from any thread.
 */
class ChunkedRangeStream(
    private var source: RangeSource,
    startOffset: Long = 0L,
    private val requestedEnd: Long? = null,
    private val chunkSize: Long = DEFAULT_CHUNK_BYTES,
    private val maxRetries: Int = 3,
    private val backoffMs: Long = 400L,
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    private val onRejected: ((code: Int) -> RangeSource?)? = null
) : InputStream() {

    /** What the first response told us, so a caller can build its own response headers. */
    data class Head(
        val start: Long,
        /** Last byte this stream will deliver, or -1 if the size is unknown. */
        val endInclusive: Long,
        /** Size of the whole file, or -1 if unknown. */
        val total: Long,
        val contentType: String?,
        /** False when the server ignored `Range` and is sending the whole file. */
        val partial: Boolean
    ) {
        /** Number of bytes this stream will deliver, or -1 if unknown. */
        val length: Long get() = if (endInclusive >= 0) endInclusive - start + 1 else -1L
    }

    private var pos: Long = startOffset
    private var end: Long? = requestedEnd
    private var total: Long = -1L
    @Volatile
    private var current: RangeResponse? = null
    private var currentRemaining: Long = 0L
    private var currentWhole = false
    /** True for a whole-file response of unknown length: read until the body ends. */
    private var currentUnbounded = false
    private val initialStart: Long = startOffset
    private var eof = false
    private var head: Head? = null

    /** Failures in a row without any progress. One budget covers both opening and reading. */
    private var failures = 0
    private var retriesExhausted = false

    @Volatile
    private var cancelled = false

    init {
        require(startOffset >= 0) { "startOffset must not be negative" }
        require(chunkSize > 0) { "chunkSize must be positive" }
        require(requestedEnd == null || requestedEnd >= startOffset) { "end before start" }
    }

    /** Position of the next byte that [read] will deliver. */
    val position: Long get() = pos

    /** Opens the first chunk right away and reports what the server said. Safe to call twice. */
    @Throws(IOException::class)
    fun open(): Head {
        head?.let { return it }
        openChunk()
        val result = Head(
            start = pos,
            endInclusive = end ?: -1L,
            total = total,
            contentType = current?.contentType,
            partial = !currentWhole
        )
        head = result
        return result
    }

    override fun read(): Int {
        val one = ByteArray(1)
        while (true) {
            val n = read(one, 0, 1)
            if (n < 0) return -1
            if (n > 0) return one[0].toInt() and 0xFF
        }
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (true) {
            checkNotCancelled()
            if (eof) return -1
            val limit = end
            if (limit != null && pos > limit) {
                finish()
                return -1
            }
            try {
                if (current == null) {
                    openChunk()
                    if (eof) return -1
                }
                val chunk = current ?: continue
                var wanted = if (currentUnbounded) len.toLong() else minOf(len.toLong(), currentRemaining)
                if (limit != null) wanted = minOf(wanted, limit - pos + 1)
                val n = chunk.body.read(b, off, wanted.toInt())
                if (n > 0) {
                    failures = 0
                    pos += n
                    if (!currentUnbounded) currentRemaining -= n
                    if (!currentUnbounded && currentRemaining <= 0L) closeCurrent()
                    return n
                }
                // The body ended. That is fine only if everything promised was delivered.
                if (!currentUnbounded && currentRemaining > 0L) {
                    throw IOException("Chunk ended $currentRemaining bytes early")
                }
                closeCurrent()
                if (currentWhole) {
                    finish()
                    return -1
                }
            } catch (e: StreamRejectedException) {
                throw e
            } catch (e: RangeProtocolException) {
                throw e
            } catch (e: IOException) {
                closeCurrent()
                checkNotCancelled()
                // openChunk already spent the whole retry budget on this failure; don't spend it again.
                if (retriesExhausted) throw e
                failures++
                if (failures > maxRetries) throw e
                sleeper(backoffMs * failures)
            }
        }
    }

    override fun available(): Int = 0

    override fun close() {
        finish()
    }

    /** Aborts the request in flight. A blocked [read] then fails with an [IOException]. */
    fun cancel() {
        cancelled = true
        current?.cancel()
    }

    private fun checkNotCancelled() {
        if (cancelled) throw IOException("Cancelled")
    }

    private fun finish() {
        eof = true
        closeCurrent()
    }

    private fun closeCurrent() {
        val response = current ?: return
        current = null
        runCatching { response.close() }
    }

    /** Opens the next chunk at [pos], retrying and refreshing the URL as needed. */
    private fun openChunk() {
        var refreshed = false
        while (true) {
            checkNotCancelled()
            val knownEnd = end
            val chunkEnd = if (knownEnd != null) minOf(pos + chunkSize - 1, knownEnd) else pos + chunkSize - 1
            var response: RangeResponse? = null
            try {
                response = source.open(pos, chunkEnd)
                when (val code = response.code) {
                    206 -> {
                        acceptPartial(response, chunkEnd)
                        return
                    }
                    200 -> {
                        acceptWhole(response)
                        return
                    }
                    416 -> {
                        response.close()
                        // "Range not satisfiable" on a request that asked for everything from here on
                        // means there is nothing left to read, i.e. we are at the end of the file.
                        // A bounded request that is refused is a real protocol problem.
                        if (total in 0..pos || requestedEnd == null) {
                            finish()
                            return
                        }
                        throw RangeProtocolException("Server rejected the requested range (HTTP 416)")
                    }
                    401, 403, 404, 410 -> {
                        response.close()
                        val fresh = if (!refreshed) onRejected?.invoke(code) else null
                        if (fresh == null) throw StreamRejectedException(code)
                        source = fresh
                        refreshed = true
                    }
                    408, 429, in 500..599 -> {
                        response.close()
                        throw IOException("Temporary server problem (HTTP $code)")
                    }
                    else -> {
                        response.close()
                        throw RangeProtocolException("Unexpected response (HTTP $code)")
                    }
                }
            } catch (e: StreamRejectedException) {
                throw e
            } catch (e: RangeProtocolException) {
                runCatching { response?.close() }
                throw e
            } catch (e: IOException) {
                runCatching { response?.close() }
                checkNotCancelled()
                failures++
                if (failures > maxRetries) {
                    retriesExhausted = true
                    throw e
                }
                sleeper(backoffMs * failures)
            }
        }
    }

    private fun acceptPartial(response: RangeResponse, requestedChunkEnd: Long) {
        val range = parseContentRange(response.contentRange)
        if (range != null) {
            if (range.start != pos) {
                response.close()
                throw RangeProtocolException("Server returned bytes ${range.start}- instead of $pos-")
            }
            if (range.total >= 0) total = range.total
            val serverEnd = range.endInclusive
            val limit = if (total >= 0) minOf(requestedEnd ?: Long.MAX_VALUE, total - 1) else requestedEnd
            end = limit
            currentRemaining = serverEnd - pos + 1
        } else {
            // No usable Content-Range: trust what we asked for, bounded by the body length.
            val length = response.contentLength
            currentRemaining = if (length >= 0) length else requestedChunkEnd - pos + 1
        }
        currentWhole = false
        currentUnbounded = false
        current = response
    }

    private fun acceptWhole(response: RangeResponse) {
        // The server ignored Range, so it is sending the file from byte 0.
        var skipped = 0L
        try {
            while (skipped < pos) {
                val n = response.body.skip(pos - skipped)
                if (n <= 0) {
                    if (response.body.read() < 0) throw IOException("File ended before byte $pos")
                    skipped++
                } else {
                    skipped += n
                }
            }
        } catch (e: IOException) {
            runCatching { response.close() }
            throw e
        }
        val length = response.contentLength
        if (length >= 0) {
            total = length
            end = minOf(requestedEnd ?: Long.MAX_VALUE, length - 1)
            currentRemaining = length - pos
            currentUnbounded = false
        } else {
            currentRemaining = Long.MAX_VALUE
            currentUnbounded = true
        }
        currentWhole = true
        current = response
    }

    private data class ContentRange(val start: Long, val endInclusive: Long, val total: Long)

    private fun parseContentRange(header: String?): ContentRange? {
        if (header == null) return null
        val match = CONTENT_RANGE.matchEntire(header.trim()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val last = match.groupValues[2].toLongOrNull() ?: return null
        val size = match.groupValues[3].toLongOrNull() ?: -1L
        return ContentRange(start, last, size)
    }

    companion object {
        /** 4 MiB: big enough to keep a connection busy, small enough to resume cheaply. */
        const val DEFAULT_CHUNK_BYTES = 4L * 1024 * 1024
        private val CONTENT_RANGE = Regex("bytes (\\d+)-(\\d+)/(\\d+|\\*)")
    }
}
