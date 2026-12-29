package com.moratv.home;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import org.json.JSONArray;
import org.json.JSONObject;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Home settings: switch between Scenes and Nuvio Hero Wall, plus the details of each. */
public class SettingsActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout list;
    private FrameLayout root, panel;
    private View dimView;
    private View themeRow, accentRow;
    private String builtTheme;
    private final List<Runnable> refreshers = new ArrayList<>();
    private File pendingUpdateApk;
    private int accent = 0xFFFFB36B;
    private int toggleColor() { return V.accentOn ? accent : 0xFF34C759; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.init(this);
        V.init(this);
        prefs = U.prefs(this);
        accent = V.accent();

        root = new FrameLayout(this);
        dimView = new View(this);
        root.addView(dimView, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        syncBackdrop();

        panel = new FrameLayout(this);
        if (V.isGlass()) {
            V.ensurePanel(panel, 20, 0x1F0F131B, U.alpha(U.mix(V.BG, 0xFFFFFFFF, 0.08f), 0.28f), U.alpha(V.TEXT, 0.16f));
        } else {
            V.ensurePanel(panel, 20, 0x2A0D1119, U.alpha(U.mix(V.BG, 0xFFFFFFFF, 0.1f), 0.95f), V.LINE);
        }
        panel.setElevation(U.f(20));
        root.addView(panel, U.flp(U.s(600), U.MATCH, Gravity.END, 0, 16, 24, 16));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setVerticalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(U.s(40));
        sv.setClipToPadding(false);
        list = U.col(this);
        list.setPadding(U.s(34), U.s(24), U.s(34), U.s(40));
        sv.addView(list, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        panel.addView(sv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        setContentView(root);
        build();
        Glass.begin(this, this, Glass.cachedScene());
    }

    @Override protected void onStart() {
        super.onStart();
        Glass.begin(this, this, Glass.cachedScene());
    }

    @Override protected void onStop() {
        Glass.pause(this);
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        V.loadTheme(this);
        accent = V.accent();
        String theme = prefs.getString("theme", "haze") + "|" + V.uiThemeId(this);
        if (builtTheme != null && !builtTheme.equals(theme)) {
            Glass.begin(this, this, Glass.cachedScene());
            build();
        }
        for (Runnable r : refreshers) r.run();
        resumePendingUpdateInstall();
    }

    private void syncBackdrop() {
        if (dimView == null) return;
        dimView.setBackground(new GradientDrawable(GradientDrawable.Orientation.RIGHT_LEFT,
                V.isFrosted()
                        ? new int[] {0x70000000, 0x28000000, 0x00000000}
                        : new int[] {0xCC000000, 0x8C000000, 0x33000000}));
    }

    private void build() {
        syncBackdrop();
        list.removeAllViews();
        refreshers.clear();
        builtTheme = prefs.getString("theme", "haze") + "|" + V.uiThemeId(this);
        themeRow = null;
        accentRow = null;
        if (V.isGlass()) {
            V.ensurePanel(panel, 20, 0x1F0F131B, U.alpha(U.mix(V.BG, 0xFFFFFFFF, 0.08f), 0.28f), U.alpha(V.TEXT, 0.16f));
        } else {
            V.ensurePanel(panel, 20, 0x2A0D1119, U.alpha(U.mix(V.BG, 0xFFFFFFFF, 0.1f), 0.95f), V.LINE);
        }

        TextView h = V.text(this, "MoraTV", 26, 800, 0xFFFFFFFF);
        list.addView(h);
        TextView sub = U.text(this, "A personalized home for stream enthusiasts", 13, 0x99FFFFFF, U.REG);
        list.addView(sub, U.llp(U.WRAP, U.WRAP, 0, 4, 0, 3));

        section("APPEARANCE & DISPLAY", Icon.PALETTE);
        selection("Theme", this::uiThemeName, () -> cycleUiTheme(-1), () -> cycleUiTheme(1));
        selection("Accent", this::themeName, () -> cycleTheme(-1), () -> cycleTheme(1));
        choice("Screen edge margin", "edge", 64, new int[] {48, 64, 80, 96},
                new String[] {"Small", "Medium", "Large", "Extra large"});
        toggle("Colours from artwork", "The accent glows in the colours of what's on screen", "art_colours", true);
        toggle("Colour accent", "When off, Accent has no effect: selections use the neutral white/ink look", "accent_on", true);
        selection("Home effect", this::homeEffectName, () -> cycleHomeEffect(-1), () -> cycleHomeEffect(1));
        homeRowDropdown();
        toggle("Weather", "Temperature next to the clock (Open-Meteo, no account)", "weather", true);
        toggle("Show greeting", null, U.P_GREET, true);
        action("Your name", () -> prefs.getString(U.P_NAME, ""), this::editName);

        section("ARTWORK & WATCHLIST", Icon.PICTURE);
        choice("Change artwork every", U.P_HERO_SECS, 12,
                new int[] {8, 12, 20, 30, 60}, new String[] {"8 seconds", "12 seconds", "20 seconds", "30 seconds", "1 minute"});
        choice("Trailer delay on artwork", U.P_TRAILER_DELAY, 5,
                new int[] {0, 1, 2, 3, 5}, new String[] {"Off", "1 second", "2 seconds", "3 seconds", "5 seconds"});
        choice("Streaming services player", "open_player", 0,
                new int[] {0, 1}, new String[] {"Nuvio", "Stremio"});
        toggle("Display title in addon poster", "Show title text over addon catalog posters", "addon_poster_title", true);
        buildContinueWatchList();
        action("Show hidden app in homepage", () -> hiddenCount() + " hidden", this::showHiddenAppsDialog);

        section("AMBIENT DISPLAY & SCREENSAVER", Icon.MOON);
        choice("Ambient mode after", U.P_AMBIENT_MIN, 3,
                new int[] {0, 1, 3, 5, 10, 20}, new String[] {"Never", "1 minute", "3 minutes", "5 minutes", "10 minutes", "20 minutes"});
        choice("Ambient artwork cycle", U.P_AMBIENT_CYCLE, 2,
                new int[] {10, 20, 30, 60}, new String[] {"10 seconds", "20 seconds", "30 seconds", "1 minute"});

        section("ADDONS", Icon.APPS);
        buildAddonsSection();

        section("LIVE TV & INTEGRATION", Icon.TV);
        action("Open TV guide", () -> "Channels and listings from your live TV addon", () -> startActivity(new Intent(this, GuideActivity.class)));
        action("Install Live TV in Nuvio", () -> "Adds the addon with the TV Guide link to the Nuvio profile in use", this::installLiveTv);
        action("TMDB API key", () -> {
            String k = Streaming.tmdbKey(this);
            return TextUtils.isEmpty(k) ? "Not set — tap to enter via phone QR" : "Configured (" + (k.length() > 6 ? "…" + k.substring(k.length() - 6) : "••••") + ")";
        }, this::showTmdbKeyDialog);

        section("SYSTEM TWEAKS", Icon.SLIDERS);
        action("Home screen", () -> HomeSetup.isMoraTvHome(this) ? "MoraTV" : "Google TV", () -> {
            if (HomeSetup.isMoraTvHome(this)) {
                confirmRun("Go back to the Google TV home screen?",
                        "Turns Google's home and its recommendations back on and makes it the home screen. "
                                + "MoraTV stays installed: open it from your apps any time to switch back.",
                        HomeSetup.restoreGoogleTvCmd(this));
            } else {
                confirmRun("Make MoraTV your home screen?",
                        "Switches Google's home off (it stays installed) and makes the home button open MoraTV.",
                        HomeSetup.makeHomeCmd(this));
            }
        });
        action("Default launcher", () -> HomeSetup.isMoraTvHome(this) ? "MoraTV (default)" : "Not set to MoraTV", () ->
                confirmRun("Set MoraTV as default launcher?",
                        "Makes MoraTV the default home screen. Uses in-app ADB if needed.",
                        HomeSetup.defaultLauncherCmd(this)));
        action("Home button", () -> HomeSetup.isHomeButtonEnabled(this) ? "On" : "Off", () -> {
            if (HomeSetup.isHomeButtonEnabled(this)) {
                confirmRun("Turn off home button service?",
                        "MoraTV will stop intercepting the remote's Home button.",
                        HomeSetup.disableHomeButtonCmd(this));
            } else {
                confirmRun("Enable home button service?",
                        "Enables MoraTV's home button accessibility service so pressing Home opens MoraTV reliably. Uses in-app ADB if needed.",
                        HomeSetup.enableHomeButtonCmd(this));
            }
        });
        action("Ad & tracker blocking", () -> dnsOn() ? "On \u00b7 NextDNS" : "Off", () -> {
            final boolean on = dnsOn();
            confirmRun(on ? "Turn off ad & tracker blocking?" : "Turn ad & tracker blocking back on?",
                    on ? "The projector goes back to its normal DNS. Ads and trackers will load again."
                       : "Lookups are encrypted and filtered by your NextDNS profile again.",
                    on ? "settings delete global private_dns_mode; settings delete global private_dns_specifier"
                       : "settings put global private_dns_specifier " + NextDnsStats.profile(this) + ".dns.nextdns.io; settings put global private_dns_mode hostname");
        });
        action("Power button", () -> fullOff() ? "Full shutdown \u00b7 logo on every start" : "Quick standby", () -> {
            final boolean full = fullOff();
            confirmRun(full ? "Switch power off to quick standby?" : "Make power off a full shutdown?",
                    full ? "Turning on takes about 2 seconds. The XGIMI logo only plays after a full start (XGIMI does one on every 15th power-off)."
                         : "Every power off uses XGIMI's own shutdown (cover closes). The XGIMI logo plays each time, but starting takes about 30\u201340 seconds.",
                    full ? "settings delete system power_key_definition" : "settings put system power_key_definition 1");
        });
        action("Animation speed", () -> fastAnim() ? "Fast (0.5\u00d7)" : "Normal", () -> {
            final boolean fast = fastAnim();
            confirmRun(fast ? "Back to normal animation speed?" : "Use fast animations?",
                    "Changes how quickly menus and screens animate in every app.",
                    fast ? "settings put global window_animation_scale 1.0; settings put global transition_animation_scale 1.0; settings delete global animator_duration_scale"
                         : "settings put global window_animation_scale 0.5; settings put global transition_animation_scale 0.5; settings put global animator_duration_scale 0.5");
        });
        action("Google TV recommendations", () -> enabled(HomeSetup.TV_RECOMMENDATIONS) ? "On" : "Off", () -> {
            final boolean on = enabled(HomeSetup.TV_RECOMMENDATIONS);
            confirmRun(on ? "Turn off Google TV recommendations?" : "Turn Google TV recommendations back on?",
                    "A background service only Google's home screen uses. Off saves memory.",
                    (on ? "pm disable-user --user 0 " : "pm enable ") + HomeSetup.TV_RECOMMENDATIONS);
        });
        action("Projector settings", () -> "Picture, keystone, 3D, sound", () -> Apps.start(this, new Intent(Settings.ACTION_SETTINGS)));

        section("ABOUT", Icon.INFO);
        action("Check for updates", () -> "GitHub releases", this::checkForUpdates);
        action("About", () -> "Version " + version(), null);
    }


    private AddonServer addonServer;
    private AddonServer tmdbServer;

    private void buildAddonsSection() {
        action("Install addon", () -> {
            java.util.List<Addons.Addon> list = Addons.load(this);
            int catalogCount = 0;
            for (Addons.Addon a : list) if (!a.posterSource) catalogCount++;
            return catalogCount == 0 ? "Scan QR from phone to add manifest URL" : catalogCount + " installed";
        }, () -> showAddonInstallDialog(false));

        action("Install poster source addon", () -> {
            java.util.List<Addons.Addon> list = Addons.load(this);
            int posterCount = 0;
            for (Addons.Addon a : list) if (a.posterSource) posterCount++;
            return posterCount == 0 ? "Optional custom poster source" : posterCount + " installed";
        }, () -> showAddonInstallDialog(true));

        for (final Addons.Addon addon : Addons.load(this)) {
            addonRow(addon);
        }
    }

    private void addonRow(final Addons.Addon addon) {
        final LinearLayout header = rowBase(addon.name, null);
        // Master On/Off switch lives in the header pill itself, right of the title:
        // tap it (or press Left/Right with the header focused) to toggle the whole
        // addon; clicking the rest of the header expands/collapses the categories.
        final Ui.SettingsToggle track = new Ui.SettingsToggle(this, false);
        track.setClickable(true);
        header.addView(track, U.llp(U.s(44), U.s(24), 12, 0, 0, 0));
        final TextView arrow = U.text(this, "▼", 11, 0xB3FFFFFF, U.REG);
        header.addView(arrow, U.llp(U.WRAP, U.WRAP, 8, 0, 0, 0));

        final LinearLayout drop = U.col(this);
        drop.setVisibility(View.GONE);
        drop.setPadding(U.s(18), 0, 0, 0);
        list.addView(drop, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));

        final Runnable[] refreshHeader = new Runnable[1];
        refreshHeader[0] = () -> {
            Addons.Addon fresh = Addons.find(SettingsActivity.this, addon.id);
            boolean on = (fresh != null ? fresh : addon).enabled;
            track.setChecked(on, toggleColor());
            arrow.setText(drop.getVisibility() == View.VISIBLE ? "▲" : "▼");
        };
        final Runnable toggleAddon = () -> {
            Addons.Addon fresh = Addons.find(SettingsActivity.this, addon.id);
            Addons.Addon a = fresh != null ? fresh : addon;
            a.enabled = !a.enabled;
            persistAddon(a);
            updateHomeRowsForAddons();
            refreshHeader[0].run();
        };
        track.setOnClickListener(v -> toggleAddon.run());
        // D-pad Left/Right on the header flips the switch (like the choice rows);
        // OK on the header still expands/collapses the category list.
        header.setOnKeyListener((v, code, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                toggleAddon.run();
                return true;
            }
            return false;
        });

        final Runnable[] refreshDrop = new Runnable[1];
        refreshDrop[0] = new Runnable() {
            @Override public void run() {
                Addons.Addon fresh = Addons.find(SettingsActivity.this, addon.id);
                final Addons.Addon a = fresh != null ? fresh : addon;
                refreshHeader[0].run();
                drop.removeAllViews();

                // one on/off per category: on shows that category's own row on Home
                for (int i = 0; i < a.catalogs.size(); i++) {
                    final int idx = i;
                    final Addons.Catalog cat = a.catalogs.get(i);
                    drop.addView(addonToggleRow(a.catalogTitle(cat), cat.enabled, () -> {
                        cat.enabled = !cat.enabled; persistAddon(a); updateHomeRowsForAddons(); refreshDrop[0].run();
                        drop.post(() -> { if (idx < drop.getChildCount()) drop.getChildAt(idx).requestFocus(); });
                    }), U.llp(U.MATCH, U.WRAP, 0, 0, 0, 6));
                }

                // remove
                drop.addView(simpleDropRow("Remove addon", () -> {
                    new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("Remove addon?")
                            .setMessage(a.name)
                            .setPositiveButton("Remove", (d,w) -> { Addons.remove(SettingsActivity.this, a.id); updateHomeRowsForAddons(); build(); })
                            .setNegativeButton("Cancel", null).show();
                }), U.llp(U.MATCH, U.WRAP, 0, 0, 0, 6));
            }
        };

        header.setOnClickListener(v -> { drop.setVisibility(drop.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); refreshDrop[0].run(); });
        focusStyle(header, arrow);
        refreshers.add(() -> refreshHeader[0].run());
        refreshDrop[0].run();
    }

    /** Dropdown row with an On/Off switch on the right (per-category toggles). */
    private LinearLayout addonToggleRow(String label, boolean on, final Runnable onClick) {
        final LinearLayout row = U.row(this);
        row.setPadding(U.s(16), U.s(12), U.s(16), U.s(12));
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        if (V.isGlass()) V.ensurePanel(row, settingPillRadius(), 0x1F0F131B, 0x08FFFFFF, 0);
        else row.setBackground(U.round(0x08FFFFFF, 12));
        final TextView tv = U.text(this, label, 14, on ? 0xFFFFFFFF : 0x88FFFFFF, U.REG);
        row.addView(tv, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        Ui.SettingsToggle track = new Ui.SettingsToggle(this, false);
        track.setChecked(on, toggleColor());
        row.addView(track, U.llp(U.s(44), U.s(24), 16, 0, 0, 0));
        row.setOnFocusChangeListener((v, has) -> focusSimpleRow(v, has));
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private void focusSimpleRow(View v, boolean has) {
        if (V.isGlass()) {
            Glass.Panel gp = V.ensurePanel(v, settingPillRadius(), 0x1F0F131B, 0x08FFFFFF, 0);
            if (gp != null) {
                gp.setGlassTint(has ? V.accentTint() : V.glassTint());
                gp.setEdgeColor(has ? V.accent() : 0x00000000);
                gp.setLit(has);
            }
        } else {
            v.setBackground(has ? U.round(V.accentTint(), 12) : U.round(0x08FFFFFF, 12));
        }
    }

    private LinearLayout simpleDropRow(String text, final Runnable onClick) {
        final LinearLayout row = U.row(this);
        row.setPadding(U.s(16), U.s(12), U.s(16), U.s(12));
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        if (V.isGlass()) V.ensurePanel(row, settingPillRadius(), 0x1F0F131B, 0x08FFFFFF, 0);
        else row.setBackground(U.round(0x08FFFFFF, 12));
        final TextView tv = U.text(this, text, 14, 0xFFFFFFFF, U.REG);
        row.addView(tv, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        row.setOnFocusChangeListener((v, has) -> focusSimpleRow(v, has));
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private void persistAddon(Addons.Addon addon) {
        java.util.List<Addons.Addon> list = Addons.load(this);
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(addon.id)) { list.set(i, addon); found = true; break; }
        }
        if (!found) list.add(addon);
        Addons.save(this, list);
    }

    /**
     * Expands legacy "addon:<id>" row tokens into that addon's per-category keys and
     * drops category keys whose addon/catalog no longer exists. Order is preserved.
     */
    private java.util.ArrayList<String> migrateRowTokens(java.util.List<String> tokens) {
        java.util.Map<String, java.util.List<String>> byAddon = new java.util.LinkedHashMap<String, java.util.List<String>>();
        java.util.HashSet<String> valid = new java.util.HashSet<String>();
        for (Addons.Addon a : Addons.load(this)) {
            java.util.List<String> keys = a.catalogRowKeys();
            byAddon.put(a.id, keys);
            valid.addAll(keys);
        }
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        for (String t : tokens) {
            if (t == null) continue;
            String tok = t.trim();
            if (TextUtils.isEmpty(tok)) continue;
            if (tok.startsWith("addoncat:")) {
                if (valid.contains(tok) && !out.contains(tok)) out.add(tok);
            } else if (tok.startsWith("addon:")) {
                java.util.List<String> keys = byAddon.get(tok.substring("addon:".length()));
                if (keys != null) for (String k : keys) if (!out.contains(k)) out.add(k);
            } else if (!out.contains(tok)) {
                out.add(tok);
            }
        }
        return out;
    }

    private java.util.List<String> splitTokens(String raw) {
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        if (raw != null) for (String p : raw.split(",")) { String t = p.trim(); if (!TextUtils.isEmpty(t)) out.add(t); }
        return out;
    }

    private void updateHomeRowsForAddons() {
        // ensure every addon category key exists in home_row_order (appended), expand
        // legacy per-addon keys, remove deleted ones, and migrate hidden the same way
        java.util.ArrayList<String> order = migrateRowTokens(splitTokens(prefs.getString("home_row_order", "cw,svc,apps")));
        for (String k : ROW_KEYS) if (!order.contains(k)) order.add(k);
        for (Addons.Addon a : Addons.load(this)) {
            for (String k : a.catalogRowKeys()) if (!order.contains(k)) order.add(k);
        }
        java.util.ArrayList<String> hidden = migrateRowTokens(splitTokens(prefs.getString("home_row_hidden", "")));
        StringBuilder sb = new StringBuilder();
        for (int i=0;i<order.size();i++){ if(i>0) sb.append(","); sb.append(order.get(i)); }
        StringBuilder hb = new StringBuilder();
        for (String k : hidden) { if (!order.contains(k)) continue; if (hb.length() > 0) hb.append(","); hb.append(k); }
        prefs.edit().putString("home_row_order", sb.toString()).putString("home_row_hidden", hb.toString()).apply();
    }

    private View addonDialog;

    private void showAddonInstallDialog() {
        showAddonInstallDialog(false);
    }

    private void showAddonInstallDialog(final boolean posterSource) {
        if (addonDialog != null) return;
        if (addonServer != null) { addonServer.stop(); addonServer = null; }
        addonServer = new AddonServer(getApplicationContext(), posterSource, new AddonServer.Callback() {
            @Override public void onInstalled(Addons.Addon addon) {
                Toast.makeText(SettingsActivity.this, "Installed: " + addon.name, Toast.LENGTH_LONG).show();
                updateHomeRowsForAddons();
                build();
                hideAddonInstallDialog();
            }
            @Override public void onError(String msg) {
                Toast.makeText(SettingsActivity.this, "Install failed: " + msg, Toast.LENGTH_LONG).show();
            }
        });
        final String url = addonServer.start();
        if (url == null) { Toast.makeText(this, "Could not start local install server", Toast.LENGTH_LONG).show(); return; }
        showQrDialog(posterSource ? "Install poster source addon" : "Install addon",
                "Scan the QR with your phone, then paste the addon manifest URL on the page.",
                "Local install URL",
                "Waiting for addon install...",
                url);
    }

    private void showTmdbKeyDialog() {
        if (addonDialog != null) return;
        if (tmdbServer == null) {
            tmdbServer = new AddonServer(getApplicationContext(), new AddonServer.TmdbCallback() {
                @Override public void onSaved(String key) {
                    Toast.makeText(SettingsActivity.this,
                            TextUtils.isEmpty(key) ? "TMDB API key cleared" : "TMDB API key saved",
                            Toast.LENGTH_LONG).show();
                    for (Runnable r : refreshers) r.run();
                    hideAddonInstallDialog();
                }
                @Override public void onError(String msg) {
                    Toast.makeText(SettingsActivity.this, "Failed: " + msg, Toast.LENGTH_LONG).show();
                }
            });
        }
        final String url = tmdbServer.start();
        if (url == null) { Toast.makeText(this, "Could not start local server", Toast.LENGTH_LONG).show(); return; }
        showQrDialog("TMDB API key",
                "Scan the QR with your phone, then paste your TMDB API key on the page.",
                "Local setup URL",
                "Waiting for TMDB API key...",
                url);
    }

    private void showQrDialog(String heading, String description, String urlLabelText, String waitingText, final String url) {
        final FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0x99000000);
        overlay.setClickable(true);
        overlay.setFocusable(true);

        LinearLayout card = U.col(this);
        card.setPadding(U.s(28), U.s(24), U.s(28), U.s(24));
        V.ensurePanel(card, 22, 0x4A131922, U.alpha(U.mix(V.BG, 0xFFFFFFFF, 0.08f), 0.98f), U.alpha(V.TEXT, 0.18f));
        card.setElevation(U.f(18));
        card.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = V.text(this, heading, 22, 800, V.TEXT);
        title.setGravity(Gravity.CENTER);
        card.addView(title);

        TextView info = V.text(this, description, 13, 500, U.alpha(V.TEXT, 0.75f));
        info.setLineSpacing(U.f(2), 1f);
        info.setGravity(Gravity.CENTER);
        card.addView(info, U.llp(U.MATCH, U.WRAP, 0, 10, 0, 0));

        final ImageView qr = V.image(this, android.widget.ImageView.ScaleType.FIT_CENTER);
        qr.setBackground(V.shape(0xFFFFFFFF, 12, 0));
        qr.setPadding(U.s(10), U.s(10), U.s(10), U.s(10));
        LinearLayout.LayoutParams qrll = U.llp(U.s(260), U.s(260), 0, 18, 0, 14);
        qrll.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(qr, qrll);

        TextView urlLabel = V.dim(V.text(this, urlLabelText, 9, 700, V.TEXT), 0.6f);
        urlLabel.setGravity(Gravity.CENTER);
        card.addView(urlLabel, U.llp(U.WRAP, U.WRAP, 0, 0, 0, 0));
        final TextView urlText = V.text(this, url, 13, 500, V.accent());
        urlText.setTextIsSelectable(true);
        urlText.setGravity(Gravity.CENTER);
        card.addView(urlText, U.llp(U.MATCH, U.WRAP, 0, 6, 0, 0));

        final TextView hint = V.dim(V.text(this, waitingText, 12, 400, V.TEXT), 0.7f);
        hint.setGravity(Gravity.CENTER);
        card.addView(hint, U.llp(U.WRAP, U.WRAP, 0, 14, 0, 0));

        TextView close = V.text(this, "Close", 14, 700, V.TEXT);
        close.setPadding(U.s(20), U.s(10), U.s(20), U.s(10));
        close.setBackground(V.shape(V.accentTint(), 12, 0));
        close.setFocusable(true);
        close.setFocusableInTouchMode(true);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> hideAddonInstallDialog());
        close.setOnFocusChangeListener((v, has) -> {
            close.setBackground(V.shape(V.accentTint(), 12, 0));
            close.setTextColor(V.TEXT);
        });
        LinearLayout.LayoutParams closelp = U.llp(U.WRAP, U.WRAP, 0, 18, 0, 0);
        closelp.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(close, closelp);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(U.s(520), U.WRAP, Gravity.CENTER);
        overlay.addView(card, clp);
        overlay.setOnClickListener(v -> hideAddonInstallDialog());
        card.setOnClickListener(v -> { /* consume */ });

        overlay.setElevation(U.f(40));
        root.addView(overlay, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        overlay.bringToFront();
        addonDialog = overlay;
        close.requestFocus();

        final String qrUrl = "https://api.qrserver.com/v1/create-qr-code/?size=320x320&data=" + Uri.encode(url);
        U.IO.execute(() -> {
            try {
                java.net.HttpURLConnection con = (java.net.HttpURLConnection) new java.net.URL(qrUrl).openConnection();
                con.setConnectTimeout(8000); con.setReadTimeout(10000);
                con.connect();
                final android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeStream(con.getInputStream());
                con.disconnect();
                U.MAIN.post(() -> { if (bmp != null) qr.setImageBitmap(bmp); });
            } catch (Throwable ignored) {}
        });
    }

    private void hideAddonInstallDialog() {
        if (addonServer != null) addonServer.stop();
        if (tmdbServer != null) tmdbServer.stop();
        if (addonDialog != null && addonDialog.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) addonDialog.getParent()).removeView(addonDialog);
        }
        addonDialog = null;
    }

    @Override protected void onDestroy() {
        if (addonServer != null) addonServer.stop();
        if (tmdbServer != null) tmdbServer.stop();
        Glass.end(this);
        super.onDestroy();
    }
    private void installLiveTv() {
        if (GuideActivity.src(this).isEmpty()) {
            android.widget.Toast.makeText(this, "Set your live TV addon link first (see the setup guide)", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String m = GuideActivity.src(this) + "/manifest.json";
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(m.replaceFirst("^https", "stremio")));
            i.setPackage(U.NUVIO);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "Nuvio isn't installed", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------------ pieces

    private void section(String title, int iconType) {
        LinearLayout row = U.row(this);
        FrameLayout badge = new FrameLayout(this);
        int bs = U.s(28);
        badge.setBackground(V.shape(U.alpha(accent, 0.18f), 8, 0));
        Icon icon = new Icon(this, iconType);
        icon.setColor(accent);
        int is = U.s(16);
        badge.addView(icon, new FrameLayout.LayoutParams(is, is, Gravity.CENTER));
        row.addView(badge, U.llp(bs, bs, 2, 0, 10, 0));
        TextView t = U.text(this, title, 11.5f, accent, U.MED);
        t.setLetterSpacing(0.2f);
        row.addView(t);
        list.addView(row, U.llp(U.WRAP, U.WRAP, 4, 18, 0, 6));
    }

    private float settingPillRadius() { return V.isGlass() ? 18f : 12f; }

    private LinearLayout rowBase(String title, String subtitle) {
        final LinearLayout row = U.row(this);
        row.setPadding(U.s(18), U.s(13), U.s(18), U.s(13));
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        if (V.isGlass()) V.ensurePanel(row, settingPillRadius(), 0x1F0F131B, 0x0DFFFFFF, 0);
        else row.setBackground(U.round(0x0DFFFFFF, 14));
        LinearLayout texts = U.col(this);
        TextView tt = U.text(this, title, 16, 0xFFFFFFFF, U.MED);
        texts.addView(tt);
        if (!TextUtils.isEmpty(subtitle)) {
            TextView st = U.text(this, subtitle, 12, 0x99FFFFFF, U.REG);
            st.setLineSpacing(U.f(2), 1f);
            texts.addView(st, U.llp(U.WRAP, U.WRAP, 0, 5, 0, 0));
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        list.addView(row, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));
        return row;
    }

    private void applyFocusStyle(View row, TextView value, boolean has) {
        if (V.isGlass()) {
            Glass.Panel gp = V.ensurePanel(row, settingPillRadius(), 0x1F0F131B, 0x0DFFFFFF, 0);
            if (gp != null) {
                gp.setGlassTint(has ? V.accentTint() : V.glassTint());
                gp.setEdgeColor(has ? V.accent() : 0x00000000);
                gp.setLit(has);
            }
        } else {
            row.setBackground(has ? U.round(V.accentTint(), 14) : U.round(0x0DFFFFFF, 14));
        }
        if (value != null) value.setTextColor(has ? 0xFFFFFFFF : 0xB3FFFFFF);
    }

    private void focusStyle(final View row, final TextView value) {
        row.setOnFocusChangeListener((v, has) -> applyFocusStyle(row, value, has));
        applyFocusStyle(row, value, row.hasFocus());
    }

    private void choice(String title, final String key, final int def, final int[] values, final String[] labels) {
        final LinearLayout row = rowBase(title, null);
        final TextView val = U.text(this, "", 14, 0xB3FFFFFF, U.MED);
        row.addView(val);
        final Runnable refresh = () -> {
            int v = prefs.getInt(key, def);
            int idx = indexOf(values, v);
            val.setText((row.hasFocus() ? "‹  " : "") + labels[idx] + (row.hasFocus() ? "  ›" : ""));
        };
        refreshers.add(refresh);
        focusStyle(row, val);
        View.OnFocusChangeListener base = row.getOnFocusChangeListener();
        row.setOnFocusChangeListener((v, has) -> { base.onFocusChange(v, has); refresh.run(); });
        row.setOnKeyListener((v, code, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
            int dir = 0;
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) dir = 1;
            else if (code == KeyEvent.KEYCODE_DPAD_LEFT) dir = -1;
            else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) dir = 1;
            if (dir == 0) return false;
            int idx = indexOf(values, prefs.getInt(key, def));
            int n = (idx + dir + values.length) % values.length;
            prefs.edit().putInt(key, values[n]).apply();
            refresh.run();
            return true;
        });
        refresh.run();
    }

    private void toggle(String title, String subtitle, final String key, final boolean def) {
        final LinearLayout row = rowBase(title, subtitle);
        final Ui.SettingsToggle track = new Ui.SettingsToggle(this, false);
        row.addView(track, U.llp(U.s(44), U.s(24), 16, 0, 0, 0));
        final Runnable refresh = () -> {
            boolean on = prefs.getBoolean(key, def);
            track.setChecked(on, toggleColor());
        };
        refreshers.add(refresh);
        focusStyle(row, null);
        row.setOnClickListener(v -> {
            prefs.edit().putBoolean(key, !prefs.getBoolean(key, def)).apply();
            if ("accent_on".equals(key)) {
                V.loadTheme(this);
                accent = V.accent();
                Glass.refreshTint();
                for (Runnable refresher : refreshers) refresher.run();
                if (row.hasFocus()) {
                    applyFocusStyle(row, null, true);
                }
            } else {
                refresh.run();
            }
        });
        refresh.run();
    }

    private void selection(String title, final Text value, final Runnable previous, final Runnable next) {
        final LinearLayout row = rowBase(title, null);
        if ("Theme".equals(title)) themeRow = row;
        else if ("Accent".equals(title)) accentRow = row;
        final TextView val = U.text(this, "", 13, 0xB3FFFFFF, U.REG);
        val.setMaxWidth(U.s(260));
        val.setGravity(Gravity.END);
        row.addView(val, U.llp(U.WRAP, U.WRAP, 12, 0, 0, 0));
        final Runnable refresh = () -> val.setText((row.hasFocus() ? "‹  " : "") + value.get()
                + (row.hasFocus() ? "  ›" : ""));
        refreshers.add(refresh);
        focusStyle(row, val);
        View.OnFocusChangeListener base = row.getOnFocusChangeListener();
        row.setOnFocusChangeListener((v, has) -> { base.onFocusChange(v, has); refresh.run(); });
        row.setOnKeyListener((v, code, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) previous.run();
            else if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_CENTER
                    || code == KeyEvent.KEYCODE_ENTER) next.run();
            else return false;
            refresh.run();
            return true;
        });
        row.setOnClickListener(v -> { next.run(); refresh.run(); });
        refresh.run();
    }

    /** Four-dot 2x2 grid used as the Home page row dropdown icon. */
    private static final class DotsIcon extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        DotsIcon(Context c) {
            super(c);
            paint.setColor(0xB3FFFFFF);
            paint.setStyle(Paint.Style.FILL);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setDotColor(int color) {
            if (paint.getColor() == color) return;
            paint.setColor(color);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float size = Math.min(w, h);
            if (size <= 0) return;
            float r = size * 0.135f;
            float span = size * 0.47f;
            float start = (size - span) / 2f;
            float ox = (w - size) / 2f, oy = (h - size) / 2f;
            float a = start, b = start + span;
            canvas.drawCircle(ox + a, oy + a, r, paint);
            canvas.drawCircle(ox + b, oy + a, r, paint);
            canvas.drawCircle(ox + a, oy + b, r, paint);
            canvas.drawCircle(ox + b, oy + b, r, paint);
        }
    }

    interface Text { String get(); }

    private boolean dnsOn() {
        return "hostname".equals(Settings.Global.getString(getContentResolver(), "private_dns_mode"));
    }

    private boolean fullOff() {
        return Settings.System.getInt(getContentResolver(), "power_key_definition", 0) == 1;
    }

    private boolean fastAnim() {
        return Settings.Global.getFloat(getContentResolver(), "window_animation_scale", 1f) < 0.9f;
    }

    private boolean enabled(String pkg) {
        try {
            int st = getPackageManager().getApplicationEnabledSetting(pkg);
            return st == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT || st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        } catch (Throwable notInstalled) {
            return false;
        }
    }

    /** Asks first, then runs the shell command on the projector itself (through its network-debugging port). */
    private void confirmRun(String title, String message, final String cmd) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Yes", (d, w) -> {
                    Toast.makeText(this, "Working\u2026", Toast.LENGTH_SHORT).show();
                    U.IO.execute(() -> {
                        final String out = AdbLocal.exec(getApplicationContext(), cmd);
                        U.MAIN.post(() -> {
                            if (out == null) {
                                Toast.makeText(this, "waiting".equals(AdbLocal.state)
                                        ? "Allow the network debugging prompt on screen, then try again"
                                        : "Couldn't reach the projector's debugging port. Turn on network debugging in developer options.",
                                        Toast.LENGTH_LONG).show();
                            } else {
                                Toast.makeText(this, "Done", Toast.LENGTH_SHORT).show();
                            }
                            for (Runnable r : refreshers) r.run();
                        });
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void action(String title, final Text value, final Runnable onClick) {
        final LinearLayout row = rowBase(title, null);
        final TextView val = U.text(this, "", 13, 0xB3FFFFFF, U.REG);
        val.setMaxWidth(U.s(260));
        val.setGravity(Gravity.END);
        row.addView(val, U.llp(U.WRAP, U.WRAP, 12, 0, 0, 0));
        final Runnable refresh = () -> val.setText(value == null ? "" : value.get());
        refreshers.add(refresh);
        focusStyle(row, val);
        if ("Theme".equals(title)) themeRow = row;
        else if ("Accent".equals(title)) accentRow = row;
        if (onClick != null) row.setOnClickListener(v -> { onClick.run(); refresh.run(); });
        refresh.run();
    }

    private void buildModePicker() {
        LinearLayout pair = U.row(this);
        pair.setClipChildren(false);
        list.setClipChildren(false);
        final List<Runnable> paint = new ArrayList<>();
        String[] modes = {U.MODE_SCENES, U.MODE_NUVIO};
        String[] titles = {"Scenes", "Artwork"};
        String[] subs = {"XGIMI Wall videos, starting on Mars Base", "Full-screen artwork of what you're watching"};
        for (int i = 0; i < 2; i++) {
            final String m = modes[i];
            final FrameLayout card = new FrameLayout(this);
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            Ui.rounded(card, 16);
            ImageView art = new ImageView(this);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Bitmap preview = preview(m);
            if (preview != null) art.setImageBitmap(preview);
            else art.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {0xFF151A3A, 0xFF3A1D3F, 0xFF8A4A2A}));
            card.addView(art, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            card.addView(Ui.gradient(this, GradientDrawable.Orientation.BOTTOM_TOP, 0xE6000000, 0x33000000, 0x00000000),
                    new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            LinearLayout txt = U.col(this);
            final TextView inUse = U.text(this, "✓  In use", 10, accent, U.MED);
            inUse.setLetterSpacing(0.18f);
            txt.addView(inUse);
            txt.addView(U.text(this, titles[i], 17, 0xFFFFFFFF, U.MED), U.llp(U.WRAP, U.WRAP, 0, 5, 0, 0));
            TextView s = U.text(this, subs[i], 11, 0xB3FFFFFF, U.REG);
            s.setMaxLines(2);
            txt.addView(s, U.llp(U.WRAP, U.WRAP, 0, 4, 0, 0));
            card.addView(txt, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 14, 0, 14, 12));
            final View ring = new View(this);
            card.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            final Runnable p = () -> {
                boolean sel = m.equals(U.mode(this));
                boolean foc = card.hasFocus();
                inUse.setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(U.f(16));
                g.setColor(0);
                if (foc) g.setStroke(U.s(3), accent);
                else if (sel) g.setStroke(U.s(2.5f), accent);
                else g.setStroke(U.s(1), 0x33FFFFFF);
                ring.setBackground(g);
            };
            paint.add(p);
            card.setOnFocusChangeListener((v, has) -> {
                v.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(150).start();
                for (Runnable r : paint) r.run();
            });
            card.setOnClickListener(v -> {
                prefs.edit().putString(U.P_MODE, m).apply();
                for (Runnable r : paint) r.run();
                Toast.makeText(this, titles[m.equals(U.MODE_SCENES) ? 0 : 1] + " is now your home style", Toast.LENGTH_SHORT).show();
            });
            pair.addView(card, U.llp(0, U.s(150), i == 0 ? 0 : 7, 0, i == 0 ? 7 : 0, 0));
            ((LinearLayout.LayoutParams) card.getLayoutParams()).weight = 1f;
        }
        refreshers.add(() -> { for (Runnable r : paint) r.run(); });
        for (Runnable r : paint) r.run();
        list.addView(pair, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 4));
        pair.getChildAt(U.MODE_NUVIO.equals(U.mode(this)) ? 1 : 0).post(() -> pair.getChildAt(U.MODE_NUVIO.equals(U.mode(this)) ? 1 : 0).requestFocus());
    }

    private Bitmap preview(String m) {
        try {
            if (U.MODE_SCENES.equals(m)) {
                for (Scene s : Scene.scan(this)) {
                    if ("s11".equals(s.id) && s.poster != null) {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inSampleSize = 4;
                        return BitmapFactory.decodeFile(s.poster.getAbsolutePath(), o);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void buildSceneList() {
        final Set<String> off = new HashSet<>(Arrays.asList(prefs.getString(U.P_SCENES_OFF, "").split(",")));
        int i = 0;
        for (final Scene s : Scene.scan(this)) {
            i++;
            final boolean has = s.video != null;
            final LinearLayout row = rowBase(s.name, has ? null : "Not copied to the projector yet");
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.rounded(thumb, 6);
            if (s.poster != null) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 16;
                thumb.setImageBitmap(BitmapFactory.decodeFile(s.poster.getAbsolutePath(), o));
            } else {
                thumb.setBackground(U.round(U.alpha(s.accent, 0.4f), 6));
            }
            row.addView(thumb, 0, U.llp(U.s(64), U.s(36), 0, 0, 14, 0));
            final TextView mark = U.text(this, "", 13, 0xFFFFFFFF, U.MED);
            row.addView(mark);
            final Runnable refresh = () -> {
                Set<String> o = new HashSet<>(Arrays.asList(prefs.getString(U.P_SCENES_OFF, "").split(",")));
                boolean on = has && !o.contains(s.id);
                mark.setText(on ? "On" : "Off");
                mark.setTextColor(on ? s.accent : 0x80FFFFFF);
            };
            refreshers.add(refresh);
            focusStyle(row, null);
            row.setOnClickListener(v -> {
                if (!has) return;
                Set<String> o = new HashSet<>(Arrays.asList(prefs.getString(U.P_SCENES_OFF, "").split(",")));
                o.remove("");
                if (o.contains(s.id)) o.remove(s.id); else o.add(s.id);
                prefs.edit().putString(U.P_SCENES_OFF, TextUtils.join(",", o)).apply();
                refresh.run();
            });
            refresh.run();
        }
    }

    private void buildContinueWatchList() {
        final LinearLayout row = rowBase("Continue watch list", "Choose which streaming apps feed into your continue watching row");
        final Ui.SettingsToggle track = new Ui.SettingsToggle(this, false);
        row.addView(track, U.llp(U.s(44), U.s(24), 16, 0, 0, 0));
        final TextView arrow = U.text(this, "▼", 11, 0xB3FFFFFF, U.REG);
        row.addView(arrow, U.llp(U.WRAP, U.WRAP, 8, 0, 0, 0));

        final LinearLayout container = U.col(this);
        container.setPadding(U.s(12), 0, 0, U.s(6));

        final List<String> subKeys = new ArrayList<>();
        Set<String> added = new HashSet<>();
        try {
            List<Apps.App> all = Apps.load(getApplicationContext());
            for (Apps.App a : all) {
                if (a.pkg == null) continue;
                String lowerPkg = a.pkg.toLowerCase(Locale.ROOT);
                String lowerLabel = a.label != null ? a.label.toLowerCase(Locale.ROOT) : "";
                boolean isExcluded = lowerPkg.contains("browser") || lowerPkg.contains("setting")
                        || lowerLabel.contains("browser") || lowerLabel.contains("setting")
                        || lowerPkg.contains("launcher") || lowerPkg.contains("installer");
                boolean isStreaming = !isExcluded && (Apps.WATCH.equals(a.category)
                        || lowerPkg.matches(".*(nuvio|stremio|netflix|prime|video|tv|ott|hulu|disney|apple|max|hbo|hotstar|crunchyroll|plex|kodi|jellyfin|smarttube|iqiyi|wetv|youtube|fancode|livetv).*"));
                if (isStreaming && !added.contains(a.pkg)) {
                    String subKey = "cw_app_" + a.pkg;
                    subKeys.add(subKey);
                    added.add(a.pkg);
                }
            }
        } catch (Throwable ignored) {}

        for (String k : subKeys) {
            String pkg = k.replace("cw_app_", "");
            String label = Apps.label(getApplicationContext(), pkg);
            if (label == null) label = pkg;
            subToggle(container, label, pkg, k, true, null);
        }

        list.addView(container, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));

        final Runnable refresh = () -> {
            boolean on = prefs.getBoolean(U.P_HERO_FILL, true);
            track.setChecked(on, toggleColor());
            boolean expanded = prefs.getBoolean("cw_expanded", true);
            boolean open = on && expanded;
            container.setVisibility(open ? View.VISIBLE : View.GONE);
            arrow.setText(open ? "▲" : "▼");
        };
        refreshers.add(refresh);
        focusStyle(row, arrow);

        track.setOnClickListener(v -> {
            boolean on = prefs.getBoolean(U.P_HERO_FILL, true);
            boolean newOn = !on;
            SharedPreferences.Editor ed = prefs.edit();
            ed.putBoolean(U.P_HERO_FILL, newOn);
            ed.putBoolean("cw_expanded", newOn);
            if (newOn) {
                for (String k : subKeys) ed.putBoolean(k, true);
            }
            ed.apply();
            for (Runnable r : refreshers) r.run();
        });

        row.setOnKeyListener((v, code, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
            boolean on = prefs.getBoolean(U.P_HERO_FILL, true);
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                boolean newOn = !on;
                SharedPreferences.Editor ed = prefs.edit();
                ed.putBoolean(U.P_HERO_FILL, newOn);
                ed.putBoolean("cw_expanded", newOn);
                if (newOn) {
                    for (String k : subKeys) ed.putBoolean(k, true);
                }
                ed.apply();
                for (Runnable r : refreshers) r.run();
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                if (!on) {
                    SharedPreferences.Editor ed = prefs.edit();
                    ed.putBoolean(U.P_HERO_FILL, true);
                    ed.putBoolean("cw_expanded", true);
                    for (String k : subKeys) ed.putBoolean(k, true);
                    ed.apply();
                } else {
                    boolean expanded = prefs.getBoolean("cw_expanded", true);
                    prefs.edit().putBoolean("cw_expanded", !expanded).apply();
                }
                for (Runnable r : refreshers) r.run();
                return true;
            }
            return false;
        });

        row.setOnClickListener(v -> {
            boolean on = prefs.getBoolean(U.P_HERO_FILL, true);
            if (!on) {
                SharedPreferences.Editor ed = prefs.edit();
                ed.putBoolean(U.P_HERO_FILL, true);
                ed.putBoolean("cw_expanded", true);
                for (String k : subKeys) ed.putBoolean(k, true);
                ed.apply();
                ed.apply();
            } else {
                boolean expanded = prefs.getBoolean("cw_expanded", true);
                prefs.edit().putBoolean("cw_expanded", !expanded).apply();
            }
            for (Runnable r : refreshers) r.run();
        });
        refresh.run();
    }

    private void subToggle(LinearLayout parent, String title, String pkg, final String key, final boolean def, final Runnable checkAllOff) {
        final LinearLayout row = U.row(this);
        row.setPadding(U.s(20), U.s(10), U.s(18), U.s(10));
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setBackground(U.round(0x0AFFFFFF, 12));

        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        try {
            icon.setImageDrawable(getApplicationContext().getPackageManager().getApplicationIcon(pkg));
        } catch (Throwable ignored) {}
        row.addView(icon, U.llp(U.s(22), U.s(22), 0, 0, 10, 0));

        TextView tt = U.text(this, title, 14, 0xFFFFFFFF, U.REG);
        row.addView(tt, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        final Ui.SettingsToggle track = new Ui.SettingsToggle(this, true);
        row.addView(track, U.llp(U.s(38), U.s(20), 12, 0, 0, 0));

        final Runnable refresh = () -> {
            boolean on = prefs.getBoolean(key, def);
            track.setChecked(on, toggleColor());
        };
        refreshers.add(refresh);
        focusStyle(row, null);
        row.setOnClickListener(v -> {
            boolean newState = !prefs.getBoolean(key, def);
            prefs.edit().putBoolean(key, newState).apply();
            refresh.run();
            if (checkAllOff != null) checkAllOff.run();
        });
        refresh.run();
        parent.addView(row, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 5));
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) {
        super.onRequestPermissionsResult(c, p, r);
        for (Runnable x : refreshers) x.run();
    }

    private void editName() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        et.setText(prefs.getString(U.P_NAME, ""));
        et.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Name for the greeting")
                .setView(et)
                .setPositiveButton("Save", (d, w) -> {
                    prefs.edit().putString(U.P_NAME, et.getText().toString().trim()).apply();
                    for (Runnable r : refreshers) r.run();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String homeEffectName() {
        int v = prefs.getInt(U.P_EFFECT, HomeEffect.OFF);
        if (v == HomeEffect.SNOW) return "Snowfall";
        if (v == HomeEffect.RAIN) return "Rain \u00b7 when weather reports rain";
        return "Off";
    }

    private void cycleHomeEffect(int direction) {
        int count = 3;
        int current = prefs.getInt(U.P_EFFECT, HomeEffect.OFF);
        if (current < 0 || current >= count) current = HomeEffect.OFF;
        int next = (current + direction + count) % count;
        prefs.edit().putInt(U.P_EFFECT, next).apply();
        for (Runnable r : refreshers) r.run();
    }

    private static final String[] ROW_KEYS = {"cw", "svc", "apps"};
    private static final String[] ROW_NAMES = {"Continue watching", "Streaming services", "Apps"};

    private String rowLabel(String key) {
        for (int i = 0; i < ROW_KEYS.length; i++) if (ROW_KEYS[i].equals(key)) return ROW_NAMES[i];
        if (key != null && key.startsWith("addoncat:")) {
            String[] parts = key.substring("addoncat:".length()).split("\\|", 3);
            if (parts.length == 3) {
                Addons.Addon a = Addons.find(this, parts[0]);
                if (a != null) {
                    for (Addons.Catalog c : a.catalogs) {
                        if (parts[1].equals(c.type) && parts[2].equals(c.id)) return a.name + " · " + a.catalogTitle(c);
                    }
                    return a.name;
                }
            }
            return "Addon category";
        }
        if (key != null && key.startsWith("addon:")) {
            Addons.Addon a = Addons.find(this, key.substring("addon:".length()));
            return a != null ? a.name : "Addon";
        }
        return key;
    }

    private java.util.List<String> rowOrderList() {
        java.util.ArrayList<String> out = migrateRowTokens(splitTokens(prefs.getString("home_row_order", "cw,svc,apps")));
        for (String k : ROW_KEYS) if (!out.contains(k)) out.add(k);
        for (Addons.Addon a : Addons.load(this)) {
            for (String k : a.catalogRowKeys()) if (!out.contains(k)) out.add(k);
        }
        return out;
    }

    private java.util.Set<String> rowHiddenSet() {
        String hidden = prefs.getString("home_row_hidden", "");
        java.util.HashSet<String> out = new java.util.HashSet<String>();
        for (String p : hidden.split(",")) {
            String t = p.trim();
            if (!TextUtils.isEmpty(t)) out.add(t);
        }
        return out;
    }

    private void saveRows(java.util.List<String> order, java.util.Set<String> hidden) {
        StringBuilder o = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) o.append(",");
            o.append(order.get(i));
        }
        StringBuilder h = new StringBuilder();
        for (String k : order) {
            if (hidden.contains(k)) {
                if (h.length() > 0) h.append(",");
                h.append(k);
            }
        }
        prefs.edit().putString("home_row_order", o.toString()).putString("home_row_hidden", h.toString()).apply();
        for (Runnable r : refreshers) r.run();
    }

    private String rowOrderName() {
        java.util.List<String> order = rowOrderList();
        java.util.Set<String> hidden = rowHiddenSet();
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (String k : order) {
            if (hidden.contains(k)) continue;
            if (shown == 3) { sb.append(" · … +").append(order.size() - hidden.size() - 3).append(" more"); break; }
            if (sb.length() > 0) sb.append(" · ");
            sb.append(rowLabel(k));
            shown++;
        }
        return sb.length() == 0 ? "All hidden" : sb.toString();
    }


    private void homeRowDropdown() {
        final LinearLayout header = rowBase("Home page row", null);
        final TextView val = U.text(this, "", 13, 0xB3FFFFFF, U.REG);
        val.setMaxWidth(U.s(260));
        val.setGravity(Gravity.END);
        header.addView(val, U.llp(U.WRAP, U.WRAP, 12, 0, 0, 0));

        final LinearLayout drop = U.col(this);
        drop.setVisibility(View.GONE);
        drop.setPadding(U.s(18), 0, 0, 0);
        list.addView(drop, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));

        final String[] reordering = new String[] {null};
        final java.util.Set<String> expandedAddons = new java.util.HashSet<String>();
        final Runnable[] refreshDrop = new Runnable[1];
        refreshDrop[0] = new Runnable() {
            @Override public void run() {
                val.setText(rowOrderName() + (drop.getVisibility() == View.VISIBLE ? "  \u25B2" : "  \u25BC"));
                drop.removeAllViews();
                final java.util.List<String> flat = rowOrderList();
                final java.util.Set<String> hidden = rowHiddenSet();
                // Group the flat order: top level is Continue Watching / Streaming
                // Services / Apps plus ONE row per addon; each addon's categories
                // nest under it and can only be reordered within the addon.
                final java.util.List<String> top = new java.util.ArrayList<String>();
                final java.util.Map<String, java.util.List<String>> children =
                        new java.util.LinkedHashMap<String, java.util.List<String>>();
                for (String k : flat) {
                    if (k.startsWith("addoncat:")) {
                        String aid = addonIdOfCategoryKey(k);
                        java.util.List<String> kids = children.get(aid);
                        if (kids == null) {
                            kids = new java.util.ArrayList<String>();
                            children.put(aid, kids);
                            top.add("addon:" + aid);
                        }
                        kids.add(k);
                    } else {
                        top.add(k);
                    }
                }
                final Runnable saveGrouped = () -> {
                    java.util.List<String> out = new java.util.ArrayList<String>();
                    for (String t : top) {
                        java.util.List<String> kids = t.startsWith("addon:")
                                ? children.get(t.substring("addon:".length())) : null;
                        if (kids != null) out.addAll(kids); else out.add(t);
                    }
                    saveRows(out, hidden);
                };
                final Runnable refresh = refreshDrop[0];

                for (int i = 0; i < top.size(); i++) {
                    final int pos = i;
                    final String k = top.get(i);
                    final boolean isAddon = k.startsWith("addon:");
                    final String addonId = isAddon ? k.substring("addon:".length()) : null;
                    final boolean expanded = isAddon && expandedAddons.contains(addonId);
                    final boolean isReorder = k.equals(reordering[0]);
                    final LinearLayout row = U.row(SettingsActivity.this);
                    row.setPadding(U.s(16), U.s(12), U.s(16), U.s(12));
                    row.setFocusable(true);
                    row.setFocusableInTouchMode(true);
                    row.setBackground(U.round(isReorder ? 0x33F2C94C : 0x08FFFFFF, 12));
                    final DotsIcon rowDots = new DotsIcon(SettingsActivity.this);
                    final int rowDotIdle = hidden.contains(k) ? 0x66FFFFFF : 0xB3FFFFFF;
                    rowDots.setDotColor(rowDotIdle);
                    row.addView(rowDots, U.llp(U.s(16), U.s(16), 0, 0, 12, 0));
                    final String label = rowLabel(k) + (isAddon ? (expanded ? "  \u25B2" : "  \u25BC") : "");
                    final TextView tv = U.text(SettingsActivity.this, label, 14, 0xFFFFFFFF, U.REG);
                    row.addView(tv, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
                    final TextView hint = U.text(SettingsActivity.this, isReorder ? "Up/Down to move \u00B7 OK to place" : "Hold to reorder", 11, isReorder ? 0xFFF2C94C : 0x66FFFFFF, U.REG);
                    row.addView(hint);
                    row.setOnFocusChangeListener((v, has) -> {
                        boolean active = k.equals(reordering[0]);
                        v.setBackground(has ? U.ring(active ? 0x44F2C94C : 0x20FFFFFF, active ? 0xFFF2C94C : accent, 2, 12)
                                : U.round(active ? 0x33F2C94C : 0x08FFFFFF, 12));
                        rowDots.setDotColor(has ? (active ? 0xFFF2C94C : 0xFFFFFFFF) : rowDotIdle);
                    });
                    row.setOnClickListener(v -> {
                        if (k.equals(reordering[0])) {
                            reordering[0] = null;
                            saveGrouped.run();
                            refresh.run();
                            return;
                        }
                        if (reordering[0] != null) return; // finish reorder first
                        if (isAddon) {
                            if (expandedAddons.contains(addonId)) expandedAddons.remove(addonId);
                            else expandedAddons.add(addonId);
                            refresh.run();
                            drop.post(() -> focusDropTag(drop, k));
                        } else {
                            if (hidden.contains(k)) hidden.remove(k); else hidden.add(k);
                            saveGrouped.run();
                            refresh.run();
                        }
                    });
                    row.setOnLongClickListener(v -> {
                        if (reordering[0] == null) {
                            reordering[0] = k;
                            refresh.run();
                            drop.post(() -> focusDropTag(drop, k));
                        } else if (k.equals(reordering[0])) {
                            reordering[0] = null;
                            refresh.run();
                        }
                        return true;
                    });
                    row.setOnKeyListener((v, keyCode, event) -> {
                        if (!k.equals(reordering[0])) return false;
                        if (event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
                        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP && pos > 0) {
                            String tmp = top.get(pos - 1); top.set(pos - 1, k); top.set(pos, tmp);
                            saveGrouped.run(); refresh.run();
                            drop.post(() -> focusDropTag(drop, k));
                            return true;
                        } else if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN && pos < top.size() - 1) {
                            String tmp = top.get(pos + 1); top.set(pos + 1, k); top.set(pos, tmp);
                            saveGrouped.run(); refresh.run();
                            drop.post(() -> focusDropTag(drop, k));
                            return true;
                        } else if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
                            reordering[0] = null; refresh.run(); return true;
                        }
                        return false;
                    });
                    row.setTag(k);
                    drop.addView(row, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 6));

                    if (expanded) {
                        final java.util.List<String> kids = children.get(addonId);
                        // Only categories enabled in the addon settings are listed;
                        // disabled ones keep their place in the saved order.
                        final java.util.List<String> shownKids = new java.util.ArrayList<String>();
                        for (String kk : kids) if (isCategoryEnabled(kk)) shownKids.add(kk);
                        for (int j = 0; j < shownKids.size(); j++) {
                            final int cpos = j;
                            final String ck = shownKids.get(j);
                            final boolean cReorder = ck.equals(reordering[0]);
                            final LinearLayout crow = U.row(SettingsActivity.this);
                            crow.setPadding(U.s(36), U.s(12), U.s(16), U.s(12));
                            crow.setFocusable(true);
                            crow.setFocusableInTouchMode(true);
                            crow.setBackground(U.round(cReorder ? 0x33F2C94C : 0x08FFFFFF, 12));
                            final DotsIcon catDots = new DotsIcon(SettingsActivity.this);
                            final int catDotIdle = hidden.contains(ck) ? 0x66FFFFFF : 0xB3FFFFFF;
                            catDots.setDotColor(catDotIdle);
                            crow.addView(catDots, U.llp(U.s(16), U.s(16), 0, 0, 12, 0));
                            final TextView ctv = U.text(SettingsActivity.this, categoryLabel(ck), 14, hidden.contains(ck) ? 0x88FFFFFF : 0xFFFFFFFF, U.REG);
                            crow.addView(ctv, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
                            final TextView chint = U.text(SettingsActivity.this, cReorder ? "Up/Down to move \u00B7 OK to place" : "Hold to reorder", 11, cReorder ? 0xFFF2C94C : 0x66FFFFFF, U.REG);
                            crow.addView(chint);
                            crow.setOnFocusChangeListener((v, has) -> {
                                boolean active = ck.equals(reordering[0]);
                                v.setBackground(has ? U.ring(active ? 0x44F2C94C : 0x20FFFFFF, active ? 0xFFF2C94C : accent, 2, 12)
                                        : U.round(active ? 0x33F2C94C : 0x08FFFFFF, 12));
                                catDots.setDotColor(has ? (active ? 0xFFF2C94C : 0xFFFFFFFF) : catDotIdle);
                            });
                            crow.setOnClickListener(v -> {
                                if (ck.equals(reordering[0])) {
                                    reordering[0] = null;
                                    saveGrouped.run();
                                    refresh.run();
                                    return;
                                }
                                if (reordering[0] != null) return; // finish reorder first
                                if (hidden.contains(ck)) hidden.remove(ck); else hidden.add(ck);
                                saveGrouped.run();
                                refresh.run();
                            });
                            crow.setOnLongClickListener(v -> {
                                if (reordering[0] == null) {
                                    reordering[0] = ck;
                                    refresh.run();
                                    drop.post(() -> focusDropTag(drop, ck));
                                } else if (ck.equals(reordering[0])) {
                                    reordering[0] = null;
                                    refresh.run();
                                }
                                return true;
                            });
                            crow.setOnKeyListener((v, keyCode, event) -> {
                                if (!ck.equals(reordering[0])) return false;
                                if (event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
                                if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP && cpos > 0) {
                                    int ia = kids.indexOf(ck), ib = kids.indexOf(shownKids.get(cpos - 1));
                                    kids.set(ia, shownKids.get(cpos - 1)); kids.set(ib, ck);
                                    saveGrouped.run(); refresh.run();
                                    drop.post(() -> focusDropTag(drop, ck));
                                    return true;
                                } else if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN && cpos < shownKids.size() - 1) {
                                    int ia = kids.indexOf(ck), ib = kids.indexOf(shownKids.get(cpos + 1));
                                    kids.set(ia, shownKids.get(cpos + 1)); kids.set(ib, ck);
                                    saveGrouped.run(); refresh.run();
                                    drop.post(() -> focusDropTag(drop, ck));
                                    return true;
                                } else if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
                                    reordering[0] = null; refresh.run(); return true;
                                }
                                return false;
                            });
                            crow.setTag(ck);
                            drop.addView(crow, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 6));
                        }
                    }
                }
            }
        };

        header.setOnClickListener(v -> {
            reordering[0] = null;
            drop.setVisibility(drop.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            refreshDrop[0].run();
        });
        focusStyle(header, val);
        refreshers.add(() -> val.setText(rowOrderName() + (drop.getVisibility() == View.VISIBLE ? "  \u25B2" : "  \u25BC")));
        refreshDrop[0].run();
    }

    private String addonIdOfCategoryKey(String key) {
        String rest = key.substring("addoncat:".length());
        int bar = rest.indexOf('|');
        return bar >= 0 ? rest.substring(0, bar) : rest;
    }

    /** Category-only title for a child row (no addon prefix), e.g. "Movies". */
    private String categoryLabel(String key) {
        String[] parts = key.substring("addoncat:".length()).split("\\|", 3);
        if (parts.length == 3) {
            Addons.Addon a = Addons.find(this, parts[0]);
            if (a != null) for (Addons.Catalog c : a.catalogs) {
                if (parts[1].equals(c.type) && parts[2].equals(c.id)) return a.catalogTitle(c);
            }
        }
        return rowLabel(key);
    }

    /** Whether this category is switched on in the addon settings (its Home row exists). */
    private boolean isCategoryEnabled(String key) {
        String[] parts = key.substring("addoncat:".length()).split("\\|", 3);
        if (parts.length == 3) {
            Addons.Addon a = Addons.find(this, parts[0]);
            if (a != null) for (Addons.Catalog c : a.catalogs) {
                if (parts[1].equals(c.type) && parts[2].equals(c.id)) return c.enabled;
            }
        }
        return true;
    }

    private void focusDropTag(LinearLayout drop, String tag) {
        for (int j = 0; j < drop.getChildCount(); j++) {
            View child = drop.getChildAt(j);
            if (child.getTag() != null && child.getTag().equals(tag)) { child.requestFocus(); break; }
        }
    }

    private void pickRowOrder() {
        final java.util.List<String> order = rowOrderList();
        final java.util.Set<String> hidden = rowHiddenSet();
        final java.util.ArrayList<String> items = new java.util.ArrayList<String>();
        for (String k : order) items.add(rowDisplay(k, hidden.contains(k)));

        final android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, items);
        android.widget.ListView lv = new android.widget.ListView(this);
        final AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Home page row")
                .setView(lv)
                .setPositiveButton("Done", (d, w) -> { saveRows(order, hidden); Toast.makeText(this, "Home rows updated", Toast.LENGTH_SHORT).show(); })
                .setNegativeButton("Cancel", null)
                .create();

        lv.setAdapter(adapter);
        lv.setOnItemClickListener((parent, view, position, id) -> {
            String k = order.get(position);
            if (hidden.contains(k)) hidden.remove(k); else hidden.add(k);
            items.set(position, rowDisplay(k, hidden.contains(k)));
            adapter.notifyDataSetChanged();
            saveRows(order, hidden);
        });
        lv.setOnItemLongClickListener((parent, view, position, id) -> {
            final String k = order.get(position);
            CharSequence[] actions = position == 0
                    ? new CharSequence[] {"Move down", (hidden.contains(k) ? "Show" : "Hide")}
                    : position == order.size() - 1
                        ? new CharSequence[] {"Move up", (hidden.contains(k) ? "Show" : "Hide")}
                        : new CharSequence[] {"Move up", "Move down", (hidden.contains(k) ? "Show" : "Hide")};
            new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(rowLabel(k))
                    .setItems(actions, (d2, which) -> {
                        String a = String.valueOf(actions[which]);
                        if ("Move up".equals(a) && position > 0) {
                            String tmp = order.get(position - 1);
                            order.set(position - 1, k);
                            order.set(position, tmp);
                        } else if ("Move down".equals(a) && position < order.size() - 1) {
                            String tmp = order.get(position + 1);
                            order.set(position + 1, k);
                            order.set(position, tmp);
                        } else if ("Hide".equals(a)) {
                            hidden.add(k);
                        } else if ("Show".equals(a)) {
                            hidden.remove(k);
                        }
                        items.clear();
                        for (String kk : order) items.add(rowDisplay(kk, hidden.contains(kk)));
                        adapter.notifyDataSetChanged();
                        saveRows(order, hidden);
                    })
                    .show();
            return true;
        });
        dlg.show();
    }

    private String rowDisplay(String key, boolean hidden) {
        return "⁘  " + rowLabel(key);
    }

    private String themeName() {
        String id = prefs.getString("theme", "haze");
        for (String[] t : V.ACCENTS) if (t[0].equals(id)) return t[1];
        return "Haze";
    }

    private String uiThemeName() {
        String id = V.uiThemeId(this);
        for (String[] t : V.UI_THEMES) if (t[0].equals(id)) return t[1];
        return "Classic";
    }

    private void cycleTheme(int direction) {
        String id = prefs.getString("theme", "haze");
        int i = 0;
        for (int k = 0; k < V.ACCENTS.length; k++) if (V.ACCENTS[k][0].equals(id)) i = k;
        int next = (i + direction + V.ACCENTS.length) % V.ACCENTS.length;
        prefs.edit().putString("theme", V.ACCENTS[next][0]).apply();
        V.loadTheme(this);
        accent = V.accent();
        Glass.begin(this, this, Glass.cachedScene());
        build();
        if (accentRow != null) accentRow.post(accentRow::requestFocus);
    }

    private void cycleUiTheme(int direction) {
        String id = V.uiThemeId(this);
        int i = 0;
        for (int k = 0; k < V.UI_THEMES.length; k++) if (V.UI_THEMES[k][0].equals(id)) i = k;
        int next = (i + direction + V.UI_THEMES.length) % V.UI_THEMES.length;
        prefs.edit().putString(V.P_UI_THEME, V.UI_THEMES[next][0]).apply();
        V.loadTheme(this);
        accent = V.accent();
        Glass.begin(this, this, Glass.cachedScene());
        build();
        if (themeRow != null) themeRow.post(themeRow::requestFocus);
    }

    private int hiddenCount() {
        int n = 0;
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            String k = e.getKey();
            if (k.startsWith("hide_") || k.startsWith("home_hide_")) n++;
        }
        return n;
    }

    private void showHiddenAppsDialog() {
        Map<String, ?> allPrefs = prefs.getAll();
        boolean hasHidden = false;
        for (String k : allPrefs.keySet()) {
            if (k.startsWith("hide_") || k.startsWith("home_hide_")) {
                hasHidden = true;
                break;
            }
        }

        if (!hasHidden) {
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Hidden app in homepage")
                    .setMessage("No apps are currently hidden.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }

        final LinearLayout container = U.col(this);
        container.setPadding(U.s(20), U.s(16), U.s(20), U.s(16));
        ScrollView sv = new ScrollView(this);
        sv.addView(container, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));

        final AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Hidden app in homepage")
                .setView(sv)
                .setNegativeButton("Close", null)
                .create();

        final Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] = () -> {
            container.removeAllViews();
            List<String> currentHidden = new ArrayList<>();
            for (String k : prefs.getAll().keySet()) {
                if (k.startsWith("hide_")) {
                    String p = k.substring(5);
                    if (!currentHidden.contains(p)) currentHidden.add(p);
                } else if (k.startsWith("home_hide_")) {
                    String p = k.substring(10);
                    if (!currentHidden.contains(p)) currentHidden.add(p);
                }
            }

            if (currentHidden.isEmpty()) {
                dialog.dismiss();
                Toast.makeText(this, "No more hidden apps", Toast.LENGTH_SHORT).show();
                for (Runnable r : refreshers) r.run();
                return;
            }

            for (final String pkg : currentHidden) {
                final LinearLayout row = U.row(this);
                row.setPadding(U.s(16), U.s(10), U.s(16), U.s(10));
                row.setFocusable(true);
                row.setFocusableInTouchMode(true);
                row.setBackground(U.round(0x11FFFFFF, 12));

                ImageView icon = new ImageView(this);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                try {
                    icon.setImageDrawable(getApplicationContext().getPackageManager().getApplicationIcon(pkg));
                } catch (Throwable ignored) {}
                row.addView(icon, U.llp(U.s(28), U.s(28), 0, 0, 12, 0));

                String l = Apps.label(getApplicationContext(), pkg);
                if (l == null) l = pkg;
                final String label = l;
                TextView tt = U.text(this, label, 15, 0xFFFFFFFF, U.REG);
                row.addView(tt, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

                TextView btnClose = U.text(this, "✕  Show", 13, accent, U.MED);
                btnClose.setPadding(U.s(12), U.s(6), U.s(12), U.s(6));
                row.addView(btnClose);

                View.OnClickListener unhideAction = v -> {
                    SharedPreferences.Editor ed = prefs.edit();
                    ed.remove("hide_" + pkg);
                    ed.remove("home_hide_" + pkg);
                    ed.apply();
                    Toast.makeText(this, label + " shown on homepage", Toast.LENGTH_SHORT).show();
                    refreshRef[0].run();
                    for (Runnable r : refreshers) r.run();
                };

                row.setOnClickListener(unhideAction);
                btnClose.setOnClickListener(unhideAction);

                focusStyle(row, null);
                container.addView(row, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));
            }
        };

        refreshRef[0].run();
        dialog.show();
    }

    private void openStockHome() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(new ComponentName("com.google.android.tvlauncher", "com.google.android.tvlauncher.MainActivity"));
        if (!Apps.start(this, i)) Toast.makeText(this, "Google TV home isn't available", Toast.LENGTH_SHORT).show();
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "1.0";
        }
    }

    private void checkForUpdates() {
        Toast.makeText(this, "Checking for updates\u2026", Toast.LENGTH_SHORT).show();
        U.IO.execute(() -> {
            try {
                String json = Http.get("https://api.github.com/repos/andreasmasieh/MoraTV/releases?per_page=5");
                org.json.JSONArray releases = new org.json.JSONArray(json);
                if (releases.length() == 0) throw new Exception("No releases found");
                org.json.JSONObject obj = releases.getJSONObject(0);
                String tagName = obj.optString("tag_name", "").replaceAll("^v", "");
                String body = obj.optString("body", "New version available.");
                org.json.JSONArray assets = obj.optJSONArray("assets");
                String apkUrl = null;
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        org.json.JSONObject asset = assets.getJSONObject(i);
                        String name = asset.optString("name", "");
                        if (name.endsWith(".apk")) {
                            apkUrl = asset.optString("browser_download_url", "");
                            break;
                        }
                    }
                }
                final String remoteVersion = tagName;
                final String downloadUrl = apkUrl;
                final String releaseNotes = body;

                U.MAIN.post(() -> {
                    if (TextUtils.isEmpty(remoteVersion)) {
                        Toast.makeText(this, "Could not determine latest version", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String current = version();
                    if (remoteVersion.equals(current)) {
                        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                .setTitle("You're up to date")
                                .setMessage("MoraTV version " + current + " is the latest version.")
                                .setPositiveButton("OK", null)
                                .show();
                    } else {
                        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                .setTitle("Update available: v" + remoteVersion)
                                .setMessage(releaseNotes)
                                .setPositiveButton("Download & install", (d, w) -> downloadAndInstallUpdate(downloadUrl, remoteVersion))
                                .setNegativeButton("Later", null)
                                .show();
                    }
                });
            } catch (Throwable t) {
                U.MAIN.post(() -> {
                    new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("Check for updates")
                            .setMessage("Could not reach GitHub releases repository yet (app not yet published or offline).\nCurrent version: v" + version())
                            .setPositiveButton("OK", null)
                            .show();
                });
            }
        });
    }

    private void downloadAndInstallUpdate(final String apkUrl, final String ver) {
        if (TextUtils.isEmpty(apkUrl)) {
            Toast.makeText(this, "APK download link not found in release", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "Downloading update\u2026", Toast.LENGTH_LONG).show();
        final Context app = getApplicationContext();
        U.IO.execute(() -> {
            try {
                File apk = new File(app.getCacheDir(), "moratv-update.apk");
                if (apk.exists()) apk.delete();
                downloadUpdateFile(apkUrl, apk);
                if (!canInstallUpdates()) {
                    U.MAIN.post(() -> promptAllowUpdateInstall(apk));
                    return;
                }
                installUpdateApk(app, apk);
                apk.delete();
                U.MAIN.post(() -> Toast.makeText(SettingsActivity.this,
                        "Opening installer\u2026", Toast.LENGTH_SHORT).show());
            } catch (Throwable t) {
                U.MAIN.post(() -> showUpdateError(t));
            }
        });
    }

    private boolean canInstallUpdates() {
        try {
            return Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void promptAllowUpdateInstall(final File apk) {
        pendingUpdateApk = apk;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Allow app installs")
                .setMessage("To install the update, open Install unknown apps, allow MoraTV Launcher, then come back here.")
                .setPositiveButton("Open settings", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Throwable t) {
                        pendingUpdateApk = null;
                        Toast.makeText(this, "Could not open Install unknown apps settings", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", (d, w) -> {
                    pendingUpdateApk = null;
                    if (apk.exists()) apk.delete();
                })
                .show();
    }

    private void resumePendingUpdateInstall() {
        if (pendingUpdateApk == null || !pendingUpdateApk.exists() || !canInstallUpdates()) return;
        final File apk = pendingUpdateApk;
        pendingUpdateApk = null;
        Toast.makeText(this, "Opening installer\u2026", Toast.LENGTH_SHORT).show();
        final Context app = getApplicationContext();
        U.IO.execute(() -> {
            try {
                installUpdateApk(app, apk);
                apk.delete();
            } catch (Throwable t) {
                U.MAIN.post(() -> showUpdateError(t));
            }
        });
    }

    private void showUpdateError(Throwable t) {
        if (isFinishing()) return;
        new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Update failed")
                .setMessage("Could not download or open the update: " + t.getMessage())
                .setPositiveButton("OK", null)
                .show();
    }

    private static void downloadUpdateFile(String apkUrl, File dest) throws Exception {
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

    private static void installUpdateApk(Context ctx, File apk) throws Exception {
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

    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return 0;
    }
}
