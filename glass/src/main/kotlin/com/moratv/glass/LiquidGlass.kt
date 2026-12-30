package com.moratv.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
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
    val focusBorderWidth: Dp = 1.dp,
    val focusScale: Float = 1.04f,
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
    val scale by animateFloatAsState(
        targetValue = if (focused) style.focusScale else 1f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "glassScale",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (focused) style.focusBorderWidth else 1.dp,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "glassFocusBorderWidth",
    )
    var position by remember { mutableStateOf(Offset.Zero) }
    val edge = androidx.compose.ui.graphics.lerp(style.edge, style.focusedEdge, focus)
    val tint = style.tint.copy(alpha = (style.tint.alpha + focus * 0.08f).coerceIn(0f, 1f))

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onGloballyPositioned { position = it.positionInRoot() }
            .clip(shape)
            .border(borderWidth, edge, shape)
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
        // Rim highlight (subtle, no hard white border).
        Box(
            Modifier
                .matchParentSize()
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.18f + focus * 0.10f),
                            Color.White.copy(alpha = 0.04f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.08f + focus * 0.08f),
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

@Composable
fun TvGlassLauncherBackdrop(
    wallpaper: Painter,
    accentTint: Color,
    modifier: Modifier = Modifier,
    blurRadiusPx: Float = 90f,
    content: @Composable BoxScope.() -> Unit
) {
    val animatedTint by animateColorAsState(
        targetValue = accentTint.copy(alpha = 0.28f),
        label = "backdropTint"
    )

    Box(modifier = modifier.fillMaxSize().background(Color(0xFF0B0D10))) {
        Image(
            painter = wallpaper,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.12f // Prevents edge shrinkage artifacts from blur
                    scaleY = 1.12f
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        renderEffect = RenderEffect.createBlurEffect(
                            blurRadiusPx,
                            blurRadiusPx,
                            Shader.TileMode.CLAMP
                        ).asComposeRenderEffect()
                    }
                }
        )

        // Color wash + legibility scrim for 10-foot TV viewing
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            animatedTint.copy(alpha = 0.20f),
                            Color.Black.copy(alpha = 0.45f),
                            Color.Black.copy(alpha = 0.78f)
                        )
                    )
                )
        )

        content()
    }
}

@Composable
fun GlassCapsule(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color(0xFF1D2923),
    shape: Shape = CircleShape,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val surfaceColor by animateColorAsState(
        targetValue = tint.copy(alpha = if (isFocused) 0.72f else 0.48f),
        label = "glassFill"
    )

    val rimBrush = remember(isFocused) {
        Brush.verticalGradient(
            colors = if (isFocused) {
                listOf(
                    Color.White.copy(alpha = 0.65f),
                    Color.White.copy(alpha = 0.18f),
                    Color.White.copy(alpha = 0.08f)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.32f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent
                )
            }
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                val scale = if (isFocused) 1.05f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(surfaceColor)
            .border(BorderStroke(1.dp, rimBrush), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .focusable(interactionSource = interactionSource)
            .padding(contentPadding)
    ) {
        content()
    }
}

/**
 * Liquid glass card/pill featuring a bottom-edge catchlight rim glow and outer ambient halo,
 * matching Apple/tvOS floating player controls.
 */
@Composable
fun GlowingRimGlassCard(
    backdrop: GraphicsLayer?,
    modifier: Modifier = Modifier,
    accentColor: Color = Color(0xFF34C759),
    focused: Boolean = false,
    focusedBorderWidth: Dp = 2.dp,
    focusedScale: Float = 1.04f,
    cornerRadius: Dp = 20.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
    flat: Boolean = false,
    showBorder: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val focus by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "rimFocus"
    )
    val scale by animateFloatAsState(
        targetValue = if (focused) focusedScale else 1f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "rimScale"
    )

    val ambientGlowColor = accentColor.copy(alpha = 0.35f + focus * 0.25f)
    val bottomRimColor = androidx.compose.ui.graphics.lerp(
        accentColor.copy(alpha = 0.75f),
        Color.White,
        0.35f + focus * 0.25f
    )

    val rimBrush = remember(accentColor, focus) {
        Brush.verticalGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.22f + focus * 0.12f),
                Color.White.copy(alpha = 0.04f),
                accentColor.copy(alpha = 0.45f + focus * 0.20f),
                accentColor.copy(alpha = 0.55f + focus * 0.25f)
            )
        )
    }

    var position by remember { mutableStateOf(Offset.Zero) }
    val style = remember(accentColor, flat) {
        if (flat) {
            GlassStyle(
                cornerRadius = cornerRadius,
                tint = Color(0xFFC4D0E3).copy(alpha = 0.16f),
                edge = Color.Transparent,
                blurRadius = 28.dp,
                refraction = 0f,
                depth = 0.dp,
                dispersion = 0f,
                saturation = 1.05f,
                brightness = 0.01f
            )
        } else {
            GlassStyle(
                cornerRadius = cornerRadius,
                tint = Color(0xFF0F1B14).copy(alpha = 0.55f),
                edge = Color.Transparent,
                blurRadius = 32.dp,
                refraction = 0.05f,
                depth = 30.dp,
                dispersion = 0.50f,
                saturation = 1.25f,
                brightness = 0.03f
            )
        }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                if (showBorder) {
                    val cornerPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
                    drawRoundRect(
                        color = ambientGlowColor,
                        topLeft = Offset(0f, size.height * 0.4f),
                        size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.65f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx),
                        alpha = 0.45f + focus * 0.30f
                    )
                }
            }
            .clip(shape)
    ) {
        Box(Modifier.matchParentSize().glassBackdropLayer(backdrop = backdrop, position = position, style = style, focus = focus))
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.18f + focus * 0.10f),
                            Color.Transparent,
                            accentColor.copy(alpha = 0.15f + focus * 0.15f)
                        )
                    )
                )
        )
        content()
        if (showBorder) {
            Box(Modifier.matchParentSize().border(BorderStroke(if (focused) focusedBorderWidth else 1.5.dp, rimBrush), shape))
        } else if (focused) {
            Box(Modifier.matchParentSize().border(focusedBorderWidth, accentColor.copy(alpha = 0.95f), shape))
        }
    }
}

private const val REFRACT_PILL_AGSL = """
    uniform shader backdrop;
    uniform float2 pillOrigin;
    uniform float2 pillSize;
    uniform float cornerRadius;
    uniform float lensZoom;       // ~0.18 - 0.30 (magnifies background inside pill)
    uniform float edgeBend;       // ~16 - 28 px (stronger near semicircles)
    uniform float rimWidth;       // ~6 - 12 px (soft optical border thickness)
    uniform float darkVeil;       // ~0.18 - 0.35 (keeps white TV icons readable)

    float sdRoundRect(float2 p, float2 halfSize, float r) {
        float2 q = abs(p) - halfSize + r;
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = max(pillSize * 0.5, float2(1.0));
        float r = min(cornerRadius, min(halfSize.x, halfSize.y));
        float2 center = pillOrigin + halfSize;
        float2 p = fragCoord - center;

        // Normalized distance from center (-1..1) for convex lens magnification
        float2 normP = p / halfSize;
        float radial = clamp(length(normP), 0.0, 1.4);
        float2 lensCoord = center + p * (1.0 - lensZoom * (1.0 - radial * radial * 0.45));

        // SDF & outward normal for edge refraction
        float sdf = sdRoundRect(p, halfSize, r);
        float2 eps = float2(2.0, 0.0);
        float2 grad = float2(
            sdRoundRect(p + eps.xy, halfSize, r) - sdRoundRect(p - eps.xy, halfSize, r),
            sdRoundRect(p + eps.yx, halfSize, r) - sdRoundRect(p - eps.yx, halfSize, r)
        );
        float2 normal = length(grad) > 0.0001 ? normalize(grad) : float2(0.0);

        // Stronger pinch near the rounded caps + subtle chromatic split
        float edgeFactor = pow(clamp(1.0 + sdf / max(halfSize.y, 1.0), 0.0, 1.0), 2.2);
        float2 warp = -normal * edgeBend * edgeFactor;

        float2 uvR = lensCoord + warp * 1.08;
        float2 uvG = lensCoord + warp;
        float2 uvB = lensCoord + warp * 0.92;

        half3 refracted = half3(
            backdrop.eval(uvR).r,
            backdrop.eval(uvG).g,
            backdrop.eval(uvB).b
        );

        // Darken slightly so white icons/text don't wash out over bright highlights
        refracted = mix(refracted, refracted * (1.0 - darkVeil), 0.85);

        // Rim inherits color from JUST OUTSIDE the pill (the real secret in image_08d979.png)
        float2 outerCoord = fragCoord + normal * (rimWidth * 1.2);
        half3 outsideColor = backdrop.eval(outerCoord).rgb;

        // Soft bright/warm rim band right inside the boundary
        float rimOuter = 1.0 - smoothstep(-2.0, 1.5, sdf);
        float rimInner = smoothstep(-rimWidth, -1.0, sdf);
        float rimMask = clamp(rimOuter * rimInner, 0.0, 1.0);

        // Boost luminance on the rim slightly for specular glass feel
        half3 rimColor = mix(outsideColor * 1.35 + half3(0.12), half3(1.0), 0.22);

        // Subtle top-edge sheen (fades out on dark sides automatically via rimMask)
        float topHighlight = smoothstep(0.0, -rimWidth * 1.6, sdf) * clamp(-normal.y, 0.0, 1.0) * 0.18;

        half3 finalRgb = mix(refracted, rimColor, rimMask * 0.72) + half3(topHighlight);
        return half4(finalRgb, 1.0);
    }
"""

@Composable
fun LiquidGlassPill(
    backdropBitmap: Bitmap?,
    accentColor: Color,
    secondaryRimColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val view = androidx.compose.ui.platform.LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    var originPx by remember { mutableStateOf(Offset.Zero) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }

    val animatedAccent by animateColorAsState(accentColor, label = "accent")
    val animatedSecondary by animateColorAsState(secondaryRimColor, label = "secondary")

    val refractionBrush: Brush? = remember(backdropBitmap, originPx, sizePx, isFocused, view.width, view.height) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            backdropBitmap != null &&
            sizePx.width > 0 &&
            sizePx.height > 0
        ) {
            val shader = RuntimeShader(REFRACT_PILL_AGSL)
            val bitmapShader = BitmapShader(
                backdropBitmap,
                Shader.TileMode.CLAMP,
                Shader.TileMode.CLAMP
            )
            val rootW = view.width.toFloat().coerceAtLeast(1f)
            val rootH = view.height.toFloat().coerceAtLeast(1f)
            val scaleX = backdropBitmap.width.toFloat() / rootW
            val scaleY = backdropBitmap.height.toFloat() / rootH
            val pillW = sizePx.width * scaleX
            val pillH = sizePx.height * scaleY
            val radiusPx = minOf(pillW, pillH) * 0.5f
            shader.setInputShader("backdrop", bitmapShader)
            shader.setFloatUniform("pillOrigin", originPx.x * scaleX, originPx.y * scaleY)
            shader.setFloatUniform("pillSize", pillW, pillH)
            shader.setFloatUniform("cornerRadius", radiusPx)
            shader.setFloatUniform("lensZoom", if (isFocused) 0.22f else 0.16f)
            shader.setFloatUniform("edgeBend", if (isFocused) 20f else 12f)
            shader.setFloatUniform("rimWidth", if (isFocused) 10f else 7f)
            shader.setFloatUniform("darkVeil", 0.24f)
            ShaderBrush(shader)
        } else {
            null
        }
    }

    // Colored rim like the first reference: tinted sweep + bright top/left catchlight
    val coloredRimBrush = remember(animatedAccent, animatedSecondary, isFocused) {
        val alphaBoost = if (isFocused) 0.95f else 0.55f
        Brush.horizontalGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = 0.70f * alphaBoost),
                0.22f to animatedAccent.copy(alpha = 0.85f * alphaBoost),
                0.55f to Color.White.copy(alpha = 0.22f * alphaBoost),
                0.82f to animatedSecondary.copy(alpha = 0.80f * alphaBoost),
                1.0f to Color.White.copy(alpha = 0.55f * alphaBoost)
            )
        )
    }

    val innerSheen = remember(animatedAccent, isFocused) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isFocused) 0.22f else 0.10f),
                animatedAccent.copy(alpha = if (isFocused) 0.18f else 0.08f),
                Color.Black.copy(alpha = 0.35f)
            )
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .onGloballyPositioned { coords ->
                originPx = coords.positionInRoot()
                sizePx = coords.size
            }
            .graphicsLayer {
                val s = if (isFocused) 1.04f else 1f
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .then(
                if (refractionBrush != null) {
                    Modifier.background(refractionBrush)
                } else {
                    Modifier.background(animatedAccent.copy(alpha = 0.28f))
                }
            )
            .drawBehind {
                drawRect(innerSheen, blendMode = BlendMode.Screen)
            }
            .background(Color.Black.copy(alpha = if (isFocused) 0.24f else 0.42f))
            .border(
                BorderStroke(width = if (isFocused) 2.dp else 1.25.dp, brush = coloredRimBrush),
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .focusable(interactionSource = interactionSource)
            .padding(contentPadding)
    ) {
        content()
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