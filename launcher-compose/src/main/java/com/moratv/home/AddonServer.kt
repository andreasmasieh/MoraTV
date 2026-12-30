package com.moratv.home

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Tiny local HTTP server for installing addon manifest URLs or entering the TMDB API key from a phone. */
internal class AddonServer {
    internal interface Callback {
        fun onInstalled(addon: Addons.Addon?)
        fun onError(msg: String?)
    }

    internal interface TmdbCallback {
        fun onSaved(key: String?)
        fun onError(msg: String?)
    }

    private val app: Context
    private val posterSource: Boolean
    private val cb: Callback?
    private val tmdbCb: TmdbCallback?
    private val main = Handler(Looper.getMainLooper())
    private var server: ServerSocket? = null
    private var thread: Thread? = null

    @Volatile
    private var running = false

    constructor(c: Context, cb: Callback?) {
        this.app = c.applicationContext
        this.posterSource = false
        this.cb = cb
        this.tmdbCb = null
    }

    constructor(c: Context, posterSource: Boolean, cb: Callback?) {
        this.app = c.applicationContext
        this.posterSource = posterSource
        this.cb = cb
        this.tmdbCb = null
    }

    constructor(c: Context, tmdbCb: TmdbCallback?) {
        this.app = c.applicationContext
        this.posterSource = false
        this.cb = null
        this.tmdbCb = tmdbCb
    }

    @Synchronized
    fun start(): String? {
        if (running) return url()
        return try {
            server = ServerSocket(0)
            running = true
            thread = Thread({ loop() }, "addon-server").also { it.start() }
            url()
        } catch (t: Throwable) {
            Log.w(TAG, "start", t)
            null
        }
    }

    @Synchronized
    fun stop() {
        running = false
        try {
            server?.close()
        } catch (_: Throwable) {
        }
        server = null
    }

    fun url(): String? {
        val s = server ?: return null
        return "http://${ip()}:${s.localPort}/"
    }

    private fun loop() {
        while (running) {
            try {
                val s = server ?: break
                val sock = s.accept()
                handle(sock)
            } catch (t: Throwable) {
                if (running) Log.w(TAG, "accept", t)
            }
        }
    }

    private fun handle(sock: Socket) {
        U.IO.execute {
            try {
                val br = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                val line = br.readLine()
                if (line == null) {
                    sock.close()
                    return@execute
                }
                val parts = line.split(" ")
                val method = if (parts.isNotEmpty()) parts[0] else "GET"
                val path = if (parts.size > 1) parts[1] else "/"
                var contentLength = 0
                var h: String?
                while (br.readLine().also { h = it } != null && !h.isNullOrEmpty()) {
                    val hl = h!!.lowercase(Locale.ROOT)
                    if (hl.startsWith("content-length:")) {
                        try {
                            contentLength = h!!.substring(15).trim().toInt()
                        } catch (_: Throwable) {
                        }
                    }
                }
                var body = ""
                if (contentLength > 0) {
                    val buf = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = br.read(buf, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    body = String(buf, 0, read)
                }

                if (tmdbCb != null) {
                    if ("POST".equals(method, ignoreCase = true) && path.startsWith("/tmdb")) {
                        val key = param(body, "key").trim()
                        try {
                            U.prefs(app).edit().putString("tmdb_key", key).apply()
                            val msg = if (key.isEmpty()) "<p class='ok'>TMDB API key cleared.</p>"
                            else "<p class='ok'>TMDB API key saved.</p>"
                            respond(sock, 200, page("TMDB API key", "$msg<p>You can close this page and go back to your TV.</p>"))
                            main.post { tmdbCb.onSaved(key) }
                        } catch (t: Throwable) {
                            val msg = t.message.toString()
                            respond(sock, 200, page("Error", "<p class='err'>${esc(msg)}</p><p><a href='/'>Try again</a></p>"))
                            main.post { tmdbCb.onError(msg) }
                        }
                    } else {
                        respond(sock, 200, page("TMDB API key", tmdbForm()))
                    }
                } else if ("POST".equals(method, ignoreCase = true) && path.startsWith("/install")) {
                    val url = param(body, "url")
                    try {
                        val addon = Addons.installFromManifestUrl(app, url, posterSource)
                        respond(
                            sock,
                            200,
                            page("Installed", "<p class='ok'>Installed: <b>${esc(addon.name)}</b></p><p>You can close this page and go back to your TV.</p>")
                        )
                        main.post { cb?.onInstalled(addon) }
                    } catch (t: Throwable) {
                        val msg = t.message.toString()
                        respond(sock, 200, page("Error", "<p class='err'>${esc(msg)}</p><p><a href='/'>Try again</a></p>"))
                        main.post { cb?.onError(msg) }
                    }
                } else {
                    respond(
                        sock,
                        200,
                        page(if (posterSource) "Install poster source addon" else "Install addon", form(posterSource))
                    )
                }
            } catch (t: Throwable) {
                Log.w(TAG, "handle", t)
            } finally {
                try {
                    sock.close()
                } catch (_: Throwable) {
                }
            }
        }
    }

    companion object {
        private const val TAG = "MoraTVAddonServer"

        private fun param(body: String?, key: String): String {
            if (body == null) return ""
            for (p in body.split("&")) {
                val eq = p.indexOf('=')
                if (eq < 0) continue
                val k = dec(p.substring(0, eq))
                if (key == k) return dec(p.substring(eq + 1))
            }
            return ""
        }

        private fun dec(s: String): String = try {
            URLDecoder.decode(s, "UTF-8")
        } catch (_: Throwable) {
            s
        }

        @Throws(Exception::class)
        private fun respond(sock: Socket, code: Int, html: String) {
            val bytes = html.toByteArray(StandardCharsets.UTF_8)
            val os = sock.getOutputStream()
            val head = "HTTP/1.1 $code OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            os.write(head.toByteArray(StandardCharsets.UTF_8))
            os.write(bytes)
            os.flush()
        }

        private fun form(posterSource: Boolean): String {
            val desc = if (posterSource) "Paste a Stremio poster source addon manifest URL (JSON)."
            else "Paste a Stremio/Nuvio catalog addon manifest URL (JSON)."
            return "<p>$desc</p>" +
                "<form method='post' action='/install'>" +
                "<input name='url' placeholder='https://example.com/manifest.json' autofocus />" +
                "<button type='submit'>Install</button>" +
                "</form>" +
                "<p class='hint'>Example: https://v3-cinemeta.strem.io/manifest.json</p>"
        }

        private fun tmdbForm(): String =
            "<p>Paste your TMDB v3 API key to enable trailer previews and TMDB lists on MoraTV.</p>" +
                "<form method='post' action='/tmdb'>" +
                "<input name='key' placeholder='TMDB API key' autofocus />" +
                "<button type='submit'>Save key</button>" +
                "</form>" +
                "<p class='hint'>Get a free key from themoviedb.org &rarr; Settings &rarr; API. Submit empty to clear.</p>"

        private fun page(title: String, body: String): String =
            "<!doctype html><html><head><meta charset='utf-8'/><meta name='viewport' content='width=device-width,initial-scale=1'/>" +
                "<title>${esc(title)}</title>" +
                "<style>body{font-family:system-ui,-apple-system,sans-serif;background:#111318;color:#f4f5f7;max-width:720px;margin:40px auto;padding:0 16px}" +
                "input{width:100%;padding:14px;border-radius:10px;border:1px solid #444;background:#1b1e24;color:#fff;font-size:16px;box-sizing:border-box}" +
                "button{margin-top:12px;padding:14px 18px;border-radius:10px;border:0;background:#f2c94c;color:#111;font-size:16px;font-weight:700}" +
                ".ok{color:#8ef0a8}.err{color:#ff8f8f}.hint{color:#aaa;font-size:14px;word-break:break-all}a{color:#f2c94c}</style></head>" +
                "<body><h2>${esc(title)}</h2>$body</body></html>"

        private fun esc(s: String?): String {
            if (s == null) return ""
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        }

        private fun ip(): String {
            try {
                val en = NetworkInterface.getNetworkInterfaces()
                while (en.hasMoreElements()) {
                    val ni = en.nextElement()
                    val a = ni.inetAddresses
                    while (a.hasMoreElements()) {
                        val addr = a.nextElement()
                        if (!addr.isLoopbackAddress && addr is Inet4Address) return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            } catch (_: Throwable) {
            }
            return "127.0.0.1"
        }
    }
}
