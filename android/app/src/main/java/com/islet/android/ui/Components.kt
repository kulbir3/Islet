package com.islet.android.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islet.android.youtube.PlayerConnection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** A round button with a soft background, like the ones at the top of PixelPlay's screens. */
@Composable
fun CircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    container: Color = IsletColors.CardHigh,
    content: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val scale = pressScale(source)
    Box(
        modifier.size(size).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(container)
            .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** How far a button has shrunk while it is held: it goes in quickly and springs back with a little bounce, as in PixelPlay. */
@Composable
internal fun pressScale(source: MutableInteractionSource, pressed: Float = 0.88f): Float {
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressed else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    return scale
}

/** A big rounded button, used for the main play button. */
@Composable
fun Squircle(
    onClick: () -> Unit,
    container: Color,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(30.dp),
    content: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val scale = pressScale(source, pressed = 0.94f)
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).background(container)
            .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** A pill for switching between sections. The chosen one is filled with the accent. */
@Composable
fun PillChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val container by animateColorAsState(if (selected) IsletColors.Accent else IsletColors.Card, label = "chip")
    val content = if (selected) IsletColors.OnAccent else IsletColors.Text
    Box(
        modifier.clip(CircleShape).background(container).clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label.uppercase(),
            color = content,
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.6.sp)
        )
    }
}

/** A big screen title in the display font. */
@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier, color: Color = IsletColors.Accent) {
    Text(
        text,
        modifier = modifier,
        color = color,
        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold)
    )
}

/** Small bars that move while music plays. Animated, not tied to the real audio. */
@Composable
fun PlayingBars(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "bars")
    val t by transition.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "t")
    Canvas(modifier.size(width = 20.dp, height = 16.dp)) {
        val n = 4
        val gap = size.width * 0.12f
        val barWidth = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val fraction = if (playing) 0.3f + 0.7f * abs(sin(t * (1 + i * 0.5f) + i * 1.3f)) else 0.22f
            val h = size.height * fraction
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barWidth + gap), (size.height - h) / 2f),
                size = androidx.compose.ui.geometry.Size(barWidth, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f)
            )
        }
    }
}

/**
 * The seek bar: a wave behind the playhead while a song plays, a flat line when paused.
 * Tap or drag to seek; [onSeek] gets a value from 0 to 1 when the finger lifts.
 */
@Composable
fun WavyProgress(
    progress: Float,
    playing: Boolean,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    onSeek: (Float) -> Unit
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val transition = rememberInfiniteTransition(label = "wave")
    val animated by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )

    Canvas(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset -> onSeek((offset.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        drag?.let(onSeek)
                        drag = null
                    },
                    onDragCancel = { drag = null }
                ) { change, _ -> drag = (change.position.x / size.width).coerceIn(0f, 1f) }
            }
    ) {
        val w = size.width
        val cy = size.height / 2f
        val strokeWidth = 4.dp.toPx()
        val amplitude = if (playing) 3.dp.toPx() else 0f
        val wavelength = 26.dp.toPx()
        val phase = if (playing) animated else 0f
        val x = w * (drag ?: progress).coerceIn(0f, 1f)

        // What is left of the song
        drawLine(trackColor, Offset(x, cy), Offset(w, cy), strokeWidth = strokeWidth, cap = StrokeCap.Round)

        // What has played
        val path = Path()
        var px = 0f
        val step = 2.dp.toPx()
        path.moveTo(0f, cy + amplitude * sin(-phase))
        while (px < x) {
            px = minOf(px + step, x)
            path.lineTo(px, cy + amplitude * sin(px / wavelength * 2f * PI.toFloat() - phase))
        }
        drawPath(path, color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))

        drawCircle(color, radius = 7.dp.toPx(), center = Offset(x, cy + amplitude * sin(x / wavelength * 2f * PI.toFloat() - phase)))
    }
}

// region Floating bars

class NavItem(
    val label: String,
    val badge: Int = 0,
    val icon: @Composable (Color) -> Unit
)

/** How much room the floating bars (mini player and navigation) take at the bottom, so lists can scroll clear of them. */
val LocalBarClearance = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** The floating glass bar at the bottom, with a pill behind the chosen item. */
@Composable
fun FloatingNavBar(selected: Int, items: List<NavItem>, tint: Color?, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        Modifier.fillMaxWidth().glass(shape, tint).padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        items.forEachIndexed { index, item ->
            val isSelected = index == selected
            val pill by animateColorAsState(
                if (isSelected) IsletColors.Accent.copy(alpha = 0.22f) else Color.Transparent,
                label = "pill"
            )
            val contentColor = if (isSelected) IsletColors.Accent else IsletColors.Text.copy(alpha = 0.78f)
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).clickable { onSelect(index) }.padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.width(64.dp).height(32.dp).clip(CircleShape).background(pill),
                    contentAlignment = Alignment.Center
                ) {
                    BadgedBox(badge = { if (item.badge > 0) Badge { Text("${item.badge}") } }) {
                        item.icon(contentColor)
                    }
                }
                Text(
                    item.label,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

/** The song that is playing, as a card tinted by its cover. Tap it to open the player. */
@Composable
fun MiniPlayer(now: PlayerConnection.Now, player: PlayerConnection, onOpen: () -> Unit) {
    val tint = rememberCoverColor(now.artworkUrl) ?: IsletColors.Accent
    val container by animateColorAsState(lerp(Color(0xFF111114), tint, 0.38f), tween(500), label = "mini")
    val light = lerp(tint, Color.White, 0.62f)
    val onLight = lerp(tint, Color.Black, 0.8f)
    val shape = RoundedCornerShape(30.dp)

    Row(
        Modifier.fillMaxWidth().clip(shape).background(container).border(1.dp, GlassRim, shape)
            .clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(now.artworkUrl, 48, CircleShape)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(now.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(
                now.artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f)
            )
        }
        CircleButton(onClick = { player.togglePlayPause() }, size = 48.dp, container = light) {
            Icon(
                if (now.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = "Play or pause",
                tint = onLight
            )
        }
        Spacer(Modifier.width(8.dp))
        CircleButton(onClick = { player.next() }, size = 48.dp, container = Color.White.copy(alpha = 0.14f)) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White)
        }
    }
}

// endregion
