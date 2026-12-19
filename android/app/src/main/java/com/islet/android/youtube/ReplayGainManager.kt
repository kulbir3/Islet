package com.islet.android.youtube

import android.content.Context
import androidx.media3.common.Metadata
import kotlin.math.pow

/** Reads ReplayGain tags exposed by Media3 extractors while local files are playing. */
object ReplayGainManager {
    data class Values(val trackDb: Float?, val albumDb: Float?)

    private val trackKeys = setOf("REPLAYGAIN_TRACK_GAIN", "REPLAYGAIN_TRACK_GAIN_DB", "R128_TRACK_GAIN")
    private val albumKeys = setOf("REPLAYGAIN_ALBUM_GAIN", "REPLAYGAIN_ALBUM_GAIN_DB", "R128_ALBUM_GAIN")

    /**
     * Media3 exposes ID3 TXXX and Vorbis-comment entries as metadata.
     * Reflection keeps this reader compatible with the different extractor entry types.
     */
    fun fromMetadata(metadata: Metadata): Values? {
        var track: Float? = null
        var album: Float? = null
        for (index in 0 until metadata.length()) {
            val entry = metadata.get(index)
            val id = readString(entry, "id")
            val description = readString(entry, "description")
            val key = readString(entry, "key")
            val rawValue = readString(entry, "value") ?: continue
            val tag = when {
                id.equals("TXXX", ignoreCase = true) -> description
                key != null -> key
                else -> description ?: id
            }?.uppercase()?.trim() ?: continue
            val gain = rawValue.trim().replace(Regex("[dD][bB]"), "").trim().toFloatOrNull() ?: continue
            when {
                tag in trackKeys -> track = gain
                tag in albumKeys -> album = gain
            }
        }
        return if (track != null || album != null) Values(track, album) else null
    }

    fun volumeMultiplier(context: Context, values: Values?): Float {
        val prefs = context.getSharedPreferences("islet_playback", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("replaygain_enabled", false) || values == null) return 1f
        val albumMode = prefs.getBoolean("replaygain_album_mode", false)
        val gain = (if (albumMode) values.albumDb ?: values.trackDb else values.trackDb ?: values.albumDb) ?: return 1f
        val preamp = prefs.getFloat("replaygain_preamp_db", 0f).coerceIn(-12f, 12f)
        // Media3's player volume is limited to 0..1, so positive gain is capped to avoid clipping.
        return 10f.pow((gain + preamp) / 20f).coerceIn(0f, 1f)
    }

    private fun readString(entry: Metadata.Entry, name: String): String? {
        val fieldValue = runCatching { entry.javaClass.getField(name).get(entry) as? String }.getOrNull()
        if (fieldValue != null) return fieldValue
        val getter = "get" + name.replaceFirstChar { it.uppercase() }
        return runCatching { entry.javaClass.getMethod(getter).invoke(entry) as? String }.getOrNull()
    }
}
