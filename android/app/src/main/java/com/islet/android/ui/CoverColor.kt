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
fun rememberCoverColor(url: String?): Color? {
    val context = LocalContext.current
    val state: State<Color?> = produceState<Color?>(initialValue = url?.let { colorCache[it] }, url) {
        if (url.isNullOrBlank()) {
            value = null
            return@produceState
        }
        colorCache[url]?.let {
            value = it
            return@produceState
        }
        val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(48).build()
        val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
        value = bitmap?.let(::coverColorOf)?.also { colorCache[url] = it }
    }
    return state.value
}

fun coverColorOf(bitmap: Bitmap): Color? = try {
    val pixel = Bitmap.createScaledBitmap(bitmap, 1, 1, true).getPixel(0, 0)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(pixel, hsv)
    hsv[1] = maxOf(hsv[1], 0.35f)
    hsv[2] = maxOf(hsv[2], 0.80f)
    Color(android.graphics.Color.HSVToColor(hsv))
} catch (e: Exception) {
    null
}
