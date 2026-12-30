package com.moratv.home

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.TextUtils

/**
 * Shared checks and shell commands for making MoraTV the home screen. Both the welcome dialog
 * and Settings use this so their status and actions always agree.
 */
internal object HomeSetup {
    const val GOOGLE_TV_LAUNCHER: String = "com.google.android.apps.tv.launcherx"
    const val OLD_TV_LAUNCHER: String = "com.google.android.tvlauncher"
    const val TV_RECOMMENDATIONS: String = "com.google.android.tvrecommendations"

    fun isMoraTvHome(ctx: Context): Boolean {
        if (googleTvLauncherActive(ctx)) return false
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                val rm = ctx.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    return true
                }
            } catch (_: Throwable) {
            }
        }
        return try {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val r = ctx.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
            r?.activityInfo != null && ctx.packageName == r.activityInfo.packageName
        } catch (_: Throwable) {
            false
        }
    }

    fun isHomeButtonEnabled(ctx: Context): Boolean {
        try {
            if (Settings.Secure.getInt(ctx.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) {
                return false
            }
            val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            if (TextUtils.isEmpty(list)) return false
            for (s in list.split(":")) {
                if (isHomeButtonComponent(ctx, s.trim())) return true
            }
        } catch (_: Throwable) {
        }
        return false
    }

    fun defaultLauncherCmd(ctx: Context): String {
        val cmds = ArrayList<String>()
        addDisableLaunchers(ctx, cmds)
        cmds.add("cmd package set-home-activity ${ctx.packageName}/.MainActivity")
        return TextUtils.join("; ", cmds)
    }

    fun makeHomeCmd(ctx: Context): String {
        val cmds = ArrayList<String>()
        if (installed(ctx, TV_RECOMMENDATIONS)) {
            cmds.add("pm disable-user --user 0 $TV_RECOMMENDATIONS")
        }
        addDisableLaunchers(ctx, cmds)
        cmds.add("cmd package set-home-activity ${ctx.packageName}/.MainActivity")
        cmds.add(enableHomeButtonCmd(ctx))
        cmds.add("am start -n ${ctx.packageName}/.MainActivity")
        return TextUtils.join("; ", cmds)
    }

    fun restoreGoogleTvCmd(ctx: Context): String {
        val cmds = ArrayList<String>()
        if (installed(ctx, OLD_TV_LAUNCHER)) cmds.add("pm enable $OLD_TV_LAUNCHER")
        if (installed(ctx, GOOGLE_TV_LAUNCHER)) cmds.add("pm enable $GOOGLE_TV_LAUNCHER")
        if (installed(ctx, TV_RECOMMENDATIONS)) cmds.add("pm enable $TV_RECOMMENDATIONS")
        if (installed(ctx, GOOGLE_TV_LAUNCHER)) {
            cmds.add("cmd package set-home-activity $GOOGLE_TV_LAUNCHER/.home.HomeActivity")
        } else if (installed(ctx, OLD_TV_LAUNCHER)) {
            cmds.add("cmd package set-home-activity $OLD_TV_LAUNCHER/.MainActivity")
        }
        cmds.add(disableHomeButtonCmd(ctx))
        cmds.add("am start -a android.intent.action.MAIN -c android.intent.category.HOME")
        return TextUtils.join("; ", cmds)
    }

    fun enableHomeButtonCmd(ctx: Context): String {
        val comp = homeButtonComponent(ctx)
        val services = LinkedHashSet<String>()
        for (s in enabledAccessibilityServices(ctx)) {
            if (!isHomeButtonComponent(ctx, s)) services.add(s)
        }
        services.add(comp)
        return "settings put secure enabled_accessibility_services ${TextUtils.join(":", services)}; settings put secure accessibility_enabled 1"
    }

    fun disableHomeButtonCmd(ctx: Context): String {
        val keep = ArrayList<String>()
        for (s in enabledAccessibilityServices(ctx)) {
            if (!isHomeButtonComponent(ctx, s)) keep.add(s)
        }
        if (keep.isEmpty()) {
            return "settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0"
        }
        return "settings put secure enabled_accessibility_services ${TextUtils.join(":", keep)}"
    }

    private fun addDisableLaunchers(ctx: Context, cmds: MutableList<String>) {
        if (installed(ctx, OLD_TV_LAUNCHER)) cmds.add("pm disable-user --user 0 $OLD_TV_LAUNCHER")
        if (installed(ctx, GOOGLE_TV_LAUNCHER)) cmds.add("pm disable-user --user 0 $GOOGLE_TV_LAUNCHER")
    }

    private fun googleTvLauncherActive(ctx: Context): Boolean =
        packageEnabled(ctx, GOOGLE_TV_LAUNCHER) || packageEnabled(ctx, OLD_TV_LAUNCHER)

    private fun packageEnabled(ctx: Context, pkg: String): Boolean = try {
        val st = ctx.packageManager.getApplicationEnabledSetting(pkg)
        st == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT || st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } catch (_: Throwable) {
        false
    }

    private fun installed(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (_: Throwable) {
        false
    }

    private fun enabledAccessibilityServices(ctx: Context): List<String> {
        val out = ArrayList<String>()
        try {
            val raw = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            if (TextUtils.isEmpty(raw)) return out
            for (s in raw.split(":")) {
                val t = s.trim()
                if (!TextUtils.isEmpty(t)) out.add(t)
            }
        } catch (_: Throwable) {
        }
        return out
    }

    private fun homeButtonComponent(ctx: Context): String =
        ComponentName(ctx, HomeButtonService::class.java).flattenToString()

    private fun isHomeButtonComponent(ctx: Context, value: String?): Boolean {
        if (value == null) return false
        val cn = ComponentName.unflattenFromString(value) ?: return false
        return ctx.packageName == cn.packageName && cn.className.endsWith(".HomeButtonService")
    }
}
