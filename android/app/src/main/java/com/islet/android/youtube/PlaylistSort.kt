package com.islet.android.youtube

/** How a playlist can be shown. The custom order is the one you made by moving songs. */
enum class PlaylistSortKey(val id: String, val label: String) {
    CUSTOM("custom", "Custom order"),
    ADDED("added", "Date added"),
    TITLE("title", "Title"),
    ARTIST("artist", "Artist"),
    DURATION("duration", "Duration");

    companion object {
        fun fromId(id: String?): PlaylistSortKey = entries.firstOrNull { it.id == id } ?: CUSTOM
    }
}

object PlaylistSort {
    /** The tracks of a playlist in the order to show. Songs that tie keep their stored order. */
    fun apply(tracks: List<YtSong>, key: PlaylistSortKey, descending: Boolean): List<YtSong> {
        val indexed = tracks.withIndex().toList()
        val byText = Comparator<String> { a, b -> a.compareTo(b, ignoreCase = true) }
        val order: Comparator<IndexedValue<YtSong>> = when (key) {
            PlaylistSortKey.CUSTOM -> compareBy { it.index }
            PlaylistSortKey.ADDED -> compareBy<IndexedValue<YtSong>> { it.value.addedAtMs }
            PlaylistSortKey.TITLE -> compareBy(byText) { it.value.title }
            PlaylistSortKey.ARTIST -> compareBy(byText) { it.value.artist.ifBlank { LocalSong.UNKNOWN_ARTIST } }
            PlaylistSortKey.DURATION -> compareBy<IndexedValue<YtSong>> { it.value.durationMs }
        }
        val direction = if (descending) order.reversed() else order
        // Ties keep the stored order whichever way it is read
        return indexed.sortedWith(direction.then(compareBy { it.index })).map { it.value }
    }
}
