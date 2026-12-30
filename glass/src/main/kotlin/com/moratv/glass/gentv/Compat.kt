package com.moratv.glass.gentv

import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import com.moratv.glass.NativeGlass
import kotlin.math.roundToInt

internal val Number.u: Float get() = this.toFloat() * Resources.getSystem().displayMetrics.density

internal fun white(alpha: Float): Int = Color.argb((alpha.coerceIn(0f, 1f) * 255).roundToInt(), 255, 255, 255)
internal fun black(alpha: Float): Int = Color.argb((alpha.coerceIn(0f, 1f) * 255).roundToInt(), 0, 0, 0)

internal fun mix(a: Int, b: Int, t: Float): Int {
    val f = t.coerceIn(0f, 1f)
    val ar = Color.alpha(a) + ((Color.alpha(b) - Color.alpha(a)) * f).roundToInt()
    val rr = Color.red(a) + ((Color.red(b) - Color.red(a)) * f).roundToInt()
    val gr = Color.green(a) + ((Color.green(b) - Color.green(a)) * f).roundToInt()
    val br = Color.blue(a) + ((Color.blue(b) - Color.blue(a)) * f).roundToInt()
    return Color.argb(ar.coerceIn(0, 255), rr.coerceIn(0, 255), gr.coerceIn(0, 255), br.coerceIn(0, 255))
}

internal class Ramp(private vararg val colors: Int, private val stops: FloatArray? = null) {
    fun between(x0: Float, y0: Float, x1: Float, y1: Float): Shader {
        val s = stops ?: FloatArray(colors.size) { i -> if (colors.size <= 1) 0f else i.toFloat() / (colors.size - 1) }
        return LinearGradient(x0, y0, x1, y1, colors, s, Shader.TileMode.CLAMP)
    }
}

/** Minimal Native bridge matching Gen TV OS glass call sites. */
internal object Native {
    val ok: Boolean get() = NativeGlass.ensureLoaded()
    fun blur(bitmap: android.graphics.Bitmap, radius: Int) {
        if (NativeGlass.ensureLoaded()) NativeGlass.blur(bitmap, radius)
    }
    fun vivid(bitmap: android.graphics.Bitmap, saturation: Float, brightness: Float) {
        if (NativeGlass.ensureLoaded()) NativeGlass.vivid(bitmap, saturation, brightness)
    }
    fun refract(src: android.graphics.Bitmap, dst: android.graphics.Bitmap, x: Float, y: Float, scale: Float, radius: Float, depth: Float, refraction: Float, dispersion: Float) {
        if (NativeGlass.ensureLoaded()) NativeGlass.refract(src, dst, x, y, scale, radius, depth, refraction, dispersion)
    }
    fun mesh(dst: android.graphics.Bitmap, colors: IntArray, seed: Int) {
        if (NativeGlass.ensureLoaded()) NativeGlass.mesh(dst, colors, seed)
    }
    fun net(w: Float, h: Float, radius: Float, depth: Float, refraction: Float, dispersion: Float, edge: Float, at: FloatArray, plain: FloatArray, red: FloatArray, blue: FloatArray, light: IntArray) {
        if (NativeGlass.ensureLoaded()) NativeGlass.net(w, h, radius, depth, refraction, dispersion, edge, at, plain, red, blue, light)
    }
    fun pace(seconds: Float, period: Float, out: FloatArray): Boolean = false
}

/** Minimal stubs for Gen TV OS core dependencies used by Glass.kt. */
internal object Prefs {
    val quality = PrefKey("auto")
    val engine = PrefKey("auto")
    val engineWeak = PrefKey(false)
    val reduceTransparency = PrefKey(false)
    val glassOpacity = PrefKey(25)
    val glassFrost = PrefKey(100)
    val glassEdge = PrefKey(100)
    val contrast = PrefKey(false)
    val refraction = PrefKey(100)
    val autoTier = PrefKey(-1)
}
internal class PrefKey<T>(val default: T)
internal object Store {
    operator fun <T> get(key: PrefKey<T>): T = key.default
    operator fun <T> set(key: PrefKey<T>, value: T) { /* no-op in port */ }
}
internal object Os {
    val store: Store = Store
    val booted: Boolean = true
    lateinit var app: Context
    fun init(context: Context) { app = context.applicationContext }
}
internal object Boost {
    enum class Grade { LIGHT, MIDDLE, HIGH }
    object device { val grade: Grade = Grade.MIDDLE }
}