package com.moratv.glass

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Compose ports of Gen TV OS glass widgets (tv.gen.os.glass.GlassPanel, AppTile, ui.PillRow).
 * The visuals mirror the View/Canvas renderer while staying inside the launcher's Compose tree.
 */

private val GenTvFocusSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 380f)
private val GenTvRowSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 430f)

private fun genWhite(alpha: Float): Color = Color.White.copy(alpha = alpha.coerceIn(0f, 1f))

/** Focus treatment used by Gen TV app tiles. */
enum class GenTvFocusStyle { LIFT, RING, GLOW }

/**
 * Port of Gen TV's GlassPanel: a rounded slab of liquid glass with a dark/light tint, soft top
 * gleam, gradient rim and an optional "lit" white fill when focused. Pass a [GlassBackdrop]
 * layer to sample and refract the live launcher background; pass null for a standalone slab.
 */
@Composable
fun GenTvGlassPanel(
    backdrop: GraphicsLayer?,
    modifier: Modifier = Modifier,
    radius: Dp = 28.dp,
    focused: Boolean = false,
    lit: Float = 0f,
    light: Boolean = false,
    tint: Color? = null,
    style: GlassStyle? = null,
    showEdge: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val focus by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = GenTvFocusSpring,
        label = "genTvPanelFocus",
    )
    val fill = lit.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(radius)
    var position by remember { mutableStateOf(Offset.Zero) }
    val baseTint = tint ?: if (light) Color.White.copy(alpha = 0.38f) else Color.Black.copy(alpha = 0.22f)
    val glassStyle = remember(style, radius, baseTint, light) {
        style?.copy(cornerRadius = radius, tint = tint ?: style.tint) ?: GlassStyle(
            cornerRadius = radius,
            tint = baseTint,
            edge = Color.Transparent,
            focusedEdge = Color.Transparent,
            blurRadius = 30.dp,
            refraction = 0.045f,
            depth = 28.dp,
            dispersion = 0.50f,
            saturation = 1.25f,
            brightness = 0.04f,
        )
    }
    val edgeBrush = if (style != null) {
        SolidColor(lerpColor(style.edge, style.focusedEdge, focus))
    } else {
        Brush.linearGradient(
            colors = listOf(
                genWhite(0.22f + 0.40f * focus),
                genWhite(0.06f + 0.12f * focus),
            )
        )
    }
    val gleam = Brush.linearGradient(
        colors = listOf(
            genWhite((if (light) 0.45f else 0.14f) + 0.06f * focus),
            Color.Transparent,
            Color.Black.copy(alpha = if (light) 0f else 0.18f),
        )
    )

    Box(
        modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            .graphicsLayerCompat(focus)
            .clip(shape)
    ) {
        if (backdrop != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .glassBackdropLayer(backdrop = backdrop, position = position, style = glassStyle, focus = focus)
            )
        } else {
            val fallback = if (style == null) {
                if (light) Color(0xF2F1F2F5) else Color(0xE61A1C20)
            } else {
                glassStyle.tint
            }
            Box(
                Modifier
                    .matchParentSize()
                    .background(fallback)
            )
        }
        Box(Modifier.matchParentSize().background(gleam))
        if (fill > 0.001f) {
            Box(Modifier.matchParentSize().background(Color.White.copy(alpha = 0.90f * fill)))
        }
        content()
        if (showEdge) {
            Box(Modifier.matchParentSize().border(1.5.dp, edgeBrush, shape))
        }
    }
}

/**
 * Port of Gen TV's AppTile glass treatment: lifts and brightens the rim on focus, adds a diagonal
 * sheen, and supports the lift / ring / glow focus styles from Gen TV settings.
 */
@Composable
fun GenTvGlassTile(
    modifier: Modifier = Modifier,
    backdrop: GraphicsLayer? = null,
    focused: Boolean = false,
    radius: Dp = 18.dp,
    accent: Color = Color.White,
    focusStyle: GenTvFocusStyle = GenTvFocusStyle.LIFT,
    style: GlassStyle? = null,
    showEdge: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val focus by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = GenTvFocusSpring,
        label = "genTvTileFocus",
    )
    val shape = RoundedCornerShape(radius)
    var position by remember { mutableStateOf(Offset.Zero) }
    val glassStyle = remember(style, radius) {
        style?.copy(cornerRadius = radius, edge = Color.Transparent, focusedEdge = Color.Transparent) ?: GlassStyle(
            cornerRadius = radius,
            tint = Color.White.copy(alpha = 0.10f),
            edge = Color.Transparent,
            focusedEdge = Color.Transparent,
            blurRadius = 24.dp,
            refraction = 0.035f,
            depth = 20.dp,
            dispersion = 0.38f,
            saturation = 1.18f,
            brightness = 0.03f,
        )
    }
    val edge = Brush.linearGradient(
        colors = listOf(
            genWhite(0.22f + 0.40f * focus),
            genWhite(0.06f + 0.12f * focus),
        )
    )
    val focusRingColor = style?.focusedEdge

    Box(
        modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            .drawBehind {
                if (focusStyle == GenTvFocusStyle.GLOW && focus > 0.02f) {
                    val pad = 5.dp.toPx()
                    drawRoundRect(
                        color = accent.copy(alpha = 0.55f * focus),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2, size.height + pad * 2),
                        cornerRadius = CornerRadius(radius.toPx() + pad, radius.toPx() + pad),
                        style = Stroke(width = 7.dp.toPx()),
                    )
                }
            }
            .graphicsLayerCompat(focus, lift = focusStyle != GenTvFocusStyle.LIFT)
            .clip(shape)
    ) {
        if (backdrop != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .glassBackdropLayer(backdrop = backdrop, position = position, style = glassStyle, focus = focus)
            )
        }
        content()
        if (focus > 0.02f) {
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        drawRect(
                            Brush.linearGradient(
                                colors = listOf(
                                    genWhite(0.30f * focus),
                                    genWhite(0.05f * focus),
                                    Color.Transparent,
                                ),
                                start = Offset(size.width * 0.18f, 0f),
                                end = Offset(size.width * 0.73f, size.height),
                            )
                        )
                    }
            )
        }
        if (showEdge) {
            Box(Modifier.matchParentSize().border(1.5.dp, edge, shape))
        }
        if (focusRingColor != null && focusRingColor.alpha > 0f && focus > 0.02f) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(2.dp, focusRingColor.copy(alpha = focusRingColor.alpha * focus), shape)
            )
        }
        if (focusStyle == GenTvFocusStyle.RING && focus > 0.02f) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(3.dp, genWhite(focus).copy(alpha = focus.coerceIn(0f, 1f)), RoundedCornerShape(radius + 3.dp))
            )
        }
    }
}

/**
 * Port of Gen TV's PillRow: a translucent glass capsule that turns solid white with dark ink when
 * focused. Supports leading/trailing slots, subtitle, value, stepper arrows, chevron and check.
 */
@Composable
fun GenTvPillRow(
    title: String,
    modifier: Modifier = Modifier,
    value: String = "",
    subtitle: String? = null,
    checked: Boolean? = null,
    chevron: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    light: Boolean = false,
    stepper: Boolean = false,
    radius: Dp = 14.dp,
    onStep: ((Int) -> Unit)? = null,
    leadingIcon: (@Composable (ink: Color, focused: Boolean) -> Unit)? = null,
    trailing: (@Composable (ink: Color, focused: Boolean) -> Unit)? = null,
    onFocus: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val focus by animateFloatAsState(
        targetValue = if (enabled && focused) 1f else 0f,
        animationSpec = GenTvRowSpring,
        label = "genTvPillFocus",
    )
    val active = enabled && focused
    val ink = when {
        !enabled -> if (light) Color.Black.copy(alpha = 0.38f) else genWhite(0.38f)
        destructive -> lerpColor(
            if (light) Color(0xFFD3261D) else Color(0xFFFF6B62),
            Color(0xFFD3261D),
            focus,
        )
        else -> lerpColor(
            if (light) Color(0xFF0B0C0E) else Color(0xFFF4F5F7),
            Color(0xFF0B0C0E),
            focus,
        )
    }
    val softInk = if (destructive) ink.copy(alpha = 0.78f) else lerpColor(
        if (light) Color.Black.copy(alpha = 0.50f) else genWhite(0.55f),
        Color.Black.copy(alpha = 0.62f),
        focus,
    )
    val fill = lerpColor(
        if (light) Color.White.copy(alpha = 0.50f) else genWhite(0.10f),
        Color.White,
        focus * 0.94f,
    )
    val shape = RoundedCornerShape(radius)
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                onFocus?.invoke(it.isFocused)
            }
            .then(
                if (enabled && stepper && onStep != null) {
                    Modifier.onPreviewKeyEvent { e: KeyEvent ->
                        val step = when (e.key) {
                            Key.DirectionLeft -> -1
                            Key.DirectionRight -> 1
                            else -> 0
                        }
                        if (e.type == KeyEventType.KeyDown && step != 0) {
                            onStep(step)
                            true
                        } else false
                    }
                } else Modifier
            )
            .graphicsLayerCompat(focus, row = true)
            .clip(shape)
            .background(fill, shape)
            .then(
                if (enabled) {
                    Modifier
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                        ) {
                            if (stepper && onStep != null) onStep(1) else onClick()
                        }
                        .focusable(interactionSource = interaction)
                } else Modifier
            )
            .padding(
                horizontal = 18.dp,
                vertical = if (subtitle.isNullOrEmpty()) 11.dp else 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        if (leadingIcon != null) {
            leadingIcon(ink, active)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(Modifier.size(3.dp))
                Text(
                    subtitle,
                    color = softInk,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            Text(
                if (active && stepper) "‹  $value  ›" else value,
                color = softInk,
                fontSize = 12.sp,
                fontWeight = if (active && stepper) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing(ink, active)
        }
        if (checked == true) {
            Spacer(Modifier.width(10.dp))
            GenTvCheck(ink)
        }
        if (chevron) {
            Spacer(Modifier.width(10.dp))
            GenTvChevron(softInk)
        }
    }
}

@Composable
private fun GenTvCheck(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val p = Path().apply {
            moveTo(size.width * 0.16f, size.height * 0.54f)
            lineTo(size.width * 0.42f, size.height * 0.78f)
            lineTo(size.width * 0.86f, size.height * 0.24f)
        }
        drawPath(
            p,
            color = color,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun GenTvChevron(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val p = Path().apply {
            moveTo(size.width * 0.30f, size.height * 0.18f)
            lineTo(size.width * 0.72f, size.height * 0.50f)
            lineTo(size.width * 0.30f, size.height * 0.82f)
        }
        drawPath(
            p,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color {
    val f = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * f,
        green = a.green + (b.green - a.green) * f,
        blue = a.blue + (b.blue - a.blue) * f,
        alpha = a.alpha + (b.alpha - a.alpha) * f,
    )
}

/** Keeps the Gen TV lift/shadow while avoiding deprecated animation APIs. */
private fun Modifier.graphicsLayerCompat(focus: Float, row: Boolean = false, lift: Boolean = false): Modifier =
    this.graphicsLayer {
        if (row) {
            scaleX = 1f + 0.006f * focus
            scaleY = 1f + 0.030f * focus
        } else {
            val amount = if (lift) focus * 0.6f else focus
            scaleX = 1f + 0.035f * amount
            scaleY = 1f + 0.035f * amount
        }
    }
