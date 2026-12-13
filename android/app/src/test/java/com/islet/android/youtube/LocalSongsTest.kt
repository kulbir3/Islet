package com.islet.android.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSongsTest {
    private fun song(
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        durationMs: Long = 200_000,
        addedAtMs: Long = 1_000,
        videoId: String? = null,
        uri: String = "content://media/external_primary/audio/media/$title$artist$addedAtMs"
    ) = LocalSong(videoId ?: uri, uri, title, artist, album, durationMs, addedAtMs, videoId, null)

    private fun titles(list: List<LocalSong>) = list.map { it.title }

    // ----- sorting

    private val library = listOf(
        song("banana", "Zed", durationMs = 100_000, addedAtMs = 2_000),
        song("Apple", "yan", durationMs = 300_000, addedAtMs = 3_000),
        song("cherry", "Xu", durationMs = 200_000, addedAtMs = 1_000)
    )

    @Test fun sortsByDateAdded() {
        assertEquals(listOf("Apple", "banana", "cherry"), titles(LocalSongs.sort(library, SongSort.ADDED_NEWEST)))
        assertEquals(listOf("cherry", "banana", "Apple"), titles(LocalSongs.sort(library, SongSort.ADDED_OLDEST)))
    }

    @Test fun sortsByTitleWithoutCaringAboutCase() {
        assertEquals(listOf("Apple", "banana", "cherry"), titles(LocalSongs.sort(library, SongSort.TITLE_AZ)))
        assertEquals(listOf("cherry", "banana", "Apple"), titles(LocalSongs.sort(library, SongSort.TITLE_ZA)))
    }

    @Test fun sortsByArtist() {
        assertEquals(listOf("cherry", "Apple", "banana"), titles(LocalSongs.sort(library, SongSort.ARTIST_AZ)))
        assertEquals(listOf("banana", "Apple", "cherry"), titles(LocalSongs.sort(library, SongSort.ARTIST_ZA)))
    }

    @Test fun sortsByDuration() {
        assertEquals(listOf("banana", "cherry", "Apple"), titles(LocalSongs.sort(library, SongSort.DURATION_SHORT)))
        assertEquals(listOf("Apple", "cherry", "banana"), titles(LocalSongs.sort(library, SongSort.DURATION_LONG)))
    }

    @Test fun songsThatTieComeNewestFirst() {
        val tied = listOf(
            song("same", "A", addedAtMs = 1_000, uri = "u1"),
            song("same", "B", addedAtMs = 3_000, uri = "u2"),
            song("same", "C", addedAtMs = 2_000, uri = "u3")
        )
        assertEquals(listOf("B", "C", "A"), LocalSongs.sort(tied, SongSort.TITLE_AZ).map { it.artist })
    }

    @Test fun sortsByAlbum() {
        val list = listOf(song("1", album = "Zebra"), song("2", album = "apple"), song("3", album = "Mango"))
        assertEquals(listOf("2", "3", "1"), titles(LocalSongs.sort(list, SongSort.ALBUM_AZ)))
        assertEquals(listOf("1", "3", "2"), titles(LocalSongs.sort(list, SongSort.ALBUM_ZA)))
    }

    @Test fun theSavedSortOrderIsItsPosition_soNewOnesGoAtTheEnd() {
        assertEquals(0, SongSort.ADDED_NEWEST.ordinal)
        assertEquals(7, SongSort.DURATION_LONG.ordinal)
        assertEquals(8, SongSort.ALBUM_AZ.ordinal)
    }

    @Test fun everySortOrderKeepsEverySong() {
        SongSort.entries.forEach { assertEquals(library.size, LocalSongs.sort(library, it).size) }
    }

    @Test fun sortingAnEmptyListIsFine() {
        SongSort.entries.forEach { assertTrue(LocalSongs.sort(emptyList(), it).isEmpty()) }
    }

    // ----- no duplicates

    @Test fun theSameFileAppearsOnce() {
        val list = listOf(song("a", uri = "content://x/1"), song("a", uri = "content://x/1"))
        assertEquals(1, LocalSongs.dedupe(list).size)
    }

    @Test fun theSameYoutubeSongAppearsOnce() {
        val list = listOf(
            song("Song", videoId = "dQw4w9WgXcQ", uri = "u1", addedAtMs = 1_000),
            song("Song (copy)", videoId = "dQw4w9WgXcQ", uri = "u2", addedAtMs = 2_000)
        )
        val result = LocalSongs.dedupe(list)
        assertEquals(1, result.size)
        assertEquals("Song (copy)", result.single().title) // the newest copy is kept
    }

    @Test fun sameTitleAndArtistWithTheSameLengthIsARepeat() {
        val list = listOf(
            song("Creep", "Radiohead", durationMs = 238_000, uri = "u1"),
            song("creep!", "RADIOHEAD", durationMs = 239_500, uri = "u2")
        )
        assertEquals(1, LocalSongs.dedupe(list).size)
    }

    @Test fun anUnknownLengthStillMatches() {
        val list = listOf(song("Creep", "Radiohead", durationMs = 0, uri = "u1"), song("Creep", "Radiohead", durationMs = 238_000, uri = "u2"))
        assertEquals(1, LocalSongs.dedupe(list).size)
    }

    @Test fun aLiveVersionWithAnotherLengthIsKept() {
        val list = listOf(
            song("Creep", "Radiohead", durationMs = 238_000, uri = "u1"),
            song("Creep", "Radiohead", durationMs = 305_000, uri = "u2")
        )
        assertEquals(2, LocalSongs.dedupe(list).size)
    }

    @Test fun differentSongsAreAllKept() {
        val list = listOf(song("A", uri = "u1"), song("B", uri = "u2"), song("A", "Other", uri = "u3"))
        assertEquals(3, LocalSongs.dedupe(list).size)
    }

    @Test fun titlesInOtherScriptsAreNotMergedIntoOne() {
        val list = listOf(song("踊り子", "Vaundy", uri = "u1"), song("夜に駆ける", "Vaundy", uri = "u2"))
        assertEquals(2, LocalSongs.dedupe(list).size)
    }

    // ----- albums and artists

    @Test fun groupsSongsIntoAlbums() {
        val list = listOf(
            song("1", "A", album = "First"), song("2", "A", album = "first"), song("3", "B", album = "Second"),
            song("4", "C", album = "")
        )
        val albums = LocalSongs.albums(list)
        assertEquals(listOf("First", "Second", "Unknown album"), albums.map { it.name })
        assertEquals(2, albums.first { it.name == "First" }.songs.size)
    }

    @Test fun anAlbumWithSeveralArtistsIsVariousArtists() {
        val albums = LocalSongs.albums(listOf(song("1", "A", album = "Mix"), song("2", "B", album = "Mix")))
        assertEquals("Various artists", albums.single().artist)
        val single = LocalSongs.albums(listOf(song("1", "A", album = "Solo"), song("2", "a", album = "Solo")))
        assertEquals("A", single.single().artist)
    }

    @Test fun groupsSongsIntoArtists() {
        val artists = LocalSongs.artists(listOf(song("1", "Joji"), song("2", "joji"), song("3", "Ado"), song("4", "")))
        assertEquals(listOf("Ado", "Joji", "Unknown artist"), artists.map { it.name })
        assertEquals(2, artists.first { it.name == "Joji" }.songs.size)
    }

    @Test fun anAlbumShowsTheFirstCoverThatExists() {
        val withCover = song("1", album = "X").copy(artwork = "/covers/a.jpg")
        val albums = LocalSongs.albums(listOf(song("0", album = "X"), withCover))
        assertEquals("/covers/a.jpg", albums.single().artwork)
    }

    // ----- covers

    @Test fun eachSongOnTheDeviceGetsItsOwnCover() {
        val a = song("A", uri = "content://media/external/audio/media/11").copy(mediaId = 11, modifiedAtMs = 5, album = "Music")
        val b = song("B", uri = "content://media/external/audio/media/12").copy(mediaId = 12, modifiedAtMs = 5, album = "Music")
        // Same album name, but never the same cover
        assertTrue(a.cover != b.cover)
        assertEquals(SongArt(11, "content://media/external/audio/media/11", 5), a.cover)
    }

    @Test fun aDownloadShowsItsSavedCoverBeforeThePictureInTheFile() {
        val saved = song("A").copy(mediaId = 11, artwork = "/data/covers/abc.jpg")
        assertEquals(java.io.File("/data/covers/abc.jpg"), saved.cover)
        val online = song("A").copy(mediaId = 11, artwork = "https://i.ytimg.com/x.jpg")
        assertEquals("https://i.ytimg.com/x.jpg", online.cover)
    }

    @Test fun aSongWithNothingToReadFromHasNoCover() {
        assertEquals(null, song("A").cover)
    }

    @Test fun aChangedFileGetsANewCoverKey() {
        val before = song("A").copy(mediaId = 11, modifiedAtMs = 1)
        val after = song("A").copy(mediaId = 11, modifiedAtMs = 2)
        assertTrue(before.cover != after.cover)
    }
}
