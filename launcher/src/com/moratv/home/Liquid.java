package com.moratv.home;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import java.util.WeakHashMap;

/**
 * Motion helpers adapted from Gen TV OS's spring/Jelly tiles: focus lifts a control with a little
 * overshoot, tilts it along the direction it was reached from and settles back like a drop of
 * liquid; rows and tiles also emerge with a short spring when a page fills.
 */
final class Liquid {
    private static final WeakHashMap<View, ValueAnimator> FOCUS = new WeakHashMap<>();
    private static final WeakHashMap<View, ValueAnimator> EMERGE = new WeakHashMap<>();
    private static int dirX, dirY;

    private Liquid() {}

    /** Remember the remote arrow direction so the next focused control can lean into it. */
    static void towards(KeyEvent e) {
        if (!V.isLiquid() || e == null || e.getAction() != KeyEvent.ACTION_DOWN) return;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT: dirX = -1; dirY = 0; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: dirX = 1; dirY = 0; break;
            case KeyEvent.KEYCODE_DPAD_UP: dirX = 0; dirY = -1; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: dirX = 0; dirY = 1; break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: dirX = 0; dirY = 0; break;
            default: break;
        }
    }

    static void toward(int x, int y) {
        if (!V.isLiquid()) return;
        dirX = x;
        dirY = y;
    }

    /** Lifts and lightly tilts a control in the liquid glass theme. Call only when V.isLiquid(). */
    static void focus(final View v, final boolean focused, final float scale) {
        if (v == null || !V.isLiquid()) return;

        ValueAnimator old = FOCUS.remove(v);
        if (old != null) old.cancel();
        ValueAnimator emerge = EMERGE.remove(v);
        if (emerge != null) emerge.cancel();
        v.animate().cancel();
        v.setAlpha(1f);
        if (v.getWidth() > 0 && v.getHeight() > 0) {
            v.setPivotX(v.getWidth() / 2f);
            v.setPivotY(v.getHeight() / 2f);
        }
        try { v.setCameraDistance(12000f * v.getResources().getDisplayMetrics().density); } catch (Throwable ignored) {}

        float fromS = v.getScaleX();
        float toS = focused ? scale : 1f;
        float fromZ = v.getTranslationZ();
        float toZ = focused ? V.dpf(6f) : 0f;
        float tilt = focused ? (dirX != 0 ? dirX * 7f : 0f) : 0f;
        float tiltX = focused ? (dirY != 0 ? -dirY * 5f : 0f) : 0f;
        float fromRY = v.getRotationY();
        float fromRX = v.getRotationX();
        float fromY = v.getTranslationY();
        float toY = 0f;

        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(focused ? 330 : 220);
        a.setInterpolator(focused ? new OvershootInterpolator(1.45f) : new DecelerateInterpolator(2f));
        a.addUpdateListener(anim -> {
            float t = (Float) anim.getAnimatedValue();
            float s = fromS + (toS - fromS) * t;
            v.setScaleX(s);
            v.setScaleY(s);
            v.setTranslationZ(fromZ + (toZ - fromZ) * Math.max(0f, Math.min(1f, t)));
            if (focused) {
                v.setRotationY(fromRY + (tilt - fromRY) * t);
                v.setRotationX(fromRX + (tiltX - fromRX) * t);
                if (fromY != 0f) v.setTranslationY(fromY + (toY - fromY) * t);
            } else {
                v.setRotationY(fromRY * (1f - t));
                v.setRotationX(fromRX * (1f - t));
            }
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationCancel(Animator animation) {}
            @Override public void onAnimationEnd(Animator animation) {
                if (FOCUS.get(v) == animation) FOCUS.remove(v);
                if (!focused) {
                    v.setTranslationZ(0f);
                    v.setRotationY(0f);
                    v.setRotationX(0f);
                }
            }
        });
        FOCUS.put(v, a);
        a.start();
    }

    static void clearFocus(View v) {
        ValueAnimator old = FOCUS.remove(v);
        if (old != null) old.cancel();
    }

    /** Springy entrance for newly filled tiles and rows. */
    static void emerge(final View v, int index) {
        if (v == null || !V.isLiquid()) return;
        if (FOCUS.containsKey(v)) {
            v.setAlpha(1f);
            return;
        }
        ValueAnimator old = EMERGE.remove(v);
        if (old != null) old.cancel();
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(V.dpf(16f + Math.min(index, 5) * 2.5f));
        v.setScaleX(0.92f);
        v.setScaleY(0.92f);
        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setStartDelay(Math.min(index * 28L, 240L));
        a.setDuration(460);
        a.setInterpolator(new OvershootInterpolator(0.85f));
        a.addUpdateListener(anim -> {
            if (FOCUS.containsKey(v)) {
                v.setAlpha(1f);
                return;
            }
            float t = (Float) anim.getAnimatedValue();
            float s = 0.92f + 0.08f * t;
            v.setAlpha(Math.min(1f, Math.max(0f, t * 1.8f)));
            v.setTranslationY(V.dpf(16f + Math.min(index, 5) * 2.5f) * (1f - t));
            v.setScaleX(s);
            v.setScaleY(s);
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (EMERGE.get(v) == animation) EMERGE.remove(v);
                if (!FOCUS.containsKey(v)) {
                    v.setAlpha(1f);
                    v.setTranslationY(0f);
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                }
            }
        });
        EMERGE.put(v, a);
        a.start();
    }

    /** A gentle pop when opening an overlay. */
    static void popIn(final View v) {
        if (!V.isLiquid()) return;
        v.setScaleX(0.94f);
        v.setScaleY(0.94f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(340)
                .setInterpolator(new OvershootInterpolator(1.2f)).start();
    }
}
