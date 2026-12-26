package com.islet.android.youtube

import java.util.Locale
import kotlin.math.abs

/**
 * A song that is saved on this device. It is read from the phone's own music storage (MediaStore),
 * and joined with the download list for the cover and the YouTube id.
 */
data class LocalSong(
    /** The id the player uses: the YouTube video id when known, otherwise the file's address. */
    val key: String,
    /** content:// address of the audio file. Playing this needs no internet. */
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val addedAtMs: Long,
    val videoId: String?,
    /** A saved cover file path, or an https address when there is no saved file. Null when unknown. */
    val artwork: String?,
    /** The file's number in the phone's music storage, or 0 when it isn't known. */
    val mediaId: Long = 0L,
    /** When the file last changed. A changed file may have a new cover. */
    val modifiedAtMs: Long = 0L,
    val folderPath: String = "",
    val genres: List<String> = emptyList()
) {
    /** Where this song's own cover can be read from (the picture inside the file). Null when the file isn't known. */
    val songArt: SongArt? get() = if (mediaId > 0) SongArt(mediaId, uri, modifiedAtMs, artist, title) else null

    /**
     * What to show as the cover: a saved cover file or address (downloads), otherwise the picture
     * inside this song's own file. It is never an album's cover, so songs don't share one by mistake.
     */
    val cover: Any? get() = artwork?.let { if (it.startsWith("/")) java.io.File(it) else it } ?: songArt

    val artistLabel: String get() = artist.ifBlank { UNKNOWN_ARTIST }
    val albumLabel: String get() = album.ifBlank { UNKNOWN_ALBUM }

    companion object {
        const val UNKNOWN_ARTIST = "Unknown artist"
        const val UNKNOWN_ALBUM = "Unknown album"
    }
}

/** What the list is sorted by. */
enum class SortKey(val label: String) {
    ADDED("Date added"),
    TITLE("Title"),
    ARTIST("Artist"),
    DURATION("Duration")
}

/** The ways the song list can be ordered: one of four things, ascending or descending. */
enum class SongSort(val label: String, val short: String, val key: SortKey, val ascending: Boolean) {
    ADDED_NEWEST("Date added: newest first", "Newest", SortKey.ADDED, false),
    ADDED_OLDEST("Date added: oldest first", "Oldest", SortKey.ADDED, true),
    TITLE_AZ("Title: A to Z", "Title A-Z", SortKey.TITLE, true),
    TITLE_ZA("Title: Z to A", "Title Z-A", SortKey.TITLE, false),
    ARTIST_AZ("Artist: A to Z", "Artist A-Z", SortKey.ARTIST, true),
    ARTIST_ZA("Artist: Z to A", "Artist Z-A", SortKey.ARTIST, false),
    DURATION_SHORT("Duration: shortest first", "Shortest", SortKey.DURATION, true),
    DURATION_LONG("Duration: longest first", "Longest", SortKey.DURATION, false);

    companion object {
        fun of(key: SortKey, ascending: Boolean): SongSort = entries.first { it.key == key && it.ascending == ascending }
    }
}

/** Identifies the picture inside one song's file. The change time is part of it, so an edited file gets its new cover. */
data class SongArt(
    val mediaId: Long,
    val uri: String,
    val modifiedAtMs: Long,
    /** For a song with no picture inside: what to look for online. Not part of the cover's identity. */
    val artist: String = "",
    val title: String = ""
)

data class LocalAlbum(val name: String, val artist: String, val songs: List<LocalSong>) {
    val artwork: String? get() = songs.firstNotNullOfOrNull { it.artwork }

    /** The cover of the first song that has a saved one, otherwise of the first song. */
    val cover: Any? get() = (songs.firstOrNull { it.artwork != null } ?: songs.firstOrNull())?.cover
}

data class LocalArtist(val name: String, val songs: List<LocalSong>) {
    val artwork: String? get() = songs.firstNotNullOfOrNull { it.artwork }
    val cover: Any? get() = (songs.firstOrNull { it.artwork != null } ?: songs.firstOrNull())?.cover
}

data class LocalFolder(val path: String, val songs: List<LocalSong>) {
    val name: String get() = path.trimEnd('/').substringAfterLast('/').ifBlank { "Music" }
}

data class LocalGenre(val name: String, val songs: List<LocalSong>)

object LocalSongs {
    private val byText = Comparator<String> { a, b -> a.compareTo(b, ignoreCase = true) }

    /** Orders [songs]. Songs that tie are put newest first, so the result never jumps around. */
    fun sort(songs: List<LocalSong>, sort: SongSort): List<LocalSong> {
        val newestFirst = compareByDescending<LocalSong> { it.addedAtMs }
        val order: Comparator<LocalSong> = when (sort) {
            SongSort.ADDED_NEWEST -> newestFirst
            SongSort.ADDED_OLDEST -> compareBy<LocalSong> { it.addedAtMs }
            SongSort.TITLE_AZ -> compareBy(byText) { it.title }
            SongSort.TITLE_ZA -> compareByDescending(byText) { it.title }
            SongSort.ARTIST_AZ -> compareBy(byText) { it.artistLabel }
            SongSort.ARTIST_ZA -> compareByDescending(byText) { it.artistLabel }
            SongSort.DURATION_SHORT -> compareBy<LocalSong> { it.durationMs }
            SongSort.DURATION_LONG -> compareByDescending<LocalSong> { it.durationMs }
        }
        return songs.sortedWith(order.then(newestFirst))
    }

    /**
     * Drops repeats: the same file, the same YouTube song, or the same title and artist with
     * (nearly) the same length. The newest copy is the one kept.
     */
    fun dedupe(songs: List<LocalSong>): List<LocalSong> {
        val seenUris = HashSet<String>()
        val seenVideos = HashSet<String>()
        val lengthsByName = HashMap<String, MutableList<Long>>()
        val kept = ArrayList<LocalSong>()
        for (song in songs.sortedByDescending { it.addedAtMs }) {
            if (!seenUris.add(song.uri)) continue
            if (song.videoId != null && !seenVideos.add(song.videoId)) continue
            val name = normalize(song.artist) + "|" + normalize(song.title)
            val lengths = lengthsByName.getOrPut(name) { mutableListOf() }
            // Lengths within two seconds count as the same recording; an unknown length matches anything
            val repeat = lengths.any { it == 0L || song.durationMs == 0L || abs(it - song.durationMs) <= 2000 }
            if (repeat) continue
            lengths += song.durationMs
            kept += song
        }
        return kept
    }

    fun albums(songs: List<LocalSong>): List<LocalAlbum> =
        songs.groupBy { normalize(it.albumLabel) }
            .values
            .map { group ->
                val artists = group.map { normalize(it.artistLabel) }.distinct()
                LocalAlbum(
                    name = group.first().albumLabel,
                    artist = if (artists.size == 1) group.first().artistLabel else "Various artists",
                    songs = group
                )
            }
            .sortedWith(compareBy(byText) { it.name })

    fun folders(songs: List<LocalSong>): List<LocalFolder> =
        songs.groupBy { it.folderPath.ifBlank { "Music/" } }
            .map { (path, group) -> LocalFolder(path, group) }
            .sortedWith(compareBy(byText) { it.path })

    fun genres(songs: List<LocalSong>): List<LocalGenre> =
        songs.flatMap { song -> song.genres.map { it to song } }
            .groupBy({ it.first }, { it.second })
            .map { (name, group) -> LocalGenre(name, group.distinctBy { it.key }) }
            .sortedWith(compareBy(byText) { it.name })

    fun artists(songs: List<LocalSong>): List<LocalArtist> =
        songs.groupBy { normalize(it.artistLabel) }
            .values
            .map { group -> LocalArtist(group.first().artistLabel, group) }
            .sortedWith(compareBy(byText) { it.name })

    /** Lower case, with only letters and digits left, so "Song (Live)!" and "song live" match. */
    internal fun normalize(text: String): String = SongNames.normalize(text)
}
