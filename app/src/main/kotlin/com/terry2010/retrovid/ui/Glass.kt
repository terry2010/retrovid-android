package com.terry2010.retrovid.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Button as M3Button

@Composable
internal fun isDarkScheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * Soft mesh backdrop: a neutral base with four low-saturation radial light
 * pools. Glass surfaces above it pick up the tint and read as layered depth
 * instead of flat white rectangles, without turning the screen into neon.
 */
@Composable
fun AppBackdrop(modifier: Modifier = Modifier) {
    val dark = isDarkScheme()
    val base = if (dark) Color(0xFF070B15) else Color(0xFFECEFF6)
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(base)
        fun pool(
            cx: Float,
            cy: Float,
            radius: Float,
            color: Color,
            alpha: Float,
        ) {
            val center = Offset(size.width * cx, size.height * cy)
            val r = size.width * radius
            drawRect(
                brush =
                    Brush.radialGradient(
                        colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
                        center = center,
                        radius = r,
                    ),
            )
        }
        if (dark) {
            pool(0.08f, 0.08f, 0.95f, Color(0xFF2C4DFF), 0.42f)
            pool(0.98f, 0.26f, 0.85f, Color(0xFF7A3BFF), 0.30f)
            pool(0.06f, 0.82f, 0.85f, Color(0xFF0B7F8C), 0.30f)
            pool(0.94f, 0.95f, 0.75f, Color(0xFF9A4A1F), 0.16f)
        } else {
            pool(0.08f, 0.08f, 0.90f, Color(0xFF5B7CFF), 0.32f)
            pool(0.98f, 0.24f, 0.80f, Color(0xFFB18CFF), 0.26f)
            pool(0.04f, 0.78f, 0.80f, Color(0xFF58CFE0), 0.22f)
            pool(0.96f, 0.94f, 0.75f, Color(0xFFFFB68A), 0.24f)
            pool(0.5f, 0.45f, 0.85f, Color.White, 0.28f)
        }
    }
}

/** Translucent vertical body for glass surfaces: lighter top edge, denser base. */
@Composable
internal fun glassFillBrush(strong: Boolean = false): Brush {
    val dark = isDarkScheme()
    return if (dark) {
        Brush.linearGradient(
            colors =
                if (strong) {
                    listOf(Color(0xFF232E44), Color(0xFF0F1522))
                } else {
                    listOf(Color(0xFF2B3549).copy(alpha = 0.70f), Color(0xFF111827).copy(alpha = 0.58f))
                },
            start = Offset(0f, 0f),
            end = Offset(900f, 1500f),
        )
    } else {
        Brush.linearGradient(
            colors =
                if (strong) {
                    listOf(Color(0xFFFDFDFF), Color(0xFFF3F5FB))
                } else {
                    listOf(Color.White.copy(alpha = 0.80f), Color.White.copy(alpha = 0.56f))
                },
            start = Offset(0f, 0f),
            end = Offset(900f, 1500f),
        )
    }
}

/** Specular edge: bright highlight at the top-left, fading to a quiet bottom-right. */
@Composable
internal fun glassEdgeBrush(): Brush {
    val dark = isDarkScheme()
    return Brush.linearGradient(
        colors =
            if (dark) {
                listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.05f))
            } else {
                listOf(Color.White.copy(alpha = 1f), Color.White.copy(alpha = 0.30f))
            },
        start = Offset(0f, 0f),
        end = Offset(900f, 1200f),
    )
}

/** Frosted card surface: soft shadow, translucent fill, lit gradient border. */
@Composable
fun Modifier.glass(
    shape: Shape? = null,
    elevation: Dp = 12.dp,
    strong: Boolean = false,
): Modifier {
    val s = shape ?: MaterialTheme.shapes.large
    val dark = isDarkScheme()
    val shadowTone = if (dark) Color.Black else Color(0xFF1B2A55)
    return this
        .shadow(
            elevation = elevation,
            shape = s,
            clip = false,
            ambientColor = shadowTone.copy(alpha = if (dark) 0.55f else 0.14f),
            spotColor = shadowTone.copy(alpha = if (dark) 0.45f else 0.18f),
        ).clip(s)
        .background(glassFillBrush(strong), s)
        .border(1.dp, glassEdgeBrush(), s)
}

/** Inset translucent field used inside glass cards (chips, inputs, selectors). */
@Composable
fun Modifier.glassField(shape: Shape? = null): Modifier {
    val s = shape ?: MaterialTheme.shapes.small
    val dark = isDarkScheme()
    val fill = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.62f)
    return this
        .clip(s)
        .background(fill, s)
        .border(1.dp, MaterialTheme.colorScheme.hairline, s)
}

/** Secondary action on glass: translucent fill, lit edge, quiet weight. */
@Composable
fun Modifier.glassButtonModifier(
    shape: Shape,
    enabled: Boolean,
    borderColor: Color? = null,
): Modifier {
    val dark = isDarkScheme()
    val fill =
        if (dark) {
            Color.White.copy(alpha = 0.10f)
        } else {
            Color.White.copy(alpha = 0.72f)
        }
    val shadowTone = if (dark) Color.Black else Color(0xFF1B2A55)
    val base =
        this.shadow(
            elevation = 3.dp,
            shape = shape,
            clip = false,
            ambientColor = shadowTone.copy(alpha = if (dark) 0.35f else 0.10f),
            spotColor = shadowTone.copy(alpha = if (dark) 0.30f else 0.12f),
        ).clip(shape)
            .background(fill, shape)
    val edged =
        if (borderColor != null) {
            base.border(1.dp, borderColor, shape)
        } else {
            base.border(1.dp, glassEdgeBrush(), shape)
        }
    return edged.alpha(if (enabled) 1f else 0.45f)
}

/** Primary action on glass: blue gradient with a top sheen and a soft glow. */
@Composable
fun Modifier.primaryButtonModifier(
    shape: Shape,
    enabled: Boolean,
): Modifier {
    val scheme = MaterialTheme.colorScheme
    val top = androidx.compose.ui.graphics.lerp(scheme.primary, Color.White, 0.24f)
    val bottom = androidx.compose.ui.graphics.lerp(scheme.primary, Color.Black, 0.10f)
    val brush = Brush.verticalGradient(listOf(top, bottom))
    val sheen =
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.04f)),
        )
    return this.shadow(
        elevation = 8.dp,
        shape = shape,
        clip = false,
        ambientColor = scheme.primary.copy(alpha = 0.30f),
        spotColor = scheme.primary.copy(alpha = 0.42f),
    ).clip(shape)
        .background(brush, shape)
        .border(1.dp, sheen, shape)
        .alpha(if (enabled) 1f else 0.45f)
}

/** Tinted glass button for repeated in-card actions (keeps one solid primary per screen). */
@Composable
fun TonalGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonShape,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val fill = scheme.primaryContainer.copy(alpha = if (isDarkScheme()) 0.85f else 0.9f)
    M3Button(
        onClick = onClick,
        modifier =
            modifier
                .shadow(
                    elevation = 3.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = scheme.primary.copy(alpha = 0.18f),
                    spotColor = scheme.primary.copy(alpha = 0.22f),
                ).clip(shape)
                .background(fill, shape)
                .border(1.dp, scheme.primary.copy(alpha = 0.28f), shape)
                .alpha(if (enabled) 1f else 0.45f),
        enabled = enabled,
        shape = shape,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = scheme.onPrimaryContainer,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = scheme.onPrimaryContainer.copy(alpha = 0.6f),
            ),
        contentPadding = contentPadding,
        content = content,
    )
}
