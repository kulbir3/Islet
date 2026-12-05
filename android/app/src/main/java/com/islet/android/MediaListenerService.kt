package com.islet.android

import android.service.notification.NotificationListenerService

/**
 * Android starts this on its own once notification access is on. Having it is what lets
 * Islet read the active media sessions (Spotify, YouTube Music, ...), and it also hosts
 * the island window, so there is no extra foreground service or notification.
 */
class MediaListenerService : NotificationListenerService() {
    private var controller: IslandController? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (controller == null) {
            controller = IslandController(this).also { it.start() }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        controller?.stop()
        controller = null
    }

    override fun onDestroy() {
        controller?.stop()
        controller = null
        super.onDestroy()
    }
}
