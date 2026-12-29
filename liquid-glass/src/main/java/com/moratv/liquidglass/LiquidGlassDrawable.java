/*
 * Copyright (C) 2026 MoraTV contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.moratv.liquidglass;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Draws a rounded glass surface over a caller-provided backdrop image.
 *
 * <p>The source bitmap can be a blurred snapshot of the scene behind the view. The drawable does
 * not capture views itself, which keeps backdrop ownership and refresh timing with the host app.</p>
 */
public final class LiquidGlassDrawable extends Drawable {
    private final Paint backdropPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF sourceRect = new RectF();
    private final Matrix bitmapMatrix = new Matrix();

    private Bitmap backdrop;
    private BitmapShader backdropShader;
    private ColorFilter colorFilter;
    private float radius;
    private float sheen = 1f;
    private float rim = 1f;
    private float rimWidth = 1f;
    private float lit;
    private int tintColor = 0x52101820;
    private int fallbackColor = 0xCC171A20;
    private int edgeColor = Color.TRANSPARENT;
    private int alpha = 255;
    private boolean gradientsDirty = true;

    /** @param radiusPx corner radius in pixels */
    public LiquidGlassDrawable(float radiusPx) {
        setRadius(radiusPx);
        rimPaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStyle(Paint.Style.STROKE);
    }

    /**
     * Sets a backdrop and samples its full bounds. Pass a refreshed, preferably blurred bitmap from
     * the host when the scene changes.
     */
    public void setBackdrop(Bitmap bitmap) {
        if (bitmap == null) {
            setBackdrop(null, null);
            return;
        }
        setBackdrop(bitmap, new RectF(0f, 0f, bitmap.getWidth(), bitmap.getHeight()));
    }

    /**
     * Sets a backdrop and the source rectangle to map into this drawable's bounds.
     * Portions outside the bitmap use its nearest edge pixels.
     *
     * @throws IllegalArgumentException if the rectangle is empty
     */
    public void setBackdrop(Bitmap bitmap, RectF sourceBounds) {
        if (bitmap == null) {
            if (backdrop == null) return;
            backdrop = null;
            backdropShader = null;
            sourceRect.setEmpty();
        } else {
            if (bitmap.isRecycled()) {
                throw new IllegalArgumentException("Backdrop bitmap is recycled");
            }
            if (sourceBounds == null || sourceBounds.isEmpty()) {
                throw new IllegalArgumentException("Source bounds must not be empty");
            }
            if (bitmap == backdrop && sourceRect.equals(sourceBounds)) return;
            boolean newBitmap = bitmap != backdrop;
            backdrop = bitmap;
            sourceRect.set(sourceBounds);
            if (newBitmap) {
                backdropShader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }
        }
        invalidateSelf();
    }

    /** Recreates the shader after the host mutates pixels in the same backdrop bitmap. */
    public void refreshBackdrop() {
        if (backdrop == null || backdrop.isRecycled()) return;
        backdropShader = new BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        invalidateSelf();
    }

    public void setRadius(float radiusPx) {
        float next = Math.max(0f, radiusPx);
        if (radius == next) return;
        radius = next;
        invalidateSelf();
    }

    /** Sets the translucent color layered over the backdrop. */
    public void setTintColor(int color) {
        if (tintColor == color) return;
        tintColor = color;
        invalidateSelf();
    }

    /** Sets the opaque fill used until a backdrop bitmap is supplied. */
    public void setFallbackColor(int color) {
        if (fallbackColor == color) return;
        fallbackColor = color;
        invalidateSelf();
    }

    /** Controls the top-to-bottom specular reflection, clamped to 0..1.5. */
    public void setSheen(float strength) {
        float next = clamp(strength, 0f, 1.5f);
        if (sheen == next) return;
        sheen = next;
        gradientsDirty = true;
        invalidateSelf();
    }

    /** Controls the bright rim, clamped to 0..1.5. */
    public void setRim(float strength) {
        float next = clamp(strength, 0f, 1.5f);
        if (rim == next) return;
        rim = next;
        gradientsDirty = true;
        invalidateSelf();
    }

    public void setRimWidth(float widthPx) {
        float next = Math.max(0f, widthPx);
        if (rimWidth == next) return;
        rimWidth = next;
        invalidateSelf();
    }

    /** Adds a soft white lift to the tint, suitable for a focused control. */
    public void setLit(float amount) {
        float next = clamp(amount, 0f, 1f);
        if (lit == next) return;
        lit = next;
        invalidateSelf();
    }

    /** Optional thin outline that helps glass remain visible over bright backdrops. */
    public void setEdgeColor(int color) {
        if (edgeColor == color) return;
        edgeColor = color;
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        gradientsDirty = true;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;

        rect.set(bounds);
        float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);
        updateGradients(bounds);

        if (backdrop != null && !backdrop.isRecycled() && backdropShader != null) {
            bitmapMatrix.setRectToRect(sourceRect, rect, Matrix.ScaleToFit.FILL);
            backdropShader.setLocalMatrix(bitmapMatrix);
            backdropPaint.setShader(backdropShader);
            backdropPaint.setAlpha(alpha);
            backdropPaint.setColorFilter(colorFilter);
            canvas.drawRoundRect(rect, r, r, backdropPaint);
        } else {
            fillPaint.setColor(fallbackColor);
            fillPaint.setAlpha((Color.alpha(fallbackColor) * alpha) / 255);
            fillPaint.setColorFilter(colorFilter);
            canvas.drawRoundRect(rect, r, r, fillPaint);
        }

        fillPaint.setShader(null);
        fillPaint.setColor(lift(tintColor, lit * 0.26f));
        fillPaint.setAlpha((Color.alpha(fillPaint.getColor()) * alpha) / 255);
        fillPaint.setColorFilter(colorFilter);
        canvas.drawRoundRect(rect, r, r, fillPaint);

        sheenPaint.setAlpha(alpha);
        sheenPaint.setColorFilter(colorFilter);
        canvas.drawRoundRect(rect, r, r, sheenPaint);

        if (edgeColor != Color.TRANSPARENT) {
            edgePaint.setColor(edgeColor);
            edgePaint.setColorFilter(colorFilter);
            edgePaint.setAlpha((Color.alpha(edgeColor) * alpha) / 255);
            edgePaint.setStrokeWidth(Math.max(1f, rimWidth));
            rect.inset(edgePaint.getStrokeWidth() / 2f, edgePaint.getStrokeWidth() / 2f);
            canvas.drawRoundRect(rect, Math.max(0f, r - edgePaint.getStrokeWidth() / 2f),
                    Math.max(0f, r - edgePaint.getStrokeWidth() / 2f), edgePaint);
            rect.set(bounds);
        }

        if (rim > 0f && rimWidth > 0f) {
            rimPaint.setAlpha(alpha);
            rimPaint.setColorFilter(colorFilter);
            rimPaint.setStrokeWidth(rimWidth);
            rect.inset(rimWidth / 2f, rimWidth / 2f);
            float innerRadius = Math.max(0f, r - rimWidth / 2f);
            canvas.drawRoundRect(rect, innerRadius, innerRadius, rimPaint);
        }
    }

    private void updateGradients(Rect bounds) {
        if (!gradientsDirty) return;
        float top = bounds.top;
        float bottom = bounds.bottom;
        int[] sheenColors = {
                withAlpha(Color.WHITE, 0.17f * sheen),
                withAlpha(Color.WHITE, 0.045f * sheen),
                withAlpha(Color.WHITE, 0f),
                withAlpha(Color.WHITE, 0.055f * sheen)
        };
        sheenPaint.setShader(new LinearGradient(
                bounds.left, top, bounds.left, bottom, sheenColors,
                new float[]{0f, 0.25f, 0.72f, 1f}, Shader.TileMode.CLAMP));

        int[] rimColors = {
                withAlpha(Color.WHITE, 0.48f * rim),
                withAlpha(Color.WHITE, 0.10f * rim),
                withAlpha(Color.WHITE, 0.24f * rim)
        };
        rimPaint.setShader(new LinearGradient(
                bounds.left, top, bounds.left + bounds.width() * 0.65f, bottom, rimColors,
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        gradientsDirty = false;
    }

    private static int lift(int color, float amount) {
        float t = clamp(amount, 0f, 1f);
        return Color.argb(Color.alpha(color),
                channel(Color.red(color), t),
                channel(Color.green(color), t),
                channel(Color.blue(color), t));
    }

    private static int channel(int value, float amount) {
        return Math.round(value + (255 - value) * amount);
    }

    private static int withAlpha(int color, float fraction) {
        return Color.argb(Math.round(255f * clamp(fraction, 0f, 1f)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public void setAlpha(int alpha) {
        int next = Math.round(clamp(alpha, 0, 255));
        if (this.alpha == next) return;
        this.alpha = next;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        if (this.colorFilter == colorFilter) return;
        this.colorFilter = colorFilter;
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
