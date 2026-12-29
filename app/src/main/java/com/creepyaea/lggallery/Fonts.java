package com.creepyaea.lggallery;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * v31: Olde English grande; NEGRO en general, ROJO solo en recuadros blancos.
 * El tema (styles.xml) ya la pone por defecto con @font/olde_english;
 * este ayudante cubre las vistas creadas por código que fijan su
 * propio typeface (negritas) y cualquier árbol ya construido
 * (diálogos, cajón, barras).
 */
public final class Fonts {
    private static Typeface regular;
    private static Typeface bold;

    private Fonts() {}

    public static Typeface get(Context c) {
        if (regular == null) {
            try {
                regular = Typeface.createFromAsset(c.getAssets(),
                        "fonts/OldeEnglish.ttf");
            } catch (Exception e) {
                regular = Typeface.DEFAULT;
            }
        }
        return regular;
    }

    public static Typeface bold(Context c) {
        if (bold == null) bold = Typeface.create(get(c), Typeface.BOLD);
        return bold;
    }

    public static void applyTo(TextView tv) { applyTo(tv, android.graphics.Color.BLACK); }

    /** Aplica fuente + color a un TextView conservando negrita. */
    public static void applyTo(TextView tv, int color) {
        if (tv == null) return;
        Typeface cur = tv.getTypeface();
        boolean isBold = cur != null && cur.isBold();
        tv.setTypeface(isBold ? bold(tv.getContext()) : get(tv.getContext()));
        tv.setTextColor(color);
        tv.setShadowLayer(0f, 0f, 0f, 0);
    }

    /** Recorre un árbol: fuente Olde English, texto NEGRO (v31). */
    public static void apply(View root) { apply(root, android.graphics.Color.BLACK); }

    public static void applyColor(View root, int color) { apply(root, color); }

    /** Recuadros blancos (menús/diálogos): texto ROJO (v31). */
    public static void applyRed(View root) { apply(root, OutlineTextView.FILL_RED); }

    private static void apply(View root, int color) {
        if (root == null) return;
        if (root instanceof TextView) applyTo((TextView) root, color);
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) apply(g.getChildAt(i), color);
        }
    }

    /** Diálogos (recuadro blanco): fuente + rojo. */
    public static void apply(Dialog d) {
        if (d == null || d.getWindow() == null) return;
        applyRed(d.getWindow().getDecorView());
    }
}
