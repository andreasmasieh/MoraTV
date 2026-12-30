package com.moratv.home

import android.content.Context
import android.text.TextUtils
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.min

/** Blocking stats from the NextDNS API (needs the profile id + an API key, kept in private prefs). */
internal object NextDnsStats {
    private var cached: Stats? = null
    private var cachedAt: Long = 0

    fun profile(c: Context): String = U.prefs(c).getString("nextdns_id", "") ?: ""

    fun key(c: Context): String = U.prefs(c).getString("nextdns_key", "") ?: ""

    fun configured(c: Context): Boolean = !TextUtils.isEmpty(profile(c)) && !TextUtils.isEmpty(key(c))

    fun cached(): Stats? = cached

    fun load(c: Context): Stats? {
        val cur = cached
        if (cur != null && System.currentTimeMillis() - cachedAt < 5 * 60000L) return cur
        val s = Stats()
        val base = "https://api.nextdns.io/profiles/${profile(c)}/analytics/"
        try {
            val st = get(c, "${base}status?from=-24h").getJSONArray("data")
            for (i in 0 until st.length()) {
                val o = st.getJSONObject(i)
                val q = o.optLong("queries")
                s.total += q
                if ("blocked" == o.optString("status")) s.blocked += q
            }
            val dom = get(c, "${base}domains?status=blocked&from=-24h&limit=3").getJSONArray("data")
            for (i in 0 until dom.length()) {
                val o = dom.getJSONObject(i)
                s.topBlocked.add(arrayOf(o.optString("domain"), o.optLong("queries").toString()))
            }
            val wk = get(c, "${base}status;series?from=-7d&interval=1d").getJSONArray("data")
            for (i in 0 until wk.length()) {
                val o = wk.getJSONObject(i)
                if ("blocked" != o.optString("status")) continue
                val q = o.optJSONArray("queries") ?: continue
                val n = q.length()
                val count = min(7, n)
                for (k in 0 until count) {
                    val v = q.optLong(n - count + k)
                    s.week[7 - count + k] = v
                    s.weekBlocked += v
                }
            }
            val top7 = get(c, "${base}domains?status=blocked&from=-7d&limit=1").getJSONArray("data")
            if (top7.length() > 0) s.topWeek = top7.getJSONObject(0).optString("domain")
        } catch (t: Throwable) {
            s.error = t.message
        }
        if (s.error == null) {
            cached = s
            cachedAt = System.currentTimeMillis()
        }
        return s
    }

    @Throws(Exception::class)
    private fun get(c: Context, url: String): JSONObject {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 8000
            con.readTimeout = 12000
            con.setRequestProperty("X-Api-Key", key(c))
            val code = con.responseCode
            if (code != 200) throw Exception("NextDNS $code")
            con.inputStream.use { input ->
                val bo = ByteArrayOutputStream()
                val b = ByteArray(8192)
                var n: Int
                while (input.read(b).also { n = it } > 0) bo.write(b, 0, n)
                return JSONObject(bo.toString("UTF-8"))
            }
        } finally {
            con.disconnect()
        }
    }

    internal class Stats {
        var blocked: Long = 0
        var total: Long = 0
        val topBlocked: MutableList<Array<String>> = ArrayList() // {domain, count}
        var week: LongArray = LongArray(7)
        var weekBlocked: Long = 0
        var topWeek: String? = null
        var error: String? = null
    }
}
