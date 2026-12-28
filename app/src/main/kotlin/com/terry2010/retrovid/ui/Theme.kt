package com.terry2010.retrovid.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF4FC3F7),
        onPrimary = Color(0xFF06202D),
        primaryContainer = Color(0xFF123647),
        onPrimaryContainer = Color(0xFFB8E7FF),
        secondary = Color(0xFFB0BEC5),
        secondaryContainer = Color(0xFF263238),
        onSecondaryContainer = Color(0xFFD7E3E8),
        background = Color(0xFF101216),
        onBackground = Color(0xFFE6E9EE),
        surface = Color(0xFF15181E),
        onSurface = Color(0xFFE6E9EE),
        surfaceVariant = Color(0xFF232833),
        onSurfaceVariant = Color(0xFFB6BFCC),
        outline = Color(0xFF55606E),
        error = Color(0xFFFF6B6B),
    )

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF0277BD),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFB3E5FC),
        onPrimaryContainer = Color(0xFF00344F),
        secondary = Color(0xFF546E7A),
        secondaryContainer = Color(0xFFCFD8DC),
        onSecondaryContainer = Color(0xFF102027),
        background = Color(0xFFF7F9FC),
        onBackground = Color(0xFF121417),
        surface = Color.White,
        onSurface = Color(0xFF121417),
        surfaceVariant = Color(0xFFE6EDF3),
        onSurfaceVariant = Color(0xFF3E4A57),
        outline = Color(0xFF7B8794),
        error = Color(0xFFB3261E),
    )

@Composable
fun RetroVidTheme(
    themeSetting: String,
    content: @Composable () -> Unit,
) {
    val dark =
        when (themeSetting) {
            "dark" -> true
            "light" -> false
            else -> isSystemInDarkTheme()
        }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content,
    )
}
