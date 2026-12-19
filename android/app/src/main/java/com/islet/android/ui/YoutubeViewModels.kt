package com.islet.android.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.islet.android.Prefs
import com.islet.android.youtube.DownloadRecord
import com.islet.android.youtube.DownloadState
import com.islet.android.youtube.DownloadSummary
import com.islet.android.youtube.LocalAlbum
import com.islet.android.youtube.LocalArtist
import com.islet.android.youtube.LocalMusicRepository
import com.islet.android.youtube.LocalSong
import com.islet.android.youtube.LocalSongs
import com.islet.android.youtube.Playlist
import com.islet.android.youtube.SongSort
import com.islet.android.youtube.toSong
import com.islet.android.youtube.YoutubeIds
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtPlaylist
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.summary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SearchUi {
    data object Idle : SearchUi
    data object Loading : SearchUi
    data class Error(val message: String) : SearchUi
    data class Songs(val songs: List<YtSong>) : SearchUi
    data class Playlist(val playlist: YtPlaylist) : SearchUi
}

class SearchViewModel(app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)

    var query by mutableStateOf("")
        private set
    var ui by mutableStateOf<SearchUi>(SearchUi.Idle)
        private set

    private var job: Job? = null

    /** Download state per track, so every row can show its own button. */
    val downloads: StateFlow<Map<String, DownloadRecord>> = services.downloads.records
        .map { list -> list.associateBy { it.videoId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun onQueryChange(value: String) {
        query = value
        job?.cancel()
        if (value.isBlank()) {
            ui = SearchUi.Idle
            return
        }
        job = viewModelScope.launch {
            delay(500) // wait until typing pauses
            load(value)
        }
    }

    fun submit() {
        if (query.isBlank()) return
        job?.cancel()
        job = viewModelScope.launch { load(query) }
    }

    private suspend fun load(text: String) {
        ui = SearchUi.Loading
        val playlistId = YoutubeIds.playlistIdFromQuery(text)
        ui = if (playlistId != null) {
            services.repository.getPlaylist(playlistId).fold(
                onSuccess = { SearchUi.Playlist(it) },
                onFailure = { SearchUi.Error(it.message ?: "Couldn't open this playlist") }
            )
        } else {
            services.repository.searchSongs(text).fold(
                onSuccess = { SearchUi.Songs(it) },
                onFailure = { SearchUi.Error(it.message ?: "Search failed") }
            )
        }
    }

    fun play(songs: List<YtSong>, index: Int) = services.player.playSongs(songs, index)

    fun download(song: YtSong): String = services.downloads.enqueue(song).message(song.title)

    /** A big playlist creates many jobs, so this is done off the main thread. */
    fun downloadAll(songs: List<YtSong>, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.Default) { services.downloads.enqueueAll(songs).message() }
            onMessage(message)
        }
    }
}

data class DownloadsUiState(
    val inProgress: List<DownloadRecord> = emptyList(),
    val failed: List<DownloadRecord> = emptyList(),
    val cancelled: List<DownloadRecord> = emptyList(),
    val completed: List<DownloadRecord> = emptyList(),
    val summary: DownloadSummary = DownloadSummary(0, 0, 0)
)

class DownloadsViewModel(private val app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)
    private val manager = services.downloads
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<DownloadsUiState> = manager.records.map { records ->
        DownloadsUiState(
            inProgress = records.filter { it.isActive },
            failed = records.filter { it.state == DownloadState.FAILED },
            cancelled = records.filter { it.state == DownloadState.CANCELLED },
            completed = records.filter { it.state == DownloadState.DONE },
            summary = records.summary()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadsUiState())

    /** One-off messages for the snackbar. */
    val messages: StateFlow<String?> = combine(message, manager.records) { m, _ -> m }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // Downloads that were running when the app was killed would otherwise stay "active" forever.
        viewModelScope.launch { manager.reconcile() }
    }

    fun cancel(record: DownloadRecord) = manager.cancel(record.videoId)
    fun retry(record: DownloadRecord) = manager.redownload(record.videoId)
    fun remove(record: DownloadRecord) = manager.remove(record.videoId)
    fun clearFinished() = manager.clearFinished()
    fun clearMessage() { message.value = null }

    fun cancelAll() = viewModelScope.launch(Dispatchers.Default) {
        val count = manager.cancelAllActive()
        if (count > 0) message.value = "Cancelled $count downloads"
    }

    fun retryAllFailed() = viewModelScope.launch(Dispatchers.Default) {
        val count = manager.retryFailed()
        if (count > 0) message.value = "Retrying $count downloads"
    }

    fun retryAllCancelled() = viewModelScope.launch(Dispatchers.Default) {
        val count = manager.retryCancelled()
        if (count > 0) message.value = "Restarting $count downloads"
    }

    /** Plays a finished download. If the file was deleted outside the app, the entry is dropped instead. */
    fun play(record: DownloadRecord) {
        val uri = record.fileUri
        viewModelScope.launch {
            val exists = uri != null && withContext(Dispatchers.IO) { fileExists(uri) }
            if (!exists) {
                manager.remove(record.videoId)
                message.value = "\"${record.title}\" was deleted from your device"
                return@launch
            }
            services.player.playFile(record)
        }
    }

    private fun fileExists(uri: String): Boolean = runCatching {
        app.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
    }.getOrDefault(false)
}

class LibraryViewModel(private val app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)

    val playlists: StateFlow<List<Playlist>> = services.playlists.playlists
    val favorites: StateFlow<List<YtSong>> = services.favorites.songs
    fun toggleFavorite(song: YtSong): Boolean = services.favorites.toggle(song)

    /** Loading, the songs saved on this phone, or an error. */
    val local: StateFlow<LocalMusicRepository.State> = services.localMusic.state

    val sort = MutableStateFlow(Prefs.sort(app))

    /** Every saved song in the order chosen in the Library. */
    val songs: StateFlow<List<LocalSong>> = combine(local, sort) { state, order ->
        if (state is LocalMusicRepository.State.Ready) LocalSongs.sort(state.songs, order) else emptyList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The newest saved songs first, for Home. */
    val recent: StateFlow<List<LocalSong>> = local.map { state ->
        if (state is LocalMusicRepository.State.Ready) LocalSongs.sort(state.songs, SongSort.ADDED_NEWEST) else emptyList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** All saved songs by title, for the song list on Home. */
    val byTitle: StateFlow<List<LocalSong>> = local.map { state ->
        if (state is LocalMusicRepository.State.Ready) LocalSongs.sort(state.songs, SongSort.TITLE_AZ) else emptyList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val albums: StateFlow<List<LocalAlbum>> = local.map { state ->
        if (state is LocalMusicRepository.State.Ready) LocalSongs.albums(state.songs) else emptyList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val artists: StateFlow<List<LocalArtist>> = local.map { state ->
        if (state is LocalMusicRepository.State.Ready) LocalSongs.artists(state.songs) else emptyList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloads: StateFlow<Map<String, DownloadRecord>> = services.downloads.records
        .map { list -> list.associateBy { it.videoId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val activeDownloads: StateFlow<Int> = services.downloads.records
        .map { list -> list.count { it.isActive } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun setSort(order: SongSort) {
        sort.value = order
        Prefs.setSort(app, order)
    }

    /** Reads the phone's storage again, e.g. after a permission was granted. */
    fun refreshLocal() = services.localMusic.refresh()

    fun createPlaylist(name: String): Playlist = services.playlists.create(name)
    fun rename(id: String, name: String) = services.playlists.rename(id, name)
    fun delete(id: String) = services.playlists.delete(id)
    fun removeFromPlaylist(playlistId: String, videoId: String) = services.playlists.remove(playlistId, videoId)
    fun movePlaylistSong(playlistId: String, from: Int, to: Int) = services.playlists.move(playlistId, from, to)
    fun sortPlaylist(playlistId: String, byArtist: Boolean) = services.playlists.sort(playlistId, byArtist)
    fun sortPlaylistByDuration(playlistId: String) = services.playlists.sortByDuration(playlistId)
    fun removePlaylistDuplicates(playlistId: String) = services.playlists.removeDuplicates(playlistId)

    /** Returns a short sentence for the snackbar. */
    fun addToPlaylist(playlistId: String, song: YtSong): String {
        val playlist = services.playlists.get(playlistId) ?: return "That playlist no longer exists"
        val added = services.playlists.add(playlistId, listOf(song))
        return if (added > 0) "Added to \"${playlist.name}\"" else "Already in \"${playlist.name}\""
    }

    fun addToNewPlaylist(name: String, song: YtSong): String {
        val playlist = services.playlists.create(name)
        services.playlists.add(playlist.id, listOf(song))
        return "Added to \"${playlist.name}\""
    }

    /** Plays songs from YouTube (a playlist you made). Songs that are saved play from their file. */
    fun play(songs: List<YtSong>, index: Int) = services.player.playSongs(songs, index)

    /** Plays saved songs from their files, so it works with no internet. */
    fun playLocal(songs: List<LocalSong>, index: Int) = services.player.playLocal(songs, index)

    fun download(song: YtSong): String = services.downloads.enqueue(song).message(song.title)

    fun downloadAll(songs: List<YtSong>, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.Default) { services.downloads.enqueueAll(songs).message() }
            onMessage(message)
        }
    }
}

/** A saved song as something that can go in a playlist. */
fun LocalSong.toYtSong(): YtSong? = videoId?.let { YtSong(it, title, artist, artwork?.takeIf { a -> a.startsWith("http") }, durationMs) }
