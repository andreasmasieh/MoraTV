package com.moratv.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Captures the content behind a glass surface so the surface can sample it.
 *
 * Place this around the home background/artwork. The content is drawn once into a
 * [GraphicsLayer] which [GlassSurface] can then sample at its own screen position.
 */
@Composable
fun GlassBackdrop(
    backdrop: GraphicsLayer,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.drawWithContent {
            backdrop.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop)
        }
    ) {
        content()
    }
}

@Composable
fun rememberGlassBackdrop(): GraphicsLayer {
    return androidx.compose.ui.graphics.rememberGraphicsLayer()
}

data class GlassStyle(
    val tint: Color = Color(0x33FFFFFF),
    val edge: Color = Color(0x47FFFFFF),
    val focusedEdge: Color = Color(0xCCF2C94C),
    val blurRadius: Dp = 30.dp,
    val cornerRadius: Dp = 24.dp,
    val refraction: Float = 0.04f,
    val depth: Dp = 28.dp,
    val dispersion: Float = 0.45f,
    val saturation: Float = 1.15f,
    val brightness: Float = 0.02f,
)

@Composable
fun GlassSurface(
    backdrop: GraphicsLayer?,
    modifier: Modifier = Modifier,
    style: GlassStyle = GlassStyle(),
    focused: Boolean = false,
    shape: Shape = RoundedCornerShape(style.cornerRadius),
    content: @Composable BoxScope.() -> Unit,
) {
    val focus by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "glassFocus",
    )
    var position by remember { mutableStateOf(Offset.Zero) }
    val edge = androidx.compose.ui.graphics.lerp(style.edge, style.focusedEdge, focus)
    val tint = style.tint.copy(alpha = (style.tint.alpha + focus * 0.08f).coerceIn(0f, 1f))

    Box(
        modifier = modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            .clip(shape)
            .border(1.dp, edge, shape)
    ) {
        // Backdrop layer: blurred/refracted background only. Kept separate so foreground content stays crisp.
        Box(
            Modifier
                .matchParentSize()
                .glassBackdropLayer(backdrop = backdrop, position = position, style = style.copy(tint = tint), focus = focus)
        )
        // Foreground content is never blurred/refracted and drives the GlassSurface size.
        Box {
            content()
        }
        // Rim highlight to sell the glass edge.
        Box(
            Modifier
                .matchParentSize()
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.65f),
                            Color.White.copy(alpha = 0.12f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.22f),
                        )
                    ),
                    shape
                )
        )
    }
}

fun Modifier.glassBackdropLayer(
    backdrop: GraphicsLayer?,
    position: Offset,
    style: GlassStyle,
    focus: Float = 0f,
): Modifier = composed {
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) RuntimeShader(LIQUID_GLASS_AGSL) else null
    }
    this.graphicsLayer {
        clip = true
        if (size.width <= 0f || size.height <= 0f) return@graphicsLayer
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null -> {
                shader.setFloatUniform("size", size.width, size.height)
                shader.setFloatUniform("radius", style.cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f))
                shader.setFloatUniform("depth", style.depth.toPx().coerceAtLeast(1f))
                shader.setFloatUniform("refraction", style.refraction * minOf(size.width, size.height))
                shader.setFloatUniform("dispersion", style.dispersion)
                shader.setFloatUniform("saturation", style.saturation)
                shader.setFloatUniform("brightness", style.brightness)
                shader.setFloatUniform("edge", 1f)
                shader.setFloatUniform("pixel", 1f)
                shader.setFloatUniform("tint", style.tint.red, style.tint.green, style.tint.blue, style.tint.alpha)
                shader.setFloatUniform("spot", size.width * 0.28f, size.height * 0.28f, minOf(size.width, size.height) * 0.55f, 0.18f + focus * 0.10f)
                val blurPx = style.blurRadius.toPx().coerceAtLeast(0.1f)
                val refract = RenderEffect.createRuntimeShaderEffect(shader, "content")
                val blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                renderEffect = RenderEffect.createChainEffect(refract, blur).asComposeRenderEffect()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val blur = style.blurRadius.toPx().coerceAtLeast(0.1f)
                renderEffect = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP).asComposeRenderEffect()
            }
        }
    }.drawWithContent {
        if (backdrop != null) {
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val checkpoint = nc.save()
                nc.translate(-position.x, -position.y)
                drawLayer(backdrop)
                nc.restoreToCount(checkpoint)
            }
        }
        // The RuntimeShader applies tint; blur/fallback paths need an explicit tint.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || shader == null || backdrop == null) {
            drawRect(style.tint)
            drawRect(Color.White.copy(alpha = 0.06f))
        }
        // No drawContent(): foreground is rendered in a separate layer above.
    }
}

// Adapted from Gen TV OS ShaderLens AGSL (Gencode399/Gen-Tv-os-Lahuncher-) to Compose.
private const val LIQUID_GLASS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float depth;
uniform float refraction;
uniform float dispersion;
uniform float saturation;
uniform float brightness;
uniform float edge;
uniform float pixel;
uniform float4 tint;
uniform float4 spot;

half4 glass(float2 xy, float d, float2 n) {
    float cover = clamp(0.5 - d, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0);
    float t = clamp(1.0 + d / max(depth, 1.0), 0.0, 1.0);
    float bend = 1.0 - sqrt(max(0.0, 1.0 - t * t));
    float2 shift = -n * bend * refraction;

    half3 c = content.eval(xy + shift).rgb;
    if (bend > 0.02) {
        if (dispersion > 0.0) {
            float2 k = shift * dispersion * 0.35;
            c.r = content.eval(xy + shift + k).r;
            c.b = content.eval(xy + shift - k).b;
        }
        float grazing = t * t * t * t;
        half3 mirror = content.eval(xy + n * (depth * 0.35 - 2.0 * d)).rgb;
        c = mix(c, mirror, half(0.34 * grazing * min(edge, 1.0)));
    }
    half luma = dot(c, half3(0.2126, 0.7152, 0.0722));
    c = mix(half3(luma), c, half(saturation)) + half(brightness);
    c = mix(c, half3(tint.rgb), half(clamp(tint.a * (0.80 + 0.55 * float(luma)), 0.0, 1.0)));

    if (spot.w > 0.0) {
        float2 m = (xy - spot.xy) / spot.z;
        float near = exp(-3.0 * dot(m, m)) * spot.w;
        c += (half3(1.0) - c) * half(near * (0.13 + 0.30 * t * t * t));
    }

    float facing = dot(n, float2(-0.6228, -0.7824));
    float lit = facing * facing;
    float glow = pow(t, 6.0) * (max(facing, 0.0) * 0.30 + max(-facing, 0.0) * 0.16) * edge;
    c += (half3(1.0) - c) * half(glow);

    float line = smoothstep(-2.3 * pixel, -0.7 * pixel, d);
    half3 rim = clamp(c * 1.45 + 0.22, half3(0.0), half3(1.0));
    c = mix(c, rim, half(clamp(line * edge * (0.26 + 0.74 * lit), 0.0, 1.0)));
    float turn = smoothstep(-10.0 * pixel, -3.0 * pixel, d) * (1.0 - line);
    c *= half(1.0 - 0.16 * turn * min(edge, 1.0));

    c = clamp(c, half3(0.0), half3(1.0));
    return half4(c * half(cover), half(cover));
}

half4 main(float2 xy) {
    float2 halfSize = size * 0.5;
    float2 p = xy - halfSize;
    float r = min(radius, min(halfSize.x, halfSize.y));
    float2 q = abs(p) - halfSize + r;
    float d = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    float2 n;
    if (q.x > 0.0 && q.y > 0.0) n = normalize(q);
    else if (q.x > q.y) n = float2(1.0, 0.0);
    else n = float2(0.0, 1.0);
    n *= float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    return glass(xy, d, n);
}
"""