package com.islet.android.youtube

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore

/** The technical details of a song file, for the info page. Any part can be missing. */
data class SongInfo(
    val format: String?,
    val sampleRateHz: Int?,
    val bitrateKbps: Int?,
    val channels: Int?,
    val path: String?
) {
    /** "44.1 kHz · 130 kbps · M4A" */
    val summary: String
        get() = listOfNotNull(
            sampleRateHz?.let { "%.1f kHz".format(it / 1000.0).replace(".0 kHz", " kHz") },
            bitrateKbps?.let { "$it kbps" },
            channels?.let { if (it == 1) "Mono" else if (it == 2) "Stereo" else "$it channels" },
            format
        ).joinToString(" · ").ifEmpty { "Unknown" }
}

object SongInfoReader {
    /** Call off the main thread. */
    fun read(context: Context, uri: String): SongInfo {
        val parsed = Uri.parse(uri)
        var sampleRate: Int? = null
        var channels: Int? = null
        var bitrate: Int? = null

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, parsed, null)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                if (format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") != true) continue
                if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                if (format.containsKey(MediaFormat.KEY_BIT_RATE)) bitrate = format.getInteger(MediaFormat.KEY_BIT_RATE) / 1000
                break
            }
        } catch (e: Exception) {
            // leave what could not be read empty
        } finally {
            runCatching { extractor.release() }
        }
        if (bitrate == null) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, parsed)
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.div(1000)
            } catch (e: Exception) {
                // ignore
            } finally {
                runCatching { retriever.release() }
            }
        }

        var name: String? = null
        var folder: String? = null
        runCatching {
            context.contentResolver.query(
                parsed,
                arrayOf(MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.RELATIVE_PATH),
                null, null, null
            )?.use { c -> if (c.moveToFirst()) { name = c.getString(0); folder = c.getString(1) } }
        }
        val extension = name?.substringAfterLast('.', "")?.uppercase()?.takeIf { it.isNotEmpty() }
        return SongInfo(
            format = extension,
            sampleRateHz = sampleRate,
            bitrateKbps = bitrate,
            channels = channels,
            path = name?.let { (folder ?: "") + it }
        )
    }
}
