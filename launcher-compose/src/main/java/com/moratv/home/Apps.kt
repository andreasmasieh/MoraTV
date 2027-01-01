package com.moratv.home

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Installed apps, sorted into Watch / Play / Listen / Tools automatically. */
internal object Apps {
    const val WATCH: String = "watch"
    const val PLAY: String = "play"
    const val LISTEN: String = "listen"
    const val TOOLS: String = "tools"
    const val OTHER: String = "other"

    private val KNOWN = HashMap<String, String>()
    private val HIDDEN = HashSet<String>()

    /** Default order before the launcher has learned what you use. */
    val SEED: Array<String> = arrayOf(
        "com.nuvio.app", "com.google.android.youtube.tv", "com.amazon.amazonvideo.livingroom",
        "in.startv.hotstar", "com.crunchyroll.crunchyroid", "com.stremio.one", "com.fancode.tv",
        "com.google.android.youtube.tvmusic", "com.nvidia.geforcenow", "com.redphx.betterxc",
        "net.gtvbox.videoplayer", "com.google.android.videos"
    )

    init {
        val watch = arrayOf(
            "com.nuvio.app", "com.google.android.youtube.tv", "com.amazon.amazonvideo.livingroom",
            "in.startv.hotstar", "com.crunchyroll.crunchyroid", "com.fancode.tv", "com.stremio.one",
            "com.google.android.videos", "com.ted.android.tv", "net.gtvbox.videoplayer",
            "com.netflix.ninja", "com.graymatrix.did", "com.sonyliv", "com.jio.jioplay.tv",
            "com.disney.disneyplus", "com.plexapp.android", "org.xbmc.kodi", "org.videolan.vlc",
            "com.mxtech.videoplayer.ad", "com.liskovsoft.smarttubetv.beta", "com.teamsmart.videomanager.tv",
            "org.jellyfin.androidtv", "com.apple.atve.androidtv.appletv", "com.xgimi.gimiplayer",
            "com.zee5.tv", "com.sonyliv.tv"
        )
        val play = arrayOf(
            "com.nvidia.geforcenow", "com.redphx.betterxc", "com.google.android.play.games",
            "com.microsoft.xcloud", "com.valvesoftware.steamlink", "com.retroarch",
            "com.moonlight_stream.moonlight"
        )
        val listen = arrayOf(
            "com.google.android.youtube.tvmusic", "com.soundcloud.android", "com.xgimi.doubanfm",
            "com.spotify.tv.android", "com.jio.media.jiobeats", "com.gaana", "com.amazon.music.tv",
            "com.apple.android.music", "com.audible.application"
        )
        val tools = arrayOf(
            "com.esaba.downloader", "net.gtvbox.installer", "com.xgimi.filemanager",
            "com.android.vending", "com.android.tv.settings", "com.termux", "com.xgimi.atmosphere",
            "com.xgimi.upgrade", "com.google.android.tvlauncher", "com.cxinventor.file.explorer",
            "com.estrongs.android.pop", "com.xgimi.uiconfiguration"
        )
        for (s in watch) KNOWN[s] = WATCH
        for (s in play) KNOWN[s] = PLAY
        for (s in listen) KNOWN[s] = LISTEN
        for (s in tools) KNOWN[s] = TOOLS
        HIDDEN.addAll(
            listOf(
                "com.moratv.home", "com.android.camera2", "com.xgimi.bugreportsender",
                "com.mediatek.wwtv.webview", "com.thorium.webview", "com.android.tv.settings.system",
                "com.xgimi.uiconfiguration"
            )
        )
    }

    fun load(c: Context): List<App> {
        val pm = c.packageManager
        val prefs = U.prefs(c)
        val map = LinkedHashMap<String, App>()
        val tv = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        for (ri in pm.queryIntentActivities(tv, 0)) add(pm, prefs, map, ri)
        val phone = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        for (ri in pm.queryIntentActivities(phone, 0)) add(pm, prefs, map, ri)
        val out = ArrayList(map.values)
        out.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label ?: "" })
        return out
    }

    private fun add(
        pm: PackageManager,
        prefs: SharedPreferences,
        map: MutableMap<String, App>,
        ri: ResolveInfo,
    ) {
        val ai = ri.activityInfo ?: return
        val pkg = ai.packageName
        if (map.containsKey(pkg) || HIDDEN.contains(pkg) || prefs.getBoolean("hide_$pkg", false)) return
        val a = App()
        a.pkg = pkg
        a.component = ComponentName(pkg, ai.name)
        val l = ri.loadLabel(pm)
        a.label = l?.toString() ?: pkg
        if ("com.xgimi.atmosphere" == pkg) a.label = "XGIMI Wall"
        if ("com.android.tv.settings" == pkg) a.label = "Settings"
        try {
            a.banner = ai.loadBanner(pm)
        } catch (_: Throwable) {
        }
        if (a.banner == null) {
            try {
                a.banner = pm.getApplicationBanner(pkg)
            } catch (_: Throwable) {
            }
        }
        try {
            a.icon = ri.loadIcon(pm)
        } catch (_: Throwable) {
        }
        a.category = prefs.getString("cat_$pkg", null) ?: guess(ai.applicationInfo, pkg)
        a.color = dominant(a.icon)
        map[pkg] = a
    }

    fun guess(ai: ApplicationInfo?, pkg: String): String {
        KNOWN[pkg]?.let { return it }
        if (ai != null) {
            @Suppress("DEPRECATION")
            if ((ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0) return PLAY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                when (ai.category) {
                    ApplicationInfo.CATEGORY_GAME -> return PLAY
                    ApplicationInfo.CATEGORY_AUDIO -> return LISTEN
                    ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> return WATCH
                    ApplicationInfo.CATEGORY_PRODUCTIVITY,
                    ApplicationInfo.CATEGORY_NEWS,
                    ApplicationInfo.CATEGORY_MAPS,
                    ApplicationInfo.CATEGORY_SOCIAL -> return TOOLS
                }
            }
        }
        val p = pkg.lowercase(Locale.ROOT)
        if (p.matches(".*(music|radio|audio|podcast|\\.fm|saavn|gaana|spotify).*".toRegex())) return LISTEN
        if (p.matches(".*(game|games|xcloud|steam|emulat|arcade).*".toRegex())) return PLAY
        if (p.matches(".*(video|movie|stream|player|tv|ott|anime|cinema|film|iptv|live).*".toRegex())) return WATCH
        if (p.matches(".*(file|install|download|manager|setting|clean|vpn|browser|remote).*".toRegex())) return TOOLS
        return OTHER
    }

    /** Apps in the order you use them: most recent first, then the seed order. */
    fun favourites(c: Context, all: List<App>, maxCount: Int): List<App> {
        val p = U.prefs(c)
        val out = ArrayList(all)
        val seed = HashMap<String, Int>()
        for (i in SEED.indices) seed[SEED[i]] = i
        out.sortWith { a, b ->
            val an = U.NUVIO == a.pkg
            val bn = U.NUVIO == b.pkg
            if (an != bn) return@sortWith if (an) -1 else 1
            val la = p.getLong("last_${a.pkg}", 0)
            val lb = p.getLong("last_${b.pkg}", 0)
            val ca = p.getInt("count_${a.pkg}", 0)
            val cb = p.getInt("count_${b.pkg}", 0)
            if (ca != cb) return@sortWith cb - ca
            if (la != lb) return@sortWith if (lb > la) 1 else -1
            val sa = seed[a.pkg]
            val sb = seed[b.pkg]
            if (sa != null || sb != null) {
                if (sa == null) return@sortWith 1
                if (sb == null) return@sortWith -1
                return@sortWith sa - sb
            }
            val wa = if (WATCH == a.category) 0 else 1
            val wb = if (WATCH == b.category) 0 else 1
            if (wa != wb) return@sortWith wa - wb
            (a.label ?: "").compareTo(b.label ?: "", ignoreCase = true)
        }
        return out.subList(0, min(maxCount, out.size))
    }

    fun recent(c: Context, all: List<App>, maxCount: Int): List<App> {
        val p = U.prefs(c)
        val out = ArrayList<App>()
        for (a in all) if (p.getLong("last_${a.pkg}", 0) > 0) out.add(a)
        out.sortWith { a, b ->
            p.getLong("last_${b.pkg}", 0).compareTo(p.getLong("last_${a.pkg}", 0))
        }
        if (out.size < maxCount) {
            for (a in favourites(c, all, maxCount * 2)) {
                if (out.size >= maxCount) break
                if (!out.contains(a)) out.add(a)
            }
        }
        return out.subList(0, min(maxCount, out.size))
    }

    fun inCategory(all: List<App>, cat: String): List<App> = all.filter { cat == it.category }

    fun find(all: List<App>?, pkg: String?): App? = all?.firstOrNull { it.pkg == pkg }

    fun noteLaunch(c: Context, pkg: String?) {
        if (pkg == null) return
        val p = U.prefs(c)
        p.edit().putLong("last_$pkg", System.currentTimeMillis())
            .putInt("count_$pkg", p.getInt("count_$pkg", 0) + 1).apply()
    }

    fun launch(c: Context, a: App): Boolean {
        val i = Intent(Intent.ACTION_MAIN).apply {
            component = a.component
            addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        try {
            c.startActivity(i)
            noteLaunch(c, a.pkg)
            return true
        } catch (_: Throwable) {
            val pkg = a.pkg
            val li = if (pkg != null) {
                c.packageManager.getLeanbackLaunchIntentForPackage(pkg)
                    ?: c.packageManager.getLaunchIntentForPackage(pkg)
            } else null
            if (li != null) {
                try {
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    c.startActivity(li)
                    noteLaunch(c, pkg)
                    return true
                } catch (_: Throwable) {
                }
            }
            Toast.makeText(c, "Couldn't open ${a.label}", Toast.LENGTH_SHORT).show()
            return false
        }
    }

    fun launchPackage(c: Context, pkg: String?): Boolean {
        if (pkg == null) return false
        val li = c.packageManager.getLeanbackLaunchIntentForPackage(pkg)
            ?: c.packageManager.getLaunchIntentForPackage(pkg)
            ?: return false
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            c.startActivity(li)
            noteLaunch(c, pkg)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun start(c: Context, i: Intent): Boolean = try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        c.startActivity(i)
        true
    } catch (_: Throwable) {
        false
    }

    fun label(c: Context, pkg: String?): String? {
        if (pkg == null) return null
        when (pkg) {
            "com.nuvio.app", "com.nuvio.tv" -> return "Nuvio"
            "com.stremio.one" -> return "Stremio"
            "com.iqiyi.i18n.tv", "com.iqiyi.i18n" -> return "iQIYI"
            "com.wetv.tv", "com.tencent.qqlivei18n", "com.tencent.qqlivei18n.tw", "com.ktcp.osvideo" -> return "WeTV"
            "com.google.android.youtube.tv" -> return "YouTube"
            "com.amazon.amazonvideo.livingroom" -> return "Prime Video"
            "com.netflix.ninja" -> return "Netflix"
            "com.disney.disneyplus" -> return "Disney+"
            "com.apple.atve.androidtv.appletv" -> return "Apple TV"
            "com.wbd.stream", "com.hbo.hbonow" -> return "Max"
            "in.startv.hotstar" -> return "JioHotstar"
            "com.crunchyroll.crunchyroid" -> return "Crunchyroll"
            "com.plexapp.android" -> return "Plex"
            "org.xbmc.kodi" -> return "Kodi"
            "org.jellyfin.androidtv" -> return "Jellyfin"
            "com.liskovsoft.smarttubetv.beta", "com.teamsmart.videomanager.tv" -> return "SmartTube"
        }
        return try {
            val pm = c.packageManager
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString()
        } catch (_: Throwable) {
            null
        }
    }

    fun dominant(d: Drawable?): Int {
        if (d == null) return 0xFF2A2F3A.toInt()
        return try {
            val b = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            val cv = Canvas(b)
            d.setBounds(0, 0, 16, 16)
            d.draw(cv)
            var r = 0L
            var g = 0L
            var bl = 0L
            var n = 0L
            val hsv = FloatArray(3)
            for (y in 0..15) for (x in 0..15) {
                val px = b.getPixel(x, y)
                if (Color.alpha(px) < 200) continue
                Color.colorToHSV(px, hsv)
                val w = if (hsv[1] > 0.25f) 3 else 1
                r += Color.red(px) * w
                g += Color.green(px) * w
                bl += Color.blue(px) * w
                n += w.toLong()
            }
            if (n == 0L) return 0xFF2A2F3A.toInt()
            val col = Color.rgb((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
            Color.colorToHSV(col, hsv)
            hsv[2] = min(hsv[2], 0.55f)
            hsv[1] = min(1f, hsv[1] * 1.1f)
            Color.HSVToColor(hsv)
        } catch (_: Throwable) {
            0xFF2A2F3A.toInt()
        }
    }

    fun bannerPath(c: Context, a: App): String? {
        return try {
            val d = a.banner ?: a.icon ?: return null
            val dir = File(c.cacheDir, "app_art")
            if (!dir.exists()) dir.mkdirs()
            val safe = a.pkg?.replace("[^a-zA-Z0-9._-]".toRegex(), "_") ?: "app"
            val out = File(dir, "$safe.png")
            if (out.exists() && out.length() > 0) return out.absolutePath
            val w = if (d.intrinsicWidth > 0) d.intrinsicWidth else 640
            val h = if (d.intrinsicHeight > 0) d.intrinsicHeight else 360
            val scale = min(1f, 1280f / max(w, h))
            val bw = max(1, (w * scale).roundToInt())
            val bh = max(1, (h * scale).roundToInt())
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(if (a.color != 0) a.color else 0xFF1A1C22.toInt())
            d.setBounds(0, 0, bw, bh)
            d.draw(canvas)
            FileOutputStream(out).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 90, fos)
            }
            bmp.recycle()
            out.absolutePath
        } catch (_: Throwable) {
            null
        }
    }

    internal class App {
        var pkg: String? = null
        var component: ComponentName? = null
        var label: String? = null
        var banner: Drawable? = null
        var icon: Drawable? = null
        var category: String? = null
        var color: Int = 0xFF2A2F3A.toInt()
    }
}
