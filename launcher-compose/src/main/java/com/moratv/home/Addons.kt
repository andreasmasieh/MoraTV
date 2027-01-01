package com.moratv.home

import android.content.Context
import android.text.TextUtils
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.math.min

/** Stremio-style catalog addons installed by manifest URL. */
internal object Addons {
    private const val TAG = "MoraTVAddons"
    const val PREF: String = "addons_json"

    @Volatile
    private var TRUST_ALL_SF: SSLSocketFactory? = null

    @Volatile
    private var TRUST_ALL_HV: HostnameVerifier? = null

    fun load(c: Context): MutableList<Addon> {
        val out = ArrayList<Addon>()
        val raw = U.prefs(c).getString(PREF, "[]")
        try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i)
                if (o != null) out.add(Addon.fromJson(o))
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun save(c: Context, list: List<Addon>) {
        val a = JSONArray()
        for (ad in list) a.put(ad.toJson())
        U.prefs(c).edit().putString(PREF, a.toString()).apply()
    }

    fun find(c: Context, id: String): Addon? = load(c).firstOrNull { id == it.id }

    @Throws(Exception::class)
    fun installFromManifestUrl(c: Context, manifestUrl: String?): Addon =
        installFromManifestUrl(c, manifestUrl, false)

    @Throws(Exception::class)
    fun installFromManifestUrl(c: Context, manifestUrl: String?, posterSource: Boolean): Addon {
        val url = normalize(manifestUrl)
        val body = get(manifestUrl(url))
            ?: throw Exception("Could not download manifest.json from the addon URL")
        val m = JSONObject(body)
        val a = Addon()
        a.url = url
        a.name = m.optString("name", m.optString("id", url))
        a.id = m.optString("id", url)
        if (TextUtils.isEmpty(a.id)) a.id = url
        a.enabled = true
        a.posterSource = posterSource
        val cats = m.optJSONArray("catalogs")
        if (cats != null) {
            for (i in 0 until cats.length()) {
                val co = cats.optJSONObject(i) ?: continue
                val cat = Catalog()
                cat.type = co.optString("type", "movie")
                cat.id = co.optString("id", "")
                cat.name = co.optString("name", cat.id)
                if (TextUtils.isEmpty(cat.name)) cat.name = "${cat.type} / ${cat.id}"
                cat.enabled = true
                if (!TextUtils.isEmpty(cat.id)) a.catalogs.add(cat)
            }
        }
        if (a.catalogs.isEmpty() && !posterSource) {
            val cat = Catalog()
            cat.type = "movie"
            cat.id = "top"
            cat.name = "Top"
            a.catalogs.add(cat)
        }

        val list = load(c)
        var replaced = false
        for (i in list.indices) {
            if (list[i].id == a.id || list[i].url == a.url) {
                list[i] = a
                replaced = true
                break
            }
        }
        if (!replaced) list.add(a)
        save(c, list)
        return a
    }

    fun remove(c: Context, id: String?) {
        if (id == null) return
        val list = load(c)
        list.removeAll { it.id == id }
        save(c, list)
    }

    fun posterSources(c: Context): List<Addon> = load(c).filter { it.enabled && it.posterSource }

    /** Resolve poster art from installed poster-source addons. Returns null when none found. */
    fun resolvePoster(c: Context, it: ContinueWatchlist.Item?): String? {
        if (it == null) return null
        val sources = posterSources(c)
        if (sources.isEmpty()) return null
        val type = if (TextUtils.isEmpty(it.type)) "movie" else it.type
        val ids = ArrayList<String>()
        if (!TextUtils.isEmpty(it.imdbId)) ids.add(it.imdbId!!)
        if (it.tmdbId > 0) {
            ids.add("tmdb:${it.tmdbId}")
            ids.add(it.tmdbId.toString())
        }
        if (ids.isEmpty()) return null
        for (src in sources) {
            for (id in ids) {
                val poster = fetchPosterUrl(c, src, type, id)
                if (!TextUtils.isEmpty(poster)) return poster
            }
        }
        return null
    }

    private fun fetchPosterUrl(c: Context, src: Addon, type: String?, id: String): String? {
        val pictorium = pictoriumPosterUrl(c, src, type, id)
        if (!TextUtils.isEmpty(pictorium)) return pictorium
        return fetchMetaPoster(src, type, id)
    }

    private fun pictoriumPosterUrl(c: Context, src: Addon, type: String?, id: String): String? {
        return try {
            val base = normalize(src.url)
            val u = base.indexOf("/u/")
            if (u < 0) return null
            val host = base.substring(0, u)
            var user = base.substring(u + 3)
            val slash = user.indexOf('/')
            if (slash >= 0) user = user.substring(0, slash)
            if (TextUtils.isEmpty(user)) return null
            val tmdbKey = U.prefs(c).getString("tmdb_key", "")
            val sb = StringBuilder()
            sb.append(host).append("/api/poster/").append(UriEncode.path(type)).append("/").append(UriEncode.path(id))
            sb.append("?u=").append(UriEncode.path(user))
            sb.append("&live=1&shape=poster")
            if (!TextUtils.isEmpty(tmdbKey)) sb.append("&api_key=").append(UriEncode.path(tmdbKey))
            sb.toString()
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchMetaPoster(src: Addon, type: String?, id: String): String? = try {
        val body = get("${normalize(src.url)}/meta/$type/${UriEncode.path(id)}.json") ?: return null
        val meta = JSONObject(body).optJSONObject("meta") ?: return null
        var poster: String? = meta.optString("poster", null)
        if (TextUtils.isEmpty(poster)) poster = meta.optString("thumbnail", null)
        if (TextUtils.isEmpty(poster)) null else poster
    } catch (_: Throwable) {
        null
    }

    fun normalize(url: String?): String {
        var u = url?.trim() ?: ""
        if (u.endsWith("/")) u = u.substring(0, u.length - 1)
        if (u.endsWith("/manifest.json")) u = u.substring(0, u.length - "/manifest.json".length)
        return u
    }

    fun manifestUrl(baseUrl: String?): String = "${normalize(baseUrl)}/manifest.json"

    fun catalogUrl(a: Addon, cat: Catalog): String = "${normalize(a.url)}/catalog/${cat.type}/${cat.id}.json"

    fun typeLabel(type: String?): String = when {
        "movie" == type -> "Movies"
        "series" == type -> "Series"
        "tv" == type -> "TV"
        "channel" == type -> "Channels"
        type.isNullOrEmpty() -> "Items"
        else -> type.replaceFirstChar { it.uppercaseChar() }
    }

    /** Items of just this one category (its own home row). */
    fun fetchCatalogItems(a: Addon, cat: Catalog): List<ContinueWatchlist.Item> {
        val items = ArrayList<ContinueWatchlist.Item>()
        return try {
            val body = get(catalogUrl(a, cat)) ?: return items
            val metas = JSONObject(body).optJSONArray("metas") ?: return items
            parseMetas(metas, cat.type, a.name)
        } catch (t: Throwable) {
            Log.w(TAG, "catalog ${a.name}/${cat.id}", t)
            items
        }
    }

    fun rows(c: Context, a: Addon?): List<Streaming.Row> {
        val out = ArrayList<Streaming.Row>()
        if (a == null || !a.enabled) return out
        for (cat in a.catalogs) {
            if (!cat.enabled) continue
            val items = fetchCatalogItems(a, cat)
            if (items.isNotEmpty()) out.add(Streaming.Row(a.catalogTitle(cat) ?: cat.name ?: "Catalog", items))
        }
        return out
    }

    private fun parseMetas(metas: JSONArray, type: String?, source: String?): List<ContinueWatchlist.Item> {
        val out = ArrayList<ContinueWatchlist.Item>()
        for (k in 0 until metas.length()) {
            val o = metas.optJSONObject(k) ?: continue
            val it = ContinueWatchlist.Item()
            it.pkg = U.NUVIO
            it.type = type
            val id = o.optString("imdb_id", o.optString("id", ""))
            it.imdbId = id
            if (id.startsWith("tmdb:")) {
                try {
                    it.tmdbId = id.substring(5).trim().toLong()
                } catch (_: Throwable) {
                }
            }
            val trailers = o.optJSONArray("trailers")
            if (trailers != null && trailers.length() > 0) {
                trailers.optJSONObject(0)?.let { tr -> it.trailerKey = tr.optString("source", null) }
            }
            if (TextUtils.isEmpty(it.trailerKey)) {
                val tStreams = o.optJSONArray("trailerStreams")
                if (tStreams != null && tStreams.length() > 0) {
                    tStreams.optJSONObject(0)?.let { ts -> it.trailerKey = ts.optString("ytId", null) }
                }
            }
            it.title = o.optString("name", "")
            if (TextUtils.isEmpty(it.title) || TextUtils.isEmpty(it.imdbId)) continue
            it.desc = o.optString("description", null)
            it.posterTall = o.optString("poster", null)
            it.poster = o.optString("background", null)
            it.thumb = it.poster
            it.logo = o.optString("logo", null)
            val yr = o.optString("releaseInfo", null)
            it.year = if (yr != null && yr.length > 9) yr.substring(0, 9) else yr
            val r = o.optString("imdbRating", null)
            if (!TextUtils.isEmpty(r)) it.rating = "IMDb $r"
            val g = o.optJSONArray("genres")
            if (g != null && g.length() > 0) {
                val sb = StringBuilder()
                for (x in 0 until min(2, g.length())) {
                    if (x > 0) sb.append(", ")
                    sb.append(g.optString(x))
                }
                it.genre = sb.toString()
            }
            it.channel = source
            out.add(it)
        }
        return out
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

    private fun get(url: String): String? {
        var con: HttpURLConnection? = null
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            con = conn
            if (conn is HttpsURLConnection) trustAll(conn)
            conn.connectTimeout = 8000
            conn.readTimeout = 15000
            conn.setRequestProperty("User-Agent", "MoraTV/1.0 (Android TV)")
            if (conn.responseCode != 200) return null
            conn.inputStream.use { input ->
                val bo = ByteArrayOutputStream()
                val b = ByteArray(16384)
                var n: Int
                while (input.read(b).also { n = it } > 0) bo.write(b, 0, n)
                bo.toString("UTF-8")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "get failed: $url :: $t")
            null
        } finally {
            con?.disconnect()
        }
    }

    internal class Catalog {
        var type: String? = null
        var id: String? = null
        var name: String? = null
        var enabled: Boolean = true

        /** Home-row key for this one category of an addon. */
        fun rowKey(addonId: String?): String = "addoncat:$addonId|$type|$id"

        fun toJson(): JSONObject = try {
            JSONObject().apply {
                put("type", type)
                put("id", id)
                put("name", name)
                put("enabled", enabled)
            }
        } catch (_: Throwable) {
            JSONObject()
        }

        companion object {
            fun fromJson(o: JSONObject): Catalog = Catalog().apply {
                type = o.optString("type", "movie")
                id = o.optString("id", "")
                name = o.optString("name", id)
                enabled = o.optBoolean("enabled", true)
            }
        }
    }

    internal class Addon {
        var url: String? = null
        var name: String? = null
        var id: String? = null
        var enabled: Boolean = true
        var posterSource: Boolean = false
        val catalogs: MutableList<Catalog> = ArrayList()

        fun rowKey(): String = "addon:$id"

        fun catalogRowKeys(): MutableList<String> = catalogs.mapTo(ArrayList()) { it.rowKey(id) }

        fun catalogTitle(cat: Catalog): String? {
            var same = 0
            for (c in catalogs) if (cat.name != null && cat.name == c.name) same++
            return if (same > 1) "${cat.name} · ${typeLabel(cat.type)}" else cat.name
        }

        fun toJson(): JSONObject = try {
            JSONObject().apply {
                put("url", url)
                put("name", name)
                put("id", id)
                put("enabled", enabled)
                put("posterSource", posterSource)
                put("catalogs", JSONArray().apply {
                    for (c in catalogs) put(c.toJson())
                })
            }
        } catch (_: Throwable) {
            JSONObject()
        }

        companion object {
            fun fromJson(o: JSONObject): Addon = Addon().apply {
                url = o.optString("url", "")
                name = o.optString("name", url)
                id = o.optString("id", url)
                enabled = o.optBoolean("enabled", true)
                posterSource = o.optBoolean("posterSource", false)
                val arr = o.optJSONArray("catalogs")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { catalogs.add(Catalog.fromJson(it)) }
                    }
                }
            }
        }
    }

    private object UriEncode {
        fun path(s: String?): String {
            if (s == null) return ""
            val sb = StringBuilder()
            for (ch in s) {
                if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' ||
                    ch == '-' || ch == '_' || ch == '.' || ch == ':'
                ) {
                    sb.append(ch)
                } else {
                    sb.append('%')
                    val hex = Integer.toHexString(ch.code).uppercase(Locale.ROOT)
                    if (hex.length == 1) sb.append('0')
                    sb.append(hex)
                }
            }
            return sb.toString()
        }
    }
}
