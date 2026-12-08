package com.islet.android

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale

/**
 * Lyrics that are already inside a song file on the phone, the way PixelPlay reads them: a lyric
 * tag in an MP4/M4A file, a USLT or SYLT frame in an MP3, or a LYRICS comment in a WebM file.
 * Nothing is downloaded and nothing else is needed: an app that downloaded the song may have
 * written its lyrics into the file.
 *
 * Blocking file and content read: call it off the main thread.
 */
object EmbeddedLyrics {

    /** A song, not a film: a larger file is not read through. */
    private const val MAX_BYTES = 16 * 1024 * 1024

    /** The lyric text inside the file at [uri], or null when the file has none. */
    fun read(context: Context, uri: String): String? {
        if (!uri.startsWith("content://") && !uri.startsWith("file://")) return null
        val bytes = runCatching {
            context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readCapped(MAX_BYTES) }
        }.getOrNull() ?: return null
        return fromBytes(bytes)?.takeIf { it.isNotBlank() }
    }

    /** The lyrics in [bytes], whichever of the three kinds of file it is. */
    internal fun fromBytes(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        return fromMp4(bytes) ?: fromId3(bytes) ?: fromComment(bytes)
    }

    // region MP4 / M4A

    /** The "©lyr" box that MP4 files keep their lyrics in. */
    private fun fromMp4(bytes: ByteArray): String? {
        val marker = byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte())
        var at = indexOf(bytes, marker, 0)
        while (at >= 0) {
            val atomStart = at - 4 // the box starts with its own size
            if (atomStart >= 0) {
                val atomSize = readUInt(bytes, atomStart)
                val atomEnd = atomStart + atomSize
                if (atomSize > 16 && atomEnd <= bytes.size) {
                    mp4DataText(bytes, atomStart + 8, atomEnd.toInt())?.let { return it }
                }
            }
            at = indexOf(bytes, marker, at + 4)
        }
        return null
    }

    /** The text of the "data" box inside a metadata box: 8 bytes of box header, 8 of flags. */
    private fun mp4DataText(bytes: ByteArray, from: Int, to: Int): String? {
        var at = from
        while (at + 8 <= to) {
            val size = readUInt(bytes, at)
            if (size < 8 || at + size > to) return null
            val type = String(bytes, at + 4, 4, Charsets.ISO_8859_1)
            if (type == "data") {
                val start = at + 16
                val end = (at + size).toInt()
                if (start >= end) return null
                return text(bytes, start, end).ifBlank { null }
            }
            at += size.toInt()
        }
        return null
    }

    // endregion

    // region MP3 / ID3

    private fun fromId3(bytes: ByteArray): String? {
        if (bytes.size < 10) return null
        if (bytes[0] != 'I'.code.toByte() || bytes[1] != 'D'.code.toByte() || bytes[2] != '3'.code.toByte()) return null
        val major = bytes[3].toInt()
        if (major != 3 && major != 4) return null
        val flags = bytes[5].toInt() and 0xFF
        val end = minOf(10L + synchsafe(bytes, 6), bytes.size.toLong()).toInt()

        var at = 10
        // An extended header sits before the frames
        if ((flags and 0x40) != 0) {
            at += if (major == 4) {
                synchsafe(bytes, at)
            } else {
                readUInt(bytes, at).toInt() + 4
            }
        }

        while (at + 10 <= end) {
            val id = String(bytes, at, 4, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val size = if (major == 4) synchsafe(bytes, at + 4) else readUInt(bytes, at + 4).toInt()
            if (size <= 0) break
            val body = at + 10
            val bodyEnd = minOf(body + size, end)
            when (id) {
                "USLT" -> uslt(bytes, body, bodyEnd)?.let { if (it.isNotBlank()) return it }
                "SYLT" -> sylt(bytes, body, bodyEnd)?.let { if (it.isNotBlank()) return it }
            }
            at = body + size
        }
        return null
    }

    /** Unsynchronised lyrics: encoding, language, a description, then the words. */
    private fun uslt(bytes: ByteArray, from: Int, to: Int): String? {
        if (from + 4 > to) return null
        val encoding = bytes[from].toInt() and 0xFF
        val start = afterDescriptor(bytes, from + 4, to, encoding)
        return decode(bytes, start, to, encoding)
    }

    /** Synchronised lyrics: each line carries its own time, which is turned back into LRC. */
    private fun sylt(bytes: ByteArray, from: Int, to: Int): String? {
        if (from + 6 > to) return null
        val encoding = bytes[from].toInt() and 0xFF
        val timestampFormat = bytes[from + 4].toInt() and 0xFF
        var at = afterDescriptor(bytes, from + 6, to, encoding)
        if (timestampFormat != 2) return null // 2 means milliseconds; frame counts are not used

        val out = StringBuilder()
        while (at < to) {
            val stop = indexOfNul(bytes, at, to, encoding)
            if (stop < 0) break
            val line = decode(bytes, at, stop, encoding)
            at = stop + if (encoding == 1 || encoding == 2) 2 else 1
            if (at + 4 > to) break
            val timeMs = readUInt(bytes, at)
            at += 4
            if (line.isNotBlank()) out.append('[').append(lrcTime(timeMs)).append(']').append(line.trim()).append('\n')
        }
        return out.toString().ifBlank { null }
    }

    private fun afterDescriptor(bytes: ByteArray, from: Int, to: Int, encoding: Int): Int =
        indexOfNul(bytes, from, to, encoding).let { if (it < 0) to else it + if (encoding == 1 || encoding == 2) 2 else 1 }

    // endregion

    // region WebM / Vorbis comments

    /** WebM and Ogg files carry their tags as plain "NAME=value" text. */
    private fun fromComment(bytes: ByteArray): String? {
        val keys = listOf("LYRICS=", "UNSYNCEDLYRICS=", "SYNCEDLYRICS=")
        for (key in keys) {
            val marker = key.toByteArray(Charsets.US_ASCII)
            var at = indexOf(bytes, marker, 0)
            while (at >= 0) {
                var end = at + marker.size
                while (end < bytes.size && bytes[end].toInt() != 0) end++
                val value = String(bytes, at + marker.size, end - at - marker.size, Charsets.UTF_8).trim()
                if (value.isNotEmpty()) return value
                at = indexOf(bytes, marker, at + marker.size)
            }
        }
        return null
    }

    // endregion

    // region Bytes

    private fun InputStream.readCapped(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (total < max) {
            val read = read(buffer, 0, minOf(buffer.size, max - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun indexOf(bytes: ByteArray, needle: ByteArray, from: Int): Int {
        if (needle.isEmpty()) return -1
        var start = from.coerceAtLeast(0)
        val last = bytes.size - needle.size
        while (start <= last) {
            var match = true
            for (i in needle.indices) {
                if (bytes[start + i] != needle[i]) {
                    match = false
                    break
                }
            }
            if (match) return start
            start++
        }
        return -1
    }

    private fun readUInt(bytes: ByteArray, at: Int): Long {
        if (at + 4 > bytes.size) return 0
        return ((bytes[at].toLong() and 0xFF) shl 24) or
            ((bytes[at + 1].toLong() and 0xFF) shl 16) or
            ((bytes[at + 2].toLong() and 0xFF) shl 8) or
            (bytes[at + 3].toLong() and 0xFF)
    }

    private fun synchsafe(bytes: ByteArray, at: Int): Int {
        if (at + 4 > bytes.size) return 0
        return ((bytes[at].toInt() and 0x7F) shl 21) or
            ((bytes[at + 1].toInt() and 0x7F) shl 14) or
            ((bytes[at + 2].toInt() and 0x7F) shl 7) or
            (bytes[at + 3].toInt() and 0x7F)
    }

    /** The first terminator of a description: one zero byte, or two for the UTF-16 encodings. */
    private fun indexOfNul(bytes: ByteArray, from: Int, to: Int, encoding: Int): Int {
        var i = from
        if (encoding == 1 || encoding == 2) {
            while (i + 1 < to) {
                if (bytes[i].toInt() == 0 && bytes[i + 1].toInt() == 0) return i
                i += 2
            }
            return -1
        }
        while (i < to) {
            if (bytes[i].toInt() == 0) return i
            i++
        }
        return -1
    }

    /** The text of an ID3 frame, using the encoding its first byte names. */
    private fun decode(bytes: ByteArray, from: Int, to: Int, encoding: Int): String {
        if (from >= to || from < 0) return ""
        val end = to.coerceAtMost(bytes.size)
        if (from >= end) return ""
        val charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16 // the frame carries its own byte-order mark
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return String(bytes, from, end - from, charset)
            .replace("\u0000", "")
            .replace("\r\n", "\n")
            .trim('\n', ' ')
    }

    private fun text(bytes: ByteArray, from: Int, to: Int): String {
        if (from >= to) return ""
        val start = from.coerceAtLeast(0)
        val end = to.coerceAtMost(bytes.size)
        if (start >= end) return ""
        return when {
            // UTF-8 or UTF-16 with a byte-order mark
            end - start >= 2 && bytes[start] == 0xFF.toByte() && bytes[start + 1] == 0xFE.toByte() ->
                String(bytes, start + 2, end - start - 2, Charsets.UTF_16LE)
            end - start >= 2 && bytes[start] == 0xFE.toByte() && bytes[start + 1] == 0xFF.toByte() ->
                String(bytes, start + 2, end - start - 2, Charsets.UTF_16BE)
            else -> String(bytes, start, end - start, Charsets.UTF_8)
        }
            .replace("\u0000", "")
            .replace("\r\n", "\n")
            .trim('\n', ' ', '\u0000')
    }

    private fun lrcTime(timeMs: Long): String =
        String.format(Locale.US, "%02d:%05.2f", timeMs / 60_000, (timeMs % 60_000) / 1000.0)

    // endregion
}
