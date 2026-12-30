package com.moratv.glass.gentv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RecordingCanvas
import android.graphics.RenderNode
import android.os.Build
import android.os.SystemClock
import android.widget.FrameLayout
import android.annotation.TargetApi

/**
 * A container whose content glass panels can look through.
 *
 * On the GPU path its children are recorded once into a RenderNode that both the window and the
 * panels replay. On the CPU path a small bitmap snapshot plays the same role.
 */
class GlassScene(ctx: Context) : FrameLayout(ctx) {
    /** Bumped whenever the content changes; live scenes count every animation frame as a change. */
    var version = 0
        private set
    var live = false

    /** When false the content is recorded for panels but not shown, e.g. a screenshot of another app. */
    var shown = true

    private val gpu: SceneNode? = if (Build.VERSION.SDK_INT >= 33) SceneNode() else null
    private var snapshot: Bitmap? = null
    private var snapshotVersion = -1
    private var snapshotAt = 0L
    private var cost = 8f

    init {
        clipChildren = false
        setWillNotDraw(true)
    }

    fun touch() {
        version++
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) touch()
    }

    override fun onDescendantInvalidated(child: android.view.View, target: android.view.View) {
        super.onDescendantInvalidated(child, target)
        if (!live) touch()
    }

    override fun invalidate() {
        super.invalidate()
        touch()
    }

    override fun dispatchDraw(canvas: Canvas) {
        // A liquid surface draws the scene itself, once, so it can bend every panel in a single pass.
        if (canvas is Liquid.GpuCanvas) {
            record(canvas)
            return
        }
        if (live) touch()
        val node = gpu
        if (node != null && shown) {
            if (node.draw(canvas, width, height) { record(it) }) return
        }
        record(canvas)
        if (!shown) return
        val bitmap = snapshot
        if (bitmap != null) {
            val s = width.toFloat() / bitmap.width
            canvas.save()
            canvas.scale(s, s)
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            canvas.restore()
        } else {
            super.dispatchDraw(canvas)
        }
    }

    private fun record(canvas: Canvas) {
        if (!shown) canvas.drawColor(0xFF10141B.toInt()) else super.dispatchDraw(canvas)
    }

    internal fun node(): RenderNode? {
        val node = gpu ?: return null
        node.draw(null, width, height) { record(it) }
        return node.node
    }

    internal fun snapshot(): Bitmap? {
        val w = width
        val h = height
        if (w < 2 || h < 2) return null
        val now = SystemClock.uptimeMillis()
        val limit = if (cost > 16f) 500L else 120L
        val liveLimit = if (cost > 20f) 66L else 33L
        val ready = snapshotVersion == version && (!live || now - snapshotAt >= liveLimit)
        if (ready && now - snapshotAt < limit) return snapshot
        // Android gives no signal when the graphics chip has finished reading a bitmap, so on a
        // still screen the content is handed to the lens as a GPU texture (a RenderNode) instead;
        // the bitmap is only for the CPU/mesh path and is left alone while a frame is being drawn.
        val keep = snapshot
        if (keep != null && Glass.drawing) return if (snapshotVersion >= 0) keep else null
        val t0 = SystemClock.uptimeMillis()
        val sw = (w / SCALE).coerceAtLeast(64)
        val sh = (h / SCALE).coerceAtLeast(64)
        val b = if (keep != null && keep.width == sw && keep.height == sh) keep else {
            keep?.recycle()
            Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        }
        val c = Canvas(b)
        c.scale(sw.toFloat() / w, sh.toFloat() / h)
        record(c)
        snapshot = b
        snapshotVersion = version
        snapshotAt = now
        cost = cost * 0.8f + (SystemClock.uptimeMillis() - t0) * 0.2f
        return b
    }

    /** True when the picture behind the glass is still and the lens can keep its result. */
    internal fun still(): Boolean = !live && cost <= 16f

    internal fun frameCostMs(): Float = cost

    override fun onDetachedFromWindow() {
        // A window can come back (e.g. the recents shelf); drop only the pixels, keep the node.
        snapshot?.recycle()
        snapshot = null
        snapshotVersion = -1
        super.onDetachedFromWindow()
    }

    private companion object {
        // Smaller snapshots blur faster and are what the lens samples anyway.
        const val SCALE = 4
    }
}

/** Keeps one recorded copy of the scene that panels can replay without redrawing the tree. */
@TargetApi(29)
private class SceneNode {
    val node = RenderNode("gen-scene")
    private var version = -1

    fun draw(canvas: Canvas?, w: Int, h: Int, record: (Canvas) -> Unit): Boolean {
        if (w < 1 || h < 1) return false
        if (node.width != w || node.height != h || !node.hasDisplayList()) {
            node.setPosition(0, 0, w, h)
            val c: RecordingCanvas = node.beginRecording()
            record(c)
            node.endRecording()
            version++
        }
        if (canvas != null) canvas.drawRenderNode(node)
        return true
    }
}