package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = Emerald600,
    onPrimary = Color.White,
    primaryContainer = Emerald100,
    onPrimaryContainer = Emerald900,
    secondary = Obsidian800,
    onSecondary = Color.White,
    secondaryContainer = Slate200,
    onSecondaryContainer = Obsidian900,
    tertiary = Amber500,
    onTertiary = Color.White,
    tertiaryContainer = Amber100,
    onTertiaryContainer = Amber900,
    background = Slate50,
    onBackground = Obsidian900,
    surface = Color.White,
    onSurface = Obsidian900,
    surfaceVariant = Slate100,
    onSurfaceVariant = Slate600,
    outline = Slate200,
    error = Coral500,
    onError = Color.White,
    errorContainer = Coral100,
    onErrorContainer = Coral900
)

private val DarkColorScheme = darkColorScheme(
    primary = Emerald500,
    onPrimary = Obsidian950,
    primaryContainer = Emerald900,
    onPrimaryContainer = Emerald100,
    secondary = Teal500,
    onSecondary = Color.White,
    secondaryContainer = Obsidian700,
    onSecondaryContainer = Slate100,
    tertiary = Amber500,
    onTertiary = Obsidian950,
    tertiaryContainer = Amber900,
    onTertiaryContainer = Amber100,
    background = Obsidian950,
    onBackground = Slate50,
    surface = Obsidian900,
    onSurface = Slate50,
    surfaceVariant = Obsidian800,
    onSurfaceVariant = Slate400,
    outline = Obsidian700,
    error = Coral500,
    onError = Color.White,
    errorContainer = Coral900,
    onErrorContainer = Coral100
)

val FocussShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FocussTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FocussTypography,
        shapes = FocussShapes,
        content = content
    )
}
