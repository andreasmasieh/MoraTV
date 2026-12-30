package com.moratv.home

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaPlayer
import android.os.Build
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Plays the XGIMI Wall scenes full screen on a SurfaceView, so the video goes straight to the display's
 * video plane and the launcher UI is not redrawn for every video frame (much smoother on TV chips).
 * Scene changes cross through the next scene's poster: poster fades in, video swaps underneath,
 * poster fades out once the new video is rendering.
 */
internal class ScenePlayer(c: Context) : FrameLayout(c), SurfaceHolder.Callback, Glass.Source {
    internal interface Listener {
        fun onScene(scene: Scene?, index: Int, count: Int)
        fun onProgress(fraction: Float)
    }

    private val surface: SurfaceView
    private val poster: ImageView
    private val capturePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val captureRect = RectF()
    private var frameA: Bitmap? = null
    private var frameB: Bitmap? = null
    private var copiedFrame: Bitmap? = null
    private var copyPending = false
    private var sceneGeneration = 0
    private var mp: MediaPlayer? = null
    private var surfaceReady = false
    private var started = false
    private var shown = false
    private var list: MutableList<Scene> = ArrayList()
    private var index = -1
    private var listener: Listener? = null
    private var intervalMs = 30000
    private var shownAt: Long = 0
    private var liftEnabled = true
    private var liftAmount = 1f
    private var liftAnim: ValueAnimator? = null
    private var sound = false
    private var failures = 0
    private var playing: Scene? = null

    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (!started) return
            if (list.size > 1 && shown) {
                val p = (System.currentTimeMillis() - shownAt) / intervalMs.toFloat()
                listener?.onProgress(min(1f, p))
                if (p >= 1f) next()
            }
            U.MAIN.postDelayed(this, 500)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        clipChildren = true
        surface = SurfaceView(c)
        surface.holder.addCallback(this)
        addView(surface, LayoutParams(U.W, U.H))
        poster = ImageView(c)
        poster.scaleType = ImageView.ScaleType.CENTER_CROP
        addView(poster, LayoutParams(U.W, U.H))
    }

    fun setListener(l: Listener?) {
        listener = l
    }

    fun configure(scenes: List<Scene>, intervalSecs: Int, lift: Boolean, withSound: Boolean) {
        val curId = currentScene()?.id
        list = ArrayList(scenes)
        intervalMs = max(5, intervalSecs) * 1000
        liftEnabled = lift
        sound = withSound
        index = -1
        if (curId != null) {
            for (i in list.indices) if (list[i].id == curId) index = i
        }
    }

    fun currentScene(): Scene? = if (index in list.indices) list[index] else null

    fun count(): Int = list.size

    fun start(fromFirst: Boolean) {
        if (list.isEmpty()) return
        started = true
        failures = 0
        if (fromFirst || index !in list.indices) index = 0
        show(index, false)
        U.MAIN.removeCallbacks(tick)
        U.MAIN.postDelayed(tick, 500)
    }

    fun stop() {
        started = false
        U.MAIN.removeCallbacks(tick)
        release()
        playing = null
        poster.animate().cancel()
        poster.alpha = 1f
    }

    fun next() = jump(1)
    fun prev() = jump(-1)

    private fun jump(d: Int) {
        if (list.size < 2) return
        index = ((index + d) % list.size + list.size) % list.size
        show(index, true)
    }

    /** 1 = framing that lifts the subject above the rows, 0 = full frame (ambient). */
    fun animateLift(target: Float) {
        liftAnim?.cancel()
        liftAnim = ValueAnimator.ofFloat(liftAmount, target).apply {
            duration = 900
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { a ->
                liftAmount = a.animatedValue as Float
                applyLift()
            }
            start()
        }
    }

    private fun show(i: Int, transition: Boolean) {
        if (!started || list.isEmpty()) return
        val s = list[i]
        copiedFrame = null
        sceneGeneration++
        listener?.onScene(s, i, list.size)
        loadPoster(s)?.let { poster.setImageBitmap(it) }
        layoutFor(s)
        if (transition && shown) {
            poster.alpha = 0f
            poster.animate().alpha(1f).setDuration(700).withEndAction { play(s) }.start()
        } else {
            poster.alpha = 1f
            play(s)
        }
        shownAt = System.currentTimeMillis()
    }

    private fun loadPoster(s: Scene): Bitmap? {
        val posterFile = s.poster ?: return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(posterFile.absolutePath, bounds)
            var sample = 1
            while ((bounds.outWidth / (sample * 2)).toLong() * (bounds.outHeight / (sample * 2)).toLong() > MAX_POSTER_PIXELS) {
                sample *= 2
            }
            val o = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                inSampleSize = sample
            }
            BitmapFactory.decodeFile(posterFile.absolutePath, o)
        } catch (_: Throwable) {
            null
        }
    }

    /** Size the surface for the scene's zoom; the lift itself is a cheap translation. */
    private fun layoutFor(s: Scene) {
        val z = s.zoomFor(liftEnabled)
        val w = (U.W * z).roundToInt()
        val h = (U.H * z).roundToInt()
        val lp = LayoutParams(w, h).apply {
            leftMargin = -(w - U.W) / 2
            topMargin = -(h - U.H) / 2
        }
        surface.layoutParams = lp
        poster.layoutParams = LayoutParams(w, h).apply {
            leftMargin = lp.leftMargin
            topMargin = lp.topMargin
        }
        playing = s
        applyLift()
    }

    private fun applyLift() {
        val s = playing
        val dy = if (s == null) 0f else -s.liftFor(liftEnabled) * liftAmount * U.H
        surface.translationY = dy
        poster.translationY = dy
    }

    private fun play(s: Scene) {
        playing = s
        shown = false
        release()
        val videoFile = s.video
        if (!surfaceReady || videoFile == null) return
        try {
            val player = MediaPlayer()
            mp = player
            player.setDisplay(surface.holder)
            player.setDataSource(videoFile.absolutePath)
            player.isLooping = true
            val v = if (sound) 0.5f else 0f
            player.setVolume(v, v)
            player.setOnPreparedListener { p ->
                if (p === mp) {
                    p.start()
                    U.MAIN.postDelayed({ onRendering(player) }, 1200)
                }
            }
            player.setOnInfoListener { p, what, _ ->
                if (p === mp && what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) onRendering(p)
                false
            }
            player.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "error $what/$extra")
                onFailed()
                true
            }
            player.prepareAsync()
        } catch (t: Throwable) {
            Log.w(TAG, "play ${s.id}", t)
            onFailed()
        }
    }

    private fun onRendering(p: MediaPlayer) {
        if (p !== mp || shown) return
        shown = true
        failures = 0
        shownAt = System.currentTimeMillis()
        poster.animate().cancel()
        poster.animate().alpha(0f).setDuration(600).start()
    }

    private fun onFailed() {
        release()
        failures++
        if (started && failures < list.size) U.MAIN.postDelayed({ next() }, 400)
    }

    private fun release() {
        val player = mp
        if (player != null) {
            try {
                player.setOnInfoListener(null)
                player.setOnErrorListener(null)
                player.setOnPreparedListener(null)
            } catch (_: Throwable) {
            }
            try {
                player.reset()
            } catch (_: Throwable) {
            }
            try {
                player.release()
            } catch (_: Throwable) {
            }
            mp = null
        }
        shown = false
    }

    override fun surfaceCreated(h: SurfaceHolder) {
        surfaceReady = true
        val p = playing
        if (started && p != null && mp == null) play(p)
    }

    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}

    override fun surfaceDestroyed(h: SurfaceHolder) {
        surfaceReady = false
        release()
        poster.alpha = 1f
    }

    override fun capture(dst: Bitmap, canvas: Canvas): Boolean {
        if (width == 0 || height == 0) return false
        canvas.drawColor(Color.BLACK)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && surfaceReady && shown && surface.holder.surface.isValid) {
            requestFrameCopy(dst.width, dst.height)
        }

        val sx = dst.width / width.toFloat()
        val sy = dst.height / height.toFloat()
        val frame = copiedFrame
        if (frame != null && !frame.isRecycled) {
            val left = surface.x * sx
            val top = surface.y * sy
            captureRect.set(left, top, left + surface.width * sx, top + surface.height * sy)
            canvas.drawBitmap(frame, null, captureRect, capturePaint)
        }

        val posterAlpha = if (frame == null) 1f else poster.alpha
        if (poster.drawable != null && posterAlpha > 0f) {
            captureRect.set(
                poster.x * sx,
                poster.y * sy,
                (poster.x + poster.width) * sx,
                (poster.y + poster.height) * sy
            )
            val save = canvas.saveLayerAlpha(captureRect, (posterAlpha * 255f).roundToInt())
            canvas.translate(poster.x * sx, poster.y * sy)
            canvas.scale(sx, sy)
            poster.draw(canvas)
            canvas.restoreToCount(save)
        }
        return frame != null || poster.drawable != null
    }

    private fun requestFrameCopy(width: Int, height: Int) {
        if (copyPending) return
        if (frameA == null || frameA!!.width != width || frameA!!.height != height) {
            frameA = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            frameB = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            copiedFrame = null
        }
        val target = (if (copiedFrame === frameA) frameB else frameA) ?: return
        val generation = sceneGeneration
        copyPending = true
        PixelCopy.request(surface, target, { result ->
            copyPending = false
            if (result == PixelCopy.SUCCESS && generation == sceneGeneration) copiedFrame = target
        }, U.MAIN)
    }

    companion object {
        private const val TAG = "MoraTVScenes"
        private const val MAX_POSTER_PIXELS = 1920L * 1080L
    }
}
