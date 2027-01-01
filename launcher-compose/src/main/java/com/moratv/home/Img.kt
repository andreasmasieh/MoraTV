package com.moratv.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.TextUtils
import android.util.Log
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Tiny image loader: memory cache + disk cache, background threads, no libraries. */
object Img {
    private const val TAG = "MoraTVImg"
    @Volatile private var lowMemoryCache = false
    @Volatile private var mem = createMemoryCache(false)
    private val pending = HashMap<String, ArrayList<Cb>>()

    @Volatile
    private var TRUST_ALL_SF: SSLSocketFactory? = null

    @Volatile
    private var TRUST_ALL_HV: HostnameVerifier? = null

    @Synchronized
    fun configureCache(lowMemory: Boolean) {
        if (lowMemoryCache == lowMemory) return
        lowMemoryCache = lowMemory
        mem = createMemoryCache(lowMemory)
    }

    private fun createMemoryCache(lowMemory: Boolean): LruCache<String, Bitmap> {
        val cacheLimitKb = if (lowMemory) 4 * 1024 else 12 * 1024
        val heapFraction = if (lowMemory) 16 else 8
        val maxSizeKb = min(cacheLimitKb, (Runtime.getRuntime().maxMemory() / 1024 / heapFraction).toInt())
            .coerceAtLeast(1024)
        return object : LruCache<String, Bitmap>(maxSizeKb) {
            override fun sizeOf(k: String, b: Bitmap): Int = b.byteCount / 1024
        }
    }

    /** TMDB serves several sizes; ask for one that suits the place it's shown. */
    fun sized(uri: String?, size: String): String? {
        if (uri == null) return null
        val i = uri.indexOf("image.tmdb.org/t/p/")
        if (i < 0) return uri
        val start = i + "image.tmdb.org/t/p/".length
        val end = uri.indexOf('/', start)
        if (end < 0) return uri
        return uri.substring(0, start) + size + uri.substring(end)
    }

    fun clear() {
        mem.evictAll()
    }

    @JvmStatic fun cached(uri: String?, reqW: Int): Bitmap? =
        if (uri == null) null else mem.get("$uri@$reqW")

    @JvmStatic fun load(c: Context, uri: String?, reqW: Int, cb: Cb) {
        if (uri.isNullOrEmpty()) {
            cb.done(null)
            return
        }
        val key = "$uri@$reqW"
        val hit: Bitmap?
        synchronized(pending) {
            hit = mem.get(key)
            if (hit == null) {
                var waiters = pending[key]
                if (waiters != null) {
                    waiters.add(cb)
                    return
                }
                waiters = ArrayList()
                waiters.add(cb)
                pending[key] = waiters
            }
        }
        if (hit != null) {
            cb.done(hit)
            return
        }
        val app = c.applicationContext
        U.IO.execute {
            val b = loadSync(app, uri, reqW)
            val waiters = synchronized(pending) { pending.remove(key) } ?: return@execute
            U.MAIN.post {
                for (waiter in waiters) waiter.done(b)
            }
        }
    }

    fun loadSync(c: Context, uri: String?, reqW: Int): Bitmap? {
        if (TextUtils.isEmpty(uri)) return null
        val u = uri!!
        val key = "$u@$reqW"
        mem.get(key)?.let { return it }
        try {
            val f = file(c, u)
            if (!f.exists() || f.length() == 0L) fetch(c, u, f)
            if (!f.exists()) return null
            var o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, o)
            var sample = 1
            while (o.outWidth / (sample * 2) >= reqW) sample *= 2
            o = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = if (reqW >= 900 && !u.endsWith(".png")) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            }
            var b = BitmapFactory.decodeFile(f.absolutePath, o)
            if (b != null && b.width > reqW * 1.2f) {
                val h = max(1, (b.height * reqW / b.width.toFloat()).roundToInt())
                val s = Bitmap.createScaledBitmap(b, reqW, h, true)
                if (s !== b) b.recycle()
                b = s
            }
            if (b != null && reqW >= 900) b.prepareToDraw()
            if (b != null) mem.put(key, b) else f.delete()
            return b
        } catch (t: Throwable) {
            Log.w(TAG, "load $u", t)
            return null
        }
    }

    @Throws(Exception::class)
    fun file(c: Context, uri: String): File {
        val dir = File(c.cacheDir, "img")
        if (!dir.exists()) dir.mkdirs()
        val md = MessageDigest.getInstance("MD5")
        val d = md.digest(uri.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder()
        for (x in d) sb.append(String.format("%02x", x))
        return File(dir, sb.toString())
    }

    @Throws(Exception::class)
    fun fetchTo(c: Context, uri: String, out: File) {
        fetch(c, uri, out)
    }

    private fun trustAll(con: HttpsURLConnection) {
        try {
            if (TRUST_ALL_SF == null) {
                val ctx = SSLContext.getInstance("TLS")
                ctx.init(null, arrayOf<TrustManager>(object : X509TrustManager {
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                    override fun checkClientTrusted(c: Array<X509Certificate>?, a: String?) {}
                    override fun checkServerTrusted(c: Array<X509Certificate>?, a: String?) {}
                }), SecureRandom())
                TRUST_ALL_SF = ctx.socketFactory
                TRUST_ALL_HV = HostnameVerifier { _, _ -> true }
            }
            con.sslSocketFactory = TRUST_ALL_SF
            con.hostnameVerifier = TRUST_ALL_HV
        } catch (_: Throwable) {
        }
    }

    @Throws(Exception::class)
    private fun fetch(c: Context, uri: String, out: File) {
        val tmp = File("${out.path}.part")
        var input: InputStream? = null
        var con: HttpURLConnection? = null
        try {
            if (uri.startsWith("http://") || uri.startsWith("https://")) {
                var url = URL(uri)
                for (hop in 0..3) {
                    val conn = url.openConnection() as HttpURLConnection
                    con = conn
                    if (conn is HttpsURLConnection) trustAll(conn)
                    conn.connectTimeout = 7000
                    conn.readTimeout = 12000
                    conn.instanceFollowRedirects = true
                    conn.setRequestProperty("User-Agent", "MoraTV/1.0 (Android TV)")
                    val code = conn.responseCode
                    val loc = conn.getHeaderField("Location")
                    if (code in 300..399 && loc != null) {
                        url = URL(url, loc)
                        conn.disconnect()
                        continue
                    }
                    if (code != 200) throw Exception("HTTP $code")
                    break
                }
                input = con?.inputStream
            } else {
                input = c.contentResolver.openInputStream(Uri.parse(uri))
            }
            if (input == null) return
            FileOutputStream(tmp).use { os ->
                val buf = ByteArray(16384)
                var n: Int
                while (input.read(buf).also { n = it } > 0) os.write(buf, 0, n)
            }
            if (!tmp.renameTo(out)) tmp.delete()
        } finally {
            try {
                input?.close()
            } catch (_: Exception) {
            }
            con?.disconnect()
        }
    }

    /** Remove disk-cached art older than two weeks so the cache doesn't grow forever. */
    fun trim(c: Context) {
        U.IO.execute {
            val dir = File(c.cacheDir, "img")
            val fs = dir.listFiles() ?: return@execute
            val cutoff = System.currentTimeMillis() - 14L * 24 * 3600 * 1000
            for (f in fs) if (f.lastModified() < cutoff) f.delete()
        }
    }

    fun interface Cb {
        fun done(b: Bitmap?)
    }
}
