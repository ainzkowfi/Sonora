package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SonoraDarkColorScheme = darkColorScheme(
    primary = ThemeTokens.CrimsonAccent,
    onPrimary = ThemeTokens.TextPrimary,
    secondary = ThemeTokens.ElevatedSurfaceSecondary,
    onSecondary = ThemeTokens.TextPrimary,
    background = ThemeTokens.OledBlack,
    onBackground = ThemeTokens.TextPrimary,
    surface = ThemeTokens.ElevatedSurface,
    onSurface = ThemeTokens.TextPrimary,
    surfaceVariant = ThemeTokens.ElevatedSurfaceSecondary,
    onSurfaceVariant = ThemeTokens.TextSecondary,
    outline = ThemeTokens.HairlineDivider,
)

@Composable
fun MyApplicationTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = true,
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SonoraDarkColorScheme,
        typography = Typography,
        content = content,
    )
}
