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

// Reference-based flat dark neutral design system tokens (deep blue-black + dark charcoal hierarchy).
// Kept compatibility token aliases so existing call sites stay clean and strictly unified.
val S5DeepBlueBlack = Color(0xFF111318)      // Primary workspace background (never harsh pure black)
val S5CanvasBackdrop = Color(0xFF0E1015)     // Subtle deepest frame around preview canvas
val S5CharcoalBar = Color(0xFF171A21)        // Secondary header / control bar / toolbar surface
val S5RowSurface = Color(0xFF1A1D25)         // Timeline layer row band
val S5CardSurface = Color(0xFF1D2028)        // Cards, option panels, popups, dialogs
val S5CardElevated = Color(0xFF252933)       // Elevated interactive pills, chips, selected surfaces
val S5CardPressed = Color(0xFF2D323E)        // Pressed / highlighted control surface
val S5Divider = Color(0xFF242833)            // Subtle section / row hairline separator
val S5BorderSubtle = Color(0xFF303542)       // Restrained hairline border
val S5SoftWhite = Color(0xFFECEEF2)          // Clean soft-white primary text, active icons, playhead
val S5TextSecondary = Color(0xFF9CA3B0)      // Muted grey secondary text & labels
val S5TextMuted = Color(0xFF6C7382)          // Inactive / disabled grey controls & metadata
val S5OnLightControl = Color(0xFF14171D)     // Deep charcoal foreground on soft-white surfaces

// Restrained timeline & semantic accents matching reference screenshot tonal balance
val S5AudioClipBlue = Color(0xFF4F7DA8)      // Muted steel-blue audio clip surface
val S5AudioWaveBlue = Color(0xFF274563)      // Subtle deep blue waveform strokes
val S5TextClipViolet = Color(0xFF7B61A6)     // Muted dusty violet text clip surface
val S5EffectClipAmber = Color(0xFFB8863B)    // Warm muted amber accent for secondary indicators
val S5SelectionWhite = Color(0xFFECEEF2)     // Clean soft-white selection border & trim handles
val S5ScrimOverlay = Color(0xB8090B0F)       // Dialog & modal backdrop scrim
val S5KeyframeRed = Color(0xFFE00000)        // Vivid red strictly for active keyframe markers & remove state

// Semantic compatibility aliases routed exclusively through the centralized palette above
val S5Red = S5SoftWhite
val S5RedBright = S5SoftWhite
val S5RedDeep = S5TextSecondary
val S5Green = S5EffectClipAmber
val S5Teal = S5AudioClipBlue
val S5Purple = S5TextClipViolet
val S5TextYellowTop = S5TextClipViolet
val S5TextYellowMid = S5TextClipViolet
val S5TextYellowBottom = S5TextClipViolet
val S5AudioGreenTop = S5AudioClipBlue
val S5AudioGreenMid = S5AudioClipBlue
val S5AudioGreenBottom = S5AudioClipBlue
val S5AudioWaveGreen = S5AudioWaveBlue
val S5SelectionYellow = S5SelectionWhite

data class S5Palette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val barSurface: Color,
    val rowSurface: Color,
    val cardSurface: Color,
    val cardElevated: Color,
    val cardPressed: Color,
    val divider: Color,
    val borderSubtle: Color,
    val canvasBackdrop: Color,
    val canvasCheckerDark: Color,
    val canvasCheckerLight: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val onPrimaryAction: Color,
    val clipBlockTop: Color,
    val clipBlockBottom: Color,
    val audioClip: Color,
    val audioWave: Color,
    val textClip: Color,
    val effectAccent: Color,
    val selectionBorder: Color,
    val playhead: Color,
    val scrim: Color,
    val toolbarSurface: Color,
    val redPrimary: Color = S5Red,
    val redHighlight: Color = S5RedBright,
    val redShadow: Color = S5RedDeep,
    val greenAccent: Color = S5Green
) {
    // Solid flat fills (no gradient shader passes -> smooth 60fps UI & exact flat reference look)
    val backgroundBrush: Brush
        get() = SolidColor(bgTop)

    val redGlossyBrush: Brush
        get() = SolidColor(redPrimary)

    val clipBlockBrush: Brush
        get() = SolidColor(clipBlockTop)
}

val DarkS5Palette = S5Palette(
    isDark = true,
    bgTop = S5DeepBlueBlack,
    bgBottom = S5DeepBlueBlack,
    barSurface = S5CharcoalBar,
    rowSurface = S5RowSurface,
    cardSurface = S5CardSurface,
    cardElevated = S5CardElevated,
    cardPressed = S5CardPressed,
    divider = S5Divider,
    borderSubtle = S5BorderSubtle,
    canvasBackdrop = S5CanvasBackdrop,
    canvasCheckerDark = Color(0xFF14171F),
    canvasCheckerLight = Color(0xFF212530),
    textPrimary = S5SoftWhite,
    textSecondary = S5TextSecondary,
    textMuted = S5TextMuted,
    onPrimaryAction = S5OnLightControl,
    clipBlockTop = S5CardElevated,
    clipBlockBottom = S5CardElevated,
    audioClip = S5AudioClipBlue,
    audioWave = S5AudioWaveBlue,
    textClip = S5TextClipViolet,
    effectAccent = S5EffectClipAmber,
    selectionBorder = S5SelectionWhite,
    playhead = S5SoftWhite,
    scrim = S5ScrimOverlay,
    toolbarSurface = S5CharcoalBar.copy(alpha = 0.96f)
)

// Keep both Light & Dark system configurations aligned with the reference dark neutral palette
val LightS5Palette = DarkS5Palette

val LocalS5Palette = staticCompositionLocalOf { DarkS5Palette }

private val DarkColorScheme = darkColorScheme(
    primary = S5SoftWhite,
    onPrimary = S5OnLightControl,
    primaryContainer = S5CardElevated,
    onPrimaryContainer = S5SoftWhite,
    secondary = S5AudioClipBlue,
    onSecondary = S5SoftWhite,
    secondaryContainer = S5CardSurface,
    onSecondaryContainer = S5SoftWhite,
    tertiary = S5EffectClipAmber,
    onTertiary = S5OnLightControl,
    background = S5DeepBlueBlack,
    onBackground = S5SoftWhite,
    surface = S5CharcoalBar,
    onSurface = S5SoftWhite,
    surfaceVariant = S5CardSurface,
    onSurfaceVariant = S5TextSecondary,
    surfaceContainerLowest = S5CanvasBackdrop,
    surfaceContainerLow = S5DeepBlueBlack,
    surfaceContainer = S5CharcoalBar,
    surfaceContainerHigh = S5CardSurface,
    surfaceContainerHighest = S5CardElevated,
    outline = S5BorderSubtle,
    outlineVariant = S5Divider
)

private val LightColorScheme = DarkColorScheme

val S5Typography = Typography(
    headlineMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        color = S5SoftWhite
    ),
    titleLarge = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        color = S5SoftWhite
    ),
    titleMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = S5SoftWhite
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = S5SoftWhite
    ),
    labelMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = S5TextSecondary
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = S5TextMuted
    )
)

@Composable
fun S5EditorTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    // Always preserve the reference dark neutral visual system regardless of system light/dark mode
    @Suppress("UNUSED_VARIABLE")
    val systemDark = isSystemInDarkTheme()
    val palette = DarkS5Palette
    val colorScheme = DarkColorScheme

    CompositionLocalProvider(LocalS5Palette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = S5Typography,
            content = content
        )
    }
}
