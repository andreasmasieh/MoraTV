package com.moratv.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.roundToInt

/** Cards, pills and buttons with TV focus behaviour. */
internal object Ui {
    var accent: Int = 0xFFFFB36B.toInt()

    fun rounded(v: View, radiusUnits: Float) {
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) {
                o.setRoundRect(0, 0, view.width, view.height, U.f(radiusUnits))
            }
        }
        v.clipToOutline = true
    }

    /** Grow + ring + shadow when focused. */
    fun focusCard(card: View, ring: View?, scale: Float, onFocus: Runnable?) {
        card.isFocusable = true
        card.isFocusableInTouchMode = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                card.outlineSpotShadowColor = accent
                card.outlineAmbientShadowColor = accent
            } catch (_: Throwable) {
            }
        }
        card.setOnFocusChangeListener { v, has ->
            v.animate()
                .scaleX(if (has) scale else 1f)
                .scaleY(if (has) scale else 1f)
                .translationZ(if (has) U.f(14f) else 0f)
                .setDuration(if (has) 180 else 150)
                .setInterpolator(DecelerateInterpolator())
                .start()
            ring?.animate()?.alpha(if (has) 1f else 0f)?.setDuration(150)?.start()
            if (has && onFocus != null) onFocus.run()
        }
    }

    fun ring(c: Context, radiusUnits: Float): View {
        val r = View(c)
        val g = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            cornerRadius = U.f(radiusUnits)
            setStroke(max(2, U.s(2.6f)), accent)
        }
        r.background = g
        r.alpha = 0f
        r.isDuplicateParentStateEnabled = false
        return r
    }

    /** 16:9 app card: the app's own TV banner, or its icon on a colour wash with the name. */
    fun appCard(c: Context, a: Apps.App, w: Int, h: Int): FrameLayout {
        val card = FrameLayout(c)
        card.layoutParams = FrameLayout.LayoutParams(w, h)
        rounded(card, 12f)
        card.elevation = U.f(2f)
        if (a.banner != null) {
            val iv = ImageView(c).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageDrawable(a.banner)
            }
            card.setBackgroundColor(0xFF15171C.toInt())
            card.addView(iv, FrameLayout.LayoutParams(U.MATCH, U.MATCH))
        } else {
            val bg = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(U.mix(a.color, 0xFFFFFFFF.toInt(), 0.12f), U.mix(a.color, 0xFF000000.toInt(), 0.45f))
            )
            card.background = bg
            val iv = ImageView(c).apply {
                setImageDrawable(a.icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val iconSize = (h * 0.46f).roundToInt()
            card.addView(
                iv,
                U.flp(iconSize, iconSize, Gravity.CENTER_HORIZONTAL or Gravity.TOP, 0f, h * 0.13f / U.k, 0f, 0f)
            )
            val t = U.text(c, a.label, 11.5f, 0xEEFFFFFF.toInt(), U.MED).apply {
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
            }
            card.addView(t, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 8f, 0f, 8f, 9f))
        }
        val r = ring(c, 12f)
        card.addView(r, FrameLayout.LayoutParams(U.MATCH, U.MATCH))
        card.tag = r
        card.contentDescription = a.label
        return card
    }

    /** Card for a film or show (artwork with title, optional progress). */
    fun mediaCard(c: Context, it: ContinueWatchlist.Item, w: Int, h: Int, showTitle: Boolean): FrameLayout {
        val card = FrameLayout(c)
        card.layoutParams = FrameLayout.LayoutParams(w, h)
        rounded(card, 12f)
        card.setBackgroundColor(0xFF1A1C22.toInt())
        card.elevation = U.f(2f)
        val iv = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        card.addView(iv, FrameLayout.LayoutParams(U.MATCH, U.MATCH))
        val art = Img.sized(it.cardArt(), "w500")
        if (!art.isNullOrEmpty()) {
            Img.load(c, art, max(w, 320)) { b ->
                if (b != null) {
                    iv.setImageBitmap(b)
                    iv.alpha = 0f
                    iv.animate().alpha(1f).setDuration(250).start()
                }
            }
        }
        if (showTitle) {
            val shade = View(c).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0x00000000, 0x00000000, 0xCC000000.toInt())
                )
            }
            card.addView(shade, FrameLayout.LayoutParams(U.MATCH, U.MATCH))
            val t = U.text(c, it.title, 11.5f, 0xFFFFFFFF.toInt(), U.MED).apply {
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
            }
            card.addView(t, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 10f, 0f, 10f, if (it.progress() > 0f) 13f else 8f))
        }
        if (it.progress() > 0f) {
            val track = View(c).apply { background = U.round(0x55FFFFFF, 2f) }
            card.addView(track, U.flp(U.MATCH, U.s(3f), Gravity.BOTTOM, 10f, 0f, 10f, 7f))
            val bw = ((w - U.s(20f)) * it.progress()).roundToInt()
            val fill = View(c).apply { background = U.round(accent, 2f) }
            card.addView(fill, U.flp(max(U.s(4f), bw), U.s(3f), Gravity.BOTTOM or Gravity.START, 10f, 0f, 0f, 7f))
        }
        val r = ring(c, 12f)
        card.addView(r, FrameLayout.LayoutParams(U.MATCH, U.MATCH))
        card.tag = r
        card.contentDescription = it.title
        return card
    }

    /** Tab / chip that gets a slight accent tint when focused. */
    fun pill(c: Context, label: String?, size: Float): TextView =
        U.text(c, label, size, 0xCCFFFFFF.toInt(), U.MED).apply {
            gravity = Gravity.CENTER
            setPadding(U.s(16f), 0, U.s(16f), 0)
            isFocusable = true
            isFocusableInTouchMode = true
            background = ColorDrawable(Color.TRANSPARENT)
        }

    fun stylePill(t: TextView, focused: Boolean, selected: Boolean) {
        when {
            focused -> {
                t.background = U.round(V.accentTint(), 18f)
                t.setTextColor(0xB3FFFFFF.toInt())
            }
            selected -> {
                t.background = U.ring(U.alpha(accent, 0.22f), accent, 1.5f, 18f)
                t.setTextColor(accent)
            }
            else -> {
                t.background = ColorDrawable(Color.TRANSPARENT)
                t.setTextColor(0xB3FFFFFF.toInt())
            }
        }
    }

    /** Round icon button for the top capsule. */
    fun iconButton(c: Context, icon: Icon, sizeUnits: Float, label: String?): FrameLayout {
        val b = FrameLayout(c)
        val s = U.s(sizeUnits)
        b.layoutParams = FrameLayout.LayoutParams(s, s)
        b.isFocusable = true
        b.isFocusableInTouchMode = true
        b.contentDescription = label
        val iconSize = (s * 0.52f).roundToInt()
        b.addView(icon, U.flp(iconSize, iconSize, Gravity.CENTER))
        b.setOnFocusChangeListener { v, has ->
            v.background = if (has) U.round(V.accentTint(), sizeUnits / 2f) else null
            icon.setColor(0xFFFFFFFF.toInt())
            v.animate().scaleX(if (has) 1.08f else 1f).scaleY(if (has) 1.08f else 1f).setDuration(140).start()
        }
        return b
    }

    /** Big rounded button ("Play in Nuvio"). */
    fun button(c: Context, icon: Icon?, label: String?, primary: Boolean): LinearLayout {
        val b = U.row(c)
        b.setPadding(U.s(if (primary) 20f else 18f), 0, U.s(22f), 0)
        b.isFocusable = true
        b.isFocusableInTouchMode = true
        val t = U.text(c, label, 15f, 0xFFFFFFFF.toInt(), U.MED)
        if (icon != null) b.addView(icon, U.llp(U.s(18f), U.s(18f), 0f, 0f, 10f, 0f))
        b.addView(t)
        val normal: Drawable = if (primary) U.round(0xF2FFFFFF.toInt(), 24f) else U.ring(0x33FFFFFF, 0x55FFFFFF, 1f, 24f)
        b.background = normal
        t.setTextColor(if (primary) 0xFF101114.toInt() else 0xFFFFFFFF.toInt())
        icon?.setColor(if (primary) 0xFF101114.toInt() else 0xFFFFFFFF.toInt())
        b.setOnFocusChangeListener { v, has ->
            if (has) {
                v.background = U.round(V.accentTint(), 24f)
                t.setTextColor(0xFFFFFFFF.toInt())
                icon?.setColor(0xFFFFFFFF.toInt())
            } else {
                v.background = normal
                t.setTextColor(if (primary) 0xFF101114.toInt() else 0xFFFFFFFF.toInt())
                icon?.setColor(if (primary) 0xFF101114.toInt() else 0xFFFFFFFF.toInt())
            }
            v.animate().scaleX(if (has) 1.06f else 1f).scaleY(if (has) 1.06f else 1f).setDuration(140).start()
        }
        return b
    }

    fun gradient(c: Context, o: GradientDrawable.Orientation, vararg colors: Int): View =
        View(c).apply { background = GradientDrawable(o, colors) }

    fun image(c: Context, b: Bitmap?): ImageView =
        ImageView(c).apply {
            setImageBitmap(b)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }

    /** Classic settings toggle: accent track with a sliding white knob. */
    internal class SettingsToggle(c: Context, private val compact: Boolean) : FrameLayout(c) {
        private val classicTrack = View(c)
        private val classicKnob = View(c)

        init {
            addView(classicTrack, LayoutParams(U.MATCH, U.MATCH))
            val knobSize = if (compact) 16f else 18f
            val margin = if (compact) 2f else 3f
            addView(
                classicKnob,
                U.flp(U.s(knobSize), U.s(knobSize), Gravity.CENTER_VERTICAL or Gravity.START, margin, 0f, margin, 0f)
            )
        }

        fun setChecked(checked: Boolean, color: Int) {
            classicTrack.background = U.round(if (checked) color else 0x40FFFFFF, if (compact) 10f else 12f)
            classicKnob.background = U.round(0xFFFFFFFF.toInt(), if (compact) 8f else 9f)
            classicKnob.translationX = if (checked) U.f(if (compact) 18f else 20f) else 0f
        }
    }
}
