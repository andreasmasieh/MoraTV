package com.moratv.home;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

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

    private static final Rect FROST_SMALL_BOUNDS = new Rect(0, 0, BW / 4, BH / 4);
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
    // The frosted backdrop is sampled slowly; constantly re-blurring a drifting wallpaper makes
    // every panel shimmer, which reads as the whole UI wiggling.
    private static final long CAPTURE_INTERVAL_MS = 1200L;
    private static long lastCaptureAt;

    private static final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!running) return;
            update();
            U.MAIN.postDelayed(this, periodMs);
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
        if (c == null) return 220;
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return 220;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return am.isLowRamDevice() || (info.totalMem > 0 && info.totalMem <= LOW_MEMORY_LIMIT)
                ? 280 : 220;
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
    static void setPeriod(int ms) { periodMs = Math.max(160, ms); }

    static void update() {
        if (!enabled) return;
        long now = System.currentTimeMillis();
        if (frostedSnapshot != null && now - lastCaptureAt < CAPTURE_INTERVAL_MS) return;
        lastCaptureAt = now;
        if (work == null) {
            work = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
            workCanvas = new Canvas(work);
        }
        boolean ok = false;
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

    /** Compare a tiny downsampled fingerprint; a still wallpaper should not repaint hundreds of panels. */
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
        if (delta <= 600) return false;
        System.arraycopy(sampleNow, 0, sampleLast, 0, sampleNow.length);
        return true;
    }

    private static Bitmap updateFrostedSnapshot() {
        if (frostedSmall == null) {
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
        private final float radius;
        private int tint;
        private int fallback;
        private float lit;
        private float litTarget;
        private ValueAnimator litAnim;

        private final Paint backdropPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final RectF sourceRect = new RectF();
        private final Matrix backdropMatrix = new Matrix();
        private final int[] loc = new int[2];
        private Bitmap backdropBitmap;
        private BitmapShader backdropShader;

        Panel(View host, float radiusDp, int tint, int fallbackColor) {
            this.host = host;
            this.radius = V.dpf(radiusDp);
            this.tint = tint;
            this.fallback = fallbackColor;
            rimPaint.setStyle(Paint.Style.STROKE);
            register(host);
        }

        void setGlassTint(int t) { tint = t; invalidateSelf(); }
        int glassTint() { return tint; }

        /** 0 = glass, 1 = bright lit focus fill. */
        void setLit(boolean on) { animateLit(on ? 1f : 0f, 240); }

        void setLit(float value) {
            if (litAnim != null) { litAnim.cancel(); litAnim = null; }
            lit = litTarget = Math.max(0f, Math.min(1f, value));
            invalidateSelf();
        }

        void animateLit(float target, long duration) {
            if (Math.abs(litTarget - target) < 0.001f && litAnim == null) return;
            litTarget = target;
            if (litAnim != null) litAnim.cancel();
            if (!isVisible()) { lit = target; invalidateSelf(); return; }
            litAnim = ValueAnimator.ofFloat(lit, target);
            litAnim.setDuration(duration);
            litAnim.setInterpolator(new DecelerateInterpolator(1.6f));
            litAnim.addUpdateListener(a -> {
                lit = (Float) a.getAnimatedValue();
                invalidateSelf();
            });
            litAnim.start();
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            rect.set(b);
            if (rect.width() <= 0 || rect.height() <= 0) return;
            float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);
            Bitmap bl = enabled ? frostedSnapshot : null;
            if (bl != null) {
                drawBackdrop(c, r, bl);
            } else {
                tintPaint.setColor(fallback);
                c.drawRoundRect(rect, r, r, tintPaint);
            }

            int base = bl != null ? tint : fallback;
            int frostFill = U.mix(base, U.alpha(0xFFFFFFFF, 0.38f), lit * 0.24f);
            tintPaint.setColor(frostFill);
            c.drawRoundRect(rect, r, r, tintPaint);

            sheenPaint.setShader(new LinearGradient(rect.left, rect.top, rect.left, rect.bottom,
                    new int[] {U.alpha(0xFFFFFFFF, 0.18f), U.alpha(0xFFFFFFFF, 0.05f), 0x08FFFFFF},
                    new float[] {0f, 0.28f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, r, r, sheenPaint);
            sheenPaint.setShader(null);

            rimPaint.setShader(null);
            rimPaint.setColor(U.alpha(0xFFF9FCFF, 0.22f + 0.12f * lit));
            float sw = Math.max(1f, V.dpf(1.2f));
            rimPaint.setStrokeWidth(sw);
            rect.inset(sw / 2f, sw / 2f);
            c.drawRoundRect(rect, Math.max(0f, r - sw / 2f), Math.max(0f, r - sw / 2f), rimPaint);
            rect.set(b);
        }

        private void drawBackdrop(Canvas c, float r, Bitmap bl) {
            host.getLocationInWindow(loc);
            float sx = bl.getWidth() / (float) Math.max(1, U.W);
            float sy = bl.getHeight() / (float) Math.max(1, U.H);
            sourceRect.set(loc[0] * sx, loc[1] * sy,
                    (loc[0] + host.getWidth()) * sx, (loc[1] + host.getHeight()) * sy);
            if (backdropBitmap != bl) {
                backdropBitmap = bl;
                backdropShader = new BitmapShader(bl, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                backdropPaint.setShader(backdropShader);
            }
            backdropMatrix.setRectToRect(sourceRect, rect, Matrix.ScaleToFit.FILL);
            backdropShader.setLocalMatrix(backdropMatrix);
            c.drawRoundRect(rect, r, r, backdropPaint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
