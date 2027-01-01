package com.moratv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.moratv.glass.GlassBackdropBlur
import com.moratv.glass.GlassStyle

@Composable
internal fun ClassicSurface(
    modifier: Modifier,
    radius: Dp,
    style: GlassStyle?,
    focused: Boolean = false,
    shape: Shape = RoundedCornerShape(radius),
    showEdge: Boolean = true,
    contrastFocus: Boolean = false,
    backdrop: GraphicsLayer? = null,
    blurBackdrop: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val surfaceStyle = style ?: GlassStyle()
    val clippedModifier = modifier.clip(shape)
    Box(clippedModifier.background(surfaceStyle.tint, shape)) {
        if (blurBackdrop && backdrop != null) {
            GlassBackdropBlur(
                backdrop = backdrop,
                modifier = Modifier.matchParentSize(),
                blurRadius = surfaceStyle.blurRadius,
                shape = shape,
            )
        }
        content()
        if (focused && contrastFocus) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(4.dp, Color(0xFF090C12), shape),
            )
        }
        if (showEdge || focused) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(
                        width = if (focused) 1.5.dp else 1.dp,
                        color = if (focused) surfaceStyle.focusedEdge else surfaceStyle.edge,
                        shape = shape,
                    ),
            )
        }
    }
}

@Composable
internal fun HomeClassicSurface(
    backdrop: GraphicsLayer,
    modifier: Modifier,
    radius: Dp,
    style: GlassStyle,
    focused: Boolean = false,
    shape: Shape = RoundedCornerShape(radius),
    showEdge: Boolean = true,
    contrastFocus: Boolean = false,
    blurBackdrop: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    ClassicSurface(
        modifier = modifier,
        radius = radius,
        style = style,
        focused = focused,
        shape = shape,
        showEdge = showEdge,
        contrastFocus = contrastFocus,
        backdrop = backdrop,
        blurBackdrop = blurBackdrop,
        content = content,
    )
}