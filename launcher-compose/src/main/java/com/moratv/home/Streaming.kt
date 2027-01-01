package com.moratv.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.TextUtils
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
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

/**
 * The 22 streaming-service folders from the user's Nuvio Personalized setup (same order, same tile
 * art, title logos and backdrops). Titles come from TMDB (same lists and provider filters Nuvio uses)
 * when a TMDB key is set, otherwise from the public Streaming Catalogs addon.
 */
internal object Streaming {
    private const val TAG = "MoraTVStreaming"
    const val CATALOG: String = "https://7a82163c306e-stremio-netflix-catalog-addon.baby-beamup.club"
    private const val K = "https://imkaptain.github.io/nuvio-assets/assets/images/"
    private const val P = "https://raw.githubusercontent.com/bramst0ne/prism-wallpapers/main/collections/"
    private const val A = "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/"
    private const val Q = "https://raw.githubusercontent.com/ImKaptain/nuvio-assets/main/collections/"
    private const val BD = "/backdrops/t2_flat_1080p.jpg"

    val ALL: Array<Service> = arrayOf(
        Service(
            "netflix", "Netflix", "nfx", -0x1af6ec,
            "${K}49571953.webp",
            "${P}networks/213-netflix/logos/color/213_color_1.png",
            "${P}networks/213-netflix$BD",
            "8|1796", "US", 8679739
        ),
        Service(
            "appletv", "Apple TV+", "atp", -0x65655e,
            "${K}4d8f0a8f.webp",
            "${P}networks/2552-apple-tv/logos/color/2552_color_1.png",
            "${P}networks/2552-apple-tv$BD",
            "350", "US", 8679741
        ),
        Service(
            "hulu", "Hulu", "hlu", -0xe3187d,
            "${K}3a4d1b46.webp",
            "${P}networks/453-hulu/logos/color/453_color_1.png",
            "${P}providers/15-hulu$BD",
            "15", "US", 8679743
        ),
        Service(
            "prime", "Prime Video", "amp", -0xe56701,
            "${K}5c86c888.webp",
            "${K}f9b1d40a.webp",
            "${P}providers/9-amazon-prime-video$BD",
            "9|119|2100", "US", 8679742
        ),
        Service(
            "amc", "AMC+", null, -0xe94c5a,
            "${A}amcplus/amcplus-cover.png",
            "${Q}providers/526-amc/logos/color/4661_amc_1.png",
            "${Q}providers/526-amc$BD",
            "526", "US", 8679755
        ),
        Service(
            "crave", "Crave", null, -0xe17301,
            "${A}crave/crave-cover.png",
            null,
            "${A}crave/crave-backdrop.jpg",
            "230", "CA", 0
        ),
        Service(
            "criterion", "Criterion Channel", "crc", -0x757576,
            "${A}criterion-channel/criterion-channel-cover.png",
            "${P}providers/258-criterion-channel/logos/white/258_white_1.png",
            "${P}providers/258-criterion-channel$BD",
            "258", "US", 0
        ),
        Service(
            "crunchyroll", "Crunchyroll", "cru", -0xb8adf,
            "${K}129a4038.webp",
            "https://upload.wikimedia.org/wikipedia/commons/thumb/d/de/Crunchyroll_logo_2024.png/960px-Crunchyroll_logo_2024.png",
            "${P}providers/283-crunchyroll$BD",
            "283", "US", 8679744
        ),
        Service(
            "curiosity", "Curiosity Stream", "cts", -0xd4cc3,
            "${A}curiosity-stream/curiosity-stream-cover.png",
            "https://upload.wikimedia.org/wikipedia/commons/thumb/3/37/CuriosityStream.svg/960px-CuriosityStream.svg.png",
            "${K}dce3256c.webp",
            "190", "US", 0
        ),
        Service(
            "discovery", "Discovery+", "dpe", -0xde8a27,
            "${K}dbed63f2.webp",
            "${K}4676e4ff.webp",
            "${K}8815e841.webp",
            "520", "US", 8679745
        ),
        Service(
            "disney", "Disney+", "dnp", -0xe5c242,
            "${K}b8c0d25b.webp",
            "${P}networks/2739-disney/logos/color/2739_color_4.png",
            "${P}providers/337-disney-plus$BD",
            "337", "US", 8679746
        ),
        Service(
            "hayu", "Hayu", "hay", -0xd291,
            "${A}hayu/hayu-cover.png",
            null,
            "${A}hayu/hayu-backdrop.jpg",
            "223", "CA", 0
        ),
        Service(
            "max", "HBO Max", "hbm", -0xd4c20b,
            "${K}b59babf1.webp",
            "${K}6e4c10d3.webp",
            "${P}providers/1899-hbo-max$BD",
            "1899|1825", "US", 8679740
        ),
        Service(
            "magellan", "MagellanTV", "mgl", -0xca3d18,
            "${A}magellan/magellan-cover.png",
            null,
            "${A}magellan/magellan-backdrop.jpg",
            "551", "US", 0
        ),
        Service(
            "mgm", "MGM+", null, -0x375aa6,
            "${K}d490e713.webp",
            "${P}networks/6219-mgm/logos/color/6219_color_1.png",
            "${P}providers/34-mgm-plus$BD",
            "34", "US", 8679747
        ),
        Service(
            "mubi", "MUBI", "mbi", -0xefcd28,
            "${K}7c4bd708.webp",
            "${P}companies/204957-mubi/logos/white/204957_white_2.png",
            "${P}companies/204957-mubi$BD",
            "11", "US", 8679748
        ),
        Service(
            "paramount", "Paramount+", "pmp", -0xff9b01,
            "${A}paramount-plus/paramount-plus-cover.png",
            "${P}networks/4330-paramount/logos/color/4330_color_2.png",
            "${P}providers/2303-paramount-plus-premium$BD",
            "2303", "US", 8679749
        ),
        Service(
            "peacock", "Peacock", "pcp", -0x171718,
            "${K}970b675f.webp",
            "${P}networks/3353-peacock/logos/color/3353_color_1.png",
            "${P}providers/386-peacock-premium$BD",
            "387", "US", 8679750
        ),
        Service(
            "pluto", "Pluto TV", null, -0xc15b,
            "${A}pluto-tv/pluto-tv-cover.png",
            "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c3/Pluto_TV_logo_2024.svg/500px-Pluto_TV_logo_2024.svg.png",
            "${Q}providers/300-pluto-tv$BD",
            "300", "US", 8679754
        ),
        Service(
            "shudder", "Shudder", "shd", -0x1fe3e4,
            "${K}99e24ce1.webp",
            "${P}companies/142877-shudder/logos/color/142877_color_1.png",
            "${P}providers/99-shudder$BD",
            "99", "US", 8679751
        ),
        Service(
            "starz", "Starz", "stz", -0x741fb1,
            "${K}9e92f9b6.webp",
            "${K}262762fd.webp",
            "${P}providers/43-starz$BD",
            "43|318", "US", 8679752
        ),
        Service(
            "tubi", "Tubi", null, -0x85ff0b,
            "${A}tubi/tubi-cover.png",
            "${Q}companies/153734-tubi/logos/color/153734_color_1.png",
            "${Q}companies/153734-tubi$BD",
            "73", "US", 8679753
        ),
    )

    /** Focus animations from the Nuvio Personalized folders. */
    private val GIFS: Array<Array<String>> = arrayOf(
        arrayOf("netflix", "https://64.media.tumblr.com/9f93a9fc2e02fb466eb02a7d2247cb6e/a5b604d3737fc559-49/s500x750/403804744183922f6091d48139021fc3da22f786.gifv"),
        arrayOf("appletv", "https://64.media.tumblr.com/d717319220a7d26bdaa88e72f6f76889/d9a7a808f588d8f4-63/s500x750/959b0ca57f53153b2ca9adaf414859e45e3734e6.gifv"),
        arrayOf("hulu", "https://64.media.tumblr.com/3a7015de27b570e421a0182a66d0a69b/0ec3a7379449b39d-2d/s1280x1920/962f0dcfa0a2458bd6bf923ff47776f2404bf43a.gifv"),
        arrayOf("prime", "https://64.media.tumblr.com/5c5ed8bf948c5b3ca63a11544b94c720/55dbe5d6db4b66a5-bf/s500x750/d6686beaab57aa152f1b92a4562f757a1c522a2f.gifv"),
        arrayOf("amc", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/amcplus/amcplus-hover.gif"),
        arrayOf("crave", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/crave/crave-hover.gif"),
        arrayOf("criterion", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/criterion-channel/criterion-channel-hover.gif"),
        arrayOf("crunchyroll", "https://cdn.dribbble.com/userupload/42119533/file/original-3c24d9649543096949cc4262451501b7.gif"),
        arrayOf("curiosity", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/curiosity-stream/curiosity-stream-hover.gif"),
        arrayOf("discovery", "https://max-streams.gleeze.com/images/Discovery.gif"),
        arrayOf("disney", "https://64.media.tumblr.com/ca6dc6d4e8a260c0c5f40c47c7334e57/eb71329b4dc482d5-50/s500x750/e9e82c5bca839be289f3d87863141ebf6d7fca28.gifv"),
        arrayOf("hayu", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/hayu/hayu-hover.gif"),
        arrayOf("max", "https://64.media.tumblr.com/cca7a86d443a0bc88536a2ad6ce72aec/b495f88d5c1df470-a2/s640x960/4cb9b614191d17d02c946b4ca59548cd333c06fd.gifv"),
        arrayOf("magellan", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/magellan/magellan-hover.gif"),
        arrayOf("mgm", "https://64.media.tumblr.com/9f43b185411e18d71444c9a5a5a79632/5d68ae94e9917470-70/s500x750/0871e87c17045759735ef64c26703c71b585bfb0.gifv"),
        arrayOf("mubi", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/mubi/mubi-hover.gif"),
        arrayOf("paramount", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/paramount-plus/paramount-plus-hover.gif"),
        arrayOf("peacock", "https://64.media.tumblr.com/a378bf124ed7d00c8d7430cb8a9ae0cc/9e0da9dbc32641f6-b2/s1280x1920/e8c0ba2f6aadae5b6f532a177926528e94b04d68.gifv"),
        arrayOf("pluto", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/pluto-tv/pluto-tv-hover.gif"),
        arrayOf("shudder", "https://raw.githubusercontent.com/luckynumb3rs/stremio-perfect-setup/refs/heads/main/collections/streaming/focused/shudder.gif"),
        arrayOf("starz", "https://64.media.tumblr.com/81fe52878aad139bc7b4ff5db7efc766/1e7a62d9e4b13b7a-a2/s500x750/740d23b1e14a96d02282d62190ee61e2a30aed4d.gifv"),
        arrayOf("tubi", "https://raw.githubusercontent.com/ImKaptain/nuvio-art/main/art/streaming-services/tubi/tubi-hover.gif"),
    )

    private val mem = HashMap<String, List<Row>>()
    private val memAt = HashMap<String, Long>()

    @Volatile
    private var TRUST_ALL_SF: SSLSocketFactory? = null

    @Volatile
    private var TRUST_ALL_HV: HostnameVerifier? = null

    fun gif(key: String?): String? = GIFS.firstOrNull { it[0] == key }?.get(1)

    fun find(key: String?): Service = ALL.firstOrNull { it.key == key } ?: ALL[0]

    fun tmdbKey(c: Context): String {
        val k = U.prefs(c).getString("tmdb_key", "") ?: ""
        return if (TextUtils.isEmpty(k)) "106e0fba482b5f0bf93beb96fa94ba46" else k
    }

    /** Services we can show titles for right now. */
    fun canBrowse(c: Context, s: Service): Boolean = s.hasCatalog() || !TextUtils.isEmpty(tmdbKey(c))

    /** Top picks for the home row: the first row's titles. */
    fun cached(key: String?): List<ContinueWatchlist.Item>? {
        val r = mem[key] ?: return null
        val out = ArrayList<ContinueWatchlist.Item>()
        val seen = HashSet<String>()
        for (row in r) {
            for (it in row.items) {
                if (out.size >= 16) return out
                if (seen.add("${it.type}${it.imdbId}")) out.add(it)
                if (out.size >= 8 && row === r[0]) break
            }
        }
        return out
    }

    fun load(c: Context, key: String, cb: Cb) {
        val hit = mem[key]
        val at = memAt[key]
        if (hit != null && at != null && System.currentTimeMillis() - at < 6 * 3600000L) {
            cb.done(hit)
            return
        }
        val app = c.applicationContext
        U.IO.execute {
            val rows = loadSync(app, key)
            U.MAIN.post { cb.done(rows) }
        }
    }

    @Synchronized
    fun loadSync(c: Context, key: String): List<Row> {
        val s = find(key)
        val tk = tmdbKey(c)
        var rows: List<Row> = ArrayList()
        if (!TextUtils.isEmpty(tk)) rows = tmdbRows(c, s, tk)
        if (rows.isEmpty() && s.hasCatalog()) rows = catalogRows(c, s)
        if (rows.isNotEmpty()) {
            mem[key] = rows
            memAt[key] = System.currentTimeMillis()
        }
        return rows
    }

    // ---------------------------------------------------------------- TMDB (same sources as Nuvio)
    private fun tmdbRows(c: Context, s: Service, k: String): List<Row> {
        val rows = ArrayList<Row>()
        val base = "https://api.themoviedb.org/3"
        val prov = "&with_watch_providers=${Uri.encode(s.providers)}&watch_region=${s.region}"
        if (s.tmdbList > 0) {
            add(rows, "Top 10 Movies", parseTmdb(cachedGet(c, "$base/list/${s.tmdbList}?api_key=$k", "items"), "movie", s))
        }
        add(rows, "Popular Series", parseTmdb(cachedGet(c, "$base/discover/tv?api_key=$k$prov&sort_by=popularity.desc&vote_count.gte=25", "results"), "series", s))
        add(rows, "Popular Movies", parseTmdb(cachedGet(c, "$base/discover/movie?api_key=$k$prov&sort_by=popularity.desc&vote_count.gte=25", "results"), "movie", s))
        add(rows, "New Series", parseTmdb(cachedGet(c, "$base/discover/tv?api_key=$k$prov&sort_by=first_air_date.desc&vote_count.gte=5", "results"), "series", s))
        add(rows, "New Movies", parseTmdb(cachedGet(c, "$base/discover/movie?api_key=$k$prov&sort_by=primary_release_date.desc&vote_count.gte=5&without_genres=99", "results"), "movie", s))
        add(rows, "Top Rated", parseTmdb(cachedGet(c, "$base/discover/movie?api_key=$k$prov&sort_by=vote_average.desc&vote_count.gte=300", "results"), "movie", s))
        return rows
    }

    private fun add(rows: MutableList<Row>, title: String, items: List<ContinueWatchlist.Item>) {
        if (items.isNotEmpty()) rows.add(Row(title, items))
    }

    private fun parseTmdb(arr: JSONArray?, fallbackType: String, s: Service): List<ContinueWatchlist.Item> {
        val out = ArrayList<ContinueWatchlist.Item>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val mt = o.optString("media_type", "")
            val type = if ("tv" == mt) "series" else if ("movie" == mt) "movie" else fallbackType
            val it = ContinueWatchlist.Item()
            it.pkg = U.NUVIO
            it.type = type
            it.tmdbId = o.optLong("id")
            it.imdbId = "tmdb:${it.tmdbId}"
            it.title = o.optString(if ("movie" == type) "title" else "name", o.optString("title", o.optString("name")))
            if (TextUtils.isEmpty(it.title) || it.tmdbId == 0L) continue
            it.desc = o.optString("overview", null)
            val bd = o.optString("backdrop_path", null)
            val ps = o.optString("poster_path", null)
            if (bd != null && "null" != bd) {
                it.poster = "https://image.tmdb.org/t/p/original$bd"
                it.thumb = "https://image.tmdb.org/t/p/w780$bd"
            }
            if (ps != null && "null" != ps) it.posterTall = "https://image.tmdb.org/t/p/w342$ps"
            val date = o.optString(if ("movie" == type) "release_date" else "first_air_date", "")
            if (date.length >= 4) it.year = date.substring(0, 4)
            val v = o.optDouble("vote_average", 0.0)
            if (v > 0) it.rating = "★ " + String.format(Locale.ROOT, "%.1f", v)
            it.channel = s.name
            out.add(it)
        }
        return out
    }

    /** Title logo (the film's own wordmark) from TMDB, if there is one. */
    fun tmdbLogo(c: Context, it: ContinueWatchlist.Item): String? {
        val k = tmdbKey(c)
        if (TextUtils.isEmpty(k) || it.tmdbId == 0L) return null
        val path = if ("series" == it.type) "tv" else "movie"
        val logos = cachedGet(c, "https://api.themoviedb.org/3/$path/${it.tmdbId}/images?api_key=$k&include_image_language=en,null", "logos")
        if (logos == null || logos.length() == 0) return null
        val best = logos.optJSONObject(0) ?: return null
        return "https://image.tmdb.org/t/p/w500${best.optString("file_path")}"
    }

    /** Backfills year/genre/tmdbId/type from TMDB when a Watch Next item omits them. */
    fun tmdbFillMeta(c: Context, it: ContinueWatchlist.Item?): Boolean {
        if (it == null) return false
        var needYear = TextUtils.isEmpty(it.year)
        val needGenre = TextUtils.isEmpty(it.genre)
        val needId = it.tmdbId <= 0
        if (!needYear && !needGenre && !needId) return false
        val k = tmdbKey(c)
        if (TextUtils.isEmpty(k) || TextUtils.isEmpty(it.title)) return false
        var changed = false
        if (it.tmdbId <= 0 || needYear) {
            val results = cachedGet(c, "https://api.themoviedb.org/3/search/multi?api_key=$k&query=${Uri.encode(it.title)}", "results")
            if (results != null) {
                for (i in 0 until results.length()) {
                    val o = results.optJSONObject(i) ?: continue
                    val mt = o.optString("media_type", "")
                    if ("movie" != mt && "tv" != mt) continue
                    if (it.tmdbId <= 0) {
                        it.tmdbId = o.optLong("id")
                        if (TextUtils.isEmpty(it.type)) it.type = if ("tv" == mt) "series" else "movie"
                        changed = true
                    }
                    if (needYear) {
                        val date = o.optString(if ("movie" == mt) "release_date" else "first_air_date", "")
                        if (date.length >= 4) {
                            it.year = date.substring(0, 4)
                            needYear = false
                            changed = true
                        }
                    }
                    break
                }
            }
        }
        if (it.tmdbId > 0 && (needYear || needGenre)) {
            val path = if ("series" == it.type) "tv" else "movie"
            val detail = cachedGetObject(c, "https://api.themoviedb.org/3/$path/${it.tmdbId}?api_key=$k")
            if (detail != null) {
                if (needYear) {
                    val date = detail.optString(if ("series" == it.type) "first_air_date" else "release_date", "")
                    if (date.length >= 4) {
                        it.year = date.substring(0, 4)
                        changed = true
                    }
                }
                if (needGenre) {
                    val gs = detail.optJSONArray("genres")
                    if (gs != null && gs.length() > 0) {
                        val names = ArrayList<String>()
                        var i = 0
                        while (i < gs.length() && names.size < 2) {
                            val g = gs.optJSONObject(i)
                            val name = g?.optString("name", "")?.trim() ?: ""
                            if (!TextUtils.isEmpty(name)) names.add(name)
                            i++
                        }
                        if (names.isNotEmpty()) {
                            it.genre = TextUtils.join(", ", names)
                            changed = true
                        }
                    }
                }
            }
        }
        return changed
    }

    /** Ranked list of YouTube trailer keys for a title (addon metadata first, then TMDB videos API). */
    fun tmdbTrailerKeys(c: Context, it: ContinueWatchlist.Item?): List<String> {
        val out = ArrayList<String>()
        if (it == null) return out
        if (!TextUtils.isEmpty(it.trailerKey)) out.add(it.trailerKey!!.trim())
        val k = tmdbKey(c)
        if (TextUtils.isEmpty(k)) return out
        var isSeries = "series" == it.type
        var id = it.tmdbId
        val imdb = it.imdbId
        if (id <= 0 && !TextUtils.isEmpty(imdb)) {
            if (imdb!!.startsWith("tmdb:")) {
                try {
                    id = imdb.substring(5).trim().toLong()
                } catch (_: Throwable) {
                }
            } else if (imdb.startsWith("tt")) {
                val findUrl = "https://api.themoviedb.org/3/find/${Uri.encode(imdb)}?api_key=$k&external_source=imdb_id"
                var matches = cachedGet(c, findUrl, if (isSeries) "tv_results" else "movie_results")
                if (matches == null || matches.length() == 0) {
                    matches = cachedGet(c, findUrl, if (isSeries) "movie_results" else "tv_results")
                    if (matches != null && matches.length() > 0) isSeries = !isSeries
                }
                if (matches != null && matches.length() > 0) {
                    matches.optJSONObject(0)?.let { m -> id = m.optLong("id") }
                }
            }
        }
        if (id <= 0) {
            tmdbFillMeta(c, it)
            id = it.tmdbId
            isSeries = "series" == it.type
        }
        if (id <= 0) return out
        val videos = cachedGet(c, "https://api.themoviedb.org/3/${if (isSeries) "tv" else "movie"}/$id/videos?api_key=$k", "results")
        if (videos == null || videos.length() == 0) return out
        val s4 = ArrayList<String>()
        val s3 = ArrayList<String>()
        val s2 = ArrayList<String>()
        val s1 = ArrayList<String>()
        for (i in 0 until videos.length()) {
            val v = videos.optJSONObject(i) ?: continue
            if (!"YouTube".equals(v.optString("site"), ignoreCase = true)) continue
            val key = v.optString("key", "").trim()
            if (TextUtils.isEmpty(key) || out.contains(key)) continue
            val type = v.optString("type", "").lowercase(Locale.ROOT)
            val official = v.optBoolean("official", false)
            when {
                type.contains("trailer") -> if (official) s4.add(key) else s3.add(key)
                type.contains("teaser") -> s2.add(key)
                else -> s1.add(key)
            }
        }
        for (key in s4) if (!out.contains(key)) out.add(key)
        for (key in s3) if (!out.contains(key)) out.add(key)
        for (key in s2) if (!out.contains(key)) out.add(key)
        for (key in s1) if (!out.contains(key)) out.add(key)
        return out
    }

    // ---------------------------------------------------------------- public catalog fallback
    private fun catalogRows(c: Context, s: Service): List<Row> {
        val rows = ArrayList<Row>()
        add(rows, "Top Movies", parseCatalog(cachedGet(c, "$CATALOG/catalog/movie/${s.catalog}.json", "metas"), "movie", s))
        add(rows, "Top Series", parseCatalog(cachedGet(c, "$CATALOG/catalog/series/${s.catalog}.json", "metas"), "series", s))
        return rows
    }

    private fun parseCatalog(metas: JSONArray?, type: String, s: Service): List<ContinueWatchlist.Item> {
        val out = ArrayList<ContinueWatchlist.Item>()
        if (metas == null) return out
        for (k in 0 until metas.length()) {
            val o = metas.optJSONObject(k) ?: continue
            val it = ContinueWatchlist.Item()
            it.pkg = U.NUVIO
            it.type = type
            it.imdbId = o.optString("imdb_id", o.optString("id"))
            it.title = o.optString("name")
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
            it.channel = s.name
            out.add(it)
        }
        return out
    }

    // ---------------------------------------------------------------- open in Nuvio / Stremio
    fun open(c: Context, it: ContinueWatchlist.Item?): Boolean {
        if (it == null) return false
        val player = U.prefs(c).getInt("open_player", 0)
        val pm = c.packageManager
        if (player == 1) {
            var pkg = "com.stremio.one"
            for (p in arrayOf("com.stremio.one", "com.stremio.app", "com.stremio.stremio")) {
                try {
                    pm.getPackageInfo(p, 0)
                    pkg = p
                    break
                } catch (_: Throwable) {
                }
            }
            val stremioType = if ("tv" == it.type || "show" == it.type || "series" == it.type) "series" else "movie"
            val links = ArrayList<String>()
            val imdb = it.imdbId
            if (!imdb.isNullOrEmpty() && imdb.startsWith("tt")) {
                links.add("stremio://detail/$stremioType/$imdb")
                links.add("stremio:///detail/$stremioType/$imdb")
                links.add("stremio://$stremioType/$imdb")
                links.add("stremio://cinemeta/$stremioType/$imdb")
            }
            if (it.tmdbId > 0) {
                links.add("stremio://detail/$stremioType/tmdb:${it.tmdbId}")
                links.add("stremio://detail/tmdb/${it.tmdbId}")
                links.add("stremio://tmdb/${it.tmdbId}")
            }
            if (!imdb.isNullOrEmpty() && !links.contains("stremio://detail/$stremioType/$imdb")) {
                links.add("stremio://detail/$stremioType/$imdb")
                links.add("stremio://$stremioType/$imdb")
            }
            for (l in links) {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(l)).setPackage(pkg)
                if (Apps.start(c, i)) {
                    Apps.noteLaunch(c, pkg)
                    return true
                }
            }
            for (l in links) {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(l))
                if (Apps.start(c, i)) {
                    Apps.noteLaunch(c, pkg)
                    return true
                }
            }
            return Apps.launchPackage(c, pkg)
        } else {
            var pkg = U.NUVIO
            for (candidate in arrayOf(U.NUVIO, "com.nuvio.tv")) {
                try {
                    pm.getPackageInfo(candidate, 0)
                    pkg = candidate
                    break
                } catch (_: Throwable) {
                }
            }
            val links = ArrayList<String>()
            if (it.tmdbId > 0) {
                links.add("nuvio://tmdb/${it.type}/${it.tmdbId}")
            } else {
                links.add("nuvio://${it.type}/${it.imdbId}")
                links.add("nuvio://detail/${it.type}/${it.imdbId}")
            }
            for (l in links) {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(l)).setPackage(pkg)
                if (Apps.start(c, i)) {
                    Apps.noteLaunch(c, pkg)
                    return true
                }
            }
            return Apps.launchPackage(c, pkg)
        }
    }

    // ---------------------------------------------------------------- http + disk cache
    private fun cachedGetObject(c: Context, url: String): JSONObject? = try {
        val f = Img.file(c, "json:$url")
        var body: String? = null
        val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < 6 * 3600000L
        if (!fresh) {
            body = get(url)
            if (body != null) FileOutputStream(f).use { o -> o.write(body.toByteArray(StandardCharsets.UTF_8)) }
        }
        if (body == null && f.exists()) body = read(f)
        if (body == null) null else JSONObject(body)
    } catch (t: Throwable) {
        Log.w(TAG, "get ${url.replace("api_key=[^&]+".toRegex(), "api_key=…")}", t)
        null
    }

    private fun cachedGet(c: Context, url: String, arrayKey: String): JSONArray? =
        cachedGetObject(c, url)?.optJSONArray(arrayKey)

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
            conn.setRequestProperty("User-Agent", "MoraTV/1.2 (Android TV)")
            if (conn.responseCode != 200) return null
            conn.inputStream.use { input ->
                val bo = ByteArrayOutputStream()
                val b = ByteArray(16384)
                var n: Int
                while (input.read(b).also { n = it } > 0) bo.write(b, 0, n)
                bo.toString("UTF-8")
            }
        } catch (_: Throwable) {
            null
        } finally {
            con?.disconnect()
        }
    }

    @Throws(Exception::class)
    private fun read(f: File): String = FileInputStream(f).use { input ->
        val bo = ByteArrayOutputStream()
        val b = ByteArray(16384)
        var n: Int
        while (input.read(b).also { n = it } > 0) bo.write(b, 0, n)
        bo.toString("UTF-8")
    }

    internal class Service(
        val key: String,
        val name: String,
        val catalog: String?,
        val color: Int,
        val cover: String,
        val logo: String?,
        val hero: String,
        val providers: String,
        val region: String,
        val tmdbList: Long,
    ) {
        fun hasCatalog(): Boolean = catalog != null
    }

    internal class Row(val title: String, val items: List<ContinueWatchlist.Item>)

    internal fun interface Cb {
        fun done(rows: List<Row>)
    }
}
