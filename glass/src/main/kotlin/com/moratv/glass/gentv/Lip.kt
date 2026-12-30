package com.moratv.glass.gentv

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.view.View

/**
 * The thick glass rim of a page that is pouring open. The page itself is only cut to shape; this view
 * lies on top and bends its edges, so the page looks like the same glass it came out of.
 */
@SuppressLint("ViewConstructor")
class Lip(ctx: Context, private val source: GlassScene) : View(ctx) {
    private val at = Rect()
    private var radius = 0f
    private var power = 0f
    private var lens: Any? = null
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init {
        visibility = INVISIBLE
    }

    /** [strength] 1 = thick glass, 0 = gone. */
    fun around(r: Rect, corner: Float, strength: Float) {
        at.set(r)
        radius = corner
        power = strength.coerceIn(0f, 1f)
        visibility = if (power > 0.01f && !Glass.solid) VISIBLE else INVISIBLE
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        if (at.width() < 8 || at.height() < 8) return
        if (Build.VERSION.SDK_INT >= 33) {
            val node = source.node()
            if (node != null) {
                if (lens !is ShaderLens) lens = ShaderLens()
                val spec = LensSpec(
                    width, height, radius, 28f.u, 46f.u * power, 10f * power + 1f, Glass.dispersion,
                    1f + 0.15f * power, 0.04f * power, 0, 0.95f, resources.displayMetrics.density,
                )
                if ((lens as ShaderLens).draw(c, node, 0f, 0f, spec)) {
                    edge(c)
                    return
                }
            }
        }
        val snap = source.snapshot() ?: return
        if (Build.VERSION.SDK_INT >= 29) {
            if (lens !is MeshLens) lens = MeshLens()
            val spec = LensSpec(width, height, radius, 28f.u, 46f.u * power, 10f * power + 1f, Glass.dispersion, 1f + 0.15f * power, 0.04f * power, 0, 0.95f)
            (lens as MeshLens).draw(c, snap, 0f, 0f, spec)
            edge(c)
        }
    }

    private fun edge(c: Canvas) {
        val a = (power * 90).toInt().coerceIn(0, 120)
        line.strokeWidth = 1.5f.u
        line.color = white(a / 255f)
        val r = at
        c.drawRoundRect(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat(), radius, radius, line)
    }
}