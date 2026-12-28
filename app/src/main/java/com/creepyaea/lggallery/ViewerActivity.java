package com.creepyaea.lggallery;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.WallpaperManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.IntentSender;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.animation.DecelerateInterpolator;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Visor: swipe, zoom, compartir, favorito, papelera, fondo, girar, detalles, presentación.
 * Los videos no se reproducen aquí: al tocar ▶ se pregunta qué reproductor usar. */
public class ViewerActivity extends Activity {
    private List<Media.Item> items;
    private int index;
    private ZoomImageView image;
    private FrameLayout page;      // hoja que gira/desliza al cambiar (v8)
    private View pageShadow;
    private boolean pageAnimating;
    private final java.util.Map<Integer, Bitmap> bmpCache = new java.util.HashMap<>();
    private Button playBtn;
    private TextView favStar;
    private PopupWindow popup;
    private TextView caption;
    private LinearLayout topBar, bottomBar;
    // v24: girar izquierda/derecha + recortar + guardar rotación.
    private ImageButton cropBtn;
    private Button saveRotBtn;
    private int pendingRotation;      // grados por guardar (foto)
    private Bitmap currentBmp;        // foto mostrada (con rotación aplicada)
    private float videoViewRotation;  // giro solo de vista (video)
    private boolean rotating;
    private boolean barsVisible = true;
    private boolean slideshow = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable slideNext = () -> { animateTo(1); if (slideshow) handler.postDelayed(this.slideNext, 3000); };

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        items = Media.currentList;
        index = Media.currentIndex;
        if (items == null || items.isEmpty()) { finish(); return; }
        // Predictive back: regresar a la cuadrícula, no salir de la app.
        OnBackInvokedCallback cb = this::finishAnimated;
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
        buildUi();
        show(index);
        if (Media.pendingSlideshow) { Media.pendingSlideshow = false; toggleSlideshow(); }
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(slideNext);
        super.onDestroy();
    }

    private ImageButton iconBtn(int res, String desc) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(res);
        b.setContentDescription(desc);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        return b;
    }

    private Button barBtn(String text) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextSize(13);
        btn.setAllCaps(false);
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(Color.TRANSPARENT);
        return btn;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        // Hoja (v8): contenedor que sigue al dedo con giro 3D al deslizar.
        page = new FrameLayout(this);
        page.setCameraDistance(9000f * getResources().getDisplayMetrics().density);
        image = new ZoomImageView(this);
        image.setListener(new ZoomImageView.Listener() {
            public void onSwipe(int dir) { stopSlideshow(); animateTo(dir); }
            public void onTap() { toggleBars(); }
            public void onDrag(float dx) { stopSlideshow(); dragPage(dx); }
            public void onDragEnd(float dx, float vx) { endDragPage(dx, vx); }
        });
        page.addView(image, match());
        pageShadow = new View(this);
        pageShadow.setBackgroundColor(Color.BLACK);
        pageShadow.setAlpha(0f);
        page.addView(pageShadow, match());
        root.addView(page, match());

        playBtn = new Button(this);
        playBtn.setText("▶");
        playBtn.setTextSize(34);
        playBtn.setTextColor(Color.WHITE);
        playBtn.setBackgroundColor(0x66000000);
        playBtn.setVisibility(View.GONE);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(84), dp(84));
        plp.gravity = Gravity.CENTER;
        playBtn.setOnClickListener(v -> {
            stopSlideshow();
            MainActivity.openVideo(this, cur()); // Android pregunta qué reproductor usar
        });
        page.addView(playBtn, plp);

        // Barra superior negra: ← ... cámara compartir papelera ⋮ (sin lápiz, v7)
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.BLACK);
        topBar.setPadding(dp(4), dp(6), dp(4), dp(6));
        ImageButton back = iconBtn(R.drawable.ic_back, "Regresar");
        back.setOnClickListener(v -> finishAnimated());
        topBar.addView(back);
        caption = new TextView(this);
        caption.setTextColor(0xFFAAAAAA);
        caption.setTextSize(13);
        caption.setSingleLine(true);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        topBar.addView(caption, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageButton cam = iconBtn(R.drawable.ic_camera, "Cámara");
        cam.setOnClickListener(v -> {
            try { startActivity(new Intent(MediaStore.ACTION_IMAGE_CAPTURE)); }
            catch (Exception e) { Toast.makeText(this, "No hay cámara disponible", Toast.LENGTH_SHORT).show(); }
        });
        topBar.addView(cam);
        ImageButton share = iconBtn(R.drawable.ic_share, "Compartir");
        share.setOnClickListener(v -> share());
        topBar.addView(share);
        ImageButton trash = iconBtn(R.drawable.ic_trash, "Borrar");
        trash.setOnClickListener(v -> delete());
        topBar.addView(trash);
        ImageButton more = iconBtn(R.drawable.ic_more, "Más opciones");
        more.setOnClickListener(this::showOverflow);
        topBar.addView(more);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP;
        root.addView(topBar, tlp);

        // ★ de favorito debajo de la barra, a la izquierda (captura LG).
        favStar = new TextView(this);
        favStar.setText("☆");
        favStar.setTextColor(Color.WHITE);
        favStar.setTextSize(34);
        favStar.setShadowLayer(6, 1, 1, 0xAA000000);
        favStar.setPadding(dp(14), dp(4), dp(14), dp(8));
        favStar.setOnClickListener(v -> toggleFavorite());
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.TOP | Gravity.START;
        flp.topMargin = dp(58);
        root.addView(favStar, flp);

        // v24: barra inferior negra: girar izquierda · recortar ·
        // girar derecha · GUARDAR (solo cuando hay rotación pendiente).
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(0xCC000000);
        bottomBar.setPadding(dp(8), dp(4), dp(8), dp(4));
        ImageButton rotL = iconBtn(R.drawable.ic_rotate_left, "Girar a la izquierda");
        rotL.setOnClickListener(v -> rotateCurrent(-90));
        bottomBar.addView(rotL);
        cropBtn = iconBtn(R.drawable.ic_crop, "Recortar");
        cropBtn.setOnClickListener(v -> openCrop());
        bottomBar.addView(cropBtn);
        ImageButton rotR = iconBtn(R.drawable.ic_rotate_right, "Girar a la derecha");
        rotR.setOnClickListener(v -> rotateCurrent(90));
        bottomBar.addView(rotR);
        View spacer = new View(this);
        bottomBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        saveRotBtn = barBtn("GUARDAR");
        saveRotBtn.setTextColor(0xFF0FB5A3);
        saveRotBtn.setTextSize(16);
        saveRotBtn.setVisibility(View.GONE);
        saveRotBtn.setOnClickListener(v -> saveRotation(null));
        bottomBar.addView(saveRotBtn);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        root.addView(bottomBar, blp);

        root.setOnApplyWindowInsetsListener((v, in) -> {
            topBar.setPadding(dp(4), in.getSystemWindowInsetTop() + dp(6), dp(4), dp(6));
            bottomBar.setPadding(dp(8), dp(4), dp(8),
                    in.getSystemWindowInsetBottom() + dp(4));
            return in;
        });
        setContentView(root);
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private Media.Item cur() { return items.get(index); }

    private void toggleBars() {
        barsVisible = !barsVisible;
        topBar.setVisibility(barsVisible ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(barsVisible ? View.VISIBLE : View.GONE);
        favStar.setVisibility(barsVisible ? View.VISIBLE : View.GONE);
    }

    private void move(int dir) {
        int n = index + dir;
        if (n < 0 || n >= items.size()) {
            if (slideshow) n = 0; else return;
        }
        show(n);
    }

    // ---------- Transición tipo hoja (v8) ----------
    /** La hoja sigue al dedo: desliza, gira en 3D (rotationY) y se sombrea. */
    private void dragPage(float dx) {
        if (pageAnimating || page.getWidth() == 0) return;
        float w = page.getWidth();
        float f = Math.max(-1f, Math.min(1f, dx / w));
        page.setPivotX(dx < 0 ? 0f : w);
        page.setPivotY(page.getHeight() / 2f);
        page.setTranslationX(dx * 0.92f);
        page.setRotationY(-f * 32f);
        float sc = 1f - Math.abs(f) * 0.06f;
        page.setScaleX(sc); page.setScaleY(sc);
        pageShadow.setAlpha(Math.abs(f) * 0.38f);
    }

    private void endDragPage(float dx, float vx) {
        if (pageAnimating) return;
        float w = Math.max(1, page.getWidth());
        int dir = 0;
        if (dx < -w * 0.20f || vx < -900f) dir = 1;
        else if (dx > w * 0.20f || vx > 900f) dir = -1;
        if (dir != 0 && index + dir >= 0 && index + dir < items.size()) animateTo(dir);
        else settlePage();
    }

    private void settlePage() {
        page.animate().translationX(0f).rotationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(240).setInterpolator(new DecelerateInterpolator()).start();
        pageShadow.animate().alpha(0f).setDuration(240).start();
    }

    /** Cambia de foto/video volteando la hoja en la dirección del gesto. */
    private void animateTo(int dir) {
        if (pendingRotation != 0) {
            askSaveRotation(() -> animateTo(dir));
            return;
        }
        int n = index + dir;
        if (n < 0 || n >= items.size()) {
            if (slideshow) n = 0; else { settlePage(); return; }
        }
        if (pageAnimating) return;
        pageAnimating = true;
        final int target = n;
        float w = Math.max(1, page.getWidth());
        page.setPivotX(dir > 0 ? 0f : w);
        page.setPivotY(page.getHeight() / 2f);
        pageShadow.animate().alpha(0.42f).setDuration(200).start();
        page.animate().translationX(-dir * w * 0.96f).rotationY(dir * 38f)
                .scaleX(0.94f).scaleY(0.94f)
                .setDuration(210).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> {
                    show(target);
                    // La hoja nueva entra desde el lado contrario girando.
                    page.setPivotX(dir > 0 ? w : 0f);
                    page.setTranslationX(dir * w * 0.96f);
                    page.setRotationY(-dir * 38f);
                    page.setScaleX(0.94f); page.setScaleY(0.94f);
                    pageShadow.setAlpha(0.42f);
                    pageShadow.animate().alpha(0f).setDuration(260).start();
                    page.animate().translationX(0f).rotationY(0f)
                            .scaleX(1f).scaleY(1f)
                            .setDuration(270).setInterpolator(new DecelerateInterpolator())
                            .withEndAction(() -> pageAnimating = false)
                            .start();
                }).start();
    }

    private void show(int i) {
        index = i;
        pendingRotation = 0;
        videoViewRotation = 0f;
        page.setRotation(0f);
        if (saveRotBtn != null) saveRotBtn.setVisibility(View.GONE);
        Media.Item it = cur();
        if (cropBtn != null)
            cropBtn.setVisibility(it.video ? View.GONE : View.VISIBLE);
        caption.setText((index + 1) + " / " + items.size() + "  ·  " + (it.name == null ? "" : it.name));
        updateFavBtn();
        image.setVisibility(View.VISIBLE);
        if (it.video) {
            // Miniatura grande + ▶: la reproducción la hace la app que elija el usuario.
            playBtn.setVisibility(View.VISIBLE);
            playBtn.setText("▶");
            Media.thumb(image, it.uri, 900);
        } else {
            playBtn.setVisibility(View.GONE);
            Bitmap cached = bmpCache.get(index);
            if (cached != null) { currentBmp = cached; image.setImageBitmap(cached); }
            else {
                // No borrar la hoja actual mientras decodifica la nueva.
                final int at = index;
                new Thread(() -> {
                    Bitmap bmp = decode(it.uri, 2048);
                    if (bmp != null) bmpCache.put(at, bmp);
                    runOnUiThread(() -> {
                        if (index == at && bmp != null) {
                            currentBmp = bmp;
                            image.setImageBitmap(bmp);
                        }
                    });
                }).start();
            }
        }
        preloadNeighbors();
    }

    /** Precarga foto anterior/siguiente para que la hoja no entre en blanco. */
    private void preloadNeighbors() {
        for (int d : new int[]{-1, 1}) {
            final int at = index + d;
            if (at < 0 || at >= items.size() || bmpCache.containsKey(at)) continue;
            Media.Item nb = items.get(at);
            if (nb.video) continue;
            new Thread(() -> {
                Bitmap bmp = decode(nb.uri, 2048);
                if (bmp != null) {
                    synchronized (bmpCache) {
                        if (bmpCache.size() > 5) bmpCache.clear();
                        bmpCache.put(at, bmp);
                    }
                }
            }).start();
        }
    }

    /** Decodifica con muestreo y aplica rotación EXIF. */
    private Bitmap decode(Uri uri, int maxDim) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return null;
            int rot = 0;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                int o = new ExifInterface(in).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (o == ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
                else if (o == ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
                else if (o == ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
            } catch (Exception ignored) {}
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            }
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private void updateFavBtn() {
        boolean fav = MainActivity.favorites(this).contains(cur().uri.toString());
        favStar.setText(fav ? "★" : "☆");
        favStar.setTextColor(fav ? 0xFFFFD54F : Color.WHITE);
    }

    private void toggleFavorite() {
        Set<String> favs = MainActivity.favorites(this);
        String key = cur().uri.toString();
        if (favs.contains(key)) favs.remove(key); else favs.add(key);
        MainActivity.prefs(this).edit().putStringSet("favs", favs).apply();
        Media.dataDirty = true;
        updateFavBtn();
    }

    private void share() {
        Media.Item it = cur();
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType(it.mime != null ? it.mime : (it.video ? "video/*" : "image/*"));
        i.putExtra(Intent.EXTRA_STREAM, it.uri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Compartir"));
    }

    private boolean pendingDeletePermanent = false;

    private void delete() {
        boolean permanent = MainActivity.deletePermanent(this);
        new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                .setTitle(permanent ? "Eliminar permanentemente" : "Eliminar")
                .setMessage(permanent
                        ? "¿Eliminar \"" + cur().name + "\" PERMANENTEMENTE? No se podrá restaurar."
                        : "¿Eliminar \"" + cur().name + "\"?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (d, w) -> {
                    pendingDeletePermanent = permanent;
                    if (Ops.canManageMedia(this)) {
                        // v18: con «administrar medios» no hay diálogo
                        // de consentimiento del sistema.
                        Media.Item it = cur();
                        Ops.deleteDirect(this,
                                java.util.Collections.singletonList(it), permanent,
                                (ok, fail, err) -> {
                                    if (fail == 0) onActivityResult(42, RESULT_OK, null);
                                    else Ops.toastResult(this, "Eliminado", ok, fail, err);
                                });
                        return;
                    }
                    try {
                        PendingIntent pi = permanent
                                ? MediaStore.createDeleteRequest(getContentResolver(),
                                        java.util.Collections.singletonList(cur().uri))
                                : MediaStore.createTrashRequest(getContentResolver(),
                                        java.util.Collections.singletonList(cur().uri), true);
                        startIntentSenderForResult(pi.getIntentSender(), 42, null, 0, 0, 0);
                    } catch (Exception e) {
                        Toast.makeText(this, "No se pudo borrar: " + e.getMessage(),
                                Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (EditOps.onActivityResult(this, req, res, data)) return;
        if (req == 88) { // v24: regreso del editor de recorte
            String msg = data != null ? data.getStringExtra("message") : null;
            if (msg != null)
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            if (res == RESULT_OK) {
                bmpCache.clear();
                Media.dataDirty = true;
                show(index);
            }
            return;
        }
        if (Ops.onActivityResult(this, req, res)) return;
        if (req == 42 && res == RESULT_OK) {
            Media.dataDirty = true;
            bmpCache.clear();
            Toast.makeText(this, pendingDeletePermanent
                    ? "Eliminado permanentemente" : "Eliminado",
                    Toast.LENGTH_SHORT).show();
            // v12: transición al eliminar: la hoja se encoge y desvanece
            // (~300 ms) y la siguiente entra deslizándose.
            pageAnimating = true;
            page.setPivotX(page.getWidth() / 2f);
            page.setPivotY(page.getHeight() / 2f);
            page.animate().scaleX(0.6f).scaleY(0.6f).alpha(0f)
                    .setDuration(300)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        items.remove(index);
                        page.setAlpha(1f);
                        page.setScaleX(1f); page.setScaleY(1f);
                        pageAnimating = false;
                        if (items.isEmpty()) finishAnimated();
                        else {
                            show(Math.min(index, items.size() - 1));
                            page.setTranslationX(page.getWidth() * 0.35f);
                            page.setAlpha(0.4f);
                            page.animate().translationX(0f).alpha(1f)
                                    .setDuration(260)
                                    .setInterpolator(new DecelerateInterpolator())
                                    .start();
                        }
                    }).start();
        }
    }

    /** Menú ⋮ del visor, exacto como la captura LG. */
    private void showOverflow(View anchor) {
        boolean isLocked = MainActivity.locked(this).contains(cur().uri.toString());
        String[] opts = {"SmartShare", "Mover", "Copiar",
                isLocked ? "Desbloquear" : "Bloquear", "Renombrar", "Detalles"};
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setBackgroundColor(Color.WHITE);
        menu.setElevation(dp(8));
        for (int i = 0; i < opts.length; i++) {
            TextView row = new TextView(this);
            row.setText(opts[i]);
            row.setTextColor(0xFF111111);
            row.setTextSize(19);
            row.setPadding(dp(20), dp(16), dp(20), dp(16));
            final int idx = i;
            row.setOnClickListener(v -> {
                if (popup != null) popup.dismiss();
                overflowAction(idx);
            });
            menu.addView(row);
            if (i < opts.length - 1) {
                View div = new View(this);
                div.setBackgroundColor(0xFFEEEEEE);
                menu.addView(div, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            }
        }
        int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.72f);
        popup = new PopupWindow(menu, w, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setAnimationStyle(R.style.PopupAnim);
        popup.setOutsideTouchable(true);
        popup.showAsDropDown(anchor, -w + dp(44), 0);
    }

    private void overflowAction(int idx) {
        switch (idx) {
            case 0: // SmartShare: el original de LG ya no existe; compartir de Android
                share();
                break;
            case 1: goSelectInMain("MOVER"); break;
            case 2: goSelectInMain("COPIAR"); break;
            case 3: toggleLocked(); break;
            case 4:
                // v23: mismo diálogo/flujo que presión larga en la cuadrícula.
                Ops.renameItem(this, cur(), (ok, fail, error) -> {
                    Media.dataDirty = true;
                    if (fail == 0) {
                        android.widget.Toast.makeText(this, "Renombrado",
                                android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        Ops.toastResult(this, "Renombrado", ok, fail, error);
                    }
                });
                break;
            case 5: details(); break;
        }
    }

    /** Mover/Copiar desde el visor: regresa a la cuadrícula del álbum en
     *  modo selección con este elemento preseleccionado (captura LG). */
    private void goSelectInMain(String action) {
        Media.Item it = cur();
        Media.pendingSelectAction = action;
        Media.pendingSelectUri = it.uri.toString();
        Media.pendingAlbumId = it.bucketId;
        Media.pendingAlbumName = it.bucket;
        finishAnimated();
    }

    private void toggleLocked() {
        Set<String> lock = MainActivity.locked(this);
        String key = cur().uri.toString();
        if (lock.contains(key)) {
            lock.remove(key);
            Toast.makeText(this, "Archivo desbloqueado", Toast.LENGTH_SHORT).show();
        } else {
            lock.add(key);
            Toast.makeText(this, "Archivo bloqueado 🔒", Toast.LENGTH_SHORT).show();
        }
        MainActivity.prefs(this).edit().putStringSet("locked", lock).apply();
        Media.dataDirty = true;
    }

    private void details() {
        Ops.showDetails(this, cur());
    }

    private void toggleSlideshow() {
        slideshow = !slideshow;
        handler.removeCallbacks(slideNext);
        if (slideshow) {
            Toast.makeText(this, "Presentación activada (toca y desliza para detener)", Toast.LENGTH_SHORT).show();
            handler.postDelayed(slideNext, 3000);
        }
    }
    private void stopSlideshow() {
        slideshow = false;
        handler.removeCallbacks(slideNext);
    }

    private void setWallpaper() {
        if (cur().video) {
            Toast.makeText(this, "Solo fotos pueden ser fondo", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Aplicando fondo…", Toast.LENGTH_SHORT).show();
        Uri uri = cur().uri;
        new Thread(() -> {
            Bitmap bmp = decode(uri, 1440);
            boolean ok = false;
            if (bmp != null) {
                try { WallpaperManager.getInstance(this).setBitmap(bmp); ok = true; }
                catch (Exception ignored) {}
            }
            boolean result = ok;
            runOnUiThread(() -> Toast.makeText(this,
                    result ? "Fondo de pantalla aplicado" : "No se pudo aplicar el fondo",
                    Toast.LENGTH_SHORT).show());
        }).start();
    }

    private void rotateSave() {
        if (cur().video) {
            Toast.makeText(this, "Solo se pueden girar fotos", Toast.LENGTH_SHORT).show();
            return;
        }
        Media.Item it = cur();
        new Thread(() -> {
            Bitmap bmp = decode(it.uri, 4096);
            boolean ok = false;
            if (bmp != null) {
                Matrix m = new Matrix();
                m.postRotate(90);
                Bitmap rot = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                String name = "GaleriaLG_" + System.currentTimeMillis() + ".jpg";
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                cv.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Ops.guardPath(false, "Pictures/GaleriaLG"));
                Uri dest = getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (dest != null) {
                    try (OutputStream out = getContentResolver().openOutputStream(dest)) {
                        ok = rot.compress(Bitmap.CompressFormat.JPEG, 92, out);
                    } catch (Exception ignored) {}
                }
            }
            boolean result = ok;
            runOnUiThread(() -> Toast.makeText(this,
                    result ? "Copia girada guardada en Pictures/GaleriaLG" : "No se pudo guardar la copia",
                    Toast.LENGTH_SHORT).show());
        }).start();
    }


    // ---------- v24: girar izquierda/derecha y recortar ----------
    private void rotateCurrent(int degrees) {
        stopSlideshow();
        if (cur().video) {
            // Video: giro solo de la vista (no se guarda).
            videoViewRotation = (videoViewRotation + degrees) % 360f;
            page.animate().rotation(videoViewRotation)
                    .setDuration(260)
                    .setInterpolator(new DecelerateInterpolator()).start();
            return;
        }
        if (rotating || currentBmp == null) return;
        rotating = true;
        final Bitmap base = currentBmp;
        image.animate().rotation(degrees)
                .setDuration(260)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> {
                    image.setRotation(0f);
                    currentBmp = EditOps.rotate(base, degrees);
                    pendingRotation = ((pendingRotation + degrees) % 360 + 360) % 360;
                    image.setImageBitmap(currentBmp);
                    saveRotBtn.setVisibility(pendingRotation != 0
                            ? View.VISIBLE : View.GONE);
                    rotating = false;
                }).start();
    }

    /** Pregunta GUARDAR/DESCARTAR antes de salir o cambiar de foto. */
    private void askSaveRotation(Runnable after) {
        new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                .setTitle("Girar foto")
                .setMessage("¿Guardar la rotación de esta foto?")
                .setNegativeButton("Descartar", (d, w) -> {
                    pendingRotation = 0;
                    saveRotBtn.setVisibility(View.GONE);
                    bmpCache.remove(index);
                    show(index);
                    if (after != null) after.run();
                })
                .setNeutralButton("Cancelar", null)
                .setPositiveButton("Guardar", (d, w) -> saveRotation(after))
                .show();
    }

    private void saveRotation(Runnable after) {
        if (pendingRotation == 0) {
            if (after != null) after.run();
            return;
        }
        final Media.Item it = cur();
        final int degrees = pendingRotation;
        Ops.showProgress(this, "Guardando", 1);
        new Thread(() -> {
            // Resolución completa orientada y giro exacto.
            Bitmap full = EditOps.decodeOriented(this, it.uri, 8192);
            runOnUiThread(() -> {
                Ops.hideProgress();
                if (full == null) {
                    Toast.makeText(this, "No se pudo leer la foto original",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                Bitmap rotated = EditOps.rotate(full, degrees);
                EditOps.saveEdited(this, it, rotated, "_girada", (ok, message) -> {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                    if (ok) {
                        pendingRotation = 0;
                        saveRotBtn.setVisibility(View.GONE);
                        bmpCache.clear();
                        Media.dataDirty = true;
                        show(index);
                    }
                    if (after != null) after.run();
                });
            });
        }).start();
    }

    private void openCrop() {
        stopSlideshow();
        if (cur().video) {
            Toast.makeText(this, "Solo se pueden recortar fotos",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (pendingRotation != 0) {
            askSaveRotation(this::openCrop);
            return;
        }
        CropActivity.pendingItem = cur();
        Intent i = new Intent(this, CropActivity.class);
        startActivityForResult(i, 88);
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,
                    R.anim.ppt_push_in, R.anim.ppt_push_out);
        } else {
            overridePendingTransition(R.anim.ppt_push_in, R.anim.ppt_push_out);
        }
    }

    /** Cierra el visor regresando a la cuadrícula, con transición inversa. */
    private void finishAnimated() {
        if (pendingRotation != 0) {
            askSaveRotation(this::finishAnimated);
            return;
        }
        stopSlideshow();
        finish();
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,
                    R.anim.ppt_pop_in, R.anim.ppt_pop_out);
        } else {
            overridePendingTransition(R.anim.ppt_pop_in, R.anim.ppt_pop_out);
        }
    }

    @Override public void onBackPressed() { finishAnimated(); }

    private void openWith() {
        Media.Item it = cur();
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(it.uri, it.mime != null ? it.mime : "*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(i, "Abrir con")); }
        catch (Exception e) { Toast.makeText(this, "Ninguna app puede abrirlo", Toast.LENGTH_SHORT).show(); }
    }
}
