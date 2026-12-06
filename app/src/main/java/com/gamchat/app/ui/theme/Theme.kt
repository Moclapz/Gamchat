package com.gamchat.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Gambian flag inspired: green, gold, deep blue, red accents on a warm surface.
private val Green = Color(0xFF0B6B3A)
private val GreenDark = Color(0xFF7FD6A2)
private val Gold = Color(0xFFC9A227)
private val DeepBlue = Color(0xFF123A6B)
private val Red = Color(0xFFCE1126)

private val LightColors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7F3E2),
    onPrimaryContainer = Color(0xFF052E19),
    secondary = Gold,
    onSecondary = Color(0xFF2A2200),
    tertiary = DeepBlue,
    onTertiary = Color.White,
    error = Red,
    background = Color(0xFFF8FAF7),
    onBackground = Color(0xFF111813),
    surface = Color.White,
    onSurface = Color(0xFF111813),
    surfaceVariant = Color(0xFFE4EBE5),
    onSurfaceVariant = Color(0xFF3F4942),
)

private val DarkColors = darkColorScheme(
    primary = GreenDark,
    onPrimary = Color(0xFF003920),
    primaryContainer = Color(0xFF0A4E2B),
    onPrimaryContainer = Color(0xFFB6F2CE),
    secondary = Gold,
    onSecondary = Color(0xFF2A2200),
    tertiary = Color(0xFF9EC5FF),
    onTertiary = Color(0xFF002F63),
    error = Color(0xFFFFB4AB),
    background = Color(0xFF0B1410),
    onBackground = Color(0xFFE1E9E2),
    surface = Color(0xFF101A14),
    onSurface = Color(0xFFE1E9E2),
    surfaceVariant = Color(0xFF243029),
    onSurfaceVariant = Color(0xFFC0CCC4),
)

@Composable
fun GamChatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = Typography(),
        content = content,
    )
}
