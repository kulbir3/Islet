package com.islet.android.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.islet.android.youtube.DownloadRecord
import com.islet.android.youtube.DownloadState
import com.islet.android.youtube.DownloadSummary
import com.islet.android.youtube.Playlist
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

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)

    val playlists: StateFlow<List<Playlist>> = services.playlists.playlists

    /** Songs saved on the device, newest first, one entry per song. */
    val downloadedSongs: StateFlow<List<DownloadRecord>> = services.downloads.records
        .map { it.downloadedSongs() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloads: StateFlow<Map<String, DownloadRecord>> = services.downloads.records
        .map { list -> list.associateBy { it.videoId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val activeDownloads: StateFlow<Int> = services.downloads.records
        .map { list -> list.count { it.isActive } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun createPlaylist(name: String): Playlist = services.playlists.create(name)
    fun rename(id: String, name: String) = services.playlists.rename(id, name)
    fun delete(id: String) = services.playlists.delete(id)
    fun removeFromPlaylist(playlistId: String, videoId: String) = services.playlists.remove(playlistId, videoId)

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

    fun play(songs: List<YtSong>, index: Int) = services.player.playSongs(songs, index)

    fun playDownloaded(records: List<DownloadRecord>, index: Int) =
        services.player.playSongs(records.map { it.toSong() }, index)

    fun download(song: YtSong): String = services.downloads.enqueue(song).message(song.title)

    fun downloadAll(songs: List<YtSong>, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.Default) { services.downloads.enqueueAll(songs).message() }
            onMessage(message)
        }
    }
}

/** One album on Home: the songs by one artist that are saved on the phone. */
data class AlbumGroup(val name: String, val artist: String, val songs: List<DownloadRecord>) {
    val coverUrl: String? get() = songs.firstOrNull()?.thumbnailUrl
}

/** One artist on Home, with everything of theirs that is saved on the phone. */
data class ArtistGroup(val name: String, val songs: List<DownloadRecord>) {
    val coverUrl: String? get() = songs.firstOrNull()?.thumbnailUrl
}

/** What Home shows: the downloaded songs, and the albums and artists they add up to. */
data class HomeUi(
    val loading: Boolean = true,
    val songs: List<DownloadRecord> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
    val artists: List<ArtistGroup> = emptyList(),
    val active: Int = 0
)

/** Only finished downloads, newest first, and never the same song twice. */
fun List<DownloadRecord>.downloadedSongs(): List<DownloadRecord> =
    filter { it.state == DownloadState.DONE }
        .distinctBy { it.videoId }
        .sortedByDescending { it.updatedAt }

fun List<DownloadRecord>.albumsOf(): List<AlbumGroup> =
    downloadedSongs()
        .groupBy { it.artist.ifBlank { "Unknown artist" } }
        .map { (artist, songs) -> AlbumGroup(name = artist, artist = artist, songs = songs) }
        .sortedByDescending { it.songs.size }

fun List<DownloadRecord>.artistsOf(): List<ArtistGroup> =
    downloadedSongs()
        .groupBy { it.artist.ifBlank { "Unknown artist" } }
        .map { (artist, songs) -> ArtistGroup(name = artist, songs = songs) }
        .sortedByDescending { it.songs.size }

/** Home's songs come from the downloads on this phone, so they play with no connection. */
class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)

    val state: StateFlow<HomeUi> = services.downloads.records
        .map { records ->
            HomeUi(
                loading = false,
                songs = records.downloadedSongs(),
                albums = records.albumsOf(),
                artists = records.artistsOf(),
                active = records.count { it.isActive }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUi())

    fun play(songs: List<DownloadRecord>, index: Int) =
        services.player.playSongs(songs.map { it.toSong() }, index)

    fun shuffle(songs: List<DownloadRecord>) =
        services.player.playSongs(songs.shuffled().map { it.toSong() }, 0)
}
