package com.islet.android

import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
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
import com.islet.android.youtube.YoutubeDataSource
import com.islet.android.youtube.YoutubeIds

/**
 * Plays YouTube Music tracks and downloaded files. Its media session shows up like any other
 * player's, so the island picks it up on its own.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var audioEffects: AudioEffectsController? = null
    private val effectsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            audioEffects?.apply()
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
        audioEffects = AudioEffectsController(this).also { it.attach(player.audioSessionId) }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(effectsReceiver, android.content.IntentFilter(AudioEffectsController.ACTION_APPLY), Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(effectsReceiver, android.content.IntentFilter(AudioEffectsController.ACTION_APPLY))
        }
        // Reattach if the device/player recreates its audio session.
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                audioEffects?.attach(audioSessionId)
            }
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
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(effectsReceiver) }
        audioEffects?.release()
        audioEffects = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
