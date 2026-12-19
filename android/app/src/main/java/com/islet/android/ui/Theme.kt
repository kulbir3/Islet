package com.islet.android.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.islet.android.R

/** Islet's own colours: the Midnight black, the #1C1C1E cards and the yellow accent of the PC app. */
object IsletColors {
    val Midnight = Color(0xFF0A0A0C)
    val Surface = Color(0xFF131316)
    val Card = Color(0xFF1C1C1E)
    val CardHigh = Color(0xFF2B2B2F)
    val Accent = Color(0xFFFFD60A)
    val OnAccent = Color(0xFF1B1600)
    val Green = Color(0xFF1ED760)
    val Text = Color(0xFFEDEDF0)
    val TextDim = Color(0xFFA9A9B0)
}

/** Lexend (SIL Open Font License) for the big titles. */
@OptIn(ExperimentalTextApi::class)
val Lexend = FontFamily(
    Font(R.font.lexend, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.lexend, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.lexend, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.lexend, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.lexend, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800)))
)

private val BaseTypography = Typography()
private val IsletTypography = BaseTypography.copy(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = Lexend, fontWeight = FontWeight.Bold),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = Lexend, fontWeight = FontWeight.Bold),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = Lexend, fontWeight = FontWeight.Bold),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = Lexend, fontWeight = FontWeight.SemiBold),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = Lexend, fontWeight = FontWeight.SemiBold),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = Lexend, fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = Lexend, fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = Lexend, fontWeight = FontWeight.Medium),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = Lexend, fontWeight = FontWeight.SemiBold)
)

@Composable
fun IsletTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = IsletColors.Accent,
            onPrimary = IsletColors.OnAccent,
            background = IsletColors.Midnight,
            onBackground = IsletColors.Text,
            surface = IsletColors.Card,
            onSurface = IsletColors.Text,
            surfaceVariant = IsletColors.CardHigh,
            onSurfaceVariant = IsletColors.TextDim,
            error = Color(0xFFFF6B6B)
        ),
        typography = IsletTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(10.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(36.dp)
        ),
        content = {
            // Without this, text outside a Surface (most of the screens) falls back to black on the dark background
            CompositionLocalProvider(LocalContentColor provides IsletColors.Text) { content() }
        }
    )
}

// ----- The Glass pane from Islet on the PC: lighter at the top as if lit from above, faintly
// ----- tinted by the cover, with a thin bright rim along the upper edge.

private val GlassTopBase = Color(74, 74, 86)
private val GlassBottomBase = Color(22, 22, 30)

/** The pane's colour. [tint] is the cover colour, if there is one. */
fun glassBrush(tint: Color?): Brush {
    val top = if (tint != null) lerp(GlassTopBase, tint, 0.18f) else GlassTopBase
    val bottom = if (tint != null) lerp(GlassBottomBase, tint, 0.12f) else GlassBottomBase
    return Brush.verticalGradient(listOf(top.copy(alpha = 150 / 255f), bottom.copy(alpha = 178 / 255f)))
}

/** Bright at the top edge, fading out down the sides. */
val GlassRim: Brush = Brush.verticalGradient(listOf(Color(0x70FFFFFF), Color(0x18FFFFFF), Color(0x0CFFFFFF)))

/** A floating glass bar. A dark layer sits under the pane so lists scrolling behind it stay out of the way. */
fun Modifier.glass(shape: Shape, tint: Color? = null): Modifier =
    this.clip(shape)
        .background(Color(0xFF0E0E10).copy(alpha = 0.28f))
        .background(glassBrush(tint))
        .border(1.dp, GlassRim, shape)
