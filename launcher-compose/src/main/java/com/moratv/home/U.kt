package com.moratv.home

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Small helpers shared by the whole launcher. Sizes are written in "design units" on a 1280x720 board. */
object U {
    var k: Float = 1.5f
    var W: Int = 1920
    var H: Int = 1080
    @Volatile var lowMemoryDevice: Boolean = false
        private set

    @JvmField val MAIN: Handler = Handler(Looper.getMainLooper())
    @JvmField val IO: ExecutorService = Executors.newFixedThreadPool(3)

    val THIN: Typeface? = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    val LIGHT: Typeface? = Typeface.create("sans-serif-light", Typeface.NORMAL)
    val REG: Typeface? = Typeface.create("sans-serif", Typeface.NORMAL)
    val MED: Typeface? = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val BOLD: Typeface? = Typeface.create("sans-serif", Typeface.BOLD)
    val COND: Typeface? = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    // Preference keys
    const val P_MODE: String = "mode" // "scenes" | "nuvio"
    const val P_SCENE_SECS: String = "scene_secs"
    const val P_SCENES_OFF: String = "scenes_off" // comma separated ids that are switched off
    const val P_START_MARS: String = "start_mars"
    const val P_LIFT: String = "lift_astronaut"
    const val P_AMBIENT_MIN: String = "ambient_min"
    const val P_AMBIENT_CYCLE: String = "ambient_art_cycle"
    const val P_HERO_SECS: String = "hero_secs"
    const val P_TRAILER_DELAY: String = "trailer_delay_secs"
    const val P_HERO_FILL: String = "hero_fill"
    const val P_NAME: String = "name"
    const val P_GREET: String = "greet"
    const val P_GLASS: String = "glass"
    const val P_SOUND: String = "scene_sound"
    const val P_EFFECT: String = "home_effect" // 0 off, 1 snow, 2 rain, 3 fireflies, 4 stars
    const val P_SETUP_DONE: String = "setup_done"

    const val MODE_SCENES: String = "scenes"
    const val MODE_NUVIO: String = "nuvio"

    const val NUVIO: String = "com.nuvio.app"

    const val WRAP: Int = FrameLayout.LayoutParams.WRAP_CONTENT
    const val MATCH: Int = FrameLayout.LayoutParams.MATCH_PARENT

    @JvmStatic fun init(a: Activity) {
        val activityManager = a.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        lowMemoryDevice = activityManager?.isLowRamDevice == true ||
            (activityManager?.memoryClass ?: Int.MAX_VALUE) <= 192 ||
            memoryInfo.totalMem in 1..(2L * 1024 * 1024 * 1024)
        (IO as? ThreadPoolExecutor)?.corePoolSize = if (lowMemoryDevice) 1 else 3
        Img.configureCache(lowMemoryDevice)
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        a.windowManager.defaultDisplay.getRealMetrics(dm)
        W = max(dm.widthPixels, dm.heightPixels)
        H = min(dm.widthPixels, dm.heightPixels)
        k = W / 1280f
    }

    fun s(v: Float): Int = (v * k).roundToInt()
    fun s(v: Int): Int = (v * k).roundToInt()

    fun f(v: Float): Float = v * k
    fun f(v: Int): Float = v * k

    @JvmStatic fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("home", Context.MODE_PRIVATE)

    fun mode(c: Context?): String = MODE_NUVIO

    fun text(c: Context, s: String?, size: Float, color: Int, tf: Typeface?): TextView {
        val t = TextView(c)
        t.text = s
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, f(size))
        t.setTextColor(color)
        val w = when {
            tf === THIN || tf === LIGHT -> 300
            tf === MED -> 600
            tf === BOLD -> 800
            tf === COND -> 700
            else -> 450
        }
        t.typeface = V.font(c, w)
        t.includeFontPadding = false
        return t
    }

    fun alpha(color: Int, a: Float): Int = Color.argb(
        (max(0f, min(1f, a)) * 255f).roundToInt(),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )

    fun mix(a: Int, b: Int, t: Float): Int = Color.argb(
        (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t).roundToInt(),
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).roundToInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).roundToInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).roundToInt()
    )

    fun round(color: Int, radiusUnits: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = f(radiusUnits)
    }

    fun ring(fill: Int, stroke: Int, strokeUnits: Float, radiusUnits: Float): GradientDrawable =
        round(fill, radiusUnits).apply {
            setStroke(max(1, s(strokeUnits)), stroke)
        }

    fun flp(w: Int, h: Int, gravity: Int): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(w, h).apply { this.gravity = gravity }

    fun flp(w: Int, h: Int, gravity: Int, l: Float, t: Float, r: Float, b: Float): FrameLayout.LayoutParams =
        flp(w, h, gravity).apply { setMargins(s(l), s(t), s(r), s(b)) }

    fun llp(w: Int, h: Int): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h)

    fun llp(w: Int, h: Int, l: Float, t: Float, r: Float, b: Float): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h).apply { setMargins(s(l), s(t), s(r), s(b)) }

    fun row(c: Context): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun col(c: Context): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun gone(v: View?, gone: Boolean) {
        if (v != null) v.visibility = if (gone) View.GONE else View.VISIBLE
    }

    fun greeting(hour: Int): String = when {
        hour < 5 -> "Good night"
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else -> "Good evening"
    }
}
