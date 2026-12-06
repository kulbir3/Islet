package com.islet.android.youtube

/**
 * Picks which thumbnail to show. The extractor lists several sizes and the first is often tiny
 * (blurry when stretched) while the last can be far larger than any card needs (slow to download
 * and decode while scrolling). This takes the smallest one that is still sharp enough.
 */
object YoutubeThumbnails {

    data class Candidate(val url: String, val width: Int, val height: Int) {
        val longestSide: Int get() = maxOf(width, height)
        val hasKnownSize: Boolean get() = width > 0 || height > 0
    }

    /** Longest side, in pixels, that a card thumbnail needs to look sharp on a phone. */
    const val DEFAULT_TARGET_PX = 360

    fun pick(candidates: List<Candidate>, targetPx: Int = DEFAULT_TARGET_PX): String? {
        val usable = candidates.filter { it.url.isNotBlank() }
        if (usable.isEmpty()) return null
        val sized = usable.filter { it.hasKnownSize }.sortedBy { it.longestSide }
        if (sized.isEmpty()) return usable.last().url
        return (sized.firstOrNull { it.longestSide >= targetPx } ?: sized.last()).url
    }

    private val SIZE_WH = Regex("=w\\d+-h\\d+")
    private val SIZE_S = Regex("=s\\d+")
    private val RESIZABLE_HOSTS = listOf("googleusercontent.com", "ggpht.com")

    /** Largest size worth asking for; bigger only costs bandwidth and decode time. */
    const val MAX_UPSCALE_PX = 720

    /**
     * YouTube Music cover and avatar links carry their size in the URL (`=w60-h60-l90-rj`), and the
     * server will render the same image at another size. Search results usually list only 60 and
     * 120 pixel versions, which look soft on a phone, so the link is rewritten to ask for [px].
     * Links that don't carry a size, and other hosts, are returned unchanged.
     */
    fun upscale(url: String, px: Int): String {
        if (px <= 0 || RESIZABLE_HOSTS.none { url.contains(it) }) return url
        val size = px.coerceAtMost(MAX_UPSCALE_PX)
        return when {
            SIZE_WH.containsMatchIn(url) -> SIZE_WH.replace(url, "=w$size-h$size")
            SIZE_S.containsMatchIn(url) -> SIZE_S.replace(url, "=s$size")
            else -> url
        }
    }

    /** [pick], then [upscale] when the picked image is smaller than [targetPx]. */
    fun pickSharp(candidates: List<Candidate>, targetPx: Int = DEFAULT_TARGET_PX): String? {
        val url = pick(candidates, targetPx) ?: return null
        val picked = candidates.firstOrNull { it.url == url }
        val needsUpscale = picked == null || !picked.hasKnownSize || picked.longestSide < targetPx
        return if (needsUpscale) upscale(url, targetPx) else url
    }
}
