package com.ahmed.voicerec.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = ThemeEmerald,
    onPrimary = Color.Black,
    primaryContainer = ThemeEmeraldDark,
    onPrimaryContainer = Color.White,
    secondary = ThemeBlue,
    onSecondary = Color.Black,
    background = ThemeObsidian,
    onBackground = ThemeTextPrimary,
    surface = ThemeDarkSurface,
    onSurface = ThemeTextPrimary,
    surfaceVariant = ThemeDarkSurfaceElevated,
    onSurfaceVariant = ThemeTextSecondary,
    outline = ThemeDarkBorder,
    outlineVariant = ThemeDarkBorderSubtle,
    error = ThemeRed,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = ThemeEmeraldDark,
    onPrimary = Color.White,
    primaryContainer = ThemeEmerald.copy(alpha = 0.15f),
    onPrimaryContainer = ThemeEmeraldDark,
    secondary = ThemeBlueDark,
    onSecondary = Color.White,
    background = ThemeLightBg,
    onBackground = ThemeLightTextPrimary,
    surface = ThemeLightSurface,
    onSurface = ThemeLightTextPrimary,
    surfaceVariant = ThemeLightSurfaceElevated,
    onSurfaceVariant = ThemeLightTextSecondary,
    outline = ThemeLightBorder,
    outlineVariant = ThemeLightBorder.copy(alpha = 0.6f),
    error = ThemeRedDark,
    onError = Color.White
)

val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SmartRecorderTheme(
    darkTheme: Boolean = true, // افتراضياً التصميم الداكن الفاخر
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        shapes = AppShapes,
        content = content
    )
}

