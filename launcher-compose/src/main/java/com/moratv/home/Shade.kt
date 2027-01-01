package com.moratv.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.widget.FrameLayout
import android.widget.ImageView
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Home's dark fades and artwork-colour glow, baked once into a dithered half-resolution image
 * (Veil's trick: full-screen gradient shaders are slow on TV GPUs; one image is as cheap as a photo).
 * Two layers crossfade when the glow colour changes.
 */
internal class Shade(c: Context) : FrameLayout(c) {
    private val a: ImageView = ImageView(c)
    private val b: ImageView = ImageView(c)
    private var showingA = true
    private var lastGlow: Int? = -1
    private var lastBg = 0

    init {
        for (iv in arrayOf(a, b)) {
            iv.scaleType = ImageView.ScaleType.FIT_XY
            addView(iv, LayoutParams(U.MATCH, U.MATCH))
        }
        b.alpha = 0f
    }

    fun set(bg: Int, glow: Int?) {
        if (glow == lastGlow && bg == lastBg) return
        lastGlow = glow
        lastBg = bg
        val w = max(320, min(1280, U.W / 2))
        val h = max(180, min(720, U.H / 2))
        U.IO.execute {
            val bm = bake(w, h, bg, glow)
            U.MAIN.post {
                val incoming = if (showingA) b else a
                val outgoing = if (showingA) a else b
                incoming.setImageBitmap(bm)
                incoming.animate().cancel()
                incoming.alpha = 0f
                incoming.bringToFront()
                incoming.animate().alpha(1f).setDuration(500).withEndAction {
                    outgoing.alpha = 0f
                    outgoing.setImageDrawable(null)
                }.start()
                showingA = !showingA
            }
        }
    }

    companion object {
        private val H_STOPS = floatArrayOf(0f, 0.42f, 0.78f)
        private val H_ALPHA = floatArrayOf(0.94f, 0.6f, 0.05f)
        private val V_STOPS = floatArrayOf(0f, 0.22f, 0.55f, 0.8f, 1f)
        private val V_ALPHA = floatArrayOf(0.5f, 0f, 0.5f, 0.97f, 1f)
        private val G_STOPS = floatArrayOf(0f, 0.55f, 1f)
        private val G_ALPHA = floatArrayOf(0.16f, 0.05f, 0f)

        private fun ramp(t: Float, stops: FloatArray, values: FloatArray): Float {
            if (t <= stops[0]) return values[0]
            for (i in 1 until stops.size) {
                if (t <= stops[i]) {
                    val f = (t - stops[i - 1]) / (stops[i] - stops[i - 1])
                    return values[i - 1] + (values[i] - values[i - 1]) * f
                }
            }
            return values[values.size - 1]
        }

        fun bake(w: Int, h: Int, bg: Int, glow: Int?): Bitmap {
            val px = IntArray(w * h)
            val rnd = Random(42)
            val hx = FloatArray(w)
            for (x in 0 until w) hx[x] = ramp(x / (w - 1f), H_STOPS, H_ALPHA)
            val cx = w * 0.18f
            val cy = h * 1.02f
            val radius = w * 0.62f
            val br = Color.red(bg).toFloat()
            val bgG = Color.green(bg).toFloat()
            val bb = Color.blue(bg).toFloat()
            val gr = (if (glow == null) 0 else Color.red(glow)).toFloat()
            val gg = (if (glow == null) 0 else Color.green(glow)).toFloat()
            val gb = (if (glow == null) 0 else Color.blue(glow)).toFloat()
            for (y in 0 until h) {
                val va = ramp(y / (h - 1f), V_STOPS, V_ALPHA)
                val dy = y - cy
                for (x in 0 until w) {
                    val a = 1f - (1f - hx[x]) * (1f - va)
                    var r = br
                    var g = bgG
                    var bl = bb
                    var outA = a
                    if (glow != null) {
                        val dx = x - cx
                        val ga = ramp(sqrt(dx * dx + dy * dy) / radius, G_STOPS, G_ALPHA)
                        val na = ga + outA * (1f - ga)
                        if (na > 0) {
                            r = (gr * ga + r * outA * (1f - ga)) / na
                            g = (gg * ga + g * outA * (1f - ga)) / na
                            bl = (gb * ga + bl * outA * (1f - ga)) / na
                        }
                        outA = na
                    }
                    val A = max(0, min(255, (outA * 255f + rnd.nextFloat() - 0.5f).toInt()))
                    val R = max(0, min(255, (r + rnd.nextFloat() - 0.5f).toInt()))
                    val G = max(0, min(255, (g + rnd.nextFloat() - 0.5f).toInt()))
                    val B = max(0, min(255, (bl + rnd.nextFloat() - 0.5f).toInt()))
                    px[y * w + x] = (A shl 24) or (R shl 16) or (G shl 8) or B
                }
            }
            val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bm.setPixels(px, 0, w, 0, 0, w, h)
            return bm
        }
    }
}
