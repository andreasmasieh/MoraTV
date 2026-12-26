package com.moratv.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * In-app update flow: downloads the release APK to the cache and hands it to the
 * system package installer through a PackageInstaller session, so the user does
 * not have to find and tap a DownloadManager notification.
 */
final class Updater {
    private static File pendingApk;

    private Updater() {}

    static void downloadAndInstall(final Activity activity, final String apkUrl, final String ver) {
        if (TextUtils.isEmpty(apkUrl)) {
            Toast.makeText(activity, "APK download link not found in release", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(activity, "Downloading update\u2026", Toast.LENGTH_LONG).show();
        final Context app = activity.getApplicationContext();
        U.IO.execute(() -> {
            try {
                File apk = new File(app.getCacheDir(), "moratv-update.apk");
                if (apk.exists()) apk.delete();
                downloadFile(apkUrl, apk);
                if (!canInstall(app)) {
                    U.MAIN.post(() -> promptAllow(activity, apk));
                    return;
                }
                install(app, apk);
                apk.delete();
                U.MAIN.post(() -> {
                    if (!activity.isFinishing()) {
                        Toast.makeText(activity, "Opening installer\u2026", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Throwable t) {
                U.MAIN.post(() -> showError(activity, t));
            }
        });
    }

    static boolean canInstall(Context ctx) {
        try {
            return Build.VERSION.SDK_INT < 26 || ctx.getPackageManager().canRequestPackageInstalls();
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static void promptAllow(final Activity activity, final File apk) {
        pendingApk = apk;
        if (activity.isFinishing()) return;
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Allow app installs")
                .setMessage("To install the update, open Install unknown apps, allow MoraTV Launcher, then come back.")
                .setPositiveButton("Open settings", (d, w) -> {
                    try {
                        activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName())));
                    } catch (Throwable t) {
                        pendingApk = null;
                        Toast.makeText(activity, "Could not open Install unknown apps settings", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", (d, w) -> {
                    pendingApk = null;
                    if (apk.exists()) apk.delete();
                })
                .show();
    }

    static void resumePending(final Activity activity) {
        if (pendingApk == null || !pendingApk.exists() || !canInstall(activity)) return;
        final File apk = pendingApk;
        pendingApk = null;
        Toast.makeText(activity, "Opening installer\u2026", Toast.LENGTH_SHORT).show();
        final Context app = activity.getApplicationContext();
        U.IO.execute(() -> {
            try {
                install(app, apk);
                apk.delete();
            } catch (Throwable t) {
                U.MAIN.post(() -> showError(activity, t));
            }
        });
    }

    private static void showError(final Activity activity, Throwable t) {
        if (activity.isFinishing()) return;
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Update failed")
                .setMessage("Could not download or open the update: " + t.getMessage())
                .setPositiveButton("OK", null)
                .show();
    }

    private static void downloadFile(String apkUrl, File dest) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(apkUrl).openConnection();
        try {
            con.setConnectTimeout(10000);
            con.setReadTimeout(30000);
            con.setRequestProperty("User-Agent", "MoraTV/2.0 (Android TV)");
            con.setInstanceFollowRedirects(true);
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            InputStream in = con.getInputStream();
            try {
                FileOutputStream out = new FileOutputStream(dest);
                try {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    out.getFD().sync();
                } finally {
                    out.close();
                }
            } finally {
                in.close();
            }
        } finally {
            con.disconnect();
        }
    }

    private static void install(Context ctx, File apk) throws Exception {
        PackageInstaller installer = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setSize(apk.length());
        int sessionId = installer.createSession(params);
        PackageInstaller.Session session = installer.openSession(sessionId);
        boolean committed = false;
        try {
            FileInputStream in = new FileInputStream(apk);
            try {
                OutputStream out = session.openWrite("MoraTV.apk", 0, apk.length());
                try {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    session.fsync(out);
                } finally {
                    out.close();
                }
            } finally {
                in.close();
            }
            Intent result = new Intent(ctx, UpdateInstallReceiver.class)
                    .setAction(UpdateInstallReceiver.ACTION_INSTALL_STATUS);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pending = PendingIntent.getBroadcast(ctx, sessionId, result, flags);
            session.commit(pending.getIntentSender());
            committed = true;
        } finally {
            try { session.close(); } catch (Throwable ignored) {}
            if (!committed) {
                try { installer.abandonSession(sessionId); } catch (Throwable ignored) {}
            }
        }
    }

    /** True when remote is a newer version than current (e.g. 1.0.4-beta > 1.0.3-beta). */
    static boolean isNewerVersion(String remote, String current) {
        if (remote == null || remote.trim().isEmpty()) return false;
        String[] pa = remote.trim().replaceAll("^[vV]", "").split("\\.");
        String[] pb = current == null ? new String[0] : current.trim().replaceAll("^[vV]", "").split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? parsePart(pa[i]) : 0;
            int vb = i < pb.length ? parsePart(pb[i]) : 0;
            if (va != vb) return va > vb;
        }
        return false;
    }

    private static int parsePart(String s) {
        int v = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch < '0' || ch > '9') break;
            v = v * 10 + (ch - '0');
        }
        return v;
    }
}
