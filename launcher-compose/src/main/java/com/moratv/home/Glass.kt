package com.moratv.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View

/** No-op stub: glass theme removed. */
internal object Glass {
    fun begin(c: Context?, o: Any?, s: Source?) {}
    fun end(o: Any?) {}
    fun pause(o: Any?) {}
    fun update() {}
    fun setPeriod(ms: Int) {}
    fun invalidateAll() {}
    fun setEnabled(e: Boolean) {}
    fun refreshTint() {}
    fun cachedScene(): Source? = null

    internal class Panel(host: View?, radiusDp: Float, tint: Int, fallbackColor: Int) : Drawable() {
        fun setGlassTint(t: Int) {}
        fun glassTint(): Int = 0
        fun setEdgeColor(color: Int) {}
        fun setLit(on: Boolean) {}
        fun setLit(value: Float) {}

        override fun draw(c: Canvas) {}
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    internal interface Source {
        fun capture(bmp: Bitmap, canvas: Canvas): Boolean
    }
}
