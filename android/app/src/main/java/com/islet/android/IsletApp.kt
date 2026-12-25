package com.islet.android

import android.app.Application
import android.content.pm.ApplicationInfo
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.islet.android.youtube.SongArt
import com.islet.android.youtube.SongArtFetcher
import com.islet.android.youtube.SongArtKeyer
import com.islet.android.youtube.YoutubeServices
import timber.log.Timber

class IsletApp : Application(), ImageLoaderFactory {
    /** Covers come from the pictures inside the song files, so the image loader needs to know how to read one. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(SongArtKeyer(), SongArt::class.java)
            add(SongArtFetcher.Factory(YoutubeServices.get(this@IsletApp).artwork), SongArt::class.java)
        }
        .crossfade(true)
        .build()

    override fun onCreate() {
        super.onCreate()
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) Timber.plant(Timber.DebugTree())
        YoutubeServices.get(this)
        // Where the Japanese reading dictionary is kept, and fetched once on Wi-Fi
        OnDemandIpadicTokenizer.initialize(this)
        // Reads a few system properties, so do it off the main thread
        Thread { IslandSupport.detect() }.start()
    }
}
