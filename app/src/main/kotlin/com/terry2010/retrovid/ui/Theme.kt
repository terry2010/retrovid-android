package com.terry2010.retrovid.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// RetroVid visual language (unslop pass): white surfaces separated by 1px
// hairlines instead of shadows, neutral ink hierarchy, and one blue accent
// reserved for the primary action and live state. Color only carries meaning.
private val DarkColors =
    darkColorScheme(
        primary = Color(0xFFD9805F),
        onPrimary = Color(0xFF20110B),
        primaryContainer = Color(0xFF3D221A),
        onPrimaryContainer = Color(0xFFF2C7B8),
        inversePrimary = Color(0xFFBC4A2C),
        secondary = Color(0xFF9CA0A3),
        onSecondary = Color(0xFF17191B),
        secondaryContainer = Color(0xFF2A2D30),
        onSecondaryContainer = Color(0xFFE8E8E4),
        tertiary = Color(0xFF7CC08A),
        onTertiary = Color(0xFF10240F),
        tertiaryContainer = Color(0xFF1E3323),
        onTertiaryContainer = Color(0xFFC8E8CF),
        background = Color(0xFF141516),
        onBackground = Color(0xFFE8E8E4),
        surface = Color(0xFF222528),
        onSurface = Color(0xFFE8E8E4),
        surfaceVariant = Color(0xFF2A2D30),
        onSurfaceVariant = Color(0xFFB5B8B7),
        surfaceTint = Color(0xFFD9805F),
        inverseSurface = Color(0xFFE8E8E4),
        inverseOnSurface = Color(0xFF1C1E20),
        error = Color(0xFFE07A6A),
        onError = Color(0xFF3A0A05),
        errorContainer = Color(0xFF4A1B16),
        onErrorContainer = Color(0xFFF7D5CF),
        outline = Color(0xFF7E8386),
        outlineVariant = Color(0xFF33373B),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF2A2D30),
        surfaceDim = Color(0xFF141516),
        surfaceContainer = Color(0xFF202326),
        surfaceContainerHigh = Color(0xFF282C2F),
        surfaceContainerHighest = Color(0xFF303438),
        surfaceContainerLow = Color(0xFF222528),
        surfaceContainerLowest = Color(0xFF17191B),
    )

private val LightColors =
    lightColorScheme(
        primary = Color(0xFFBC4A2C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF5E5DF),
        onPrimaryContainer = Color(0xFF8E3320),
        inversePrimary = Color(0xFFA23F25),
        secondary = Color(0xFF5F646A),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE9ECEF),
        onSecondaryContainer = Color(0xFF17191B),
        tertiary = Color(0xFF2F6B4F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE2EFE8),
        onTertiaryContainer = Color(0xFF143524),
        background = Color(0xFFF1F2F3),
        onBackground = Color(0xFF17191B),
        surface = Color(0xFFFCFCFD),
        onSurface = Color(0xFF17191B),
        surfaceVariant = Color(0xFFE9ECEF),
        onSurfaceVariant = Color(0xFF5F646A),
        surfaceTint = Color(0xFFBC4A2C),
        inverseSurface = Color(0xFF2A2D30),
        inverseOnSurface = Color(0xFFF2F3F4),
        error = Color(0xFFA63024),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFF6E1DD),
        onErrorContainer = Color(0xFF4A100B),
        outline = Color(0xFF868C94),
        outlineVariant = Color(0xFFD9DDE2),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFFCFCFD),
        surfaceDim = Color(0xFFE3E6E9),
        surfaceContainer = Color(0xFFE9ECEF),
        surfaceContainerHigh = Color(0xFFFCFCFD),
        surfaceContainerHighest = Color(0xFFE3E7EA),
        surfaceContainerLow = Color(0xFFFCFCFD),
        surfaceContainerLowest = Color(0xFFFFFFFF),
    )

val AppTypography =
    Typography(
        displayLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 38.sp,
                lineHeight = 44.sp,
                letterSpacing = (-1.0).sp,
            ),
        displayMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                letterSpacing = (-0.6).sp,
            ),
        displaySmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                letterSpacing = (-0.4).sp,
            ),
        headlineLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                letterSpacing = (-0.3).sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.2).sp,
            ),
        headlineSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                letterSpacing = (-0.2).sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                letterSpacing = (-0.2).sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                letterSpacing = (-0.1).sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                lineHeight = 18.sp,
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
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.sp,
            ),
        labelSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                letterSpacing = 0.sp,
            ),
    )

// Radius scale: bigger surface, bigger radius.
// pills 4 / controls 6 / inputs & chips 8 / nested 12 / cards 16 / sheets 24.
val ButtonShape: Shape = RoundedCornerShape(10.dp)
val PillShape: Shape = RoundedCornerShape(6.dp)

val AppShapes =
    Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

/** Tabular figures keep live timers, percentages and queue counts from jittering. */
val TextStyle.tabular: TextStyle
    get() = copy(fontFeatureSettings = "tnum")

/** Quiet hairline used for list rows and section labels instead of filled bands. */
val androidx.compose.material3.ColorScheme.hairline: Color
    @Composable get() = outlineVariant.copy(alpha = if (background.luminance() < 0.5f) 0.55f else 0.8f)

/** Semantic success tone, derived from the active theme so light/dark stay legible. */
val androidx.compose.material3.ColorScheme.success: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF7CC08A) else Color(0xFF2F6B4F)

val androidx.compose.material3.ColorScheme.onSuccessContainer: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF10240F) else Color(0xFFFFFFFF)

/** Readable ember ink for links, selected chrome and tonal-button labels on light grounds. */
val androidx.compose.material3.ColorScheme.accentInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFFE6A08A) else Color(0xFFA23F25)

// Soft-fill status tones: the fill marks the category, the darker ink keeps
// 4.5:1 contrast and the word always accompanies the color.
val androidx.compose.material3.ColorScheme.okFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF1F2E25) else Color(0xFFE2EFE8)

val androidx.compose.material3.ColorScheme.okInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF7CC08A) else Color(0xFF2F6B4F)

val androidx.compose.material3.ColorScheme.waitFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF332B1B) else Color(0xFFF5ECD5)

val androidx.compose.material3.ColorScheme.waitInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFFD9A84E) else Color(0xFF8F6418)

val androidx.compose.material3.ColorScheme.badFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF3A211D) else Color(0xFFF6E1DD)

val androidx.compose.material3.ColorScheme.badInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFFE07A6A) else Color(0xFFA63024)

val androidx.compose.material3.ColorScheme.runFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF3D221A) else Color(0xFFF5E5DF)

val androidx.compose.material3.ColorScheme.runInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFFE6A08A) else Color(0xFFA23F25)

val androidx.compose.material3.ColorScheme.neutralFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF2A2D30) else Color(0xFFE9ECEF)

val androidx.compose.material3.ColorScheme.neutralInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFFB5B8B7) else Color(0xFF5F646A)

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
