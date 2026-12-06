package com.islet.android.youtube

/** A resolved audio stream: direct URL plus what is needed to fetch and save it correctly. */
data class YoutubeAudio(
    val url: String,
    /** File extension to save with, e.g. "m4a". */
    val extension: String,
    val mimeType: String,
    /** Total size in bytes when YouTube reported it, otherwise -1. */
    val contentLength: Long = -1L,
    /** Epoch millis after which [url] stops working, or 0 when unknown. */
    val expiresAtMs: Long = 0L,
    /** User-Agent of the YouTube client that issued [url]. It must be sent when fetching it. */
    val userAgent: String? = null
)
