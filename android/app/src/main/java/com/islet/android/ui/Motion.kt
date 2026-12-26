package com.islet.android.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/*
 * How the screens move, with the timings and curve PixelPlay uses (GPL-3.0-or-later,
 * https://github.com/theovilardo/PixelPlay, presentation/navigation): switching between the main tabs slides
 * the screens half a width and fades them, a screen opened on top slides in quickly, and closing it again
 * takes longer so the screen underneath has time to settle.
 */

private const val TabMillis = 380
private const val OpenMillis = 280
private const val BackMillis = 520

private val MotionEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** The screen's name is "tab0", "tab1", "tab2" for the main tabs, anything else for a screen opened on top. */
private fun tabIndex(screen: String): Int? = if (screen.startsWith("tab")) screen.removePrefix("tab").toIntOrNull() else null

internal fun screenTransition(from: String, to: String): ContentTransform {
    val fromTab = tabIndex(from)
    val toTab = tabIndex(to)

    // Tab to tab: slide the way the tab moves, half a width, and fade
    if (fromTab != null && toTab != null) {
        val forward = toTab > fromTab
        val sign = if (forward) 1 else -1
        return (slideInHorizontally(tween(TabMillis, easing = MotionEasing)) { (it * 0.5f).toInt() * sign } +
            fadeIn(tween(TabMillis / 2, easing = MotionEasing))) togetherWith
            (slideOutHorizontally(tween(TabMillis, easing = MotionEasing)) { -(it * 0.5f).toInt() * sign } +
                fadeOut(tween(TabMillis / 2, easing = MotionEasing)))
    }

    // Opening a screen: it comes in from the right over the one below, which gives way a little
    if (toTab == null) {
        return (slideInHorizontally(tween(OpenMillis, easing = MotionEasing)) { it } + fadeIn(tween(OpenMillis / 2, easing = MotionEasing))) togetherWith
            (slideOutHorizontally(tween(OpenMillis, easing = MotionEasing)) { -it / 4 } + fadeOut(tween(OpenMillis, easing = MotionEasing)))
    }

    // Closing it: the screen slides away to the right, over the one coming back
    return ContentTransform(
        targetContentEnter = slideInHorizontally(tween(BackMillis, easing = MotionEasing)) { -it / 4 } + fadeIn(tween(BackMillis / 2, easing = MotionEasing)),
        initialContentExit = slideOutHorizontally(tween(BackMillis, easing = MotionEasing)) { it } + fadeOut(tween(BackMillis, delayMillis = BackMillis / 3, easing = MotionEasing)),
        targetContentZIndex = -1f
    )
}
