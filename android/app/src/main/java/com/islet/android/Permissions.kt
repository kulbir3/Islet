package com.islet.android

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

object Permissions {
    fun overlayGranted(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun listenerEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        return flat.split(":").any { ComponentName.unflattenFromString(it)?.packageName == context.packageName }
    }
}
