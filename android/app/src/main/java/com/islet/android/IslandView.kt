package com.islet.android

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * The island: a black pill that opens into a player card with a spring animation.
 * It is the content of the overlay window, so its size is the size of the window.
 */
class IslandView(context: Context, private val actions: Actions) : FrameLayout(context) {

    interface Actions {
        fun onPrevious()
        fun onNext()
        fun onPlayPause()
        fun onSeek(positionMs: Long)
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density + 0.5f).toInt()

    val compactHeight = dp(36f)
    private val compactWidth = dp(132f)
    private val expandedWidth = min(dp(360f), resources.displayMetrics.widthPixels - dp(24f))
    private val expandedHeight = dp(234f)

    var expanded = false
        private set
    var onExpandedChanged: ((Boolean) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val collapseRunnable = Runnable { collapse() }

    private var durationMs = 0L
    private var seeking = false
    private var lastLyric = ""
    private var theme = IslandTheme.MIDNIGHT
    private var tint = Color.WHITE

    private val island = FrameLayout(context)
    private val shape = GradientDrawable().apply { setColor(Color.BLACK) }

    private val compact = LinearLayout(context)
    private val compactArt = ImageView(context)
    private val bars = BarsView(context)

    private val expandedLayout = LinearLayout(context)
    private val art = ImageView(context)
    private val titleView = TextView(context)
    private val artistView = TextView(context)
    private val lyricView = TextView(context)
    private val timeLeft = TextView(context)
    private val timeRight = TextView(context)
    private val seekBar = SeekBar(context)
    private val playButton = ImageButton(context)

    private val progressAnim = SpringAnimation(FloatValueHolder(0f))
        .setSpring(SpringForce(0f).setStiffness(380f).setDampingRatio(0.72f))

    init {
        // The shell: a black rounded shape that clips everything inside it
        island.background = shape
        island.clipToOutline = true
        island.outlineProvider = ViewOutlineProvider.BACKGROUND
        island.setOnClickListener {
            if (!expanded) {
                expand()
                scheduleCollapse(6000)
            }
        }
        addView(island, LayoutParams(compactWidth, compactHeight, Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        buildCompact()
        buildExpanded()

        progressAnim.setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE)
        progressAnim.addUpdateListener { _, value, _ -> applyProgress(value) }
        applyProgress(0f)
    }

    // region Layout

    private fun buildCompact() {
        compact.orientation = LinearLayout.HORIZONTAL
        compact.gravity = Gravity.CENTER_VERTICAL
        compact.setPadding(dp(8f), 0, dp(12f), 0)

        styleArt(compactArt, dp(6f).toFloat())
        compact.addView(compactArt, LinearLayout.LayoutParams(dp(22f), dp(22f)))
        // The middle stays empty: that is where the camera usually is
        compact.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        compact.addView(bars, LinearLayout.LayoutParams(dp(20f), dp(16f)))

        island.addView(compact, LayoutParams(compactWidth, compactHeight, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
    }

    private fun buildExpanded() {
        expandedLayout.orientation = LinearLayout.VERTICAL
        expandedLayout.setPadding(dp(20f), dp(40f), dp(20f), dp(14f))

        // Cover, title, artist
        val header = LinearLayout(context)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        styleArt(art, dp(12f).toFloat())
        header.addView(art, LinearLayout.LayoutParams(dp(52f), dp(52f)))

        val texts = LinearLayout(context)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(dp(14f), 0, 0, 0)
        styleText(titleView, 16f, Color.WHITE, bold = true)
        styleText(artistView, 13f, Color.argb(170, 255, 255, 255), bold = false)
        texts.addView(titleView, LinearLayout.LayoutParams(MATCH, WRAP))
        texts.addView(artistView, LinearLayout.LayoutParams(MATCH, WRAP))
        header.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        expandedLayout.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))

        // Current lyric line
        styleText(lyricView, 14f, Color.WHITE, bold = true)
        lyricView.gravity = Gravity.CENTER
        lyricView.maxLines = 2
        expandedLayout.addView(lyricView, LinearLayout.LayoutParams(MATCH, dp(40f)).apply { topMargin = dp(8f) })

        // Time and seek bar
        val seekRow = LinearLayout(context)
        seekRow.orientation = LinearLayout.HORIZONTAL
        seekRow.gravity = Gravity.CENTER_VERTICAL
        styleText(timeLeft, 11f, Color.argb(160, 255, 255, 255), bold = false)
        styleText(timeRight, 11f, Color.argb(160, 255, 255, 255), bold = false)
        timeLeft.gravity = Gravity.END
        timeLeft.text = fmt(0)
        timeRight.text = fmt(0)
        seekBar.max = 1000
        seekBar.progressBackgroundTintList = ColorStateList.valueOf(Color.argb(70, 255, 255, 255))
        seekBar.progressTintList = ColorStateList.valueOf(Color.WHITE)
        seekBar.thumbTintList = ColorStateList.valueOf(Color.WHITE)
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) timeLeft.text = fmt(durationMs * progress / 1000)
            }

            override fun onStartTrackingTouch(sb: SeekBar) {
                seeking = true
                scheduleCollapse(8000)
            }

            override fun onStopTrackingTouch(sb: SeekBar) {
                seeking = false
                if (durationMs > 0) actions.onSeek(durationMs * sb.progress / 1000)
            }
        })
        seekRow.addView(timeLeft, LinearLayout.LayoutParams(dp(38f), WRAP))
        seekRow.addView(seekBar, LinearLayout.LayoutParams(0, WRAP, 1f))
        seekRow.addView(timeRight, LinearLayout.LayoutParams(dp(38f), WRAP))
        expandedLayout.addView(seekRow, LinearLayout.LayoutParams(MATCH, dp(28f)).apply { topMargin = dp(4f) })

        // Previous, play/pause, next
        val controls = LinearLayout(context)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER
        val previous = ImageButton(context)
        val next = ImageButton(context)
        styleButton(previous, R.drawable.ic_skip_previous) { actions.onPrevious() }
        styleButton(playButton, R.drawable.ic_play) { actions.onPlayPause() }
        styleButton(next, R.drawable.ic_skip_next) { actions.onNext() }
        controls.addView(previous, LinearLayout.LayoutParams(dp(56f), dp(44f)))
        controls.addView(playButton, LinearLayout.LayoutParams(dp(72f), dp(48f)))
        controls.addView(next, LinearLayout.LayoutParams(dp(56f), dp(44f)))
        expandedLayout.addView(controls, LinearLayout.LayoutParams(MATCH, dp(48f)))

        island.addView(expandedLayout, LayoutParams(expandedWidth, expandedHeight, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
    }

    private fun styleText(v: TextView, sp: Float, color: Int, bold: Boolean) {
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        v.setTextColor(color)
        v.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        v.maxLines = 1
        v.ellipsize = TextUtils.TruncateAt.END
    }

    private fun styleArt(v: ImageView, radiusPx: Float) {
        v.scaleType = ImageView.ScaleType.CENTER_CROP
        v.setBackgroundColor(Color.argb(40, 255, 255, 255))
        v.clipToOutline = true
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
            }
        }
    }

    private fun styleButton(b: ImageButton, res: Int, onClick: () -> Unit) {
        b.setImageResource(res)
        b.setColorFilter(Color.WHITE)
        b.background = null
        b.scaleType = ImageView.ScaleType.CENTER_INSIDE
        b.setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
        b.setOnClickListener {
            onClick()
            scheduleCollapse(6000)
        }
    }

    // endregion

    // region Open and close

    private fun lerp(a: Int, b: Int, t: Float): Int = (a + (b - a) * t).toInt()

    /** p is 0 when closed and 1 when open. The spring can push it a little past both. */
    private fun applyProgress(p: Float) {
        val lp = island.layoutParams
        lp.width = max(lerp(compactWidth, expandedWidth, p), dp(60f))
        lp.height = max(lerp(compactHeight, expandedHeight, p), dp(24f))
        island.layoutParams = lp

        val t = p.coerceIn(0f, 1f)
        shape.cornerRadius = compactHeight / 2f + (dp(30f) - compactHeight / 2f) * t
        island.invalidateOutline()

        // Closed content fades out in the first half, open content fades in during the second
        compact.alpha = (1f - t * 2f).coerceIn(0f, 1f)
        expandedLayout.alpha = (t * 2f - 1f).coerceIn(0f, 1f)
        compact.visibility = if (compact.alpha <= 0f) INVISIBLE else VISIBLE
        expandedLayout.visibility = if (expandedLayout.alpha <= 0f) INVISIBLE else VISIBLE
    }

    fun expand() {
        main.removeCallbacks(collapseRunnable)
        if (expanded) return
        expanded = true
        progressAnim.animateToFinalPosition(1f)
        onExpandedChanged?.invoke(true)
    }

    fun collapse() {
        main.removeCallbacks(collapseRunnable)
        if (!expanded) return
        expanded = false
        progressAnim.animateToFinalPosition(0f)
        onExpandedChanged?.invoke(false)
    }

    /** Opens for a moment, for example when a new song starts. */
    fun popUp(ms: Long = 3500) {
        expand()
        scheduleCollapse(ms)
    }

    private fun scheduleCollapse(ms: Long) {
        main.removeCallbacks(collapseRunnable)
        main.postDelayed(collapseRunnable, ms)
    }

    /** Back to the closed pill straight away, with no animation. */
    fun reset() {
        main.removeCallbacks(collapseRunnable)
        progressAnim.cancel()
        expanded = false
        applyProgress(0f)
        lastLyric = ""
        lyricView.text = ""
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            // A tap somewhere else on the screen
            collapse()
            return true
        }
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && expanded) scheduleCollapse(6000)
        return super.dispatchTouchEvent(ev)
    }

    // endregion

    // region What the controller can set

    fun bind(title: String, artist: String, durationMs: Long) {
        this.durationMs = durationMs
        titleView.text = title
        artistView.text = artist
        timeRight.text = fmt(durationMs)
    }

    fun setArt(bitmap: Bitmap?) {
        art.setImageBitmap(bitmap)
        compactArt.setImageBitmap(bitmap)
    }

    fun setAccent(color: Int) {
        tint = color
        applyTheme()
        lyricView.setTextColor(color)
        seekBar.progressTintList = ColorStateList.valueOf(color)
        seekBar.thumbTintList = ColorStateList.valueOf(color)
        bars.color = color
    }

    fun setTheme(value: IslandTheme) {
        theme = value
        applyTheme()
    }

    /** The same four looks as Islet on the PC. */
    private fun applyTheme() {
        // A cover with no colour yet (white) tints nothing
        val cover = if (tint == Color.WHITE) Color.rgb(140, 140, 150) else tint
        when (theme) {
            IslandTheme.MIDNIGHT -> {
                shape.setColor(Color.BLACK)
                shape.setStroke(0, 0)
            }
            IslandTheme.GRAPHITE -> {
                shape.setColor(Color.rgb(0x1C, 0x1C, 0x1E))
                shape.setStroke(0, 0)
            }
            IslandTheme.ALBUM_TINT -> {
                shape.setColor(ColorUtils.blendARGB(Color.rgb(14, 14, 18), cover, 0.32f))
                shape.setStroke(0, 0)
            }
            IslandTheme.GLASS -> {
                // See-through, lighter at the top, faintly tinted by the cover, with a lit rim
                val top = ColorUtils.blendARGB(Color.rgb(74, 74, 86), cover, 0.18f)
                val bottom = ColorUtils.blendARGB(Color.rgb(22, 22, 30), cover, 0.12f)
                shape.orientation = GradientDrawable.Orientation.TOP_BOTTOM
                shape.colors = intArrayOf(ColorUtils.setAlphaComponent(top, 150), ColorUtils.setAlphaComponent(bottom, 178))
                shape.setStroke(dp(1f), Color.argb(0x50, 255, 255, 255))
            }
        }
        island.invalidate()
    }

    fun setPlaying(playing: Boolean) {
        playButton.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        bars.playing = playing
    }

    fun updateProgress(positionMs: Long, lyric: String) {
        if (!seeking) {
            val permille = if (durationMs > 0) (positionMs * 1000 / durationMs).toInt() else 0
            seekBar.progress = permille.coerceIn(0, 1000)
            timeLeft.text = fmt(positionMs)
        }
        if (lyric != lastLyric) {
            lastLyric = lyric
            lyricView.text = lyric
        }
    }

    // endregion

    private fun fmt(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }
}

/** Four bars that move while music plays. They are animated, not tied to the real audio. */
private class BarsView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()

    var color: Int = Color.WHITE
        set(value) {
            field = value
            paint.color = value
            invalidate()
        }

    var playing: Boolean = false
        set(value) {
            field = value
            loop()
            invalidate()
        }

    private val tick = object : Runnable {
        override fun run() {
            invalidate()
            if (playing) postDelayed(this, 66)
        }
    }

    private fun loop() {
        removeCallbacks(tick)
        if (playing) post(tick)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loop()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val n = 4
        val gap = width * 0.12f
        val barWidth = (width - gap * (n - 1)) / n
        val t = SystemClock.uptimeMillis() / 1000.0
        for (i in 0 until n) {
            val fraction = if (playing) {
                0.3f + 0.7f * abs(sin(t * (2.2 + i * 0.7) + i * 1.3)).toFloat()
            } else {
                0.22f
            }
            val h = height * fraction
            val left = i * (barWidth + gap)
            rect.set(left, (height - h) / 2f, left + barWidth, (height + h) / 2f)
            canvas.drawRoundRect(rect, barWidth / 2f, barWidth / 2f, paint)
        }
    }
}
