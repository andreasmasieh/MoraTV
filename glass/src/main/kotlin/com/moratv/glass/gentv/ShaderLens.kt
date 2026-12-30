package com.moratv.glass.gentv

import android.annotation.TargetApi
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader

/** Optical properties of one glass surface, in real pixels. */
data class LensSpec(
    val w: Int, val h: Int, val radius: Float, val depth: Float, val refraction: Float,
    val blur: Float, val dispersion: Float, val saturation: Float, val brightness: Float,
    val tint: Int = 0, val edge: Float = 1f, val pixel: Float = 1f, val spot: Spot? = null,
)

/** A soft light inside the glass, in panel pixels. */
data class Spot(val x: Float, val y: Float, val r: Float, val power: Float)

/** One piece of a liquid surface. */
class Drop(var cx: Float = 0f, var cy: Float = 0f, var hw: Float = 0f, var hh: Float = 0f, var r: Float = 0f)

/** GPU lens. Blurs the scene behind a panel, then bends and lights it in a shader. */
@TargetApi(33)
internal class ShaderLens(private val liquid: Boolean = false) {
    private val node = RenderNode("gen-lens")
    private val shader by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(UNIFORMS + GLASS + if (liquid) DROPS else PANEL) }
    private var spec: LensSpec? = null

    fun draw(canvas: android.graphics.Canvas, scene: RenderNode, left: Float, top: Float, s: LensSpec): Boolean {
        val w = s.w
        val h = s.h
        if (w < 2 || h < 2 || !node.hasDisplayList() && !record(scene, left, top, s)) return false
        if (spec != s && !record(scene, left, top, s)) return false
        canvas.drawRenderNode(node)
        return true
    }

    /** Hands the scene, already bent, straight to the window so the liquid draws it once. */
    fun into(dst: RenderNode, scene: RenderNode, s: LensSpec, drops: List<Drop>) {
        if (s.w < 2 || s.h < 2) return
        if (!record(scene, 0f, 0f, s, drops)) return
        dst.setPosition(0, 0, s.w, s.h)
        val c = dst.beginRecording()
        c.drawRenderNode(node)
        dst.endRecording()
    }

    private fun record(scene: RenderNode, left: Float, top: Float, s: LensSpec, drops: List<Drop> = emptyList()): Boolean {
        val w = s.w
        val h = s.h
        if (w < 2 || h < 2) return false
        spec = s
        node.setPosition(0, 0, w, h)
        val blur = s.blur.coerceAtLeast(0.1f)
        return runCatching {
            shader.setFloatUniform("size", w.toFloat(), h.toFloat())
            shader.setFloatUniform("radius", s.radius.coerceAtMost(minOf(w, h) / 2f))
            shader.setFloatUniform("depth", s.depth.coerceAtLeast(1f))
            shader.setFloatUniform("refraction", s.refraction)
            shader.setFloatUniform("dispersion", s.dispersion)
            shader.setFloatUniform("saturation", s.saturation)
            shader.setFloatUniform("brightness", s.brightness)
            shader.setFloatUniform("edge", s.edge)
            shader.setFloatUniform("pixel", s.pixel)
            shader.setFloatUniform("tint", ((s.tint ushr 16) and 255) / 255f, ((s.tint ushr 8) and 255) / 255f, (s.tint and 255) / 255f, (s.tint ushr 24) / 255f)
            val sp = s.spot
            if (sp != null) shader.setFloatUniform("spot", sp.x, sp.y, sp.r, sp.power) else shader.setFloatUniform("spot", 0f, 0f, 1f, 0f)
            if (liquid) {
                val n = minOf(drops.size, MAX_DROPS)
                shader.setIntUniform("count", n)
                for (i in 0 until MAX_DROPS) {
                    val d = drops.getOrNull(i)
                    shader.setFloatUniform("drop$i", floatArrayOf(d?.cx ?: -9999f, d?.cy ?: -9999f, d?.hw ?: 0f, d?.hh ?: 0f, d?.r ?: 0f))
                }
            }
            val bend = RenderEffect.createRuntimeShaderEffect(shader, "content")
            node.setRenderEffect(RenderEffect.createChainEffect(bend, RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)))
            val c = node.beginRecording()
            c.translate(-left, -top)
            c.drawRenderNode(scene)
            node.endRecording()
            true
        }.getOrDefault(false)
    }

    fun discard() {
        node.discardDisplayList()
        node.setRenderEffect(null)
    }
}

private const val MAX_DROPS = 12

private const val UNIFORMS = """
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
"""

private const val GLASS = """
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
"""

private const val PANEL = """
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

private const val DROPS = """
uniform int count;
uniform float4 drop0; uniform float4 drop1; uniform float4 drop2; uniform float4 drop3;
uniform float4 drop4; uniform float4 drop5; uniform float4 drop6; uniform float4 drop7;
uniform float4 drop8; uniform float4 drop9; uniform float4 drop10; uniform float4 drop11;

float2 blob(float2 p, float4 b) {
    float2 q = abs(p - b.xy) - b.zw + b.ww;
    float d = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - b.w;
    float2 g;
    if (q.x > 0.0 && q.y > 0.0) g = normalize(q);
    else if (q.x > q.y) g = float2(1.0, 0.0);
    else g = float2(0.0, 1.0);
    g *= float2(p.x < b.x ? -1.0 : 1.0, p.y < b.y ? -1.0 : 1.0);
    float t = clamp(1.0 + d / max(depth, 1.0), 0.0, 1.0);
    return float2(t * t, t * t * t) * g;
}

half4 main(float2 xy) {
    if (count <= 0) return half4(0.0);
    float2 g = float2(0.0);
    if (count > 0) g += blob(xy, drop0);  if (count > 1) g += blob(xy, drop1);
    if (count > 2) g += blob(xy, drop2);  if (count > 3) g += blob(xy, drop3);
    if (count > 4) g += blob(xy, drop4);  if (count > 5) g += blob(xy, drop5);
    if (count > 6) g += blob(xy, drop6);  if (count > 7) g += blob(xy, drop7);
    if (count > 8) g += blob(xy, drop8);  if (count > 9) g += blob(xy, drop9);
    if (count > 10) g += blob(xy, drop10); if (count > 11) g += blob(xy, drop11);
    float2 sum = g;
    float cover = clamp(sum.x - 0.65, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0);
    float m = length(sum);
    float t = m > 0.001 ? clamp(sum.y / m, 0.0, 1.0) : 0.0;
    float bend = 1.0 - sqrt(max(0.0, 1.0 - t * t));
    float2 n = m > 0.001 ? sum / m : float2(0.0, -1.0);
    float2 shift = -n * bend * refraction;

    half3 c = content.eval(xy + shift).rgb;
    if (bend > 0.02) {
        if (dispersion > 0.0) {
            float2 k = shift * dispersion * 0.35;
            c.r = content.eval(xy + shift + k).r;
            c.b = content.eval(xy + shift - k).b;
        }
        float grazing = t * t * t * t;
        half3 mirror = content.eval(xy + n * (depth * 0.35)).rgb;
        c = mix(c, mirror, half(0.34 * grazing * min(edge, 1.0)));
    }
    half luma = dot(c, half3(0.2126, 0.7152, 0.0722));
    c = mix(half3(luma), c, half(saturation)) + half(brightness);
    c = mix(c, half3(tint.rgb), half(clamp(tint.a * (0.80 + 0.55 * float(luma)), 0.0, 1.0)));

    if (spot.w > 0.0) {
        float2 m2 = (xy - spot.xy) / spot.z;
        float near = exp(-3.0 * dot(m2, m2)) * spot.w;
        c += (half3(1.0) - c) * half(near * (0.13 + 0.30 * t * t * t));
    }

    float facing = dot(n, float2(-0.6228, -0.7824));
    float lit = facing * facing;
    float glow = pow(t, 6.0) * (max(facing, 0.0) * 0.30 + max(-facing, 0.0) * 0.16) * edge;
    c += (half3(1.0) - c) * half(glow);
    c = clamp(c, half3(0.0), half3(1.0));
    return half4(c * half(cover), half(cover));
}
"""