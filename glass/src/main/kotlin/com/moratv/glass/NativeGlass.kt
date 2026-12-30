package com.moratv.glass

import android.graphics.Bitmap

/**
 * Native Gen TV OS glass engine (ported from Gencode399/Gen-Tv-os-Lahuncher-).
 * CPU blur/vivid/refract/mesh/net used as fallback when GPU shader path is unavailable.
 */
internal object NativeGlass {
    @Volatile private var loaded = false
    @Volatile private var available = false

    fun ensureLoaded(): Boolean {
        if (loaded) return available
        synchronized(this) {
            if (loaded) return available
            available = try {
                System.loadLibrary("moratv_glass")
                true
            } catch (_: Throwable) {
                false
            }
            loaded = true
            return available
        }
    }

    val isAvailable: Boolean get() = ensureLoaded()

    @JvmStatic external fun blur(bitmap: Bitmap, radius: Int)
    @JvmStatic external fun vivid(bitmap: Bitmap, saturation: Float, brightness: Float)
    @JvmStatic external fun refract(
        srcBitmap: Bitmap,
        dstBitmap: Bitmap,
        srcX: Float,
        srcY: Float,
        scale: Float,
        radius: Float,
        depth: Float,
        refraction: Float,
        dispersion: Float,
    ): Boolean
    @JvmStatic external fun mesh(dst: Bitmap, colors: IntArray, seed: Int)
    @JvmStatic external fun net(
        w: Float, h: Float, radius: Float, depth: Float, refraction: Float, dispersion: Float, edge: Float,
        at: FloatArray, plain: FloatArray, red: FloatArray, blue: FloatArray, light: IntArray,
    )
}