package com.islet.android.youtube

/** Reads the parameters googlevideo embeds in a stream URL. Pure string parsing. */
object YoutubeStreamUrls {
    private val EXPIRE = Regex("[?&]expire=(\\d{9,12})(?:&|$)")
    private val CLEN = Regex("[?&]clen=(\\d{1,12})(?:&|$)")

    /** Epoch millis at which the URL expires, or 0 when the URL carries no expiry. */
    fun expiryMillis(url: String): Long =
        EXPIRE.find(url)?.groupValues?.get(1)?.toLongOrNull()?.times(1000L) ?: 0L

    /** Total byte size announced in the URL, or -1 when absent. */
    fun contentLength(url: String): Long =
        CLEN.find(url)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
}
