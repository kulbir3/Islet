package com.islet.android

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.WindowManager
import com.islet.android.youtube.LyricsRepository
import com.islet.android.youtube.YoutubeServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * Watches the active media sessions and shows the island in an overlay window at the top
 * of the screen while something is playing.
 */
class IslandController(private val context: Context) {

    private data class TrackInfo(val title: String, val artist: String, val album: String, val durationMs: Long) {
        val key: String get() = "$artist|$title|$album"
    }

    private enum class LyricsStatus { IDLE, LOADING, FOUND, MISSING }

    private val tag = "Islet"
    private val main = Handler(Looper.getMainLooper())
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lyricsJob: Job? = null
    private var lyricOffsetMs = 0L
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val sessionManager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listenerComponent = ComponentName(context, MediaListenerService::class.java)

    // What the buttons in the island do
    private val actions: IslandView.Actions = object : IslandView.Actions {
        override fun onPrevious() {
            chosen?.transportControls?.skipToPrevious()
        }

        override fun onNext() {
            chosen?.transportControls?.skipToNext()
        }

        override fun onPlayPause() {
            val c = chosen ?: return
            // Update right away, the player confirms a moment later
            basePos = positionMs()
            baseTime = SystemClock.elapsedRealtime()
            if (playing) c.transportControls.pause() else c.transportControls.play()
            playing = !playing
            view.setPlaying(playing)
        }

        override fun onSeek(positionMs: Long) {
            chosen?.transportControls?.seekTo(positionMs)
            basePos = positionMs
            baseTime = SystemClock.elapsedRealtime()
        }
    }

    private val view: IslandView = IslandView(ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault), actions)
    private var attached = false

    // Media state
    private val watched = ArrayList<MediaController>()
    private var chosen: MediaController? = null
    private var track: TrackInfo? = null
    private var playing = false
    private var basePos = 0L
    private var baseTime = 0L
    private var speed = 1f

    private var art: Bitmap? = null
    private var lyrics: List<LyricLine> = emptyList()
    private var lyricsStatus = LyricsStatus.IDLE
    private var artFallback: Runnable? = null

    private val callback: MediaController.Callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = reselect()
        override fun onMetadataChanged(metadata: MediaMetadata?) = reselect()
        override fun onSessionDestroyed() = reselect()
    }

    private val sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        onSessions(controllers ?: emptyList())
    }

    private val prefListener: SharedPreferences.OnSharedPreferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == Prefs.KEY_THEME) view.setTheme(Prefs.theme(context)) else pull()
        }

    private val tickRunnable: Runnable = object : Runnable {
        override fun run() {
            if (attached && view.expanded) {
                pushProgress()
                main.postDelayed(this, 250)
            }
        }
    }

    // region Start and stop

    fun start() {
        view.onExpandedChanged = { open ->
            main.removeCallbacks(tickRunnable)
            if (open) main.post(tickRunnable)
        }
        view.setTheme(Prefs.theme(context))
        Prefs.of(context).registerOnSharedPreferenceChangeListener(prefListener)
        try {
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, main)
        } catch (e: SecurityException) {
            Log.w(tag, "No notification access yet", e)
        }
        reselect()
    }

    fun stop() {
        Prefs.of(context).unregisterOnSharedPreferenceChangeListener(prefListener)
        try {
            sessionManager.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (e: Exception) {
            Log.w(tag, "Could not remove sessions listener", e)
        }
        for (c in watched) {
            try {
                c.unregisterCallback(callback)
            } catch (e: Exception) {
                // already gone
            }
        }
        watched.clear()
        chosen = null
        main.removeCallbacks(tickRunnable)
        artFallback?.let { main.removeCallbacks(it) }
        detach()
        lyricsJob?.cancel()
        scope.cancel()
        io.shutdownNow()
    }

    // endregion

    // region Media sessions

    private fun reselect(): Unit {
        val list = try {
            sessionManager.getActiveSessions(listenerComponent)
        } catch (e: SecurityException) {
            emptyList()
        }
        onSessions(list)
    }

    private fun onSessions(list: List<MediaController>) {
        // Listen to every session, so we notice when a different app starts playing
        for (c in list) {
            if (watched.none { it.sessionToken == c.sessionToken }) {
                c.registerCallback(callback, main)
                watched.add(c)
            }
        }
        val iterator = watched.iterator()
        while (iterator.hasNext()) {
            val w = iterator.next()
            if (list.none { it.sessionToken == w.sessionToken }) {
                try {
                    w.unregisterCallback(callback)
                } catch (e: Exception) {
                    // already gone
                }
                iterator.remove()
            }
        }

        chosen = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull { it.metadata != null }
        pull()
    }

    /** Reads the chosen session and updates the island. */
    private fun pull(): Unit {
        val c = chosen
        val md = c?.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        if (c == null || md == null || title.isNullOrBlank() || !IslandSupport.shouldShow(context)) {
            clear()
            return
        }

        val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val album = md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val duration = max(md.getLong(MediaMetadata.METADATA_KEY_DURATION), 0L)

        val ps = c.playbackState
        playing = ps?.state == PlaybackState.STATE_PLAYING
        basePos = max(ps?.position ?: 0L, 0L)
        baseTime = ps?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
        speed = ps?.playbackSpeed ?: 1f

        val info = TrackInfo(title, artist, album, duration)
        val changed = info.key != track?.key
        track = info
        if (changed) onNewTrack(info)

        val bitmap = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (bitmap != null && bitmap !== art) setArt(bitmap)

        view.bind(info.title, info.artist, info.durationMs)
        view.setPlaying(playing)

        val wasAttached = attached
        if (!ensureAttached()) return
        if ((changed || !wasAttached) && playing) view.popUp()
        if (view.expanded) pushProgress()
    }

    private fun clear() {
        track = null
        playing = false
        art = null
        lyrics = emptyList()
        lyricsStatus = LyricsStatus.IDLE
        view.setArt(null)
        detach()
    }

    private fun onNewTrack(info: TrackInfo) {
        art = null
        view.setArt(null)
        view.setAccent(Color.WHITE)
        lyrics = emptyList()
        lyricsStatus = LyricsStatus.LOADING

        // Lyrics: from the copy saved on the phone if there is one, otherwise searched and then saved
        lyricsJob?.cancel()
        val repository = YoutubeServices.get(context).lyrics
        val lyricKey = LyricsRepository.keyFor(info.artist, info.title)
        lyricOffsetMs = repository.offset(lyricKey)
        lyricsJob = scope.launch {
            val result = repository.load(lyricKey, info.artist, info.title, info.album, info.durationMs)
            if (track?.key == info.key) {
                lyrics = result.synced
                lyricsStatus = if (result.synced.isEmpty()) LyricsStatus.MISSING else LyricsStatus.FOUND
            }
        }

        // If the player gives no cover within a moment, look one up
        artFallback?.let { main.removeCallbacks(it) }
        val fallback = Runnable {
            if (track?.key != info.key || art != null) return@Runnable
            io.execute {
                val bmp = Net.artwork(info.artist, info.title)
                main.post {
                    if (bmp != null && track?.key == info.key && art == null) setArt(bmp)
                }
            }
        }
        artFallback = fallback
        main.postDelayed(fallback, 1500)
    }

    private fun setArt(bitmap: Bitmap) {
        art = bitmap
        view.setArt(bitmap)
        view.setAccent(accentOf(bitmap))
    }

    /** The cover's average colour, brightened so it reads well on black. */
    private fun accentOf(bitmap: Bitmap): Int {
        return try {
            val pixel = Bitmap.createScaledBitmap(bitmap, 1, 1, true).getPixel(0, 0)
            val hsv = FloatArray(3)
            Color.colorToHSV(pixel, hsv)
            hsv[1] = max(hsv[1], 0.35f)
            hsv[2] = max(hsv[2], 0.8f)
            Color.HSVToColor(hsv)
        } catch (e: Exception) {
            Color.WHITE
        }
    }

    // endregion

    // region Position and lyrics

    private fun positionMs(): Long {
        var p = basePos
        if (playing) p += ((SystemClock.elapsedRealtime() - baseTime) * speed).toLong()
        val d = track?.durationMs ?: 0L
        if (d > 0) p = min(p, d)
        return max(p, 0L)
    }

    private fun lyricText(positionMs: Long): String = when (lyricsStatus) {
        LyricsStatus.IDLE -> ""
        LyricsStatus.LOADING -> "…"
        LyricsStatus.MISSING -> "No synced lyrics"
        LyricsStatus.FOUND -> {
            // Look a little ahead so the line shows up on the beat
            val i = LyricsService.indexAt(lyrics, positionMs + 150 + lyricOffsetMs)
            val text = if (i >= 0) lyrics[i].text else ""
            text.ifEmpty { "♪" }
        }
    }

    private fun pushProgress() {
        val pos = positionMs()
        view.updateProgress(pos, lyricText(pos))
    }

    // endregion

    // region The overlay window

    private fun ensureAttached(): Boolean {
        if (attached) return true
        if (!IslandSupport.shouldShow(context) || !Settings.canDrawOverlays(context)) return false

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.y = topOffset()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        params.packageName = context.packageName

        return try {
            windowManager.addView(view, params)
            attached = true
            true
        } catch (e: Exception) {
            Log.w(tag, "Could not show the island", e)
            false
        }
    }

    private fun detach() {
        if (!attached) return
        main.removeCallbacks(tickRunnable)
        view.reset()
        try {
            windowManager.removeViewImmediate(view)
        } catch (e: Exception) {
            Log.w(tag, "Could not remove the island", e)
        }
        attached = false
    }

    /** Centres the pill vertically in the status bar, where the camera usually is. */
    private fun topOffset(): Int {
        val res = context.resources
        val id = res.getIdentifier("status_bar_height", "dimen", "android")
        val statusBar = if (id > 0) res.getDimensionPixelSize(id) else (24 * res.displayMetrics.density).toInt()
        val minimum = (4 * res.displayMetrics.density).toInt()
        return max(minimum, (statusBar - view.compactHeight) / 2)
    }

    // endregion
}
