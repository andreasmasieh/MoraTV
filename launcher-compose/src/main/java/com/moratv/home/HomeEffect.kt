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
import kotlin.math.sin

/**
 * Lightweight animated overlay for Home. Weather adjusts rain density, but the selected effect
 * remains visible even when current conditions are clear or unavailable. Particles live in plain
 * arrays so each frame allocates nothing, and the view pauses itself whenever it has nothing to show.
 */
internal class HomeEffect(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rnd = Random()
    private var mode = OFF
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

    private val fx = FloatArray(FIREFLY_MAX)
    private val fy = FloatArray(FIREFLY_MAX)
    private val fr = FloatArray(FIREFLY_MAX)
    private val fdx = FloatArray(FIREFLY_MAX)
    private val fdy = FloatArray(FIREFLY_MAX)
    private val fp = FloatArray(FIREFLY_MAX)
    private val fps = FloatArray(FIREFLY_MAX)
    private val fa = IntArray(FIREFLY_MAX)

    private val tx = FloatArray(STAR_MAX)
    private val ty = FloatArray(STAR_MAX)
    private val tr = FloatArray(STAR_MAX)
    private val tp = FloatArray(STAR_MAX)
    private val tps = FloatArray(STAR_MAX)
    private val ta = IntArray(STAR_MAX)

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
        mode = when (m) {
            SNOW, RAIN, FIREFLIES, STARS -> m
            else -> OFF
        }
        sync()
    }

    /** Weather code from Open-Meteo (WMO); rainy conditions increase rain density. */
    fun setWeatherCode(code: Int) {
        intensity = if (isRain(code)) rainIntensity(code) else 0.5f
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
        val active = resumed && ready && mode != OFF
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
        for (i in 0 until FIREFLY_MAX) {
            fx[i] = rnd.nextFloat() * w
            fy[i] = rnd.nextFloat() * h
            fr[i] = (1.5f + rnd.nextFloat() * 2f) * k
            fdx[i] = (-10f + rnd.nextFloat() * 20f) * k
            fdy[i] = (-7f + rnd.nextFloat() * 14f) * k
            fp[i] = rnd.nextFloat() * 6.283f
            fps[i] = 0.7f + rnd.nextFloat() * 1.1f
            fa[i] = 90 + rnd.nextInt(100)
        }
        for (i in 0 until STAR_MAX) {
            tx[i] = rnd.nextFloat() * w
            ty[i] = rnd.nextFloat() * h
            tr[i] = (0.8f + rnd.nextFloat() * 1.8f) * k
            tp[i] = rnd.nextFloat() * 6.283f
            tps[i] = 0.45f + rnd.nextFloat() * 1.2f
            ta[i] = 70 + rnd.nextInt(130)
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
        } else if (mode == FIREFLIES) {
            for (i in 0 until FIREFLY_MAX) {
                fp[i] += fps[i] * dt
                fx[i] += (fdx[i] + cos(fp[i].toDouble()).toFloat() * 6f * k) * dt
                fy[i] += (fdy[i] + sin(fp[i].toDouble()).toFloat() * 4f * k) * dt
                if (fx[i] < -fr[i] * 4) fx[i] = w + fr[i] * 3
                else if (fx[i] > w + fr[i] * 4) fx[i] = -fr[i] * 3
                if (fy[i] < -fr[i] * 4) fy[i] = h + fr[i] * 3
                else if (fy[i] > h + fr[i] * 4) fy[i] = -fr[i] * 3
            }
        } else if (mode == STARS) {
            for (i in 0 until STAR_MAX) tp[i] += tps[i] * dt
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
        } else if (mode == RAIN) {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = 1.5f * k
            p.color = Color.rgb(204, 224, 255)
            val n = max(1, (RAIN_MAX * intensity).toInt())
            for (i in 0 until n) {
                p.alpha = ra[i]
                c.drawLine(rx[i] - rl[i] * 0.16f, ry[i] - rl[i], rx[i], ry[i], p)
            }
        } else if (mode == FIREFLIES) {
            p.style = Paint.Style.FILL
            for (i in 0 until FIREFLY_MAX) {
                val glow = (0.55f + 0.45f * sin(fp[i].toDouble()).toFloat()).coerceIn(0f, 1f)
                p.color = Color.rgb(190, 255, 120)
                p.alpha = (fa[i] * glow * 0.42f).toInt()
                c.drawCircle(fx[i], fy[i], fr[i] * 3f, p)
                p.alpha = (fa[i] * glow).toInt()
                c.drawCircle(fx[i], fy[i], fr[i], p)
            }
        } else if (mode == STARS) {
            p.style = Paint.Style.FILL
            p.color = Color.WHITE
            for (i in 0 until STAR_MAX) {
                val twinkle = (0.5f + 0.5f * sin(tp[i].toDouble()).toFloat()).coerceIn(0f, 1f)
                p.alpha = (ta[i] * twinkle).toInt()
                c.drawCircle(tx[i], ty[i], tr[i], p)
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
        const val FIREFLIES: Int = 3
        const val STARS: Int = 4
        private const val SNOW_MAX = 90
        private const val RAIN_MAX = 150
        private const val FIREFLY_MAX = 24
        private const val STAR_MAX = 56

        fun isRain(code: Int): Boolean =
            (code in 51..67) || (code in 80..82)

        private fun rainIntensity(code: Int): Float = when {
            code >= 64 || code >= 80 -> 1f
            code >= 58 -> 0.8f
            else -> 0.5f
        }
    }
}
