package com.openjarvis.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.openjarvis.R

/**
 * Clean dark theme palette with subtle blue & cyan accents and glass-inspired surface tokens.
 * Preserves VoidColor symbol names for backwards compatibility across all Open Jarvis screens.
 */
object VoidColor {
    val Void950 = Color(0xFF060913)      // Deep obsidian-navy canvas
    val Void900 = Color(0xFF0C1222)      // Elevated dark surface
    val Void800 = Color(0xFF131C31)      // Glass card fill
    val Void700 = Color(0xFF1B2742)      // Interactive pill / secondary surface
    val Void600 = Color(0xFF263554)      // Subtle divider / inactive track

    // Subtle blue primary & cyan secondary accents
    val Blue = Color(0xFF3B82F6)
    val BlueSoft = Color(0xFF60A5FA)
    val Violet = Color(0xFF3B82F6)       // Mapped to crisp Jarvis Blue for continuity
    val VioletDim = Color(0xFF1E3A5F)
    val Cyan = Color(0xFF38BDF8)
    val Green = Color(0xFF22C55E)
    val Amber = Color(0xFFF59E0B)
    val Red = Color(0xFFEF4444)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFFCBD5E1)
    val TextDisabled = Color(0xFF94A3B8)

    val BorderSubtle = Color(0x1E94A3B8)
    val BorderGlow = Color(0x553B82F6)
    val GlassSurface = Color(0xCC11192C)
    val GlassHighlight = Color(0x1AFFFFFF)
}

val CairoFontFamily = FontFamily(
    Font(R.font.cairo, FontWeight.Normal),
    Font(R.font.cairo, FontWeight.Medium),
    Font(R.font.cairo, FontWeight.SemiBold),
    Font(R.font.cairo, FontWeight.Bold)
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium)
)

val OpenJarvisTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 34.sp
    ),
    titleLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 26.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp
    ),
    bodySmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 16.sp
    )
)

private val OpenJarvisDarkColorScheme = darkColorScheme(
    primary = VoidColor.Blue,
    onPrimary = Color.White,
    primaryContainer = VoidColor.VioletDim,
    onPrimaryContainer = VoidColor.TextPrimary,
    secondary = VoidColor.Cyan,
    onSecondary = Color(0xFF04121E),
    background = VoidColor.Void950,
    onBackground = VoidColor.TextPrimary,
    surface = VoidColor.Void900,
    onSurface = VoidColor.TextPrimary,
    surfaceVariant = VoidColor.Void800,
    onSurfaceVariant = VoidColor.TextSecondary,
    outline = VoidColor.BorderSubtle,
    error = VoidColor.Red,
    onError = Color.White
)

@Composable
fun OpenJarvisTheme(
    isRtl: Boolean = false,
    content: @Composable () -> Unit
) {
    val direction = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MaterialTheme(
            colorScheme = OpenJarvisDarkColorScheme,
            typography = OpenJarvisTypography,
            content = content
        )
    }
}
