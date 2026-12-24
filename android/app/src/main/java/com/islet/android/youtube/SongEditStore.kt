package com.islet.android.youtube

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * What the song's details were changed to. These live in Islet and are shown everywhere in it;
 * the audio file's own tags are not rewritten, so other apps keep showing the originals.
 */
data class SongEdit(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val composer: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    /** A cover picked for this song: the path of a saved image file. */
    val cover: String? = null
) {
    val isEmpty: Boolean
        get() = listOf(title, artist, album, albumArtist, genre, composer, cover).all { it.isNullOrBlank() } &&
            trackNumber == null && discNumber == null
}

class SongEditStore(context: Context) {
    private val prefs = context.getSharedPreferences("islet_song_edits", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val coversDirectory = File(context.filesDir, "song_covers")

    private var edits: MutableMap<String, SongEdit> = load()

    fun get(key: String): SongEdit? = edits[key]

    fun snapshot(): Map<String, SongEdit> = edits.toMap()

    /** Saves the edit, or forgets it when nothing is changed any more. */
    fun put(key: String, edit: SongEdit) {
        if (edit.isEmpty) edits.remove(key) else edits[key] = edit
        save()
    }

    fun clear(key: String) {
        edits.remove(key)
        File(coversDirectory, fileName(key)).delete()
        save()
    }

    /** Where this song's chosen cover goes. */
    fun coverFile(key: String): File {
        coversDirectory.mkdirs()
        return File(coversDirectory, fileName(key))
    }

    private fun fileName(key: String) = "${key.hashCode().toUInt()}.jpg"

    private fun save() {
        prefs.edit().putString(KEY, gson.toJson(edits)).apply()
    }

    private fun load(): MutableMap<String, SongEdit> {
        val json = prefs.getString(KEY, null) ?: return mutableMapOf()
        return runCatching {
            gson.fromJson<MutableMap<String, SongEdit>>(json, object : TypeToken<MutableMap<String, SongEdit>>() {}.type)
        }.getOrNull() ?: mutableMapOf()
    }

    private companion object {
        const val KEY = "edits"
    }
}
