package com.islet.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.islet.android.ui.IsletTheme
import com.islet.android.ui.YoutubeApp

/** The YouTube Music search and the Downloads page. */
class YoutubeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startOnDownloads = intent.getBooleanExtra(EXTRA_DOWNLOADS, false)
        setContent {
            IsletTheme { YoutubeApp(startOnDownloads) }
        }
    }

    companion object {
        const val EXTRA_DOWNLOADS = "downloads"
    }
}
