package com.moratv.glass

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

data class GlassStyle(
    val tint: Color = Color(0x33FFFFFF),
    val edge: Color = Color(0x47FFFFFF),
    val focusedEdge: Color = Color(0xCCF2C94C),
    val blurRadius: Dp = 30.dp,
    val cornerRadius: Dp = 24.dp,
)

@Composable
fun GlassBackdrop(
    backdrop: GraphicsLayer,
    modifier: Modifier = Modifier,
    capture: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.drawWithContent {
            if (capture) {
                backdrop.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop)
            } else {
                drawContent()
            }
        },
        content = content,
    )
}

@Composable
fun rememberGlassBackdrop(): GraphicsLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()

@Composable
fun GlassBackdropBlur(
    backdrop: GraphicsLayer?,
    modifier: Modifier = Modifier,
    blurRadius: Dp = 24.dp,
    shape: Shape = RoundedCornerShape(24.dp),
) {
    var position by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val density = LocalDensity.current
    val blurEffect = remember(blurRadius, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blur = with(density) { blurRadius.toPx().coerceAtLeast(0.1f) }
            RenderEffect.createBlurEffect(
                blur,
                blur,
                Shader.TileMode.CLAMP,
            ).asComposeRenderEffect()
        } else {
            null
        }
    }
    Box(
        modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            .clip(shape)
    ) {
        if (backdrop != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        this.shape = shape
                        clip = true
                        if (blurEffect != null) renderEffect = blurEffect
                    }
                    .drawWithContent {
                        val drawBackdrop = {
                            drawIntoCanvas { canvas ->
                                val nativeCanvas = canvas.nativeCanvas
                                val checkpoint = nativeCanvas.save()
                                nativeCanvas.translate(-position.x, -position.y)
                                drawLayer(backdrop)
                                nativeCanvas.restoreToCount(checkpoint)
                            }
                        }
                        when (val outline = shape.createOutline(size, layoutDirection, this)) {
                            is androidx.compose.ui.graphics.Outline.Rectangle -> clipRect(
                                left = outline.rect.left,
                                top = outline.rect.top,
                                right = outline.rect.right,
                                bottom = outline.rect.bottom,
                            ) { drawBackdrop() }
                            is androidx.compose.ui.graphics.Outline.Rounded -> {
                                val p = androidx.compose.ui.graphics.Path().apply { addRoundRect(outline.roundRect) }
                                clipPath(p) { drawBackdrop() }
                            }
                            is androidx.compose.ui.graphics.Outline.Generic -> clipPath(outline.path) { drawBackdrop() }
                        }
                    }
            )
        }
    }
}