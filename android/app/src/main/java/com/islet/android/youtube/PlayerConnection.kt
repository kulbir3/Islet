package com.islet.android.youtube

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.islet.android.PlaybackService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The app's remote control for [PlaybackService]. Connects the first time something is played. */
class PlayerConnection(private val context: Context) {

    data class Now(val title: String, val artist: String, val artworkUrl: String?, val isPlaying: Boolean)

    private val _now = MutableStateFlow<Now?>(null)
    val now: StateFlow<Now?> = _now.asStateFlow()

    private var controller: MediaController? = null
    private var connecting = false
    private val waiting = ArrayList<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh(player)
    }

    /** Plays [songs] as a queue, starting at [index]. Must be called on the main thread. */
    fun playSongs(songs: List<YtSong>, index: Int) {
        if (songs.isEmpty()) return
        val items = songs.map { song ->
            MediaItem.Builder()
                .setMediaId(song.videoId)
                .setUri(YoutubeIds.PLAYBACK_URI_SCHEME + "://" + song.videoId)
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
        withController { c ->
            c.setMediaItems(items, index.coerceIn(0, items.lastIndex), 0L)
            c.prepare()
            c.play()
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

    fun togglePlayPause() = withController { c -> if (c.isPlaying) c.pause() else c.play() }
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
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                artworkUrl = item.mediaMetadata.artworkUri?.toString(),
                isPlaying = player.isPlaying
            )
        }
    }
}
