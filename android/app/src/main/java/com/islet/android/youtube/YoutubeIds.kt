package com.islet.android.youtube

/** Validation and parsing of YouTube ids and links. Pure functions, no Android or network. */
object YoutubeIds {
    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
    private val PLAYLIST_ID = Regex("^[A-Za-z0-9_-]{10,64}$")
    private val VIDEO_ID_IN_URL = Regex("[?&]v=([A-Za-z0-9_-]{11})")
    private val PLAYLIST_ID_IN_URL = Regex("[?&]list=([A-Za-z0-9_-]{10,64})")
    /** YouTube Music links playlists as /browse/VL<playlistId>. */
    private val PLAYLIST_ID_IN_BROWSE_URL = Regex("/browse/VL([A-Za-z0-9_-]{10,64})")
    /** A playlist id pasted on its own: user playlists (PL...) and albums (OLAK5uy_...). */
    private val BARE_PLAYLIST_ID = Regex("^(?:PL|OLAK5uy_)[A-Za-z0-9_-]{10,62}$")

    private val CHANNEL_ID = Regex("^UC[A-Za-z0-9_-]{22}$")
    private val CHANNEL_ID_IN_URL = Regex("/channel/(UC[A-Za-z0-9_-]{22})")

    const val SONG_ID_PREFIX = "yt_"

    fun isValidVideoId(id: String) = VIDEO_ID.matches(id)
    fun isValidPlaylistId(id: String) = PLAYLIST_ID.matches(id)
    fun videoIdFromUrl(url: String): String? = VIDEO_ID_IN_URL.find(url)?.groupValues?.get(1)
    fun playlistIdFromUrl(url: String): String? =
        PLAYLIST_ID_IN_URL.find(url)?.groupValues?.get(1)
            ?: PLAYLIST_ID_IN_BROWSE_URL.find(url)?.groupValues?.get(1)

    /**
     * Mixes ("RD...") are generated from a song and can't be opened as a playlist page, so they
     * are never offered as playlist results.
     */
    fun isMixPlaylistId(id: String) = id.startsWith("RD")

    /**
     * The playlist a search box entry points at, if it is a playlist link or a bare playlist id.
     * Returns null for ordinary search text and for mixes.
     */
    fun playlistIdFromQuery(query: String): String? {
        val text = query.trim()
        val id = playlistIdFromUrl(text) ?: text.takeIf { BARE_PLAYLIST_ID.matches(it) }
        return id?.takeUnless(::isMixPlaylistId)
    }
    fun isValidChannelId(id: String) = CHANNEL_ID.matches(id)
    fun channelIdFromUrl(url: String): String? = CHANNEL_ID_IN_URL.find(url)?.groupValues?.get(1)
    fun channelUrl(channelId: String) = "https://www.youtube.com/channel/$channelId"

    fun playlistUrl(playlistId: String) = "https://www.youtube.com/playlist?list=$playlistId"
    fun watchUrl(videoId: String) = "https://music.youtube.com/watch?v=$videoId"

    /** The id the app uses for a YouTube song in lists and download records. */
    fun songId(videoId: String) = SONG_ID_PREFIX + videoId

    const val PLAYBACK_URI_SCHEME = "ytmusic"

    /**
     * The video id inside a `ytmusic://VIDEO_ID` playback URI, with its case preserved (video ids
     * are case sensitive, and URI host handling is not guaranteed to keep case). Null if the text
     * is not a valid playback URI.
     */
    fun videoIdFromPlaybackUri(uri: String): String? {
        val prefix = "$PLAYBACK_URI_SCHEME://"
        if (!uri.startsWith(prefix)) return null
        val id = uri.substring(prefix.length).substringBefore('/').substringBefore('?').substringBefore('#')
        return id.takeIf { isValidVideoId(it) }
    }
}
