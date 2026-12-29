package com.creepyaea.lggallery;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.Layout;
import android.view.Gravity;
import android.widget.TextView;

/**
 * v31: texto NEGRO (rojo solo en recuadros blancos/diálogos) con
 * contorno blanco muy delgado para leerse sobre fotos y barras.
 * v32: nombres/conteos de álbum en AZUL REY sin contorno
 * (setOutlineEnabled(false)); el resto sigue como v31.
 * v33: el azul rey se veía oscuro, así que el álbum lleva un
 * MINI contorno ROJO muy delgado (~0.03x, setOutline).
 * v34: ese mini contorno pasa a AMARILLO BRILLOSO muy delgado.
 */
public class OutlineTextView extends TextView {
    public static final int FILL_RED = 0xFFFF1A1A;
    public static final int ROYAL_BLUE = 0xFF2E5BFF; // azul rey vivo
    public static final int BRIGHT_YELLOW = 0xFFFFF200; // amarillo brilloso (v34)

    private boolean outlineEnabled = true;
    private int outlineColor = Color.WHITE;
    private float outlineRatio = 0.06f;

    public OutlineTextView(Context c) {
        super(c);
        setTextColor(Color.BLACK);
        setShadowLayer(0f, 0f, 0f, 0);
    }

    public void setOutlineEnabled(boolean enabled) {
        outlineEnabled = enabled;
        invalidate();
    }

    /** Contorno de color y grosor propios (v34: mini amarillo brilloso). */
    public void setOutline(int color, float ratio) {
        outlineEnabled = true;
        outlineColor = color;
        outlineRatio = ratio;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Layout layout = getLayout();
        if (layout == null) { super.onDraw(canvas); return; }
        Paint p = getPaint();
        Paint.Style oldStyle = p.getStyle();
        int oldColor = p.getColor();

        int availH = getHeight() - getCompoundPaddingTop()
                - getCompoundPaddingBottom();
        int top = getCompoundPaddingTop();
        int vg = getGravity() & Gravity.VERTICAL_GRAVITY_MASK;
        if (vg == Gravity.CENTER_VERTICAL)
            top += Math.max(0, (availH - layout.getHeight()) / 2);
        else if (vg == Gravity.BOTTOM)
            top += Math.max(0, availH - layout.getHeight());

        canvas.save();
        canvas.translate(getCompoundPaddingLeft() + getScrollX(),
                top + getScrollY());
        if (outlineEnabled) {
            // Contorno muy delgado (blanco ~0.06x en general; v34 mini
            // amarillo brilloso ~0.025x en álbumes azul rey).
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, p.getTextSize() * outlineRatio));
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(outlineColor);
            layout.draw(canvas);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(getCurrentTextColor());
        layout.draw(canvas);
        canvas.restore();
        p.setStyle(oldStyle);
        p.setColor(oldColor);
    }
}
