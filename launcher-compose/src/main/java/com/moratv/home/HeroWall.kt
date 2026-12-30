package com.moratv.home

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.max

/** Full-screen artwork that slowly drifts (Ken Burns) and cross-fades between titles. */
internal class HeroWall(c: Context) : FrameLayout(c), Glass.Source {
    private val iv: Array<ImageView>
    private val drift: Array<ObjectAnimator?> = arrayOfNulls(2)
    private var front = -1
    private var flip = 0
    private val fallback: View
    private var driftMs: Long = 14000
    private var driftView: ImageView? = null
    private var driftStart: Long = 0
    private var paused = false
    private var pausedAt: Long = 0

    /** Slow pan-and-zoom at 30 fps (it moves far less than a pixel a frame, so 30 looks the same). */
    private val driftTick: Runnable = object : Runnable {
        override fun run() {
            val dv = driftView
            if (paused || dv == null) return
            if (V.isFrosted()) {
                // A moving wallpaper sampled into a low-res blur makes the frosted panels shimmer.
                dv.scaleX = 1f
                dv.scaleY = 1f
                dv.translationX = 0f
                dv.translationY = 0f
                return
            }
            val cycle = max(4000L, driftMs * 2)
            val t = ((System.currentTimeMillis() - driftStart) % cycle) / cycle.toFloat()
            var d = if (t < 0.5f) t * 2f else 2f - t * 2f // 0 -> 1 -> 0
            d = d * d * (3f - 2f * d) // ease in/out
            val z = 1f + 0.08f * d
            dv.scaleX = z
            dv.scaleY = z
            dv.translationX = -width * 0.035f * d
            dv.translationY = -height * 0.012f * d
            postDelayed(this, 33)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        val g = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF06070C.toInt(), 0xFF151A3A.toInt(), 0xFF3A1D3F.toInt(), 0xFF8A4A2A.toInt())
        )
        fallback = View(c)
        fallback.background = g
        addView(fallback, LayoutParams(U.MATCH, U.MATCH))
        iv = Array(2) {
            ImageView(c).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                alpha = 0f
                pivotX = U.W / 2f
                pivotY = U.H / 2f
                addView(this, LayoutParams(U.MATCH, U.MATCH))
            }
        }
    }

    fun setDriftMs(ms: Long) {
        driftMs = ms
    }

    fun hasImage(): Boolean = front >= 0

    fun show(b: Bitmap?) {
        if (b == null) return
        val next = if (front < 0) 0 else 1 - front
        val n = iv[next]
        n.animate().cancel()
        n.setImageBitmap(b)
        n.bringToFront()
        n.alpha = 0f
        n.animate().alpha(1f).setDuration(if (front < 0) 500 else 700).start()
        drift[next]?.cancel()
        flip++
        n.scaleX = 1f
        n.scaleY = 1f
        n.translationX = 0f
        n.translationY = 0f
        driftView = n
        driftStart = System.currentTimeMillis() + 3000 // rest on the picture a moment first
        removeCallbacks(driftTick)
        postDelayed(driftTick, 3000)
        val old = front
        front = next
        if (old >= 0) {
            val o = iv[old]
            postDelayed({
                if (front != old) {
                    o.alpha = 0f
                    o.setImageDrawable(null) // let the old picture's memory go
                    drift[old]?.cancel()
                }
            }, 760)
        }
    }

    fun pause() {
        if (!paused) pausedAt = System.currentTimeMillis()
        paused = true
        removeCallbacks(driftTick)
    }

    fun resume() {
        if (paused && pausedAt > 0) driftStart += System.currentTimeMillis() - pausedAt
        pausedAt = 0
        paused = false
        removeCallbacks(driftTick)
        if (driftView != null) post(driftTick)
    }

    override fun capture(dst: Bitmap, canvas: Canvas): Boolean {
        if (width == 0) return false
        canvas.drawColor(Color.BLACK)
        canvas.save()
        canvas.scale(dst.width / width.toFloat(), dst.height / height.toFloat())
        try {
            draw(canvas)
        } catch (_: Throwable) {
            canvas.restore()
            return false
        }
        canvas.restore()
        return true
    }
}
