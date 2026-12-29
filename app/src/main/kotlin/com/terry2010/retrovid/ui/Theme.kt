package com.terry2010.retrovid.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// RetroVid visual language: neutral slate surfaces with one locked cobalt
// accent for primary actions and active state. All Material 3 surface roles are
// defined explicitly so no default lavender baseline leaks through.
private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF7AAEFF),
        onPrimary = Color(0xFF061A3A),
        primaryContainer = Color(0xFF1A4385),
        onPrimaryContainer = Color(0xFFD6E4FF),
        inversePrimary = Color(0xFF2563EB),
        secondary = Color(0xFFA9B7CB),
        onSecondary = Color(0xFF1C2736),
        secondaryContainer = Color(0xFF263244),
        onSecondaryContainer = Color(0xFFDCE5F0),
        tertiary = Color(0xFF5CD6C8),
        onTertiary = Color(0xFF003731),
        tertiaryContainer = Color(0xFF0E4E47),
        onTertiaryContainer = Color(0xFFB8F4EC),
        background = Color(0xFF0A0D12),
        onBackground = Color(0xFFE7ECF3),
        surface = Color(0xFF0F131A),
        onSurface = Color(0xFFE7ECF3),
        surfaceVariant = Color(0xFF222B38),
        onSurfaceVariant = Color(0xFF9EABBC),
        surfaceTint = Color(0xFF7AAEFF),
        inverseSurface = Color(0xFFE7ECF3),
        inverseOnSurface = Color(0xFF1A222E),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF7A1B14),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF6F7C8F),
        outlineVariant = Color(0xFF2E3948),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF2A3240),
        surfaceDim = Color(0xFF0A0D12),
        surfaceContainer = Color(0xFF171E28),
        surfaceContainerHigh = Color(0xFF1E2733),
        surfaceContainerHighest = Color(0xFF27313F),
        surfaceContainerLow = Color(0xFF121821),
        surfaceContainerLowest = Color(0xFF070A0E),
    )

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF2563EB),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDBE6FF),
        onPrimaryContainer = Color(0xFF0A2A63),
        inversePrimary = Color(0xFFA9C4FF),
        secondary = Color(0xFF4F5D73),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE4EAF2),
        onSecondaryContainer = Color(0xFF16202E),
        tertiary = Color(0xFF0F766E),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFCCFBF1),
        onTertiaryContainer = Color(0xFF042F2E),
        background = Color(0xFFF5F7FA),
        onBackground = Color(0xFF101828),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF101828),
        surfaceVariant = Color(0xFFEEF1F5),
        onSurfaceVariant = Color(0xFF566174),
        surfaceTint = Color(0xFF2563EB),
        inverseSurface = Color(0xFF1C2430),
        inverseOnSurface = Color(0xFFF2F4F7),
        error = Color(0xFFB42318),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFEE4E2),
        onErrorContainer = Color(0xFF4A0B07),
        outline = Color(0xFF7B8798),
        outlineVariant = Color(0xFFD6DCE5),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFE4E8EE),
        surfaceContainer = Color(0xFFF2F4F7),
        surfaceContainerHigh = Color(0xFFEBEEF3),
        surfaceContainerHighest = Color(0xFFE3E7ED),
        surfaceContainerLow = Color(0xFFFAFBFD),
        surfaceContainerLowest = Color(0xFFFFFFFF),
    )

val AppTypography =
    Typography(
        displayLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 46.sp,
                lineHeight = 54.sp,
                letterSpacing = (-1.0).sp,
            ),
        displayMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 36.sp,
                lineHeight = 44.sp,
                letterSpacing = (-0.7).sp,
            ),
        displaySmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 30.sp,
                lineHeight = 38.sp,
                letterSpacing = (-0.4).sp,
            ),
        headlineLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 26.sp,
                lineHeight = 34.sp,
                letterSpacing = (-0.2).sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 23.sp,
                lineHeight = 30.sp,
                letterSpacing = (-0.1).sp,
            ),
        headlineSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 27.sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 27.sp,
                letterSpacing = (-0.1).sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                letterSpacing = (-0.1).sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.sp,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodySmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            ),
        labelLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.1.sp,
            ),
        labelSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                letterSpacing = 0.2.sp,
            ),
    )

val AppShapes =
    Shapes(
        extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
        small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
    )

/** Tabular figures keep live timers, percentages and queue counts from jittering. */
val TextStyle.tabular: TextStyle
    get() = copy(fontFeatureSettings = "tnum")

/** Quiet hairline used for list rows and section labels instead of filled bands. */
val androidx.compose.material3.ColorScheme.hairline: Color
    @Composable get() = outlineVariant.copy(alpha = if (background.luminance() < 0.5f) 0.55f else 0.8f)

/** Semantic success tone, derived from the active theme so light/dark stay legible. */
val androidx.compose.material3.ColorScheme.success: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF6EE7A0) else Color(0xFF15803D)

val androidx.compose.material3.ColorScheme.onSuccessContainer: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF0B3A1F) else Color(0xFFFFFFFF)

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
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
