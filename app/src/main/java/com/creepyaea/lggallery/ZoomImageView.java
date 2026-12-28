package com.creepyaea.lggallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.drawable.BitmapDrawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/** ImageView con zoom de pellizco, doble toque, paneo y swipe para cambiar de foto. */
public class ZoomImageView extends ImageView {
    public interface Listener {
        void onSwipe(int dir); // -1 anterior, +1 siguiente
        void onTap();
        /** Arrastre horizontal sin zoom: dx total desde que bajó el dedo (hoja). */
        default void onDrag(float dx) {}
        /** Soltó el arrastre: dx total y velocidad px/s. */
        default void onDragEnd(float dx, float vx) {}
    }

    private final Matrix matrix = new Matrix();
    private float scale = 1f, transX = 0f, transY = 0f;
    private float lastX, lastY, downX, downY, lastMoveX, velX;
    private long downTime, lastMoveTime;
    private boolean dragging;
    private Listener listener;
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;

    public ZoomImageView(Context ctx) {
        super(ctx);
        setScaleType(ScaleType.MATRIX);
        scaleDetector = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float ns = Math.max(1f, Math.min(6f, scale * d.getScaleFactor()));
                float f = ns / scale;
                transX = d.getFocusX() - (d.getFocusX() - transX) * f;
                transY = d.getFocusY() - (d.getFocusY() - transY) * f;
                scale = ns;
                apply();
                return true;
            }
        });
        gestureDetector = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (scale > 1.05f) reset(); else {
                    scale = 2.5f;
                    transX = e.getX() - e.getX() * scale;
                    transY = e.getY() - e.getY() * scale;
                    apply();
                }
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (listener != null) listener.onTap();
                return true;
            }
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (scale <= 1.05f && e1 != null && Math.abs(vx) > 700 && Math.abs(vx) > Math.abs(vy) * 1.5f) {
                    if (listener != null) listener.onSwipe(vx < 0 ? 1 : -1);
                    return true;
                }
                return false;
            }
        });
    }

    public void setListener(Listener l) { listener = l; }

    @Override public void setImageBitmap(Bitmap bmp) {
        super.setImageBitmap(bmp);
        reset();
    }

    public void reset() { scale = 1f; transX = 0f; transY = 0f; apply(); }

    private void apply() {
        if (getDrawable() instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) getDrawable()).getBitmap();
            if (b != null && getWidth() > 0) {
                float base = Math.min((float) getWidth() / b.getWidth(), (float) getHeight() / b.getHeight());
                float w = b.getWidth() * base * scale, h = b.getHeight() * base * scale;
                // Limitar paneo
                transX = w <= getWidth() ? (getWidth() - w) / 2f
                        : Math.max(getWidth() - w, Math.min(0f, transX));
                transY = h <= getHeight() ? (getHeight() - h) / 2f
                        : Math.max(getHeight() - h, Math.min(0f, transY));
                matrix.setScale(base * scale, base * scale);
                matrix.postTranslate(transX, transY);
                setImageMatrix(matrix);
                return;
            }
        }
        matrix.reset();
        setImageMatrix(matrix);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        apply();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        scaleDetector.onTouchEvent(e);
        gestureDetector.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = downX = lastMoveX = e.getX();
                lastY = downY = e.getY();
                downTime = lastMoveTime = e.getEventTime();
                velX = 0f; dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (scale > 1.05f && e.getPointerCount() == 1) {
                    transX += e.getX() - lastX;
                    transY += e.getY() - lastY;
                    apply();
                } else if (scale <= 1.05f && e.getPointerCount() == 1) {
                    float dx = e.getX() - downX, dy = e.getY() - downY;
                    if (!dragging && Math.abs(dx) > 24f && Math.abs(dx) > Math.abs(dy) * 1.4f)
                        dragging = true;
                    if (dragging && listener != null) listener.onDrag(dx);
                    long dt = e.getEventTime() - lastMoveTime;
                    if (dt > 0) velX = (e.getX() - lastMoveX) * 1000f / dt;
                    lastMoveX = e.getX(); lastMoveTime = e.getEventTime();
                }
                lastX = e.getX(); lastY = e.getY();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging && listener != null)
                    listener.onDragEnd(e.getX() - downX, velX);
                dragging = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (dragging && listener != null) listener.onDragEnd(0f, 0f);
                dragging = false;
                break;
        }
        return true;
    }
    public boolean isZoomed() { return scale > 1.05f; }
}
