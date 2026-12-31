package com.terry2010.retrovid.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun isDarkScheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** One radial light pool of the mesh backdrop, positioned in fractions of the full window. */
data class BackdropPool(
    val cx: Float,
    val cy: Float,
    val radius: Float,
    val color: Color,
    val alpha: Float,
)

data class BackdropSpec(
    val base: Color,
    val pools: List<BackdropPool>,
)

/** Full-window backdrop size, so overlay slices (sticky headers) can redraw the same scene. */
val LocalBackdropRoot = staticCompositionLocalOf { Size.Zero }

@Composable
fun backdropSpec(): BackdropSpec {
    val dark = isDarkScheme()
    return if (dark) {
        BackdropSpec(
            base = Color(0xFF070B15),
            pools =
                listOf(
                    BackdropPool(0.08f, 0.08f, 0.95f, Color(0xFF2C4DFF), 0.42f),
                    BackdropPool(0.98f, 0.26f, 0.85f, Color(0xFF7A3BFF), 0.30f),
                    BackdropPool(0.06f, 0.82f, 0.85f, Color(0xFF0B7F8C), 0.30f),
                    BackdropPool(0.94f, 0.95f, 0.75f, Color(0xFF9A4A1F), 0.16f),
                ),
        )
    } else {
        BackdropSpec(
            base = Color(0xFFECEFF6),
            pools =
                listOf(
                    BackdropPool(0.08f, 0.08f, 0.90f, Color(0xFF5B7CFF), 0.32f),
                    BackdropPool(0.98f, 0.24f, 0.80f, Color(0xFFB18CFF), 0.26f),
                    BackdropPool(0.04f, 0.78f, 0.80f, Color(0xFF58CFE0), 0.22f),
                    BackdropPool(0.96f, 0.94f, 0.75f, Color(0xFFFFB68A), 0.24f),
                    BackdropPool(0.5f, 0.45f, 0.85f, Color.White, 0.28f),
                ),
        )
    }
}

/** Paints [spec] into a canvas region of [canvas] size at the current draw origin. */
fun DrawScope.drawBackdrop(
    spec: BackdropSpec,
    canvas: Size,
) {
    drawRect(spec.base, size = canvas)
    for (p in spec.pools) {
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(p.color.copy(alpha = p.alpha), p.color.copy(alpha = 0f)),
                    center = Offset(canvas.width * p.cx, canvas.height * p.cy),
                    radius = canvas.width * p.radius,
                ),
            size = canvas,
        )
    }
}

/** Paints the slice of the window backdrop that sits at [yInRoot] under this element. */
fun DrawScope.drawBackdropSlice(
    spec: BackdropSpec,
    root: Size,
    yInRoot: Float,
) {
    if (root == Size.Zero) return
    clipRect {
        translate(top = -yInRoot) { drawBackdrop(spec, root) }
    }
}

/**
 * Soft mesh backdrop: a neutral base with four low-saturation radial light
 * pools. Glass surfaces above it pick up the tint and read as layered depth
 * instead of flat white rectangles, without turning the screen into neon.
 */
@Composable
fun AppBackdrop(modifier: Modifier = Modifier) {
    val spec = backdropSpec()
    Canvas(modifier = modifier.fillMaxSize()) { drawBackdrop(spec, size) }
}

/** Frosted card body: clear white, barely tinted from top to bottom (Apple clear material). */
@Composable
internal fun glassFillBrush(strong: Boolean = false): Brush {
    val dark = isDarkScheme()
    return if (dark) {
        Brush.verticalGradient(
            colors =
                if (strong) {
                    listOf(Color(0xFF1E2738), Color(0xFF131A27))
                } else {
                    listOf(Color(0xFF232D3F).copy(alpha = 0.74f), Color(0xFF161D2B).copy(alpha = 0.66f))
                },
            startY = 0f,
            endY = 1200f,
        )
    } else {
        Brush.verticalGradient(
            colors =
                if (strong) {
                    listOf(Color(0xFFFCFDFF), Color(0xFFF7F9FD))
                } else {
                    listOf(Color.White.copy(alpha = 0.76f), Color.White.copy(alpha = 0.62f))
                },
            startY = 0f,
            endY = 1200f,
        )
    }
}

/** Thin clear-material rim: bright top edge fading to a quiet lower edge. */
@Composable
internal fun glassEdgeBrush(): Brush {
    val dark = isDarkScheme()
    return Brush.verticalGradient(
        colors =
            if (dark) {
                listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f))
            } else {
                listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.42f))
            },
        startY = 0f,
        endY = 1200f,
    )
}

/** Frosted card surface: soft diffuse shadow, translucent fill, thin glass rim. */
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
            ambientColor = shadowTone.copy(alpha = if (dark) 0.55f else 0.12f),
            spotColor = shadowTone.copy(alpha = if (dark) 0.45f else 0.16f),
        ).clip(s)
        .background(glassFillBrush(strong), s)
        .border(1.dp, glassEdgeBrush(), s)
}

/**
 * Apple-style liquid glass shell for floating chrome: clear frosted body, a
 * bright rim and a soft radial specular bloom — no bevel-like gradient bands.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape? = null,
    elevation: Dp = 22.dp,
): Modifier {
    val s = shape ?: RoundedCornerShape(28.dp)
    val dark = isDarkScheme()
    val fill =
        if (dark) {
            Color(0xFF1A2231)
        } else {
            Color(0xFFFAFBFE)
        }
    val shadowTone = if (dark) Color.Black else Color(0xFF16264A)
    val rim =
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (dark) 0.30f else 0.95f),
                Color.White.copy(alpha = if (dark) 0.05f else 0.45f),
            ),
        )
    return this
        .shadow(
            elevation = elevation,
            shape = s,
            clip = false,
            ambientColor = shadowTone.copy(alpha = if (dark) 0.60f else 0.20f),
            spotColor = shadowTone.copy(alpha = if (dark) 0.45f else 0.24f),
        ).clip(s)
        .background(fill, s)
        .drawBehind {
            // Specular bloom from the top-left, like light catching curved glass.
            drawRect(
                Brush.radialGradient(
                    colors =
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.16f else 0.75f),
                            Color.Transparent,
                        ),
                    center = Offset(size.width * 0.14f, -size.height * 0.35f),
                    radius = size.width * 0.58f,
                ),
            )
        }.border(1.dp, rim, s)
}

/** Clear recessed field inside glass cards: flat soft-grey material, hairline rim. */
@Composable
fun Modifier.glassField(shape: Shape? = null): Modifier {
    val s = shape ?: MaterialTheme.shapes.small
    val dark = isDarkScheme()
    val fill = if (dark) Color.White.copy(alpha = 0.07f) else Color(0xFFF0F2F7)
    val edge = if (dark) Color.White.copy(alpha = 0.14f) else Color(0xFFD5DBE4)
    return this
        .clip(s)
        .background(fill, s)
        .border(1.dp, edge, s)
}

/** Secondary action: clear glass pill — flat translucent fill, bright rim, soft shadow. */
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
            Color(0xFFF8FAFE).copy(alpha = 0.94f)
        }
    val shadowTone = if (dark) Color.Black else Color(0xFF1B2A55)
    val base =
        this.shadow(
            elevation = 4.dp,
            shape = shape,
            clip = false,
            ambientColor = shadowTone.copy(alpha = if (dark) 0.38f else 0.12f),
            spotColor = shadowTone.copy(alpha = if (dark) 0.32f else 0.14f),
        ).clip(shape)
            .background(fill, shape)
    val edged =
        if (borderColor != null) {
            base.border(1.dp, borderColor, shape)
        } else {
            base.border(
                1.dp,
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.24f else 0.98f),
                        if (dark) Color.White.copy(alpha = 0.07f) else Color(0xFFD4DCE8),
                    ),
                ),
                shape,
            )
        }
    return edged.alpha(if (enabled) 1f else 0.45f)
}

/** Primary action: solid blue with a faint top light and a soft blue shadow. */
@Composable
fun Modifier.primaryButtonModifier(
    shape: Shape,
    enabled: Boolean,
): Modifier {
    val scheme = MaterialTheme.colorScheme
    val sheen =
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.02f)),
        )
    return this.shadow(
        elevation = 6.dp,
        shape = shape,
        clip = false,
        ambientColor = scheme.primary.copy(alpha = 0.26f),
        spotColor = scheme.primary.copy(alpha = 0.34f),
    ).clip(shape)
        .background(scheme.primary, shape)
        .background(sheen, shape)
        .border(1.dp, Color.White.copy(alpha = 0.24f), shape)
        .alpha(if (enabled) 1f else 0.45f)
}

/**
 * Compact tinted glass button for repeated in-card actions. Built without the
 * M3 40dp minimum height so the label hugs the pill instead of floating in
 * vertical padding. Flat clear tint (Apple tinted fill), no bevel gradient.
 */
@Composable
fun TonalGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonShape,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val fill = scheme.primary.copy(alpha = if (dark) 0.24f else 0.11f)
    val edge = scheme.primary.copy(alpha = if (dark) 0.30f else 0.20f)
    val labelStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp)
    CompositionLocalProvider(LocalTextStyle provides labelStyle) {
        Row(
            modifier =
                modifier
                    .heightIn(min = 30.dp)
                    .clip(shape)
                    .background(fill, shape)
                    .border(1.dp, edge, shape)
                    .semantics { role = Role.Button }
                    .then(
                        if (enabled) {
                            Modifier.clickable(role = Role.Button, onClick = onClick)
                        } else {
                            Modifier
                        },
                    ).padding(contentPadding)
                    .alpha(if (enabled) 1f else 0.5f),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
