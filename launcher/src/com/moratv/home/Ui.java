package com.moratv.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.LinearGradient;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Cards, pills and buttons with TV focus behaviour. */
final class Ui {
    private Ui() {}

    static int accent = 0xFFFFB36B;

    static void rounded(View v, final float radiusUnits) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), U.f(radiusUnits));
            }
        });
        v.setClipToOutline(true);
    }

    /** Grow + ring + shadow when focused. */
    static void focusCard(final View card, final View ring, final float scale, final Runnable onFocus) {
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        try { card.setOutlineSpotShadowColor(accent); card.setOutlineAmbientShadowColor(accent); } catch (Throwable ignored) {}
        card.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? scale : 1f).scaleY(has ? scale : 1f)
                    .translationZ(has ? U.f(14) : 0f)
                    .setDuration(has ? 180 : 150).setInterpolator(new DecelerateInterpolator()).start();
            if (ring != null) ring.animate().alpha(has ? 1f : 0f).setDuration(150).start();
            if (has && onFocus != null) onFocus.run();
        });
    }

    static View ring(Context c, float radiusUnits) {
        View r = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.TRANSPARENT);
        g.setCornerRadius(U.f(radiusUnits));
        g.setStroke(Math.max(2, U.s(2.6f)), accent);
        r.setBackground(g);
        r.setAlpha(0f);
        r.setDuplicateParentStateEnabled(false);
        return r;
    }

    /** 16:9 app card: the app's own TV banner, or its icon on a colour wash with the name. */
    static FrameLayout appCard(Context c, Apps.App a, int w, int h) {
        FrameLayout card = new FrameLayout(c);
        card.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        rounded(card, 12);
        card.setElevation(U.f(2));
        if (a.banner != null) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(a.banner);
            card.setBackgroundColor(0xFF15171C);
            card.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        } else {
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {U.mix(a.color, 0xFFFFFFFF, 0.12f), U.mix(a.color, 0xFF000000, 0.45f)});
            card.setBackground(bg);
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(a.icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int is = Math.round(h * 0.46f);
            card.addView(iv, U.flp(is, is, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, h * 0.13f / U.k, 0, 0));
            TextView t = U.text(c, a.label, 11.5f, 0xEEFFFFFF, U.MED);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER);
            card.addView(t, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 8, 0, 8, 9));
        }
        View ring = ring(c, 12);
        card.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        card.setTag(ring);
        card.setContentDescription(a.label);
        return card;
    }

    /** Card for a film or show (artwork with title, optional progress). */
    static FrameLayout mediaCard(Context c, ContinueWatchlist.Item it, int w, int h, boolean showTitle) {
        final FrameLayout card = new FrameLayout(c);
        card.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        rounded(card, 12);
        card.setBackgroundColor(0xFF1A1C22);
        card.setElevation(U.f(2));
        final ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        String art = Img.sized(it.cardArt(), "w500");
        Img.load(c, art, Math.max(w, 320), b -> { if (b != null) { iv.setImageBitmap(b); iv.setAlpha(0f); iv.animate().alpha(1f).setDuration(250).start(); } });
        if (showTitle) {
            View shade = new View(c);
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {0x00000000, 0x00000000, 0xCC000000}));
            card.addView(shade, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            TextView t = U.text(c, it.title, 11.5f, 0xFFFFFFFF, U.MED);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(t, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 10, 0, 10, it.progress() > 0 ? 14 : 9));
        }
        if (it.progress() > 0) {
            View track = new View(c);
            track.setBackground(U.round(0x55FFFFFF, 2));
            card.addView(track, U.flp(U.MATCH, U.s(3), Gravity.BOTTOM, 10, 0, 10, 7));
            View bar = new View(c);
            bar.setBackground(U.round(accent, 2));
            int bw = Math.round((w - U.s(20)) * it.progress());
            card.addView(bar, U.flp(Math.max(U.s(4), bw), U.s(3), Gravity.BOTTOM | Gravity.START, 10, 0, 0, 7));
        }
        View ring = ring(c, 12);
        card.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        card.setTag(ring);
        card.setContentDescription(it.title);
        return card;
    }

    /** Tab / chip that gets a slight accent tint when focused. */
    static TextView pill(Context c, String label, float size) {
        final TextView t = U.text(c, label, size, 0xCCFFFFFF, U.MED);
        t.setGravity(Gravity.CENTER);
        t.setPadding(U.s(16), 0, U.s(16), 0);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setBackground(new ColorDrawable(Color.TRANSPARENT));
        return t;
    }

    static void stylePill(TextView t, boolean focused, boolean selected) {
        if (focused) {
            t.setBackground(U.round(V.accentTint(), 18));
            t.setTextColor(0xB3FFFFFF);
        } else if (selected) {
            t.setBackground(U.ring(U.alpha(accent, 0.22f), accent, 1.5f, 18));
            t.setTextColor(accent);
        } else {
            t.setBackground(new ColorDrawable(Color.TRANSPARENT));
            t.setTextColor(0xB3FFFFFF);
        }
    }

    /** Round icon button for the top capsule. */
    static FrameLayout iconButton(Context c, Icon icon, float sizeUnits, String label) {
        final FrameLayout b = new FrameLayout(c);
        int s = U.s(sizeUnits);
        b.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setContentDescription(label);
        int is = Math.round(s * 0.52f);
        b.addView(icon, U.flp(is, is, Gravity.CENTER));
        b.setOnFocusChangeListener((v, has) -> {
            v.setBackground(has ? U.round(V.accentTint(), sizeUnits / 2f) : null);
            icon.setColor(0xFFFFFFFF);
            v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(140).start();
        });
        return b;
    }

    /** Big rounded button ("Play in Nuvio"). */
    static LinearLayout button(Context c, Icon icon, String label, boolean primary) {
        final LinearLayout b = U.row(c);
        b.setPadding(U.s(primary ? 20 : 18), 0, U.s(22), 0);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        final TextView t = U.text(c, label, 15, 0xFFFFFFFF, U.MED);
        if (icon != null) b.addView(icon, U.llp(U.s(18), U.s(18), 0, 0, 10, 0));
        b.addView(t);
        final Drawable normal = primary ? U.round(0xF2FFFFFF, 24) : U.ring(0x33FFFFFF, 0x55FFFFFF, 1, 24);
        b.setBackground(normal);
        t.setTextColor(primary ? 0xFF101114 : 0xFFFFFFFF);
        if (icon != null) icon.setColor(primary ? 0xFF101114 : 0xFFFFFFFF);
        b.setOnFocusChangeListener((v, has) -> {
            if (has) {
                v.setBackground(U.round(V.accentTint(), 24));
                t.setTextColor(0xFFFFFFFF);
                if (icon != null) icon.setColor(0xFFFFFFFF);
            } else {
                v.setBackground(normal);
                t.setTextColor(primary ? 0xFF101114 : 0xFFFFFFFF);
                if (icon != null) icon.setColor(primary ? 0xFF101114 : 0xFFFFFFFF);
            }
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(140).start();
        });
        return b;
    }

    static View gradient(Context c, GradientDrawable.Orientation o, int... colors) {
        View v = new View(c);
        v.setBackground(new GradientDrawable(o, colors));
        return v;
    }

    static ImageView image(Context c, Bitmap b) {
        ImageView iv = new ImageView(c);
        iv.setImageBitmap(b);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        return iv;
    }

    /** Compact glass toggle used by settings rows. */
    static final class LiquidToggle extends View {
        private static final int GLASS_GREEN = 0xFF00CF55;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float position;
        private int tint = GLASS_GREEN;
        private boolean initialized;
        private ValueAnimator animation;

        LiquidToggle(Context c) {
            super(c);
            setWillNotDraw(false);
        }

        void setChecked(boolean checked, int color) {
            int nextTint = U.mix(GLASS_GREEN, color, 0.12f);
            boolean tintChanged = tint != nextTint;
            tint = nextTint;
            float target = checked ? 1f : 0f;
            setContentDescription(checked ? "On" : "Off");
            if (!initialized) {
                initialized = true;
                position = target;
                invalidate();
                return;
            }
            if (Math.abs(position - target) < 0.001f) {
                if (tintChanged) invalidate();
                return;
            }
            if (animation != null) animation.cancel();
            animation = ValueAnimator.ofFloat(position, target);
            animation.setDuration(190);
            animation.setInterpolator(new DecelerateInterpolator(1.5f));
            animation.addUpdateListener(a -> {
                position = (Float) a.getAnimatedValue();
                invalidate();
            });
            animation.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;

            float trackTop = h * 0.13f;
            RectF track = new RectF(0f, trackTop, w * 0.86f, h - trackTop);
            float trackRadius = track.height() * 0.5f;
            int off = U.alpha(0xFF424953, 0.62f);
            int trackColor = U.mix(off, GLASS_GREEN, position);

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(trackColor);
            paint.setShadowLayer(h * 0.08f, 0f, h * 0.02f,
                    U.alpha(GLASS_GREEN, 0.36f * position));
            canvas.drawRoundRect(track, trackRadius, trackRadius, paint);
            paint.clearShadowLayer();

            float glassWidth = w * 0.78f;
            float glassLeft = (w - glassWidth) * position;
            RectF glass = new RectF(glassLeft, 0f, glassLeft + glassWidth, h);
            float glassRadius = h * 0.5f;
            int glassColor = U.mix(0xFF89939A, tint, position);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, h * 0.085f));
            paint.setColor(U.alpha(glassColor, 0.34f * position));
            paint.setShadowLayer(h * 0.12f, 0f, 0f,
                    U.alpha(glassColor, 0.9f * position));
            canvas.drawRoundRect(glass, glassRadius, glassRadius, paint);
            paint.clearShadowLayer();

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(0x16FFFFFF);
            paint.setShadowLayer(h * 0.16f, 0f, h * 0.02f,
                    U.alpha(glassColor, 0.86f * position));
            canvas.drawRoundRect(glass, glassRadius, glassRadius, paint);
            paint.clearShadowLayer();

            paint.setShader(new LinearGradient(glass.left, glass.top, glass.left, glass.bottom,
                    new int[] {0x38FFFFFF, 0x08FFFFFF, 0x2CFFFFFF},
                    new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(glass, glassRadius, glassRadius, paint);
            paint.setShader(null);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, h * 0.065f));
            paint.setShader(new LinearGradient(glass.left, glass.top, glass.left, glass.bottom,
                    new int[] {
                            U.mix(0xFF52616A, 0xFF006B30, position),
                            U.mix(0xFFB9C4C9, tint, position),
                            U.mix(0xFFB9C4C9, tint, position),
                            0xCFFFFFFF,
                            U.mix(0xFFF0F7F3, tint, position)
                    },
                    new float[] {0f, 0.22f, 0.65f, 0.83f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(glass, glassRadius, glassRadius, paint);
            paint.setShader(null);

            RectF innerRim = new RectF(glass.left + h * 0.055f, h * 0.055f,
                    glass.right - h * 0.055f, h * 0.945f);
            paint.setStrokeWidth(Math.max(1f, h * 0.022f));
            paint.setShader(new LinearGradient(glass.left, innerRim.top,
                    glass.left, innerRim.bottom,
                    new int[] {
                            U.alpha(tint, 0.35f * position),
                            0x38FFFFFF,
                            0xCFFFFFFF,
                            U.alpha(tint, 0.7f * position)
                    },
                    new float[] {0f, 0.55f, 0.84f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(innerRim, innerRim.height() * 0.5f,
                    innerRim.height() * 0.5f, paint);
            paint.setShader(null);

            RectF topShine = new RectF(glass.left + h * 0.22f, h * 0.07f,
                    glass.right - h * 0.11f, h * 0.17f);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(topShine.left, topShine.top,
                    topShine.left, topShine.bottom,
                    new int[] {0xA6FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(topShine, topShine.height() * 0.5f,
                    topShine.height() * 0.5f, paint);
            paint.setShader(null);

            RectF lowerShine = new RectF(glass.left + h * 0.23f, h * 0.82f,
                    glass.right - h * 0.10f, h * 0.90f);
            paint.setShader(new LinearGradient(lowerShine.left, lowerShine.top,
                    lowerShine.left, lowerShine.bottom,
                    new int[] {0x00FFFFFF, 0xDFFFFFFF}, null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(lowerShine, lowerShine.height() * 0.5f,
                    lowerShine.height() * 0.5f, paint);
            paint.setShader(null);
        }
    }

    /** Uses the liquid-glass switch only in that theme; Classic retains its original toggle. */
    static final class SettingsToggle extends FrameLayout {
        private final LiquidToggle liquidToggle;
        private final View classicTrack;
        private final View classicKnob;
        private final boolean compact;

        SettingsToggle(Context c, boolean compact) {
            super(c);
            this.compact = compact;
            if (V.isLiquid()) {
                liquidToggle = new LiquidToggle(c);
                classicTrack = null;
                classicKnob = null;
                addView(liquidToggle, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            } else {
                liquidToggle = null;
                classicTrack = new View(c);
                classicKnob = new View(c);
                addView(classicTrack, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
                int knobSize = compact ? 16 : 18;
                int margin = compact ? 2 : 3;
                addView(classicKnob, U.flp(U.s(knobSize), U.s(knobSize),
                        Gravity.CENTER_VERTICAL | Gravity.START, margin, 0, margin, 0));
            }
        }

        void setChecked(boolean checked, int color) {
            if (liquidToggle != null) {
                liquidToggle.setChecked(checked, color);
                return;
            }
            classicTrack.setBackground(U.round(checked ? color : 0x40FFFFFF, compact ? 10 : 12));
            classicKnob.setBackground(U.round(0xFFFFFFFF, compact ? 8 : 9));
            classicKnob.setTranslationX(checked ? U.f(compact ? 18 : 20) : 0f);
        }
    }
}
