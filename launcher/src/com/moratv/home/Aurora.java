package com.moratv.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * A slow, living backdrop in the spirit of Gen TV OS's liquid wall: soft colour fields drift
 * behind the glass so the panels have something to bend and tint. Used by the liquid glass theme.
 */
final class Aurora extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final long born = System.currentTimeMillis();
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!isAttachedToWindow()) return;
            invalidate();
            postDelayed(this, 50);
        }
    };

    public Aurora(Context c) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setBackgroundColor(V.BG);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        removeCallbacks(tick);
        post(tick);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        float t = (System.currentTimeMillis() - born) / 1000f;
        paint(c, getWidth(), getHeight(), t, V.BG, V.accent());
    }

    /** Paints the drifting colour fields into any canvas (also used for blurred glass snapshots). */
    static void paint(Canvas c, float w, float h, float t, int bg, int accent) {
        if (w <= 0 || h <= 0) return;
        c.drawColor(bg);
        int cyan = U.mix(0xFF38C8FF, accent, 0.35f);
        int violet = U.mix(0xFF8A6CFF, accent, 0.45f);
        int warm = U.mix(0xFFFF9A6B, accent, 0.35f);
        float s = Math.min(w, h);
        blob(c, w * (0.20f + 0.10f * (float) Math.sin(t * 0.23f)),
                h * (0.28f + 0.12f * (float) Math.cos(t * 0.19f)),
                s * (0.62f + 0.06f * (float) Math.sin(t * 0.31f)), accent, 0.46f);
        blob(c, w * (0.78f + 0.08f * (float) Math.cos(t * 0.17f)),
                h * (0.22f + 0.10f * (float) Math.sin(t * 0.27f)),
                s * 0.58f, cyan, 0.32f);
        blob(c, w * (0.62f + 0.12f * (float) Math.sin(t * 0.21f + 1.2f)),
                h * (0.82f + 0.08f * (float) Math.cos(t * 0.25f)),
                s * 0.70f, violet, 0.34f);
        blob(c, w * (0.16f + 0.10f * (float) Math.cos(t * 0.15f + 2.0f)),
                h * (0.88f + 0.06f * (float) Math.sin(t * 0.22f)),
                s * 0.46f, warm, 0.20f);

        // Tighter bright highlights: high-contrast edges for the lens to bend and disperse.
        blob(c, w * (0.34f + 0.06f * (float) Math.sin(t * 0.28f + 0.7f)),
                h * (0.18f + 0.05f * (float) Math.cos(t * 0.21f)),
                s * 0.16f, 0xFFFFE7D2, 0.34f);
        blob(c, w * (0.86f + 0.04f * (float) Math.cos(t * 0.19f + 1.4f)),
                h * (0.66f + 0.06f * (float) Math.sin(t * 0.24f)),
                s * 0.19f, U.mix(0xFF9AD8FF, accent, 0.25f), 0.30f);

        // A slow diagonal sheen, like light moving across curved glass.
        float a = (float) Math.sin(t * 0.35f);
        Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        sheen.setShader(new LinearGradient(0, 0, w, h,
                new int[] {0x00FFFFFF, 0x10FFFFFF, 0x00FFFFFF},
                new float[] {Math.max(0f, 0.20f + a * 0.14f), 0.5f, Math.min(1f, 0.78f + a * 0.14f)},
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, sheen);

        // Keep the edges calm so text stays readable.
        Paint vignette = new Paint(Paint.ANTI_ALIAS_FLAG);
        vignette.setShader(new LinearGradient(0, 0, 0, h,
                new int[] {0x66000000, 0x00000000, 0x00000000, 0x8C000000},
                new float[] {0f, 0.25f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, vignette);
    }

    private static void blob(Canvas c, float cx, float cy, float r, int color, float alpha) {
        if (r <= 0.5f) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(cx, cy, r,
                new int[] {U.alpha(color, alpha), U.alpha(color, alpha * 0.35f), U.alpha(color, 0f)},
                new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, p);
    }
}
