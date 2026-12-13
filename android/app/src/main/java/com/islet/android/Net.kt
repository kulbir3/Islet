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

    /** The answer to a request. [code] is -1 when the request could not be made at all (no connection, timeout). */
    class Response(val code: Int, val body: ByteArray?) {
        val ok: Boolean get() = code == 200
        /** The server answered "not found". Asking again will not help. */
        val notFound: Boolean get() = code == 404
        /** Worth asking again later: no connection, a busy server or an error on its side. */
        val transient: Boolean get() = code == -1 || code == 429 || code >= 500
    }

    /** One request. Retries a few times, with a pause, when the connection or the server fails. */
    fun request(url: String, timeoutMs: Int = 8000, retries: Int = 2): Response {
        var last = Response(-1, null)
        for (attempt in 0..retries) {
            if (attempt > 0) {
                try {
                    Thread.sleep(400L * attempt)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return last
                }
            }
            last = requestOnce(url, timeoutMs)
            if (!last.transient) return last
        }
        return last
    }

    private fun requestOnce(url: String, timeoutMs: Int): Response {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            Response(code, if (code == 200) conn.inputStream.use { it.readBytes() } else null)
        } catch (e: Exception) {
            Response(-1, null)
        } finally {
            conn?.disconnect()
        }
    }

    fun get(url: String, timeoutMs: Int = 8000): ByteArray? = request(url, timeoutMs, retries = 0).body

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
