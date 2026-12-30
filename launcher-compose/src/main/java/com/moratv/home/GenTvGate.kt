package com.moratv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.moratv.glass.GlassSurface
import com.moratv.glass.GlassStyle
import com.moratv.glass.GenTvGlassPanel
import com.moratv.glass.GenTvGlassTile

/**
 * Theme gate for the Gen TV OS glass widgets: they are used only in the Frosted Glass theme.
 * Liquid Glass keeps the original GlassSurface styling, while Classic can opt into a flat surface
 * for pills; GlowingRimGlassCard remains in use where the original tiles used it.
 *
 * [GenTvOrSurface] routes a surface to [GenTvGlassPanel] when `V.isFrosted()` is true, to a simple
 * flat surface for opted-in Classic components, and to [GlassSurface] otherwise.
 */
@Composable
internal fun GenTvOrSurface(
    backdrop: GraphicsLayer?,
    radius: Dp,
    style: GlassStyle?,
    focused: Boolean = false,
    shape: Shape? = null,
    modifier: Modifier = Modifier,
    flatClassic: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    if (V.isFrosted()) {
        GenTvGlassPanel(
            backdrop = backdrop,
            radius = radius,
            focused = focused,
            style = style,
            modifier = modifier,
            content = content,
        )
    } else if (flatClassic && !V.isLiquid) {
        val surfaceShape = shape ?: RoundedCornerShape(radius)
        val surfaceStyle = style ?: GlassStyle()
        Box(
            modifier
                .clip(surfaceShape)
                .background(surfaceStyle.tint, surfaceShape)
                .border(
                    width = if (focused) 1.5.dp else 1.dp,
                    color = if (focused) surfaceStyle.focusedEdge else surfaceStyle.edge,
                    shape = surfaceShape,
                ),
            content = content,
        )
    } else if (shape != null) {
        GlassSurface(
            backdrop = backdrop,
            style = style ?: GlassStyle(),
            focused = focused,
            shape = shape,
            modifier = modifier,
            content = content,
        )
    } else {
        GlassSurface(
            backdrop = backdrop,
            style = style ?: GlassStyle(),
            focused = focused,
            modifier = modifier,
            content = content,
        )
    }
}

/**
 * Theme gate for Gen TV app tiles: [GenTvGlassTile] only in the Frosted Glass theme; otherwise
 * the original [GlassSurface] call is used (tiles that originally used [com.moratv.glass.GlowingRimGlassCard]
 * were never converted and keep their own styling).
 */
@Composable
internal fun GenTvOrTile(
    backdrop: GraphicsLayer?,
    radius: Dp,
    style: GlassStyle?,
    focused: Boolean = false,
    showEdge: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    if (V.isFrosted()) {
        GenTvGlassTile(
            backdrop = backdrop,
            radius = radius,
            focused = focused,
            style = style,
            showEdge = showEdge,
            modifier = modifier,
            content = content,
        )
    } else {
        GlassSurface(
            backdrop = backdrop,
            style = style ?: GlassStyle(),
            focused = focused,
            modifier = modifier,
            content = content,
        )
    }
}
