package com.moratv.glass.gentv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.widget.FrameLayout
import kotlin.math.min
import kotlin.math.roundToInt

/** A slab of Liquid Glass. Children are drawn on top of it. */
open class GlassPanel(ctx: Context, var source: GlassScene?, radius: Number) : FrameLayout(ctx) {
    var radius = radius.u
        set(v) {
            field = v
            stale()
        }

    /** Backdrop blur. Small values keep the scene recognisable, as on the dock and Control Center. */
    var blur = 7.u
    var depth = 26.u
    var refraction = 46.u

    /** Fill on top of the glass; white glass for the dock, dark glass behind text. */
    var tint = black(0.22f)

    /** 0 = glass, 1 = solid white. Focused controls fill with light like on tvOS. */
    var lit = 0f
        set(v) {
            val n = v.coerceIn(0f, 1f)
            if (field != n) {
                field = n
                invalidate()
            }
        }

    /** Soft light from the front, a white glow and a faint reflection. */
    var gleam = 0.18f

    /** When false the backdrop is not re-photographed and the last frame stays, like a still control. */
    var live = true

    /** When true this panel is part of a [Liquid] surface and does not draw its own lens. */
    internal var pool: Liquid? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val rect = RectF()
    private var mesh: Any? = null
    private var shaded: Any? = null
    private var backdrop: Bitmap? = null
    private var backdropW = 0
    private var backdropH = 0
    private var backdropVersion = -1
    private var card: Bitmap? = null

    init {
        setWillNotDraw(false)
        clipChildren = false
        Glass.init(ctx)
        Glass.attach(this)
    }

    /** The real panel rectangle; cards that hang out of their bounds draw at a shift. */
    protected open val paneLeft get() = 0f
    protected open val paneTop get() = 0f
    protected open val paneWidth get() = width - paneLeft * 2
    protected open val paneHeight get() = height - paneTop * 2

    fun stale() {
        backdropVersion = -1
        card = null
        invalidate()
    }

    /** How strongly the panel looks like glass, from 0 (plain) to 1 (full lens). */
    protected open fun glassAmount(): Float = 1f

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) stale()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Glass.attach(this)
        stale()
    }

    override fun onDraw(canvas: Canvas) {
        val w = paneWidth.toInt()
        val h = paneHeight.toInt()
        if (w < 2 || h < 2) return
        val r = radius.coerceAtMost(min(w, h) / 2f)
        val pooled = pool?.active() == true
        if (!pooled) {
            val amount = glassAmount().coerceIn(0f, 1f)
            val scene = source
            val snap = scene?.snapshot()
            val node = scene?.node()
            val drew = amount > 0.01f && when {
                Glass.solid -> false
                Glass.engine == Engine.SHADER && node != null && Build.VERSION.SDK_INT >= 33 -> {
                    if (shaded !is ShaderLens) shaded = ShaderLens()
                    Glass.drawing = true
                    try {
                        val spec = LensSpec(w, h, r, depth, refraction * amount, blur * amount.coerceAtLeast(0.15f), Glass.dispersion, Glass.saturation, Glass.brightness, 0, Glass.edge, resources.displayMetrics.density, spot(r))
                        (shaded as ShaderLens).draw(canvas, node, paneLeft, paneTop, spec)
                    } finally {
                        Glass.drawing = false
                    }
                }
                Glass.engine != Engine.CPU && snap != null && Build.VERSION.SDK_INT >= 29 -> {
                    if (mesh !is MeshLens) mesh = MeshLens()
                    val spec = LensSpec(w, h, r, depth, refraction * amount, blur * amount.coerceAtLeast(0.15f), Glass.dispersion, Glass.saturation, Glass.brightness, 0, Glass.edge)
                    (mesh as MeshLens).draw(canvas, snap, paneLeft, paneTop, spec)
                }
                snap != null -> drawRefraction(canvas, snap, w, h, r, amount)
                else -> false
            }
            if (!drew) {
                if (amount <= 0.01f) {
                    paint.shader = null
                    paint.color = 0
                } else {
                    val bw = maxOf(48, w / 6)
                    val bh = maxOf(48, h / 6)
                    val shot = card(w, h, bw, bh)
                    matrix.reset()
                    matrix.setScale(w.toFloat() / bw, h.toFloat() / bh)
                    matrix.postTranslate(paneLeft, paneTop)
                    paint.shader = BitmapShader(shot, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { it.setLocalMatrix(matrix) }
                    paint.color = -1
                }
                rect.set(paneLeft, paneTop, paneLeft + w, paneTop + h)
                canvas.drawRoundRect(rect, r, r, paint)
            }
            drawFrost(canvas, w, h, r)
        }
        drawRim(canvas, w, h, r)
        if (lit > 0.001f) {
            val p = lit
            paint.shader = null
            paint.color = white((0.08f + 0.84f * p).coerceIn(0f, 1f))
            rect.set(paneLeft, paneTop, paneLeft + w, paneTop + h)
            canvas.drawRoundRect(rect, r, r, paint)
        }
    }

    private fun card(w: Int, h: Int, bw: Int, bh: Int): Bitmap {
        val cached = card
        if (cached != null && cached.width == bw && cached.height == bh) return cached
        val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val base = (tint ushr 24) > 0
        b.eraseColor(Glass.fillColor(if (base) 0.34f else 0.96f))
        if (base) {
            val c = Canvas(b)
            val p = Paint()
            p.color = tint
            c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), p)
        }
        card = b
        return b
    }

    private fun drawRefraction(canvas: Canvas, source: Bitmap, w: Int, h: Int, r: Float, amount: Float): Boolean {
        val scale = sampleScale(w, h)
        val bw = maxOf(48, (w * scale).roundToInt())
        val bh = maxOf(48, (h * scale).roundToInt())
        val bitmap = ensureBackdrop(bw, bh) ?: return false
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val root = (rootView as? FrameLayout) ?: return false
        val scene = this.source ?: return false
        val ref = IntArray(2)
        scene.getLocationOnScreen(ref)
        val left = (loc[0] - ref[0] + paneLeft) / 4f
        val top = (loc[1] - ref[1] + paneTop) / 4f
        val need = live || backdropVersion != scene.version || backdropW != bw || backdropH != bh
        if (need) {
            Native.refract(source, bitmap, left, top, scale * 4f, r, depth, refraction * amount, Glass.dispersion)
            backdropVersion = scene.version
        }
        matrix.reset()
        matrix.setScale(w.toFloat() / bw, h.toFloat() / bh)
        matrix.postTranslate(paneLeft, paneTop)
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { it.setLocalMatrix(matrix) }
        paint.color = -1
        rect.set(paneLeft, paneTop, paneLeft + w, paneTop + h)
        canvas.drawRoundRect(rect, r, r, paint)
        return true
    }

    private fun drawFrost(canvas: Canvas, w: Int, h: Int, r: Float) {
        rect.set(paneLeft, paneTop, paneLeft + w, paneTop + h)
        if ((tint ushr 24) != 0) {
            paint.shader = null
            paint.color = tint
            canvas.drawRoundRect(rect, r, r, paint)
        }
        if (gleam > 0f && lit < 0.5f) {
            val g = (0.10f * gleam * Glass.opacity).coerceIn(0f, 0.22f)
            paint.shader = android.graphics.LinearGradient(paneLeft, paneTop, paneLeft, paneTop + h, intArrayOf(white(g * 1.4f), 0, 0, white(g * 0.6f)), floatArrayOf(0f, 0.22f, 0.78f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(rect, r, r, paint)
            val cx = paneLeft + w * 0.28f
            val cy = paneTop + h * 0.28f
            glossPaint.shader = RadialGradient(cx, cy, min(w, h) * 0.55f, intArrayOf(white(g * 2.2f), white(g * 0.25f), 0), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(rect, r, r, glossPaint)
            shadePaint.shader = RadialGradient(paneLeft + w * 0.78f, paneTop + h * 0.82f, min(w, h) * 0.65f, intArrayOf(black(g * 0.9f), 0), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(rect, r, r, shadePaint)
        }
    }

    private fun drawRim(canvas: Canvas, w: Int, h: Int, r: Float) {
        val strong = lit > 0.2f
        edgePaint.style = Paint.Style.STROKE
        edgePaint.strokeWidth = 1.u
        edgePaint.shader = android.graphics.LinearGradient(
            paneLeft, paneTop, paneLeft, paneTop + h,
            intArrayOf(white(if (strong) 0.85f else 0.42f), white(if (strong) 0.45f else 0.10f), white(if (strong) 0.55f else 0.22f)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
        )
        rect.set(paneLeft + 0.5f, paneTop + 0.5f, paneLeft + w - 0.5f, paneTop + h - 0.5f)
        canvas.drawRoundRect(rect, r, r, edgePaint)
    }

    private fun ensureBackdrop(w: Int, h: Int): Bitmap? {
        val current = backdrop
        if (current != null && current.width == w && current.height == h) return current
        current?.recycle()
        val created = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        backdrop = created
        backdropW = w
        backdropH = h
        backdropVersion = -1
        return created
    }

    private fun sampleScale(w: Int, h: Int): Float = when {
        maxOf(w, h) >= 900 -> 0.18f
        maxOf(w, h) >= 500 -> 0.24f
        else -> 0.32f
    }

    private fun spot(r: Float): Spot? {
        if (gleam <= 0f || lit >= 0.5f) return null
        return Spot(paneWidth * 0.28f, paneHeight * 0.28f, min(paneWidth, paneHeight) * 0.55f, 0.18f * gleam * Glass.opacity)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        (mesh as? MeshLens)?.discard(); mesh = null
        (shaded as? ShaderLens)?.discard(); shaded = null
        backdrop?.recycle(); backdrop = null; card = null
        Glass.detach(this)
    }
}