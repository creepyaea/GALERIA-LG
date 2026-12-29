package com.creepyaea.lggallery;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * v24: editor de recorte estilo LG: fondo negro, CANCELAR / Recortar /
 * GUARDAR arriba, proporciones Libre, 1:1, 4:3, 16:9, Original abajo.
 * El recorte se aplica sobre la foto a resolución completa (orientada
 * por EXIF) y se guarda sobre el original vía EditOps.
 */
public class CropActivity extends Activity {
    /** Elemento a recortar, compartido en memoria (sin parcelar). */
    public static Media.Item pendingItem;

    private Media.Item item;
    private CropView cropView;
    private final Button[] aspectBtns = new Button[5];
    private int selectedAspect = 0;
    private boolean saving;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::finishAnimated);
        item = pendingItem;
        if (item == null || item.video) { finish(); return; }
        buildUi();
        new Thread(() -> {
            Bitmap bmp = EditOps.decodeOriented(this, item.uri, 2048);
            runOnUiThread(() -> {
                if (bmp == null) {
                    Toast.makeText(this, "No se pudo abrir la foto para recortar",
                            Toast.LENGTH_LONG).show();
                    finish();
                } else {
                    cropView.setBitmap(bmp);
                }
            });
        }).start();
    }

    private Button textBtn(String text, int color) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextSize(25);
        btn.setTextColor(color);
        btn.setBackgroundColor(Color.TRANSPARENT);
        btn.setAllCaps(true);
        return btn;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        // Barra superior: CANCELAR · Recortar · GUARDAR
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(Color.BLACK);
        top.setPadding(dp(6), dp(8), dp(6), dp(8));
        Button cancel = textBtn("Cancelar", Color.WHITE);
        cancel.setOnClickListener(v -> finishAnimated());
        top.addView(cancel);
        TextView title = new OutlineTextView(this);
        title.setText("Recortar");
        title.setTextColor(Color.WHITE);
        title.setTextSize(27);
        title.setGravity(Gravity.CENTER);
        top.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button save = textBtn("Guardar", 0xFF0FB5A3);
        save.setOnClickListener(v -> saveCrop());
        top.addView(save);
        root.addView(top);

        cropView = new CropView(this);
        root.addView(cropView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Proporciones
        LinearLayout aspects = new LinearLayout(this);
        aspects.setOrientation(LinearLayout.HORIZONTAL);
        aspects.setGravity(Gravity.CENTER);
        aspects.setBackgroundColor(Color.BLACK);
        aspects.setPadding(dp(6), dp(8), dp(6), dp(14));
        String[] labels = {"Libre", "1:1", "4:3", "16:9", "Original"};
        for (int i = 0; i < labels.length; i++) {
            Button btn = textBtn(labels[i], Color.WHITE);
            btn.setAllCaps(false);
            btn.setTextSize(25);
            final int idx = i;
            btn.setOnClickListener(v -> selectAspect(idx));
            aspectBtns[i] = btn;
            aspects.addView(btn, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(aspects);
        selectAspect(0);

        root.setOnApplyWindowInsetsListener((v, in) -> {
            top.setPadding(dp(6), in.getSystemWindowInsetTop() + dp(8), dp(6), dp(8));
            aspects.setPadding(dp(6), dp(8), dp(6),
                    in.getSystemWindowInsetBottom() + dp(14));
            return in;
        });
        Fonts.apply(root); // v26: Olde English en toda la app
        setContentView(root);
    }

    private void selectAspect(int idx) {
        selectedAspect = idx;
        for (int i = 0; i < aspectBtns.length; i++) {
            aspectBtns[i].setTextColor(i == idx ? 0xFF0FB5A3 : Color.WHITE);
        }
        float a;
        switch (idx) {
            case 1: a = 1f; break;
            case 2: a = 4f / 3f; break;
            case 3: a = 16f / 9f; break;
            case 4: {
                Bitmap bmp = cropView.bitmap();
                a = bmp != null && bmp.getHeight() > 0
                        ? (float) bmp.getWidth() / bmp.getHeight()
                        : (item.height > 0
                                ? (float) item.width / item.height : 0f);
                break;
            }
            default: a = 0f;
        }
        cropView.setAspect(a);
    }

    private void saveCrop() {
        if (saving || cropView.bitmap() == null) return;
        saving = true;
        final float[] f = cropView.cropFractions();
        Ops.showProgress(this, "Recortando", 1);
        new Thread(() -> {
            // Resolución completa orientada (tope 8192 px por lado).
            Bitmap full = EditOps.decodeOriented(this, item.uri, 8192);
            if (full == null) {
                runOnUiThread(() -> {
                    Ops.hideProgress();
                    saving = false;
                    Toast.makeText(this, "No se pudo leer la foto original",
                            Toast.LENGTH_LONG).show();
                });
                return;
            }
            int x = Math.round(f[0] * full.getWidth());
            int y = Math.round(f[1] * full.getHeight());
            int r = Math.round(f[2] * full.getWidth());
            int bt = Math.round(f[3] * full.getHeight());
            x = Math.max(0, Math.min(x, full.getWidth() - 1));
            y = Math.max(0, Math.min(y, full.getHeight() - 1));
            r = Math.max(x + 1, Math.min(r, full.getWidth()));
            bt = Math.max(y + 1, Math.min(bt, full.getHeight()));
            Bitmap cropped = Bitmap.createBitmap(full, x, y, r - x, bt - y);
            runOnUiThread(() -> EditOps.saveEdited(this, item, cropped,
                    "_recortada", (ok, message) -> {
                        saving = false;
                        Intent data = new Intent();
                        data.putExtra("message", message);
                        setResult(ok ? RESULT_OK : RESULT_CANCELED, data);
                        finishAnimated();
                    }));
        }).start();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        EditOps.onActivityResult(this, req, res, data);
    }

    private void finishAnimated() {
        finish();
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,
                    R.anim.ppt_pop_in, R.anim.ppt_pop_out);
        } else {
            overridePendingTransition(R.anim.ppt_pop_in, R.anim.ppt_pop_out);
        }
    }

    @Override public void onBackPressed() {
        if (!saving) finishAnimated();
    }
}
