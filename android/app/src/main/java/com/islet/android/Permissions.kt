package com.islet.android

import android.content.ComponentName
import android.content.Context
import android.Manifest
import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

object Permissions {
    fun overlayGranted(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun listenerEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        return flat.split(":").any { ComponentName.unflattenFromString(it)?.packageName == context.packageName }
    }

    /** The permission that lets an app read the music on the phone. It changed in Android 13. */
    val audioPermission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun audioGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED

    /**
     * False when the question was asked and answered "no" with "don't ask again" (or twice): the
     * system won't show the dialog any more, so the only way left is the app's settings page.
     */
    fun canAskAudioAgain(context: Context): Boolean {
        if (!Prefs.askedAudioPermission(context)) return true
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
            ?: return true
        return ActivityCompat.shouldShowRequestPermissionRationale(activity, audioPermission)
    }
}
