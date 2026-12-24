package com.islet.android.youtube

/**
 * A song in search results and in your playlists. It is a YouTube Music track, or a song that is a
 * file on the phone ([uri] is then its address, and playing it needs no internet).
 */
data class YtSong(
    /** The YouTube video id, or "local:<number>" for a file that didn't come from YouTube. */
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
    val uri: String? = null,
    val mediaId: Long = 0L,
    val modifiedAtMs: Long = 0L,
    /** When it was put in the playlist. */
    val addedAtMs: Long = 0L,
    val album: String? = null
) {
    val isLocal: Boolean get() = uri != null

    /** What to show as its cover: the picture online, or the picture inside the file. */
    val cover: Any? get() = thumbnailUrl ?: if (mediaId > 0 && uri != null) SongArt(mediaId, uri, modifiedAtMs) else null
}

/** A song on the phone as something that can go in a playlist. A downloaded song keeps its YouTube id, so it is one entry whichever way it is added. */
fun LocalSong.toPlaylistSong(): YtSong = YtSong(
    videoId = videoId ?: "local:$mediaId",
    title = title,
    artist = artist,
    thumbnailUrl = artwork?.takeIf { it.startsWith("http") },
    durationMs = durationMs,
    uri = uri,
    mediaId = mediaId,
    modifiedAtMs = modifiedAtMs,
    album = album.ifBlank { null }
)

/** A public playlist with its tracks. [isTruncated] is true when the playlist was longer than what was loaded. */
data class YtPlaylist(
    val id: String,
    val title: String,
    val creator: String,
    val thumbnailUrl: String?,
    val trackCount: Long,
    val tracks: List<YtSong>,
    val isTruncated: Boolean
)

/** A finished download as a song, so it can go in queues and playlists like any other. */
fun DownloadRecord.toSong() = YtSong(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    durationMs = durationMs
)
