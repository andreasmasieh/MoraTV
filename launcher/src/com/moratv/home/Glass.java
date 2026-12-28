package com.moratv.home;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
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
 * Shared rendering for Liquid Glass and Frosted Glass. Liquid panels refract a small backdrop
 * snapshot; frosted panels use a downsampled blur. Both retain adaptive tint and rounded highlights,
 * with all image processing bounded to a 192x108 snapshot for low-memory TV devices.
 */
final class Glass {
    interface Source {
        boolean capture(Bitmap dst, Canvas canvas);
    }

    static final int BW = 192, BH = 108;
    private static final int STEPS = 32;
    private static final float[] SLOPE = new float[STEPS + 1];
    static {
        for (int i = 0; i <= STEPS; i++) {
            float t = i / (float) STEPS;
            SLOPE[i] = 1f - (float) Math.sqrt(1f - t * t);
        }
    }

    private static Source source;
    private static Object owner;
    private static Bitmap work, snapshot, cached, frostedSmall, frostedSnapshot;
    private static Canvas workCanvas, cachedCanvas, frostedSmallCanvas, frostedCanvas;
    private static final Paint FROST_SCALE_PAINT = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private static final Rect FROST_SMALL_BOUNDS = new Rect(0, 0, BW / 4, BH / 4);
    private static final Rect FROST_FULL_BOUNDS = new Rect(0, 0, BW, BH);
    private static int[] px, scenePx;
    private static boolean running;
    private static boolean enabled;
    private static int version;
    private static final List<WeakReference<View>> hosts = new ArrayList<>();
    private static int periodMs = 120;
    private static final long LOW_MEMORY_LIMIT = 3L * 1024L * 1024L * 1024L;
    private static int synthBg = 0xFF17131F;
    private static int synthAccent = 0xFFC9B8FF;
    private static long born = System.currentTimeMillis();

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
        if (c == null) return 160;
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return 160;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return am.isLowRamDevice() || (info.totalMem > 0 && info.totalMem <= LOW_MEMORY_LIMIT)
                ? 200 : 160;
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

    /** Last live backdrop captured from Home, so overlays can refract the page behind them. */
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
        U.MAIN.removeCallbacks(loop);
    }

    /** Slow down while nothing glassy is on screen (ambient mode). */
    static void setPeriod(int ms) { periodMs = Math.max(80, ms); }

    static void update() {
        if (!enabled) return;
        if (work == null) {
            work = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
            workCanvas = new Canvas(work);
            px = new int[BW * BH];
            scenePx = new int[BW * BH];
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
            // No live backdrop (e.g. settings, or a SurfaceView scene): paint the drifting aurora.
            try {
                float t = (System.currentTimeMillis() - born) / 1000f;
                Aurora.paint(workCanvas, BW, BH, t, synthBg, synthAccent);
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

        work.getPixels(px, 0, BW, 0, 0, BW, BH);
        System.arraycopy(px, 0, scenePx, 0, px.length);
        snapshot = V.isFrosted() ? updateFrostedSnapshot() : work;
        version++;
        invalidateAll();
    }

    private static Bitmap updateFrostedSnapshot() {
        if (frostedSmall == null) {
            frostedSmall = Bitmap.createBitmap(FROST_SMALL_BOUNDS.width(), FROST_SMALL_BOUNDS.height(), Bitmap.Config.ARGB_8888);
            frostedSmallCanvas = new Canvas(frostedSmall);
            frostedSnapshot = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
            frostedCanvas = new Canvas(frostedSnapshot);
        }
        frostedSmallCanvas.drawBitmap(work, null, FROST_SMALL_BOUNDS, FROST_SCALE_PAINT);
        frostedCanvas.drawBitmap(frostedSmall, null, FROST_FULL_BOUNDS, FROST_SCALE_PAINT);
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

    /** Refreshes the tint and surface mode of each live glass panel after a theme change. */
    static void refreshTint() {
        Iterator<WeakReference<View>> it = hosts.iterator();
        while (it.hasNext()) {
            View v = it.next().get();
            if (v == null) { it.remove(); continue; }
            Glass.Panel p = V.panelOf(v);
            if (p != null) {
                p.setGlassTint(V.glassTint());
                p.setFrosted(V.isFrosted());
            }
        }
    }

    /** Bilinear lookup of the backdrop in 24.8 fixed point. */
    private static int sample(int[] s, int x, int y, int maxX, int maxY) {
        if (x < 0) x = 0; else if (x > maxX) x = maxX;
        if (y < 0) y = 0; else if (y > maxY) y = maxY;
        int fx = x & 255, fy = y & 255;
        int x0 = x >> 8, y0 = y >> 8;
        int x1 = x0 + 1 < BW ? x0 + 1 : x0;
        int y1 = y0 + 1 < BH ? y0 + 1 : y0;
        return mixChan(
                mixChan(s[y0 * BW + x0], s[y0 * BW + x1], fx),
                mixChan(s[y1 * BW + x0], s[y1 * BW + x1], fx), fy);
    }

    private static int mixChan(int a, int b, int f) {
        int rb = ((a & 0xFF00FF) * (256 - f) + (b & 0xFF00FF) * f) >> 8 & 0xFF00FF;
        int ga = ((a >> 8 & 0xFF00FF) * (256 - f) + (b >> 8 & 0xFF00FF) * f) & 0xFF00FF00;
        return rb | ga;
    }

    /**
     * Rounded-rectangle lens: flat in the middle, bending sharply across the bevel, with a small
     * red/blue split so the rim disperses light like a real thick piece of glass.
     */
    private static void refract(int[] s, int[] dst, int lw, int lh, float radius, float depth,
                                float refraction, float dispersion,
                                float gx, float gy, float scale) {
        final int maxX = (BW - 1) * 256, maxY = (BH - 1) * 256;
        final float hw = lw * 0.5f, hh = lh * 0.5f;
        radius = Math.min(radius, Math.min(hw, hh));
        depth = Math.max(1f, Math.min(depth, Math.min(hw, hh)));
        final float k = 256f / scale;
        final int inside = (int) Math.ceil(Math.max(depth, radius));
        final float bendScale = refraction * k;

        for (int y = 0; y < lh; y++) {
            int row = y * lw;
            float py = y + 0.5f - hh, qy = Math.abs(py) - hh + radius;
            int sy = (int) ((gy + y * scale) * 256f);
            boolean midY = y >= inside && y < lh - inside;
            for (int x = 0; x < lw; x++) {
                int plain = (int) ((gx + x * scale) * 256f);
                if (midY && x >= inside && x < lw - inside) {
                    dst[row + x] = 0xFF000000 | sample(s, plain, sy, maxX, maxY);
                    continue;
                }
                float px = x + 0.5f - hw, qx = Math.abs(px) - hw + radius;
                float d, nx = 0f, ny = 0f;
                if (qx > 0f && qy > 0f) {
                    float len = (float) Math.sqrt(qx * qx + qy * qy);
                    d = len - radius;
                    nx = qx / len;
                    ny = qy / len;
                } else if (qx > qy) {
                    d = qx - radius;
                    nx = 1f;
                } else {
                    d = qy - radius;
                    ny = 1f;
                }
                if (d >= 0.5f) {
                    dst[row + x] = 0;
                    continue;
                }
                float t = 1f + d / depth;
                if (t < 0f) t = 0f; else if (t > 1f) t = 1f;
                int c;
                if (t <= 0f) {
                    c = sample(s, plain, sy, maxX, maxY);
                } else {
                    int idx = (int) (t * STEPS);
                    if (idx > STEPS) idx = STEPS;
                    float bend = SLOPE[idx] * bendScale;
                    int mx = (int) ((px < 0f ? nx : -nx) * bend);
                    int my = (int) ((py < 0f ? ny : -ny) * bend);
                    c = sample(s, plain + mx, sy + my, maxX, maxY);
                    if (dispersion > 0f && t > 0.45f) {
                        float far = 1f + dispersion * 0.35f, near = 1f - dispersion * 0.35f;
                        int red = sample(s, plain + (int) (mx * far), sy + (int) (my * far), maxX, maxY);
                        int blue = sample(s, plain + (int) (mx * near), sy + (int) (my * near), maxX, maxY);
                        c = (c & 0xFF00FF00) | (red & 0xFF) | (blue & 0xFF0000);
                    }
                }
                c |= 0xFF000000;
                if (d > -0.5f) {
                    int cover = (int) ((0.5f - d) * 256f);
                    c = (((c & 0xFF00FF) * cover) >> 8 & 0xFF00FF)
                            | (((c >> 8) & 0xFF00FF) * cover & 0xFF00FF00);
                }
                dst[row + x] = c;
            }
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
        private float rimStrength = 1f;
        private boolean frosted;
        private float spotPower;
        private float spotX = -1f;

        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint chromaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint spotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path outerPath = new Path();
        private final int[] loc = new int[2];
        private Bitmap lensBitmap;
        private int[] lensPx;
        private int lensVersion = -1, lensX = Integer.MIN_VALUE, lensY = Integer.MIN_VALUE;
        private int lensW = -1, lensH = -1;
        private float lensRadius = -1f;
        private long lensAt;
        private int lastW = -1, lastH = -1;
        private int lastAccent = 0;
        private float lastLit = -1f;

        Panel(View host, float radiusDp, int tint, int fallbackColor, boolean frosted) {
            this.host = host;
            this.radius = V.dpf(radiusDp);
            this.tint = tint;
            this.fallback = fallbackColor;
            this.frosted = frosted;
            chromaPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStyle(Paint.Style.STROKE);
            register(host);
        }

        void setGlassTint(int t) { tint = t; invalidateSelf(); }
        void setFrosted(boolean value) {
            if (frosted == value) return;
            frosted = value;
            lensBitmap = null;
            lensPx = null;
            invalidateSelf();
        }
        int glassTint() { return tint; }
        void setRim(float s) { rimStrength = s; lastW = -1; lastH = -1; invalidateSelf(); }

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
                lastH = -1;
                invalidateSelf();
            });
            litAnim.start();
        }

        void setSpotX(float x) { spotX = x; invalidateSelf(); }
        void setSpotPower(float p) { spotPower = p; invalidateSelf(); }

        /** Lazily renders this panel's refracted slab, cached until the backdrop or geometry changes. */
        private Bitmap lens(Rect b, float r) {
            float k = Math.min(1f, 128f / Math.max(b.width(), b.height()));
            int lw = Math.max(2, Math.round(b.width() * k));
            int lh = Math.max(2, Math.round(b.height() * k));
            // Quantise the origin so a few pixels of focus motion don't re-refract every frame.
            int qx = loc[0] >> 4, qy = loc[1] >> 4;
            boolean sameGeom = lensBitmap != null && lensX == qx && lensY == qy
                    && lensW == lw && lensH == lh && Math.abs(lensRadius - r) < 0.5f;
            long now = System.currentTimeMillis();
            // The backdrop drifts slowly; re-refract each panel a few times a second, not every tick.
            if (sameGeom && (lensVersion == version || now - lensAt < 480L)) return lensBitmap;
            if (lensBitmap == null || lensW != lw || lensH != lh) {
                lensBitmap = Bitmap.createBitmap(lw, lh, Bitmap.Config.ARGB_8888);
                lensPx = new int[lw * lh];
            }
            lensVersion = version;
            lensX = qx;
            lensY = qy;
            lensW = lw;
            lensH = lh;
            lensRadius = r;
            lensAt = now;

            float sx = BW / (float) U.W;
            float sy = BH / (float) U.H;
            float scale = (1f / k) * sx;
            float depth = Math.max(1f, Math.min(V.dpf(40f) * k, Math.min(lw, lh) * 0.36f));
            float refraction = Math.min(V.dpf(56f), Math.min(b.width(), b.height()) * 0.65f) * sx;
            refract(scenePx, lensPx, lw, lh, r * k, depth, refraction, 0.55f,
                    (qx << 4) * sx, (qy << 4) * sy, scale);
            lensBitmap.setPixels(lensPx, 0, lw, 0, 0, lw, lh);
            return lensBitmap;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            rect.set(b);
            if (rect.width() <= 0 || rect.height() <= 0) return;
            float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);
            if (frosted) {
                drawFrosted(c, b, r);
                return;
            }
            Bitmap bl = snapshot;

            if (enabled && bl != null && scenePx != null) {
                host.getLocationInWindow(loc);

                // A soft shadow lifts the slab off the backdrop.
                shadowPaint.setShadowLayer(V.dpf(14f), 0, V.dpf(5f),
                        U.alpha(0xFF000000, 0.28f + 0.10f * lit));
                shadowPaint.setColor(U.alpha(0xFF000000, 0.02f));
                c.drawRoundRect(rect, r, r, shadowPaint);
                shadowPaint.clearShadowLayer();

                // 1. Real refracted glass lens (bent + dispersed backdrop).
                Bitmap lens = lens(b, r);
                c.drawBitmap(lens, null, rect, imagePaint);

            } else {
                tintPaint.setColor(fallback);
                c.drawRoundRect(rect, r, r, tintPaint);
            }

            // 3. Adaptive tint, filling with the chosen Accent when focused.
            int litColor = U.alpha(V.accent(), 0.30f);
            int base = enabled && bl != null ? tint : fallback;
            int col = U.mix(base, litColor, lit);
            if (enabled && bl != null) {
                int a = Color.alpha(col);
                int maxA = U.mix(35, 90, lit);
                if (a > maxA) col = Color.argb(maxA, Color.red(col), Color.green(col), Color.blue(col));
            }
            tintPaint.setColor(col);
            c.drawRoundRect(rect, r, r, tintPaint);

            if (enabled && bl != null) {
                // 4. Internal light under the focused control.
                float glow = (0.08f + 0.18f * lit) * (0.75f + 0.5f * spotPower);
                float sx = rect.left + (spotX >= 0 ? spotX : rect.width() * 0.24f);
                float sy = rect.top + rect.height() * 0.08f;
                float sr = Math.max(rect.width(), rect.height()) * 0.78f;
                spotPaint.setShader(new RadialGradient(sx, sy, sr,
                        new int[] {U.alpha(0xFFFFFFFF, glow), U.alpha(0xFFFFFFFF, glow * 0.25f), 0x00FFFFFF},
                        new float[] {0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
                c.drawRoundRect(rect, r, r, spotPaint);
                spotPaint.setShader(null);
            }

            if (lastW != b.width() || lastH != b.height() || Math.abs(lastLit - lit) > 0.02f
                    || lastAccent != V.accent()) {
                lastW = b.width();
                lastH = b.height();
                lastLit = lit;
                lastAccent = V.accent();
                outerPath.reset();
                outerPath.addRoundRect(rect, r, r, Path.Direction.CW);
                // 5. Specular sweep across the curved surface, tinted by the chosen Accent.
                int sheenHi = U.alpha(U.mix(0xFFFFFFFF, V.accent(), 0.55f), 0.44f);
                sheenPaint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                        new int[] {sheenHi, 0x24FFFFFF, 0x00FFFFFF, 0x1AFFFFFF},
                        new float[] {0f, 0.28f, 0.68f, 1f}, Shader.TileMode.CLAMP));
                // 6. Accent-tinted, corner-lit rim: bright accent at top-left, softer opposite.
                int rimHi = U.mix(0xFFFFFFFF, V.accent(), 0.65f);
                int rimMid = U.mix(0xFFFFFFFF, V.accent(), 0.50f);
                float boost = 1f + lit * 0.55f;
                rimPaint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                        new int[] {U.alpha(rimHi, Math.min(1f, 1.0f * rimStrength * boost)),
                                U.alpha(rimMid, 0.36f * rimStrength),
                                U.alpha(rimMid, 0.20f * rimStrength),
                                U.alpha(rimHi, 0.74f * rimStrength * boost)},
                        new float[] {0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
                int cool = U.mix(0xFF66E0FF, V.accent(), 0.55f);
                int warm = U.mix(0xFFFF7AD9, V.accent(), 0.45f);
                chromaPaint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                        new int[] {U.alpha(cool, 0.42f * rimStrength * (1f - lit * 0.6f)),
                                U.alpha(warm, 0.34f * rimStrength * (1f - lit * 0.6f))},
                        new float[] {0f, 1f}, Shader.TileMode.CLAMP));
            }
            c.drawRoundRect(rect, r, r, sheenPaint);

            float sw = Math.max(1f, V.dpf(1.8f));
            // Dispersion hairline just inside the rim.
            chromaPaint.setStrokeWidth(sw * 2f);
            c.save();
            c.clipPath(outerPath);
            rect.inset(sw * 1.7f, sw * 1.7f);
            c.drawRoundRect(rect, Math.max(0f, r - sw * 1.7f), Math.max(0f, r - sw * 1.7f), chromaPaint);
            c.restore();
            rect.set(b);
            float inset = sw / 2f;
            rect.inset(inset, inset);
            rimPaint.setStrokeWidth(sw);
            c.drawRoundRect(rect, Math.max(0f, r - inset), Math.max(0f, r - inset), rimPaint);
        }

        private void drawFrosted(Canvas c, Rect b, float r) {
            Bitmap bl = enabled ? frostedSnapshot : null;
            if (bl != null) {
                host.getLocationInWindow(loc);
                shadowPaint.setShadowLayer(V.dpf(12f), 0, V.dpf(4f), U.alpha(0xFF000000, 0.22f));
                shadowPaint.setColor(U.alpha(0xFF000000, 0.02f));
                c.drawRoundRect(rect, r, r, shadowPaint);
                shadowPaint.clearShadowLayer();

                float sx = bl.getWidth() / (float) Math.max(1, U.W);
                float sy = bl.getHeight() / (float) Math.max(1, U.H);
                int left = Math.max(0, Math.min(bl.getWidth() - 1, Math.round(loc[0] * sx)));
                int top = Math.max(0, Math.min(bl.getHeight() - 1, Math.round(loc[1] * sy)));
                int right = Math.max(left + 1, Math.min(bl.getWidth(), Math.round((loc[0] + host.getWidth()) * sx)));
                int bottom = Math.max(top + 1, Math.min(bl.getHeight(), Math.round((loc[1] + host.getHeight()) * sy)));
                Rect src = new Rect(left, top, right, bottom);
                outerPath.reset();
                outerPath.addRoundRect(rect, r, r, Path.Direction.CW);
                c.save();
                c.clipPath(outerPath);
                c.drawBitmap(bl, src, rect, imagePaint);
                c.restore();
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

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
