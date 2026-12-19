package com.islet.android

import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.util.Log

/**
 * Android's system audio effects attached to the Media3 player audio session.
 * Preferences are shared with SettingsScreen and survive process restarts.
 */
/** Audio effects are attached to the active Media3 audio session. */
class AudioEffectsController(private val context: Context) {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var attachedSession = 0

    fun attach(sessionId: Int) {
        if (sessionId == 0 || attachedSession == sessionId) {
            apply()
            return
        }
        release()
        try {
            equalizer = Equalizer(0, sessionId)
            bassBoost = runCatching { BassBoost(0, sessionId) }.getOrNull()
            virtualizer = runCatching { Virtualizer(0, sessionId) }.getOrNull()
            attachedSession = sessionId
            apply()
        } catch (error: Exception) {
            Log.w("IsletAudioEffects", "Audio effects are not supported on this device", error)
            release()
        }
    }

    fun apply() {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("equalizer_enabled", false)
        val levels = prefs.getString("band_levels", "0,0,0,0,0")
            .orEmpty().split(',').mapNotNull { it.toIntOrNull() }
        runCatching {
            equalizer?.let { eq ->
                val range = eq.bandLevelRange
                val count = eq.numberOfBands.toInt()
                for (band in 0 until count) {
                    val normalizedIndex = if (count <= 1) 0 else band * 4 / (count - 1)
                    val level = (levels.getOrNull(normalizedIndex) ?: 0).coerceIn(-15, 15)
                    val millibels = (level * 100).coerceIn(range[0].toInt(), range[1].toInt())
                    eq.setBandLevel(band.toShort(), millibels.toShort())
                }
                eq.enabled = enabled
            }
            bassBoost?.let {
                if (it.strengthSupported) it.setStrength(prefs.getInt("bass_strength", 0).coerceIn(0, 1000).toShort())
                it.enabled = prefs.getBoolean("bass_enabled", false)
            }
            virtualizer?.let {
                if (it.strengthSupported) it.setStrength(prefs.getInt("virtualizer_strength", 0).coerceIn(0, 1000).toShort())
                it.enabled = prefs.getBoolean("virtualizer_enabled", false)
            }
        }.onFailure { Log.w("IsletAudioEffects", "Could not apply audio effect settings", it) }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        attachedSession = 0
    }

    companion object {
        const val PREFS = "islet_audio_effects"
        const val ACTION_APPLY = "com.islet.android.APPLY_AUDIO_EFFECTS"

        fun notifyService(context: Context) {
            context.sendBroadcast(Intent(ACTION_APPLY).setPackage(context.packageName))
        }
    }
}
