package com.islet.android.youtube

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.islet.android.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The app's remote control for [PlaybackService]. Connects the first time something is played. */
class PlayerConnection(private val context: Context) {

    data class Now(
        val videoId: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val artworkUrl: String?,
        val isPlaying: Boolean,
        val shuffle: Boolean,
        val repeatMode: Int
    )

    /** One song in the queue. [id] is the id the player uses, the same as [LocalSong.key]. */
    data class QueueEntry(val id: String, val title: String, val artist: String, val cover: String?, val durationMs: Long)

    private val _now = MutableStateFlow<Now?>(null)
    val now: StateFlow<Now?> = _now.asStateFlow()

    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    private val _queueIndex = MutableStateFlow(0)
    val queueIndex: StateFlow<Int> = _queueIndex.asStateFlow()

    /** When the sleep timer will pause the music (epoch milliseconds), or null when no timer is set. */
    private val _sleepAt = MutableStateFlow<Long?>(null)
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()

    /** True when the music will pause when the current song ends. */
    private val _sleepAtSongEnd = MutableStateFlow(false)
    val sleepAtSongEnd: StateFlow<Boolean> = _sleepAtSongEnd.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sleepJob: Job? = null
    private var controller: MediaController? = null
    private var connecting = false
    private val waiting = ArrayList<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh(player)
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) refreshQueue(player)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (_sleepAtSongEnd.value && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                controller?.pause()
                _sleepAtSongEnd.value = false
            }
        }
    }

    // region What can be played

    /** A song ready to go in the queue, whether it is a file or a YouTube stream. */
    private class Track(
        val id: String,
        val uri: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val cover: Uri?,
        val art: SongArt?
    )

    private fun trackOf(song: LocalSong): Track {
        val artwork = YoutubeServices.get(context).artwork
        val cover = song.artwork?.let { art -> if (art.startsWith("http")) Uri.parse(art) else Uri.fromFile(File(art)) }
            ?: song.songArt?.let { Uri.fromFile(artwork.displayFileFor(it)) }
        return Track(song.key, song.uri, song.title, song.artist, song.album.ifBlank { "YouTube Music" }, song.durationMs, cover, song.songArt)
    }

    private fun trackOf(song: YtSong): Track {
        val services = YoutubeServices.get(context)
        val art = if (song.uri != null && song.mediaId > 0) SongArt(song.mediaId, song.uri, song.modifiedAtMs) else null
        val saved = services.store.get(song.videoId)?.takeIf { it.state == DownloadState.DONE }?.fileUri
        val uri = song.uri ?: saved ?: (YoutubeIds.PLAYBACK_URI_SCHEME + "://" + song.videoId)
        val cover = song.thumbnailUrl?.let { Uri.parse(it) } ?: art?.let { Uri.fromFile(services.artwork.displayFileFor(it)) }
        return Track(song.videoId, uri, song.title, song.artist, song.album ?: "YouTube Music", song.durationMs, cover, art)
    }

    private fun mediaItemOf(track: Track): MediaItem =
        MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.uri))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(track.cover)
                    .setDurationMs(track.durationMs.takeIf { it > 0 })
                    .build()
            )
            .build()

    /** Plays [tracks] as a queue from [index]. Must be called on the main thread. */
    private fun start(tracks: List<Track>, index: Int) {
        if (tracks.isEmpty()) return
        scope.launch {
            val artwork = YoutubeServices.get(context).artwork
            val first = index.coerceIn(0, tracks.lastIndex)
            // The cover of the song that starts first, read now so the notification and the island have it at once
            tracks[first].art?.let { withContext(Dispatchers.IO) { artwork.get(it) } }
            val items = tracks.map { mediaItemOf(it) }
            withController { c ->
                c.setMediaItems(items, first, 0L)
                c.prepare()
                c.play()
            }
            // The covers of the next few songs, in the background
            launch(Dispatchers.IO) {
                for (next in (first + 1)..minOf(first + 3, tracks.lastIndex)) tracks[next].art?.let { artwork.get(it) }
            }
        }
    }

    /** Plays songs from YouTube or from a playlist. A song that is saved on the phone plays from its file. */
    fun playSongs(songs: List<YtSong>, index: Int) = start(songs.map { trackOf(it) }, index)

    /** Plays songs from their files on the phone. Needs no internet. */
    fun playLocal(songs: List<LocalSong>, index: Int) = start(songs.map { trackOf(it) }, index)

    /** Puts a song in the queue: right after the one playing ([next]), or at the end. Starts it if nothing is playing. */
    fun enqueue(song: LocalSong, next: Boolean) = enqueueTrack(trackOf(song), next)

    fun enqueue(song: YtSong, next: Boolean) = enqueueTrack(trackOf(song), next)

    private fun enqueueTrack(track: Track, next: Boolean) = withController { c ->
        val item = mediaItemOf(track)
        if (c.mediaItemCount == 0) {
            c.setMediaItem(item)
            c.prepare()
            c.play()
        } else {
            c.addMediaItem(if (next) c.currentMediaItemIndex + 1 else c.mediaItemCount, item)
        }
    }

    /** Plays a finished download from the file saved on the device. */
    fun playFile(record: DownloadRecord) {
        val fileUri = record.fileUri ?: return
        val track = Track(
            record.videoId, fileUri, record.title, record.artist, "YouTube Music", record.durationMs,
            record.thumbnailUrl?.let { Uri.parse(it) }, null
        )
        withController { c ->
            c.setMediaItem(mediaItemOf(track))
            c.prepare()
            c.play()
        }
    }

    // endregion

    // region The queue

    fun skipTo(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            c.play()
        }
    }

    fun removeFromQueue(index: Int) = withController { c -> if (index in 0 until c.mediaItemCount) c.removeMediaItem(index) }

    fun moveInQueue(from: Int, to: Int) = withController { c ->
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }

    // endregion

    // region Sleep timer

    /** Pauses the music after [minutes]. */
    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        _sleepAt.value = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            withController { it.pause() }
            _sleepAt.value = null
        }
    }

    /** Pauses the music when the song that is playing ends. */
    fun sleepAtEndOfSong() {
        cancelSleepTimer()
        _sleepAtSongEnd.value = true
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepAt.value = null
        _sleepAtSongEnd.value = false
    }

    // endregion

    /** Where playback is now, in milliseconds. 0 when nothing is loaded. */
    fun positionMs(): Long = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L

    /** Length of the current song in milliseconds, or 0 when not known yet. */
    fun durationMs(): Long {
        val d = controller?.duration ?: return 0L
        return if (d == C.TIME_UNSET || d < 0) 0L else d
    }

    fun seekTo(positionMs: Long) = withController { c -> c.seekTo(positionMs.coerceAtLeast(0L)) }

    fun togglePlayPause() = withController { c -> if (c.isPlaying) c.pause() else c.play() }
    fun toggleShuffle() = withController { c -> c.shuffleModeEnabled = !c.shuffleModeEnabled }

    fun cycleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun next() = withController { c -> c.seekToNextMediaItem() }
    fun previous() = withController { c -> c.seekToPreviousMediaItem() }

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let { block(it); return }
        waiting += block
        if (connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            connecting = false
            val ready = try {
                future.get()
            } catch (e: Exception) {
                waiting.clear()
                return@addListener
            }
            controller = ready
            ready.addListener(listener)
            refresh(ready)
            refreshQueue(ready)
            val pending = ArrayList(waiting)
            waiting.clear()
            pending.forEach { it(ready) }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun refresh(player: Player) {
        val item = player.currentMediaItem
        _now.value = if (item == null) {
            null
        } else {
            Now(
                videoId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
                durationMs = item.mediaMetadata.durationMs ?: 0L,
                artworkUrl = item.mediaMetadata.artworkUri?.toString(),
                isPlaying = player.isPlaying,
                shuffle = player.shuffleModeEnabled,
                repeatMode = player.repeatMode
            )
        }
    }

    private fun refreshQueue(player: Player) {
        val count = minOf(player.mediaItemCount, MAX_QUEUE)
        _queue.value = List(count) { index ->
            val item = player.getMediaItemAt(index)
            QueueEntry(
                id = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                cover = item.mediaMetadata.artworkUri?.toString(),
                durationMs = item.mediaMetadata.durationMs ?: 0L
            )
        }
        _queueIndex.value = player.currentMediaItemIndex
    }

    private companion object {
        const val MAX_QUEUE = 5000
    }
}
