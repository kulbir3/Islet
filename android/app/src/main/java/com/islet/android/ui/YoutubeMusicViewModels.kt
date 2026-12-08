package com.islet.android.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.islet.android.youtube.DownloadRecord
import com.islet.android.youtube.Playlist
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtAlbum
import com.islet.android.youtube.YtArtist
import com.islet.android.youtube.YtArtistPage
import com.islet.android.youtube.YtPlaylist
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.summary
import com.islet.android.youtube.toSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// region Home

/** One row on the YouTube Music home screen. Every row scrolls sideways. */
sealed interface YtShelf {
    val title: String

    data class SongsShelf(override val title: String, val songs: List<YtSong>) : YtShelf
    data class AlbumsShelf(
        override val title: String,
        val albums: List<YtAlbum>,
        val isPlaylist: Boolean = false
    ) : YtShelf

    data class ArtistsShelf(override val title: String, val artists: List<YtArtist>) : YtShelf

    /** Playlists made in Islet, which is what "Jump back in" resumes. */
    data class PlaylistsShelf(override val title: String, val playlists: List<Playlist>) : YtShelf
}

data class YtHomeUi(
    val shelves: List<YtShelf> = emptyList(),
    val loading: Boolean = true
)

/**
 * The YouTube Music home: rows of songs, artists, albums and playlists. The rows that are about
 * this phone (recent songs, favourite artists, saved playlists) come from the library, and the
 * rest are found on YouTube Music with the artists you listen to most as the starting point.
 */
@OptIn(FlowPreview::class)
class YtHomeViewModel(app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)

    private val online = MutableStateFlow<List<YtShelf>>(emptyList())
    private val onlineLoading = MutableStateFlow(true)

    private val local: StateFlow<List<YtShelf>> = combine(
        services.downloads.records,
        services.deviceMusic.songs,
        services.playlists.playlists
    ) { records, phone, playlists ->
        val songs = mergeSongs(records, phone)
        buildList {
            if (songs.isNotEmpty()) add(YtShelf.SongsShelf("Recent", songs.take(12).map { it.toSong() }))
            val artists = songs.artistsOf()
            if (artists.isNotEmpty()) {
                add(
                    YtShelf.ArtistsShelf(
                        "Your favourite artists",
                        artists.take(12).map { YtArtist(it.name, channelUrl = null, thumbnailUrl = it.coverUrl) }
                    )
                )
            }
            if (playlists.isNotEmpty()) add(YtShelf.PlaylistsShelf("Jump back in", playlists.take(12)))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val state: StateFlow<YtHomeUi> = combine(local, online, onlineLoading) { localShelves, onlineShelves, loading ->
        // The rows are put in the order the screen shows them, wherever they came from
        val shelves = buildList {
            addAll(onlineShelves.filter { it.title == RECOMMENDED })
            addAll(localShelves.filterIsInstance<YtShelf.ArtistsShelf>())
            addAll(localShelves.filterIsInstance<YtShelf.SongsShelf>())
            addAll(onlineShelves.filter { it.title == MIXES })
            addAll(localShelves.filterIsInstance<YtShelf.PlaylistsShelf>())
            addAll(onlineShelves.filter { it.title.startsWith(MORE_LIKE) })
        }
        YtHomeUi(shelves = shelves, loading = loading && shelves.isEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YtHomeUi())

    private var loader: Job? = null
    private var loadedSeeds: List<String>? = null

    init {
        // What to suggest from: the artists of the songs on this phone. The short pause lets the
        // first scan of the phone finish, so the suggestions are not built on an empty library.
        val seeds = combine(services.downloads.records, services.deviceMusic.songs) { records, phone ->
            mergeSongs(records, phone).topArtists(2)
        }.debounce(700).distinctUntilChanged()

        viewModelScope.launch {
            seeds.collect { artists -> loadOnline(artists) }
        }
    }

    private fun loadOnline(artists: List<String>) {
        if (artists == loadedSeeds && !online.value.isEmpty()) return
        loadedSeeds = artists
        loader?.cancel()
        online.value = emptyList()
        onlineLoading.value = true

        val primary = artists.firstOrNull() ?: DEFAULT_SEED
        val second = artists.getOrNull(1) ?: primary

        loader = viewModelScope.launch {
            // The same first search feeds both rows that start from it
            val recommended = async { services.repository.searchSongs(primary).getOrElse { emptyList() } }
            val jobs = listOf(
                launch {
                    val songs = recommended.await()
                    if (songs.isNotEmpty()) addOnline(YtShelf.SongsShelf(RECOMMENDED, songs.take(12)))
                },
                launch {
                    services.repository.searchPlaylists("$primary mix")
                        .onSuccess { albums ->
                            if (albums.isNotEmpty()) addOnline(YtShelf.AlbumsShelf(MIXES, albums.take(12), isPlaylist = true))
                        }
                },
                launch {
                    loadMoreLike(primary, second, recommended.await())
                }
            )
            jobs.forEach { it.join() }
            onlineLoading.value = false
        }
    }

    /**
     * "More like": albums by a close neighbour of the artist we started from. The neighbour is
     * another artist that shows up in the first results, which keeps the row relevant; with only
     * one artist to go on, it falls back to the second artist of the library, then to the first.
     */
    private suspend fun loadMoreLike(primary: String, second: String, recommended: List<YtSong>) {
        val neighbour = recommended.map { it.artist }
            .firstOrNull { it.isNotBlank() && !it.equals(primary, ignoreCase = true) }
            ?: second
        if (neighbour.equals(primary, ignoreCase = true)) return
        services.repository.searchAlbums(neighbour).onSuccess { albums ->
            if (albums.isNotEmpty()) addOnline(YtShelf.AlbumsShelf("$MORE_LIKE $neighbour", albums.take(12)))
        }
    }

    private fun addOnline(shelf: YtShelf) {
        online.update { it + shelf }
    }

    fun play(songs: List<YtSong>, index: Int) = services.player.playSongs(songs, index)

    private companion object {
        const val RECOMMENDED = "Recommended for today"
        const val MIXES = "Your top mix"
        const val MORE_LIKE = "More like"

        /** Shown before anything has been downloaded, so the page is never empty. */
        const val DEFAULT_SEED = "top hits"
    }
}

/** The artists heard most in [this] list, most played first. */
private fun List<DownloadRecord>.topArtists(limit: Int): List<String> =
    mapNotNull { record ->
        record.artist.takeIf { it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true) }
    }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .take(limit)
        .map { it.key }

// endregion

// region One artist

data class ArtistUi(
    val loading: Boolean = true,
    val page: YtArtistPage? = null,
    val error: String? = null
)

/** The artist page: their songs, albums, playlists and videos, each in a row of its own. */
class ArtistViewModel(app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)

    var ui by mutableStateOf(ArtistUi())
        private set

    val downloads: StateFlow<Map<String, DownloadRecord>> = services.downloads.records
        .map { list -> list.associateBy { it.videoId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private var loaded: String? = null

    fun load(artist: YtArtist) {
        // Opening the same artist again keeps the page instead of fetching it a second time
        if (loaded == artist.name && ui.page != null) return
        loaded = artist.name
        ui = ArtistUi(loading = true)
        viewModelScope.launch {
            ui = services.repository.artistPage(artist).fold(
                onSuccess = { ArtistUi(loading = false, page = it) },
                onFailure = { ArtistUi(loading = false, error = it.message ?: "Couldn't load this artist") }
            )
        }
    }

    fun retry(artist: YtArtist) {
        loaded = null
        load(artist)
    }

    fun play(songs: List<YtSong>, index: Int) = services.player.playSongs(songs, index)

    fun downloadAll(songs: List<YtSong>, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.Default) { services.downloads.enqueueAll(songs).message() }
            onMessage(message)
        }
    }
}

// endregion

// region One album or playlist

data class RemotePlaylistUi(
    val loading: Boolean = true,
    val playlist: YtPlaylist? = null,
    val error: String? = null
)

/** An album or a public playlist, opened from Search, Home or an artist page. */
class RemotePlaylistViewModel(app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)

    var ui by mutableStateOf(RemotePlaylistUi())
        private set

    val downloads: StateFlow<Map<String, DownloadRecord>> = services.downloads.records
        .map { list -> list.associateBy { it.videoId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private var loadedId: String? = null

    fun load(id: String) {
        if (loadedId == id && ui.playlist != null) return
        loadedId = id
        ui = RemotePlaylistUi()
        viewModelScope.launch {
            ui = services.repository.getPlaylist(id).fold(
                onSuccess = { RemotePlaylistUi(loading = false, playlist = it) },
                onFailure = { RemotePlaylistUi(loading = false, error = it.message ?: "Couldn't open this playlist") }
            )
        }
    }

    fun retry(id: String) {
        loadedId = null
        load(id)
    }

    fun play(playlist: YtPlaylist, index: Int) = services.player.playSongs(playlist.tracks, index)

    fun download(song: YtSong): String = services.downloads.enqueue(song).message(song.title)

    /** A whole album or playlist at once, off the main thread because it can be hundreds of songs. */
    fun downloadAll(songs: List<YtSong>, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.Default) { services.downloads.enqueueAll(songs).message() }
            onMessage(message)
        }
    }
}

// endregion
