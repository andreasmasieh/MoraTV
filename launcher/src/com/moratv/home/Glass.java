package com.moratv.home;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.moratv.liquidglass.LiquidGlassDrawable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Frosted Glass rendering: a downsampled blur of the live backdrop (bounded to a 192x108
 * snapshot for low-memory TV devices), adaptive tint, soft sheen and a thin bright rim.
 */
final class Glass {
    interface Source {
        boolean capture(Bitmap dst, Canvas canvas);
    }

    static final int BW = 192, BH = 108;

    private static final Rect FROST_SMALL_BOUNDS = new Rect(0, 0, BW / 2, BH / 2);
    private static final Rect BLUR_FULL_BOUNDS = new Rect(0, 0, BW, BH);
    // Cheap 12x7 fingerprint of the live scene, so we only invalidate panels when the backdrop moves.
    private static final Rect SAMPLE_BOUNDS = new Rect(0, 0, 12, 7);
    private static final Bitmap SAMPLE_BITMAP = Bitmap.createBitmap(12, 7, Bitmap.Config.ARGB_8888);
    private static final Canvas SAMPLE_CANVAS = new Canvas(SAMPLE_BITMAP);
    private static final Paint BLUR_SCALE_PAINT = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private static final int[] sampleNow = new int[12 * 7];
    private static final int[] sampleLast = new int[12 * 7];
    private static boolean hasSample;

    private static Source source;
    private static Object owner;
    private static Bitmap work, cached, frostedSmall, frostedSnapshot;
    private static Canvas workCanvas, cachedCanvas, frostedSmallCanvas, frostedCanvas;
    private static boolean running;
    private static boolean enabled;
    private static final List<WeakReference<View>> hosts = new ArrayList<>();
    private static int periodMs = 200;
    private static final long LOW_MEMORY_LIMIT = 3L * 1024L * 1024L * 1024L;
    private static int synthBg = 0xFF17131F;
    private static int synthAccent = 0xFFC9B8FF;
    // Keep still backdrops slow; use a lighter live cadence on TVs with limited memory.
    private static final long CAPTURE_INTERVAL_MS = 1200L;
    private static final int LIVE_REFRESH_INTERVAL_MS = 200;
    private static final int LOW_MEMORY_LIVE_REFRESH_INTERVAL_MS = 280;
    private static long lastCaptureAt;

    private static final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!running) return;
            update();
            U.MAIN.postDelayed(this, refreshIntervalMs());
        }
    };

    private Glass() {}

    static boolean isEnabled() { return enabled; }

    /**
     * Makes {@code o} the active glass host and starts (or stops) the glass loop. {@code s} may be
     * null for the drifting aurora backdrop. Ownership matters because Android stops the outgoing
     * activity after the incoming one has already started.
     */
    static void begin(Object o, Context c, Source s) {
        if (c != null) V.loadTheme(c);
        owner = o;
        source = s;
        enabled = V.isGlass();
        synthBg = V.BG;
        synthAccent = V.accent();
        if (!enabled) { stop(); return; }
        periodMs = refreshPeriod(c);
        start();
    }

    private static int refreshPeriod(Context c) {
        if (c == null) return 280;
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return 280;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return am.isLowRamDevice() || (info.totalMem > 0 && info.totalMem <= LOW_MEMORY_LIMIT)
                ? 350 : 280;
    }

    static void pause(Object o) {
        if (owner == o) stop();
    }

    static void end(Object o) {
        if (owner == o) {
            stop();
            source = null;
            owner = null;
        }
    }

    static void setSource(Source s) { source = s; }

    /** Last live backdrop captured from Home, so overlays can blur the page behind them. */
    static Source cachedScene() {
        return (dst, cv) -> {
            if (cached == null) return false;
            cv.drawColor(synthBg);
            cv.drawBitmap(cached, null, new Rect(0, 0, BW, BH), null);
            return true;
        };
    }

    static void setEnabled(boolean e) {
        enabled = e && V.isGlass();
        if (!enabled) stop();
        invalidateAll();
    }

    static void start() {
        if (running || !enabled) return;
        running = true;
        U.MAIN.post(loop);
    }

    static void stop() {
        running = false;
        hasSample = false;
        lastCaptureAt = 0L;
        U.MAIN.removeCallbacks(loop);
    }

    /** Slow down while nothing glassy is on screen (ambient mode). */
    static void setPeriod(int ms) { periodMs = Math.max(200, ms); }

    static void update() {
        if (!enabled) return;
        long now = System.currentTimeMillis();
        long interval = source instanceof ScenePlayer ? refreshIntervalMs() : CAPTURE_INTERVAL_MS;
        if (frostedSnapshot != null && now - lastCaptureAt < interval) return;
        lastCaptureAt = now;
        if (work == null) {
            work = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
            workCanvas = new Canvas(work);
        }
        boolean ok = false;
        long t0 = System.currentTimeMillis();
        if (source != null) {
            try {
                ok = source.capture(work, workCanvas);
            } catch (Throwable t) {
                ok = false;
            }
        }
        if (!ok) {
            // No live backdrop (e.g. settings, or a SurfaceView scene): paint a still aurora.
            try {
                Aurora.paint(workCanvas, BW, BH, 0f, synthBg, synthAccent);
                ok = true;
            } catch (Throwable ignored) {
                ok = false;
            }
        }
        if (!ok) return;
        long elapsed = System.currentTimeMillis() - t0;
        if (elapsed > 16) {
            // Adaptive backoff: if capture took longer than a frame budget, throttle refresh frequency
            periodMs = Math.min(500, periodMs + 20);
        } else if (periodMs > 280) {
            periodMs = Math.max(280, periodMs - 5);
        }

        if (source != null) {
            if (cached == null) {
                cached = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
                cachedCanvas = new Canvas(cached);
            }
            cachedCanvas.drawBitmap(work, 0, 0, null);
        }

        frostedSnapshot = updateFrostedSnapshot();
        if (sceneChanged()) invalidateAll();
    }

    private static int refreshIntervalMs() {
        if (!(source instanceof ScenePlayer)) return periodMs;
        return periodMs > 240 ? LOW_MEMORY_LIVE_REFRESH_INTERVAL_MS : LIVE_REFRESH_INTERVAL_MS;
    }

    /** Compare a tiny downsampled fingerprint so unchanged stills do not repaint every panel. */
    private static boolean sceneChanged() {
        SAMPLE_CANVAS.drawBitmap(frostedSnapshot, null, SAMPLE_BOUNDS, BLUR_SCALE_PAINT);
        SAMPLE_BITMAP.getPixels(sampleNow, 0, 12, 0, 0, 12, 7);
        if (!hasSample) {
            System.arraycopy(sampleNow, 0, sampleLast, 0, sampleNow.length);
            hasSample = true;
            return true;
        }
        int delta = 0;
        for (int i = 0; i < sampleNow.length; i++) {
            int a = sampleNow[i], b = sampleLast[i];
            delta += Math.abs((a & 0xFF) - (b & 0xFF));
            delta += Math.abs((a >> 8 & 0xFF) - (b >> 8 & 0xFF));
            delta += Math.abs((a >> 16 & 0xFF) - (b >> 16 & 0xFF));
            if (delta > 600) break;
        }
        if (delta == 0) return false;
        System.arraycopy(sampleNow, 0, sampleLast, 0, sampleNow.length);
        return true;
    }

    private static Bitmap updateFrostedSnapshot() {
        if (frostedSmall == null || frostedSmall.getWidth() != FROST_SMALL_BOUNDS.width()) {
            frostedSmall = Bitmap.createBitmap(FROST_SMALL_BOUNDS.width(), FROST_SMALL_BOUNDS.height(), Bitmap.Config.ARGB_8888);
            frostedSmallCanvas = new Canvas(frostedSmall);
            frostedSnapshot = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
            frostedCanvas = new Canvas(frostedSnapshot);
        }
        frostedSmallCanvas.drawBitmap(work, null, FROST_SMALL_BOUNDS, BLUR_SCALE_PAINT);
        frostedCanvas.drawBitmap(frostedSmall, null, BLUR_FULL_BOUNDS, BLUR_SCALE_PAINT);
        return frostedSnapshot;
    }

    static void register(View v) {
        Iterator<WeakReference<View>> it = hosts.iterator();
        while (it.hasNext()) {
            View old = it.next().get();
            if (old == null) it.remove();
        }
        hosts.add(new WeakReference<>(v));
    }

    static void invalidateAll() {
        Iterator<WeakReference<View>> it = hosts.iterator();
        while (it.hasNext()) {
            View v = it.next().get();
            if (v == null) { it.remove(); continue; }
            if (v.isShown() && v.getAlpha() > 0.01f) v.invalidate();
        }
    }

    static void clearHosts() { hosts.clear(); }

    /** Refreshes the tint of each live glass panel after a theme change. */
    static void refreshTint() {
        Iterator<WeakReference<View>> it = hosts.iterator();
        while (it.hasNext()) {
            View v = it.next().get();
            if (v == null) { it.remove(); continue; }
            Glass.Panel p = V.panelOf(v);
            if (p != null) p.setGlassTint(V.glassTint());
        }
    }

    /** Background drawable for a glass panel. Radius is in V dp units. */
    static final class Panel extends Drawable {
        private final View host;
        private final LiquidGlassDrawable surface;
        private int baseTint;
        private int appliedTint;
        private float lit;
        private float litTarget;
        private ValueAnimator litAnim;
        private final RectF sourceRect = new RectF();
        private final int[] loc = new int[2];
        private Bitmap lastBackdrop;
        private int lastBackdropGeneration = -1;

        Panel(View host, float radiusDp, int tint, int fallbackColor) {
            this.host = host;
            this.baseTint = tint;
            this.appliedTint = tint;
            surface = new LiquidGlassDrawable(V.dpf(radiusDp));
            surface.setTintColor(tint);
            surface.setFallbackColor(fallbackColor);
            surface.setRimWidth(Math.max(1f, V.dpf(1.2f)));
            // Slightly calmer sheen/rim so panels don't glare on bright backdrops.
            surface.setSheen(0.75f);
            surface.setRim(0.70f);
            register(host);
        }

        void setGlassTint(int t) {
            baseTint = t;
            appliedTint = adaptTint(t, lastBackdrop, sourceRect);
            surface.setTintColor(appliedTint);
            invalidateSelf();
        }
        int glassTint() { return baseTint; }

        void setEdgeColor(int color) {
            surface.setEdgeColor(color);
            invalidateSelf();
        }

        /** 0 = glass, 1 = bright lit focus fill. */
        void setLit(boolean on) { animateLit(on ? 1f : 0f, 240); }

        void setLit(float value) {
            if (litAnim != null) { litAnim.cancel(); litAnim = null; }
            lit = litTarget = Math.max(0f, Math.min(1f, value));
            surface.setLit(lit);
            invalidateSelf();
        }

        void animateLit(float target, long duration) {
            if (Math.abs(litTarget - target) < 0.001f && litAnim == null) return;
            litTarget = target;
            if (litAnim != null) litAnim.cancel();
            if (!isVisible()) {
                lit = target;
                surface.setLit(lit);
                invalidateSelf();
                return;
            }
            litAnim = ValueAnimator.ofFloat(lit, target);
            litAnim.setDuration(duration);
            litAnim.setInterpolator(new DecelerateInterpolator(1.6f));
            litAnim.addUpdateListener(a -> {
                lit = (Float) a.getAnimatedValue();
                surface.setLit(lit);
                invalidateSelf();
            });
            litAnim.start();
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            Bitmap bl = enabled ? frostedSnapshot : null;
            if (bl != null && !bl.isRecycled()) {
                host.getLocationInWindow(loc);
                float sx = bl.getWidth() / (float) Math.max(1, U.W);
                float sy = bl.getHeight() / (float) Math.max(1, U.H);
                sourceRect.set(loc[0] * sx, loc[1] * sy,
                        (loc[0] + host.getWidth()) * sx, (loc[1] + host.getHeight()) * sy);
                surface.setBackdrop(bl, sourceRect);
                int generation = bl.getGenerationId();
                if (lastBackdrop == bl && lastBackdropGeneration != generation) {
                    surface.refreshBackdrop();
                }
                lastBackdrop = bl;
                lastBackdropGeneration = generation;
                int adapted = adaptTint(baseTint, bl, sourceRect);
                if (adapted != appliedTint) {
                    appliedTint = adapted;
                    surface.setTintColor(appliedTint);
                }
            } else {
                surface.setBackdrop(null);
                lastBackdrop = null;
                lastBackdropGeneration = -1;
                if (appliedTint != baseTint) {
                    appliedTint = baseTint;
                    surface.setTintColor(appliedTint);
                }
            }
            surface.setBounds(b);
            surface.draw(c);
        }

        private static int adaptTint(int tint, Bitmap bl, RectF src) {
            if (bl == null || bl.isRecycled() || src == null || src.isEmpty()) return tint;
            try {
                int l = Math.max(0, Math.min(bl.getWidth() - 1, (int) src.left));
                int t = Math.max(0, Math.min(bl.getHeight() - 1, (int) src.top));
                int r = Math.max(l + 1, Math.min(bl.getWidth(), (int) src.right));
                int b = Math.max(t + 1, Math.min(bl.getHeight(), (int) src.bottom));
                long lum = 0; int n = 0;
                for (int y = 0; y < 3; y++) {
                    int py = t + ((b - t - 1) * y) / 2;
                    for (int x = 0; x < 3; x++) {
                        int px = l + ((r - l - 1) * x) / 2;
                        int c = bl.getPixel(px, py);
                        lum += (int) (0.2126f * ((c >> 16) & 0xFF) + 0.7152f * ((c >> 8) & 0xFF) + 0.0722f * (c & 0xFF));
                        n++;
                    }
                }
                int avg = n == 0 ? 0 : (int) (lum / n);
                // On bright backdrops, darken/strengthen tint so glass doesn't wash out.
                if (avg <= 140) return tint;
                float k = Math.min(1f, (avg - 140) / 115f); // 0 at 140, 1 at 255
                int dark = U.mix(tint, 0xCC0A0D12, k * 0.55f);
                // keep alpha controlled: increase opacity a bit on very bright scenes
                int baseA = (tint >>> 24) & 0xFF;
                int a = Math.min(210, baseA + (int) (k * 50));
                return (dark & 0x00FFFFFF) | (a << 24);
            } catch (Throwable ignored) {
                return tint;
            }
        }

        @Override public void setAlpha(int alpha) {
            surface.setAlpha(alpha);
            invalidateSelf();
        }
        @Override public void setColorFilter(ColorFilter cf) {
            surface.setColorFilter(cf);
            invalidateSelf();
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
