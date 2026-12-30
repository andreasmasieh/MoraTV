package com.moratv.home

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.Cursor
import android.media.tv.TvContract
import android.net.Uri
import android.text.TextUtils
import android.util.Log
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Reads the rows Nuvio publishes for the Android TV home screen (its channels and its Continue
 * Watching list) through the system TV provider, and turns them into hero-wall items.
 */
internal object ContinueWatchlist {
    private const val TAG = "MoraTVNuvio"

    /** Spacing used for apps that only publish an ordered Continue Watching list. */
    private const val ORDER_STEP_MS = 24L * 60 * 60 * 1000

    /** Three or more "watch times" this close are a bulk list write, not real view times. */
    private const val BATCH_SPAN_MS = 5L * 60 * 1000

    fun load(c: Context, fillFromOthers: Boolean): Result {
        val r = Result()
        val channelNames = HashMap<Long, String>()
        var ch: Cursor? = null
        try {
            ch = c.contentResolver.query(
                TvContract.Channels.CONTENT_URI,
                arrayOf(TvContract.Channels._ID, TvContract.Channels.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )
            if (ch != null) while (ch.moveToNext()) channelNames[ch.getLong(0)] = ch.getString(1) ?: ""
        } catch (t: Throwable) {
            Log.w(TAG, "channels", t)
        } finally {
            ch?.close()
        }

        val nuvio = ArrayList<Item>()
        val others = ArrayList<Item>()
        val appContinue = ArrayList<Item>()
        var cur: Cursor? = null
        try {
            cur = c.contentResolver.query(TvContract.PreviewPrograms.CONTENT_URI, null, null, null, null)
            if (cur != null) {
                while (cur.moveToNext()) {
                    val it = read(cur, false)
                    if (it == null || TextUtils.isEmpty(it.art())) continue
                    val cid = getLong(cur, "channel_id")
                    it.channel = channelNames[cid]
                    it.channel?.let { chName -> r.channels.add(chName) }
                    if (it.isNuvio()) nuvio.add(it) else others.add(it)
                    val channel = it.channel?.lowercase(Locale.ROOT) ?: ""
                    if (it.pkg != null && (channel.contains("continue") || channel.contains("watching") || channel.contains("play next"))) {
                        it.engaged = getLong(cur, "last_engagement_time_utc_millis")
                        appContinue.add(it)
                    }
                }
            }
        } catch (se: SecurityException) {
            r.error = "permission"
            Log.w(TAG, "preview programs: no permission", se)
        } catch (t: Throwable) {
            r.error = t.javaClass.simpleName
            Log.w(TAG, "preview programs", t)
        } finally {
            cur?.close()
        }

        val prefs = U.prefs(c)
        val cwEnabled = prefs.getBoolean(U.P_HERO_FILL, true)

        val nuvioNext = ArrayList<Item>()
        val otherNext = ArrayList<Item>()
        cur = null
        try {
            cur = c.contentResolver.query(TvContract.WatchNextPrograms.CONTENT_URI, null, null, null, null)
            if (cur != null) {
                while (cur.moveToNext()) {
                    val it = read(cur, true) ?: continue
                    if (TextUtils.isEmpty(it.pkg) && it.intentUri != null) {
                        val intent = it.intentUri!!.lowercase(Locale.ROOT)
                        when {
                            intent.contains("stremio") -> it.pkg = "com.stremio.one"
                            intent.contains("nuvio") -> it.pkg = U.NUVIO
                            intent.contains("wetv") || intent.contains("qqlive") -> it.pkg = "com.ktcp.osvideo"
                        }
                    }
                    if (!cwAppEnabled(prefs, it.pkg ?: "")) continue
                    it.engaged = getLong(cur, "last_engagement_time_utc_millis")
                    if (it.isNuvio()) nuvioNext.add(it) else otherNext.add(it)
                }
            }
        } catch (_: SecurityException) {
            if (r.error == null) r.error = "permission"
        } catch (t: Throwable) {
            Log.w(TAG, "watch next", t)
        } finally {
            cur?.close()
        }

        r.nuvioContinue = nuvioNext.size

        dedupe(nuvio)
        r.picks.addAll(nuvio)
        r.nuvioPicks = nuvio.size

        if (cwEnabled) {
            val allNext = ArrayList<Item>()
            allNext.addAll(nuvioNext)
            allNext.addAll(otherNext)
            val have = HashSet<String>()
            for (it in allNext) have.add(titleKey(it))

            val stamps = HashMap<String, MutableList<Long>>()
            for (it in allNext) {
                val pkg = it.pkg
                if (pkg != null && it.engaged > 0) {
                    stamps.getOrPut(pkg) { ArrayList() }.add(it.engaged)
                }
            }
            val anchors = HashMap<String, Long>()
            val batched = HashSet<String>()
            for ((pkg, ts) in stamps) {
                ts.sortDescending()
                anchors[pkg] = ts[0]
                var i = 0
                while (i + 2 < ts.size) {
                    if (ts[i] - ts[i + 2] <= BATCH_SPAN_MS) {
                        batched.add(pkg)
                        break
                    }
                    i++
                }
            }
            for (pkg in batched) {
                val appItems = allNext.filter { pkg == it.pkg }.sortedByDescending { it.engaged }
                val anchor = anchors[pkg] ?: continue
                for (i in appItems.indices) {
                    appItems[i].engaged = max(1L, anchor - i * ORDER_STEP_MS)
                }
            }

            val previewRank = HashMap<String, Int>()
            for (it in appContinue) {
                val pkg = it.pkg ?: ""
                if (!cwAppEnabled(prefs, pkg)) continue
                val rank = previewRank[pkg] ?: 0
                previewRank[pkg] = rank + 1
                if (it.engaged <= 0) {
                    var anchor = anchors[pkg]
                    if (anchor == null || anchor <= 0) {
                        val last = lastUsed(prefs, pkg)
                        if (last > 0) {
                            anchor = last
                            anchors[pkg] = last
                        }
                    }
                    if (anchor != null && anchor > 0) {
                        it.engaged = max(1L, anchor - rank.toLong() * ORDER_STEP_MS)
                    }
                }
                if (!have.add(titleKey(it))) continue
                allNext.add(it)
            }

            allNext.sortByDescending { it.engaged }
            dedupe(allNext)
            r.continueWatching.addAll(allNext)
        }
        if (fillFromOthers && r.picks.size < 6) {
            dedupe(others)
            for (it in others) {
                if (r.picks.size >= 24) break
                r.picks.add(it)
                r.otherPicks++
            }
        }
        return r
    }

    private fun dedupe(list: MutableList<Item>) {
        val seen = HashSet<String>()
        val out = ArrayList<Item>()
        for (it in list) if (seen.add(it.key())) out.add(it)
        list.clear()
        list.addAll(out)
    }

    private fun titleKey(it: Item): String =
        "${it.pkg?.lowercase(Locale.ROOT) ?: ""}|${it.title?.trim()?.lowercase(Locale.ROOT) ?: ""}"

    /** Last time the user opened this app from MoraTV (package aliases included). */
    private fun lastUsed(prefs: SharedPreferences, pkg: String): Long {
        if (TextUtils.isEmpty(pkg)) return 0
        var last = prefs.getLong("last_$pkg", 0)
        val p = pkg.lowercase(Locale.ROOT)
        val aliases = when {
            p.contains("stremio") -> arrayOf("com.stremio.one", "com.stremio.app", "com.stremio.stremio")
            p.contains("nuvio") -> arrayOf(U.NUVIO, "com.nuvio.tv")
            else -> null
        }
        if (aliases != null) {
            for (a in aliases) {
                val t = prefs.getLong("last_$a", 0)
                if (t > last) last = t
            }
        }
        return last
    }

    /** Whether an app is enabled in the Continue Watch List (default on, matching Settings). */
    private fun cwAppEnabled(prefs: SharedPreferences, pkg: String): Boolean {
        if (TextUtils.isEmpty(pkg)) return true
        val key = "cw_app_$pkg"
        if (prefs.contains(key)) return prefs.getBoolean(key, true)
        val p = pkg.lowercase(Locale.ROOT)
        val aliases = when {
            p.contains("stremio") -> arrayOf("com.stremio.one", "com.stremio.app", "com.stremio.stremio")
            p.contains("nuvio") -> arrayOf(U.NUVIO, "com.nuvio.tv")
            else -> null
        }
        if (aliases != null) {
            for (a in aliases) {
                if (prefs.contains("cw_app_$a")) return prefs.getBoolean("cw_app_$a", true)
            }
        }
        return true
    }

    private fun read(c: Cursor, watchNext: Boolean): Item? {
        val it = Item()
        it.watchNext = watchNext
        it.pkg = get(c, "package_name")
        it.title = get(c, "title")
        if (TextUtils.isEmpty(it.title)) return null
        val ep = get(c, "episode_title")
        val sn = get(c, "season_display_number")
        val en = get(c, "episode_display_number")
        it.episode = if (!TextUtils.isEmpty(sn) && !TextUtils.isEmpty(en)) {
            "S$sn E$en" + if (TextUtils.isEmpty(ep)) "" else "  $ep"
        } else {
            ep
        }
        it.desc = get(c, "short_description")
        it.longDesc = get(c, "long_description")
        it.poster = get(c, "poster_art_uri")
        it.thumb = get(c, "thumbnail_uri")
        it.logo = get(c, "logo_uri")
        it.intentUri = get(c, "intent_uri")
        if (TextUtils.isEmpty(it.pkg) && !TextUtils.isEmpty(it.intentUri)) {
            try {
                val parsed = Intent.parseUri(it.intentUri, Intent.URI_INTENT_SCHEME)
                it.pkg = parsed.`package` ?: parsed.component?.packageName
            } catch (_: Throwable) {
            }
        }
        it.durationMs = getLong(c, "duration_millis")
        it.positionMs = getLong(c, "last_playback_position_millis")
        it.posterAspect = getLong(c, "poster_art_aspect_ratio").toFloat()
        val rd = get(c, "release_date")
        if (rd != null && rd.length >= 4) it.year = rd.substring(0, 4)
        val g = get(c, "canonical_genre")
        if (!TextUtils.isEmpty(g)) {
            try {
                @Suppress("DEPRECATION")
                val gs = TvContract.Programs.Genres.decode(g!!)
                val nice = ArrayList<String>()
                for (s in gs) {
                    if (nice.size >= 2) break
                    val t = s.replace('_', ' ').lowercase(Locale.ROOT)
                    if (t.isEmpty()) continue
                    nice.add(t.replaceFirstChar { it.uppercaseChar() })
                }
                it.genre = TextUtils.join(", ", nice)
            } catch (_: Throwable) {
            }
        }
        val cr = get(c, "content_rating")
        if (!cr.isNullOrEmpty()) {
            val last = cr.substring(cr.lastIndexOf('/') + 1)
            val us = last.lastIndexOf('_')
            val ratingVal = if (us >= 0) last.substring(us + 1) else last
            it.contentRating = if (ratingVal.contains(",")) null else ratingVal
        }
        val rv = get(c, "review_rating")
        if (!TextUtils.isEmpty(rv)) {
            val style = getLong(c, "review_rating_style")
            if (style == 2L) it.rating = "$rv%"
            else if (style == 0L) it.rating = "★ $rv"
        }
        return it
    }

    private fun get(c: Cursor, col: String): String? {
        val i = c.getColumnIndex(col)
        if (i < 0) return null
        return try {
            c.getString(i)
        } catch (_: Throwable) {
            null
        }
    }

    private fun getLong(c: Cursor, col: String): Long {
        val i = c.getColumnIndex(col)
        if (i < 0) return 0
        return try {
            if (c.isNull(i)) 0 else c.getLong(i)
        } catch (_: Throwable) {
            0
        }
    }

    fun duration(ms: Long): String {
        val m = ms / 60000
        if (m < 60) return "${m}m"
        return "${m / 60}h ${m % 60}m"
    }

    /** Open the title in its app (Nuvio), falling back to just opening the app. */
    fun open(c: Context, it: Item?): Boolean {
        if (it != null && it.imdbId != null) return Streaming.open(c, it)
        if (it != null && !TextUtils.isEmpty(it.intentUri)) {
            try {
                var i = Intent.parseUri(it.intentUri, Intent.URI_INTENT_SCHEME)
                if (i.`package` == null && i.component == null && it.pkg != null) {
                    val probe = Intent(i).setPackage(it.pkg)
                    if (c.packageManager.queryIntentActivities(probe, 0).isNotEmpty()) i = probe
                }
                if (Apps.start(c, i)) {
                    Apps.noteLaunch(c, it.pkg)
                    return true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "open", t)
            }
            try {
                val v = Intent(Intent.ACTION_VIEW, Uri.parse(it.intentUri))
                if (it.pkg != null) v.setPackage(it.pkg)
                if (Apps.start(c, v)) return true
            } catch (_: Throwable) {
            }
        }
        return Apps.launchPackage(c, it?.pkg ?: U.NUVIO)
    }

    internal class Item {
        var pkg: String? = null
        var title: String? = null
        var episode: String? = null
        var desc: String? = null
        var longDesc: String? = null
        var poster: String? = null
        var thumb: String? = null
        var logo: String? = null
        var intentUri: String? = null
        var channel: String? = null
        var genre: String? = null
        var rating: String? = null
        var year: String? = null
        var contentRating: String? = null
        var type: String? = null
        var imdbId: String? = null
        var posterTall: String? = null
        var runtime: String? = null
        var trailerKey: String? = null
        var tmdbId: Long = 0
        var durationMs: Long = 0
        var positionMs: Long = 0
        var engaged: Long = 0
        var posterAspect: Float = 0f
        var watchNext: Boolean = false

        fun isNuvio(): Boolean = U.NUVIO == pkg

        /** Wide backdrop art for the full-screen hero (landscape thumb before the portrait poster). */
        fun art(): String? = when {
            !TextUtils.isEmpty(thumb) -> thumb
            !TextUtils.isEmpty(poster) -> poster
            !TextUtils.isEmpty(posterTall) -> posterTall
            else -> logo
        }

        /** Art for card rows (grid items). */
        fun cardArt(): String? = when {
            !TextUtils.isEmpty(thumb) -> thumb
            !TextUtils.isEmpty(poster) -> poster
            !TextUtils.isEmpty(posterTall) -> posterTall
            else -> logo
        }

        fun key(): String = "$pkg|$title|$episode"

        fun meta(): String {
            val parts = ArrayList<String>()
            if (!TextUtils.isEmpty(year)) parts.add(year!!)
            if (!TextUtils.isEmpty(genre)) parts.add(genre!!)
            if (durationMs > 60000) parts.add(duration(durationMs))
            else if (!TextUtils.isEmpty(runtime)) parts.add(runtime!!)
            if (!TextUtils.isEmpty(contentRating)) parts.add(contentRating!!)
            if (!TextUtils.isEmpty(rating)) parts.add(rating!!)
            return TextUtils.join("  ·  ", parts)
        }

        fun progress(): Float {
            if (durationMs <= 0 || positionMs <= 0) return 0f
            return min(1f, positionMs / durationMs.toFloat())
        }
    }

    internal class Result {
        val picks: MutableList<Item> = ArrayList()
        val continueWatching: MutableList<Item> = ArrayList()
        var nuvioPicks: Int = 0
        var nuvioContinue: Int = 0
        var otherPicks: Int = 0
        var error: String? = null
        val channels: MutableSet<String> = HashSet()
    }
}
