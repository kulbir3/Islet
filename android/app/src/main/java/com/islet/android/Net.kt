package com.islet.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Tiny HTTP helpers. Call these off the main thread. */
object Net {
    private const val USER_AGENT = "Islet-Android/0.1 (https://github.com/kulbir3/Islet)"

    fun get(url: String, timeoutMs: Int = 8000): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode != 200) null else conn.inputStream.use { it.readBytes() }
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Finds a cover through the iTunes Search API, for players that don't give one. */
    fun artwork(artist: String, title: String): Bitmap? {
        val term = Uri.encode("$artist $title")
        val body = get("https://itunes.apple.com/search?term=$term&entity=song&limit=1") ?: return null
        return try {
            val small = JSONObject(String(body)).getJSONArray("results")
                .optJSONObject(0)?.optString("artworkUrl100").orEmpty()
            if (small.isEmpty()) return null
            val bytes = get(small.replace("100x100bb", "600x600bb")) ?: return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        }
    }
}
