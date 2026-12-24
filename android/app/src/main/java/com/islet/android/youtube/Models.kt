package com.islet.android.youtube

/** A YouTube Music track as shown in search results and playlists. */
data class YtSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
    /** Set for a song that is only on this phone: the content:// address of its file. [videoId] is then the file's address. */
    val localUri: String? = null,
    /** The file's number in the phone's music storage, for the picture inside it. 0 when not a local song. */
    val mediaId: Long = 0L,
    val modifiedAtMs: Long = 0L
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
