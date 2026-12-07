package com.islet.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.islet.android.ui.IsletApp
import com.islet.android.ui.IsletTheme

/** The whole app: Home (the island and its set-up), YouTube Music, and Library. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            IsletTheme { IsletApp() }
        }
    }
}
