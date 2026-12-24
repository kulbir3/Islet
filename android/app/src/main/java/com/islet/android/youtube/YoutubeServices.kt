package com.islet.android.youtube

import android.content.Context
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
    val favorites = FavoritesStore(app)
    val artwork = SongArtworkStore(app)
    val songEdits = SongEditStore(app)
    val localMusic = LocalMusicRepository(app, store, appScope, repository.httpClient, songEdits)
    val lyrics = LyricsRepository(app)
    val listeningStats = ListeningStats(app)
    val player = PlayerConnection(app)

    companion object {
        @Volatile
        private var instance: YoutubeServices? = null

        fun get(context: Context): YoutubeServices =
            instance ?: synchronized(this) {
                instance ?: YoutubeServices(context.applicationContext).also { instance = it }
            }
    }
}
