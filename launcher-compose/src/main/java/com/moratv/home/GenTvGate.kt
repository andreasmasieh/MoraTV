package com.moratv.home

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.unit.Dp
import com.moratv.glass.GlassSurface
import com.moratv.glass.GlassStyle
import com.moratv.glass.GenTvGlassPanel
import com.moratv.glass.GenTvGlassTile

/**
 * Theme gate for the Gen TV OS glass widgets: they are used only in the Frosted Glass theme.
 * Classic and Liquid Glass keep the original GlassSurface styling (and GlowingRimGlassCard
 * where the original tiles used it).
 *
 * [GenTvOrSurface] routes a surface to [GenTvGlassPanel] when `V.isFrosted()` is true and to
 * the original [GlassSurface] call (with the same style/shape arguments) otherwise.
 */
@Composable
internal fun GenTvOrSurface(
    backdrop: GraphicsLayer?,
    radius: Dp,
    style: GlassStyle?,
    focused: Boolean = false,
    shape: Shape? = null,
    modifier: Modifier = Modifier,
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
