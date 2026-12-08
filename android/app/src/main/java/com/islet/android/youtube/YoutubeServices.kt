package com.islet.android.youtube

import android.content.Context
import com.islet.android.local.DeviceMusicRepository
import com.islet.android.stats.ListeningStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The YouTube parts of the app in one place, created once. Stands in for dependency injection. */
class YoutubeServices private constructor(app: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repository = YoutubeRepository(appScope)
    val store = YoutubeDownloadStore(app)
    val downloads = YoutubeDownloadManager(app, store)
    val playlists = PlaylistStore(app)
    val lyrics = LyricsRepository(app)
    val player = PlayerConnection(app)

    /** The monthly record of what was played, for the recap. */
    val listening = ListeningStats(app)

    /** The songs already on the phone, found through MediaStore. */
    val deviceMusic = DeviceMusicRepository(app, appScope)

    companion object {
        @Volatile
        private var instance: YoutubeServices? = null

        fun get(context: Context): YoutubeServices =
            instance ?: synchronized(this) {
                instance ?: YoutubeServices(context.applicationContext).also { instance = it }
            }
    }
}
