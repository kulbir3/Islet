package com.islet.android.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.islet.android.Prefs
import com.islet.android.local.DeviceMusic
import com.islet.android.local.LocalSong
import com.islet.android.youtube.DownloadRecord
import com.islet.android.youtube.DownloadState
import com.islet.android.youtube.DownloadSummary
import com.islet.android.youtube.Playlist
import com.islet.android.youtube.YoutubeIds
import com.islet.android.youtube.YoutubeServices
import com.islet.android.youtube.YtSearchResults
import com.islet.android.youtube.YtSong
import com.islet.android.youtube.summary
import com.islet.android.youtube.toSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SearchUi {
    data object Idle : SearchUi
    data object Loading : SearchUi
    data class Error(val message: String) : SearchUi
    data class Results(val results: YtSearchResults) : SearchUi
}

class SearchViewModel(app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)

    var query by mutableStateOf("")
        private set
    var ui by mutableStateOf<SearchUi>(SearchUi.Idle)
        private set

    /** Set when the box holds a playlist link, so the screen can open that playlist instead. */
    var playlistLink by mutableStateOf<String?>(null)
        private set

    private var job: Job? = null

    /** Download state per track, so every row can show its own button. */
    val downloads: StateFlow<Map<String, DownloadRecord>> = services.downloads.records
        .map { list -> list.associateBy { it.videoId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun onQueryChange(value: String) {
        query = value
        job?.cancel()
        playlistLink = null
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

    fun consumePlaylistLink() {
        playlistLink = null
    }

    private suspend fun load(text: String) {
        // A pasted playlist link is not a search: it opens its own page
        val playlistId = YoutubeIds.playlistIdFromQuery(text)
        if (playlistId != null) {
            ui = SearchUi.Idle
            playlistLink = playlistId
            return
        }
        ui = SearchUi.Loading
        ui = services.repository.searchAll(text).fold(
            onSuccess = { SearchUi.Results(it) },
            onFailure = { SearchUi.Error(it.message ?: "Search failed") }
        )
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

    /** Songs saved on the phone, downloaded here or by another app, newest first, one per song. */
    val downloadedSongs: StateFlow<List<DownloadRecord>> =
        combine(services.downloads.records, services.deviceMusic.songs) { records, local ->
            mergeSongs(records, local)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

/** The newest month with listening in it, for the recap card on Home. */
data class HomeRecap(
    val month: String,
    val totalSeconds: Long,
    val topArtist: String?,
    val coverUrl: String?,
    /** True until that month's recap has been opened once. */
    val isNew: Boolean
)

/** What Home shows: the downloaded songs, the albums and artists they add up to, and the recap. */
data class HomeUi(
    val loading: Boolean = true,
    val songs: List<DownloadRecord> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
    val artists: List<ArtistGroup> = emptyList(),
    val recap: HomeRecap? = null,
    val active: Int = 0
)

/**
 * A song found on the phone, shown the same way as a download: it is finished, it has a file to
 * play, and it keeps the app's own sorting and playlist code working without a second list type.
 */
fun LocalSong.toRecord(): DownloadRecord = DownloadRecord(
    videoId = playerId,
    title = title,
    artist = artist,
    thumbnailUrl = artworkUri,
    durationMs = durationMs,
    state = DownloadState.DONE,
    fileUri = uri,
    updatedAt = addedAtMs
)

/** [text] without case or punctuation, so the same song matches itself across apps. */
private fun matchText(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

/** What makes two entries the same song: its name, its artist, and its length to the nearest 2s. */
private fun matchKey(title: String, artist: String, durationMs: Long): String =
    matchText(title) + "|" + matchText(artist) + "|" + (durationMs / 2000)

/**
 * The songs saved in the app plus the ones already on the phone. Songs Islet downloaded land in
 * Music/Islet, so they are in both lists; each one is kept once, with the app's own cover.
 */
fun mergeSongs(records: List<DownloadRecord>, local: List<LocalSong>): List<DownloadRecord> {
    val downloaded = records.downloadedSongs()
    // The exact file, when the app saved this song itself
    val savedFiles = downloaded.mapNotNullTo(HashSet()) { it.fileUri }
    val seen = downloaded.mapTo(HashSet()) { matchKey(it.title, it.artist, it.durationMs) }
    val fromPhone = ArrayList<LocalSong>()
    for (song in local) {
        if (song.uri in savedFiles) continue
        if (seen.add(matchKey(song.title, song.artist, song.durationMs))) fromPhone += song
    }
    if (fromPhone.isEmpty()) return downloaded
    return (downloaded + fromPhone.map { it.toRecord() }).sortedByDescending { it.updatedAt }
}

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

/** Home's songs come from the downloads and the phone's own library, so they play offline. */
class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val services = YoutubeServices.get(app)
    private val context = app.applicationContext

    // The monthly recap: read once, when Home first opens
    private val recap: StateFlow<HomeRecap?> = flow {
        emit(withContext(Dispatchers.IO) { buildRecap() })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val state: StateFlow<HomeUi> =
        combine(services.downloads.records, services.deviceMusic.songs, recap) { records, local, recap ->
            val songs = mergeSongs(records, local)
            HomeUi(
                loading = false,
                songs = songs,
                albums = songs.albumsOf(),
                artists = songs.artistsOf(),
                recap = recap,
                active = records.count { it.isActive }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUi())

    /** The newest month with enough listening to look back on, or null when there is none yet. */
    private fun buildRecap(): HomeRecap? {
        val stats = services.listening
        val month = stats.months().firstOrNull { stats.period(it).hasSomething } ?: return null
        val period = stats.period(month)
        return HomeRecap(
            month = month,
            totalSeconds = period.totalSeconds,
            topArtist = period.artists.firstOrNull()?.name ?: period.topSong?.artist,
            coverUrl = period.topSong?.coverUrl,
            isNew = Prefs.recapMonth(context) != month
        )
    }

    fun play(songs: List<DownloadRecord>, index: Int) =
        services.player.playSongs(songs.map { it.toSong() }, index)

    fun shuffle(songs: List<DownloadRecord>) =
        services.player.playSongs(songs.shuffled().map { it.toSong() }, 0)
}
