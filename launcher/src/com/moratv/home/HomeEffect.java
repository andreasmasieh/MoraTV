package com.moratv.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

import java.util.Random;

/**
 * Lightweight weather overlay for Home: gently falling snow, or rain that only appears while
 * the current weather reports rain. Particles live in plain arrays so each frame allocates
 * nothing, and the view pauses itself whenever it has nothing to show.
 */
final class HomeEffect extends View {
    static final int OFF = 0, SNOW = 1, RAIN = 2;
    private static final int SNOW_MAX = 90, RAIN_MAX = 150;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random();
    private int mode = OFF;
    private boolean raining, resumed, ticking, ready;
    private float intensity = 1f;
    private float k = 1f;
    private long lastNs;

    private final float[] sx = new float[SNOW_MAX], sy = new float[SNOW_MAX], sr = new float[SNOW_MAX],
            sv = new float[SNOW_MAX], sdx = new float[SNOW_MAX], sw = new float[SNOW_MAX],
            sp = new float[SNOW_MAX], st = new float[SNOW_MAX];
    private final int[] sa = new int[SNOW_MAX];

    private final float[] rx = new float[RAIN_MAX], ry = new float[RAIN_MAX], rl = new float[RAIN_MAX],
            rv = new float[RAIN_MAX];
    private final int[] ra = new int[RAIN_MAX];

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!ticking) return;
            long now = System.nanoTime();
            float dt = lastNs == 0 ? 0.033f : Math.min(0.05f, (now - lastNs) / 1000000000f);
            lastNs = now;
            step(dt);
            invalidate();
            postDelayed(this, 33);
        }
    };

    HomeEffect(Context c) {
        super(c);
        setWillNotDraw(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(INVISIBLE);
        p.setStyle(Paint.Style.FILL);
    }

    void setMode(int m) {
        mode = m == SNOW || m == RAIN ? m : OFF;
        sync();
    }

    /** Weather code from Open-Meteo (WMO); rain mode only draws when it reports rain. */
    void setWeatherCode(int code) {
        raining = isRain(code);
        intensity = rainIntensity(code);
        sync();
    }

    void resume() {
        resumed = true;
        lastNs = 0;
        sync();
    }

    void pause() {
        resumed = false;
        sync();
    }

    static boolean isRain(int code) {
        // WMO: 51-67 drizzle/rain, 80-82 thunderstorm with rain.
        return (code >= 51 && code <= 67) || (code >= 80 && code <= 82);
    }

    private static float rainIntensity(int code) {
        if (code >= 64 || code >= 80) return 1f;   // heavy rain, thunderstorm
        if (code >= 58) return 0.8f;             // light/moderate rain
        return 0.5f;                             // drizzle 51-57
    }

    private void sync() {
        boolean active = resumed && ready && mode != OFF && (mode == SNOW || raining);
        if (active) {
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
            if (!ticking) {
                ticking = true;
                lastNs = 0;
                removeCallbacks(tick);
                post(tick);
            }
            invalidate();
        } else {
            ticking = false;
            removeCallbacks(tick);
            if (getVisibility() != INVISIBLE) setVisibility(INVISIBLE);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w <= 0 || h <= 0) return;
        k = Math.max(0.5f, w / 1280f);
        for (int i = 0; i < SNOW_MAX; i++) {
            sx[i] = rnd.nextFloat() * w;
            sy[i] = rnd.nextFloat() * h;
            sr[i] = (1.3f + rnd.nextFloat() * 2.6f) * k;
            sv[i] = (20f + rnd.nextFloat() * 42f) * k;
            sdx[i] = (-14f + rnd.nextFloat() * 28f) * k;
            sw[i] = (8f + rnd.nextFloat() * 20f) * k;
            sp[i] = 0.5f + rnd.nextFloat() * 1.1f;
            st[i] = rnd.nextFloat() * 6.283f;
            sa[i] = 100 + rnd.nextInt(130);
        }
        for (int i = 0; i < RAIN_MAX; i++) {
            rx[i] = (-0.08f + rnd.nextFloat() * 1.16f) * w;
            ry[i] = rnd.nextFloat() * h;
            rl[i] = (26f + rnd.nextFloat() * 52f) * k;
            rv[i] = (720f + rnd.nextFloat() * 620f) * k;
            ra[i] = 50 + rnd.nextInt(110);
        }
        ready = true;
        lastNs = 0;
        sync();
    }

    private void step(float dt) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (mode == SNOW) {
            for (int i = 0; i < SNOW_MAX; i++) {
                st[i] += dt * sp[i];
                float vx = sdx[i] + (float) Math.cos(st[i]) * sw[i];
                sx[i] += vx * dt;
                sy[i] += sv[i] * dt;
                if (sy[i] - sr[i] > h) {
                    sy[i] = -sr[i] * 2;
                    sx[i] = rnd.nextFloat() * w;
                }
                if (sx[i] < -sr[i] * 4) sx[i] = w + sr[i] * 3;
                else if (sx[i] > w + sr[i] * 4) sx[i] = -sr[i] * 3;
            }
        } else if (mode == RAIN) {
            int n = Math.max(1, (int) (RAIN_MAX * intensity));
            for (int i = 0; i < n; i++) {
                ry[i] += rv[i] * dt;
                rx[i] += rv[i] * 0.16f * dt;
                if (ry[i] - rl[i] > h) {
                    ry[i] = -rl[i] - rnd.nextFloat() * h * 0.08f;
                    rx[i] = (-0.08f + rnd.nextFloat() * 1.16f) * w;
                }
                if (rx[i] > w + 40 * k) rx[i] = -40 * k;
            }
        }
    }

    @Override protected void onDraw(Canvas c) {
        if (!ready) return;
        if (mode == SNOW) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.WHITE);
            for (int i = 0; i < SNOW_MAX; i++) {
                p.setAlpha(sa[i]);
                c.drawCircle(sx[i], sy[i], sr[i], p);
            }
        } else if (mode == RAIN && raining) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.5f * k);
            p.setColor(Color.rgb(204, 224, 255));
            int n = Math.max(1, (int) (RAIN_MAX * intensity));
            for (int i = 0; i < n; i++) {
                p.setAlpha(ra[i]);
                c.drawLine(rx[i] - rl[i] * 0.16f, ry[i] - rl[i], rx[i], ry[i], p);
            }
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        ticking = false;
        removeCallbacks(tick);
    }
}
