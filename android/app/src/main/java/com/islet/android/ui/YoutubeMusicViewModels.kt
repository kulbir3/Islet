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
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
 * rest are recommendations from YouTube Music, mostly Japanese and Korean pop with a few English
 * songs in between.
 */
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
            if (songs.isNotEmpty()) add(YtShelf.SongsShelf("Recents", songs.take(12).map { it.toSong() }))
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
            addAll(localShelves.filterIsInstance<YtShelf.SongsShelf>())          // Recents
            addAll(onlineShelves.filter { it.title == RECOMMENDED })
            addAll(onlineShelves.filter { it.title.startsWith(MORE_LIKE) })
            addAll(localShelves.filterIsInstance<YtShelf.ArtistsShelf>())
            addAll(onlineShelves.filter { it.title == MIXES })
            addAll(localShelves.filterIsInstance<YtShelf.PlaylistsShelf>())
        }
        YtHomeUi(shelves = shelves, loading = loading && shelves.isEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YtHomeUi())

    private var loader: Job? = null

    init {
        loadOnline()
    }

    private fun loadOnline() {
        loader?.cancel()
        online.value = emptyList()
        onlineLoading.value = true

        loader = viewModelScope.launch {
            // The home leans Japanese and Korean pop, with an English song every now and then
            val jpop = async { services.repository.searchSongs(JPOP).getOrElse { emptyList() } }
            val kpop = async { services.repository.searchSongs(KPOP).getOrElse { emptyList() } }
            val english = async { services.repository.searchSongs(ENGLISH).getOrElse { emptyList() } }

            val recommended = blend(jpop.await(), kpop.await(), english.await())
            if (recommended.isNotEmpty()) addOnline(YtShelf.SongsShelf(RECOMMENDED, recommended))

            val jobs = listOf(
                launch {
                    val kpopMix = services.repository.searchPlaylists("$KPOP mix").getOrElse { emptyList() }
                    val jpopMix = services.repository.searchPlaylists("$JPOP mix").getOrElse { emptyList() }
                    val mixed = blendAlbums(jpopMix, kpopMix)
                    if (mixed.isNotEmpty()) addOnline(YtShelf.AlbumsShelf(MIXES, mixed, isPlaylist = true))
                },
                launch {
                    loadMoreLike(recommended)
                }
            )
            jobs.forEach { it.join() }
            onlineLoading.value = false
        }
    }

    /**
     * "More like": albums by one of the artists in the recommendations, so the row follows the
     * same Japanese and Korean pop taste the other rows are built from.
     */
    private suspend fun loadMoreLike(recommended: List<YtSong>) {
        val neighbour = recommended.map { it.artist }.firstOrNull { it.isNotBlank() } ?: return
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

        // What the suggestions are searched for. Two in five songs comes from each of these, and
        // one in five is English, so the home is mostly Japanese and Korean pop.
        const val JPOP = "j-pop hits"
        const val KPOP = "k-pop hits"
        const val ENGLISH = "english pop hits"
    }
}

/**
 * The suggestion row: two Japanese songs, two Korean ones, then one English, repeated. Songs that
 * turn up more than once are kept once, and the row stops at [size].
 */
private fun blend(
    jpop: List<YtSong>,
    kpop: List<YtSong>,
    english: List<YtSong>,
    size: Int = 14
): List<YtSong> {
    val mixed = ArrayList<YtSong>(size)
    val seen = HashSet<String>()
    var j = 0
    var k = 0
    var e = 0
    while (mixed.size < size && (j < jpop.size || k < kpop.size || e < english.size)) {
        val song = when {
            mixed.size % 5 == 4 && e < english.size -> english[e++]
            mixed.size % 2 == 0 && j < jpop.size -> jpop[j++]
            k < kpop.size -> kpop[k++]
            j < jpop.size -> jpop[j++]
            e < english.size -> english[e++]
            else -> break
        }
        if (seen.add(song.videoId)) mixed += song
    }
    return mixed
}

/** Playlist mixes, Korean and Japanese taken alternately. */
private fun blendAlbums(jpop: List<YtAlbum>, kpop: List<YtAlbum>, size: Int = 12): List<YtAlbum> {
    val mixed = ArrayList<YtAlbum>(size)
    val seen = HashSet<String>()
    var j = 0
    var k = 0
    while (mixed.size < size && (j < jpop.size || k < kpop.size)) {
        val album = when {
            mixed.size % 2 == 0 && k < kpop.size -> kpop[k++]
            j < jpop.size -> jpop[j++]
            else -> kpop[k++]
        }
        if (seen.add(album.id)) mixed += album
    }
    return mixed
}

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
