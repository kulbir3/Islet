package com.islet.android

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.islet.android.stats.ListeningStats
import com.islet.android.youtube.YoutubeDataSource
import com.islet.android.youtube.YoutubeIds

/**
 * Plays YouTube Music tracks and downloaded files. Its media session shows up like any other
 * player's, so the island picks it up on its own.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    /** The monthly record: what played, for how long, on each day of the month. */
    private val listening by lazy { ListeningStats(this) }
    private val ticker = Handler(Looper.getMainLooper())

    // Every tick adds a few seconds to the song that is playing, while it is playing
    private val countTime = object : Runnable {
        override fun run() {
            val player = session?.player
            if (player == null) return
            if (player.isPlaying) {
                val metadata = player.currentMediaItem?.mediaMetadata
                if (metadata != null) {
                    listening.add(
                        whenMs = System.currentTimeMillis(),
                        title = metadata.title?.toString().orEmpty(),
                        artist = metadata.artist?.toString().orEmpty(),
                        album = metadata.albumTitle?.toString().orEmpty()
                            .takeUnless { it == "YouTube Music" || it == "On this phone" }.orEmpty(),
                        coverUrl = metadata.artworkUri?.toString(),
                        playedMs = TICK_MS
                    )
                }
            }
            ticker.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        // ytmusic:// goes to YoutubeDataSource; files and content:// are handled by DefaultDataSource
        val dataSourceFactory = DefaultDataSource.Factory(this, YoutubeDataSource.Factory(this))
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        // A downloaded file that was deleted or can't be read: stream the song instead
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val item = player.currentMediaItem ?: return
                val uri = item.localConfiguration?.uri ?: return
                if (uri.scheme == YoutubeIds.PLAYBACK_URI_SCHEME || !YoutubeIds.isValidVideoId(item.mediaId)) return
                val streamUri = YoutubeIds.PLAYBACK_URI_SCHEME + "://" + item.mediaId
                player.replaceMediaItem(player.currentMediaItemIndex, item.buildUpon().setUri(streamUri).build())
                player.prepare()
                player.play()
            }
        })
        session = MediaSession.Builder(this, player).build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_stat_islet) })

        ticker.post(countTime)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        ticker.removeCallbacks(countTime)
        listening.flush()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private companion object {
        /** How often playing time is added to the record. */
        const val TICK_MS = 5_000L
    }
}
