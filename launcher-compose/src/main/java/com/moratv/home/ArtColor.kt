package com.moratv.home

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Picks the most characterful colour out of artwork (after Veil's ArtColor). */
internal object ArtColor {
    /** Strongest saturated colour, or null for grey artwork. */
    fun extract(bmp: Bitmap?): Int? {
        if (bmp == null) return null
        try {
            val w = 64
            val h = max(1, (64f * bmp.height / bmp.width).roundToInt())
            val small = Bitmap.createScaledBitmap(bmp, w, h, true)
            val px = IntArray(w * h)
            small.getPixels(px, 0, w, 0, 0, w, h)
            val bins = 24
            val weight = FloatArray(bins)
            val r = FloatArray(bins)
            val g = FloatArray(bins)
            val b = FloatArray(bins)
            val hsv = FloatArray(3)
            for (c in px) {
                Color.colorToHSV(c, hsv)
                if (hsv[1] < 0.18f || hsv[2] < 0.15f) continue
                val wgt = hsv[1] * hsv[1] * hsv[2]
                val bin = min(bins - 1, (hsv[0] / 360f * bins).toInt())
                weight[bin] += wgt
                r[bin] += wgt * Color.red(c)
                g[bin] += wgt * Color.green(c)
                b[bin] += wgt * Color.blue(c)
            }
            var best = -1
            for (i in 0 until bins) {
                if (weight[i] > 0.4f && (best < 0 || weight[i] > weight[best])) best = i
            }
            if (best < 0) return null
            return Color.rgb(
                (r[best] / weight[best]).toInt(),
                (g[best] / weight[best]).toInt(),
                (b[best] / weight[best]).toInt()
            )
        } catch (_: Throwable) {
            return null
        }
    }

    /** Light enough for dark text on it, never neon. */
    fun asAccent(c: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[1] = max(0.35f, min(0.7f, hsv[1]))
        hsv[2] = max(0.92f, hsv[2])
        return Color.HSVToColor(hsv)
    }

    /** For the edge glow: full brightness, a bit more saturation. */
    fun asGlow(c: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[1] = max(0.45f, min(0.9f, hsv[1]))
        hsv[2] = 1f
        return Color.HSVToColor(hsv)
    }
}
