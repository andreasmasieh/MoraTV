package com.moratv.glass.gentv

import android.content.Context
import android.os.Build
import android.os.SystemClock
import java.util.WeakHashMap

/** Rendering quality, from a plain translucent fill to full refraction with colour dispersion. */
enum class Tier { LOW, MEDIUM, HIGH, ULTRA }

/**
 * How the lens is computed. It decides the cost, not the look:
 *  - SHADER: per pixel in AGSL, live every frame (Android 13+ with a graphics chip that keeps up)
 *  - MESH: a net of points over a small snapshot, almost free for any graphics chip (Android 10+)
 *  - CPU: the same optics in C++ (Android 9)
 */
enum class Engine { SHADER, MESH, CPU }

/**
 * Chooses how every glass surface looks and which engine draws it. The tier is the look: LOW is a
 * still, blurred picture with a rim, MEDIUM bends light, HIGH adds shadows and reflections, ULTRA
 * splits colours at the rim. All of them exist on every TV.
 */
object Glass {
    var tier = Tier.MEDIUM
        private set

    var engine = Engine.CPU
        private set

    /** True when the glass is drawn per pixel, which shapes that flow together need. */
    val shaded get() = engine == Engine.SHADER && tier >= Tier.HIGH

    val blur: Int get() = (blurF * frost).toInt().coerceAtLeast(if (tier == Tier.LOW) 0 else 1)
    val depth: Float get() = depthF
    val refraction: Float get() = if (tier == Tier.LOW) 0f else refractionF * warp
    val dispersion: Float get() = if (tier == Tier.ULTRA) 0.75f else 0f
    val saturation: Float get() = if (tier == Tier.LOW) 1f else 1.25f
    val brightness: Float get() = if (tier == Tier.LOW) 0f else 0.06f
    val edge: Float get() = if (tier == Tier.LOW) 0f else rim

    /** How see-through the glass is. 1 = a faint tint, 0 = a solid fill and no see-through. */
    val opacity: Float get() = alpha

    /** True when a still picture is enough: LOW keeps it light. */
    val still get() = tier == Tier.LOW

    /** True when glass should turn into a plain solid fill. */
    val solid get() = !ready || tier == Tier.LOW || engine == Engine.CPU && !Native.ok

    /** True while the graphics chip is painting a frame (nothing may touch a bitmap the GPU is reading). */
    @Volatile var drawing = false

    // Look. blurF/depthF/refractionF hold the chosen tier; the sliders below scale them.
    private var blurF = 12f
    private var depthF = 40f
    private var refractionF = 52f
    private var frost = 1f
    private var rim = 1f
    private var warp = 1f
    private var alpha = 1f
    private var solidColor = 0xFF1A1C20.toInt()
    private var ready = false
    private var lastHighDrop = 0L
    private val panels = WeakHashMap<GlassPanel, Boolean>()

    fun attach(p: GlassPanel) {
        panels[p] = true
    }

    fun detach(p: GlassPanel) {
        panels.remove(p)
    }

    fun tierOf(name: String) = when (name) {
        "low" -> Tier.LOW
        "medium" -> Tier.MEDIUM
        "high" -> Tier.HIGH
        "ultra" -> Tier.ULTRA
        else -> null
    }

    fun engineOf(name: String) = when (name) {
        "shader" -> Engine.SHADER
        "mesh" -> Engine.MESH
        "cpu" -> Engine.CPU
        else -> null
    }

    fun nameOf(t: Tier) = t.name.lowercase()
    fun nameOf(e: Engine) = e.name.lowercase()

    /** The kind of graphics chip: a game one draws per pixel, the rest get the cheaper lens. */
    val shaderCapable: Boolean
        get() = gpu && gpuFamily != Gpu.OTHER

    /**
     * Decides the engine once. On Android 13+ a per-pixel shader is tried, and if the graphics chip is
     * not a game one (or has stumbled before) the much cheaper mesh is used instead; both look the same
     * from the sofa. Android 9-12 always get the mesh. "high"/"low" names the quality that was picked.
     */
    fun init(context: Context) {
        if (ready) return
        runCatching { Os.init(context) }
        val choice = (Os.store[Prefs.quality] as? String) ?: "auto"
        val refraction = (Os.store[Prefs.refraction] as? Int ?: 100) / 100f
        val edge = (Os.store[Prefs.glassEdge] as? Int ?: 100) / 100f
        val frost = (Os.store[Prefs.glassFrost] as? Int ?: 100) / 100f
        val opacity = (Os.store[Prefs.glassOpacity] as? Int ?: 25) / 100f
        val reduced = Os.store[Prefs.reduceTransparency] == true
        val contrast = Os.store[Prefs.contrast] == true
        val auto = tierOf(choice) == null
        val picked = tierOf(choice) ?: resolveTier()
        val chosen = if (reduced && (auto || picked >= Tier.HIGH)) Tier.MEDIUM else picked
        val engineChoice = (Os.store[Prefs.engine] as? String) ?: "auto"
        val weak = Os.store[Prefs.engineWeak] == true
        val chosenEngine = engineOf(engineChoice) ?: defaultEngine(weak)

        val settled = chosen.scale((refraction * 100).toInt())
        blurF = settled.blur
        depthF = settled.depth
        refractionF = settled.refract
        this.frost = frost
        rim = edge
        warp = refraction
        alpha = opacity
        solidColor = if (contrast) 0xFF202226.toInt() else 0xFF1A1C20.toInt()
        tier = chosen
        engine = chosenEngine
        Os.store[Prefs.engineWeak] = shaderWanted(chosenEngine) && !shaderCapable
        if (tierOf(choice) == null) Os.store[Prefs.quality] = nameOf(chosen)
        ready = true
    }

    fun apply(
        quality: String = Os.store[Prefs.quality] as? String ?: "auto",
        opacity: Int = Os.store[Prefs.glassOpacity] as? Int ?: 25,
        frost: Int = Os.store[Prefs.glassFrost] as? Int ?: 100,
        edge: Int = Os.store[Prefs.glassEdge] as? Int ?: 100,
        refraction: Int = Os.store[Prefs.refraction] as? Int ?: 100,
        engine: String = Os.store[Prefs.engine] as? String ?: "auto",
    ) {
        val nextTier = tierOf(quality) ?: resolveTier()
        val nextEngine = engineOf(engine) ?: defaultEngine(Os.store[Prefs.engineWeak] == true)
        val settled = nextTier.scale(refraction)
        blurF = settled.blur
        depthF = settled.depth
        refractionF = settled.refract
        alpha = opacity / 100f
        this.frost = frost / 100f
        rim = edge / 100f
        warp = refraction / 100f
        tier = nextTier
        this.engine = nextEngine
        Os.store[Prefs.engineWeak] = shaderWanted(nextEngine) && !shaderCapable
        panels.keys.toList().forEach { it.invalidate() }
    }

    fun resolveTier(): Tier {
        val remembered = (Os.store[Prefs.autoTier] as? Int ?: -1).let { if (it in 0..3) Tier.entries[it] else null }
        val grade = runCatching { Boost.device.grade }.getOrNull()
        val recommended = when (grade) {
            Boost.Grade.LIGHT -> Tier.MEDIUM
            Boost.Grade.MIDDLE -> Tier.HIGH
            Boost.Grade.HIGH -> Tier.HIGH
            null -> defaultTier()
        }
        return remembered?.let { minOf(it, recommended) } ?: recommended
    }

    /** The engine "auto" would pick right now, without changing anything. */
    fun resolvedEngine(): Engine = engineOf(Os.store[Prefs.engine] as? String ?: "auto")
        ?: defaultEngine(Os.store[Prefs.engineWeak] == true)

    /** A plain, readable surface when glass is turned off or can't run. */
    fun fillColor(alpha: Float = 0.96f): Int {
        val base = if (Os.store[Prefs.contrast] == true) 0xFF202226.toInt() else solidColor
        val a = ((base ushr 24) * alpha).toInt().coerceIn(0, 255)
        return (base and 0x00FFFFFF) or (a shl 24)
    }

    fun noteFrameCost(ms: Float) {
        if (tier < Tier.HIGH) return
        val now = SystemClock.uptimeMillis()
        if (ms < 18f) {
            lastHighDrop = 0L
            return
        }
        if (lastHighDrop == 0L) {
            lastHighDrop = now
            return
        }
        if (now - lastHighDrop < 1500L) return
        blurF = (blurF - 2f).coerceAtLeast(8f)
        depthF = (depthF - 4f).coerceAtLeast(20f)
        refractionF = (refractionF - 6f).coerceAtLeast(28f)
        lastHighDrop = now
    }

    private fun Tier.scale(refraction: Int): Look {
        val strength = refraction / 100f
        return when (this) {
            Tier.LOW -> Look(0f, 0f, 0f)
            Tier.MEDIUM -> Look(7f, (16f + 10f * strength), (18f + 28f * strength))
            Tier.HIGH -> Look(12f, (24f + 16f * strength), (30f + 44f * strength))
            Tier.ULTRA -> Look(18f, (32f + 20f * strength), (42f + 56f * strength))
        }
    }

    // Android 14+ gets the per-pixel lens, weaker/older devices the cheaper one (see device.md).
    private fun defaultTier(): Tier = when {
        Build.VERSION.SDK_INT >= 34 && Boost.device.grade >= Boost.Grade.MIDDLE -> Tier.HIGH
        Build.VERSION.SDK_INT >= 34 -> Tier.MEDIUM
        else -> Tier.MEDIUM
    }

    // A game graphics chip keeps the per-pixel lens smooth; any other kind gets the cheaper mesh.
    private fun defaultEngine(weak: Boolean): Engine = when {
        !gpu -> Engine.CPU
        shaderCapable && !weak -> Engine.SHADER
        Build.VERSION.SDK_INT >= 29 -> Engine.MESH
        else -> Engine.CPU
    }

    private fun shaderWanted(choice: Engine): Boolean = when (choice) {
        Engine.SHADER -> true
        Engine.MESH, Engine.CPU -> false
    }

    private val gpu get() = Build.VERSION.SDK_INT >= 33
    private val gpuFamily by lazy(LazyThreadSafetyMode.NONE) { Gpu.family() }

    private data class Look(val blur: Float, val depth: Float, val refract: Float)
}

private enum class Gpu {
    QUALCOMM, ARM, APPLE, OTHER;

    companion object {
        fun family(): Gpu {
            val renderer = runCatching {
                val egl = javax.microedition.khronos.egl.EGLContext.getEGL() as? javax.microedition.khronos.egl.EGL10 ?: return OTHER
                val display = egl.eglGetDisplay(javax.microedition.khronos.egl.EGL10.EGL_DEFAULT_DISPLAY) ?: return OTHER
                val version = IntArray(2)
                if (!egl.eglInitialize(display, version)) return OTHER
                try {
                    val configs = arrayOfNulls<javax.microedition.khronos.egl.EGLConfig>(1)
                    val count = IntArray(1)
                    val attrs = intArrayOf(
                        javax.microedition.khronos.egl.EGL10.EGL_RENDERABLE_TYPE, 4,
                        javax.microedition.khronos.egl.EGL10.EGL_NONE,
                    )
                    if (!egl.eglChooseConfig(display, attrs, configs, 1, count) || count[0] == 0) return OTHER
                    val ctx = egl.eglCreateContext(display, configs[0], javax.microedition.khronos.egl.EGL10.EGL_NO_CONTEXT, intArrayOf(0x3098, 2, javax.microedition.khronos.egl.EGL10.EGL_NONE))
                        ?: return OTHER
                    try {
                        val surfaceAttrs = intArrayOf(javax.microedition.khronos.egl.EGL10.EGL_WIDTH, 1, javax.microedition.khronos.egl.EGL10.EGL_HEIGHT, 1, javax.microedition.khronos.egl.EGL10.EGL_NONE)
                        val surface = egl.eglCreatePbufferSurface(display, configs[0], surfaceAttrs) ?: return OTHER
                        try {
                            if (!egl.eglMakeCurrent(display, surface, surface, ctx)) return OTHER
                            android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER) ?: ""
                        } finally {
                            egl.eglMakeCurrent(display, javax.microedition.khronos.egl.EGL10.EGL_NO_SURFACE, javax.microedition.khronos.egl.EGL10.EGL_NO_SURFACE, javax.microedition.khronos.egl.EGL10.EGL_NO_CONTEXT)
                            egl.eglDestroySurface(display, surface)
                        }
                    } finally {
                        egl.eglDestroyContext(display, ctx)
                    }
                } finally {
                    egl.eglTerminate(display)
                }
            }.getOrDefault("")
            val r = renderer.lowercase()
            return when {
                "adreno" in r || "qcom" in r || "qualcomm" in r -> QUALCOMM
                "mali" in r || "immortalis" in r -> ARM
                "apple" in r -> APPLE
                else -> OTHER
            }
        }
    }
}