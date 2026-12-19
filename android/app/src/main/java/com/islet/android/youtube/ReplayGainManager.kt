package com.islet.android.youtube

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.kyant.taglib.TagLib
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

/** Reads standard ReplayGain and R128 tags from local audio files. */
object ReplayGainManager {
    data class Values(val trackDb: Float?, val albumDb: Float?)

    private val cache = ConcurrentHashMap<String, Values?>()
    private val trackKeys = listOf("REPLAYGAIN_TRACK_GAIN", "REPLAYGAIN_TRACK_GAIN_DB", "R128_TRACK_GAIN")
    private val albumKeys = listOf("REPLAYGAIN_ALBUM_GAIN", "REPLAYGAIN_ALBUM_GAIN_DB", "R128_ALBUM_GAIN")

    fun volumeMultiplier(context: Context, uri: Uri): Float {
        val prefs = context.getSharedPreferences("islet_playback", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("replaygain_enabled", false)) return 1f
        val values = read(context, uri) ?: return 1f
        val albumMode = prefs.getBoolean("replaygain_album_mode", false)
        val gain = (if (albumMode) values.albumDb ?: values.trackDb else values.trackDb ?: values.albumDb) ?: return 1f
        val preamp = prefs.getFloat("replaygain_preamp_db", 0f).coerceIn(-12f, 12f)
        return 10f.pow((gain + preamp) / 20f).coerceIn(0f, 1f)
    }

    private fun read(context: Context, uri: Uri): Values? {
        val key = uri.toString()
        if (cache.containsKey(key)) return cache[key]
        val values = runCatching {
            val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            val metadata = descriptor.use { TagLib.getMetadata(it.detachFd(), readPictures = false) }
            val properties = metadata?.propertyMap ?: return null
            fun extract(keys: List<String>): Float? {
                for (tag in keys) {
                    val raw = properties[tag]?.firstOrNull() ?: continue
                    val parsed = raw.trim().replace(Regex("[dD][bB]"), "").trim().toFloatOrNull()
                    if (parsed != null) return parsed
                }
                return null
            }
            Values(extract(trackKeys), extract(albumKeys)).takeIf { it.trackDb != null || it.albumDb != null }
        }.getOrNull()
        if (values != null) cache[key] = values
        return values
    }

    fun clearCache() = cache.clear()
}
