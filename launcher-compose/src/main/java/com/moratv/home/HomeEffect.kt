package com.moratv.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import java.util.Random
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight weather overlay for Home: gently falling snow, or rain that only appears while
 * the current weather reports rain. Particles live in plain arrays so each frame allocates
 * nothing, and the view pauses itself whenever it has nothing to show.
 */
internal class HomeEffect(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rnd = Random()
    private var mode = OFF
    private var raining = false
    private var resumed = false
    private var ticking = false
    private var ready = false
    private var intensity = 1f
    private var k = 1f
    private var lastNs: Long = 0

    private val sx = FloatArray(SNOW_MAX)
    private val sy = FloatArray(SNOW_MAX)
    private val sr = FloatArray(SNOW_MAX)
    private val sv = FloatArray(SNOW_MAX)
    private val sdx = FloatArray(SNOW_MAX)
    private val sw = FloatArray(SNOW_MAX)
    private val sp = FloatArray(SNOW_MAX)
    private val st = FloatArray(SNOW_MAX)
    private val sa = IntArray(SNOW_MAX)

    private val rx = FloatArray(RAIN_MAX)
    private val ry = FloatArray(RAIN_MAX)
    private val rl = FloatArray(RAIN_MAX)
    private val rv = FloatArray(RAIN_MAX)
    private val ra = IntArray(RAIN_MAX)

    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (!ticking) return
            val now = System.nanoTime()
            val dt = if (lastNs == 0L) 0.033f else min(0.05f, (now - lastNs) / 1_000_000_000f)
            lastNs = now
            step(dt)
            invalidate()
            postDelayed(this, 33)
        }
    }

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = INVISIBLE
    }

    fun setMode(m: Int) {
        mode = if (m == SNOW || m == RAIN) m else OFF
        sync()
    }

    /** Weather code from Open-Meteo (WMO); rain mode only draws when it reports rain. */
    fun setWeatherCode(code: Int) {
        raining = isRain(code)
        intensity = rainIntensity(code)
        sync()
    }

    fun resume() {
        resumed = true
        lastNs = 0
        sync()
    }

    fun pause() {
        resumed = false
        sync()
    }

    private fun sync() {
        val active = resumed && ready && mode != OFF && (mode == SNOW || raining)
        if (active) {
            if (visibility != VISIBLE) visibility = VISIBLE
            if (!ticking) {
                ticking = true
                lastNs = 0
                removeCallbacks(tick)
                post(tick)
            }
            invalidate()
        } else {
            ticking = false
            removeCallbacks(tick)
            if (visibility != INVISIBLE) visibility = INVISIBLE
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w <= 0 || h <= 0) return
        k = max(0.5f, w / 1280f)
        for (i in 0 until SNOW_MAX) {
            sx[i] = rnd.nextFloat() * w
            sy[i] = rnd.nextFloat() * h
            sr[i] = (1.3f + rnd.nextFloat() * 2.6f) * k
            sv[i] = (20f + rnd.nextFloat() * 42f) * k
            sdx[i] = (-14f + rnd.nextFloat() * 28f) * k
            sw[i] = (8f + rnd.nextFloat() * 20f) * k
            sp[i] = 0.5f + rnd.nextFloat() * 1.1f
            st[i] = rnd.nextFloat() * 6.283f
            sa[i] = 100 + rnd.nextInt(130)
        }
        for (i in 0 until RAIN_MAX) {
            rx[i] = (-0.08f + rnd.nextFloat() * 1.16f) * w
            ry[i] = rnd.nextFloat() * h
            rl[i] = (26f + rnd.nextFloat() * 52f) * k
            rv[i] = (720f + rnd.nextFloat() * 620f) * k
            ra[i] = 50 + rnd.nextInt(110)
        }
        ready = true
        lastNs = 0
        sync()
    }

    private fun step(dt: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        if (mode == SNOW) {
            for (i in 0 until SNOW_MAX) {
                st[i] += dt * sp[i]
                val vx = sdx[i] + cos(st[i].toDouble()).toFloat() * sw[i]
                sx[i] += vx * dt
                sy[i] += sv[i] * dt
                if (sy[i] - sr[i] > h) {
                    sy[i] = -sr[i] * 2
                    sx[i] = rnd.nextFloat() * w
                }
                if (sx[i] < -sr[i] * 4) sx[i] = w + sr[i] * 3
                else if (sx[i] > w + sr[i] * 4) sx[i] = -sr[i] * 3
            }
        } else if (mode == RAIN) {
            val n = max(1, (RAIN_MAX * intensity).toInt())
            for (i in 0 until n) {
                ry[i] += rv[i] * dt
                rx[i] += rv[i] * 0.16f * dt
                if (ry[i] - rl[i] > h) {
                    ry[i] = -rl[i] - rnd.nextFloat() * h * 0.08f
                    rx[i] = (-0.08f + rnd.nextFloat() * 1.16f) * w
                }
                if (rx[i] > w + 40 * k) rx[i] = -40 * k
            }
        }
    }

    override fun onDraw(c: Canvas) {
        if (!ready) return
        if (mode == SNOW) {
            p.style = Paint.Style.FILL
            p.color = Color.WHITE
            for (i in 0 until SNOW_MAX) {
                p.alpha = sa[i]
                c.drawCircle(sx[i], sy[i], sr[i], p)
            }
        } else if (mode == RAIN && raining) {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = 1.5f * k
            p.color = Color.rgb(204, 224, 255)
            val n = max(1, (RAIN_MAX * intensity).toInt())
            for (i in 0 until n) {
                p.alpha = ra[i]
                c.drawLine(rx[i] - rl[i] * 0.16f, ry[i] - rl[i], rx[i], ry[i], p)
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        ticking = false
        removeCallbacks(tick)
    }

    companion object {
        const val OFF: Int = 0
        const val SNOW: Int = 1
        const val RAIN: Int = 2
        private const val SNOW_MAX = 90
        private const val RAIN_MAX = 150

        fun isRain(code: Int): Boolean =
            (code in 51..67) || (code in 80..82)

        private fun rainIntensity(code: Int): Float = when {
            code >= 64 || code >= 80 -> 1f
            code >= 58 -> 0.8f
            else -> 0.5f
        }
    }
}
