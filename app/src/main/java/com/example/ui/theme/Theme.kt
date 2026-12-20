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
import androidx.compose.ui.graphics.SolidColor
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

// Minimal flat color palette copied from reference video (zero glossy gradients / zero neon clutter)
val S5Red = Color(0xFFFFFFFF)        // Primary crisp white action accent (kept symbol name for compatibility)
val S5RedBright = Color(0xFFFFFFFF)
val S5RedDeep = Color(0xFFCCCCCC)
val S5Green = Color(0xFFF5C400)      // Selection / active yellow accent from reference video
val S5Teal = Color(0xFFAAAAAA)
val S5Purple = Color(0xFF8E24AA)     // Text clip flat violet
val S5TextYellowTop = Color(0xFF8E24AA)
val S5TextYellowMid = Color(0xFF8E24AA)
val S5TextYellowBottom = Color(0xFF8E24AA)
val S5AudioGreenTop = Color(0xFFD4159A)     // Audio clip flat magenta-pink from reference video
val S5AudioGreenMid = Color(0xFFD4159A)
val S5AudioGreenBottom = Color(0xFFD4159A)
val S5AudioWaveGreen = Color(0xFF7A0D5A)    // Audio waveform dark magenta from reference video
val S5SelectionYellow = Color(0xFFF5C400)   // Selected clip border & trim handles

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
    // Solid flat fills (no gradient shader passes -> smooth 60fps UI)
    val backgroundBrush: Brush
        get() = SolidColor(bgTop)

    val redGlossyBrush: Brush
        get() = SolidColor(redPrimary)

    val clipBlockBrush: Brush
        get() = SolidColor(clipBlockTop)
}

val DarkS5Palette = S5Palette(
    isDark = true,
    bgTop = Color(0xFF000000),
    bgBottom = Color(0xFF000000),
    barSurface = Color(0xFF0F0F0F),
    cardSurface = Color(0xFF1C1C1C),
    cardElevated = Color(0xFF272727),
    borderSubtle = Color(0xFF2C2C2C),
    canvasBackdrop = Color(0xFF000000),
    canvasCheckerDark = Color(0xFF0A0A0A),
    canvasCheckerLight = Color(0xFF1E1E1E),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFAAAAAA),
    textMuted = Color(0xFF717171),
    clipBlockTop = Color(0xFF272727),
    clipBlockBottom = Color(0xFF272727)
)

val LightS5Palette = S5Palette(
    isDark = false,
    bgTop = Color(0xFFF2F2F2),
    bgBottom = Color(0xFFF2F2F2),
    barSurface = Color(0xFFFFFFFF),
    cardSurface = Color(0xFFEAEAEA),
    cardElevated = Color(0xFFF7F7F7),
    borderSubtle = Color(0xFFD0D0D0),
    canvasBackdrop = Color(0xFFE5E5E5),
    canvasCheckerDark = Color(0xFF141414),
    canvasCheckerLight = Color(0xFF2E2E2E),
    textPrimary = Color(0xFF0F0F0F),
    textSecondary = Color(0xFF555555),
    textMuted = Color(0xFF7A7A7A),
    clipBlockTop = Color(0xFFD5D5D5),
    clipBlockBottom = Color(0xFFD5D5D5)
)

val LocalS5Palette = staticCompositionLocalOf { DarkS5Palette }

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF0F0F0F),
    secondary = S5SelectionYellow,
    onSecondary = Color(0xFF0F0F0F),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF0F0F0F),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1C1C1C),
    onSurfaceVariant = Color(0xFFAAAAAA),
    outline = Color(0xFF2C2C2C)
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
