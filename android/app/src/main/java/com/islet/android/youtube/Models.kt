package com.islet.android.youtube

/** A YouTube Music track as shown in search results and playlists. */
data class YtSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationMs: Long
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

/** The search tabs of YouTube Music. Each one is a separate search on YouTube. */
enum class YtSearchType { SONGS, VIDEOS, ALBUMS, ARTISTS, PLAYLISTS }

/**
 * An album or a public playlist. Both are a YouTube playlist, so both open on the same page and
 * both can be downloaded in one go.
 */
data class YtAlbum(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val trackCount: Long = 0L
)

/** An artist, which on YouTube Music is a channel. */
data class YtArtist(
    val name: String,
    val channelUrl: String? = null,
    val thumbnailUrl: String? = null
)

/** Everything the search page shows for one query: one list per tab. */
data class YtSearchResults(
    val songs: List<YtSong> = emptyList(),
    val videos: List<YtSong> = emptyList(),
    val albums: List<YtAlbum> = emptyList(),
    val artists: List<YtArtist> = emptyList(),
    val playlists: List<YtAlbum> = emptyList()
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && videos.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty()
}

/** An artist page: everything found for one artist, one list per shelf. */
data class YtArtistPage(
    val artist: YtArtist,
    val songs: List<YtSong>,
    val albums: List<YtAlbum>,
    val playlists: List<YtAlbum>,
    val videos: List<YtSong>
)

/** A finished download as a song, so it can go in queues and playlists like any other. */
fun DownloadRecord.toSong() = YtSong(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    durationMs = durationMs
)
