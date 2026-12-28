package com.creepyaea.lggallery;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.GridView;

/**
 * GridView con pellizco para cambiar columnas (2 a 6).
 * v17: restaurado EXACTO al comportamiento de la v12 (la versión que
 * Tadeo confirmó que sí sirve en su teléfono): dispatchTouchEvent
 * deja pasar intacto el gesto de un dedo y solo intercepta cuando
 * entra el segundo dedo, mandando ACTION_CANCEL al mosaico.
 * Las reescrituras v13-v16 de esta capa se descartaron.
 */
public class PinchGridView extends GridView {

    public interface PinchListener {
        int getColumns();
        void onPinchColumns(int columns);
        void onPinchEnd(int columns);
    }

    public static final int MIN_COLS = 2;
    public static final int MAX_COLS = 6;

    private PinchListener listener;
    private boolean pinching = false;
    private boolean swallowRest = false;
    private float startDist = 0f;
    private int startCols = 3;
    private int liveCols = 3;

    public PinchGridView(Context c) { super(c); }

    public void setPinchListener(PinchListener l) { listener = l; }

    public void resetGestureState() {
        pinching = false;
        swallowRest = false;
    }

    private static float distance(MotionEvent e) {
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    private static int clamp(int c) {
        return Math.max(MIN_COLS, Math.min(MAX_COLS, c));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && e.getPointerCount() == 1) {
            pinching = false;
            swallowRest = false;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            pinching = false;
            swallowRest = false;
            return super.dispatchTouchEvent(e);
        }
        if (pinching) {
            switch (action) {
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                    pinching = false;
                    swallowRest = action == MotionEvent.ACTION_POINTER_UP
                            && e.getPointerCount() > 1;
                    if (listener != null) listener.onPinchEnd(liveCols);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (e.getPointerCount() >= 2 && startDist > 0) {
                        int cols = clamp(Math.round(
                                startCols / Math.max(0.2f, distance(e) / startDist)));
                        if (cols != liveCols) {
                            liveCols = cols;
                            if (listener != null) listener.onPinchColumns(cols);
                        }
                    }
                    return true;
                default:
                    return true;
            }
        }
        if (swallowRest) {
            if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) swallowRest = false;
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2) {
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            pinching = true;
            startDist = distance(e);
            startCols = listener != null ? listener.getColumns() : getNumColumns();
            liveCols = startCols;
            return true;
        }
        return super.dispatchTouchEvent(e);
    }
}
