package com.islet.android.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult

private val colorCache = HashMap<String, Color>()

/** The cover's main colour, brightened so it reads on dark surfaces. Null until it is known. */
@Composable
fun rememberCoverColor(model: Any?): Color? {
    val context = LocalContext.current
    val key = when (model) {
        null -> null
        is String -> model.takeIf { it.isNotBlank() }
        is com.islet.android.youtube.SongArt -> "songart:${model.mediaId}:${model.modifiedAtMs}"
        else -> model.toString()
    }
    val state: State<Color?> = produceState<Color?>(initialValue = key?.let { colorCache[it] }, key) {
        if (key == null) {
            value = null
            return@produceState
        }
        colorCache[key]?.let {
            value = it
            return@produceState
        }
        val request = ImageRequest.Builder(context).data(model).allowHardware(false).size(48).build()
        val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
        value = bitmap?.let(::coverColorOf)?.also { colorCache[key] = it }
    }
    return state.value
}

fun coverColorOf(bitmap: Bitmap): Color? = try {
    val pixel = Bitmap.createScaledBitmap(bitmap, 1, 1, true).getPixel(0, 0)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(pixel, hsv)
    hsv[1] = maxOf(hsv[1], 0.45f)
    hsv[2] = maxOf(hsv[2], 0.80f)
    Color(android.graphics.Color.HSVToColor(hsv))
} catch (e: Exception) {
    null
}
