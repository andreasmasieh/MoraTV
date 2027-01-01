package com.moratv.home

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

/**
 * In-app update flow: downloads the release APK to the cache and hands it to the
 * system package installer through a PackageInstaller session, so the user does
 * not have to find and tap a DownloadManager notification.
 */
internal object Updater {
    private var pendingApk: File? = null

    fun downloadAndInstall(activity: Activity, apkUrl: String?, ver: String?) {
        if (TextUtils.isEmpty(apkUrl)) {
            Toast.makeText(activity, "APK download link not found in release", Toast.LENGTH_LONG).show()
            return
        }
        val url = apkUrl!!
        Toast.makeText(activity, "Downloading update\u2026", Toast.LENGTH_LONG).show()
        val app = activity.applicationContext
        U.IO.execute {
            try {
                val apk = File(app.cacheDir, "moratv-update.apk")
                if (apk.exists()) apk.delete()
                downloadFile(url, apk)
                if (!canInstall(app)) {
                    U.MAIN.post { promptAllow(activity, apk) }
                    return@execute
                }
                install(app, apk)
                apk.delete()
                U.MAIN.post {
                    if (!activity.isFinishing) {
                        Toast.makeText(activity, "Opening installer\u2026", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (t: Throwable) {
                U.MAIN.post { showError(activity, t) }
            }
        }
    }

    fun canInstall(ctx: Context): Boolean = try {
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()
    } catch (_: Throwable) {
        true
    }

    fun isEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        val product = Build.PRODUCT.lowercase()
        return fingerprint.contains("generic") || fingerprint.contains("emulator") ||
            model.contains("emulator") || model.contains("android sdk built for") ||
            hardware == "goldfish" || hardware == "ranchu" ||
            product.contains("emulator") || product.startsWith("sdk_")
    }

    private fun promptAllow(activity: Activity, apk: File) {
        pendingApk = apk
        if (activity.isFinishing) return
        AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Allow app installs")
            .setMessage("To install the update, open Install unknown apps, allow MoraTV Launcher, then come back.")
            .setPositiveButton("Open settings") { _, _ ->
                try {
                    activity.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${activity.packageName}")
                        )
                    )
                } catch (_: Throwable) {
                    pendingApk = null
                    Toast.makeText(
                        activity,
                        "Could not open Install unknown apps settings",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .setNegativeButton("Cancel") { _, _ ->
                pendingApk = null
                if (apk.exists()) apk.delete()
            }
            .show()
    }

    fun resumePending(activity: Activity) {
        val apk = pendingApk ?: return
        if (!apk.exists() || !canInstall(activity)) return
        pendingApk = null
        Toast.makeText(activity, "Opening installer\u2026", Toast.LENGTH_SHORT).show()
        val app = activity.applicationContext
        U.IO.execute {
            try {
                install(app, apk)
                apk.delete()
            } catch (t: Throwable) {
                U.MAIN.post { showError(activity, t) }
            }
        }
    }

    private fun showError(activity: Activity, t: Throwable) {
        if (activity.isFinishing) return
        AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Update failed")
            .setMessage("Could not download or open the update: ${t.message}")
            .setPositiveButton("OK", null)
            .show()
    }

    @Throws(Exception::class)
    private fun downloadFile(apkUrl: String, dest: File) {
        val con = URL(apkUrl).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 10000
            con.readTimeout = 30000
            con.setRequestProperty("User-Agent", "MoraTV/2.0 (Android TV)")
            con.instanceFollowRedirects = true
            if (con.responseCode != 200) throw Exception("HTTP ${con.responseCode}")
            con.inputStream.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(8192)
                    var n: Int
                    while (input.read(buf).also { n = it } > 0) out.write(buf, 0, n)
                    out.fd.sync()
                }
            }
        } finally {
            con.disconnect()
        }
    }

    @Throws(Exception::class)
    private fun install(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setSize(apk.length())
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        var committed = false
        try {
            FileInputStream(apk).use { input ->
                session.openWrite("MoraTV.apk", 0, apk.length()).use { out ->
                    val buf = ByteArray(8192)
                    var n: Int
                    while (input.read(buf).also { n = it } > 0) out.write(buf, 0, n)
                    session.fsync(out)
                }
            }
            val result = Intent(ctx, UpdateInstallReceiver::class.java)
                .setAction(UpdateInstallReceiver.ACTION_INSTALL_STATUS)
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= 31) flags = flags or PendingIntent.FLAG_MUTABLE
            val pending = PendingIntent.getBroadcast(ctx, sessionId, result, flags)
            session.commit(pending.intentSender)
            committed = true
        } finally {
            try {
                session.close()
            } catch (_: Throwable) {
            }
            if (!committed) {
                try {
                    installer.abandonSession(sessionId)
                } catch (_: Throwable) {
                }
            }
        }
    }

    /** True when remote is a newer version than current (e.g. 1.0.4-beta > 1.0.3-beta). */
    fun isNewerVersion(remote: String?, current: String?): Boolean {
        if (remote.isNullOrBlank()) return false
        val pa = remote.trim().replaceFirst("^[vV]".toRegex(), "").split(".")
        val pb = if (current == null) emptyList()
        else current.trim().replaceFirst("^[vV]".toRegex(), "").split(".")
        val n = max(pa.size, pb.size)
        for (i in 0 until n) {
            val va = if (i < pa.size) parsePart(pa[i]) else 0
            val vb = if (i < pb.size) parsePart(pb[i]) else 0
            if (va != vb) return va > vb
        }
        return false
    }

    private fun parsePart(s: String): Int {
        var v = 0
        for (ch in s) {
            if (ch < '0' || ch > '9') break
            v = v * 10 + (ch - '0')
        }
        return v
    }
}
