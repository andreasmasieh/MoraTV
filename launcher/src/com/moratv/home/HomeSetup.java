package com.moratv.home;

import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Shared checks and shell commands for making MoraTV the home screen. Both the welcome dialog
 * and Settings use this so their status and actions always agree.
 */
final class HomeSetup {
    static final String GOOGLE_TV_LAUNCHER = "com.google.android.apps.tv.launcherx";
    static final String OLD_TV_LAUNCHER = "com.google.android.tvlauncher";
    static final String TV_RECOMMENDATIONS = "com.google.android.tvrecommendations";

    private HomeSetup() {}

    static boolean isMoraTvHome(Context ctx) {
        // The Google TV launcher has a higher filter priority than MoraTV, so even when the
        // HOME role is held by MoraTV the Home key still opens Google TV while it is enabled.
        if (googleTvLauncherActive(ctx)) return false;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                RoleManager rm = (RoleManager) ctx.getSystemService(Context.ROLE_SERVICE);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo r = ctx.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            return r != null && r.activityInfo != null && ctx.getPackageName().equals(r.activityInfo.packageName);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isHomeButtonEnabled(Context ctx) {
        try {
            if (Settings.Secure.getInt(ctx.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) {
                return false;
            }
            String list = Settings.Secure.getString(ctx.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (TextUtils.isEmpty(list)) return false;
            for (String s : list.split(":")) {
                if (isHomeButtonComponent(ctx, s.trim())) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    static String defaultLauncherCmd(Context ctx) {
        List<String> cmds = new ArrayList<String>();
        addDisableLaunchers(ctx, cmds);
        cmds.add("cmd package set-home-activity " + ctx.getPackageName() + "/.HomeActivity");
        return TextUtils.join("; ", cmds);
    }

    static String makeHomeCmd(Context ctx) {
        List<String> cmds = new ArrayList<String>();
        if (installed(ctx, TV_RECOMMENDATIONS)) {
            cmds.add("pm disable-user --user 0 " + TV_RECOMMENDATIONS);
        }
        addDisableLaunchers(ctx, cmds);
        cmds.add("cmd package set-home-activity " + ctx.getPackageName() + "/.HomeActivity");
        cmds.add(enableHomeButtonCmd(ctx));
        cmds.add("am start -n " + ctx.getPackageName() + "/.HomeActivity");
        return TextUtils.join("; ", cmds);
    }

    static String restoreGoogleTvCmd(Context ctx) {
        List<String> cmds = new ArrayList<String>();
        if (installed(ctx, OLD_TV_LAUNCHER)) cmds.add("pm enable " + OLD_TV_LAUNCHER);
        if (installed(ctx, GOOGLE_TV_LAUNCHER)) cmds.add("pm enable " + GOOGLE_TV_LAUNCHER);
        if (installed(ctx, TV_RECOMMENDATIONS)) cmds.add("pm enable " + TV_RECOMMENDATIONS);
        if (installed(ctx, GOOGLE_TV_LAUNCHER)) {
            cmds.add("cmd package set-home-activity " + GOOGLE_TV_LAUNCHER + "/.home.HomeActivity");
        } else if (installed(ctx, OLD_TV_LAUNCHER)) {
            cmds.add("cmd package set-home-activity " + OLD_TV_LAUNCHER + "/.MainActivity");
        }
        cmds.add(disableHomeButtonCmd(ctx));
        cmds.add("am start -a android.intent.action.MAIN -c android.intent.category.HOME");
        return TextUtils.join("; ", cmds);
    }

    static String enableHomeButtonCmd(Context ctx) {
        String comp = homeButtonComponent(ctx);
        LinkedHashSet<String> services = new LinkedHashSet<String>();
        for (String s : enabledAccessibilityServices(ctx)) {
            if (!isHomeButtonComponent(ctx, s)) services.add(s);
        }
        services.add(comp);
        return "settings put secure enabled_accessibility_services " + TextUtils.join(":", services)
                + "; settings put secure accessibility_enabled 1";
    }

    static String disableHomeButtonCmd(Context ctx) {
        List<String> keep = new ArrayList<String>();
        for (String s : enabledAccessibilityServices(ctx)) {
            if (!isHomeButtonComponent(ctx, s)) keep.add(s);
        }
        if (keep.isEmpty()) {
            return "settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0";
        }
        return "settings put secure enabled_accessibility_services " + TextUtils.join(":", keep);
    }

    private static void addDisableLaunchers(Context ctx, List<String> cmds) {
        if (installed(ctx, OLD_TV_LAUNCHER)) cmds.add("pm disable-user --user 0 " + OLD_TV_LAUNCHER);
        if (installed(ctx, GOOGLE_TV_LAUNCHER)) cmds.add("pm disable-user --user 0 " + GOOGLE_TV_LAUNCHER);
    }

    private static boolean googleTvLauncherActive(Context ctx) {
        return packageEnabled(ctx, GOOGLE_TV_LAUNCHER) || packageEnabled(ctx, OLD_TV_LAUNCHER);
    }

    private static boolean packageEnabled(Context ctx, String pkg) {
        try {
            int st = ctx.getPackageManager().getApplicationEnabledSetting(pkg);
            return st == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    || st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        } catch (Throwable missing) {
            return false;
        }
    }

    private static boolean installed(Context ctx, String pkg) {
        try {
            ctx.getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (Throwable missing) {
            return false;
        }
    }

    private static List<String> enabledAccessibilityServices(Context ctx) {
        List<String> out = new ArrayList<String>();
        try {
            String raw = Settings.Secure.getString(ctx.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (TextUtils.isEmpty(raw)) return out;
            for (String s : raw.split(":")) {
                if (!TextUtils.isEmpty(s.trim())) out.add(s.trim());
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String homeButtonComponent(Context ctx) {
        return new ComponentName(ctx, HomeButtonService.class).flattenToString();
    }

    private static boolean isHomeButtonComponent(Context ctx, String value) {
        ComponentName cn = ComponentName.unflattenFromString(value);
        if (cn == null) return false;
        return ctx.getPackageName().equals(cn.getPackageName())
                && cn.getClassName() != null
                && cn.getClassName().endsWith(".HomeButtonService");
    }
}
