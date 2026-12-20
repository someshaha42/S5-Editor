package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.ThemeMode

val InterFont = FontFamily(Font(R.font.inter, FontWeight.Normal))
val BebasNeueFont = FontFamily(Font(R.font.bebas_neue, FontWeight.Normal))
val PermanentMarkerFont = FontFamily(Font(R.font.permanent_marker, FontWeight.Normal))
val JetBrainsMonoFont = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))

// Strictly matched Dark Grey Gradient Theme (#2A2A2E to #1A1A1E) + Glossy Red accents (NO blue glow)
val S5Red = Color(0xFFE51E2A)
val S5RedBright = Color(0xFFFF424E)
val S5RedDeep = Color(0xFF9C0E16)
val S5Green = Color(0xFF22C55E)
val S5Teal = Color(0xFF2E8B7A)
val S5Purple = Color(0xFFB366E5)
val S5TextYellowTop = Color(0xFFFDE03B)
val S5TextYellowMid = Color(0xFFF2C212)
val S5TextYellowBottom = Color(0xFFD69A04)
val S5AudioGreenTop = Color(0xFF42C956)
val S5AudioGreenMid = Color(0xFF2AA63E)
val S5AudioGreenBottom = Color(0xFF1A822C)
val S5AudioWaveGreen = Color(0xFF72FA85)

data class S5Palette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val barSurface: Color,
    val cardSurface: Color,
    val cardElevated: Color,
    val borderSubtle: Color,
    val canvasBackdrop: Color,
    val canvasCheckerDark: Color,
    val canvasCheckerLight: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val clipBlockTop: Color,
    val clipBlockBottom: Color,
    val redPrimary: Color = S5Red,
    val redHighlight: Color = S5RedBright,
    val redShadow: Color = S5RedDeep,
    val greenAccent: Color = S5Green
) {
    val backgroundBrush: Brush
        get() = Brush.verticalGradient(listOf(bgTop, bgBottom))

    val redGlossyBrush: Brush
        get() = Brush.verticalGradient(listOf(redHighlight, redPrimary, redShadow))

    val clipBlockBrush: Brush
        get() = Brush.verticalGradient(listOf(clipBlockTop, clipBlockBottom))
}

val DarkS5Palette = S5Palette(
    isDark = true,
    bgTop = Color(0xFF1A1C20),
    bgBottom = Color(0xFF111216),
    barSurface = Color(0xFF1B1D22),
    cardSurface = Color(0xFF23262C),
    cardElevated = Color(0xFF2C3038),
    borderSubtle = Color(0xFF383C46),
    canvasBackdrop = Color(0xFF131418),
    canvasCheckerDark = Color(0xFF000000),
    canvasCheckerLight = Color(0xFF3A3C44),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFFC0C0C8),
    textMuted = Color(0xFF7E828E),
    clipBlockTop = Color(0xFFC7C9CE),
    clipBlockBottom = Color(0xFF93969E)
)

val LightS5Palette = S5Palette(
    isDark = false,
    bgTop = Color(0xFFF2F2F5),
    bgBottom = Color(0xFFE2E3E8),
    barSurface = Color(0xFFECECF0),
    cardSurface = Color(0xFFFFFFFF),
    cardElevated = Color(0xFFF7F7FA),
    borderSubtle = Color(0xFFD0D2DA),
    canvasBackdrop = Color(0xFFECECF0),
    canvasCheckerDark = Color(0xFF141418),
    canvasCheckerLight = Color(0xFF3A3C44),
    textPrimary = Color(0xFF1A1A1E),
    textSecondary = Color(0xFF4B4B55),
    textMuted = Color(0xFF72727E),
    clipBlockTop = Color(0xFFD5D7DC),
    clipBlockBottom = Color(0xFFB4B7C0)
)

val LocalS5Palette = staticCompositionLocalOf { DarkS5Palette }

private val DarkColorScheme = darkColorScheme(
    primary = S5Red,
    onPrimary = Color.White,
    secondary = S5Green,
    onSecondary = Color.White,
    background = Color(0xFF1A1A1E),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF2A2A2E),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF35353C),
    onSurfaceVariant = Color(0xFFC0C0C8),
    outline = Color(0xFF45454E)
)

private val LightColorScheme = lightColorScheme(
    primary = S5Red,
    onPrimary = Color.White,
    secondary = S5Green,
    onSecondary = Color.White,
    background = Color(0xFFE2E3E8),
    onBackground = Color(0xFF1A1A1E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1A1E),
    surfaceVariant = Color(0xFFECECF0),
    onSurfaceVariant = Color(0xFF4B4B55),
    outline = Color(0xFFD0D2DA)
)

val S5Typography = Typography(
    headlineMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun S5EditorTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (useDark) DarkS5Palette else LightS5Palette
    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme

    CompositionLocalProvider(LocalS5Palette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = S5Typography,
            content = content
        )
    }
}
