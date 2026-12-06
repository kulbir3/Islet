package com.islet.android

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** One screen: turn on the two permissions and the on/off switch. */
class MainActivity : Activity() {
    private lateinit var overlayStatus: TextView
    private lateinit var listenerStatus: TextView
    private lateinit var summary: TextView

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(24), dp(56), dp(24), dp(24))

        root.addView(text("Islet", 30f, Color.WHITE, bold = true))
        root.addView(text("A Dynamic Island for your music. It shows at the top of the screen while something plays, and opens when you tap it.", 14f, Color.argb(190, 255, 255, 255)).also { it.setPadding(0, dp(8), 0, dp(24)) })

        // Permission 1
        overlayStatus = text("", 16f, Color.WHITE, bold = true)
        root.addView(overlayStatus)
        root.addView(text("Lets Islet draw on top of other apps.", 13f, Color.argb(150, 255, 255, 255)))
        root.addView(button("Open settings") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })

        // Permission 2
        listenerStatus = text("", 16f, Color.WHITE, bold = true).also { it.setPadding(0, dp(24), 0, 0) }
        root.addView(listenerStatus)
        root.addView(text("Lets Islet see what is playing, in any music app.", 13f, Color.argb(150, 255, 255, 255)))
        root.addView(button("Open settings") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(text("If the switch is greyed out (Android 13 and newer, app installed from a file): open this app's info page, tap the three dots at the top, and choose \"Allow restricted settings\". Then try again.", 12f, Color.argb(130, 255, 255, 255)).also { it.setPadding(0, dp(8), 0, 0) })

        // On/off
        val toggle = Switch(this)
        toggle.text = "Show the island"
        toggle.setTextColor(Color.WHITE)
        toggle.textSize = 16f
        toggle.isChecked = Prefs.enabled(this)
        toggle.setOnCheckedChangeListener { _, checked -> Prefs.setEnabled(this, checked) }
        toggle.setPadding(0, dp(32), 0, 0)
        root.addView(toggle)

        // YouTube Music
        root.addView(text("YouTube Music", 20f, Color.WHITE, bold = true).also { it.setPadding(0, dp(40), 0, 0) })
        root.addView(text("Search songs and playlists, play them here, and download them to Music/Islet.", 13f, Color.argb(150, 255, 255, 255)))
        root.addView(button("Search and play") {
            startActivity(Intent(this, YoutubeActivity::class.java))
        })
        root.addView(button("Downloads") {
            startActivity(Intent(this, YoutubeActivity::class.java).putExtra(YoutubeActivity.EXTRA_DOWNLOADS, true))
        })

        summary = text("", 14f, Color.argb(190, 255, 255, 255)).also { it.setPadding(0, dp(24), 0, 0) }
        root.addView(summary)

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.BLACK)
        scroll.isFillViewport = true
        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        val overlayOk = Settings.canDrawOverlays(this)
        val listenerOk = isListenerEnabled()
        overlayStatus.text = (if (overlayOk) "✓ " else "✗ ") + "Display over other apps"
        listenerStatus.text = (if (listenerOk) "✓ " else "✗ ") + "Notification access"
        summary.text = if (overlayOk && listenerOk) {
            "All set. Play a song in Spotify, YouTube Music or any other player."
        } else {
            "Turn on both permissions above, then play a song."
        }
        // Tell the island to check its permissions again
        Prefs.poke(this)
    }

    private fun isListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return flat.split(":").any { ComponentName.unflattenFromString(it)?.packageName == packageName }
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = value
        v.textSize = size
        v.setTextColor(color)
        if (bold) v.setTypeface(v.typeface, android.graphics.Typeface.BOLD)
        return v
    }

    private fun button(label: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.gravity = Gravity.START
        lp.topMargin = dp(8)
        b.layoutParams = lp
        return b
    }
}
