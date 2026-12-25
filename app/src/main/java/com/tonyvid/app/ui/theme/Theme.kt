package com.tonyvid.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tonyvid.app.R

/*
 * Direction: a cutting room at night. Warm, tungsten-tinted neutrals (OKLCH hue 70) keep the
 * interface quiet so the footage is the brightest, most colourful thing on screen. One accent,
 * amber, is kept for the playhead, the selection and Export.
 */

/** Colours, from OKLCH values (lightness, chroma, hue 70). */
object Palette {
    val preview = Color(0xFF040302)   // L 10: behind the video
    val bg = Color(0xFF0D0B08)        // L 15
    val surface1 = Color(0xFF16130F)  // L 19
    val surface2 = Color(0xFF201C18)  // L 23
    val surface3 = Color(0xFF2C2823)  // L 28
    val surface4 = Color(0xFF3C3731)  // L 34
    val ink = Color(0xFFEBE7E2)       // L 93, text
    val ink2 = Color(0xFFA9A49E)      // L 72, secondary text
    val muted = Color(0xFF87827D)     // L 61, tertiary text (4.9:1 on surfaces)
    val hairline = Color(0x14EBE7E2)  // ink at 8%
    val rule = Color(0x24EBE7E2)      // ink at 14%, for chip and field outlines
    val amber = Color(0xFFF0A646)     // L 78 C 0.14: the only accent
    val onAmber = Color(0xFF1F1306)
    val danger = Color(0xFFE66F62)
}

/** The 4-point spacing scale. */
object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 40.dp
}

/** Corner radii: controls, cards, panels. Inner radius = outer minus padding. */
object Radius {
    val control = 10.dp
    val card = 16.dp
    val panel = 20.dp
}

private fun weights(res: Int, vararg w: Int) = w.map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) }

/** Titles: Schibsted Grotesk, a sturdy newspaper grotesk. */
val DisplayFamily = FontFamily(weights(R.font.schibsted_grotesk, 400, 500))

/** Interface text: Inter. */
val BodyFamily = FontFamily(weights(R.font.inter, 400, 500, 600))

/** Timecodes only: JetBrains Mono, with even-width figures. */
val MonoFamily = FontFamily(weights(R.font.jetbrains_mono, 400, 500))

object TextStyles {
    val timecode = TextStyle(fontFamily = MonoFamily, fontWeight = FontWeight(500), fontSize = 13.sp, fontFeatureSettings = "tnum")
    val timecodeSmall = TextStyle(fontFamily = MonoFamily, fontWeight = FontWeight(400), fontSize = 10.sp, fontFeatureSettings = "tnum")
}

// Scale of 1.25 from 16: 16, 20, 25, 31, 39.
private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight(500), fontSize = 39.sp, lineHeight = 43.sp, letterSpacing = (-0.03).em),
    headlineMedium = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight(500), fontSize = 31.sp, lineHeight = 35.sp, letterSpacing = (-0.02).em),
    headlineSmall = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight(500), fontSize = 25.sp, lineHeight = 29.sp, letterSpacing = (-0.02).em),
    titleLarge = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight(500), fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-0.01).em),
    titleMedium = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight(500), fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight(500), fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight(400), fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight(400), fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight(400), fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight(500), fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight(500), fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight(500), fontSize = 11.sp, lineHeight = 14.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(Radius.control),
    medium = RoundedCornerShape(Radius.card),
    large = RoundedCornerShape(Radius.panel),
    extraLarge = RoundedCornerShape(Radius.panel),
)

// Primary is kept neutral so sliders, switches and chips stay quiet; amber is applied by hand.
private val AppColors = darkColorScheme(
    primary = Palette.ink,
    onPrimary = Palette.bg,
    primaryContainer = Palette.surface3,
    onPrimaryContainer = Palette.ink,
    secondary = Palette.ink2,
    onSecondary = Palette.bg,
    secondaryContainer = Palette.surface4,
    onSecondaryContainer = Palette.ink,
    tertiary = Palette.amber,
    onTertiary = Palette.onAmber,
    background = Palette.bg,
    onBackground = Palette.ink,
    surface = Palette.bg,
    onSurface = Palette.ink,
    surfaceVariant = Palette.surface2,
    onSurfaceVariant = Palette.ink2,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Palette.preview,
    surfaceContainerLow = Palette.surface1,
    surfaceContainer = Palette.surface1,
    surfaceContainerHigh = Palette.surface2,
    surfaceContainerHighest = Palette.surface3,
    surfaceBright = Palette.surface3,
    surfaceDim = Palette.bg,
    outline = Palette.rule,
    outlineVariant = Palette.hairline,
    inverseSurface = Palette.ink,
    inverseOnSurface = Palette.bg,
    inversePrimary = Palette.bg,
    error = Palette.danger,
    onError = Palette.bg,
    scrim = Color(0x99000000),
)

/** Always dark: footage is judged best in a dim room. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColors, typography = AppTypography, shapes = AppShapes, content = content)
}
