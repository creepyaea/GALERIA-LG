package com.creepyaea.lggallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.drawable.BitmapDrawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.animation.ValueAnimator;
import android.view.ScaleGestureDetector;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;

/** ImageView con zoom de pellizco, doble toque, paneo y swipe para cambiar de foto. */
public class ZoomImageView extends ImageView {
    public interface Listener {
        void onSwipe(int dir); // -1 anterior, +1 siguiente
        void onTap();
        /** v41: el gesto se bloqueo como arrastre horizontal de pagina. */
        default void onDragStart() {}
        /** Arrastre horizontal sin zoom: dx total desde que bajó el dedo. */
        default void onDrag(float dx) {}
        /** v41: pellizco/cancelacion a mitad del arrastre de pagina. */
        default void onDragCancel() {}
        /** Soltó el arrastre: dx total y velocidad px/s. */
        default void onDragEnd(float dx, float vx) {}
        /** v37: zoom/paneo asentado, para decodificar la region visible. */
        default void onZoomSettled(float scale) {}
    }

    private final Matrix matrix = new Matrix();
    private float scale = 1f, transX = 0f, transY = 0f;
    private float lastX, lastY, downX, downY;
    private boolean dragging;
    // v41: bloqueo de direccion y modo del gesto para que no haya
    // movimientos erroneos: a 1x el horizontal claro cambia de pagina,
    // el vertical no hace nada, con zoom solo hay paneo (nunca pagina)
    // y si hubo pellizco el dedo restante no cambia de pagina.
    private static final int MODE_NONE = 0, MODE_PAGE = 1, MODE_PAN = 2,
            MODE_PINCH = 3, MODE_VERTICAL = 4;
    private int gestureMode = MODE_NONE;
    private boolean multiTouchSeen;
    private boolean suppressPageUntilUp; // tras doble toque
    private android.view.VelocityTracker velocityTracker;
    private final float touchSlop;
    private Listener listener;
    // v37: mosaico a resolucion original de la region visible (zoom).
    private Bitmap tileBmp;
    private android.graphics.Rect tileRect; // coords de la foto original
    private int fullW, fullH;
    private final android.os.Handler tileHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tileNotify = () -> {
        if (listener != null) listener.onZoomSettled(scale);
    };
    public void setFullSize(int w, int h) { fullW = w; fullH = h; clearTile(); }
    public void clearTile() { tileBmp = null; tileRect = null; invalidate(); }
    public void setTile(Bitmap bmp, android.graphics.Rect rect) {
        tileBmp = bmp; tileRect = rect; invalidate();
    }
    public float currentScale() { return scale; }
    /** Rect visible en coordenadas de la foto original. */
    public android.graphics.Rect visibleFullRect() {
        if (fullW <= 0 || getWidth() == 0) return null;
        if (!(getDrawable() instanceof BitmapDrawable)) return null;
        Bitmap b = ((BitmapDrawable) getDrawable()).getBitmap();
        if (b == null) return null;
        float base = Math.min((float) getWidth() / b.getWidth(),
                (float) getHeight() / b.getHeight());
        float dispW = b.getWidth() * base * scale;
        float ratio = (float) fullW / dispW; // px originales por px pantalla
        int l = Math.max(0, (int) (-transX * ratio));
        int t = Math.max(0, (int) (-transY * ratio));
        int r = Math.min(fullW, (int) ((getWidth() - transX) * ratio));
        int bt = Math.min(fullH, (int) ((getHeight() - transY) * ratio));
        if (r - l < 16 || bt - t < 16) return null;
        return new android.graphics.Rect(l, t, r, bt);
    }
    @Override protected void onDraw(android.graphics.Canvas canvas) {
        super.onDraw(canvas);
        if (tileBmp == null || tileRect == null || fullW <= 0) return;
        if (!(getDrawable() instanceof BitmapDrawable)) return;
        Bitmap b = ((BitmapDrawable) getDrawable()).getBitmap();
        if (b == null) return;
        float base = Math.min((float) getWidth() / b.getWidth(),
                (float) getHeight() / b.getHeight());
        float dispW = b.getWidth() * base * scale;
        float k = dispW / fullW;
        android.graphics.RectF dst = new android.graphics.RectF(
                transX + tileRect.left * k, transY + tileRect.top * k,
                transX + tileRect.right * k, transY + tileRect.bottom * k);
        android.graphics.Paint paint = new android.graphics.Paint();
        paint.setFilterBitmap(true);
        canvas.drawBitmap(tileBmp, null, dst, paint);
    }
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;

    public ZoomImageView(Context ctx) {
        super(ctx);
        setScaleType(ScaleType.MATRIX);
        setBackgroundColor(android.graphics.Color.BLACK); // v42 fondo negro
        touchSlop = android.view.ViewConfiguration.get(ctx).getScaledTouchSlop();
        scaleDetector = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                if (dragging && listener != null) listener.onDragCancel();
                dragging = false;
                gestureMode = MODE_PINCH;
                return true;
            }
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
                // v35: transicion suave de zoom al acercar/alejar.
                // v41: el resto de este toque no puede cambiar de pagina.
                suppressPageUntilUp = true;
                if (scale > 1.05f) animateZoom(1f, getWidth() / 2f, getHeight() / 2f);
                else animateZoom(2.5f, e.getX(), e.getY());
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (listener != null) listener.onTap();
                return true;
            }
            // v41: sin onFling de pagina. Antes el fling disparaba
            // onSwipe DESPUES de que el arrastre ya habia cambiado de
            // foto: doble cambio / movimiento erroneo al soltar rapido.
            // El cambio lo decide solo onDragEnd con la velocidad real.
        });
    }

    public void setListener(Listener l) { listener = l; }

    @Override public void setImageBitmap(Bitmap bmp) {
        if (bmp != null) bmp.setDensity(Bitmap.DENSITY_NONE);
        super.setImageBitmap(bmp);
        reset();
    }

    public void reset() { scale = 1f; transX = 0f; transY = 0f; apply(); }

    private ValueAnimator zoomAnim;
    /** v35: anima escala y desplazamiento (doble toque acercar/alejar). */
    public void animateZoom(float target, float fx, float fy) {
        if (zoomAnim != null) zoomAnim.cancel();
        final float s0 = scale, x0 = transX, y0 = transY;
        // Destino: el punto tocado queda fijo bajo el dedo.
        float f = target / s0;
        final float x1 = fx - (fx - x0) * f;
        final float y1 = fy - (fy - y0) * f;
        zoomAnim = ValueAnimator.ofFloat(0f, 1f);
        zoomAnim.setDuration(280);
        zoomAnim.setInterpolator(new DecelerateInterpolator());
        zoomAnim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            scale = s0 + (target - s0) * t;
            transX = x0 + (x1 - x0) * t;
            transY = y0 + (y1 - y0) * t;
            apply();
        });
        zoomAnim.start();
    }

    /** v35: reemplaza por la version a resolucion original sin perder
     *  el zoom ni el paneo actuales (la vista previa llega primero). */
    public void setImageBitmapKeepZoom(Bitmap bmp) {
        if (bmp != null) bmp.setDensity(Bitmap.DENSITY_NONE); // v37 sin escala por dpi
        super.setImageBitmap(bmp);
        apply();
    }

    private void apply() {
        if (getDrawable() instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) getDrawable()).getBitmap();
            ((BitmapDrawable) getDrawable()).getPaint().setFilterBitmap(true);
            ((BitmapDrawable) getDrawable()).getPaint().setDither(true);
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
                if (scale > 1.2f) {
                    tileHandler.removeCallbacks(tileNotify);
                    tileHandler.postDelayed(tileNotify, 180);
                }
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
        // v36 (repeticion v35): cancelar la animacion ANTES de pasar el
        // evento al GestureDetector. onDoubleTap se dispara en el segundo
        // ACTION_DOWN y arranca animateZoom; si el cancel va despues (como
        // en v35), el mismo ACTION_DOWN mata la animacion recien creada y
        // el doble toque no acerca nada.
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (zoomAnim != null) zoomAnim.cancel();
            // Antes del GestureDetector: si este DOWN es el segundo del
            // doble toque, onDoubleTap vuelve a activar la supresion.
            suppressPageUntilUp = false;
        }
        scaleDetector.onTouchEvent(e);
        // El detector de toques solo ve gestos de un dedo: con dos
        // dedos no debe inventar taps ni flings.
        if (e.getPointerCount() == 1
                || e.getActionMasked() == MotionEvent.ACTION_UP
                || e.getActionMasked() == MotionEvent.ACTION_CANCEL)
            gestureDetector.onTouchEvent(e);
        if (velocityTracker == null)
            velocityTracker = android.view.VelocityTracker.obtain();
        // v41 CAUSA del trabado: las coordenadas locales de la pagina
        // se mueven con ella al trasladarse, asi que el dx medido se
        // cancelaba a si mismo y la pagina se quedaba a mitad / se
        // regresaba. Todo el arrastre se mide en coordenadas crudas
        // de pantalla (getRawX), igual que un paginador de verdad.
        MotionEvent raw = MotionEvent.obtain(e);
        raw.offsetLocation(e.getRawX() - e.getX(), e.getRawY() - e.getY());
        velocityTracker.addMovement(raw);
        raw.recycle();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = downX = e.getRawX();
                lastY = downY = e.getRawY();
                dragging = false;
                multiTouchSeen = false;
                // Con zoom el gesto nace como paneo y nunca cambia de
                // pagina, aunque el pellizco regrese a 1x.
                gestureMode = scale > 1.05f ? MODE_PAN : MODE_NONE;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                multiTouchSeen = true;
                if (dragging && listener != null) listener.onDragCancel();
                dragging = false;
                gestureMode = MODE_PINCH;
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                // Reanclar al dedo que queda para que el paneo no salte.
                int idx = e.getActionIndex() == 0 ? 1 : 0;
                if (idx < e.getPointerCount()) {
                    lastX = downX = e.getRawX(idx);
                    lastY = downY = e.getRawY(idx);
                }
                // Si sigue con zoom puede panear; si no, este gesto ya
                // no cambia de pagina (hubo pellizco).
                gestureMode = scale > 1.05f ? MODE_PAN : MODE_PINCH;
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() == 1) {
                    if (gestureMode == MODE_PAN || scale > 1.05f) {
                        if (gestureMode != MODE_PINCH) {
                            transX += e.getRawX() - lastX;
                            transY += e.getRawY() - lastY;
                            apply();
                        }
                    } else if (gestureMode == MODE_NONE && !multiTouchSeen
                            && !suppressPageUntilUp) {
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (Math.abs(dx) > touchSlop
                                && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                            gestureMode = MODE_PAGE;
                            dragging = true;
                            if (listener != null) {
                                listener.onDragStart();
                                listener.onDrag(dx - Math.signum(dx) * touchSlop);
                            }
                        } else if (Math.abs(dy) > touchSlop
                                && Math.abs(dy) > Math.abs(dx) * 1.4f) {
                            gestureMode = MODE_VERTICAL; // no hace nada a 1x
                        }
                    } else if (gestureMode == MODE_PAGE && dragging
                            && listener != null) {
                        float dx = e.getRawX() - downX;
                        listener.onDrag(dx - Math.signum(dx) * touchSlop);
                    }
                }
                lastX = e.getRawX(); lastY = e.getRawY();
                break;
            case MotionEvent.ACTION_UP:
                if (dragging && listener != null) {
                    velocityTracker.computeCurrentVelocity(1000);
                    float dx = e.getRawX() - downX;
                    listener.onDragEnd(dx - Math.signum(dx) * touchSlop,
                            velocityTracker.getXVelocity());
                }
                dragging = false;
                gestureMode = MODE_NONE;
                suppressPageUntilUp = false;
                velocityTracker.recycle();
                velocityTracker = null;
                break;
            case MotionEvent.ACTION_CANCEL:
                if (dragging && listener != null) listener.onDragCancel();
                dragging = false;
                gestureMode = MODE_NONE;
                suppressPageUntilUp = false;
                velocityTracker.recycle();
                velocityTracker = null;
                break;
        }
        return true;
    }
    public boolean isZoomed() { return scale > 1.05f; }
}
