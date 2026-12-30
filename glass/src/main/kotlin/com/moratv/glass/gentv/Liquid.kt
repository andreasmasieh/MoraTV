package com.moratv.glass.gentv

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.view.View

/**
 * One liquid surface made of several panels. Lies behind them and draws their glass in a single
 * pass, so panels that come near each other flow together. Where the GPU path is not available
 * every panel draws its own glass and nothing else changes.
 */
@SuppressLint("ViewConstructor")
class Liquid(ctx: Context, private val source: GlassScene) : View(ctx) {
    private val members = ArrayList<GlassPanel>()
    private val drops = ArrayList<Drop>()
    private var lens: Any? = null
    private val here = IntArray(2)
    private val there = IntArray(2)

    /** How far apart drops still reach for each other, in pixels. */
    var melt = 0f

    fun add(p: GlassPanel) {
        if (members.size >= 12) return
        members += p
        drops += Drop()
        p.pool = this
    }

    fun remove(p: GlassPanel) {
        val i = members.indexOf(p)
        if (i < 0) return
        members.removeAt(i)
        drops.removeAt(i)
        p.pool = null
    }

    fun clear() {
        members.forEach { it.pool = null }
        members.clear()
        drops.clear()
    }

    /** True when the liquid can draw these panels as one surface on this device. */
    fun active(): Boolean = Glass.shaded && Build.VERSION.SDK_INT >= 33 && members.size in 2..12

    override fun onDraw(c: android.graphics.Canvas) {
        if (!active() || width < 2 || height < 2) return
        getLocationOnScreen(here)
        for (i in members.indices) {
            val p = members[i]
            val d = drops[i]
            p.getLocationOnScreen(there)
            val left = (there[0] - here[0]).toFloat()
            val top = (there[1] - here[1]).toFloat()
            val w = p.width.toFloat()
            val h = p.height.toFloat()
            d.cx = left + w / 2f
            d.cy = top + h / 2f
            d.hw = w / 2f
            d.hh = h / 2f
            d.r = p.radius.coerceAtMost(minOf(w, h) / 2f) + melt
        }
        val scene = source.node() ?: return
        val spec = LensSpec(width, height, 0f, Glass.depth, Glass.refraction, Glass.blur.toFloat(), Glass.dispersion, Glass.saturation, Glass.brightness, pixel = resources.displayMetrics.density)
        if (lens !is ShaderLens) lens = ShaderLens(liquid = true)
        val dst = (c as? GpuCanvas)?.node ?: return
        (lens as ShaderLens).into(dst, scene, spec, drops)
    }

    /** A canvas that can take a RenderNode, i.e. the hardware canvas of this view. */
    internal class GpuCanvas(val node: android.graphics.RenderNode) : android.graphics.Canvas() {
        init {
            // The liquid draws by handing a RenderNode to the window; nothing is drawn into this bitmap.
            super.setBitmap(android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888))
        }
    }

    /** Asks the window to draw this view through [Canvas] so the lens can reach the frame. */
    internal class Host(ctx: Context) : View(ctx) {
        var liquid: Liquid? = null
        private var node: android.graphics.RenderNode? = null
        override fun onDraw(canvas: android.graphics.Canvas) {
            val l = liquid ?: return
            if (!l.active()) return
            if (Build.VERSION.SDK_INT < 29) return
            val hw = canvas.isHardwareAccelerated
            if (hw && Build.VERSION.SDK_INT >= 33) {
                val n = node ?: android.graphics.RenderNode("gen-liquid").also { node = it }
                l.onDraw(GpuCanvas(n))
                if (n.hasDisplayList()) canvas.drawRenderNode(n)
            }
        }
    }
}