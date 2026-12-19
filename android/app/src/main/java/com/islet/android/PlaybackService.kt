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
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.islet.android.youtube.YoutubeDataSource
import com.islet.android.youtube.YoutubeIds

/**
 * Plays YouTube Music tracks and downloaded files. Its media session shows up like any other
 * player's, so the island picks it up on its own.
 */
/** Islet playback engine with audio effects, loudness normalization and transition controls. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var audioEffects: AudioEffectsController? = null
    private var replayGainMultiplier = 1f
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val effectsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            audioEffects?.apply()
            val prefs = getSharedPreferences("islet_playback", MODE_PRIVATE)
            val player = session?.player
            player?.setPlaybackSpeed(prefs.getFloat("playback_speed", 1f).coerceIn(0.5f, 2f))
            val uri = player?.currentMediaItem?.localConfiguration?.uri
            if (player != null) {
                serviceScope.launch {
                    val multiplier = if (uri != null) {
                        withContext(Dispatchers.IO) {
                            com.islet.android.youtube.ReplayGainManager.volumeMultiplier(this@PlaybackService, uri)
                        }
                    } else 1f
                    if (player.currentMediaItem?.localConfiguration?.uri == uri) {
                        replayGainMultiplier = multiplier
                        if (!prefs.getBoolean("fade_enabled", false)) player.volume = multiplier
                    }
                }
            }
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
        player.setPlaybackParameters(androidx.media3.common.PlaybackParameters(getSharedPreferences("islet_playback", MODE_PRIVATE).getFloat("playback_speed", 1f).coerceIn(0.5f, 2f)))
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(effectsReceiver, android.content.IntentFilter(AudioEffectsController.ACTION_APPLY), Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(effectsReceiver, android.content.IntentFilter(AudioEffectsController.ACTION_APPLY))
        }
        var fadeInStartedAt = 0L
        // Fade the current item out and the next item in. This is a smooth single-player
        // transition; it does not mix two tracks at the same time.
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                val prefs = getSharedPreferences("islet_playback", MODE_PRIVATE)
                val uri = mediaItem?.localConfiguration?.uri
                serviceScope.launch {
                    val multiplier = if (uri != null) {
                        withContext(Dispatchers.IO) {
                            com.islet.android.youtube.ReplayGainManager.volumeMultiplier(this@PlaybackService, uri)
                        }
                    } else 1f
                    if (player.currentMediaItem?.mediaId == mediaItem?.mediaId) {
                        replayGainMultiplier = multiplier
                    }
                }
                if (prefs.getBoolean("fade_enabled", false)) {
                    player.volume = 0f
                    fadeInStartedAt = SystemClock.elapsedRealtime()
                } else {
                    fadeInStartedAt = 0L
                    player.volume = replayGainMultiplier
                }
            }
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
        serviceScope.launch {
            while (isActive) {
                val prefs = getSharedPreferences("islet_playback", MODE_PRIVATE)
                val sleepEndAt = prefs.getLong("sleep_timer_end_at", 0L)
                if (sleepEndAt > 0L && System.currentTimeMillis() >= sleepEndAt) {
                    player.pause()
                    prefs.edit().remove("sleep_timer_end_at").apply()
                }
                val enabled = prefs.getBoolean("fade_enabled", false)
                val fadeMs = prefs.getInt("fade_duration_ms", 2500).toLong().coerceIn(250L, 8000L)
                if (!enabled) {
                    player.volume = replayGainMultiplier
                    fadeInStartedAt = 0L
                } else if (player.isPlaying) {
                    val now = SystemClock.elapsedRealtime()
                    val fadeInElapsed = if (fadeInStartedAt == 0L) fadeMs else now - fadeInStartedAt
                    val duration = player.duration
                    val remaining = if (duration > 0 && duration != C.TIME_UNSET) duration - player.currentPosition else Long.MAX_VALUE
                    val fadeFactor = when {
                        fadeInStartedAt != 0L && fadeInElapsed < fadeMs -> (fadeInElapsed.toFloat() / fadeMs).coerceIn(0f, 1f)
                        remaining in 0..fadeMs -> (remaining.toFloat() / fadeMs).coerceIn(0f, 1f)
                        else -> 1f
                    }
                    player.volume = replayGainMultiplier * fadeFactor
                    if (fadeInStartedAt != 0L && fadeInElapsed >= fadeMs) fadeInStartedAt = 0L
                }
                delay(80)
            }
        }
        session = MediaSession.Builder(this, player).build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_stat_islet) })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        serviceScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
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
