package com.iris.mini.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val IrisBackground = Color(0xFF020A07)
val IrisSurface = Color(0xFF06150F)
val IrisSurfaceElevated = Color(0xFF0A1E16)
val IrisStroke = Color(0xFF102B20)
val IrisStrokeBright = Color(0xFF1D4D39)
val IrisGreen = Color(0xFF00D985)
val IrisTurquoise = Color(0xFF00CFAF)
val IrisGreenDeep = Color(0xFF0A4F34)
val IrisText = Color(0xFFE7F3ED)
val IrisMuted = Color(0xFF8AA69A)
val IrisDisabled = Color(0xFF526A60)
val IrisAmber = Color(0xFFE8B84B)
val IrisError = Color(0xFFE57368)
val IrisErrorSurface = Color(0xFF281110)

private val IrisColors = darkColorScheme(
    primary = IrisGreen,
    onPrimary = Color(0xFF012012),
    primaryContainer = IrisGreenDeep,
    onPrimaryContainer = IrisText,
    secondary = IrisTurquoise,
    onSecondary = Color(0xFF01201B),
    secondaryContainer = IrisSurfaceElevated,
    onSecondaryContainer = IrisText,
    background = IrisBackground,
    onBackground = IrisText,
    surface = IrisSurface,
    onSurface = IrisText,
    surfaceVariant = IrisSurfaceElevated,
    onSurfaceVariant = IrisMuted,
    outline = IrisStroke,
    outlineVariant = IrisStrokeBright,
    error = IrisError,
    onError = Color(0xFF2A0906),
    errorContainer = IrisErrorSurface,
    onErrorContainer = Color(0xFFFFDAD6),
)

private val IrisTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 28.sp,
        color = IrisText,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 24.sp,
        color = IrisText,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = IrisText,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = IrisText,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = IrisMuted,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.8.sp,
        color = IrisMuted,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.0.sp,
        color = IrisMuted,
    ),
)

@Composable
fun IrisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IrisColors,
        typography = IrisTypography,
        content = content,
    )
}
