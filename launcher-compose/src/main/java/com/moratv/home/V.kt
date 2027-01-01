package com.moratv.home

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Design tokens and building blocks in the style of Veil (github.com/trbrnt/Veil): calm dark base,
 * artwork-led accent, Manrope type, glass pills that fill with the accent when focused.
 * Sizes are in Veil's dp: the UI is drawn for 1920x1080 at 2 px per dp.
 *
 * Classic is the only available UI look.
 */
object V {
    var BG: Int = 0xFF17131F.toInt()
    const val TEXT: Int = 0xFFF4F5F7.toInt()
    const val INK: Int = 0xFF111318.toInt()
    const val GLASS: Int = 0x14FFFFFF
    const val GLASS_STRONG: Int = 0x1FFFFFFF
    const val LINE: Int = 0x29FFFFFF

    // Keyed view tags (application resource id range, so they never clash with String tags).
    const val R_DIM: Int = 0x7f0f0101
    const val R_ORIG: Int = 0x7f0f0103

    /** Accents: id, name, background, accent. "haze" is the first-install house accent. */
    val ACCENTS: Array<Array<String>> = arrayOf(
        arrayOf("ember", "Ember", "#1B1411", "#FFA45C"),
        arrayOf("veil", "Veil", "#15171C", "#D9FF6B"),
        arrayOf("aurora", "Aurora", "#0E1621", "#5EF0C2"),
        arrayOf("haze", "Haze", "#17131F", "#C9B8FF"),
        arrayOf("glacier", "Glacier", "#0F1820", "#8FD3FF"),
        arrayOf("bloom", "Bloom", "#1D1217", "#FF8FB1"),
        arrayOf("mono", "Mono", "#121212", "#F4F5F7"),
        arrayOf("gilded", "Gilded", "#0F1116", "#F2C94C"),
        arrayOf("christmas", "Christmas", "#142418", "#F2C94C"),
    )

    // Kept as an alias for code that still says THEMES; these are accents, not UI themes.
    val THEMES: Array<Array<String>> = ACCENTS

    /** UI themes currently share the Classic renderer; Classic2 is a selectable duplicate. */
    val UI_THEMES: Array<Array<String>> = arrayOf(
        arrayOf("classic", "Classic"),
        arrayOf("classic2", "Frosted Glass"),
    )

    const val P_UI_THEME: String = "ui_theme"
    const val UI_CLASSIC: String = "classic"
    const val UI_CLASSIC2: String = "classic2"

    fun uiThemeId(c: Context?): String {
        val prefs = c?.let { U.prefs(it) } ?: return UI_CLASSIC
        val savedTheme = prefs.getString(P_UI_THEME, UI_CLASSIC) ?: UI_CLASSIC
        val theme = if (UI_THEMES.any { it[0] == savedTheme }) savedTheme else UI_CLASSIC
        if (savedTheme != theme) prefs.edit().putString(P_UI_THEME, theme).apply()
        return theme
    }

    fun isChristmas(c: Context): Boolean =
        "christmas" == U.prefs(c).getString("theme", "haze")

    var themeAccent: Int = 0xFFC9B8FF.toInt()

    /** Accent picked from the current artwork (null = accent setting). */
    var artAccent: Int? = null

    /** Set from the "accent_on" setting; when false, accent() returns the neutral text colour. */
    var accentOn: Boolean = true

    @JvmStatic fun accent(): Int {
        if (!accentOn) return TEXT
        return artAccent ?: themeAccent
    }

    /** Slightly translucent accent used for the focused/selected fill (not a solid accent). */
    fun accentTint(): Int = U.alpha(accent(), 0.30f)

    /** Contrasting foreground for text and icons drawn on top of an accent-filled selection. */
    fun onAccent(): Int {
        val c = accent()
        val lum = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
        return if (lum > 0.58f) INK else TEXT
    }

    fun loadTheme(c: Context) {
        uiThemeId(c)
        accentOn = U.prefs(c).getBoolean("accent_on", true)
        val id = U.prefs(c).getString("theme", "haze")
        for (t in ACCENTS) {
            if (t[0] == id) {
                BG = Color.parseColor(t[2])
                themeAccent = Color.parseColor(t[3])
                Ui.accent = accent()
                Glass.refreshTint()
                return
            }
        }
        Ui.accent = accent()
        Glass.refreshTint()
    }


    var scale: Float = 1f

    @JvmStatic fun init(c: Context) {
        val dm = c.resources.displayMetrics
        val w = max(dm.widthPixels, dm.heightPixels)
        scale = w / 960f // 960 dp across the screen, like Veil
        loadTheme(c)
    }

    @JvmStatic fun dp(v: Float): Int = (v * scale).roundToInt()
    @JvmStatic fun dp(v: Int): Int = (v * scale).roundToInt()
    @JvmStatic fun dpf(v: Float): Float = v * scale
    @JvmStatic fun dpf(v: Int): Float = v * scale

    // ------------------------------------------------------------------ Manrope
    private val fonts: MutableMap<Int, Typeface?> = HashMap()

    @JvmStatic fun font(c: Context, weight: Int): Typeface? {
        fonts[weight]?.let { return it }
        val t = try {
            Typeface.Builder(c.assets, "manrope.ttf")
                .setFontVariationSettings("'wght' $weight")
                .setWeight(weight)
                .build()
        } catch (_: Throwable) {
            Typeface.create("sans-serif", if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
        }
        fonts[weight] = t
        return t
    }

    @JvmStatic fun text(c: Context, s: String?, sp: Float, weight: Int, color: Int): TextView =
        TextView(c).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(sp))
            typeface = font(c, weight)
            setTextColor(color)
            includeFontPadding = false
        }

    @JvmStatic fun caps(c: Context, s: String?, sp: Float, color: Int): TextView =
        text(c, s, sp, 700, color).apply {
            letterSpacing = 0.14f
            isAllCaps = true
        }

    @JvmStatic fun shape(fill: Int, radiusDp: Float, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dpf(radiusDp)
            if (stroke != 0) setStroke(max(1, dp(1f)), stroke)
        }

    fun round(v: View, radiusDp: Float) {
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) {
                val r = if (radiusDp < 0) view.height / 2f else dpf(radiusDp)
                o.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
        v.clipToOutline = true
    }

    fun circle(v: View) {
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) {
                o.setOval(0, 0, view.width, view.height)
            }
        }
        v.clipToOutline = true
    }

    // ------------------------------------------------------------------ pills
    /** A Veil pill: glass capsule with a hairline, accent fill with contrast text when focused. */
    fun pill(c: Context, heightDp: Float, padStart: Float, padEnd: Float): LinearLayout {
        val p = LinearLayout(c)
        p.orientation = LinearLayout.HORIZONTAL
        p.gravity = Gravity.CENTER_VERTICAL
        p.setPadding(dp(padStart), 0, dp(padEnd), 0)
        p.isFocusable = true
        p.isFocusableInTouchMode = true
        p.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(heightDp))
        val r = heightDp / 2f
        p.background = shape(GLASS, r, LINE)
        p.setOnFocusChangeListener { _, has -> stylePill(p, has, r, null) }
        return p
    }

    fun stylePill(p: ViewGroup, focused: Boolean, radiusDp: Float, extra: Runnable?) {
        p.background = if (focused) shape(accentTint(), radiusDp, 0) else shape(GLASS, radiusDp, LINE)
        tint(p, TEXT)
        p.animate().scaleX(if (focused) 1.03f else 1f).scaleY(if (focused) 1.03f else 1f)
            .setDuration(160).setInterpolator(DecelerateInterpolator()).start()
        extra?.run()
    }

    /** Recolour text and icons inside a pill. */
    fun tint(v: View?, color: Int) {
        when (v) {
            is TextView -> {
                if (v.getTag(R_ORIG) == null) v.setTag(R_ORIG, v.currentTextColor)
                v.setTextColor(color)
            }
            is Icon -> {
                if (v.getTag(R_ORIG) == null) v.setTag(R_ORIG, v.color())
                v.setColor(color)
            }
            is ViewGroup -> {
                for (i in 0 until v.childCount) tint(v.getChildAt(i), color)
            }
        }
    }

    /** Restores colours stored by the first [tint] call. */
    fun untint(v: View?) {
        when (v) {
            is TextView -> {
                val orig = v.getTag(R_ORIG)
                if (orig is Int) {
                    v.setTextColor(orig)
                    v.setTag(R_ORIG, null)
                }
            }
            is Icon -> {
                val orig = v.getTag(R_ORIG)
                if (orig is Int) {
                    v.setColor(orig)
                    v.setTag(R_ORIG, null)
                }
            }
            is ViewGroup -> {
                for (i in 0 until v.childCount) untint(v.getChildAt(i))
            }
        }
    }

    fun dim(t: TextView, alpha: Float): TextView {
        t.setTag(R_DIM, alpha)
        t.setTextColor(U.alpha(TEXT, alpha))
        return t
    }

    fun ellipsize(t: TextView) {
        t.setSingleLine(true)
        t.ellipsize = TextUtils.TruncateAt.END
    }

    fun unclipAll(root: View) {
        unclip(root)
        root.viewTreeObserver.addOnGlobalLayoutListener { unclip(root) }
    }

    private fun unclip(v: View?) {
        if (v !is ViewGroup) return
        val scrolls = v is android.widget.ScrollView ||
            v is android.widget.HorizontalScrollView ||
            v is android.widget.AbsListView
        if (!scrolls) {
            v.clipToPadding = false
            v.clipChildren = false
        }
        for (i in 0 until v.childCount) unclip(v.getChildAt(i))
    }

    @JvmStatic fun edge(c: Context): Int = U.prefs(c).getInt("edge", 64)

    /** Backgrounds (the first `bleed` children of root) stay full screen; the content moves in from the edges. */
    fun fit(a: Activity, bleed: Int) {
        val content = a.findViewById<View>(android.R.id.content)
        if (content != null) unclipAll(content)
        if (content !is ViewGroup) return
        if (content.childCount == 0) return
        val root = content.getChildAt(0) as? ViewGroup ?: return
        val s = 1f - 2f * (edge(a) - 48) / 960f
        for (i in bleed until root.childCount) {
            root.getChildAt(i).scaleX = s
            root.getChildAt(i).scaleY = s
        }
    }

    internal fun iconButton(c: Context, icon: Icon, label: String?): View {
        val b = FrameLayout(c).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            contentDescription = label
        }
        b.background = shape(GLASS_STRONG, 15f, 0)
        b.addView(icon, U.flp(dp(13f), dp(13f), Gravity.CENTER))
        icon.setColor(TEXT)
        b.setOnFocusChangeListener { _, has ->
            b.background = shape(if (has) accentTint() else GLASS_STRONG, 15f, 0)
            icon.setColor(TEXT)
            b.animate().scaleX(if (has) 1.1f else 1f).scaleY(if (has) 1.1f else 1f).setDuration(150).start()
        }
        return b
    }

    @JvmStatic fun image(c: Context, st: ImageView.ScaleType): ImageView =
        ImageView(c).apply { scaleType = st }
}
