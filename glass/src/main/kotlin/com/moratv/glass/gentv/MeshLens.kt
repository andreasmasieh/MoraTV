package com.moratv.glass.gentv

import android.annotation.TargetApi
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import kotlin.math.roundToInt

/**
 * The lens for weak TVs. Instead of asking the graphics chip to work out the bending of light for
 * every pixel, Gen works it out once for a net of about 250 points that is dense where the rim curves
 * and the chip only stretches a small blurred picture over it, which even the oldest ones do for free.
 * The optics are those of [ShaderLens], so both look the same from the sofa.
 */
@TargetApi(29)
internal class MeshLens {
    private val at = FloatArray(POINTS * 2)
    private val plain = FloatArray(POINTS * 2)
    private val red = FloatArray(POINTS * 2)
    private val blue = FloatArray(POINTS * 2)
    private val light = IntArray(POINTS)
    private val outline = Path()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private var spec: LensSpec? = null
    private var bitmap: Bitmap? = null
    private var bitmapW = 0
    private var bitmapH = 0

    fun draw(canvas: Canvas, source: Bitmap, left: Float, top: Float, s: LensSpec): Boolean {
        if (s.w < 2 || s.h < 2) return false
        if (spec != s) {
            Native.net(s.w.toFloat(), s.h.toFloat(), s.radius, s.depth, s.refraction, s.dispersion, s.edge, at, plain, red, blue, light)
            shape()
            spec = s
        }
        // A small, blurred copy of the scene; the colour change belongs here and not in drawVertices,
        // which some GPUs still run in software.
        val sw = (s.w / SCALE).coerceAtLeast(8)
        val sh = (s.h / SCALE).coerceAtLeast(8)
        val scale = s.w.toFloat() / sw
        val ready = bitmapW == sw && bitmapH == sh
        val bm = if (ready) bitmap!! else {
            bitmap?.recycle()
            Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888).also { bitmap = it; bitmapW = sw; bitmapH = sh }
        }
        if (!ready) {
            paint.shader = BitmapShader(bm, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            // Premultiplied RGB*scale, alpha unchanged: vivid colours and a touch of brightness on the lens only.
            val v = s.saturation
            val d = (1f - v) / 3f
            val lift = (1f + s.brightness) / 1.05f
            val m = ColorMatrixColorFilter(floatArrayOf(
                (d + v) * lift, d * lift, d * lift, 0f, 0f,
                d * lift, (d + v) * lift, d * lift, 0f, 0f,
                d * lift, d * lift, (d + v) * lift, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ))
            paint.colorFilter = m
            shade.colorFilter = m
        }
        copy(source, bm, left, top, scale)
        Native.blur(bm, (s.blur / scale).roundToInt().coerceIn(1, 10))

        // Map the blurred copy onto the net: same shape, but looking into the scene at three offsets.
        // One draw per channel keeps the bending on the GPU, which drawVertices would drop to software.
        val k = 1f / scale
        canvas.save()
        canvas.clipPath(outline)
        if (s.dispersion > 0f) {
            drawLayer(canvas, bm, red, k, BlendMode.SRC, 0xff665555.toInt())
            drawLayer(canvas, bm, blue, k, BlendMode.PLUS, 0xff0000ff.toInt())
            drawLayer(canvas, bm, plain, k, BlendMode.PLUS, 0xff55aaaa.toInt())
        } else {
            drawLayer(canvas, bm, plain, k, BlendMode.SRC, -1)
        }
        if (s.tint ushr 24 != 0) canvas.drawColor(s.tint)
        if (s.spot != null && s.spot.power > 0f) {
            val sp = s.spot
            shade.shader = android.graphics.RadialGradient(sp.x, sp.y, sp.r, intArrayOf(argb(sp.power * 0.22f, 255, 255, 255), 0), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            canvas.drawPath(outline, shade)
        }
        val shd = (0.10f * s.edge).coerceIn(0f, 0.2f)
        val topA = (0.06f + 0.18f * s.edge).coerceIn(0f, 0.4f)
        shade.shader = android.graphics.LinearGradient(0f, 0f, 0f, s.h.toFloat(), intArrayOf(argb(topA, 255, 255, 255), 0, 0, argb(shd, 0, 0, 0)), floatArrayOf(0f, 0.22f, 0.72f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(outline, shade)
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, INDEX.size, at, 0, null, 0, light, 0, INDEX, 0, INDEX.size, glow)
        canvas.restore()
        return true
    }

    fun discard() {
        bitmap?.recycle()
        bitmap = null
        bitmapW = 0
        bitmapH = 0
        spec = null
    }

    private fun drawLayer(canvas: Canvas, bm: Bitmap, tex: FloatArray, k: Float, mode: BlendMode, tint: Int) {
        matrix.setScale(k, k)
        matrix.postTranslate(-tex[0] * k, -tex[1] * k)
        paint.shader!!.setLocalMatrix(matrix)
        paint.blendMode = mode
        paint.color = tint
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, INDEX.size, at, 0, tex, 0, null, 0, INDEX, 0, INDEX.size, paint)
    }

    private fun shape() {
        outline.reset()
        for (k in 0 until LOOP) {
            val x = at[2 * k]
            val y = at[2 * k + 1]
            if (k == 0) outline.moveTo(x, y) else outline.lineTo(x, y)
        }
        outline.close()
    }

    private companion object {
        const val SCALE = 8
        const val ARC = 7
        const val LOOP = 4 * ARC
        const val RINGS = 9
        const val POINTS = RINGS * LOOP
        val INDEX = ShortArray((RINGS - 1) * LOOP * 6).also { out ->
            var n = 0
            for (ring in 0 until RINGS - 1) {
                val a = ring * LOOP
                val b = (ring + 1) * LOOP
                for (k in 0 until LOOP) {
                    val k1 = (k + 1) % LOOP
                    out[n++] = (a + k).toShort(); out[n++] = (b + k).toShort(); out[n++] = (b + k1).toShort()
                    out[n++] = (a + k).toShort(); out[n++] = (b + k1).toShort(); out[n++] = (a + k1).toShort()
                }
            }
        }
        val TRIANGLES = INDEX.size

        fun argb(a: Float, r: Int, g: Int, b: Int): Int =
            ((a.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or (r shl 16) or (g shl 8) or b

        fun copy(source: Bitmap, dst: Bitmap, left: Float, top: Float, scale: Float) {
            val pixels = IntArray(dst.width * dst.height)
            val sw = source.width
            val sh = source.height
            var i = 0
            for (y in 0 until dst.height) {
                val sy = ((top + y * scale) / 4f).roundToInt().coerceIn(0, sh - 1)
                for (x in 0 until dst.width) {
                    val sx = ((left + x * scale) / 4f).roundToInt().coerceIn(0, sw - 1)
                    pixels[i++] = source.getPixel(sx, sy)
                }
            }
            dst.setPixels(pixels, 0, dst.width, 0, 0, dst.width, dst.height)
        }
    }
}