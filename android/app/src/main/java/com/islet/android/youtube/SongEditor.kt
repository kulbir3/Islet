package com.islet.android.youtube

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/**
 * Changes a song's title, artist and album in the phone's music storage, so every music app sees the new
 * names. The audio file itself is not rewritten.
 */
object SongEditor {
    /** Throws [SecurityException] when the phone wants the person's permission first (see [writeRequest]). */
    fun update(context: Context, uri: String, title: String, artist: String, album: String) {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.ARTIST, artist)
            put(MediaStore.Audio.Media.ALBUM, album)
        }
        context.contentResolver.update(Uri.parse(uri), values, null, null)
    }

    /** The system's "allow this app to change this file?" question. Null before Android 11, where there is none. */
    fun writeRequest(context: Context, uri: String): IntentSender? =
        if (Build.VERSION.SDK_INT >= 30) {
            MediaStore.createWriteRequest(context.contentResolver, listOf(Uri.parse(uri))).intentSender
        } else {
            null
        }

    /** The system's "delete this file?" question. Null before Android 11. */
    fun deleteRequest(context: Context, uri: String): IntentSender? =
        if (Build.VERSION.SDK_INT >= 30) {
            MediaStore.createDeleteRequest(context.contentResolver, listOf(Uri.parse(uri))).intentSender
        } else {
            null
        }

    /** Deletes a file where no question is needed or possible (Android 10). Returns false when it didn't work. */
    fun deleteDirectly(context: Context, uri: String): Boolean =
        runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) > 0 }.getOrDefault(false)
}
