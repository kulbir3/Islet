package com.islet.android.youtube

import java.io.File

/*
 * Playlists and Liked songs hold [YtSong]s. A song that is only on the phone has no YouTube id, so it is
 * kept in the same shape with [YtSong.localUri] set, and these helpers tell the two apart.
 */

/** True for a song that lives only on this phone and plays from its file. */
val YtSong.isLocal: Boolean get() = localUri != null

/** The picture inside this song's own file, for a local song with no saved cover. */
val YtSong.songArt: SongArt?
    get() = if (localUri != null && thumbnailUrl == null && mediaId > 0) SongArt(mediaId, localUri, modifiedAtMs, artist, title) else null

/** What to draw as this song's cover: an address, a saved file, or the picture inside the file. */
val YtSong.cover: Any?
    get() {
        val saved = thumbnailUrl
        return when {
            saved == null -> songArt
            saved.startsWith("/") -> File(saved)
            else -> saved
        }
    }

/** This song as a playlist or Liked entry. */
fun LocalSong.toSong(): YtSong =
    if (videoId != null) {
        YtSong(videoId, title, artist, artwork?.takeIf { it.startsWith("http") }, durationMs)
    } else {
        YtSong(key, title, artist, artwork, durationMs, localUri = uri, mediaId = mediaId, modifiedAtMs = modifiedAtMs)
    }
