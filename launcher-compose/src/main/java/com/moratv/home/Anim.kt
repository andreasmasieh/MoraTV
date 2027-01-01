package com.moratv.home

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Focus animations (GIF / animated WebP) for service tiles, decoded frame by frame (light on memory). */
internal object Anim {
    fun load(c: Context, url: String?, w: Int, h: Int, cb: Cb) {
        if (url == null) {
            cb.done(null)
            return
        }
        val app = c.applicationContext
        U.IO.execute {
            var d: Drawable? = null
            for (u in variants(url)) {
                d = decode(app, u, w, h)
                if (d != null) break
            }
            val out = d
            U.MAIN.post { cb.done(out) }
        }
    }

    /** Tumblr ".gifv" links are web pages; the same path as .gif / .webp is the image itself. */
    private fun variants(url: String): Array<String> {
        if (url.endsWith(".gifv")) {
            val base = url.substring(0, url.length - 5)
            return arrayOf("$base.gif", "$base.webp", url)
        }
        return arrayOf(url)
    }

    private fun decode(c: Context, url: String, w: Int, h: Int): Drawable? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        try {
            val f = Img.file(c, "anim:$url")
            if (!f.exists() || f.length() == 0L) {
                Img.fetchTo(c, url, f)
            }
            if (!f.exists() || f.length() < 100) {
                Log.w("MoraTVAnim", "no file for $url")
                return null
            }
            val src = ImageDecoder.createSource(f)
            val d = ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
                val iw = info.size.width
                val ih = info.size.height
                val k = min(1f, max(w / iw.toFloat(), h / ih.toFloat()) * 1.1f)
                decoder.setTargetSize(
                    max(1, (iw * k).roundToInt()),
                    max(1, (ih * k).roundToInt())
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            if (d is AnimatedImageDrawable) {
                d.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            }
            Log.i("MoraTVAnim", "ok $url ${f.length()} bytes ${d.javaClass.simpleName}")
            return d
        } catch (t: Throwable) {
            Log.w("MoraTVAnim", "decode $url: $t")
            return null
        }
    }

    internal fun interface Cb {
        fun done(d: Drawable?)
    }
}
