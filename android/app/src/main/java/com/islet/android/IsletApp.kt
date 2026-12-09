package com.islet.android

import android.app.Application
import android.content.pm.ApplicationInfo
import com.islet.android.youtube.YoutubeServices
import timber.log.Timber

class IsletApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) Timber.plant(Timber.DebugTree())
        YoutubeServices.get(this)
        // Reads a few system properties, so do it off the main thread
        Thread { IslandSupport.detect() }.start()
    }
}
