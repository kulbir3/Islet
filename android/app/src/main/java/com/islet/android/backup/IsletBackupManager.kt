package com.islet.android.backup

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Portable Islet backup. The format is versioned and contains only app-owned preferences/data;
 * Android permissions and downloaded media files are deliberately not copied.
 */
object IsletBackupManager {
    private const val FORMAT = "islet-android-backup"
    private const val VERSION = 1
    private val stores = listOf("islet", "islet_playlists", "islet_favorites", "islet_listening_stats")

    fun export(context: Context, uri: Uri): Result<Int> = runCatching {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("createdAt", System.currentTimeMillis())
        val data = JSONObject()
        stores.forEach { name ->
            val values = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                when (value) {
                    is String -> values.put(key, JSONObject().put("type", "string").put("value", value))
                    is Boolean -> values.put(key, JSONObject().put("type", "boolean").put("value", value))
                    is Int -> values.put(key, JSONObject().put("type", "int").put("value", value))
                    is Long -> values.put(key, JSONObject().put("type", "long").put("value", value))
                    is Float -> values.put(key, JSONObject().put("type", "float").put("value", value.toDouble()))
                }
            }
            data.put(name, values)
        }
        root.put("data", data)
        val output = requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "Could not open backup destination" }
        output.bufferedWriter(Charsets.UTF_8).use { it.write(root.toString(2)) }
        stores.sumOf { context.getSharedPreferences(it, Context.MODE_PRIVATE).all.size }
    }

    fun import(context: Context, uri: Uri): Result<Int> = runCatching {
        val input = requireNotNull(context.contentResolver.openInputStream(uri)) { "Could not open backup file" }
        val text = input.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText)
        require(text.length <= 20 * 1024 * 1024) { "Backup is larger than 20 MB" }
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT) { "This is not an Islet Android backup" }
        require(root.optInt("version", -1) in 1..VERSION) { "This backup version is not supported" }
        val data = root.getJSONObject("data")
        var restored = 0
        stores.forEach { name ->
            if (!data.has(name)) return@forEach
            val values = data.getJSONObject(name)
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            val keys = values.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val item = values.getJSONObject(key)
                when (item.getString("type")) {
                    "string" -> editor.putString(key, item.getString("value"))
                    "boolean" -> editor.putBoolean(key, item.getBoolean("value"))
                    "int" -> editor.putInt(key, item.getInt("value"))
                    "long" -> editor.putLong(key, item.getLong("value"))
                    "float" -> editor.putFloat(key, item.getDouble("value").toFloat())
                    else -> error("Unsupported preference type")
                }
                restored++
            }
            check(editor.commit()) { "Could not restore $name" }
        }
        restored
    }
}
