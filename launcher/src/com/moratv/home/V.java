package com.moratv.home;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * Design tokens and building blocks in the style of Veil (github.com/trbrnt/Veil): calm dark base,
 * artwork-led accent, Manrope type, glass pills that fill with the accent when focused.
 * Sizes are in Veil's dp: the UI is drawn for 1920x1080 at 2 px per dp.
 *
 * Two looks are available: Classic, and Frosted Glass with strongly blurred, translucent panels.
 */
final class V {
    private V() {}

    static int BG = 0xFF17131F;
    static final int TEXT = 0xFFF4F5F7;
    static final int INK = 0xFF111318;
    static final int GLASS = 0x14FFFFFF;
    static final int GLASS_STRONG = 0x1FFFFFFF;
    static final int LINE = 0x29FFFFFF;

    // Keyed view tags (application resource id range, so they never clash with String tags).
    static final int R_DIM = 0x7f0f0101;
    static final int R_GLASS = 0x7f0f0102;
    static final int R_ORIG = 0x7f0f0103;
    static final int R_STYLE = 0x7f0f0104;

    /** Accents: id, name, background, accent. "haze" is the first-install house accent. */
    static final String[][] ACCENTS = {
            {"ember", "Ember", "#1B1411", "#FFA45C"},
            {"veil", "Veil", "#15171C", "#D9FF6B"},
            {"aurora", "Aurora", "#0E1621", "#5EF0C2"},
            {"haze", "Haze", "#17131F", "#C9B8FF"},
            {"glacier", "Glacier", "#0F1820", "#8FD3FF"},
            {"bloom", "Bloom", "#1D1217", "#FF8FB1"},
            {"mono", "Mono", "#121212", "#F4F5F7"},
            {"gilded", "Gilded", "#0F1116", "#F2C94C"},
            {"christmas", "Christmas", "#142418", "#F2C94C"},
    };

    /** Overall UI looks: id, name. Classic is the default and preserves the previous look. */
    static final String[][] UI_THEMES = {
            {"classic", "Classic"},
            {"frosted_glass", "Frosted Glass"},
    };

    // Kept as an alias for code that still says THEMES; these are accents, not UI themes.
    static final String[][] THEMES = ACCENTS;

    static final String P_UI_THEME = "ui_theme";
    static final String UI_CLASSIC = "classic";
    static final String UI_FROSTED = "frosted_glass";

    private static String uiTheme = UI_CLASSIC;
    private static boolean frosted;

    static boolean isFrosted() { return frosted; }
    static boolean isGlass() { return frosted; }
    static String uiThemeId(Context c) {
        String id = U.prefs(c).getString(P_UI_THEME, UI_CLASSIC);
        return UI_FROSTED.equals(id) ? UI_FROSTED : UI_CLASSIC;
    }

    static boolean isChristmas(Context c) {
        return "christmas".equals(U.prefs(c).getString("theme", "haze"));
    }

    static int themeAccent = 0xFFC9B8FF;
    /** Accent picked from the current artwork (null = accent setting). */
    static Integer artAccent;
    /** Set from the "accent_on" setting; when false, accent() returns the neutral text colour. */
    static boolean accentOn = true;

    static int accent() { if (!accentOn) return TEXT; return artAccent != null ? artAccent : themeAccent; }

    /** Slightly translucent accent used for the focused/selected fill (not a solid accent). */
    static int accentTint() { return U.alpha(accent(), 0.30f); }

    /** Contrasting foreground for text and icons drawn on top of an accent-filled selection. */
    static int onAccent() {
        int c = accent();
        float lum = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
        return lum > 0.58f ? INK : TEXT;
    }

    static void loadTheme(Context c) {
        uiTheme = uiThemeId(c);
        frosted = UI_FROSTED.equals(uiTheme);
        accentOn = U.prefs(c).getBoolean("accent_on", true);
        String id = U.prefs(c).getString("theme", "haze");
        for (String[] t : ACCENTS) if (t[0].equals(id)) {
            BG = Color.parseColor(t[2]);
            themeAccent = Color.parseColor(t[3]);
            Ui.accent = accent();
            Glass.refreshTint();
            return;
        }
    }

    /** Translucent glass body colour driven by the Accent setting. */
    static int glassTint() {
        if (frosted) {
            int base = U.mix(0xFF3A3F48, accentOn ? themeAccent : 0xFFD6DCE2, 0.06f);
            return U.alpha(base, 0.42f);
        }
        int base = U.alpha(U.mix(0xFF090C12, accentOn ? themeAccent : BG, 0.30f), 0.38f);
        return base;
    }

    static float scale = 1f;

    static void init(Context c) {
        int w = Math.max(c.getResources().getDisplayMetrics().widthPixels, c.getResources().getDisplayMetrics().heightPixels);
        scale = w / 960f; // 960 dp across the screen, like Veil
        loadTheme(c);
    }

    static int dp(float v) { return Math.round(v * scale); }
    static float dpf(float v) { return v * scale; }

    // ------------------------------------------------------------------ glass surfaces

    static Glass.Panel panelOf(View v) {
        if (v == null) return null;
        Object t = v.getTag(R_GLASS);
        if (t instanceof Glass.Panel) return (Glass.Panel) t;
        if (v.getBackground() instanceof Glass.Panel) return (Glass.Panel) v.getBackground();
        return null;
    }

    /** Uses a glass panel in either glass theme, otherwise the classic shape. */
    static Glass.Panel ensurePanel(View v, float radiusDp, int tint, int fallbackFill, int fallbackStroke) {
        v.setTag(R_STYLE, new Object[] {radiusDp, tint, fallbackFill, fallbackStroke});
        if (!isGlass()) {
            v.setBackground(shape(fallbackFill, radiusDp, fallbackStroke));
            v.setTag(R_GLASS, null);
            return null;
        }
        Glass.Panel p = panelOf(v);
        if (p == null) {
            p = new Glass.Panel(v, radiusDp, glassTint(), fallbackFill);
            v.setBackground(p);
            v.setTag(R_GLASS, p);
        } else {
            p.setGlassTint(glassTint());
        }
        return p;
    }

    /** Switches every styled view between Classic and Frosted Glass without rebuilding its rows. */
    static void restyle(View v) {
        if (v == null) return;
        Object tag = v.getTag(R_STYLE);
        if (tag instanceof Object[]) {
            Object[] s = (Object[]) tag;
            ensurePanel(v, (Float) s[0], (Integer) s[1], (Integer) s[2], (Integer) s[3]);
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) restyle(g.getChildAt(i));
        }
    }

    // ------------------------------------------------------------------ Manrope

    private static final Map<Integer, Typeface> fonts = new HashMap<>();

    static Typeface font(Context c, int weight) {
        Typeface t = fonts.get(weight);
        if (t != null) return t;
        try {
            t = new Typeface.Builder(c.getAssets(), "manrope.ttf")
                    .setFontVariationSettings("'wght' " + weight)
                    .setWeight(weight)
                    .build();
        } catch (Throwable e) {
            t = Typeface.create("sans-serif", weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
        }
        fonts.put(weight, t);
        return t;
    }

    static TextView text(Context c, String s, float sp, int weight, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(sp));
        t.setTypeface(font(c, weight));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView caps(Context c, String s, float sp, int color) {
        TextView t = text(c, s, sp, 700, color);
        t.setLetterSpacing(0.14f);
        t.setAllCaps(true);
        return t;
    }

    static GradientDrawable shape(int fill, float radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dpf(radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }

    static void round(View v, final float radiusDp) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                float r = radiusDp < 0 ? view.getHeight() / 2f : dpf(radiusDp);
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        v.setClipToOutline(true);
    }

    static void circle(View v) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) { o.setOval(0, 0, view.getWidth(), view.getHeight()); }
        });
        v.setClipToOutline(true);
    }

    // ------------------------------------------------------------------ pills

    /** A Veil pill: glass capsule with a hairline, accent fill with contrast text when focused. */
    static LinearLayout pill(Context c, float heightDp, float padStart, float padEnd) {
        final LinearLayout p = new LinearLayout(c);
        p.setOrientation(LinearLayout.HORIZONTAL);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(dp(padStart), 0, dp(padEnd), 0);
        p.setFocusable(true);
        p.setFocusableInTouchMode(true);
        p.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(heightDp)));
        final float r = heightDp / 2f;
        if (isGlass()) {
            ensurePanel(p, r, 0x2A10131C, GLASS, LINE);
        } else {
            p.setTag(R_STYLE, new Object[] {r, 0x2A10131C, GLASS, LINE});
            p.setBackground(shape(GLASS, r, LINE));
        }
        p.setOnFocusChangeListener((v, has) -> stylePill(p, has, r, null));
        return p;
    }

    static void stylePill(ViewGroup p, boolean focused, float radiusDp, Runnable extra) {
        if (isGlass()) {
            Glass.Panel gp = ensurePanel(p, radiusDp, 0x2A10131C, GLASS, LINE);
            if (gp != null) {
                gp.setGlassTint(focused ? accentTint() : glassTint());
                gp.setEdgeColor(focused ? accent() : 0x00000000);
                gp.setLit(focused);
            }
            tint(p, TEXT);
            p.animate().scaleX(focused ? 1.03f : 1f).scaleY(focused ? 1.03f : 1f)
                    .setDuration(160).setInterpolator(new DecelerateInterpolator()).start();
        } else {
            p.setBackground(focused ? shape(accentTint(), radiusDp, 0) : shape(GLASS, radiusDp, LINE));
            tint(p, TEXT);
            p.animate().scaleX(focused ? 1.03f : 1f).scaleY(focused ? 1.03f : 1f)
                    .setDuration(160).setInterpolator(new DecelerateInterpolator()).start();
        }
        if (extra != null) extra.run();
    }

    /** Recolour text and icons inside a pill. */
    static void tint(View v, int color) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            if (t.getTag(R_ORIG) == null) t.setTag(R_ORIG, t.getCurrentTextColor());
            t.setTextColor(color);
        } else if (v instanceof Icon) {
            Icon ic = (Icon) v;
            if (ic.getTag(R_ORIG) == null) ic.setTag(R_ORIG, ic.color());
            ic.setColor(color);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) tint(g.getChildAt(i), color);
        }
    }

    /** Restores colours stored by the first {@link #tint(View, int)} call. */
    static void untint(View v) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Object orig = t.getTag(R_ORIG);
            if (orig instanceof Integer) { t.setTextColor((Integer) orig); t.setTag(R_ORIG, null); }
        } else if (v instanceof Icon) {
            Icon ic = (Icon) v;
            Object orig = ic.getTag(R_ORIG);
            if (orig instanceof Integer) { ic.setColor((Integer) orig); ic.setTag(R_ORIG, null); }
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) untint(g.getChildAt(i));
        }
    }

    static TextView dim(TextView t, float alpha) {
        t.setTag(R_DIM, alpha);
        t.setTextColor(U.alpha(TEXT, alpha));
        return t;
    }

    static void ellipsize(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    /** Round glass icon button (30 dp), accent-filled with contrast icon when focused. */
    /** Shrinks the whole page a little so edges and focus rings stay on the physical screen (projector overscan). */
    /**
     * Focused items grow a little and their outline sits on their edge, so no container may cut them off:
     * every container stops clipping at its padding, and non-scrolling containers stop clipping children.
     * Re-applied after each layout so rows filled in later are covered too (setters are no-ops when unchanged).
     */
    static void unclipAll(final View root) {
        unclip(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> unclip(root));
    }

    private static void unclip(View v) {
        if (!(v instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup g = (android.view.ViewGroup) v;
        boolean scrolls = g instanceof android.widget.ScrollView || g instanceof android.widget.HorizontalScrollView
                || g instanceof android.widget.AbsListView;
        // Scroll containers must keep their clipping: with every ancestor unclipped,
        // clearing clipToPadding here would let scrolled content draw outside the
        // scroll view's bounds (over neighbouring rows).
        if (!scrolls) {
            g.setClipToPadding(false);
            g.setClipChildren(false);
        }
        for (int i = 0; i < g.getChildCount(); i++) unclip(g.getChildAt(i));
    }

    static int edge(Context c) { return U.prefs(c).getInt("edge", 64); }

    /** Backgrounds (the first {@code bleed} children of root) stay full screen; the content moves in from the edges. */
    static void fit(android.app.Activity a, int bleed) {
        View content = a.findViewById(android.R.id.content);
        if (content != null) unclipAll(content);
        if (!(content instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup holder = (android.view.ViewGroup) content;
        if (holder.getChildCount() == 0 || !(holder.getChildAt(0) instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup root = (android.view.ViewGroup) holder.getChildAt(0);
        float s = 1f - 2f * (edge(a) - 48) / 960f;
        for (int i = bleed; i < root.getChildCount(); i++) {
            root.getChildAt(i).setScaleX(s);
            root.getChildAt(i).setScaleY(s);
        }
    }

    static View iconButton(Context c, Icon icon, String label) {
        final android.widget.FrameLayout b = new android.widget.FrameLayout(c);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setContentDescription(label);
        if (isGlass()) {
            ensurePanel(b, 15, 0x300F131A, GLASS_STRONG, 0);
        } else {
            b.setTag(R_STYLE, new Object[] {15f, 0x300F131A, GLASS_STRONG, 0});
            b.setBackground(shape(GLASS_STRONG, 15, 0));
        }
        b.addView(icon, U.flp(dp(13), dp(13), Gravity.CENTER));
        icon.setColor(TEXT);
        b.setOnFocusChangeListener((v, has) -> {
            if (isGlass()) {
                Glass.Panel gp = ensurePanel(b, 15, 0x300F131A, GLASS_STRONG, 0);
                if (gp != null) gp.setLit(has);
                icon.setColor(TEXT);
                b.animate().scaleX(has ? 1.1f : 1f).scaleY(has ? 1.1f : 1f).setDuration(150).start();
            } else {
                b.setBackground(shape(has ? accentTint() : GLASS_STRONG, 15, 0));
                icon.setColor(TEXT);
                b.animate().scaleX(has ? 1.1f : 1f).scaleY(has ? 1.1f : 1f).setDuration(150).start();
            }
        });
        return b;
    }

    static ImageView image(Context c, ImageView.ScaleType st) {
        ImageView iv = new ImageView(c);
        iv.setScaleType(st);
        return iv;
    }
}
