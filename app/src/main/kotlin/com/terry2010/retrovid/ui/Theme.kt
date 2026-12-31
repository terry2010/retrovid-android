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
        primary = Color(0xFF7AA2FF),
        onPrimary = Color(0xFF0A1E4D),
        primaryContainer = Color(0xFF1B2F66),
        onPrimaryContainer = Color(0xFFDCE6FF),
        inversePrimary = Color(0xFF194AFB),
        secondary = Color(0xFFA9B1BE),
        onSecondary = Color(0xFF1C2736),
        secondaryContainer = Color(0xFF252B33),
        onSecondaryContainer = Color(0xFFDCE5F0),
        tertiary = Color(0xFF5CD6C8),
        onTertiary = Color(0xFF003731),
        tertiaryContainer = Color(0xFF0E4E47),
        onTertiaryContainer = Color(0xFFB8F4EC),
        background = Color(0xFF0E1014),
        onBackground = Color(0xFFE7EAF0),
        surface = Color(0xFF15181D),
        onSurface = Color(0xFFE7EAF0),
        surfaceVariant = Color(0xFF222831),
        onSurfaceVariant = Color(0xFFA0A7B4),
        surfaceTint = Color(0xFF7AA2FF),
        inverseSurface = Color(0xFFE7EAF0),
        inverseOnSurface = Color(0xFF1A1E24),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF5C1511),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF6A7482),
        outlineVariant = Color(0xFF2C333D),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF252B33),
        surfaceDim = Color(0xFF0E1014),
        surfaceContainer = Color(0xFF1A1E24),
        surfaceContainerHigh = Color(0xFF1F242B),
        surfaceContainerHighest = Color(0xFF252B33),
        surfaceContainerLow = Color(0xFF15181D),
        surfaceContainerLowest = Color(0xFF0E1014),
    )

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF194AFB),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE8EDFF),
        onPrimaryContainer = Color(0xFF0A2A63),
        inversePrimary = Color(0xFF9DB7FF),
        secondary = Color(0xFF5E5E60),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFF1F3F7),
        onSecondaryContainer = Color(0xFF111111),
        tertiary = Color(0xFF0F766E),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFCCFBF1),
        onTertiaryContainer = Color(0xFF042F2E),
        background = Color(0xFFF7F7F8),
        onBackground = Color(0xFF111111),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF111111),
        surfaceVariant = Color(0xFFF1F3F7),
        onSurfaceVariant = Color(0xFF5E5E60),
        surfaceTint = Color(0xFF194AFB),
        inverseSurface = Color(0xFF1C2430),
        inverseOnSurface = Color(0xFFF2F4F7),
        error = Color(0xFFC4262E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFE9EA),
        onErrorContainer = Color(0xFF7A1014),
        outline = Color(0xFF8A9099),
        outlineVariant = Color(0xFFE5E7EB),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFECEEF1),
        surfaceContainer = Color(0xFFF2F4F7),
        surfaceContainerHigh = Color(0xFFFFFFFF),
        surfaceContainerHighest = Color(0xFFECEFF2),
        surfaceContainerLow = Color(0xFFFFFFFF),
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
        small = RoundedCornerShape(10.dp),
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
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF6EE7A0) else Color(0xFF187A33)

val androidx.compose.material3.ColorScheme.onSuccessContainer: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF0B3A1F) else Color(0xFFFFFFFF)

// Soft-fill status tones: the fill marks the category, the darker ink keeps
// 4.5:1 contrast and the word always accompanies the color.
val androidx.compose.material3.ColorScheme.okFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF12351F) else Color(0xFFE4F9EB)

val androidx.compose.material3.ColorScheme.okInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF6EE7A0) else Color(0xFF187A33)

val androidx.compose.material3.ColorScheme.waitFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF3A2C0C) else Color(0xFFFEF3C7)

val androidx.compose.material3.ColorScheme.waitInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFFF2C66D) else Color(0xFFA15600)

val androidx.compose.material3.ColorScheme.badFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF3B1714) else Color(0xFFFFE9EA)

val androidx.compose.material3.ColorScheme.badInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFFFFB4AB) else Color(0xFFC4262E)

val androidx.compose.material3.ColorScheme.runFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF1A2B5E) else Color(0xFFE8EDFF)

val androidx.compose.material3.ColorScheme.runInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF9DB7FF) else Color(0xFF1D3FBF)

val androidx.compose.material3.ColorScheme.neutralFill: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFF252B33) else Color(0xFFF1F3F7)

val androidx.compose.material3.ColorScheme.neutralInk: Color
    @Composable get() = if (background.luminance() < 0.5f) Color(0xFFA9B1BE) else Color(0xFF5E5E60)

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
