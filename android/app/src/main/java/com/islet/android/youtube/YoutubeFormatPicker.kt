package com.islet.android.youtube

/**
 * Chooses which audio stream to use. Kept free of library types so it can be unit tested.
 *
 * AAC in an M4A container is preferred because it plays and seeks everywhere and the saved file
 * opens in any music app. Opus is only used when no M4A stream exists.
 */
object YoutubeFormatPicker {

    data class Candidate(
        val isM4a: Boolean,
        /** Average bitrate in kbps, or a value below zero when unknown. */
        val bitrate: Int,
        /** True when the stream is a plain file URL rather than a manifest or live stream. */
        val isPlainUrl: Boolean,
        val hasUrl: Boolean
    )

    /** Index in [candidates] of the best playable stream, or null when none can be played. */
    fun pick(candidates: List<Candidate>): Int? {
        val playable = candidates.withIndex().filter { it.value.isPlainUrl && it.value.hasUrl }
        if (playable.isEmpty()) return null
        val pool = playable.filter { it.value.isM4a }.ifEmpty { playable }
        // maxByOrNull keeps the first of equal values, so ties resolve in the extractor's order.
        return pool.maxByOrNull { it.value.bitrate }?.index
    }
}
