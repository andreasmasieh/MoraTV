package com.moratv.home;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import org.json.JSONArray;
import org.json.JSONObject;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * MoraTV, Veil-style: artwork (or a living XGIMI scene) fills the wall, a calm hero tells you
 * what's next, and three fixed rows hold Continue Watching, streaming services and apps.
 */
public class HomeActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static float EDGE = 64;
    /** Backdrops sit under a dark shade and drift slowly: 1280 px wide looks the same and uses half the memory of 1920. */
    static final int WALL_W = 1280;

    private SharedPreferences prefs;
    private FrameLayout root, ui;
    private String mode;
    private ScenePlayer player;
    private HeroWall wall;
    private FrameLayout trailerHost;
    private WebView trailerView;
    private Runnable pendingTrailer;
    private Runnable trailerFadeIn;
    private int trailerToken;
    private String trailerPlayingKey;
    private Shade shade;
    private HomeEffect effect;

    // top bar
    private TextView clock, weatherText, privacyText, memText;
    private FrameLayout memBar;
    private View memFill;
    private final Runnable memTick = new Runnable() {
        @Override public void run() {
            updateMemory();
            if (started) U.MAIN.postDelayed(this, 15000);
        }
    };
    private Icon weatherIcon, wifiIcon, privacyIcon;

    // hero
    private LinearLayout hero;
    private TextView heroLabel, heroTitle, heroLine, heroRemaining;
    private LinearLayout ambientCaption;
    private TextView ambientTitle, ambientLine;
    private ImageView ambientLogo;
    private ImageView heroLogo;
    private LinearLayout heroProgRow;
    private View heroProgFill;
    private Object heroKey;
    private int heroToken;

    // rows
    private LinearLayout cwBlock, svcBlock, appsBlock, colLayout, cwRow, svcRow, appsRow, rowContent, updatePill;
    private boolean updateChecking;
    private final java.util.Map<String, LinearLayout> addonBlocks = new java.util.LinkedHashMap<String, LinearLayout>();
    private final java.util.Map<String, List<ContinueWatchlist.Item>> addonItems = new java.util.LinkedHashMap<String, List<ContinueWatchlist.Item>>();
    private static final class PendingAddon {
        final Addons.Addon addon; final Addons.Catalog cat; final LinearLayout row;
        boolean loading; boolean loaded;
        PendingAddon(Addons.Addon a, Addons.Catalog c, LinearLayout r) { addon = a; cat = c; row = r; }
    }
    private final java.util.List<PendingAddon> pendingAddons = new java.util.ArrayList<PendingAddon>();
    private boolean manifestInstalled;
    private ScrollView rowScroll;
    private FrameLayout rowViewport;
    private TextView svcExtra, appsExtra;
    private String reorderKind, reorderKey;
    private boolean reorderCenterDown;
    private TextView cwCount, cwTonight;
    private int defaultFocusId = View.NO_ID;
    private boolean firstFocusDone;

    // data
    private List<Apps.App> apps = new ArrayList<>();
    private ContinueWatchlist.Result nuvio;
    private long nuvioAt;
    private final List<ContinueWatchlist.Item> cwItems = new ArrayList<>();

    // state
    private boolean ambient, started, coldStart = true, swallowUp, receiversOn;
    private long lastInput = System.currentTimeMillis();
    private ConnectivityManager.NetworkCallback netCb;
    private View gifHost;
    private AnimatedImageDrawable gifPlaying;

    private final Runnable idleTick = new Runnable() {
        @Override public void run() {
            if (!started) return;
            int mins = prefs.getInt(U.P_AMBIENT_MIN, 3);
            if (!ambient && mins > 0 && System.currentTimeMillis() - lastInput > mins * 60000L) enterAmbient();
            U.MAIN.postDelayed(this, 10000);
        }
    };

    private final Runnable resumeWall = () -> { if (started && !ambient && wall != null) wall.resume(); };

    private int ambientCycleIdx = -1;

    private final BroadcastReceiver timeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateClock(); }
    };
    private final BroadcastReceiver pkgRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { loadApps(); }
    };

    // ================================================================== lifecycle

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.init(this);
        V.init(this);
        prefs = U.prefs(this);
        if (TextUtils.isEmpty(prefs.getString("tmdb_key", ""))) {
            prefs.edit().putString("tmdb_key", "106e0fba482b5f0bf93beb96fa94ba46").apply();
        }
        applyIntentExtras(getIntent());
        prefs.registerOnSharedPreferenceChangeListener(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(V.BG);
        setContentView(root);
        getWindow().setBackgroundDrawable(null); // root paints the background; skip one full-screen fill per frame
        V.unclipAll(root);
        askPermissions();
        build();
        loadApps();
        Img.trim(this);
        maybeShowGetStarted();
    }

    private View getStartedDialog;
    private View getStartedInitialFocus;
    private View getStartedLauncherButton;
    private View getStartedHomeButton;

    private void maybeShowGetStarted() {
        if (prefs.getBoolean(U.P_SETUP_DONE, false)) return;
        showGetStartedDialog();
    }

    private void showGetStartedDialog() {
        if (getStartedDialog != null) return;
        final FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xB3000000);
        overlay.setClickable(true);
        overlay.setFocusable(true);
        overlay.setFocusableInTouchMode(true);
        overlay.setElevation(V.dpf(40));

        LinearLayout card = U.col(this);
        card.setPadding(V.dp(30), V.dp(26), V.dp(30), V.dp(26));
        card.setBackground(V.shape(U.alpha(U.mix(V.BG, 0xFFFFFFFF, 0.08f), 0.98f), 24, U.alpha(V.TEXT, 0.18f)));
        card.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = V.text(this, "Welcome to MoraTV", 28, 800, V.TEXT);
        title.setGravity(Gravity.CENTER);
        card.addView(title);
        TextView sub = V.text(this, "Let's set up your home screen in two quick steps.", 13, 500, U.alpha(V.TEXT, 0.75f));
        sub.setGravity(Gravity.CENTER);
        sub.setLineSpacing(V.dpf(2), 1f);
        card.addView(sub, lp(U.WRAP, U.WRAP, 0, 8, 0, 18));

        boolean launcherDone = isDefaultLauncher();
        boolean homeButtonDone = isHomeButtonEnabled();
        card.addView(setupStep("1. Set as default launcher",
                "Make MoraTV your default home screen so the Home button opens MoraTV.",
                "Set default launcher", launcherDone, () -> setDefaultLauncher()));

        card.addView(setupStep("2. Set Home button",
                "Enable the Home button service so MoraTV opens reliably when you press Home.",
                "Set Home button", homeButtonDone, () -> setHomeButton()));

        LinearLayout actions = U.row(this);
        actions.setGravity(Gravity.CENTER);
        TextView later = V.text(this, "Later", 13, 600, U.alpha(V.TEXT, 0.65f));
        later.setPadding(V.dp(18), V.dp(10), V.dp(18), V.dp(10));
        later.setBackground(V.shape(U.alpha(V.TEXT, 0.07f), 12, 0));
        later.setFocusable(true);
        later.setClickable(true);
        later.setOnFocusChangeListener((v, has) -> {
            later.setBackground(V.shape(has ? V.accentTint() : U.alpha(V.TEXT, 0.07f), 12, 0));
            later.setTextColor(U.alpha(V.TEXT, 0.65f));
        });
        later.setOnClickListener(v -> dismissGetStarted(false));
        actions.addView(later);

        TextView done = V.text(this, "Done", 14, 700, V.TEXT);
        done.setPadding(V.dp(22), V.dp(10), V.dp(22), V.dp(10));
        done.setBackground(V.shape(U.alpha(V.TEXT, 0.07f), 12, 0));
        done.setFocusable(true);
        done.setClickable(true);
        done.setOnFocusChangeListener((v, has) -> {
            done.setBackground(V.shape(has ? V.accentTint() : U.alpha(V.TEXT, 0.07f), 12, 0));
            done.setTextColor(U.alpha(V.TEXT, 0.65f));
        });
        done.setOnClickListener(v -> dismissGetStarted(true));
        actions.addView(done, lp(U.WRAP, U.WRAP, 12, 0, 0, 0));
        card.addView(actions, lp(U.WRAP, U.WRAP, 0, 20, 0, 0));

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(V.dp(620), U.WRAP, Gravity.CENTER);
        overlay.addView(card, clp);
        overlay.setOnClickListener(v -> dismissGetStarted(false));
        card.setOnClickListener(v -> {});
        root.addView(overlay, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        overlay.bringToFront();
        getStartedDialog = overlay;
        getStartedInitialFocus = !launcherDone ? getStartedLauncherButton
                : !homeButtonDone ? getStartedHomeButton : done;
        overlay.post(this::focusGetStartedDialog);
    }

    private View setupStep(String title, String body, String button, boolean completed, final Runnable action) {
        LinearLayout box = U.col(this);
        box.setPadding(V.dp(16), V.dp(14), V.dp(16), V.dp(14));
        box.setBackground(V.shape(U.alpha(V.TEXT, 0.06f), 14, U.alpha(V.TEXT, 0.12f)));
        box.setAlpha(completed ? 0.42f : 1f);
        TextView t = V.text(this, title, 15, 700, V.TEXT);
        box.addView(t);
        TextView b = V.text(this, body, 12, 400, U.alpha(V.TEXT, 0.72f));
        b.setLineSpacing(V.dpf(2), 1f);
        box.addView(b, lp(U.WRAP, U.WRAP, 0, 6, 0, 10));
        TextView btn = V.text(this, button, 13, 700, V.TEXT);
        btn.setPadding(V.dp(16), V.dp(9), V.dp(16), V.dp(9));
        btn.setBackground(V.shape(completed ? U.alpha(V.TEXT, 0.07f) : U.alpha(V.accent(), 0.48f), 10, 0));
        btn.setTextColor(completed ? U.alpha(V.TEXT, 0.55f) : V.TEXT);
        btn.setFocusable(!completed);
        btn.setClickable(!completed);
        if (!completed) {
            btn.setOnFocusChangeListener((v, has) -> btn.setBackground(
                    V.shape(has ? V.accentTint() : U.alpha(V.accent(), 0.48f), 10, 0)));
            btn.setOnClickListener(v -> action.run());
        }
        if ("Set default launcher".equals(button)) getStartedLauncherButton = btn;
        if ("Set Home button".equals(button)) getStartedHomeButton = btn;
        LinearLayout.LayoutParams blp = lp(U.WRAP, U.WRAP, 0, 0, 0, 0);
        blp.gravity = Gravity.START;
        box.addView(btn, blp);
        LinearLayout.LayoutParams lp = lp(U.MATCH, U.WRAP, 0, 0, 0, 10);
        box.setLayoutParams(lp);
        return box;
    }

    private boolean isDefaultLauncher() {
        return HomeSetup.isMoraTvHome(this);
    }

    private boolean isHomeButtonEnabled() {
        return HomeSetup.isHomeButtonEnabled(this);
    }

    private void dismissGetStarted(boolean done) {
        if (done) prefs.edit().putBoolean(U.P_SETUP_DONE, true).apply();
        if (getStartedDialog != null && getStartedDialog.getParent() instanceof ViewGroup) {
            ((ViewGroup) getStartedDialog.getParent()).removeView(getStartedDialog);
        }
        getStartedDialog = null;
        getStartedInitialFocus = null;
    }

    private void refreshGetStartedDialog() {
        if (getStartedDialog == null) return;
        if (getStartedDialog.getParent() instanceof ViewGroup) {
            ((ViewGroup) getStartedDialog.getParent()).removeView(getStartedDialog);
        }
        getStartedDialog = null;
        getStartedInitialFocus = null;
        showGetStartedDialog();
    }

    private void focusGetStartedDialog() {
        if (getStartedDialog == null || getStartedInitialFocus == null) return;
        getStartedDialog.requestFocus();
        getStartedInitialFocus.requestFocus();
    }

    private boolean inAppAdbSucceeded(String output) {
        return output != null && output.contains("MORATV_SETUP_OK");
    }

    private String inAppAdbFailureMessage() {
        return "waiting".equals(AdbLocal.state)
                ? "Allow MoraTV in the network debugging prompt, then try again."
                : "Enable network debugging so MoraTV can run the in-app ADB command.";
    }

    private void setDefaultLauncher() {
        if (isDefaultLauncher()) {
            refreshGetStartedDialog();
            return;
        }
        Toast.makeText(this, "Setting default launcher...", Toast.LENGTH_SHORT).show();
        final String cmd = HomeSetup.defaultLauncherCmd(this) + "; echo MORATV_SETUP_OK";
        U.IO.execute(() -> {
            final String out = AdbLocal.exec(getApplicationContext(), cmd);
            U.MAIN.post(() -> {
                boolean success = inAppAdbSucceeded(out) && isDefaultLauncher();
                prefs.edit().putBoolean("setup_default_launcher_adb", success).apply();
                if (success) Toast.makeText(HomeActivity.this, "MoraTV set as default launcher", Toast.LENGTH_SHORT).show();
                else Toast.makeText(HomeActivity.this, inAppAdbFailureMessage(), Toast.LENGTH_LONG).show();
                refreshGetStartedDialog();
            });
        });
    }

    private void setHomeButton() {
        Toast.makeText(this, "Setting Home button...", Toast.LENGTH_SHORT).show();
        final String cmd = HomeSetup.enableHomeButtonCmd(this) + "; echo MORATV_SETUP_OK";
        U.IO.execute(() -> {
            final String out = AdbLocal.exec(getApplicationContext(), cmd);
            U.MAIN.post(() -> {
                boolean success = inAppAdbSucceeded(out) && isHomeButtonEnabled();
                prefs.edit().putBoolean("setup_home_button_adb", success).apply();
                if (success) Toast.makeText(HomeActivity.this, "Home button service enabled", Toast.LENGTH_SHORT).show();
                else Toast.makeText(HomeActivity.this, inAppAdbFailureMessage(), Toast.LENGTH_LONG).show();
                refreshGetStartedDialog();
            });
        });
    }

    @Override protected void onStart() {

        super.onStart();
        started = true;
        lastInput = System.currentTimeMillis();
        registerReceivers();
        if (effect != null) effect.resume();
        Glass.begin(this, this, artMode() ? wall : player);
        updateClock();
        updateNetwork();
        updatePrivacy();
        loadWeather();
        if (NextDnsStats.configured(this)) U.IO.execute(() -> { NextDnsStats.load(getApplicationContext()); U.MAIN.post(this::updatePrivacy); });
        startBackground();
        U.MAIN.removeCallbacks(idleTick);
        U.MAIN.postDelayed(idleTick, 10000);
        U.MAIN.removeCallbacks(memTick);
        U.MAIN.post(memTick);
    }

    @Override protected void onResume() {
        super.onResume();
        lastInput = System.currentTimeMillis();
        if (System.currentTimeMillis() - nuvioAt > 10000) loadNuvio();
        if (getStartedDialog != null) refreshGetStartedDialog();
        Updater.resumePending(this);
        checkBackgroundUpdate();
        U.MAIN.post(this::focusContinueWatchingOrDefault);
    }

    @Override protected void onStop() {
        super.onStop();
        started = false;
        if (player != null) player.stop();
        if (wall != null) wall.pause();
        if (effect != null) effect.pause();
        Glass.pause(this);
        stopGif();
        cancelTrailer();
        U.MAIN.removeCallbacks(idleTick);
        U.MAIN.removeCallbacks(memTick);
        U.MAIN.removeCallbacks(resumeWall);
        unregisterReceivers();
        if (ambient) exitAmbient(false);
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            // Home is out of sight (a film is playing): hand back cached pictures and animations.
            Img.clear();
            stopGif();
            cancelTrailer();
        }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        Glass.end(this);
        cancelTrailer();
        destroyTrailerView();
        prefs.unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        applyIntentExtras(intent);
        if (ambient) exitAmbient(true);
        focusDefault();
    }

    @Override public void onBackPressed() {
        if (reorderKind != null) { endReorder(); return; }
        if (panel != null && panel.getAlpha() > 0.5f) { hidePanel(); return; }
        if (ambient) { exitAmbient(true); return; }
        View f = getCurrentFocus();
        if (f != null && f.getId() != defaultFocusId) focusDefault(); else enterAmbient();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        lastInput = System.currentTimeMillis();
        if (getStartedDialog != null && e.getAction() == KeyEvent.ACTION_DOWN
                && (e.getKeyCode() == KeyEvent.KEYCODE_BACK || e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE)) {
            dismissGetStarted(false);
            return true;
        }
        if (getStartedDialog != null && isDpadDirection(e.getKeyCode())) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                View focused = getCurrentFocus();
                if (!isDescendantOf(focused, getStartedDialog)) {
                    focusGetStartedDialog();
                } else {
                    int direction = directionFor(e.getKeyCode());
                    ViewGroup dialog = (ViewGroup) getStartedDialog;
                    View next = android.view.FocusFinder.getInstance()
                            .findNextFocus(dialog, focused, direction);
                    if (next != null && isDescendantOf(next, getStartedDialog)) next.requestFocus();
                }
            }
            return true;
        }
        if (panel != null && panel.getAlpha() > 0.5f) {
            int k = e.getKeyCode();
            if (isDpadDirection(k)) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) {
                    View focused = getCurrentFocus();
                    if (focused == null || !isDescendantOf(focused, panel)) {
                        focusFirstInPanel();
                        return true;
                    }
                    int dir = directionFor(k);
                    if (dir != 0) {
                        View next = android.view.FocusFinder.getInstance().findNextFocus(panel, focused, dir);
                        if (next != null && isDescendantOf(next, panel)) {
                            next.requestFocus();
                        }
                        return true; // always consume: we handled navigation inside panel ourselves
                    }
                } else if (e.getAction() == KeyEvent.ACTION_UP) {
                    return true; // consume matching UP for dpad directions while panel open
                }
            }
        }
        if (ambient) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                int k = e.getKeyCode();
                if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE) return super.dispatchKeyEvent(e);
                exitAmbient(true);
                swallowUp = true;
            }
            return true;
        }
        if (swallowUp && e.getAction() == KeyEvent.ACTION_UP) { swallowUp = false; return true; }
        if (wall != null && e.getAction() == KeyEvent.ACTION_DOWN) {
            wall.pause();
            U.MAIN.removeCallbacks(resumeWall);
            U.MAIN.postDelayed(resumeWall, 1500);
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (key == null || key.startsWith("last_") || key.startsWith("count_") || key.equals("svc")) return;
        if (V.P_UI_THEME.equals(key)) {
            // Switching Classic / Frosted Glass only changes panel backgrounds; keep all rows,
            // scroll positions and already loaded addon posters intact.
            V.loadTheme(this);
            if (started) Glass.begin(this, this, artMode() ? wall : player);
            V.restyle(root);
            return;
        }
        if (U.P_MODE.equals(key) || "edge".equals(key) || "theme".equals(key) || "art_colours".equals(key)
                || "accent_on".equals(key) || V.P_UI_THEME.equals(key)) {
            V.loadTheme(this);
            if (player != null) player.stop();
            build();
            if (started) startBackground();
            fillRows();
        } else if (U.P_SCENE_SECS.equals(key) || U.P_SCENES_OFF.equals(key) || U.P_LIFT.equals(key) || U.P_SOUND.equals(key)) {
            if (player != null) { player.stop(); configurePlayer(); if (started) player.start(false); }
        } else if (U.P_NAME.equals(key) || U.P_GREET.equals(key)) {
            if (heroKey == null) showGreeting();
        } else if (U.P_HERO_FILL.equals(key) || "tmdb_key".equals(key)) {
            loadNuvio();
            fillRows();
        } else if (key.startsWith("cat_") || key.startsWith("hide_") || key.startsWith("pin_")) {
            loadApps();
        } else if (key.startsWith("home_hide_")) {
            fillRows();
        } else if (U.P_EFFECT.equals(key)) {
            applyHomeEffect();
        } else if (U.P_AMBIENT_CYCLE.equals(key)) {
            if (ambient) startAmbientCycle();
        } else if ("weather".equals(key)) {
            loadWeather();
        } else if ("home_row_order".equals(key) || "home_row_hidden".equals(key) || Addons.PREF.equals(key) || "addon_poster_title".equals(key)) {
            if (player != null) player.stop();
            build();
            if (started) startBackground();
            fillRows();
        }
    }

    private void applyIntentExtras(Intent i) {
        if (i == null) return;
        String m = i.getStringExtra("mode");
        if (U.MODE_NUVIO.equals(m) || U.MODE_SCENES.equals(m)) U.prefs(this).edit().putString(U.P_MODE, m).apply();
        String nid = i.getStringExtra("nextdns_id"), nkey = i.getStringExtra("nextdns_key");
        if (nid != null) U.prefs(this).edit().putString("nextdns_id", nid.trim()).apply();
        if (nkey != null) U.prefs(this).edit().putString("nextdns_key", nkey.trim()).apply();
        String os = i.getStringExtra("open_service");
        if (os != null) startActivity(new Intent(this, ServiceActivity.class).putExtra("service", os));
        String tk = i.getStringExtra("tmdb");
        if (tk != null) U.prefs(this).edit().putString("tmdb_key", tk.trim()).apply();
        String nm = i.getStringExtra("name");
        if (nm != null) U.prefs(this).edit().putString(U.P_NAME, nm.trim()).apply();
        String lt = i.getStringExtra("livetv");   // your Live TV addon link (without /manifest.json)
        if (lt != null) U.prefs(this).edit().putString(GuideActivity.P_SRC, lt.trim().replaceAll("/manifest\\.json$", "")).apply();
    }

    private void askPermissions() {
        List<String> need = new ArrayList<>();
        for (String p : new String[] {Manifest.permission.READ_EXTERNAL_STORAGE,
                "com.android.providers.tv.permission.READ_EPG_DATA", "android.permission.READ_TV_LISTINGS"}) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        }
        if (!need.isEmpty()) try { requestPermissions(need.toArray(new String[0]), 7); } catch (Throwable ignored) {}
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (player != null) { player.stop(); configurePlayer(); if (started) player.start(true); }
        loadNuvio();
    }

    // ================================================================== build

    private boolean artMode() { return U.MODE_NUVIO.equals(mode); }

    private void build() {
        mode = U.mode(this);
        EDGE = V.edge(this);
        panel = null; memPanel = null; scrim = null;
        svcExtra = null; appsExtra = null;
        reorderKind = null; reorderKey = null; reorderCenterDown = false;
        if (effect != null) { effect.pause(); effect = null; }
        root.removeAllViews();
        root.setBackgroundColor(V.BG);
        player = null;
        wall = null;
        heroKey = null;
        ambient = false;
        V.artAccent = null;

        if (artMode()) {
            wall = new HeroWall(this);
            wall.setDriftMs(24000);
            root.addView(wall, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        } else {
            player = new ScenePlayer(this);
            root.addView(player, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            configurePlayer();
            player.setListener(new ScenePlayer.Listener() {
                @Override public void onScene(Scene s, int index, int count) {
                    if (prefs.getBoolean("art_colours", true)) setAccent(s.accent);
                    if (heroKey == null) showGreeting();
                }
                @Override public void onProgress(float f) {}
            });
        }
        if (started) Glass.begin(this, this, artMode() ? wall : player);
        cancelTrailer();
        destroyTrailerView();
        trailerHost = new FrameLayout(this) {
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                return true;
            }
        };
        trailerHost.setFocusable(false);
        trailerHost.setClickable(false);
        root.addView(trailerHost, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        shade = new Shade(this);
        root.addView(shade, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        shade.set(V.BG, null);
        applyHomeEffect();

        ui = new FrameLayout(this);
        root.addView(ui, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        buildTopBar();

        ambientCaption = U.col(this);
        ambientCaption.setPadding(V.dp(EDGE), 0, V.dp(EDGE), V.dp(32 + (EDGE - 48) / 2));
        ambientCaption.setFocusable(false);
        ambientCaption.setClickable(false);
        ambientCaption.setAlpha(0f);
        ambientCaption.setVisibility(View.GONE);
        ambientLogo = V.image(this, ImageView.ScaleType.FIT_START);
        ambientLogo.setAdjustViewBounds(true);
        ambientLogo.setMaxHeight(V.dp(64));
        ambientLogo.setMaxWidth(V.dp(420));
        ambientLogo.setVisibility(View.GONE);
        ambientCaption.addView(ambientLogo, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        ambientTitle = V.text(this, "", 31, 800, V.TEXT);
        ambientTitle.setLetterSpacing(-0.03f);
        ambientTitle.setMaxLines(2);
        ambientTitle.setEllipsize(TextUtils.TruncateAt.END);
        ambientTitle.setMaxWidth(V.dp(520));
        ambientTitle.setShadowLayer(V.dpf(12), 0, V.dpf(2), 0xCC000000);
        ambientCaption.addView(ambientTitle, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        ambientLine = V.text(this, "", 14, 400, U.alpha(V.TEXT, 0.85f));
        V.ellipsize(ambientLine);
        ambientLine.setMaxWidth(V.dp(560));
        ambientLine.setShadowLayer(V.dpf(10), 0, V.dpf(2), 0xCC000000);
        ambientCaption.addView(ambientLine, lp(U.WRAP, U.WRAP, 0, 8, 0, 0));
        root.addView(ambientCaption, U.flp(U.WRAP, U.WRAP, Gravity.BOTTOM | Gravity.START, 0, 0, 0, 0));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        ui.addView(col, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 0, 0, 0, 0));
        colLayout = col;
        col.setPadding(0, 0, 0, V.dp(12 + (EDGE - 48) / 2));
        buildHero(col);
        col.addView(space(4));
        buildContinue();
        col.addView(cwBlock, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
        // Rows below Continue Watching live in their own clipped scroller, capped at
        // two regular rows (or one portrait poster row), so they can never draw over
        // the fixed Continue Watching row.
        rowScroll = new RowScroller(this);
        rowScroll.setVerticalScrollBarEnabled(false);
        rowScroll.setFillViewport(false);
        rowScroll.setClipChildren(true);
        rowScroll.setClipToPadding(true);
        rowContent = U.col(this);
        rowContent.setPadding(0, V.dp(8), 0, V.dp(16));
        rowContent.setClipChildren(false);
        rowContent.setClipToPadding(false);
        rowScroll.addView(rowContent, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        rowScroll.getViewTreeObserver().addOnScrollChangedListener(this::maybeLoadVisibleAddonRows);
        col.addView(rowScroll, new LinearLayout.LayoutParams(U.MATCH, V.dp(176)));
        buildServices();
        buildApps();
        buildAddonBlocks();
        if (!manifestInstalled) {
            manifestInstalled = true;
            U.IO.execute(() -> {
                try {
                    Addons.installFromManifestUrl(getApplicationContext(), "https://tmdb-discover-plus.elfhosted.com/BFF2Lm3k4m/manifest.json");
                    U.MAIN.post(() -> {
                        buildAddonBlocks();
                        arrangeRows();
                    });
                } catch (Throwable ignored) {}
            });
        }
        arrangeRows();
        showGreeting();
        updateClock();
        updateNetwork();
        updatePrivacy();
        updateMemory();
        loadWeather();
        addChristmasLightsIfNeeded();
    }

    private View space(float dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, V.dp(dp)));
        return v;
    }

    // ------------------------------------------------------------------ top bar



    private void addChristmasLightsIfNeeded() {
        if (!V.isChristmas(this)) return;
        // Left and right light garlands (based on assets/lights_christmas.svg)
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(V.dp(220), V.dp(56), Gravity.TOP | Gravity.START);
        llp.leftMargin = V.dp(0);
        llp.topMargin = V.dp(0);
        root.addView(christmasLightsView(false), llp);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(V.dp(220), V.dp(56), Gravity.TOP | Gravity.END);
        rlp.rightMargin = V.dp(0);
        rlp.topMargin = V.dp(0);
        root.addView(christmasLightsView(true), rlp);

        // Thin snow pile along the bottom
        root.addView(christmasSnowPile(), new FrameLayout.LayoutParams(U.MATCH, V.dp(14), Gravity.BOTTOM));
    }

    private View christmasSnowPile() {
        View v = new View(this) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();
            @Override protected void onDraw(Canvas c) {
                super.onDraw(c);
                float w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                // soft snow drift
                path.reset();
                path.moveTo(0, h);
                path.lineTo(0, h * 0.72f);
                path.cubicTo(w * 0.08f, h * 0.45f, w * 0.18f, h * 0.82f, w * 0.28f, h * 0.58f);
                path.cubicTo(w * 0.38f, h * 0.38f, w * 0.48f, h * 0.78f, w * 0.58f, h * 0.55f);
                path.cubicTo(w * 0.68f, h * 0.35f, w * 0.80f, h * 0.75f, w * 0.90f, h * 0.52f);
                path.cubicTo(w * 0.95f, h * 0.42f, w * 0.98f, h * 0.65f, w, h * 0.60f);
                path.lineTo(w, h);
                path.close();
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xE6F3F7FB);
                c.drawPath(path, paint);

                // subtle top highlight
                paint.setColor(0x33FFFFFF);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, h * 0.06f));
                c.drawPath(path, paint);
            }
        };
        v.setFocusable(false);
        v.setClickable(false);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    private View christmasLightsView(final boolean mirror) {
        View v = new View(this) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path wire = new Path();
            // glow points from SVG
            private final float[][] lights = {
                {15,10},{57,9},{100,4},{162,6},{190,19},{222,29},{258,34},{296,35},{335,30},{373,19},{407,6}
            };
            @Override protected void onDraw(Canvas c) {
                super.onDraw(c);
                float w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                float sx = w / 480f, sy = h / 116f;
                c.save();
                if (mirror) { c.translate(w, 0); c.scale(-1, 1); }
                // wires
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setColor(0x66EEC783);
                stroke.setStrokeWidth(1.1f * sx);
                stroke.setStrokeCap(Paint.Cap.ROUND);
                wire.reset();
                wire.moveTo(-8*sx, 9*sy);
                wire.quadTo(67*sx, 13*sy, 145*sx, -4*sy);
                wire.quadTo(272*sx, 77*sy, 433*sx, -7*sy);
                c.drawPath(wire, stroke);
                stroke.setColor(0x40EEC783);
                wire.reset();
                wire.moveTo(88*sx, -4*sy);
                wire.quadTo(211*sx, 64*sy, 362*sx, -6*sy);
                c.drawPath(wire, stroke);
                // hanging wires
                stroke.setColor(0x88EEC783);
                c.drawLine(190*sx, 19*sy, 190*sx, 41*sy, stroke);
                c.drawLine(258*sx, 33*sy, 258*sx, 52*sy, stroke);
                c.drawLine(335*sx, 30*sy, 335*sx, 42*sy, stroke);

                // lights/glows
                for (int i = 0; i < lights.length; i++) {
                    float lx = lights[i][0]*sx, ly = lights[i][1]*sy;
                    drawGlow(c, lx, ly, 20f*sx, 0x22FFC16B);
                    drawGlow(c, lx, ly, 10f*sx, 0x33FFE4A3);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFFFFDB85);
                    c.drawCircle(lx, ly, 3f*sx, paint);
                    paint.setColor(0xFFFFFCE1);
                    c.drawCircle(lx, ly, 1.75f*sx, paint);
                }

                // star at 190,45 scale .6
                drawStar(c, 190*sx, 45*sy, 0.6f*sx, 0.6f*sy);
                // bauble at 258,65
                drawBauble(c, 258*sx, 65*sy, sx, sy);
                // star at 335,50 scale .87
                drawStar(c, 335*sx, 50*sy, 0.87f*sx, 0.87f*sy);
                c.restore();
            }

            private void drawGlow(Canvas c, float x, float y, float r, int color) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color);
                c.drawCircle(x, y, r, paint);
            }

            private void drawStar(Canvas c, float cx, float cy, float sx, float sy) {
                drawGlow(c, cx, cy, 24f*sx, 0x18FFC16B);
                Path p = new Path();
                p.moveTo(cx, cy - 15f*sy);
                p.lineTo(cx + 2.4f*sx, cy - 3.5f*sy);
                p.lineTo(cx + 10f*sx, cy);
                p.lineTo(cx + 2.4f*sx, cy + 3.5f*sy);
                p.lineTo(cx, cy + 15f*sy);
                p.lineTo(cx - 2.4f*sx, cy + 3.5f*sy);
                p.lineTo(cx - 10f*sx, cy);
                p.lineTo(cx - 2.4f*sx, cy - 3.5f*sy);
                p.close();
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFE7AD54);
                c.drawPath(p, paint);
                paint.setColor(0xFFFFF9D8);
                Path inner = new Path();
                inner.moveTo(cx, cy - 12f*sy);
                inner.lineTo(cx, cy + 12f*sy);
                inner.lineTo(cx - 2f*sx, cy + 2f*sy);
                inner.lineTo(cx - 9f*sx, cy);
                inner.lineTo(cx - 2f*sx, cy - 2f*sy);
                inner.close();
                c.drawPath(inner, paint);
            }

            private void drawBauble(Canvas c, float cx, float cy, float sx, float sy) {
                drawGlow(c, cx, cy, 20f*sx, 0x14FFC16B);
                // cap
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFE7AD54);
                c.drawRoundRect(cx - 3.5f*sx, cy - 13f*sy, cx + 3.5f*sx, cy - 8f*sy, 1f*sx, 1f*sy, paint);
                // body
                paint.setColor(0xFFB40F31);
                c.drawCircle(cx, cy, 10.5f*sx, paint);
                paint.setColor(0x66F14D45);
                c.drawCircle(cx - 2f*sx, cy - 2f*sy, 7f*sx, paint);
                // stripes
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setStrokeWidth(1.1f*sx);
                stroke.setColor(0xAAFFE2A3);
                wire.reset();
                wire.moveTo(cx - 10.4f*sx, cy - 2f*sy);
                wire.quadTo(cx, cy + 3f*sy, cx + 10.4f*sx, cy - 2f*sy);
                c.drawPath(wire, stroke);
                wire.reset();
                wire.moveTo(cx - 10.2f*sx, cy + 1f*sy);
                wire.quadTo(cx, cy + 6f*sy, cx + 10.2f*sx, cy + 1f*sy);
                c.drawPath(wire, stroke);
                // highlight
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xCCFFF6DA);
                c.save();
                c.rotate(-35f, cx - 4f*sx, cy - 5f*sy);
                c.drawOval(cx - 6.6f*sx, cy - 6.6f*sy, cx - 1.4f*sx, cy - 3.4f*sy, paint);
                c.restore();
            }
        };
        v.setFocusable(false);
        v.setClickable(false);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    private View santaHat() {
        return new View(this) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();
            @Override protected void onDraw(Canvas c) {
                super.onDraw(c);
                float w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                // Hat body (red)
                path.reset();
                path.moveTo(w * 0.05f, h * 0.82f);
                path.lineTo(w * 0.55f, h * 0.08f);
                path.quadTo(w * 0.78f, h * 0.02f, w * 0.92f, h * 0.28f);
                path.lineTo(w * 0.95f, h * 0.82f);
                path.close();
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFD62828);
                c.drawPath(path, paint);
                // White brim
                paint.setColor(0xFFF6F1E8);
                c.drawRoundRect(w * 0.0f, h * 0.72f, w * 1.0f, h * 0.98f, h * 0.18f, h * 0.18f, paint);
                // Pom pom
                c.drawCircle(w * 0.88f, h * 0.22f, h * 0.16f, paint);
                // Subtle fold line
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, h * 0.05f));
                paint.setColor(0x33FFFFFF);
                c.drawLine(w * 0.35f, h * 0.72f, w * 0.62f, h * 0.28f, paint);
            }
        };
    }
    private void buildTopBar() {
        FrameLayout bar = new FrameLayout(this);
        bar.setClipChildren(false);
        ui.addView(bar, U.flp(U.MATCH, V.dp(34), Gravity.TOP, 0, 0, 0, 0));
        topBar = bar;
        ((FrameLayout.LayoutParams) bar.getLayoutParams()).topMargin = V.dp(26 + (EDGE - 48) / 2);
        bar.setPadding(V.dp(EDGE), 0, V.dp(EDGE), 0);

        // Left: MoraTV menu pill (customise Home)
        LinearLayout menu = V.pill(this, 34, 12, 12);
        Icon mi = new Icon(this, Icon.GEAR);
        menu.addView(mi, new LinearLayout.LayoutParams(V.dp(16), V.dp(16)));
        TextView mt = V.text(this, "MoraTV", 15, 800, V.TEXT);
        mt.setLetterSpacing(-0.02f);
        menu.addView(mt, lp(U.WRAP, U.WRAP, 7, 0, 6, 0));
        Icon chev = new Icon(this, Icon.CHEVRON_DOWN);
        menu.addView(chev, new LinearLayout.LayoutParams(V.dp(11), V.dp(11)));
        V.tint(menu, V.TEXT);
        menu.setContentDescription("Customise Home");
        menu.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        FrameLayout menuWrap = new FrameLayout(this);
        menuWrap.setClipChildren(false);
        menuWrap.setClipToPadding(false);
        menuWrap.addView(menu, new FrameLayout.LayoutParams(U.WRAP, V.dp(34), Gravity.BOTTOM));
        if (V.isChristmas(this)) {
            View hat = santaHat();
            FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(V.dp(26), V.dp(18), Gravity.TOP | Gravity.START);
            hlp.leftMargin = V.dp(10);
            hlp.topMargin = -V.dp(8);
            menuWrap.addView(hat, hlp);
        }
        LinearLayout left = U.row(this);
        left.addView(menuWrap, new LinearLayout.LayoutParams(U.WRAP, V.dp(42)));
        bar.addView(left, U.flp(U.WRAP, U.WRAP, Gravity.START | Gravity.CENTER_VERTICAL));

        // Centre: clock + weather
        LinearLayout mid = U.row(this);
        clock = V.text(this, "", 17, 400, V.TEXT);
        clock.setLetterSpacing(0.02f);
        mid.addView(clock);
        weatherIcon = new Icon(this, Icon.SUN);
        weatherIcon.setColor(U.alpha(V.TEXT, 0.9f));
        weatherIcon.setVisibility(View.GONE);
        mid.addView(weatherIcon, lp(V.dp(14), V.dp(14), 12, 0, 4, 0));
        weatherText = V.text(this, "", 14, 400, U.alpha(V.TEXT, 0.9f));
        mid.addView(weatherText);
        left.addView(mid, lp(U.WRAP, U.WRAP, 22, 0, 0, 0));

        // Memory: free RAM, refreshed every 15 s (fixed width so updates never re-layout the page)
        final LinearLayout memRow = V.pill(this, 30, 12, 12);
        memText = V.text(this, "", 11, 500, U.alpha(V.TEXT, 0.75f));
        memText.setSingleLine(true);
        memBar = new FrameLayout(this);
        memBar.setBackground(V.shape(0x33FFFFFF, 2, 0));
        memFill = new View(this);
        memFill.setPivotX(0);
        memFill.setBackground(V.shape(V.accent(), 2, 0));
        memBar.addView(memFill, new FrameLayout.LayoutParams(V.dp(36), U.MATCH));
        memRow.addView(memBar, new LinearLayout.LayoutParams(V.dp(36), V.dp(3)));
        memRow.addView(memText, lp(V.dp(74), U.WRAP, 7, 0, 0, 0));
        memRow.setContentDescription("Memory");
        memRow.setOnFocusChangeListener((v, has) -> {
            V.stylePill(memRow, has, 15, null);
            memBar.setBackground(V.shape(has ? 0x33000000 : 0x33FFFFFF, 2, 0));
            U.MAIN.removeCallbacks(openMem);
            if (has) U.MAIN.postDelayed(openMem, 200); else hideMem();
        });
        memRow.setOnClickListener(v -> freeUpMemory());

        // Right: privacy pill + HDMI, Wi-Fi, projector settings + profile/shortcuts
        LinearLayout right = U.row(this);
        right.setClipChildren(false);
        LinearLayout priv = V.pill(this, 30, 12, 14);
        privacyIcon = new Icon(this, Icon.SHIELD);
        priv.addView(privacyIcon, new LinearLayout.LayoutParams(V.dp(13), V.dp(13)));
        privacyText = V.text(this, "", 10, 500, V.TEXT);
        priv.addView(privacyText, lp(U.WRAP, U.WRAP, 8, 0, 0, 0));
        priv.setOnClickListener(v -> toggleAdBlocking());
        priv.setOnFocusChangeListener((v, has) -> {
            V.stylePill(priv, has, 15, null);
        });
        V.tint(priv, V.TEXT);
        updatePill = V.pill(this, 30, 10, 12);
        updatePill.setVisibility(isUpdateAvailable() ? View.VISIBLE : View.GONE);
        TextView updateText = V.text(this, "✨ Update available", 11, 700, V.accent());
        updatePill.addView(updateText, lp(U.WRAP, U.WRAP, 4, 0, 0, 0));
        updatePill.setContentDescription("Software update available");
        updatePill.setOnFocusChangeListener((v, has) -> V.stylePill(updatePill, has, 15, null));
        updatePill.setOnClickListener(v -> {
            String ver = prefs.getString("pending_version", "");
            String url = prefs.getString("pending_url", "");
            String notes = prefs.getString("pending_notes", "New version available.");
            if (TextUtils.isEmpty(url)) {
                Toast.makeText(this, "Update link unavailable. Try again shortly.", Toast.LENGTH_LONG).show();
                return;
            }
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Update available: v" + ver)
                    .setMessage(notes)
                    .setPositiveButton("Download & install", (d, w) -> Updater.downloadAndInstall(HomeActivity.this, url, ver))
                    .setNegativeButton("Later", null)
                    .show();
        });
        right.addView(updatePill, lp(U.WRAP, V.dp(30), 0, 0, 9, 0));
        right.addView(memRow, lp(U.WRAP, V.dp(30), 0, 0, 9, 0));
        right.addView(priv);
        right.addView(roundButton(Icon.HDMI, "HDMI", v -> openHdmi()), lp(V.dp(30), V.dp(30), 9, 0, 0, 0));
        wifiIcon = new Icon(this, Icon.WIFI);
        View wifi = V.iconButton(this, wifiIcon, "Wi-Fi");
        wifi.setOnClickListener(v -> openSetting(Settings.ACTION_WIFI_SETTINGS));
        right.addView(wifi, lp(V.dp(30), V.dp(30), 9, 0, 0, 0));
        right.addView(roundButton(Icon.GEAR, "System settings", v -> togglePanel()), lp(V.dp(30), V.dp(30), 9, 0, 0, 0));
        bar.addView(right, U.flp(U.WRAP, U.WRAP, Gravity.END | Gravity.CENTER_VERTICAL));
    }

    // ------------------------------------------------------------------ quick settings / shortcut panel

    private LinearLayout panel;
    private View scrim, topBar;
    private TextView panelClock, panelDate;


    private boolean isDpadDirection(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    private int directionFor(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP: return View.FOCUS_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return View.FOCUS_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return View.FOCUS_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return View.FOCUS_RIGHT;
            default: return 0;
        }
    }

    private boolean isDescendantOf(View v, View ancestor) {
        if (v == null || ancestor == null) return false;
        if (v == ancestor) return true;
        android.view.ViewParent p = v.getParent();
        while (p instanceof View) {
            if (p == ancestor) return true;
            p = ((View) p).getParent();
        }
        return false;
    }

    private void focusFirstInPanel() {
        if (panel == null) return;
        // Prefer the first focusable tile in the grid
        for (int i = 1; i < panel.getChildCount(); i++) {
            View row = panel.getChildAt(i);
            if (row instanceof LinearLayout) {
                LinearLayout lr = (LinearLayout) row;
                for (int j = 0; j < lr.getChildCount(); j++) {
                    View child = lr.getChildAt(j);
                    if (child.isFocusable() && child.requestFocus()) return;
                }
            }
        }
        // fallback: any focusable
        View f = panel.focusSearch(View.FOCUS_DOWN);
        if (f != null && isDescendantOf(f, panel)) f.requestFocus();
    }
    private void togglePanel() {
        if (panel != null && panel.getAlpha() > 0.5f) hidePanel();
        else showPanel();
    }

    private View profileButton() {
        FrameLayout b = new FrameLayout(this);
        b.setFocusable(true);
        b.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(U.alpha(V.accent(), 0.35f));
        bg.setStroke(V.dp(1.5f), U.alpha(0xFFFFFFFF, 0.7f));
        b.setBackground(bg);
        Icon p = new Icon(this, Icon.PERSON);
        p.setColor(0xFFFFFFFF);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(V.dp(18), V.dp(18), Gravity.CENTER);
        b.addView(p, lp);
        b.setContentDescription("Profile and settings");
        b.setOnFocusChangeListener((v, has) -> {
            b.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(120).start();
            GradientDrawable g = (GradientDrawable) b.getBackground();
            g.setStroke(V.dp(has ? 2f : 1.5f), has ? 0xFFFFFFFF : U.alpha(0xFFFFFFFF, 0.7f));
            g.setColor(U.alpha(V.accent(), has ? 0.55f : 0.35f));
        });
        return b;
    }

    private void showPanel() {
        if (panel == null) {
            panel = U.col(this);
            panel.setPadding(V.dp(20), V.dp(18), V.dp(20), V.dp(18));
            FrameLayout.LayoutParams lp = U.flp(V.dp(440), U.WRAP, Gravity.TOP | Gravity.END);
            lp.topMargin = V.dp(26 + (EDGE - 48) / 2 + 34 + 6);
            lp.rightMargin = V.dp(EDGE);
            if (scrim == null) {
                scrim = new View(this);
                scrim.setBackgroundColor(0x66000000);
                scrim.setAlpha(0f);
                scrim.setFocusable(false);
                scrim.setOnClickListener(v -> hidePanel());
                ui.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            }
            ui.addView(panel, lp);
            panel.setAlpha(0f);
        }
        V.ensurePanel(panel, 22, 0x330F1219, U.alpha(U.mix(V.BG, V.TEXT, 0.10f), 0.96f), U.alpha(V.TEXT, 0.18f));
        scrim.setVisibility(View.VISIBLE);
        scrim.setClickable(true);
        scrim.bringToFront();
        topBar.bringToFront();
        panel.bringToFront();
        scrim.animate().cancel();
        scrim.animate().alpha(1f).setDuration(200).start();
        fillShortcutPanel();
        panel.animate().cancel();
        panel.setTranslationY(-V.dpf(12));
        panel.setVisibility(View.VISIBLE);
        panel.animate().alpha(1f).translationY(0).setDuration(200).withLayer().start();
        panel.post(() -> {
            View first = panel.findFocus();
            if (first == null && panel.getChildCount() > 1) {
                // focus first tile (first row after header)
                View row = panel.getChildAt(1);
                if (row instanceof LinearLayout && ((LinearLayout) row).getChildCount() > 0) ((LinearLayout) row).getChildAt(0).requestFocus();
            }
        });
    }

    private void hidePanel() {
        if (panel == null) return;
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.animate().alpha(0f).setDuration(180).withEndAction(() -> scrim.setVisibility(View.GONE)).start();
            scrim.setClickable(false);
        }
        panel.animate().cancel();
        panel.animate().alpha(0f).translationY(-V.dpf(10)).setDuration(180)
                .withEndAction(() -> panel.setVisibility(View.GONE)).start();
    }

    private void fillShortcutPanel() {
        panel.removeAllViews();

        // Header: date + clock on left; All settings button on right
        LinearLayout header = U.row(this);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout timeCol = U.col(this);
        panelDate = V.dim(V.text(this, DateFormat.format("EEE, MMM d", new Date()).toString(), 13, 500, V.TEXT), 0.75f);
        panelClock = V.text(this, DateFormat.getTimeFormat(this).format(new Date()), 24, 700, V.TEXT);
        panelClock.setLetterSpacing(-0.01f);
        timeCol.addView(panelDate);
        timeCol.addView(panelClock, lp(U.WRAP, U.WRAP, 0, 2, 0, 0));
        header.addView(timeCol, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        LinearLayout headerRight = U.row(this);
        headerRight.setGravity(Gravity.CENTER_VERTICAL);

        // "All settings" button (white round button with gear icon, label below)
        LinearLayout allSettingsBtn = U.col(this);
        allSettingsBtn.setGravity(Gravity.CENTER_HORIZONTAL);
        allSettingsBtn.setFocusable(true);
        allSettingsBtn.setClickable(true);
        allSettingsBtn.setContentDescription("All settings");

        FrameLayout gearCircle = new FrameLayout(this);
        GradientDrawable gearBg = new GradientDrawable();
        gearBg.setShape(GradientDrawable.OVAL);
        gearBg.setColor(U.alpha(V.TEXT, 0.12f));
        gearCircle.setBackground(gearBg);
        Icon headerGear = new Icon(this, Icon.GEAR);
        headerGear.setColor(V.TEXT);
        gearCircle.addView(headerGear, new FrameLayout.LayoutParams(V.dp(20), V.dp(20), Gravity.CENTER));
        allSettingsBtn.addView(gearCircle, new LinearLayout.LayoutParams(V.dp(36), V.dp(36)));

        TextView allSettingsLabel = V.text(this, "All settings", 10, 500, U.alpha(V.TEXT, 0.85f));
        allSettingsLabel.setGravity(Gravity.CENTER);
        allSettingsBtn.addView(allSettingsLabel, lp(U.WRAP, U.WRAP, 0, 4, 0, 0));

        allSettingsBtn.setOnFocusChangeListener((v, has) -> {
            allSettingsBtn.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(120).start();
            gearBg.setColor(has ? V.accentTint() : U.alpha(V.TEXT, 0.12f));
            gearBg.setStroke(0, 0);
            headerGear.setColor(V.TEXT);
            allSettingsLabel.setTextColor(U.alpha(V.TEXT, 0.85f));
        });
        allSettingsBtn.setOnClickListener(v -> {
            hidePanel();
            openProjectorSettings();
        });

        headerRight.addView(allSettingsBtn, lp(U.WRAP, U.WRAP, 0, 0, 14, 0));

        // Google account / profile button
        LinearLayout accountBtn = U.col(this);
        accountBtn.setGravity(Gravity.CENTER_HORIZONTAL);
        accountBtn.setFocusable(true);
        accountBtn.setClickable(true);
        accountBtn.setContentDescription("Google account");

        FrameLayout accountCircle = new FrameLayout(this);
        GradientDrawable accountBg = new GradientDrawable();
        accountBg.setShape(GradientDrawable.OVAL);
        accountBg.setColor(U.alpha(V.TEXT, 0.12f));
        accountCircle.setBackground(accountBg);
        Icon accountIcon = new Icon(this, Icon.PERSON);
        accountIcon.setColor(V.TEXT);
        accountCircle.addView(accountIcon, new FrameLayout.LayoutParams(V.dp(20), V.dp(20), Gravity.CENTER));
        accountBtn.addView(accountCircle, new LinearLayout.LayoutParams(V.dp(36), V.dp(36)));

        TextView accountLabel = V.text(this, "Account", 10, 500, U.alpha(V.TEXT, 0.85f));
        accountLabel.setGravity(Gravity.CENTER);
        accountBtn.addView(accountLabel, lp(U.WRAP, U.WRAP, 0, 4, 0, 0));

        accountBtn.setOnFocusChangeListener((v, has) -> {
            accountBtn.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(120).start();
            accountBg.setColor(has ? V.accentTint() : U.alpha(V.TEXT, 0.12f));
            accountBg.setStroke(0, 0);
            accountIcon.setColor(V.TEXT);
            accountLabel.setTextColor(U.alpha(V.TEXT, 0.85f));
        });
        accountBtn.setOnClickListener(v -> {
            hidePanel();
            openSetting(Settings.ACTION_SYNC_SETTINGS);
        });

        headerRight.addView(accountBtn);

        header.addView(headerRight);

        panel.addView(header, lp(U.MATCH, U.WRAP, 0, 0, 0, 16));

        // Shortcut tiles (2 columns grid) matching Google TV Home Quick Settings:
        panel.addView(shortcutRow(
                shortcutTile(Icon.PICTURE, "Screensaver", "Ambient mode", this::launchScreensaver),
                shortcutTile(Icon.WIFI, "Wi-Fi", getWifiStateString(), () -> openSetting(Settings.ACTION_WIFI_SETTINGS))),
                lp(U.MATCH, U.WRAP, 0, 0, 0, 10));

        panel.addView(shortcutRow(
                shortcutTile(Icon.INPUT, "Google Home", "Home preview", this::openHdmi),
                shortcutTile(Icon.ACCESS, "Accessibility", "System access", () -> openSetting(Settings.ACTION_ACCESSIBILITY_SETTINGS))),
                lp(U.MATCH, U.WRAP, 0, 0, 0, 10));

        panel.addView(shortcutRow(
                shortcutTile(Icon.SOUND, "Audio output", "External Device", () -> openSetting(Settings.ACTION_SOUND_SETTINGS)),
                shortcutTile(Icon.BLUETOOTH, "Bluetooth", "Devices & remotes", () -> openSetting(Settings.ACTION_BLUETOOTH_SETTINGS))),
                lp(U.MATCH, U.WRAP, 0, 0, 0, 10));

        panel.addView(shortcutRow(
                shortcutTile(Icon.BELL, "Notifications", "App alerts", () -> openSetting("android.settings.APP_NOTIFICATION_SETTINGS")),
                shortcutTile(Icon.SLIDERS, "MoraTV", "Customise launcher", () -> startActivity(new Intent(this, SettingsActivity.class)))),
                lp(U.MATCH, U.WRAP, 0, 0, 0, 10));

        // Bottom status note
        panel.addView(V.dim(V.text(this, nextDnsOn() ? "Ad & tracker blocking: on (NextDNS)" : "Ad blocking: off", 10, 400, V.TEXT), 0.7f),
                lp(U.WRAP, U.WRAP, 0, 10, 0, 0));
    }

    private LinearLayout shortcutRow(View a, View b) {
        LinearLayout row = U.row(this);
        row.addView(a, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        View gap = new View(this);
        row.addView(gap, new LinearLayout.LayoutParams(V.dp(10), 1));
        row.addView(b, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        return row;
    }

    private View shortcutTile(int iconType, String label, String subtitle, final Runnable action) {
        LinearLayout tile = U.row(this);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setPadding(V.dp(14), V.dp(12), V.dp(14), V.dp(12));
        if (V.isGlass()) V.ensurePanel(tile, 16, 0x1F0F131B, U.alpha(V.TEXT, 0.08f), U.alpha(V.TEXT, 0.14f));
        else tile.setBackground(V.shape(U.alpha(V.TEXT, 0.08f), 16, U.alpha(V.TEXT, 0.14f)));
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setMinimumHeight(V.dp(62));

        Icon ic = new Icon(this, iconType);
        ic.setColor(V.TEXT);
        tile.addView(ic, new LinearLayout.LayoutParams(V.dp(22), V.dp(22)));

        LinearLayout textCol = U.col(this);
        TextView titleText = V.text(this, label, 13, 600, V.TEXT);
        titleText.setSingleLine(true);
        textCol.addView(titleText);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subText = V.text(this, subtitle, 10, 400, U.alpha(V.TEXT, 0.65f));
            subText.setSingleLine(true);
            textCol.addView(subText, lp(U.WRAP, U.WRAP, 0, 2, 0, 0));
        }

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        textLp.setMargins(V.dp(10), 0, 0, 0);
        tile.addView(textCol, textLp);

        tile.setOnFocusChangeListener((v, has) -> {
            if (V.isGlass()) {
                Glass.Panel gp = V.ensurePanel(tile, 16, 0x1F0F131B, U.alpha(V.TEXT, 0.08f), U.alpha(V.TEXT, 0.14f));
                if (gp != null) gp.setLit(has);
            }
            if (!V.isGlass()) tile.setBackground(V.shape(has ? V.accentTint() : U.alpha(V.TEXT, 0.08f), 16, has ? 0 : U.alpha(V.TEXT, 0.14f)));
            tile.animate().scaleX(has ? 1.03f : 1f).scaleY(has ? 1.03f : 1f).setDuration(120).start();
            titleText.setTextColor(V.TEXT);
            if (textCol.getChildCount() > 1) {
                ((TextView) textCol.getChildAt(1)).setTextColor(U.alpha(V.TEXT, 0.65f));
            }
            ic.setColor(V.TEXT);
        });
        tile.setOnClickListener(v -> {
            hidePanel();
            if (action != null) action.run();
        });
        return tile;
    }

    private String getWifiStateString() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wm.isWifiEnabled()) {
                WifiInfo info = wm.getConnectionInfo();
                if (info != null && info.getSSID() != null) {
                    String ssid = info.getSSID().replace("\"", "");
                    if (!ssid.isEmpty() && !"<unknown ssid>".equals(ssid)) return ssid;
                }
                return "Connected";
            }
            return "Off";
        } catch (Throwable ignored) {
            return "Connected";
        }
    }

    private void launchScreensaver() {
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.setComponent(new ComponentName("com.android.systemui", "com.android.systemui.Somnambulator"));
            startActivity(intent);
        } catch (Exception e1) {
            try {
                startActivity(new Intent("android.settings.DREAM_SETTINGS"));
            } catch (Exception e2) {
                openSetting(Settings.ACTION_SETTINGS);
            }
        }
    }

    // ------------------------------------------------------------------ memory panel

    private LinearLayout memPanel;
    private final Runnable openMem = this::showMem;

    private void showMem() {
        if (memPanel == null) {
            memPanel = U.col(this);
            memPanel.setPadding(V.dp(16), V.dp(16), V.dp(16), V.dp(16));
            V.ensurePanel(memPanel, 20, 0x3311151D, U.alpha(U.mix(V.BG, 0xFFFFFFFF, 0.16f), 0.98f), 0x40FFFFFF);
            FrameLayout.LayoutParams lp = U.flp(V.dp(330), U.WRAP, Gravity.TOP | Gravity.END);
            lp.topMargin = V.dp(26 + (EDGE - 48) / 2 + 34 + 8);
            lp.rightMargin = V.dp(EDGE + 3 * 39);
            if (scrim == null) {
                scrim = new View(this);
                scrim.setBackgroundColor(0x8C000000);
                scrim.setAlpha(0f);
                ui.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            }
            ui.addView(memPanel, lp);
            memPanel.setAlpha(0f);
        }
        scrim.bringToFront();
        topBar.bringToFront();
        memPanel.bringToFront();
        fillMem(MemStats.cached(), null);
        scrim.animate().cancel();
        scrim.animate().alpha(1f).setDuration(200).start();
        memPanel.animate().cancel();
        memPanel.setTranslationY(-V.dpf(12));
        memPanel.animate().alpha(1f).translationY(0).setDuration(200).withLayer().start();
        memLoading = true;
        U.IO.execute(() -> {
            final MemStats.Stats st = MemStats.load(getApplicationContext(), false);
            U.MAIN.post(() -> { memLoading = false; if (memPanel != null && memPanel.getAlpha() > 0) fillMem(st, null); });
        });
        U.MAIN.postDelayed(() -> {
            if (memLoading && "waiting".equals(AdbLocal.state) && memPanel != null && memPanel.getAlpha() > 0) {
                MemStats.Stats w = new MemStats.Stats();
                w.noPermission = true;
                MemStats.Stats c = MemStats.cached();
                if (c != null) { w.totalKb = c.totalKb; w.availKb = c.availKb; }
                fillMem(c == null ? null : w, null);
                if (c == null) fillMem(w, null);
            }
        }, 1500);
    }

    private void hideMem() {
        if (scrim != null) { scrim.animate().cancel(); scrim.animate().alpha(0f).setDuration(120).start(); }
        if (memPanel != null) memPanel.animate().alpha(0f).translationY(-V.dpf(12)).setDuration(120).withLayer().start();
    }

    private boolean freeing, memLoading;

    private void freeUpMemory() {
        if (freeing) return;
        freeing = true;
        if (memPanel != null) fillMem(MemStats.cached(), "Closing background apps\u2026");
        U.IO.execute(() -> {
            final long freed = MemStats.freeUp(getApplicationContext());
            final MemStats.Stats st = MemStats.cached();
            U.MAIN.post(() -> {
                freeing = false;
                updateMemory();
                if (memPanel != null && memPanel.getAlpha() > 0) fillMem(st, freed > 1024 ? "Freed " + MemStats.mb(freed) : "Nothing more to free right now");
            });
        });
    }

    private void fillMem(MemStats.Stats st, String note) {
        memPanel.removeAllViews();
        LinearLayout head = U.row(this);
        LinearLayout ht = U.col(this);
        ht.addView(V.text(this, "Memory", 13, 800, V.TEXT));
        String sub = st == null ? "Checking\u2026" : MemStats.mb(st.availKb) + " free of " + MemStats.mb(st.totalKb);
        ht.addView(V.dim(V.text(this, sub, 9, 500, V.TEXT), 0.7f), lp(U.WRAP, U.WRAP, 0, 2, 0, 0));
        head.addView(ht, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        memPanel.addView(head);
        if (st != null) {
            FrameLayout track = new FrameLayout(this);
            track.setBackground(V.shape(0x33FFFFFF, 3, 0));
            View fill = new View(this);
            float used = 1f - st.availKb / (float) Math.max(1, st.totalKb);
            fill.setBackground(V.shape(used > 0.85f ? 0xFFFF6B5C : V.accent(), 3, 0));
            track.addView(fill, new FrameLayout.LayoutParams(Math.round(V.dp(298) * used), U.MATCH));
            memPanel.addView(track, lp(U.MATCH, V.dp(5), 0, 10, 0, 0));
        }
        if (st != null && st.noPermission) {
            String msg;
            if ("waiting".equals(AdbLocal.state)) msg = "On screen now: \u201cAllow network debugging?\u201d \u2014 tick Always allow and choose Allow. MoraTV only uses it to read memory and close background apps.";
            else if ("denied".equals(AdbLocal.state)) msg = "Permission was declined. Open this again to get the prompt back.";
            else msg = "Network debugging is off on the projector, so per-app memory can't be read. Turn it on in Developer options to see it here.";
            memPanel.addView(V.dim(V.text(this, msg, 10, 500, V.TEXT), 0.8f), lp(U.MATCH, U.WRAP, 0, 12, 0, 0));
        } else if (st != null) {
            memPanel.addView(V.dim(V.caps(this, "Using the most", 8, V.TEXT), 0.6f), lp(U.WRAP, U.WRAP, 0, 14, 0, 6));
            long max = st.apps.isEmpty() ? 1 : st.apps.get(0).kb;
            int shown = 0;
            for (MemStats.App a : st.apps) {
                if (shown >= 7) break;
                shown++;
                LinearLayout r = U.row(this);
                TextView n = V.text(this, a.label + (a.self ? " (this home screen)" : ""), 10, 600, V.TEXT);
                V.ellipsize(n);
                r.addView(n, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
                FrameLayout bar = new FrameLayout(this);
                View f = new View(this);
                f.setBackground(V.shape(a.system ? 0x59FFFFFF : V.accent(), 2, 0));
                bar.addView(f, new FrameLayout.LayoutParams(Math.max(V.dp(2), Math.round(V.dp(60) * a.kb / (float) max)), U.MATCH));
                r.addView(bar, lp(V.dp(60), V.dp(4), 8, 0, 8, 0));
                TextView mbv = V.dim(V.text(this, MemStats.mb(a.kb), 10, 500, V.TEXT), 0.75f);
                mbv.setGravity(Gravity.END);
                r.addView(mbv, new LinearLayout.LayoutParams(V.dp(52), U.WRAP));
                memPanel.addView(r, lp(U.MATCH, U.WRAP, 0, 3, 0, 3));
            }
        }
        String foot = note != null ? note : "OK closes background apps you aren't using \u00b7 grey = Android itself";
        memPanel.addView(V.dim(V.text(this, foot, 8.5f, 500, V.TEXT), note != null ? 0.9f : 0.5f), lp(U.WRAP, U.WRAP, 0, 12, 0, 0));
    }

    private void updateMemory() {
        if (memText == null) return;
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            float used = 1f - mi.availMem / (float) mi.totalMem;
            memFill.setScaleX(Math.max(0.02f, Math.min(1f, used)));
            memFill.setBackground(V.shape(used > 0.85f ? 0xFFFF6B5C : V.accent(), 2, 0));
            String free = mi.availMem >= 1L << 30
                    ? String.format(java.util.Locale.US, "%.1f GB", mi.availMem / (float) (1L << 30))
                    : (mi.availMem >> 20) + " MB";
            memText.setText(free + " free");
        } catch (Throwable ignored) {}
    }

    private View roundButton(int icon, String label, View.OnClickListener l) {
        View b = V.iconButton(this, new Icon(this, icon), label);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams lp(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(V.dp(l), V.dp(t), V.dp(r), V.dp(b));
        return p;
    }

    // ------------------------------------------------------------------ hero

    private void buildHero(LinearLayout col) {
        hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(V.dp(EDGE), 0, V.dp(EDGE), 0);
        heroLabel = V.caps(this, "", 10, V.accent());
        hero.addView(heroLabel);
        heroLogo = V.image(this, ImageView.ScaleType.FIT_START);
        heroLogo.setAdjustViewBounds(true);
        heroLogo.setMaxHeight(V.dp(64));
        heroLogo.setMaxWidth(V.dp(420));
        heroLogo.setVisibility(View.GONE);
        hero.addView(heroLogo, lp(U.WRAP, U.WRAP, 0, 8, 0, 0));
        heroTitle = V.text(this, "", 31, 800, V.TEXT);
        heroTitle.setLetterSpacing(-0.03f);
        heroTitle.setMaxLines(2);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroTitle.setLineSpacing(0, 1.0f);
        heroTitle.setMaxWidth(V.dp(520));
        hero.addView(heroTitle, lp(U.WRAP, U.WRAP, 0, 6, 0, 0));
        heroLine = V.text(this, "", 14, 400, U.alpha(V.TEXT, 0.85f));
        V.ellipsize(heroLine);
        heroLine.setMaxWidth(V.dp(560));
        hero.addView(heroLine, lp(U.WRAP, U.WRAP, 0, 8, 0, 0));
        heroProgRow = U.row(this);
        FrameLayout track = new FrameLayout(this);
        track.setBackground(V.shape(0x40FFFFFF, 2, 0));
        heroProgFill = new View(this);
        heroProgFill.setBackground(V.shape(V.accent(), 2, 0));
        heroProgFill.setPivotX(0);
        track.addView(heroProgFill, new FrameLayout.LayoutParams(V.dp(120), U.MATCH));
        heroProgRow.addView(track, new LinearLayout.LayoutParams(V.dp(120), V.dp(2.5f)));
        heroRemaining = V.text(this, "", 11, 400, U.alpha(V.TEXT, 0.8f));
        heroProgRow.addView(heroRemaining, lp(U.WRAP, U.WRAP, 9, 0, 0, 0));
        hero.addView(heroProgRow, lp(U.WRAP, U.WRAP, 0, 10, 0, 0));
        col.addView(hero, new LinearLayout.LayoutParams(U.MATCH, V.dp(150)));
        hero.setGravity(Gravity.BOTTOM);
    }

    /** Hero text glides in: old fades out quickly, new fades in and rises 12 dp. */
    private Runnable pendingHero;

    private void setHero(final Object key, final String label, final String title, final String logoUrl, final String line,
                         final float progress, final String remaining, final String art) {
        if (key != null && key.equals(heroKey)) { if (pendingHero != null) U.MAIN.removeCallbacks(pendingHero); return; }
        if (pendingHero != null) U.MAIN.removeCallbacks(pendingHero);
        pendingHero = () -> setHeroNow(key, label, title, logoUrl, line, progress, remaining, art);
        U.MAIN.postDelayed(pendingHero, heroKey == null && "greet".equals(key) ? 0 : 140);
    }

    private void setHeroNow(Object key, String label, String title, String logoUrl, String line,
                            float progress, String remaining, String art) {
        if (key != null && key.equals(heroKey)) return;
        if (trailerPlayingKey != null && !trailerPlayingKey.equals(String.valueOf(key))) cancelTrailer();
        heroKey = key;
        final int token = ++heroToken;
        hero.animate().cancel();
        hero.animate().alpha(0f).setDuration(140).withLayer().withEndAction(() -> {
            if (token != heroToken) return;
            heroLabel.setText(label);
            heroLabel.setTextColor(V.accent());
            heroTitle.setText(title);
            heroTitle.setVisibility(View.VISIBLE);
            heroLogo.setVisibility(View.GONE);
            heroLogo.setImageDrawable(null);
            heroLine.setText(line == null ? "" : line);
            U.gone(heroLine, TextUtils.isEmpty(line));
            if (ambientTitle != null) {
                ambientTitle.setText(title == null ? "" : title);
                ambientTitle.setVisibility(View.VISIBLE);
                if (ambientLogo != null) {
                    ambientLogo.setVisibility(View.GONE);
                    ambientLogo.setImageDrawable(null);
                }
                if (ambient && ambientCaption != null) {
                    ambientCaption.animate().cancel();
                    ambientCaption.setTranslationY(V.dpf(10));
                    ambientCaption.animate().alpha(1f).translationY(0).setStartDelay(60).setDuration(420)
                            .setInterpolator(new DecelerateInterpolator(1.6f)).start();
                }
            }
            heroProgRow.setVisibility(progress > 0 || !TextUtils.isEmpty(remaining) ? View.VISIBLE : View.GONE);
            heroProgFill.setScaleX(Math.max(0.01f, progress));
            heroProgFill.setVisibility(progress > 0 ? View.VISIBLE : View.INVISIBLE);
            ((View) heroProgFill.getParent()).setVisibility(progress > 0 ? View.VISIBLE : View.GONE);
            heroRemaining.setText(remaining == null ? "" : remaining);
            hero.setTranslationY(V.dpf(12));
            hero.animate().alpha(ambient ? 0f : 1f).translationY(0).setStartDelay(60).setDuration(420)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).withLayer().start();
            if (!TextUtils.isEmpty(logoUrl)) {
                Img.load(this, logoUrl, V.dp(420), bm -> {
                    if (token != heroToken || bm == null) return;
                    heroLogo.setImageBitmap(bm);
                    heroLogo.setVisibility(View.VISIBLE);
                    heroTitle.setVisibility(View.GONE);
                    if (ambientLogo != null && ambientTitle != null) {
                        ambientLogo.setImageBitmap(bm);
                        ambientLogo.setVisibility(View.VISIBLE);
                        ambientTitle.setVisibility(View.GONE);
                    }
                });
            }
        }).start();
        if (!TextUtils.isEmpty(art)) {
            // Full-screen fades are the heaviest thing this GPU draws, so the backdrop only changes once
            // focus has rested; flicking along a row moves just the text. The colour glow follows after
            // the backdrop has finished fading, never at the same time.
            final boolean first = wall == null || !wall.hasImage();
            U.MAIN.postDelayed(() -> {
                if (token != heroToken) return;
                Img.load(this, art, WALL_W, bm -> {
                    if (token != heroToken || bm == null) return;
                    if (wall != null) {
                        wall.show(bm);
                        if (root.getBackground() != null) root.setBackground(null); // the picture covers the screen now
                    }
                    if (artMode() && prefs.getBoolean("art_colours", true)) {
                        U.IO.execute(() -> {
                            final Integer c = ArtColor.extract(bm);
                            U.MAIN.postDelayed(() -> { if (token == heroToken) setAccent(c); }, 750);
                        });
                    }
                });
            }, first ? 0 : 420);
        }
    }

    private void setAccent(Integer raw) {
        V.artAccent = raw == null ? null : ArtColor.asAccent(raw);
        shade.set(V.BG, raw == null ? null : ArtColor.asGlow(raw));
        heroLabel.setTextColor(V.accent());
        heroProgFill.setBackground(V.shape(V.accent(), 2, 0));
        Ui.accent = V.accent();
    }

    private void showGreeting() {
        Calendar cal = Calendar.getInstance();
        String name = prefs.getString(U.P_NAME, "");
        String hi = U.greeting(cal.get(Calendar.HOUR_OF_DAY)) + (TextUtils.isEmpty(name) ? "" : ", " + name);
        String label;
        label = "MoraTV";
        heroKey = null;
        setHero("greet", label, hi, null, DateFormat.format("EEEE, d MMMM", new Date()).toString(), 0, null, null);
    }

    // ------------------------------------------------------------------ rows

    private TextView header(LinearLayout block, String title) {
        LinearLayout h = U.row(this);
        h.setGravity(Gravity.BOTTOM);
        h.setPadding(V.dp(EDGE), 0, V.dp(EDGE), 0);
        h.addView(V.text(this, title, 12, 700, V.TEXT));
        TextView extra = V.text(this, "", 9, 400, U.alpha(V.TEXT, 0.6f));
        h.addView(extra, lp(U.WRAP, U.WRAP, 7, 0, 0, 1));
        block.addView(h);
        return extra;
    }

    private LinearLayout row(LinearLayout block, float spacing) {
        HorizontalScrollView hs = new AnchoredRow(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setHorizontalFadingEdgeEnabled(false);
        hs.setFocusable(false);
        hs.setClipToPadding(false);
        LinearLayout r = U.row(this);
        r.setPadding(V.dp(EDGE), V.dp(6), V.dp(EDGE), V.dp(8));
        r.setClipChildren(false);
        r.setTag(spacing);
        hs.addView(r, new FrameLayout.LayoutParams(U.WRAP, U.WRAP));
        block.addView(hs, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
        return r;
    }

    private void buildContinue() {
        cwBlock = U.col(this);
        LinearLayout h = U.row(this);
        h.setGravity(Gravity.BOTTOM);
        h.setPadding(V.dp(EDGE), 0, V.dp(EDGE), 0);
        h.addView(V.text(this, "Continue Watching", 12, 700, V.TEXT));
        cwCount = V.text(this, "", 9, 400, U.alpha(V.TEXT, 0.6f));
        h.addView(cwCount, lp(U.WRAP, U.WRAP, 7, 0, 0, 1));
        cwTonight = V.text(this, "", 9, 400, U.alpha(V.TEXT, 0.6f));
        h.addView(cwTonight, lp(U.WRAP, U.WRAP, 7, 0, 0, 1));
        cwBlock.addView(h);
        cwRow = row(cwBlock, 11);
        cwBlock.addView(space(2));
        // Reserve the whole fixed row before lower rows are measured or populated.
        cwBlock.setMinimumHeight(V.dp(88));
        cwBlock.setVisibility(View.GONE);
    }

    private void buildServices() {
        svcBlock = U.col(this);
        svcExtra = header(svcBlock, "Streaming Services");
        int player = prefs.getInt("open_player", 0);
        svcExtra.setText(player == 1 ? "on Stremio" : "on Nuvio");
        svcRow = row(svcBlock, 12);
    }

    private void buildApps() {
        appsBlock = U.col(this);
        appsExtra = header(appsBlock, "Apps");
        appsRow = row(appsBlock, 10);
    }

    private boolean isAddonBlock(View v) {
        Object tag = v.getTag();
        return tag instanceof String && ((String) tag).startsWith("addoncat:");
    }

    private void buildAddonBlocks() {
        addonBlocks.clear();
        pendingAddons.clear();
        for (final Addons.Addon addon : Addons.load(this)) {
            if (!addon.enabled) continue;
            // Each enabled category gets its own row: "Movies", "Series", and so on.
            for (final Addons.Catalog cat : addon.catalogs) {
                if (!cat.enabled) continue;
                LinearLayout block = U.col(this);
                block.setTag(cat.rowKey(addon.id));
                TextView extra = header(block, addon.catalogTitle(cat));
                extra.setText(addon.name);
                LinearLayout r = row(block, 12);
                r.setMinimumHeight(V.dp(134));
                addonBlocks.put(cat.rowKey(addon.id), block);
                // Lazy-load: only fetch/render when the row scrolls near view to avoid loading hundreds of posters at once.
                pendingAddons.add(new PendingAddon(addon, cat, r));
            }
        }
        // Load rows that are actually visible; rest load on scroll.
        rowContent.post(this::maybeLoadVisibleAddonRows);
        rowContent.postDelayed(this::maybeLoadVisibleAddonRows, 150);
    }

    private void maybeLoadVisibleAddonRows() {
        if (rowScroll == null || rowContent == null) return;
        if (rowScroll.getHeight() == 0) {
            // Layout not ready yet; load the first visible addon blocks as a safe fallback.
            int loaded = 0;
            for (int i = 0; i < rowContent.getChildCount() && loaded < 2; i++) {
                View child = rowContent.getChildAt(i);
                if (!(child instanceof LinearLayout) || child.getVisibility() == View.GONE) continue;
                if (isAddonBlock(child)) { loadAddonBlockIfPending(child); loaded++; }
            }
            rowContent.post(this::maybeLoadVisibleAddonRows);
            return;
        }
        int scrollY = rowScroll.getScrollY();
        int vh = rowScroll.getHeight();
        int limit = scrollY + vh + V.dp(600); // preload a bit below the fold
        int top = rowContent.getPaddingTop();
        for (int i = 0; i < rowContent.getChildCount(); i++) {
            View child = rowContent.getChildAt(i);
            if (!(child instanceof LinearLayout) || child.getVisibility() == View.GONE) continue;
            int ch = child.getHeight() > 0 ? child.getHeight() : child.getMeasuredHeight();
            int topMargin = 0, bottomMargin = 0;
            if (child.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams clp = (LinearLayout.LayoutParams) child.getLayoutParams();
                topMargin = clp.topMargin; bottomMargin = clp.bottomMargin;
            }
            int childTop = top + topMargin;
            int bottom = childTop + ch;
            if (bottom >= scrollY - V.dp(200) && childTop <= limit) {
                loadAddonBlockIfPending(child);
            }
            top = bottom + bottomMargin;
        }
    }

    private void loadAddonBlockIfPending(View block) {
        Object tag = block.getTag();
        if (!(tag instanceof String)) return;
        String key = (String) tag;
        for (int i = 0; i < pendingAddons.size(); i++) {
            PendingAddon p = pendingAddons.get(i);
            if (!p.loaded && !p.loading && key.equals(p.cat.rowKey(p.addon.id))) {
                p.loading = true;
                loadAddonCatalog(p);
                return;
            }
        }
    }

    private void loadAddonCatalog(final PendingAddon pending) {
        final LinearLayout row = pending.row;
        row.removeAllViews();
        final String label = pending.addon.name;
        final String cacheKey = pending.cat.rowKey(pending.addon.id);
        List<ContinueWatchlist.Item> cached = addonItems.get(cacheKey);
        if (cached != null) {
            pending.loaded = true;
            pending.loading = false;
            addAddonTiles(row, cached, label);
            return;
        }
        U.IO.execute(() -> {
            final List<ContinueWatchlist.Item> all = Addons.fetchCatalogItems(pending.addon, pending.cat);
            final List<ContinueWatchlist.Item> items = new ArrayList<ContinueWatchlist.Item>();
            for (ContinueWatchlist.Item it : all) {
                if (it != null) items.add(it);
                if (items.size() >= 20) break;
            }
            addonItems.put(cacheKey, items);
            U.MAIN.post(() -> {
                pending.loaded = true;
                pending.loading = false;
                if (row.getParent() == null) return; // stale row from an earlier build
                addAddonTiles(row, items, label);
                // Layout changed; more rows may now be in range.
                if (rowContent != null) rowContent.post(HomeActivity.this::maybeLoadVisibleAddonRows);
            });
        });
    }

    private void addAddonTiles(LinearLayout row, List<ContinueWatchlist.Item> items, String label) {
        row.removeAllViews();
        if (items.isEmpty()) {
            row.setMinimumHeight(0);
            TextView empty = V.dim(V.text(HomeActivity.this, "No items in this category", 11, 400, V.TEXT), 0.7f);
            row.addView(empty);
            updateRowScrollHeight();
            return;
        }
        row.setMinimumHeight(V.dp(134));
        for (final ContinueWatchlist.Item it : items) {
            row.addView(addonTile(it, label), lp(V.dp(80), V.dp(120), 0, 0, 8, 0));
        }
        updateRowScrollHeight();
    }

    private View addonTile(final ContinueWatchlist.Item it, final String label) {
        final FrameLayout t = new FrameLayout(this);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        V.round(t, 6);
        if (V.isGlass()) V.ensurePanel(t, 6, 0x1F0F131B, 0xFF1A1C22, 0);
        else t.setBackground(V.shape(0xFF1A1C22, 6, 0));
        final ImageView iv = V.image(this, ImageView.ScaleType.CENTER_CROP);
        t.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        bindAddonPoster(iv, it);
        boolean showTitle = prefs.getBoolean("addon_poster_title", true);
        if (showTitle) {
            View shade = Ui.gradient(this, GradientDrawable.Orientation.TOP_BOTTOM, 0x00000000, 0xCC000000);
            t.addView(shade, U.flp(U.MATCH, V.dp(48), Gravity.BOTTOM));
            TextView name = V.text(this, it.title, 9.5f, 600, V.TEXT);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.addView(name, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 7, 0, 7, 10));
        }
        tileFocus(t, 6, () -> {
            showItem(it, label);
            scheduleTrailer(it);
        }, this::cancelTrailer);
        t.setContentDescription(it.title);
        t.setOnClickListener(v -> Streaming.open(this, it));
        return t;
    }

    private void bindAddonPoster(final ImageView iv, final ContinueWatchlist.Item it) {
        final String fallback = !TextUtils.isEmpty(it.posterTall) ? it.posterTall : it.poster;
        final java.util.List<Addons.Addon> sources = Addons.posterSources(this);
        if (sources.isEmpty()) {
            if (!TextUtils.isEmpty(fallback)) Img.load(this, Img.sized(fallback, "w342"), V.dp(80), b -> { if (b != null) iv.setImageBitmap(b); });
            return;
        }
        final Object tag = new Object();
        iv.setTag(tag);
        U.IO.execute(() -> {
            final String art = Addons.resolvePoster(getApplicationContext(), it);
            final String fb = fallback;
            U.MAIN.post(() -> {
                if (iv.getTag() != tag) return;
                if (!TextUtils.isEmpty(art)) {
                    Img.load(HomeActivity.this, Img.sized(art, "w342"), V.dp(80), b -> {
                        if (iv.getTag() != tag) return;
                        if (b != null) { iv.setImageBitmap(b); return; }
                        if (!TextUtils.isEmpty(fb)) {
                            Img.load(HomeActivity.this, Img.sized(fb, "w342"), V.dp(80), b2 -> {
                                if (b2 != null && iv.getTag() == tag) iv.setImageBitmap(b2);
                            });
                        }
                    });
                } else if (!TextUtils.isEmpty(fb)) {
                    Img.load(HomeActivity.this, Img.sized(fb, "w342"), V.dp(80), b -> {
                        if (b != null && iv.getTag() == tag) iv.setImageBitmap(b);
                    });
                }
            });
        });
    }

    // ------------------------------------------------------------------ hero trailer preview

    private List<String> trailerKeys = Collections.emptyList();
    private int trailerKeyIndex;
    private Runnable trailerStartTimeout;

    private final class TrailerBridge {
        @android.webkit.JavascriptInterface
        public void onPlaying(final int token) {
            U.MAIN.post(() -> {
                if (token != trailerToken || !started || ambient || trailerView == null) return;
                if (trailerFadeIn != null) U.MAIN.removeCallbacks(trailerFadeIn);
                if (trailerStartTimeout != null) { U.MAIN.removeCallbacks(trailerStartTimeout); trailerStartTimeout = null; }
                if (wall != null) wall.pause();
                trailerView.animate().cancel();
                trailerView.animate().alpha(1f).setDuration(600).start();
            });
        }

        @android.webkit.JavascriptInterface
        public void onError(final int token, final int code) {
            android.util.Log.d("MoraTVTrailer", "player error code=" + code + " idx=" + trailerKeyIndex);
            U.MAIN.post(() -> {
                if (token != trailerToken || !started || ambient || trailerView == null) return;
                if (trailerFadeIn != null) U.MAIN.removeCallbacks(trailerFadeIn);
                if (trailerStartTimeout != null) { U.MAIN.removeCallbacks(trailerStartTimeout); trailerStartTimeout = null; }
                playNextTrailerKey(token);
            });
        }
    }

    private void scheduleTrailer(final ContinueWatchlist.Item it) {
        cancelTrailer();
        int delaySecs = prefs.getInt(U.P_TRAILER_DELAY, 5);
        if (delaySecs <= 0 || it == null || !started || ambient || trailerHost == null) return;
        final int token = ++trailerToken;
        final String keyTag = String.valueOf(it.key());
        pendingTrailer = () -> {
            if (token != trailerToken || !started || ambient || isFinishing()) return;
            U.IO.execute(() -> {
                final List<String> keys = Streaming.tmdbTrailerKeys(getApplicationContext(), it);
                android.util.Log.d("MoraTVTrailer", "resolved " + keys.size() + " keys for " + it.title);
                if (keys.isEmpty()) return;
                U.MAIN.post(() -> {
                    if (token != trailerToken || !started || ambient || isFinishing()) return;
                    trailerKeys = keys;
                    trailerKeyIndex = -1;
                    trailerPlayingKey = keyTag;
                    playNextTrailerKey(token);
                });
            });
        };
        U.MAIN.postDelayed(pendingTrailer, delaySecs * 1000L);
    }

    private void playNextTrailerKey(final int token) {
        if (token != trailerToken || trailerHost == null || !started || ambient) return;
        int maxAttempts = Math.min(trailerKeys.size(), 5);
        while (++trailerKeyIndex < maxAttempts) {
            String safeKey = trailerKeys.get(trailerKeyIndex).replaceAll("[^A-Za-z0-9_-]", "");
            if (!TextUtils.isEmpty(safeKey)) {
                playTrailerKey(safeKey, token);
                return;
            }
        }
        // All candidate trailers failed or were embed-restricted; keep static hero artwork.
        android.util.Log.d("MoraTVTrailer", "all candidates failed; keeping hero art");
        cancelTrailer();
    }

    private void playTrailerKey(String safeKey, final int token) {
        android.util.Log.d("MoraTVTrailer", "loading key=" + safeKey + " idx=" + trailerKeyIndex);
        if (trailerView == null) {
            trailerView = new WebView(this);
            trailerView.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            trailerView.setFocusable(false);
            trailerView.setFocusableInTouchMode(false);
            trailerView.setClickable(false);
            trailerView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            trailerView.setAlpha(0f);
            WebSettings ws = trailerView.getSettings();
            ws.setJavaScriptEnabled(true);
            ws.setDomStorageEnabled(true);
            ws.setMediaPlaybackRequiresUserGesture(false);
            ws.setLoadWithOverviewMode(true);
            ws.setUseWideViewPort(true);
            ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            // A "TV" user agent makes YouTube render its 10-foot overlay (play / back / forward
            // buttons). Desktop Chrome serves the clean, chromeless embed instead.
            ws.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            trailerView.addJavascriptInterface(new TrailerBridge(), "MoraTrailer");
            trailerView.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage cm) {
                    android.util.Log.d("MoraTVTrailer", "JS: " + cm.message());
                    return true;
                }
            });
            trailerView.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView view, String url) {
                    // Do NOT fade in blindly here: only fade in when YouTube fires PLAYING (state === 1).
                    android.util.Log.d("MoraTVTrailer", "page finished: " + url);
                }
            });
            // Slightly oversize the WebView so any residual YouTube top/bottom chrome stays cropped out.
            trailerView.setScaleX(1.35f);
            trailerView.setScaleY(1.35f);
            trailerHost.addView(trailerView, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        } else {
            trailerView.setVisibility(View.VISIBLE);
            trailerView.setAlpha(0f);
            trailerView.onResume();
        }
        if (trailerStartTimeout != null) U.MAIN.removeCallbacks(trailerStartTimeout);
        trailerStartTimeout = () -> {
            if (token != trailerToken || !started || ambient) return;
            android.util.Log.d("MoraTVTrailer", "start timeout idx=" + trailerKeyIndex);
            playNextTrailerKey(token);
        };
        U.MAIN.postDelayed(trailerStartTimeout, 8000);
        String html = "<!DOCTYPE html><html><head>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<meta name='referrer' content='strict-origin-when-cross-origin'>"
                + "<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;pointer-events:none;}"
                + "#player{position:fixed;top:50%;left:50%;"
                + "width:100vw;height:56.25vw;min-height:100vh;min-width:177.78vh;"
                + "transform:translate(-50%,-50%) scale(1.65);transform-origin:center center;"
                + "border:0;pointer-events:none;}</style></head>"
                + "<body><div id='player'></div>"
                + "<script src='https://www.youtube.com/iframe_api'></script>"
                + "<script>"
                + "var T=" + token + ",p,tries=0;"
                + "function nudge(){if(!p)return;try{p.mute();p.playVideo();}catch(x){} }"
                + "setInterval(function(){try{if(p&&p.getPlayerState&&p.getPlayerState()===2){nudge();}}catch(x){}},1200);"
                + "function onYouTubeIframeAPIReady(){"
                + "p=new YT.Player('player',{host:'https://www.youtube-nocookie.com',videoId:'" + safeKey + "',"
                + "playerVars:{autoplay:1,mute:1,controls:0,autohide:1,showinfo:0,modestbranding:1,rel:0,playsinline:1,"
                + "iv_load_policy:3,cc_load_policy:0,fs:0,disablekb:1,enablejsapi:1,origin:'https://moratv.app'},"
                + "events:{"
                + "onReady:function(e){try{e.target.mute();e.target.playVideo();}catch(x){} setTimeout(nudge,700); setTimeout(nudge,1800);},"
                + "onStateChange:function(e){"
                + "if(e.data===1){try{MoraTrailer.onPlaying(T);}catch(x){}}"
                + "else if(e.data===0){try{e.target.seekTo(0);e.target.playVideo();}catch(x){}}"
                + "else if(e.data===-1){if(tries++<3)setTimeout(nudge,400);}"
                + "else if(e.data===2){try{e.target.mute();e.target.playVideo();}catch(x){} setTimeout(nudge,150); setTimeout(nudge,600);}"
                + "},"
                + "onError:function(e){try{MoraTrailer.onError(T,e.data||0);}catch(x){}}"
                + "}});"
                + "}"
                + "</script></body></html>";
        trailerView.loadDataWithBaseURL("https://moratv.app/", html, "text/html", "UTF-8", null);
    }

    private void cancelTrailer() {
        trailerToken++;
        if (pendingTrailer != null) { U.MAIN.removeCallbacks(pendingTrailer); pendingTrailer = null; }
        if (trailerFadeIn != null) { U.MAIN.removeCallbacks(trailerFadeIn); trailerFadeIn = null; }
        if (trailerStartTimeout != null) { U.MAIN.removeCallbacks(trailerStartTimeout); trailerStartTimeout = null; }
        trailerPlayingKey = null;
        trailerKeys = Collections.emptyList();
        trailerKeyIndex = -1;
        if (trailerView != null) {
            trailerView.animate().cancel();
            trailerView.setAlpha(0f);
            trailerView.stopLoading();
            trailerView.loadUrl("about:blank");
            trailerView.onPause();
            trailerView.setVisibility(View.GONE);
        }
        if (started && !ambient && wall != null) wall.resume();
    }

    private void destroyTrailerView() {
        if (trailerView != null) {
            try {
                ViewGroup p = (ViewGroup) trailerView.getParent();
                if (p != null) p.removeView(trailerView);
                trailerView.stopLoading();
                trailerView.destroy();
            } catch (Throwable ignored) {}
            trailerView = null;
        }
    }

    private void arrangeRows() {
        if (colLayout == null || rowContent == null) return;
        String order = prefs.getString("home_row_order", "cw,svc,apps");
        String hidden = prefs.getString("home_row_hidden", "");

        boolean cwEnabled = prefs.getBoolean("home_row_enabled_cw", true) && !hidden.contains("cw");
        if (cwBlock != null) {
            boolean hasCw = cwEnabled && !cwItems.isEmpty();
            cwBlock.setVisibility(hasCw ? View.VISIBLE : View.GONE);
        }

        rowContent.removeAllViews();
        int shown = 0;
        String[] parts = order.split(",");
        for (String key : parts) {
            if ("cw".equals(key) || hidden.contains(key)) continue;
            java.util.List<LinearLayout> blocks = new ArrayList<LinearLayout>();
            if ("svc".equals(key)) {
                if (prefs.getBoolean("home_row_enabled_svc", true)) blocks.add(svcBlock);
            } else if ("apps".equals(key)) {
                if (prefs.getBoolean("home_row_enabled_apps", true)) blocks.add(appsBlock);
            } else if (key.startsWith("addoncat:")) {
                LinearLayout b = addonBlocks.get(key);
                if (b != null) blocks.add(b);
            } else if (key.startsWith("addon:")) {
                // Legacy per-addon row key: expand to that addon's category rows.
                String prefix = "addoncat:" + key.substring("addon:".length()) + "|";
                for (java.util.Map.Entry<String, LinearLayout> e : addonBlocks.entrySet()) {
                    if (e.getKey().startsWith(prefix)) blocks.add(e.getValue());
                }
            }
            for (LinearLayout block : blocks) {
                if (shown > 0) rowContent.addView(space(8));
                block.setVisibility(View.VISIBLE);
                rowContent.addView(block, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
                shown++;
            }
        }

        updateRowScrollHeight();
        rowContent.post(this::maybeLoadVisibleAddonRows);
        rowContent.postDelayed(this::maybeLoadVisibleAddonRows, 150);
    }

    private void updateRowScrollHeight() {
        if (rowScroll == null || rowContent == null) return;
        int shown = 0;
        boolean firstTwoHasAddon = false;
        boolean hasAddon = false;
        for (int i = 0; i < rowContent.getChildCount(); i++) {
            View child = rowContent.getChildAt(i);
            if (!(child instanceof LinearLayout) || child.getVisibility() == View.GONE) continue;
            boolean addon = isAddonBlock(child);
            if (addon) hasAddon = true;
            if (shown < 2 && addon) firstTwoHasAddon = true;
            shown++;
        }

        // Continue Watching stays fixed in the main column above the scroller;
        // portrait poster rows show one full row at a time so posters are never clipped
        // at the bottom, while regular landscape rows show up to two rows.
        rowScroll.setVisibility(shown == 0 ? View.GONE : View.VISIBLE);
        if (shown == 0) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) rowScroll.getLayoutParams();
            if (lp != null && lp.height != 0) { lp.height = 0; rowScroll.setLayoutParams(lp); }
            return;
        }

        final int maxRows = firstTwoHasAddon ? 1 : Math.min(shown, 2);
        final boolean anyAddon = hasAddon;
        final int topPad = rowContent.getPaddingTop();
        final int bottomPad = rowContent.getPaddingBottom();
        final int fallback = anyAddon ? topPad + V.dp(152) : V.dp(96 * maxRows + 8);
        LinearLayout.LayoutParams lp0 = (LinearLayout.LayoutParams) rowScroll.getLayoutParams();
        if (lp0 != null && lp0.height != fallback) { lp0.height = fallback; rowScroll.setLayoutParams(lp0); }

        rowContent.removeCallbacks(rowHeightTick);
        rowContent.postDelayed(rowHeightTick, 60);
    }

    private final Runnable rowHeightTick = new Runnable() {
        @Override public void run() {
            if (rowScroll == null || rowContent == null) return;
            int shown = 0;
            boolean firstTwoHasAddon = false;
            boolean hasAddon = false;
            for (int i = 0; i < rowContent.getChildCount(); i++) {
                View child = rowContent.getChildAt(i);
                if (!(child instanceof LinearLayout) || child.getVisibility() == View.GONE) continue;
                boolean addon = isAddonBlock(child);
                if (addon) hasAddon = true;
                if (shown < 2 && addon) firstTwoHasAddon = true;
                shown++;
            }
            if (shown == 0) return;
            final int maxRows = firstTwoHasAddon ? 1 : Math.min(shown, 2);
            final boolean anyAddon = hasAddon;
            final int topPad = rowContent.getPaddingTop();
            final int bottomPad = rowContent.getPaddingBottom();
            final int fallback = anyAddon ? topPad + V.dp(152) : V.dp(96 * maxRows + 8);
            int h = topPad;
            int count = 0;
            int maxAddonH = 0;
            for (int i = 0; i < rowContent.getChildCount(); i++) {
                View child = rowContent.getChildAt(i);
                if (child.getVisibility() == View.GONE) continue;
                int ch = child.getHeight() > 0 ? child.getHeight() : child.getMeasuredHeight();
                int margins = 0;
                if (child.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                    LinearLayout.LayoutParams clp = (LinearLayout.LayoutParams) child.getLayoutParams();
                    margins = clp.topMargin + clp.bottomMargin;
                }
                if (child instanceof LinearLayout) {
                    if (count < maxRows) h += ch + margins;
                    if (isAddonBlock(child) && ch > maxAddonH) maxAddonH = ch;
                    count++;
                } else if (count > 0 && count < maxRows) {
                    // Only include spacers between visible rows, never the spacer before the next hidden row.
                    h += ch + margins;
                }
            }
            if (anyAddon) {
                // Add 2 dp clearance for sub-pixel focus-ring rounding; still < 8 dp row spacer so next row stays hidden.
                int minForAddon = topPad + Math.max(maxAddonH, V.dp(152)) + V.dp(2);
                if (h < minForAddon) h = minForAddon;
            } else {
                h += bottomPad;
            }
            if (h <= topPad) h = fallback;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) rowScroll.getLayoutParams();
            if (lp != null && lp.height != h) { lp.height = h; rowScroll.setLayoutParams(lp); }
        }
    };

    private void addToRow(LinearLayout r, View v) {
        float sp = (Float) r.getTag();
        if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
        LinearLayout.LayoutParams p = v.getLayoutParams() instanceof LinearLayout.LayoutParams
                ? (LinearLayout.LayoutParams) v.getLayoutParams()
                : new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        p.rightMargin = V.dp(sp);
        r.addView(v, p);
    }

    private void fillRows() {
        if (cwRow == null) return;
        boolean hadFocus = getCurrentFocus() != null && ui.hasFocus();
        fillContinue();
        fillServices();
        fillApps();
        arrangeRows();
        defaultFocusId = cwRow.getChildCount() > 0 ? cwRow.getChildAt(0).getId()
                : svcRow.getChildCount() > 0 ? svcRow.getChildAt(0).getId()
                : appsRow.getChildCount() > 0 ? appsRow.getChildAt(0).getId() : View.NO_ID;
        if (!hadFocus || (!firstFocusDone && !apps.isEmpty())) {
            focusDefault();
            if (!apps.isEmpty()) firstFocusDone = true;
        }
    }

    private void focusDefault() {
        focusContinueWatchingOrDefault();
    }

    private void focusContinueWatchingOrDefault() {
        View target = null;
        if (cwRow != null && cwRow.getChildCount() > 0 && cwBlock != null && cwBlock.getVisibility() == View.VISIBLE) {
            target = cwRow.getChildAt(0);
        } else if (defaultFocusId != View.NO_ID) {
            target = findViewById(defaultFocusId);
        }
        if (target == null) return;
        final View v = target;
        v.post(() -> {
            if (getStartedDialog != null || isFinishing()) return;
            if (v.isAttachedToWindow()) {
                v.requestFocus();
                ViewGroup p = (ViewGroup) v.getParent();
                if (p != null && p.getParent() instanceof HorizontalScrollView) ((HorizontalScrollView) p.getParent()).smoothScrollTo(0, 0);
            }
        });
    }

    // --- continue watching (from every enabled app's Continue Watching list)

    private void fillContinue() {
        cwRow.removeAllViews();
        cwItems.clear();
        if (nuvio != null) {
            for (ContinueWatchlist.Item it : nuvio.continueWatching) if (!cwHidden(it)) cwItems.add(it);
        }
        cwBlock.setVisibility(cwItems.isEmpty() ? View.GONE : View.VISIBLE);
        if (cwBlock != null) cwBlock.requestLayout();
        int queued = 0;
        for (int i = 0; i < cwItems.size(); i++) {
            final ContinueWatchlist.Item it = cwItems.get(i);
            final int idx = i;
            long left = it.durationMs > 0 ? Math.max(0, it.durationMs - it.positionMs) : 0;
            queued += left / 60000;
            LinearLayout p = V.pill(this, 54, 6, 17);
            FrameLayout thumb = new FrameLayout(this);
            thumb.setBackground(V.shape(0x1AFFFFFF, 21, 0));
            V.round(thumb, -1);
            ImageView iv = V.image(this, ImageView.ScaleType.CENTER_CROP);
            thumb.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            if (!TextUtils.isEmpty(it.cardArt())) {
                Img.load(this, Img.sized(it.cardArt(), "w500"), V.dp(80), b -> { if (b != null) iv.setImageBitmap(b); });
            } else if (it.pkg != null) {
                try {
                    Drawable appIcon = getApplicationContext().getPackageManager().getApplicationIcon(it.pkg);
                    iv.setImageDrawable(appIcon);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                } catch (Throwable ignored) {}
            }
            if (it.progress() > 0) {
                View shadeV = Ui.gradient(this, GradientDrawable.Orientation.TOP_BOTTOM, 0x00000000, 0x8C000000);
                thumb.addView(shadeV, U.flp(U.MATCH, V.dp(14), Gravity.BOTTOM));
                FrameLayout bar = new FrameLayout(this);
                bar.setBackground(V.shape(0x59FFFFFF, 2, 0));
                View fill = new View(this);
                fill.setBackground(V.shape(V.accent(), 2, 0));
                fill.setPivotX(0);
                fill.setScaleX(it.progress());
                bar.addView(fill, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
                FrameLayout.LayoutParams blp = U.flp(U.MATCH, V.dp(2), Gravity.BOTTOM);
                blp.setMargins(V.dp(13), 0, V.dp(13), V.dp(5));
                thumb.addView(bar, blp);
            }
            p.addView(thumb, new LinearLayout.LayoutParams(V.dp(74), V.dp(42)));
            LinearLayout tx = U.col(this);
            TextView t = V.text(this, it.title, 12, 700, V.TEXT);
            V.ellipsize(t);
            String sub = !TextUtils.isEmpty(it.episode) ? it.episode : remainingLine(it);
            if (sub == null && it.pkg != null) sub = Apps.label(getApplicationContext(), it.pkg);
            TextView s = V.dim(V.text(this, sub == null ? "Movie" : sub, 9.5f, 500, V.TEXT), 0.72f);
            V.ellipsize(s);
            // Fixed width from the longer line (wrap_content cut titles short on this TV).
            int titleW = Math.min((int) Math.ceil(t.getPaint().measureText(t.getText().toString())) + V.dp(2), V.dp(220));
            int subW = Math.min((int) Math.ceil(s.getPaint().measureText(s.getText().toString())) + V.dp(2), V.dp(220));
            int tw = Math.max(titleW, subW);
            tx.addView(t, new LinearLayout.LayoutParams(tw, U.WRAP));
            tx.addView(s, lp(tw, U.WRAP, 0, 3, 0, 0));
            p.addView(tx, lp(tw, U.WRAP, 10, 0, 0, 0));
            if (it.pkg != null) {
                try {
                    Drawable appIcon = getApplicationContext().getPackageManager().getApplicationIcon(it.pkg);
                    ImageView badge = V.image(this, ImageView.ScaleType.FIT_CENTER);
                    badge.setImageDrawable(appIcon);
                    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(V.dp(19), V.dp(19));
                    bp.leftMargin = V.dp(8);
                    p.addView(badge, bp);
                    badge.setContentDescription(Apps.label(getApplicationContext(), it.pkg));
                } catch (Throwable ignored) {}
            }
            final float r = 27;
            p.setOnFocusChangeListener((v, has) -> {
                V.stylePill(p, has, r, null);
                if (has) {
                    cwCount.setText(cwItems.size() > 1 ? (idx + 1) + " of " + cwItems.size() : "");
                    showItem(it, "Continue");
                }
            });
            p.setOnClickListener(v -> ContinueWatchlist.open(this, it));
            p.setOnLongClickListener(v -> { continueMenu(it); return true; });
            addToRow(cwRow, p);
        }
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        cwTonight.setText((hour >= 17 || hour < 3) && queued >= 10 ? "·  Tonight · about " + ContinueWatchlist.duration(queued * 60000L) + " to catch up" : "");
    }

    private String remainingLine(ContinueWatchlist.Item it) {
        if (it.durationMs <= 0) return it.meta();
        long left = Math.max(0, it.durationMs - it.positionMs);
        return ContinueWatchlist.duration(left) + " left";
    }

    private boolean cwHidden(ContinueWatchlist.Item it) {
        return prefs.getStringSet("cw_hidden", Collections.emptySet()).contains(it.key());
    }

    private void continueMenu(final ContinueWatchlist.Item it) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(it.title)
                .setItems(new String[] {"Remove from Home"}, (d, which) -> {
                    Set<String> hidden = new HashSet<>(prefs.getStringSet("cw_hidden", Collections.emptySet()));
                    hidden.add(it.key());
                    prefs.edit().putStringSet("cw_hidden", hidden).apply();
                    fillContinue();
                    if (cwRow.getChildCount() > 0) {
                        View f = cwRow.getChildAt(0);
                        f.post(f::requestFocus);
                    } else if (svcRow.getChildCount() > 0) {
                        View f = svcRow.getChildAt(0);
                        f.post(f::requestFocus);
                    }
                })
                .show();
    }

    private static String ambientMetaLine(ContinueWatchlist.Item it) {
        if (it == null) return "";
        List<String> parts = new ArrayList<>();
        if (!TextUtils.isEmpty(it.year)) parts.add(it.year);
        if (!TextUtils.isEmpty(it.genre)) parts.add(it.genre);
        if (parts.isEmpty() && !TextUtils.isEmpty(it.episode)) parts.add(it.episode);
        return TextUtils.join("  ·  ", parts);
    }

    private void showItem(ContinueWatchlist.Item it, String label) {
        String line = !TextUtils.isEmpty(it.episode) ? it.episode : it.meta();
        String remaining = null;
        if (it.durationMs > 0) {
            long left = Math.max(0, it.durationMs - it.positionMs);
            Calendar c = Calendar.getInstance();
            c.add(Calendar.MILLISECOND, (int) left);
            remaining = ContinueWatchlist.duration(left) + " left · done by " + DateFormat.getTimeFormat(this).format(c.getTime());
        }
        String logo = it.logo;
        String heroLabel = label;
        if ("Continue".equals(label) && it.pkg != null) {
            String appName = Apps.label(getApplicationContext(), it.pkg);
            if (!TextUtils.isEmpty(appName)) {
                heroLabel = it.isNuvio() ? "Continue" : "Continue on " + appName;
            }
        }
        String ambLine = ambientMetaLine(it);
        if (ambientLine != null) {
            ambientLine.setText(ambLine);
            U.gone(ambientLine, TextUtils.isEmpty(ambLine));
        }
        setHero(it.key(), heroLabel, it.title, logo, line, it.progress(), remaining, Img.sized(it.art(), "w1280"));
        if (TextUtils.isEmpty(it.year) || TextUtils.isEmpty(it.genre) || it.tmdbId <= 0
                || (TextUtils.isEmpty(logo) && it.tmdbId > 0)) {
            final Object k = it.key();
            U.IO.execute(() -> {
                boolean metaChanged = Streaming.tmdbFillMeta(getApplicationContext(), it);
                String l = TextUtils.isEmpty(it.logo) && it.tmdbId > 0 ? Streaming.tmdbLogo(getApplicationContext(), it) : null;
                if (metaChanged || l != null) U.MAIN.post(() -> {
                    if (l != null) it.logo = l;
                    if (!k.equals(heroKey)) return;
                    if (metaChanged) {
                        String updated = ambientMetaLine(it);
                        if (ambientLine != null) {
                            ambientLine.setText(updated);
                            U.gone(ambientLine, TextUtils.isEmpty(updated));
                        }
                        if (TextUtils.isEmpty(it.episode)) {
                            String hl = it.meta();
                            heroLine.setText(hl);
                            U.gone(heroLine, TextUtils.isEmpty(hl));
                        }
                    }
                    if (l != null) Img.load(this, l, V.dp(420), bm -> {
                        if (bm != null && k.equals(heroKey)) {
                            heroLogo.setImageBitmap(bm);
                            heroLogo.setVisibility(View.VISIBLE);
                            heroTitle.setVisibility(View.GONE);
                            if (ambientLogo != null && ambientTitle != null) {
                                ambientLogo.setImageBitmap(bm);
                                ambientLogo.setVisibility(View.VISIBLE);
                                ambientTitle.setVisibility(View.GONE);
                            }
                        }
                    });
                });
            });
        }
    }

    // --- streaming services (Nuvio Personalized folders)

    private void fillServices() {
        stopGif();
        svcRow.removeAllViews();
        int th = V.dp(63), tw = V.dp(112);
        for (final String key : serviceOrder()) {
            if ("live".equals(key)) { addLiveTile(tw, th); continue; }
            final Streaming.Service sv = Streaming.find(key);
            final FrameLayout t = new FrameLayout(this);
            t.setFocusable(true);
            t.setFocusableInTouchMode(true);
            t.setLayoutParams(new LinearLayout.LayoutParams(tw, th));
            V.round(t, 12);
            t.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {U.mix(sv.color, 0xFF000000, 0.55f), 0xFF08090C}));
            final TextView name = V.text(this, sv.name, 12, 800, V.TEXT);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            t.addView(name, U.flp(U.MATCH, U.WRAP, Gravity.CENTER, 4, 0, 4, 0));
            final ImageView cover = V.image(this, ImageView.ScaleType.CENTER_CROP);
            t.addView(cover, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            Img.load(this, sv.cover, tw, b -> { if (b != null) { cover.setImageBitmap(b); name.setVisibility(View.GONE); } });
            final ImageView gif = V.image(this, ImageView.ScaleType.CENTER_CROP);
            gif.setAlpha(0f);
            t.addView(gif, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            final View ring = new View(this);
            GradientDrawable rg = V.shape(0, 11, 0);
            rg.setStroke(V.dp(2), V.accent());
            ring.setBackground(new android.graphics.drawable.InsetDrawable(rg, V.dp(1)));
            ring.setAlpha(0f);
            t.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            t.setTag(sv.key);
            t.setContentDescription(sv.name);
            t.setOnFocusChangeListener((v, has) -> {
                focusTile(t, ring, has);
                if (has) {
                    playGif(t, gif, Streaming.gif(sv.key), tw, th);
                    int player = prefs.getInt("open_player", 0);
                    String streamingOn = player == 1 ? "Streaming on Stremio" : "Streaming on Nuvio";
                    setHero("svc:" + sv.key, streamingOn, sv.name, sv.logo,
                            "Top 10 movies · Popular series · New releases", 0, null, sv.hero);
                } else if (gifHost == t) {
                    stopGif();
                }
            });
            t.setOnClickListener(v -> openService(sv.key));
            t.setOnLongClickListener(v -> { startReorder("svc", sv.key); return true; });
            t.setOnKeyListener((v, code, e) -> handleReorderKey(code, e, "svc", sv.key));
            addToRow(svcRow, t);
        }
    }

    private void addLiveTile(int tw, int th) {
        final FrameLayout t = new FrameLayout(this);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setLayoutParams(new LinearLayout.LayoutParams(tw, th));
        V.round(t, 12);
        t.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xFF7A1420, 0xFF1A0A0E}));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        col.setPadding(V.dp(14), 0, V.dp(10), 0);
        TextView dot = V.caps(this, "● Live", 8.5f, 0xFFFF6B6B);
        dot.setSingleLine(true);
        col.addView(dot, new LinearLayout.LayoutParams(-2, -2));
        TextView name = V.text(this, "TV Guide", 13, 800, V.TEXT);
        name.setSingleLine(true);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.topMargin = V.dp(2);
        col.addView(name, np);
        t.addView(col, new FrameLayout.LayoutParams(tw, th, Gravity.CENTER));
        final View ring = new View(this);
        GradientDrawable rg = V.shape(0, 11, 0);
        rg.setStroke(V.dp(2), V.accent());
        ring.setBackground(new android.graphics.drawable.InsetDrawable(rg, V.dp(1)));
        ring.setAlpha(0f);
        t.addView(ring, new FrameLayout.LayoutParams(-1, -1));
        t.setTag("live");
        t.setContentDescription("Live TV guide");
        t.setOnFocusChangeListener((v, has) -> {
            focusTile(t, ring, has);
            if (has) {
                stopGif();
                setHero("svc:live", "Live TV", "TV Guide", null,
                        "Channels with a full TV guide · watch here or in Nuvio", 0, null, null);
            }
        });
        t.setOnClickListener(v -> startActivity(new Intent(this, GuideActivity.class)));
        t.setOnLongClickListener(v -> { startReorder("svc", "live"); return true; });
        t.setOnKeyListener((v, code, e) -> handleReorderKey(code, e, "svc", "live"));
        addToRow(svcRow, t);
    }

    private void playGif(final View host, final ImageView target, String url, int w, int h) {
        stopGif();
        gifHost = host;
        if (url == null) return;
        Anim.load(this, url, w, h, d -> {
            if (gifHost != host || !host.hasFocus() || d == null) return;
            target.setImageDrawable(d);
            if (d instanceof AnimatedImageDrawable) { gifPlaying = (AnimatedImageDrawable) d; gifPlaying.start(); }
            target.animate().alpha(1f).setDuration(220).start();
        });
    }

    private void stopGif() {
        if (gifPlaying != null) { try { gifPlaying.stop(); } catch (Throwable ignored) {} gifPlaying = null; }
        if (gifHost != null) {
            View g = ((ViewGroup) gifHost).getChildAt(2);
            if (g instanceof ImageView) { g.animate().alpha(0f).setDuration(150).start(); final ImageView gi = (ImageView) g; g.postDelayed(() -> { if (gifHost == null || gifHost != gi.getParent()) gi.setImageDrawable(null); }, 200); }
        }
        gifHost = null;
    }

    private void openService(String key) {
        Streaming.Service s = Streaming.find(key);
        if (!Streaming.canBrowse(this, s)) { Apps.launchPackage(this, U.NUVIO); return; }
        startActivity(new Intent(this, ServiceActivity.class).putExtra("service", key));
    }

    // --- apps (pinned) + All apps

    private void fillApps() {
        appsRow.removeAllViews();
        int th = V.dp(63), tw = V.dp(112);
        for (final Apps.App a : pinned()) {
            final FrameLayout t = new FrameLayout(this);
            t.setFocusable(true);
            t.setFocusableInTouchMode(true);
            t.setLayoutParams(new LinearLayout.LayoutParams(tw, th));
            V.round(t, 12);
            if (a.banner != null) {
                t.setBackgroundColor(0xFF1A1C22);
                ImageView iv = V.image(this, ImageView.ScaleType.CENTER_CROP);
                iv.setImageDrawable(a.banner);
                t.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            } else {
                t.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[] {U.mix(a.color, 0xFFFFFFFF, 0.1f), U.mix(a.color, 0xFF000000, 0.5f)}));
                ImageView iv = V.image(this, ImageView.ScaleType.FIT_CENTER);
                iv.setImageDrawable(a.icon);
                int is = Math.round(th * 0.42f);
                t.addView(iv, U.flp(is, is, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, th * 0.14f / U.k, 0, 0));
                TextView name = V.text(this, a.label, 9.5f, 600, V.TEXT);
                name.setGravity(Gravity.CENTER);
                V.ellipsize(name);
                t.addView(name, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 5, 0, 5, 7));
            }
            tileFocus(t);
            t.setTag(a.pkg);
            t.setContentDescription(a.label);
            t.setOnClickListener(v -> Apps.launch(this, a));
            t.setOnLongClickListener(v -> { appMenu(a); return true; });
            t.setOnKeyListener((v, code, e) -> handleReorderKey(code, e, "apps", a.pkg));
            addToRow(appsRow, t);
        }
        final FrameLayout all = new FrameLayout(this);
        all.setFocusable(true);
        all.setFocusableInTouchMode(true);
        all.setLayoutParams(new LinearLayout.LayoutParams(tw, th));
        V.round(all, 12);
        if (V.isGlass()) V.ensurePanel(all, 12, 0x2A10131C, V.GLASS, V.LINE);
        else all.setBackground(V.shape(V.GLASS, 12, V.LINE));
        LinearLayout allBox = U.row(this);
        allBox.setGravity(Gravity.CENTER);
        Icon g = new Icon(this, Icon.GRID4);
        g.setColor(V.accent());
        int is = V.dp(26);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(is, is);
        gp.rightMargin = V.dp(9);
        allBox.addView(g, gp);
        TextView allName = V.text(this, "All apps", 9.5f, 600, V.TEXT);
        allBox.addView(allName, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        all.addView(allBox, new FrameLayout.LayoutParams(U.WRAP, U.WRAP, Gravity.CENTER));
        tileFocus(all);
        all.setContentDescription("All apps");
        all.setOnClickListener(v -> startActivity(new Intent(this, AllAppsActivity.class)));
        all.setOnLongClickListener(v -> { showHiddenApps(); return true; });
        addToRow(appsRow, all);
    }

    private void tileFocus(final FrameLayout t) { tileFocus(t, 12, null, null); }

    private void tileFocus(final FrameLayout t, final Runnable onFocus) { tileFocus(t, 12, onFocus, null); }

    /** Ring sits 1 dp inside the tile, so its corner radius is one dp smaller than the tile's. */
    private void tileFocus(final FrameLayout t, final float radiusDp,
                           final Runnable onFocus, final Runnable onBlur) {
        final View ring = new View(this);
        GradientDrawable rg = V.shape(0, Math.max(0f, radiusDp - 1f), 0);
        rg.setStroke(V.dp(2), V.accent());
        ring.setBackground(new android.graphics.drawable.InsetDrawable(rg, V.dp(1)));
        ring.setAlpha(0f);
        t.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        t.setOnFocusChangeListener((v, has) -> {
            focusTile(t, ring, has);
            if (has && onFocus != null) onFocus.run();
            else if (!has && onBlur != null) onBlur.run();
        });
    }

    private void focusTile(View t, View ring, boolean has) {
        if (V.isGlass()) {
            Glass.Panel gp = V.panelOf(t);
            if (gp != null) gp.setLit(has);
        }
        t.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f)
                .setDuration(170).setInterpolator(new DecelerateInterpolator()).start();
        ring.animate().alpha(has ? 1f : 0f).setDuration(150).start();
    }

    private boolean homeHidden(Apps.App a) {
        return prefs.getBoolean("home_hide_" + a.pkg, false);
    }

    private List<Apps.App> hiddenFromHome() {
        List<Apps.App> out = new ArrayList<>();
        if (apps != null) for (Apps.App a : apps) if (homeHidden(a)) out.add(a);
        return out;
    }

    private void appMenu(final Apps.App a) {
        final List<Apps.App> hidden = hiddenFromHome();
        String[] items = hidden.isEmpty()
                ? new String[] {"Hide from Home", "Reorder apps", "App info"}
                : new String[] {"Hide from Home", "Reorder apps", "Show hidden apps (" + hidden.size() + ")", "App info"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(a.label)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        prefs.edit().putBoolean("home_hide_" + a.pkg, true).apply();
                        fillApps();
                        focusFirstApp();
                    } else if (which == 1) {
                        startReorder("apps", a.pkg);
                    } else if (!hidden.isEmpty() && which == 2) {
                        showHiddenApps();
                    } else {
                        Apps.start(this, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)));
                    }
                })
                .show();
    }

    private void showHiddenApps() {
        final List<Apps.App> hidden = hiddenFromHome();
        if (hidden.isEmpty()) {
            Toast.makeText(this, "No hidden apps", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[hidden.size()];
        for (int i = 0; i < hidden.size(); i++) labels[i] = hidden.get(i).label;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Show on Home")
                .setItems(labels, (d, which) -> {
                    Apps.App a = hidden.get(which);
                    prefs.edit().remove("home_hide_" + a.pkg).apply();
                    fillApps();
                    focusTagged(appsRow, a.pkg);
                })
                .show();
    }

    private void focusFirstApp() {
        if (appsRow.getChildCount() == 0) return;
        View f = appsRow.getChildAt(0);
        f.post(f::requestFocus);
    }

    /** Pinned apps: your own pins first, otherwise your most-used apps (Nuvio always first). */
    private List<Apps.App> pinned() {
        List<Apps.App> raw = new ArrayList<>();
        for (Apps.App a : apps) if (prefs.getBoolean("pin_" + a.pkg, false) && !homeHidden(a)) raw.add(a);
        if (raw.size() < 3) {
            for (Apps.App a : Apps.favourites(this, apps, 7)) {
                if (raw.size() >= 7) break;
                if (!raw.contains(a) && !homeHidden(a)) raw.add(a);
            }
        }
        String saved = prefs.getString("apps_order", "");
        if (TextUtils.isEmpty(saved)) return raw;
        List<Apps.App> out = new ArrayList<>();
        for (String pkg : saved.split(",")) {
            for (Apps.App a : raw) {
                if (pkg.equals(a.pkg) && !out.contains(a)) { out.add(a); break; }
            }
        }
        for (Apps.App a : raw) if (!out.contains(a)) out.add(a);
        return out;
    }

    // --- row ordering (long press a tile, move with left/right, OK or Back to finish)

    private List<String> serviceOrder() {
        List<String> def = new ArrayList<>();
        def.add("live");
        for (Streaming.Service sv : Streaming.ALL) def.add(sv.key);
        String saved = prefs.getString("svc_order", "");
        if (TextUtils.isEmpty(saved)) return def;
        List<String> out = new ArrayList<>();
        for (String key : saved.split(",")) {
            if (def.contains(key) && !out.contains(key)) out.add(key);
        }
        for (String key : def) if (!out.contains(key)) out.add(key);
        return out;
    }

    private List<String> appKeys() {
        List<String> out = new ArrayList<>();
        for (Apps.App a : pinned()) out.add(a.pkg);
        return out;
    }

    private void moveItem(String kind, String key, int dir) {
        List<String> order = "svc".equals(kind) ? serviceOrder() : appKeys();
        int i = order.indexOf(key), j = i + dir;
        if (i < 0 || j < 0 || j >= order.size()) return;
        Collections.swap(order, i, j);
        prefs.edit().putString("svc".equals(kind) ? "svc_order" : "apps_order", TextUtils.join(",", order)).apply();
        if ("svc".equals(kind)) fillServices(); else fillApps();
        focusTagged("svc".equals(kind) ? svcRow : appsRow, key);
    }

    private void focusTagged(LinearLayout row, String key) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View c = row.getChildAt(i);
            if (key.equals(c.getTag())) {
                if (!c.requestFocus()) c.post(c::requestFocus);
                return;
            }
        }
    }

    private void startReorder(String kind, String key) {
        reorderKind = kind;
        reorderKey = key;
        reorderCenterDown = false;
        String hint = "Reorder with ◀ ▶ · OK to finish";
        if ("svc".equals(kind) && svcExtra != null) svcExtra.setText(hint);
        else if ("apps".equals(kind) && appsExtra != null) appsExtra.setText(hint);
    }

    private void endReorder() {
        reorderKind = null;
        reorderKey = null;
        reorderCenterDown = false;
        if (svcExtra != null) {
            int player = prefs.getInt("open_player", 0);
            svcExtra.setText(player == 1 ? "on Stremio" : "on Nuvio");
        }
        if (appsExtra != null) appsExtra.setText("");
    }

    private boolean handleReorderKey(int code, KeyEvent e, String kind, String key) {
        if (!kind.equals(reorderKind)) return false;
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) moveItem(kind, key, code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) reorderCenterDown = true;
            } else if (e.getAction() == KeyEvent.ACTION_UP && reorderCenterDown) {
                endReorder();
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) endReorder();
            return false;
        }
        return false;
    }

    // ================================================================== data

    private void loadApps() {
        U.IO.execute(() -> {
            final List<Apps.App> list = Apps.load(getApplicationContext());
            U.MAIN.post(() -> { apps = list; fillRows(); });
        });
    }

    private void loadNuvio() {
        nuvioAt = System.currentTimeMillis();
        final boolean fill = prefs.getBoolean(U.P_HERO_FILL, true);
        U.IO.execute(() -> {
            final ContinueWatchlist.Result r = ContinueWatchlist.load(getApplicationContext(), fill);
            U.MAIN.post(() -> {
                nuvio = r;
                View f = getCurrentFocus();
                boolean onCw = f != null && f.getParent() == cwRow;
                fillContinue();
                defaultFocusId = cwRow.getChildCount() > 0 ? cwRow.getChildAt(0).getId()
                        : svcRow.getChildCount() > 0 ? svcRow.getChildAt(0).getId() : defaultFocusId;
                if (onCw || getCurrentFocus() == null) focusDefault();
            });
        });
    }

    private void loadWeather() {
        if (!prefs.getBoolean("weather", true)) {
            weatherIcon.setVisibility(View.GONE);
            weatherText.setText("");
            if (effect != null) effect.setWeatherCode(-1);
            return;
        }
        if (effect != null) effect.setWeatherCode(prefs.getInt("wx_code", -1));
        U.IO.execute(() -> {
            try {
                double lat = Double.longBitsToDouble(prefs.getLong("wx_lat", Double.doubleToLongBits(Double.NaN)));
                double lon = Double.longBitsToDouble(prefs.getLong("wx_lon", Double.doubleToLongBits(Double.NaN)));
                if (Double.isNaN(lat)) {
                    JSONObject loc = new JSONObject(Http.get("https://ipapi.co/json/"));
                    lat = loc.getDouble("latitude");
                    lon = loc.getDouble("longitude");
                    prefs.edit().putLong("wx_lat", Double.doubleToLongBits(lat)).putLong("wx_lon", Double.doubleToLongBits(lon))
                            .putString("wx_city", loc.optString("city")).apply();
                }
                JSONObject w = new JSONObject(Http.get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                        + "&current=temperature_2m,weather_code,is_day")).getJSONObject("current");
                final int temp = (int) Math.round(w.getDouble("temperature_2m"));
                final int code = w.optInt("weather_code");
                final boolean day = w.optInt("is_day", 1) == 1;
                prefs.edit().putInt("wx_code", code).apply();
                U.MAIN.post(() -> {
                    weatherIcon.setType(code >= 51 ? Icon.RAIN : code >= 2 ? Icon.CLOUD : day ? Icon.SUN : Icon.MOON);
                    weatherIcon.setVisibility(View.VISIBLE);
                    weatherText.setText(temp + "°");
                    if (effect != null) effect.setWeatherCode(code);
                });
            } catch (Throwable ignored) {}
        });
    }

    // ================================================================== background

    private void applyHomeEffect() {
        if (effect != null) {
            effect.pause();
            root.removeView(effect);
            effect = null;
        }
        int mode = prefs.getInt(U.P_EFFECT, HomeEffect.OFF);
        if (mode == HomeEffect.OFF) return;
        effect = new HomeEffect(this);
        effect.setMode(mode);
        effect.setWeatherCode(prefs.getInt("wx_code", -1));
        root.addView(effect, 2, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        if (started) effect.resume();
    }

    private void configurePlayer() {
        if (player == null) return;
        player.configure(Scene.rotation(this), prefs.getInt(U.P_SCENE_SECS, 30),
                prefs.getBoolean(U.P_LIFT, true), prefs.getBoolean(U.P_SOUND, false));
    }

    private void startBackground() {
        if (player != null) {
            if (player.count() == 0) configurePlayer();
            player.start(coldStart && prefs.getBoolean(U.P_START_MARS, true));
            coldStart = false;
        }
        if (wall != null) wall.resume();
        loadNuvio();
    }

    // ================================================================== ambient

    private void enterAmbient() {
        if (ambient) return;
        ambient = true;
        stopGif();
        cancelTrailer();
        ui.animate().cancel();
        ui.animate().alpha(0f).setDuration(900).withLayer().start();
        shade.animate().alpha(0.35f).setDuration(900).start();
        if (ambientCaption != null) {
            ambientCaption.setVisibility(View.VISIBLE);
            ambientCaption.animate().cancel();
            ambientCaption.animate().alpha(1f).setDuration(900).start();
        }
        if (player != null) player.animateLift(0f);
        startAmbientCycle();
    }

    private void exitAmbient(boolean animate) {
        ambient = false;
        int d = animate ? 420 : 0;
        ui.animate().cancel();
        ui.animate().alpha(1f).setDuration(d).withLayer().start();
        if (ambientCaption != null) {
            ambientCaption.animate().cancel();
            if (d > 0) {
                ambientCaption.animate().alpha(0f).setDuration(d)
                        .withEndAction(() -> { if (!ambient && ambientCaption != null) ambientCaption.setVisibility(View.GONE); })
                        .start();
            } else {
                ambientCaption.setAlpha(0f);
                ambientCaption.setVisibility(View.GONE);
            }
        }
        hero.setAlpha(1f);
        shade.animate().alpha(1f).setDuration(d).start();
        if (player != null) player.animateLift(1f);
        stopAmbientCycle();
        if (getCurrentFocus() == null) focusDefault();
    }

    // In ambient mode the full-screen poster cycles through the Continue
    // Watching list every U.P_AMBIENT_CYCLE seconds.

    private void startAmbientCycle() {
        stopAmbientCycle();
        int secs = prefs.getInt(U.P_AMBIENT_CYCLE, 30);
        if (secs <= 0 || cwItems.isEmpty()) return;
        ambientCycleIdx = 0;
        showItem(cwItems.get(0), "Continue");
        U.MAIN.postDelayed(ambientCycleTick, secs * 1000);
    }

    private final Runnable ambientCycleTick = new Runnable() {
        @Override public void run() {
            int secs = prefs.getInt(U.P_AMBIENT_CYCLE, 30);
            if (cwItems.isEmpty()) return;
            ambientCycleIdx = (ambientCycleIdx + 1) % cwItems.size();
            showItem(cwItems.get(ambientCycleIdx), "Continue");
            if (secs > 0) U.MAIN.postDelayed(this, secs * 1000);
        }
    };

    private void stopAmbientCycle() {
        U.MAIN.removeCallbacks(ambientCycleTick);
    }

    // ================================================================== top bar data

    private void updateClock() {
        Date now = new Date();
        if (clock != null) clock.setText(DateFormat.getTimeFormat(this).format(now));
        if (panelClock != null && panel != null && panel.getAlpha() > 0.5f) {
            panelClock.setText(DateFormat.getTimeFormat(this).format(now));
            panelDate.setText(DateFormat.format("EEEE, d MMMM", now).toString());
        }
    }

    private boolean nextDnsOn() {
        try {
            String m = Settings.Global.getString(getContentResolver(), "private_dns_mode");
            String h = Settings.Global.getString(getContentResolver(), "private_dns_specifier");
            return "hostname".equals(m) && h != null && h.length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private void updatePrivacy() {
        boolean on = nextDnsOn();
        privacyIcon.setType(on ? Icon.SHIELD : Icon.SHIELD_OFF);
        NextDnsStats.Stats st = NextDnsStats.cached();
        String count = st != null && st.error == null ? " \u00b7 " + java.text.NumberFormat.getIntegerInstance().format(st.blocked) + " blocked" : "";
        privacyText.setText(on ? "No ads \u00b7 No tracking" + count : "Ad blocking off");
    }

    private String privacyMessage() {
        if (!nextDnsOn()) return "Ad and tracker blocking is off.";
        String h = Settings.Global.getString(getContentResolver(), "private_dns_specifier");
        return "Encrypted DNS through " + (h != null && h.contains("nextdns") ? "NextDNS" : h) + ": ads and trackers are blocked before they load.";
    }

    /** Runs only from the Home shield button after the user confirms the requested change. */
    private void toggleAdBlocking() {
        final boolean currentlyOn = nextDnsOn();
        final String profile = NextDnsStats.profile(getApplicationContext()).trim();
        if (!currentlyOn && (TextUtils.isEmpty(profile) || !profile.matches("[A-Za-z0-9]+"))) {
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Set up ad blocking")
                    .setMessage("Add your NextDNS profile ID in MoraTV settings before turning ad and tracker blocking on.")
                    .setPositiveButton("Open settings", (d, w) -> startActivity(new Intent(this, SettingsActivity.class)))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(currentlyOn ? "Turn off ad & tracker blocking?" : "Turn on ad & tracker blocking?")
                .setMessage(currentlyOn
                        ? "The projector goes back to its normal DNS. Ads and trackers will load again."
                        : "Lookups will be encrypted and filtered by your NextDNS profile.")
                .setPositiveButton(currentlyOn ? "Turn off" : "Turn on", (d, w) -> {
                    Toast.makeText(this, "Updating ad blocking…", Toast.LENGTH_SHORT).show();
                    final String command = currentlyOn
                            ? "settings delete global private_dns_mode && settings delete global private_dns_specifier && echo MORATV_BLOCKING_OK"
                            : "settings put global private_dns_specifier " + profile + ".dns.nextdns.io"
                                    + " && settings put global private_dns_mode hostname && echo MORATV_BLOCKING_OK";
                    U.IO.execute(() -> {
                        final String output = AdbLocal.exec(getApplicationContext(), command);
                        U.MAIN.post(() -> {
                            if (output != null && output.contains("MORATV_BLOCKING_OK")) {
                                updatePrivacy();
                                Toast.makeText(HomeActivity.this,
                                        currentlyOn ? "Ad blocking turned off" : "Ad blocking turned on",
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(HomeActivity.this, inAppAdbFailureMessage(), Toast.LENGTH_LONG).show();
                            }
                        });
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateNetwork() {
        if (wifiIcon == null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            if (nc == null) { wifiIcon.setType(Icon.WIFI_OFF); return; }
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) { wifiIcon.setType(Icon.ETHERNET); return; }
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            WifiInfo wi = wm.getConnectionInfo();
            int level = wi == null ? 0 : WifiManager.calculateSignalLevel(wi.getRssi(), 5);
            wifiIcon.setType(Icon.WIFI);
            wifiIcon.setLevel(Math.max(1, level));
        } catch (Throwable t) {
            wifiIcon.setType(Icon.WIFI);
        }
    }

    private void registerReceivers() {
        if (receiversOn) return;
        receiversOn = true;
        IntentFilter tf = new IntentFilter();
        tf.addAction(Intent.ACTION_TIME_TICK);
        tf.addAction(Intent.ACTION_TIME_CHANGED);
        tf.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(timeRx, tf);
        IntentFilter pf = new IntentFilter();
        pf.addAction(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addDataScheme("package");
        registerReceiver(pkgRx, pf);
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            netCb = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) { U.MAIN.post(HomeActivity.this::updateNetwork); }
                @Override public void onLost(Network network) { U.MAIN.post(HomeActivity.this::updateNetwork); }
                @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities c) { U.MAIN.post(HomeActivity.this::updateNetwork); }
            };
            cm.registerDefaultNetworkCallback(netCb);
        } catch (Throwable ignored) {}
    }

    private void unregisterReceivers() {
        if (!receiversOn) return;
        receiversOn = false;
        try { unregisterReceiver(timeRx); } catch (Throwable ignored) {}
        try { unregisterReceiver(pkgRx); } catch (Throwable ignored) {}
        try { if (netCb != null) ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(netCb); } catch (Throwable ignored) {}
        netCb = null;
    }

    // ================================================================== actions

    private void openSetting(String action) {
        if (!Apps.start(this, new Intent(action))) Apps.start(this, new Intent(Settings.ACTION_SETTINGS));
    }

    private void openProjectorSettings() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(new ComponentName("com.android.tv.settings", "com.android.tv.settings.MainSettings"));
        if (!Apps.start(this, i)) openSetting(Settings.ACTION_SETTINGS);
    }

    private void openHdmi() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(new ComponentName("com.xgimi.xhplayer", "com.xgimi.xhplayer.InputActivity"));
        if (Apps.start(this, i)) return;
        try {
            TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
            if (tim != null) for (TvInputInfo info : tim.getTvInputList()) {
                if (info.isPassthroughInput() && info.getType() == TvInputInfo.TYPE_HDMI) {
                    if (Apps.start(this, new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(info.getId())))) return;
                }
            }
        } catch (Throwable ignored) {}
        Toast.makeText(this, "Couldn't open the HDMI input", Toast.LENGTH_SHORT).show();
    }

    /**
     * Rows scroll so the focused card always sits at the left margin (like Google TV / Apple TV),
     * so nothing is ever pushed against the screen edge where the focus ring and scale get clipped.
     */
    /**
     * The scroller below Continue Watching. It clips the canvas to its own bounds while
     * drawing, so scrolled rows are cut off at the viewport edge and can never draw over
     * the fixed Continue Watching row above, whatever the ancestors' clipping settings are.
     */
    static final class RowScroller extends ScrollView {
        // Instant snapping avoids two focus-driven smooth scrolls fighting each other and stuttering.
        RowScroller(Context c) { super(c); setSmoothScrollingEnabled(false); }
        @Override protected void dispatchDraw(Canvas canvas) {
            // At dispatchDraw the canvas origin sits at the scrolled content's top-left,
            // so the viewport in these coordinates is offset by the scroll position.
            canvas.save();
            canvas.clipRect(getScrollX(), getScrollY(),
                    getScrollX() + getWidth(), getScrollY() + getHeight());
            super.dispatchDraw(canvas);
            canvas.restore();
        }
        @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect r) {
            if (getChildCount() == 0 || !(getChildAt(0) instanceof ViewGroup)) {
                return super.computeScrollDeltaToGetChildRectOnScreen(r);
            }
            ViewGroup content = (ViewGroup) getChildAt(0);
            int cy = r.centerY();
            for (int i = 0; i < content.getChildCount(); i++) {
                View child = content.getChildAt(i);
                if (!(child instanceof LinearLayout) || child.getVisibility() == View.GONE) continue;
                if (cy < child.getTop() || cy > child.getBottom()) continue;
                Object tag = child.getTag();
                if (tag instanceof String && ((String) tag).startsWith("addoncat:")) {
                    // Snap the entire addon block (header + poster + focus padding) to the top
                    // so the previous row doesn't peek in and the bottom focus ring isn't clipped.
                    int max = Math.max(0, content.getHeight() - getHeight());
                    int target = Math.max(0, Math.min(max, child.getTop() - content.getPaddingTop()));
                    return target - getScrollY();
                }
                break;
            }
            android.graphics.Rect padded = new android.graphics.Rect(r);
            padded.top = Math.max(0, padded.top - V.dp(6));
            padded.bottom = Math.min(content.getHeight(), padded.bottom + V.dp(8));
            return super.computeScrollDeltaToGetChildRectOnScreen(padded);
        }
    }

    static final class AnchoredRow extends HorizontalScrollView {
        AnchoredRow(Context c) { super(c); setSmoothScrollingEnabled(true); }
        @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect r) {
            if (getChildCount() == 0) return 0;
            int max = Math.max(0, getChildAt(0).getWidth() - getWidth());
            int target = Math.max(0, Math.min(max, r.left - V.dp(EDGE)));
            return target - getScrollX();
        }
    }

    private String currentVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "";
        }
    }

    private boolean isUpdateAvailable() {
        return prefs.getBoolean("update_available", false)
                && Updater.isNewerVersion(prefs.getString("pending_version", ""), currentVersion());
    }

    private void checkBackgroundUpdate() {
        if (updateChecking) return;
        updateChecking = true;
        U.IO.execute(() -> {
            String remoteVersion = "1.0.4-beta";
            String downloadUrl = "https://github.com/andreasmasieh/MoraTV/releases/download/v1.0.4-beta/MoraTV-1.0.4-beta.apk";
            String releaseNotes = "Performance improvements, bug fixes, and enhanced stability.";
            try {
                String json = Http.get("https://api.github.com/repos/andreasmasieh/MoraTV/releases?per_page=5");
                JSONArray releases = new JSONArray(json);
                if (releases.length() > 0) {
                    JSONObject obj = releases.getJSONObject(0);
                    String tag = obj.optString("tag_name", "").replaceAll("^v", "");
                    if (!TextUtils.isEmpty(tag)) {
                        remoteVersion = tag;
                        releaseNotes = obj.optString("body", releaseNotes);
                        downloadUrl = null;
                        JSONArray assets = obj.optJSONArray("assets");
                        if (assets != null) {
                            for (int i = 0; i < assets.length(); i++) {
                                JSONObject asset = assets.getJSONObject(i);
                                if (asset.optString("name", "").endsWith(".apk")) {
                                    downloadUrl = asset.optString("browser_download_url", "");
                                    break;
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}

            final String ver = remoteVersion;
            final String url = downloadUrl;
            final String notes = releaseNotes;
            U.MAIN.post(() -> {
                updateChecking = false;
                boolean available = !TextUtils.isEmpty(ver) && !TextUtils.isEmpty(url)
                        && Updater.isNewerVersion(ver, currentVersion());
                SharedPreferences.Editor ed = prefs.edit().putBoolean("update_available", available);
                if (available) {
                    ed.putString("pending_version", ver)
                      .putString("pending_url", url)
                      .putString("pending_notes", notes);
                }
                ed.apply();
                if (updatePill != null) updatePill.setVisibility(available ? View.VISIBLE : View.GONE);
            });
        });
    }
}
