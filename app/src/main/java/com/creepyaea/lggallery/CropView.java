package com.creepyaea.lggallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * v24: editor de recorte. Imagen centrada, rectángulo arrastrable por
 * esquinas/bordes/interior, cuadrícula de tercios y oscurecido exterior.
 */
public class CropView extends View {
    private Bitmap bmp;
    private final RectF imgRect = new RectF();   // dónde se dibuja la foto
    private final RectF crop = new RectF();      // rectángulo de recorte (px vista)
    private float aspect = 0f;                   // 0 = libre
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static final int NONE = 0, MOVE = 1, TL = 2, TR = 3, BL = 4, BR = 5,
            LEFT = 6, RIGHT = 7, TOP = 8, BOTTOM = 9;
    private int dragMode = NONE;
    private float lastX, lastY;

    public CropView(Context ctx) {
        super(ctx);
        setBackgroundColor(Color.BLACK);
    }

    public void setBitmap(Bitmap b) {
        bmp = b;
        requestLayout();
        invalidate();
    }

    public Bitmap bitmap() { return bmp; }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        layoutImage();
    }

    private void layoutImage() {
        if (bmp == null || getWidth() == 0) return;
        float pad = dp(16);
        float availW = getWidth() - pad * 2;
        float availH = getHeight() - pad * 2;
        float scale = Math.min(availW / bmp.getWidth(), availH / bmp.getHeight());
        float dw = bmp.getWidth() * scale;
        float dh = bmp.getHeight() * scale;
        float left = (getWidth() - dw) / 2f;
        float top = (getHeight() - dh) / 2f;
        boolean first = imgRect.isEmpty();
        imgRect.set(left, top, left + dw, top + dh);
        if (first || crop.isEmpty()) {
            float ix = dw * 0.08f, iy = dh * 0.08f;
            crop.set(left + ix, top + iy, left + dw - ix, top + dh - iy);
            if (aspect > 0) applyAspect();
        } else {
            clampCrop();
        }
    }

    /** Proporción fija (ancho/alto) o 0 para libre. */
    public void setAspect(float a) {
        aspect = a;
        if (aspect > 0 && !imgRect.isEmpty()) applyAspect();
        invalidate();
    }

    private void applyAspect() {
        float cx = crop.centerX(), cy = crop.centerY();
        float w = crop.width();
        float h = w / aspect;
        if (h > imgRect.height()) { h = imgRect.height(); w = h * aspect; }
        if (w > imgRect.width()) { w = imgRect.width(); h = w / aspect; }
        crop.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        clampCrop();
        // Reajustar tras clampar manteniendo proporción si se puede.
        float cur = crop.width() / Math.max(1f, crop.height());
        if (Math.abs(cur - aspect) > 0.01f) {
            float nh = crop.width() / aspect;
            if (crop.top + nh <= imgRect.bottom) crop.bottom = crop.top + nh;
            else crop.right = crop.left + crop.height() * aspect;
            clampCrop();
        }
    }

    private void clampCrop() {
        float min = dp(48);
        if (crop.width() < min) crop.right = crop.left + min;
        if (crop.height() < min) crop.bottom = crop.top + min;
        if (crop.left < imgRect.left) {
            crop.right += imgRect.left - crop.left;
            crop.left = imgRect.left;
        }
        if (crop.top < imgRect.top) {
            crop.bottom += imgRect.top - crop.top;
            crop.top = imgRect.top;
        }
        if (crop.right > imgRect.right) {
            crop.left -= crop.right - imgRect.right;
            crop.right = imgRect.right;
        }
        if (crop.bottom > imgRect.bottom) {
            crop.top -= crop.bottom - imgRect.bottom;
            crop.bottom = imgRect.bottom;
        }
        crop.left = Math.max(imgRect.left, crop.left);
        crop.top = Math.max(imgRect.top, crop.top);
        crop.right = Math.min(imgRect.right, crop.right);
        crop.bottom = Math.min(imgRect.bottom, crop.bottom);
    }

    /** Fracciones [left, top, right, bottom] del recorte sobre la foto. */
    public float[] cropFractions() {
        if (imgRect.isEmpty()) return new float[]{0, 0, 1, 1};
        float w = imgRect.width(), h = imgRect.height();
        return new float[]{
                clamp01((crop.left - imgRect.left) / w),
                clamp01((crop.top - imgRect.top) / h),
                clamp01((crop.right - imgRect.left) / w),
                clamp01((crop.bottom - imgRect.top) / h)};
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (bmp == null) return;
        if (imgRect.isEmpty()) layoutImage();
        c.drawBitmap(bmp, null, imgRect, paint);
        // Oscurecer fuera del recorte.
        paint.setColor(0xB3000000);
        paint.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, getWidth(), crop.top, paint);
        c.drawRect(0, crop.bottom, getWidth(), getHeight(), paint);
        c.drawRect(0, crop.top, crop.left, crop.bottom, paint);
        c.drawRect(crop.right, crop.top, getWidth(), crop.bottom, paint);
        // Tercios.
        paint.setColor(0x88FFFFFF);
        paint.setStrokeWidth(dp(1));
        paint.setStyle(Paint.Style.STROKE);
        for (int i = 1; i <= 2; i++) {
            float x = crop.left + crop.width() * i / 3f;
            float y = crop.top + crop.height() * i / 3f;
            c.drawLine(x, crop.top, x, crop.bottom, paint);
            c.drawLine(crop.left, y, crop.right, y, paint);
        }
        // Marco y esquinas.
        paint.setColor(Color.WHITE);
        paint.setStrokeWidth(dp(2));
        c.drawRect(crop, paint);
        paint.setStrokeWidth(dp(4));
        float len = dp(22);
        // TL
        c.drawLine(crop.left, crop.top, crop.left + len, crop.top, paint);
        c.drawLine(crop.left, crop.top, crop.left, crop.top + len, paint);
        // TR
        c.drawLine(crop.right - len, crop.top, crop.right, crop.top, paint);
        c.drawLine(crop.right, crop.top, crop.right, crop.top + len, paint);
        // BL
        c.drawLine(crop.left, crop.bottom - len, crop.left, crop.bottom, paint);
        c.drawLine(crop.left, crop.bottom, crop.left + len, crop.bottom, paint);
        // BR
        c.drawLine(crop.right, crop.bottom - len, crop.right, crop.bottom, paint);
        c.drawLine(crop.right - len, crop.bottom, crop.right, crop.bottom, paint);
    }

    private int hitMode(float x, float y) {
        float t = dp(36);
        boolean nearL = Math.abs(x - crop.left) <= t;
        boolean nearR = Math.abs(x - crop.right) <= t;
        boolean nearT = Math.abs(y - crop.top) <= t;
        boolean nearB = Math.abs(y - crop.bottom) <= t;
        boolean inX = x >= crop.left - t && x <= crop.right + t;
        boolean inY = y >= crop.top - t && y <= crop.bottom + t;
        if (nearL && nearT) return TL;
        if (nearR && nearT) return TR;
        if (nearL && nearB) return BL;
        if (nearR && nearB) return BR;
        if (nearL && inY) return LEFT;
        if (nearR && inY) return RIGHT;
        if (nearT && inX) return TOP;
        if (nearB && inX) return BOTTOM;
        if (crop.contains(x, y)) return MOVE;
        return NONE;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragMode = hitMode(x, y);
                lastX = x; lastY = y;
                return dragMode != NONE;
            case MotionEvent.ACTION_MOVE: {
                if (dragMode == NONE) return false;
                float dx = x - lastX, dy = y - lastY;
                lastX = x; lastY = y;
                float min = dp(48);
                switch (dragMode) {
                    case MOVE:
                        crop.offset(dx, dy);
                        break;
                    case LEFT: case TL: case BL:
                        crop.left = Math.min(crop.right - min,
                                Math.max(imgRect.left, crop.left + dx));
                        if (dragMode == TL)
                            crop.top = Math.min(crop.bottom - min,
                                    Math.max(imgRect.top, crop.top + dy));
                        if (dragMode == BL)
                            crop.bottom = Math.max(crop.top + min,
                                    Math.min(imgRect.bottom, crop.bottom + dy));
                        break;
                    case RIGHT: case TR: case BR:
                        crop.right = Math.max(crop.left + min,
                                Math.min(imgRect.right, crop.right + dx));
                        if (dragMode == TR)
                            crop.top = Math.min(crop.bottom - min,
                                    Math.max(imgRect.top, crop.top + dy));
                        if (dragMode == BR)
                            crop.bottom = Math.max(crop.top + min,
                                    Math.min(imgRect.bottom, crop.bottom + dy));
                        break;
                    case TOP:
                        crop.top = Math.min(crop.bottom - min,
                                Math.max(imgRect.top, crop.top + dy));
                        break;
                    case BOTTOM:
                        crop.bottom = Math.max(crop.top + min,
                                Math.min(imgRect.bottom, crop.bottom + dy));
                        break;
                }
                if (aspect > 0 && dragMode != MOVE) enforceAspectDrag();
                clampCrop();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragMode = NONE;
                return true;
        }
        return super.onTouchEvent(e);
    }

    /** Al arrastrar con proporción fija, el alto sigue al ancho (o al revés). */
    private void enforceAspectDrag() {
        boolean widthDriven = dragMode == LEFT || dragMode == RIGHT
                || dragMode == TL || dragMode == TR
                || dragMode == BL || dragMode == BR;
        if (widthDriven) {
            float h = crop.width() / aspect;
            if (dragMode == TL || dragMode == TR) crop.top = crop.bottom - h;
            else crop.bottom = crop.top + h;
            if (crop.top < imgRect.top || crop.bottom > imgRect.bottom) {
                crop.top = Math.max(imgRect.top, crop.top);
                crop.bottom = Math.min(imgRect.bottom, crop.bottom);
                float w = crop.height() * aspect;
                if (dragMode == TL || dragMode == BL) crop.left = crop.right - w;
                else crop.right = crop.left + w;
            }
        } else {
            float w = crop.height() * aspect;
            float cx = crop.centerX();
            crop.left = cx - w / 2f;
            crop.right = cx + w / 2f;
        }
    }
}
