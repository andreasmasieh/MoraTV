package com.moratv.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A slow, living backdrop: soft colour fields drift behind the glass so the frosted panels
 * have something to blur and tint.
 */
internal class Aurora(c: Context) : View(c) {
    private val born: Long = System.currentTimeMillis()
    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            if (!V.isFrosted()) invalidate()
            postDelayed(this, 160)
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setBackgroundColor(V.BG)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(tick)
        post(tick)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val t = if (V.isFrosted()) 0f else (System.currentTimeMillis() - born) / 1000f
        paint(c, width.toFloat(), height.toFloat(), t, V.BG, V.accent())
    }

    companion object {
        /** Paints the drifting colour fields into any canvas (also used for blurred glass snapshots). */
        fun paint(c: Canvas, w: Float, h: Float, t: Float, bg: Int, accent: Int) {
            if (w <= 0 || h <= 0) return
            c.drawColor(bg)
            val cyan = U.mix(0xFF38C8FF.toInt(), accent, 0.35f)
            val violet = U.mix(0xFF8A6CFF.toInt(), accent, 0.45f)
            val warm = U.mix(0xFFFF9A6B.toInt(), accent, 0.35f)
            val s = min(w, h)
            blob(
                c, w * (0.20f + 0.10f * sin((t * 0.23f).toDouble()).toFloat()),
                h * (0.28f + 0.12f * cos((t * 0.19f).toDouble()).toFloat()),
                s * (0.62f + 0.06f * sin((t * 0.31f).toDouble()).toFloat()), accent, 0.46f
            )
            blob(
                c, w * (0.78f + 0.08f * cos((t * 0.17f).toDouble()).toFloat()),
                h * (0.22f + 0.10f * sin((t * 0.27f).toDouble()).toFloat()),
                s * 0.58f, cyan, 0.32f
            )
            blob(
                c, w * (0.62f + 0.12f * sin((t * 0.21f + 1.2f).toDouble()).toFloat()),
                h * (0.82f + 0.08f * cos((t * 0.25f).toDouble()).toFloat()),
                s * 0.70f, violet, 0.34f
            )
            blob(
                c, w * (0.16f + 0.10f * cos((t * 0.15f + 2.0f).toDouble()).toFloat()),
                h * (0.88f + 0.06f * sin((t * 0.22f).toDouble()).toFloat()),
                s * 0.46f, warm, 0.20f
            )

            // Tighter bright highlights: high-contrast edges for the lens to bend and disperse.
            blob(
                c, w * (0.34f + 0.06f * sin((t * 0.28f + 0.7f).toDouble()).toFloat()),
                h * (0.18f + 0.05f * cos((t * 0.21f).toDouble()).toFloat()),
                s * 0.16f, 0xFFFFE7D2.toInt(), 0.34f
            )
            blob(
                c, w * (0.86f + 0.04f * cos((t * 0.19f + 1.4f).toDouble()).toFloat()),
                h * (0.66f + 0.06f * sin((t * 0.24f).toDouble()).toFloat()),
                s * 0.19f, U.mix(0xFF9AD8FF.toInt(), accent, 0.25f), 0.30f
            )

            // A slow diagonal sheen, like light moving across curved glass.
            val a = sin((t * 0.35f).toDouble()).toFloat()
            val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
            sheen.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(0x00FFFFFF, 0x10FFFFFF, 0x00FFFFFF),
                floatArrayOf(
                    max(0f, 0.20f + a * 0.14f),
                    0.5f,
                    min(1f, 0.78f + a * 0.14f)
                ),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, w, h, sheen)

            // Keep the edges calm so text stays readable.
            val vignette = Paint(Paint.ANTI_ALIAS_FLAG)
            vignette.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(0x66000000, 0x00000000, 0x00000000, 0x8C000000.toInt()),
                floatArrayOf(0f, 0.25f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, w, h, vignette)
        }

        private fun blob(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, alpha: Float) {
            if (r <= 0.5f) return
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(
                cx, cy, r,
                intArrayOf(
                    U.alpha(color, alpha),
                    U.alpha(color, alpha * 0.35f),
                    U.alpha(color, 0f)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(cx, cy, r, p)
        }
    }
}
