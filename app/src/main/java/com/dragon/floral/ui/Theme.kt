package com.dragon.floral.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class FloralPalette(
    val background: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentDeep: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val divider: Color,
    val heart: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val isDark: Boolean,
)

private val LightPalette = FloralPalette(
    background = Color(0xFFF7F1E9),
    surface = Color(0xFFFFFBF6),
    surfaceMuted = Color(0xFFEFE5DC),
    textPrimary = Color(0xFF2B1F1D),
    textSecondary = Color(0xFF76645E),
    textTertiary = Color(0xFF9B8981),
    accent = Color(0xFF8E4053),
    accentDeep = Color(0xFF682A3A),
    onAccent = Color(0xFFFFF8F3),
    accentSoft = Color(0xFFF2DFE2),
    divider = Color(0xFFE7DBD2),
    heart = Color(0xFFA9475C),
    heroStart = Color(0xFF9B4E60),
    heroEnd = Color(0xFF4A202B),
    isDark = false,
)

private val DarkPalette = FloralPalette(
    background = Color(0xFF130F10),
    surface = Color(0xFF1F191A),
    surfaceMuted = Color(0xFF2B2324),
    textPrimary = Color(0xFFF5EAE5),
    textSecondary = Color(0xFFB8A6A0),
    textTertiary = Color(0xFF8C7A74),
    accent = Color(0xFFDB8FA4),
    accentDeep = Color(0xFFF2BAC7),
    onAccent = Color(0xFF34121D),
    accentSoft = Color(0xFF3B272C),
    divider = Color(0xFF33292B),
    heart = Color(0xFFE28FA5),
    heroStart = Color(0xFF7C3B4C),
    heroEnd = Color(0xFF2A141A),
    isDark = true,
)

val floralColors: FloralPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalFloralPalette.current

val LocalFloralPalette = staticCompositionLocalOf { LightPalette }

/** False when the user turns haptics off in Settings. */
val LocalFloralHaptics = staticCompositionLocalOf { true }

private val Serif = FontFamily.Serif
private val Sans = FontFamily.SansSerif

private val FloralTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 42.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.8).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 31.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 25.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 1.5.sp,
    ),
)

private val FloralShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun FloralTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.accentSoft,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.accentDeep,
            onTertiary = palette.onAccent,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.divider,
            outlineVariant = palette.divider,
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
            surfaceContainerLowest = palette.background,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.surfaceMuted,
            surfaceContainerHighest = palette.surfaceMuted,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accentDeep,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.accentSoft,
            onSecondaryContainer = palette.accentDeep,
            tertiary = palette.accentDeep,
            onTertiary = palette.onAccent,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.divider,
            outlineVariant = palette.divider,
            error = Color(0xFFB3261E),
            onError = Color.White,
            surfaceContainerLowest = palette.background,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.surfaceMuted,
            surfaceContainerHighest = palette.surfaceMuted,
        )
    }
    CompositionLocalProvider(LocalFloralPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = FloralTypography,
            shapes = FloralShapes,
            content = content,
        )
    }
}
