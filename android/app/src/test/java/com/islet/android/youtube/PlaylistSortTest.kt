package com.islet.android.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistSortTest {
    private fun song(id: String, title: String, artist: String = "A", durationMs: Long = 200_000, addedAtMs: Long = 0) =
        YtSong(id, title, artist, null, durationMs, addedAtMs = addedAtMs)

    private val tracks = listOf(
        song("1", "banana", "Zed", 100_000, addedAtMs = 30),
        song("2", "Apple", "yan", 300_000, addedAtMs = 10),
        song("3", "cherry", "Xu", 200_000, addedAtMs = 20)
    )

    private fun ids(list: List<YtSong>) = list.map { it.videoId }

    @Test fun customOrderIsTheStoredOrder() {
        assertEquals(listOf("1", "2", "3"), ids(PlaylistSort.apply(tracks, PlaylistSortKey.CUSTOM, false)))
        assertEquals(listOf("3", "2", "1"), ids(PlaylistSort.apply(tracks, PlaylistSortKey.CUSTOM, true)))
    }

    @Test fun sortsByDateAdded() {
        assertEquals(listOf("2", "3", "1"), ids(PlaylistSort.apply(tracks, PlaylistSortKey.ADDED, false)))
        assertEquals(listOf("1", "3", "2"), ids(PlaylistSort.apply(tracks, PlaylistSortKey.ADDED, true)))
    }

    @Test fun sortsByTitleIgnoringCase() {
        assertEquals(listOf("2", "1", "3"), ids(PlaylistSort.apply(tracks, PlaylistSortKey.TITLE, false)))
        assertEquals(listOf("3", "1", "2"), ids(PlaylistSort.apply(tracks, PlaylistSortKey.TITLE, true)))
    }

    @Test fun sortsByArtistAndDuration() {
        assertEquals(listOf("3", "2", "1"), ids(PlaylistSort.apply(tracks, PlaylistSortKey.ARTIST, false)))
        assertEquals(listOf("1", "3", "2"), ids(PlaylistSort.apply(tracks, PlaylistSortKey.DURATION, false)))
        assertEquals(listOf("2", "3", "1"), ids(PlaylistSort.apply(tracks, PlaylistSortKey.DURATION, true)))
    }

    @Test fun songsThatTieKeepTheirStoredOrder() {
        val same = listOf(song("a", "Same"), song("b", "Same"), song("c", "Same"))
        assertEquals(listOf("a", "b", "c"), ids(PlaylistSort.apply(same, PlaylistSortKey.TITLE, false)))
        assertEquals(listOf("a", "b", "c"), ids(PlaylistSort.apply(same, PlaylistSortKey.TITLE, true)))
    }

    @Test fun anEmptyPlaylistIsFine() {
        PlaylistSortKey.entries.forEach { assertEquals(0, PlaylistSort.apply(emptyList(), it, false).size) }
    }

    @Test fun anUnknownSavedKeyMeansCustomOrder() {
        assertEquals(PlaylistSortKey.CUSTOM, PlaylistSortKey.fromId(null))
        assertEquals(PlaylistSortKey.CUSTOM, PlaylistSortKey.fromId("nonsense"))
        assertEquals(PlaylistSortKey.TITLE, PlaylistSortKey.fromId("title"))
    }

    @Test fun aPhoneSongAndAYoutubeSongAreBothSongs() {
        val local = YtSong("local:5", "T", "A", null, 1000, uri = "content://x/5", mediaId = 5, modifiedAtMs = 9)
        assertEquals(true, local.isLocal)
        assertEquals(SongArt(5, "content://x/5", 9), local.cover)
        val youtube = YtSong("abc", "T", "A", "https://i.ytimg.com/a.jpg", 1000)
        assertEquals(false, youtube.isLocal)
        assertEquals("https://i.ytimg.com/a.jpg", youtube.cover)
    }
}
