package com.islet.android.youtube

import java.io.IOException
import java.io.OutputStream

/** Copies a [ChunkedRangeStream] into an output stream and checks the result is complete. */
object RangeCopier {
    /** 128 KiB: large enough to keep disk writes efficient without holding much memory. */
    const val BUFFER_BYTES = 128 * 1024

    /**
     * Blocking copy. Returns the number of bytes written.
     *
     * @param ensureActive throws when the caller has been cancelled; checked between buffers.
     * @param onProgress called after every buffer with bytes written so far and the expected total (-1 if unknown).
     * @throws IOException if the stream fails, or ends before the announced size.
     */
    @Throws(IOException::class)
    fun copy(
        stream: ChunkedRangeStream,
        out: OutputStream,
        ensureActive: () -> Unit = {},
        onProgress: (written: Long, total: Long) -> Unit = { _, _ -> }
    ): Long {
        val head = stream.open()
        val expected = head.length
        val buffer = ByteArray(BUFFER_BYTES)
        var written = 0L
        while (true) {
            ensureActive()
            val read = stream.read(buffer, 0, buffer.size)
            if (read < 0) break
            out.write(buffer, 0, read)
            written += read
            onProgress(written, expected)
        }
        out.flush()
        if (expected >= 0 && written != expected) {
            throw IOException("Download ended after $written of $expected bytes")
        }
        return written
    }
}
