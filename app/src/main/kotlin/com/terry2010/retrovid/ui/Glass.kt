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

/**
 * Liquid glass shell for floating chrome (bottom dock, rail): deeper shadow,
 * glossy multi-stop body, top specular bloom and a bright-to-quiet rim.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape? = null,
    elevation: Dp = 26.dp,
): Modifier {
    val s = shape ?: RoundedCornerShape(28.dp)
    val dark = isDarkScheme()
    val fill =
        Brush.verticalGradient(
            listOf(
                if (dark) Color(0xFF303C54) else Color(0xFFFEFEFF),
                if (dark) Color(0xFF1B2434) else Color(0xFFF6F8FE),
                if (dark) Color(0xFF111827) else Color(0xFFE6ECF8),
            ),
        )
    val shadowTone = if (dark) Color.Black else Color(0xFF1E3363)
    val rim =
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (dark) 0.42f else 1f),
                Color.White.copy(alpha = if (dark) 0.06f else 0.26f),
            ),
        )
    return this
        .shadow(
            elevation = elevation,
            shape = s,
            clip = false,
            ambientColor = shadowTone.copy(alpha = if (dark) 0.62f else 0.24f),
            spotColor = Color(0xFF3D63D9).copy(alpha = if (dark) 0.40f else 0.30f),
        ).clip(s)
        .background(fill, s)
        .drawBehind {
            drawRect(
                Brush.radialGradient(
                    colors =
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.18f else 0.85f),
                            Color.Transparent,
                        ),
                    center = Offset(size.width * 0.16f, -size.height * 0.15f),
                    radius = size.width * 0.62f,
                ),
            )
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Transparent, shadowTone.copy(alpha = if (dark) 0.22f else 0.05f)),
                    startY = size.height * 0.55f,
                    endY = size.height,
                ),
            )
        }.border(1.dp, rim, s)
}

/** Inset recessed field used inside glass cards (chips, inputs, selectors). */
@Composable
fun Modifier.glassField(shape: Shape? = null): Modifier {
    val s = shape ?: MaterialTheme.shapes.small
    val dark = isDarkScheme()
    val fill =
        if (dark) {
            Brush.verticalGradient(listOf(Color(0xFF1A2230), Color(0xFF232D3F)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFE9EDF5), Color(0xFFF8FAFD)))
        }
    val edge = if (dark) Color.White.copy(alpha = 0.14f) else Color(0xFFCFD7E3)
    return this
        .clip(s)
        .background(fill, s)
        .border(1.dp, edge, s)
}

/** Secondary action on glass: raised white glass with a crisp rim and soft shadow. */
@Composable
fun Modifier.glassButtonModifier(
    shape: Shape,
    enabled: Boolean,
    borderColor: Color? = null,
): Modifier {
    val dark = isDarkScheme()
    val fill =
        if (dark) {
            Brush.verticalGradient(listOf(Color(0xFF2E3A4E), Color(0xFF1B2332)))
        } else {
            Brush.verticalGradient(listOf(Color.White, Color(0xFFEDF1F8)))
        }
    val shadowTone = if (dark) Color.Black else Color(0xFF1B2A55)
    val rim =
        if (borderColor != null) {
            borderColor
        } else {
            null
        }
    val base =
        this.shadow(
            elevation = 5.dp,
            shape = shape,
            clip = false,
            ambientColor = shadowTone.copy(alpha = if (dark) 0.40f else 0.14f),
            spotColor = shadowTone.copy(alpha = if (dark) 0.34f else 0.16f),
        ).clip(shape)
            .background(fill, shape)
    val edged =
        if (rim != null) {
            base.border(1.dp, rim, shape)
        } else {
            base.border(
                1.dp,
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.26f else 1f),
                        if (dark) Color.White.copy(alpha = 0.06f) else Color(0xFFC9D3E2),
                    ),
                ),
                shape,
            )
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

/**
 * Compact tinted glass button for repeated in-card actions. Built without the
 * M3 40dp minimum height so the label hugs the pill instead of floating in
 * vertical padding.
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
    val fill =
        if (dark) {
            Brush.verticalGradient(listOf(Color(0xFF27407F), Color(0xFF1C2E5C)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFE9EEFF), Color(0xFFDCE5FF)))
        }
    val labelStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp)
    CompositionLocalProvider(LocalTextStyle provides labelStyle) {
        Row(
            modifier =
                modifier
                    .heightIn(min = 30.dp)
                    .shadow(
                        elevation = 4.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = scheme.primary.copy(alpha = 0.24f),
                        spotColor = scheme.primary.copy(alpha = 0.30f),
                    ).clip(shape)
                    .background(fill, shape)
                    .border(
                        1.dp,
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (dark) 0.26f else 0.85f),
                                scheme.primary.copy(alpha = 0.22f),
                            ),
                        ),
                        shape,
                    ).semantics { role = Role.Button }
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
