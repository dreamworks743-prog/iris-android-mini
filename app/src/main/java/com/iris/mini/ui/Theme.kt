package com.iris.mini.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val IrisGreen = Color(0xFF00E676)
val IrisGreenDeep = Color(0xFF0A6E3E)
val IrisBackground = Color(0xFF04140C)
val IrisSurface = Color(0xFF0B2117)
val IrisStroke = Color(0xFF1B3A29)
val IrisText = Color(0xFFE6F4EC)
val IrisMuted = Color(0xFF7E9A8C)

private val IrisColors = darkColorScheme(
    primary = IrisGreen,
    onPrimary = Color(0xFF00210F),
    primaryContainer = IrisGreenDeep,
    onPrimaryContainer = IrisText,
    secondary = IrisGreenDeep,
    onSecondary = IrisText,
    background = IrisBackground,
    onBackground = IrisText,
    surface = IrisSurface,
    onSurface = IrisText,
    surfaceVariant = Color(0xFF12301F),
    onSurfaceVariant = IrisMuted,
    outline = IrisStroke,
    error = Color(0xFFFF7B72),
    onError = Color(0xFF2A0806),
)

@Composable
fun IrisTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = IrisColors, content = content)
}
