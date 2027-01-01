package com.moratv.home

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import kotlin.math.max

/**
 * What is using the projector's memory, from "dumpsys meminfo" (needs the DUMP permission,
 * granted once over adb). Processes of one app are added together. Cached for 20 s.
 */
internal object MemStats {
    private var cache: Stats? = null
    private var cacheAt: Long = 0
    var viaAdb: Boolean = false

    fun cached(): Stats? = cache

    @Synchronized
    fun load(c: Context, force: Boolean): Stats {
        val cur = cache
        if (!force && cur != null && System.currentTimeMillis() - cacheAt < 20000) return cur
        val s = Stats()
        val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        s.totalKb = mi.totalMem / 1024
        s.availKb = mi.availMem / 1024
        val by = LinkedHashMap<String, Long>()
        var text: String? = null
        try {
            val p = Runtime.getRuntime().exec(arrayOf("dumpsys", "meminfo"))
            val r = BufferedReader(InputStreamReader(p.inputStream))
            val sb = StringBuilder()
            var line: String?
            while (r.readLine().also { line = it } != null) sb.append(line).append('\n')
            p.destroy()
            text = sb.toString()
        } catch (_: Throwable) {
        }
        parse(text, by)
        if (by.isEmpty()) {
            viaAdb = true
            parse(AdbLocal.exec(c, "dumpsys meminfo"), by)
        } else {
            viaAdb = false
        }
        if (by.isEmpty()) s.noPermission = true
        val pm = c.packageManager
        for ((pkg, kb) in by) {
            val a = App()
            a.pkg = pkg
            a.kb = kb
            a.self = pkg == c.packageName
            a.label = pkg
            try {
                val ai = pm.getApplicationInfo(pkg, 0)
                a.label = pm.getApplicationLabel(ai).toString()
                a.system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    pm.getLaunchIntentForPackage(pkg) == null &&
                    pm.getLeanbackLaunchIntentForPackage(pkg) == null
            } catch (_: Throwable) {
                a.system = true // system_server, surfaceflinger and other native processes
                if ("system" == pkg) a.label = "Android system"
            }
            s.apps.add(a)
        }
        s.apps.sortByDescending { it.kb }
        cache = s
        cacheAt = System.currentTimeMillis()
        return s
    }

    /** Closes background processes of apps you aren't using (never the home screen or Android itself). */
    fun freeUp(c: Context): Long {
        val before = load(c, true)
        val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        for (a in before.apps) {
            val pkg = a.pkg ?: continue
            if (a.self || pkg.indexOf('.') < 0) continue
            if (pkg.startsWith("com.android.systemui") || pkg == "android") continue
            try {
                am.killBackgroundProcesses(pkg)
            } catch (_: Throwable) {
            }
        }
        if (viaAdb) {
            val cmd = StringBuilder()
            for (a in before.apps) {
                val pkg = a.pkg ?: continue
                if (a.self || a.system || pkg.indexOf('.') < 0) continue
                if (cmd.isNotEmpty()) cmd.append(';')
                cmd.append("am kill ").append(pkg)
            }
            if (cmd.isNotEmpty()) AdbLocal.exec(c, cmd.toString())
        }
        try {
            Thread.sleep(1200)
        } catch (_: InterruptedException) {
        }
        val after = load(c, true)
        return max(0L, after.availKb - before.availKb)
    }

    private fun parse(text: String?, by: MutableMap<String, Long>) {
        if (text == null) return
        var inside = false
        for (line in text.split("\n")) {
            if (line.startsWith("Total PSS by process")) {
                inside = true
                continue
            }
            if (!inside) continue
            val t = line.trim()
            if (t.isEmpty()) break
            val colon = t.indexOf("K: ")
            if (colon < 0) continue
            val kb = try {
                t.substring(0, colon).replace(",", "").trim().toLong()
            } catch (_: Throwable) {
                continue
            }
            var name = t.substring(colon + 3)
            val sp = name.indexOf(" (pid")
            if (sp > 0) name = name.substring(0, sp)
            val sub = name.indexOf(':')
            if (sub > 0) name = name.substring(0, sub)
            by[name] = (by[name] ?: 0L) + kb
        }
    }

    fun mb(kb: Long): String {
        if (kb >= 1024 * 1024) return String.format(Locale.US, "%.1f GB", kb / 1048576f)
        return "${kb / 1024} MB"
    }

    internal class App {
        var pkg: String? = null
        var label: String? = null
        var kb: Long = 0
        var system: Boolean = false
        var self: Boolean = false
    }

    internal class Stats {
        var totalKb: Long = 0
        var availKb: Long = 0
        val apps: MutableList<App> = ArrayList()
        var noPermission: Boolean = false
    }
}
