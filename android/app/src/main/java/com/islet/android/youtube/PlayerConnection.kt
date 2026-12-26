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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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

    /** One song in the queue. */
    data class QueueEntry(val index: Int, val mediaId: String, val title: String, val artist: String, val artworkUrl: String?)

    private val _now = MutableStateFlow<Now?>(null)
    val now: StateFlow<Now?> = _now.asStateFlow()

    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    /** Everything in the queue, in play order, and where the playing song is in it. */
    val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    private val _queuePosition = MutableStateFlow(0)
    val queuePosition: StateFlow<Int> = _queuePosition.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var connecting = false
    private val waiting = ArrayList<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh(player)
    }

    /**
     * Plays [songs] as a queue, starting at [index]. A song that is already downloaded plays from
     * its file; the others stream. Must be called on the main thread.
     */
    fun playSongs(songs: List<YtSong>, index: Int) {
        if (songs.isEmpty()) return
        val items = songs.map { queueItem(it) }
        prefetchCovers(songs.drop(index.coerceAtLeast(0)).take(4))
        withController { c ->
            c.setMediaItems(items, index.coerceIn(0, items.lastIndex), 0L)
            c.prepare()
            c.play()
        }
    }

    /**
     * Plays saved songs from their files on the phone. Needs no internet, so it works offline.
     * Must be called on the main thread.
     */
    fun playLocal(songs: List<LocalSong>, index: Int) {
        if (songs.isEmpty()) return
        scope.launch {
            val artwork = YoutubeServices.get(context).artwork
            val start = index.coerceIn(0, songs.lastIndex)
            // The cover of the song that starts first, read now so the notification and the island have it at once
            songs[start].songArt?.let { withContext(Dispatchers.IO) { artwork.get(it) } }
            val items = songs.map { song ->
                val cover = song.artwork?.let { art -> if (art.startsWith("http")) Uri.parse(art) else Uri.fromFile(java.io.File(art)) }
                    ?: song.songArt?.let { Uri.fromFile(artwork.jpegFor(it)) }
                MediaItem.Builder()
                    .setMediaId(song.key)
                    .setUri(Uri.parse(song.uri))
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(song.title)
                            .setArtist(song.artist)
                            .setAlbumTitle(song.album.ifBlank { "YouTube Music" })
                            .setArtworkUri(cover)
                            .setDurationMs(song.durationMs.takeIf { it > 0 })
                            .build()
                    )
                    .build()
            }
            withController { c ->
                c.setMediaItems(items, start, 0L)
                c.prepare()
                c.play()
            }
            // The covers of the next few songs, in the background
            launch(Dispatchers.IO) {
                for (next in (start + 1)..minOf(start + 3, songs.lastIndex)) songs[next].songArt?.let { artwork.get(it) }
            }
        }
    }

    /** Plays a finished download from the file saved on the device. */
    fun playFile(record: DownloadRecord) {
        val fileUri = record.fileUri ?: return
        val item = MediaItem.Builder()
            .setMediaId(record.videoId)
            .setUri(Uri.parse(fileUri))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(record.title)
                    .setArtist(record.artist)
                    .setAlbumTitle("YouTube Music")
                    .setArtworkUri(record.thumbnailUrl?.let { Uri.parse(it) })
                    .setDurationMs(record.durationMs.takeIf { it > 0 })
                    .build()
            )
            .build()
        withController { c ->
            c.setMediaItem(item)
            c.prepare()
            c.play()
        }
    }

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

    /** Places a song immediately after the current item in the queue. */
    fun playNext(song: YtSong) = withController { c ->
        val index = if (c.currentMediaItemIndex >= 0) c.currentMediaItemIndex + 1 else 0
        c.addMediaItem(index.coerceAtMost(c.mediaItemCount), queueItem(song))
    }

    /** Adds a song to the end of the current queue. */
    fun addToQueue(song: YtSong) = withController { c -> c.addMediaItem(queueItem(song)) }

    fun playNextLocal(song: LocalSong) = withController { c ->
        val index = if (c.currentMediaItemIndex >= 0) c.currentMediaItemIndex + 1 else 0
        c.addMediaItem(index.coerceAtMost(c.mediaItemCount), localQueueItem(song))
    }

    fun addLocalToQueue(song: LocalSong) = withController { c -> c.addMediaItem(localQueueItem(song)) }

    private fun localQueueItem(song: LocalSong): MediaItem {
        val artwork = song.artwork?.let { if (it.startsWith("http")) Uri.parse(it) else Uri.fromFile(java.io.File(it)) }
        return MediaItem.Builder()
            .setMediaId(song.key)
            .setUri(Uri.parse(song.uri))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album)
                    .setArtworkUri(artwork)
                    .setDurationMs(song.durationMs.takeIf { it > 0 })
                    .build()
            )
            .build()
    }

    private fun queueItem(song: YtSong): MediaItem {
        // A song that is only on this phone plays from its file, like any other local song
        song.localUri?.let { return localQueueItem(song.asLocal(it)) }
        val file = YoutubeServices.get(context).store.get(song.videoId)
            ?.takeIf { it.state == DownloadState.DONE }?.fileUri
        val uri = file ?: (YoutubeIds.PLAYBACK_URI_SCHEME + "://" + song.videoId)
        return MediaItem.Builder()
            .setMediaId(song.videoId)
            .setUri(Uri.parse(uri))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setAlbumTitle("YouTube Music")
                    .setArtworkUri(song.thumbnailUrl?.let { Uri.parse(it) })
                    .setDurationMs(song.durationMs.takeIf { it > 0 })
                    .build()
            )
            .build()
    }

    private fun YtSong.asLocal(uri: String) = LocalSong(
        key = videoId, uri = uri, title = title, artist = artist, album = "", durationMs = durationMs,
        addedAtMs = 0L, videoId = null, artwork = thumbnailUrl, mediaId = mediaId, modifiedAtMs = modifiedAtMs
    )

    /** Reads the pictures inside the next local songs' files, so the lock screen has them when each starts. */
    private fun prefetchCovers(songs: List<YtSong>) {
        val art = songs.mapNotNull { it.songArt }
        if (art.isEmpty()) return
        val store = YoutubeServices.get(context).artwork
        YoutubeServices.get(context).appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            art.forEach { runCatching { store.get(it) } }
        }
    }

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
            val pending = ArrayList(waiting)
            waiting.clear()
            pending.forEach { it(ready) }
        }, ContextCompat.getMainExecutor(context))
    }

    /** Plays the song at this place in the queue. */
    fun skipTo(index: Int) = withController { c -> if (index in 0 until c.mediaItemCount) { c.seekTo(index, 0L); c.play() } }

    fun removeFromQueue(index: Int) = withController { c -> if (index in 0 until c.mediaItemCount) c.removeMediaItem(index) }

    fun moveInQueue(from: Int, to: Int) = withController { c ->
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount && from != to) c.moveMediaItem(from, to)
    }

    private fun refresh(player: Player) {
        val count = player.mediaItemCount
        _queue.value = List(count) { i ->
            val item = player.getMediaItemAt(i)
            QueueEntry(
                index = i,
                mediaId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                artworkUrl = item.mediaMetadata.artworkUri?.toString()
            )
        }
        _queuePosition.value = player.currentMediaItemIndex.coerceAtLeast(0)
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
}
