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
    private FrameLayout page;      // contenedor del paginador (v41)
    private boolean pageAnimating;
    // v41: paginador real como el video de Tadeo: la foto actual y la
    // vecina se ven lado a lado y se deslizan juntas siguiendo el dedo.
    // Tres paginas recicladas (anterior/actual/siguiente); al confirmar
    // el cambio se rota el arreglo y solo se rebinda la pagina lejana.
    private final ZoomImageView[] pages = new ZoomImageView[3];
    private final int[] pageIndex = {-1, -1, -1};
    private float pagerOffset;        // desplazamiento px de la pagina actual
    private float dragStartOffset;
    private android.animation.ValueAnimator settleAnim;
    private boolean settling;
    private boolean dragBlockedByRotation;
    private int pendingFullAt = -1;
    private int pendingFullGen;
    private Media.Item pendingFullItem;
    // v36: caches separados. bmpCache = SOLO resolucion original;
    // previewCache = vista previa 1600px de vecinos/actual. En v35 la
    // precarga guardaba la vista previa en el mismo mapa y podia
    // sobrescribir la foto completa ya cargada, dejandola borrosa para
    // siempre (fullLoaded ya la marcaba como cargada y no se recargaba).
    private final java.util.Map<Integer, Bitmap> bmpCache = new java.util.HashMap<>();
    private final java.util.Map<Integer, Bitmap> previewCache = new java.util.HashMap<>();
    private final java.util.Set<Integer> fullLoaded = java.util.concurrent.ConcurrentHashMap.newKeySet();
    // v37 (repeticion borroso): antes cada show() lanzaba un hilo que
    // decodificaba PRIMERO la vista previa 1600px y despues la completa,
    // mas 4 hilos de vecinos; al pasar paginas rapido decenas de
    // decodificaciones completas competian, la actual llegaba tarde o
    // moria por memoria y el respaldo de 4096px se marcaba fullLoaded
    // (borrosa para siempre). Ahora: un solo hilo para la completa
    // (prioridad a la foto actual, las viejas se saltan por generacion),
    // vistas previas en paralelo en su propio pool y vecinos solo tras
    // asentarse la pagina.
    private final java.util.concurrent.ExecutorService fullExec =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService previewExec =
            java.util.concurrent.Executors.newFixedThreadPool(2);
    private final java.util.concurrent.atomic.AtomicInteger showGen =
            new java.util.concurrent.atomic.AtomicInteger();
    private volatile boolean lastDecodeCapped;
    private int queuedTarget = -1; // v37: destino acumulado al pasar rapido
    private Button playBtn;
    private TextView favStar;
    private PopupWindow popup;
    private OutlineTextView caption;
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
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::finishAnimated);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.BLACK)); // v42
        buildUi();
        show(index);
        if (Media.pendingSlideshow) { Media.pendingSlideshow = false; toggleSlideshow(); }
    }

    @Override protected void onResume() {
        super.onResume();
        MainActivity.resetVideoFlip(this); // v40: volver del reproductor sin desplazamiento
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(slideNext);
        fullExec.shutdownNow();
        previewExec.shutdownNow();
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

    private ImageButton tint(ImageButton b, int color) {
        b.setColorFilter(color); return b;
    }

    private Button barBtn(String text) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextSize(22);
        btn.setAllCaps(false);
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(Color.TRANSPARENT);
        return btn;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        // v41: paginador horizontal de 3 paginas recicladas. Todas
        // escuchan gestos: al pasar paginas muy rapido el dedo puede
        // agarrar la pagina vecina a mitad de la animacion de asentado
        // y debe poder seguir deslizando sin trabarse ni regresarse.
        page = new FrameLayout(this);
        page.setBackgroundColor(Color.BLACK);
        ZoomImageView.Listener pagerListener = new ZoomImageView.Listener() {
            public void onSwipe(int dir) { stopSlideshow(); animateTo(dir); }
            public void onTap() { toggleBars(); }
            public void onDragStart() { stopSlideshow(); startDragPage(); }
            public void onDrag(float dx) { dragPage(dx); }
            public void onDragEnd(float dx, float vx) { endDragPage(dx, vx); }
            public void onDragCancel() { cancelDragPage(); }
            public void onZoomSettled(float sc) { loadTile(sc); }
        };
        for (int i = 0; i < 3; i++) {
            pages[i] = new ZoomImageView(this);
            pages[i].setListener(pagerListener);
            page.addView(pages[i], match());
        }
        image = pages[1];
        page.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> layoutPages());
        root.addView(page, match());

        playBtn = new Button(this);
        playBtn.setText("▶");
        playBtn.setTextSize(39);
        playBtn.setTextColor(Color.WHITE);
        playBtn.setBackgroundColor(0xB3FF7A00); // v37 naranja 70% alpha
        playBtn.setVisibility(View.GONE);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(84), dp(84));
        plp.gravity = Gravity.CENTER;
        playBtn.setOnClickListener(v -> {
            stopSlideshow();
            MainActivity.openVideo(this, items, index); // v42 lista del album // Android pregunta qué reproductor usar
        });
        root.addView(playBtn, plp); // v41: sobre el paginador, sigue el offset

        // Barra superior negra: ← ... cámara compartir papelera ⋮ (sin lápiz, v7)
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(0xB3FF7A00); // v37 naranja 70% alpha
        topBar.setPadding(dp(4), dp(6), dp(4), dp(6));
        ImageButton back = tint(iconBtn(R.drawable.ic_back, "Regresar"), 0xFF2E5BFF); // v41 azul rey
        back.setOnClickListener(v -> finishAnimated());
        topBar.addView(back);
        caption = new OutlineTextView(this);
        caption.setOutlineEnabled(false); // v40: sin contorno blanco solo aqui
        caption.setTextColor(0xFFAAAAAA);
        // v40: dos lineas "1 / 141" y debajo el titulo completo;
        // el tamano se ajusta solo para que quepa en el espacio.
        caption.setTextSize(24);
        caption.setSingleLine(false);
        caption.setMaxLines(2);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        caption.setLineSpacing(0f, 0.95f);
        caption.setAutoSizeTextTypeUniformWithConfiguration(
                14, 24, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        topBar.addView(caption, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageButton cam = tint(iconBtn(R.drawable.ic_camera, "Cámara"), 0xFFFFEB00);
        cam.setOnClickListener(v -> {
            try { startActivity(new Intent(MediaStore.ACTION_IMAGE_CAPTURE)); }
            catch (Exception e) { Toast.makeText(this, "No hay cámara disponible", Toast.LENGTH_SHORT).show(); }
        });
        topBar.addView(cam);
        ImageButton share = tint(iconBtn(R.drawable.ic_share, "Compartir"), 0xFF006400); // v42 verde oscuro
        share.setOnClickListener(v -> share());
        topBar.addView(share);
        ImageButton trash = tint(iconBtn(R.drawable.ic_trash, "Borrar"), 0xFFFF0000); // v41 rojo
        trash.setOnClickListener(v -> delete());
        topBar.addView(trash);
        ImageButton more = tint(iconBtn(R.drawable.ic_more, "Más opciones"), 0xFF1565FF); // v42 azul
        more.setOnClickListener(this::showOverflow);
        topBar.addView(more);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP;
        root.addView(topBar, tlp);

        // ★ de favorito debajo de la barra, a la izquierda (captura LG).
        favStar = new OutlineTextView(this);
        favStar.setText("☆");
        favStar.setTextColor(Color.WHITE);
        favStar.setTextSize(39);
        favStar.setPadding(dp(14), dp(4), dp(14), dp(8));
        favStar.setOnClickListener(v -> toggleFavorite());
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.TOP | Gravity.START;
        flp.topMargin = dp(96); // v40: debajo de la barra de dos lineas, sin tapar la flecha
        root.addView(favStar, flp);

        // v24: barra inferior negra: girar izquierda · recortar ·
        // girar derecha · GUARDAR (solo cuando hay rotación pendiente).
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(0xB3FF7A00); // v37 naranja 70% alpha
        bottomBar.setPadding(dp(8), dp(4), dp(8), dp(4));
        ImageButton rotL = tint(iconBtn(R.drawable.ic_rotate_left, "Girar a la izquierda"), 0xFF9B30FF); // v42 morado
        rotL.setOnClickListener(v -> rotateCurrent(-90));
        bottomBar.addView(rotL);
        cropBtn = tint(iconBtn(R.drawable.ic_crop, "Recortar"), 0xFFFF4FA3); // v42 rosa
        cropBtn.setOnClickListener(v -> openCrop());
        bottomBar.addView(cropBtn);
        ImageButton rotR = tint(iconBtn(R.drawable.ic_rotate_right, "Girar a la derecha"), 0xFF9B30FF); // v42 morado
        rotR.setOnClickListener(v -> rotateCurrent(90));
        bottomBar.addView(rotR);
        View spacer = new View(this);
        bottomBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        saveRotBtn = barBtn("GUARDAR");
        saveRotBtn.setTextColor(0xFF00E676); // v37 verde
        saveRotBtn.setTextSize(25);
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
        Fonts.apply(root); // v26: Olde English en toda la app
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

    // ---------- v41: paginador real (como el video de Tadeo) ----------
    // La foto actual y la vecina se ven lado a lado y se deslizan
    // juntas siguiendo el dedo. Al soltar pasado el umbral o con fling
    // el indice se confirma AL INSTANTE y el offset se rebasa
    // (offset += dir*ancho) para que visualmente nada salte; la
    // animacion de asentado lleva el offset a 0 y puede agarrarse a
    // mitad de camino para seguir pasando paginas muy rapido.
    private void layoutPages() {
        int w = page.getWidth();
        if (w == 0) return;
        for (int i = 0; i < 3; i++) {
            if (pageIndex[i] < 0) { pages[i].setTranslationX((i - 1) * w + pagerOffset); continue; }
            pages[i].setTranslationX((pageIndex[i] - index) * w + pagerOffset);
        }
        if (playBtn != null) playBtn.setTranslationX(pagerOffset);
    }

    private void startDragPage() {
        if (settleAnim != null) settleAnim.cancel();
        settling = false;
        dragStartOffset = pagerOffset;
        dragBlockedByRotation = pendingRotation != 0;
    }

    private void dragPage(float dx) {
        int w = page.getWidth();
        if (w == 0 || dragBlockedByRotation) return;
        float off = dragStartOffset + dx;
        off = Math.max(-w, Math.min(w, off));
        // Resistencia en los extremos (primera/ultima foto).
        if (index == 0 && off > 0) off *= 0.35f;
        if (index == items.size() - 1 && off < 0) off *= 0.35f;
        pagerOffset = off;
        layoutPages();
    }

    private void endDragPage(float dx, float vx) {
        int w = Math.max(1, page.getWidth());
        if (dragBlockedByRotation) {
            dragBlockedByRotation = false;
            if (Math.abs(dx) > w * 0.08f) askSaveRotation(null);
            animateOffsetTo(0f);
            return;
        }
        int dir = 0;
        if (pagerOffset < -w * 0.22f || (vx < -650f && pagerOffset < -w * 0.04f)) dir = 1;
        else if (pagerOffset > w * 0.22f || (vx > 650f && pagerOffset > w * 0.04f)) dir = -1;
        if (dir != 0 && index + dir >= 0 && index + dir < items.size()) {
            pagerOffset += dir * w; // rebase: visualmente nada salta
            show(index + dir, dir);
        }
        animateOffsetTo(0f);
    }

    private void cancelDragPage() {
        // Pellizco a mitad del arrastre: la pagina regresa suave y el
        // gesto queda para zoom, sin cambio de foto erroneo.
        dragBlockedByRotation = false;
        animateOffsetTo(0f);
    }

    private void animateOffsetTo(float target) {
        if (settleAnim != null) settleAnim.cancel();
        final float from = pagerOffset;
        float dist = Math.abs(target - from);
        if (dist < 1f) {
            pagerOffset = target; settling = false; layoutPages();
            scheduleFullLoad();
            return;
        }
        settling = true;
        settleAnim = android.animation.ValueAnimator.ofFloat(from, target);
        settleAnim.setDuration((long) Math.max(120, Math.min(240,
                240 * dist / Math.max(1, page.getWidth()))));
        settleAnim.setInterpolator(new DecelerateInterpolator());
        settleAnim.addUpdateListener(a -> {
            pagerOffset = (float) a.getAnimatedValue();
            layoutPages();
        });
        settleAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                settling = false;
                scheduleFullLoad(); // calidad original al asentarse
                handler.removeCallbacks(preloadTask);
                handler.postDelayed(preloadTask, 120);
            }
        });
        settleAnim.start();
    }

    private void settlePage() { animateOffsetTo(0f); }

    /** Cambia de foto con el paginador (presentacion / swipe programado). */
    private void animateTo(int dir) {
        if (pendingRotation != 0) {
            askSaveRotation(() -> animateTo(dir));
            return;
        }
        int n = index + dir;
        if (n < 0 || n >= items.size()) {
            if (slideshow) {
                show(0, 0);
                pagerOffset = page.getWidth();
                layoutPages();
                animateOffsetTo(0f);
            } else settlePage();
            return;
        }
        if (settleAnim != null) settleAnim.cancel();
        settling = false;
        pagerOffset += dir * Math.max(1, page.getWidth());
        show(n, dir);
        animateOffsetTo(0f);
    }

    /** Rota las 3 paginas al confirmar un cambio de un paso y rebinda
     *  solo la pagina lejana reciclada con el nuevo vecino. */
    private void rotatePages(int dir) {
        if (dir > 0) {
            ZoomImageView recycled = pages[0];
            pages[0] = pages[1]; pages[1] = pages[2]; pages[2] = recycled;
            pageIndex[0] = pageIndex[1]; pageIndex[1] = pageIndex[2];
            bindNeighbor(2, index + 1);
        } else if (dir < 0) {
            ZoomImageView recycled = pages[2];
            pages[2] = pages[1]; pages[1] = pages[0]; pages[0] = recycled;
            pageIndex[2] = pageIndex[1]; pageIndex[1] = pageIndex[0];
            bindNeighbor(0, index - 1);
        }
        image = pages[1];
        pageIndex[1] = index;
    }

    private int assignedIndexOf(ZoomImageView v) {
        for (int i = 0; i < 3; i++) if (pages[i] == v) return pageIndex[i];
        return -1;
    }

    /** Deja lista una pagina vecina con su vista previa (1600px) para
     *  que al deslizar se vea junto a la actual; la calidad original
     *  se carga cuando esa pagina queda asentada como actual. */
    private void bindNeighbor(int slot, int idx) {
        ZoomImageView v = pages[slot];
        pageIndex[slot] = idx;
        v.clearTile();
        v.reset();
        if (idx < 0 || idx >= items.size()) {
            v.setImageBitmap(null);
            v.setVisibility(View.INVISIBLE);
            return;
        }
        v.setVisibility(View.VISIBLE);
        Media.Item it = items.get(idx);
        v.setFullSize(it.width, it.height);
        Bitmap cached = bmpCache.get(idx);
        Bitmap preview = previewCache.get(idx);
        if (cached != null) { v.setImageBitmap(cached); return; }
        if (preview != null) { v.setImageBitmap(preview); return; }
        if (it.video) { Media.thumb(v, it.uri, 900); return; }
        v.setImageBitmap(null);
        previewExec.execute(() -> {
            if (Math.abs(idx - index) > 1) return; // ya paso de largo
            Bitmap prev = decode(it.uri, 1600);
            if (prev == null) return;
            synchronized (previewCache) { previewCache.put(idx, prev); }
            runOnUiThread(() -> {
                if (assignedIndexOf(v) == idx && !fullLoaded.contains(idx)
                        && bmpCache.get(idx) == null)
                    v.setImageBitmapKeepZoom(prev);
            });
        });
    }

    /** v41: la foto a resolucion original se carga al asentarse la
     *  pagina (offset 0, sin animacion), no durante el paso rapido,
     *  para que deslizar muy rapido no compita con decodificaciones. */
    private final Runnable fullTask = () -> {
        if (pendingFullAt < 0) return;
        if (settling || pagerOffset != 0f) {
            handler.postDelayed(this.fullTask, 90);
            return;
        }
        int at = pendingFullAt, gen = pendingFullGen;
        Media.Item it = pendingFullItem;
        pendingFullAt = -1;
        if (it != null && at == index && !fullLoaded.contains(at))
            loadFull(at, gen, it);
    };

    private void scheduleFullLoad() {
        if (pendingFullAt < 0) return;
        handler.removeCallbacks(fullTask);
        handler.post(fullTask);
    }

    private void loadFull(int at, int gen, Media.Item it) {
        fullExec.execute(() -> {
            if (gen != showGen.get() && Math.abs(at - index) > 0) return;
            Bitmap full = decodeFull(it.uri);
            if (full != null) {
                synchronized (bmpCache) {
                    bmpCache.put(at, full);
                    bmpCache.keySet().removeIf(k -> Math.abs(k - at) > 1);
                }
                if (!lastDecodeCapped) fullLoaded.add(at);
                runOnUiThread(() -> {
                    if (index == at && pendingRotation == 0) {
                        currentBmp = full;
                        image.setImageBitmapKeepZoom(full);
                    }
                });
            }
        });
    }

    private void show(int i) { show(i, 0); }

    private void show(int i, int shiftDir) {
        index = i;
        if (shiftDir != 0) {
            rotatePages(shiftDir);
        } else {
            if (settleAnim != null) settleAnim.cancel();
            settling = false;
            pagerOffset = 0f;
            image = pages[1];
            pageIndex[1] = index;
            bindNeighbor(0, index - 1);
            bindNeighbor(2, index + 1);
        }
        layoutPages();
        pendingRotation = 0;
        videoViewRotation = 0f;
        page.setRotation(0f);
        if (saveRotBtn != null) saveRotBtn.setVisibility(View.GONE);
        Media.Item it = cur();
        if (cropBtn != null)
            cropBtn.setVisibility(it.video ? View.GONE : View.VISIBLE);
        caption.setText((index + 1) + " / " + items.size() + "\n" + (it.name == null ? "" : it.name)); // v40 dos lineas
        updateFavBtn();
        image.setVisibility(View.VISIBLE);
        if (it.video) {
            // Miniatura grande + ▶: la reproducción la hace la app que elija el usuario.
            playBtn.setVisibility(View.VISIBLE);
            playBtn.setText("▶");
            Media.thumb(image, it.uri, 900);
        } else {
            playBtn.setVisibility(View.GONE);
            image.setFullSize(it.width, it.height);
            Bitmap cached = bmpCache.get(index);       // resolucion original
            Bitmap preview = previewCache.get(index);  // vista previa 1600px
            if (cached != null) { currentBmp = cached; image.setImageBitmap(cached); }
            else if (preview != null) { currentBmp = preview; image.setImageBitmap(preview); }
            else if (image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable
                    && ((android.graphics.drawable.BitmapDrawable) image.getDrawable())
                            .getBitmap() != null) {
                // La pagina reciclada ya traia su vista previa: se queda.
                currentBmp = ((android.graphics.drawable.BitmapDrawable)
                        image.getDrawable()).getBitmap();
                image.reset();
            } else currentBmp = null;
            final int at = index;
            final int gen = showGen.incrementAndGet();
            if (!fullLoaded.contains(at)) {
                // Vista previa inmediata si no hay nada que mostrar; la
                // completa va en paralelo pero SOLO al asentarse la
                // pagina (v41), con prioridad a la foto actual y salto
                // de tareas viejas por generacion (v37).
                if (cached == null && preview == null && currentBmp == null) {
                    previewExec.execute(() -> {
                        Bitmap prev = decode(it.uri, 1600);
                        if (prev != null) {
                            synchronized (previewCache) { previewCache.put(at, prev); }
                            runOnUiThread(() -> {
                                if (index == at && gen == showGen.get()
                                        && !fullLoaded.contains(at)) {
                                    currentBmp = prev;
                                    image.setImageBitmapKeepZoom(prev);
                                }
                            });
                        }
                    });
                }
                pendingFullAt = at;
                pendingFullGen = gen;
                pendingFullItem = it;
                scheduleFullLoad();
            }
        }
        // v37: vecinos solo tras asentarse (250ms sin cambiar de
        // pagina); durante el paso rapido no compiten con la actual.
        handler.removeCallbacks(preloadTask);
        handler.postDelayed(preloadTask, 250);
    }

    /** Precarga la vista previa de vecinos para que el cambio no entre
     *  en blanco. Solo previewCache: jamas toca bmpCache ni fullLoaded
     *  (v35 limpiaba fullLoaded en cada precarga y sobrescribia la foto
     *  completa con la vista previa borrosa). */
    /** v37: region visible a resolucion ORIGINAL con
     *  BitmapRegionDecoder (como la galeria nativa): aunque la foto
     *  completa se muestreara por memoria (>36MP), al zoom la zona
     *  visible se decodifica 1:1 y se dibuja encima. */
    private void loadTile(float sc) {
        Media.Item it = cur();
        if (it.video || sc <= 1.2f) return;
        android.graphics.Rect rect = image.visibleFullRect();
        if (rect == null) return;
        final int at = index;
        previewExec.execute(() -> {
            // Con rotacion EXIF las coords del region decoder (sin
            // orientar) no coinciden: no superponer mosaico.
            try (InputStream ex = getContentResolver().openInputStream(it.uri)) {
                int o = new ExifInterface(ex).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (o == ExifInterface.ORIENTATION_ROTATE_90
                        || o == ExifInterface.ORIENTATION_ROTATE_270) return;
            } catch (Exception ignored) {}
            try (InputStream in = getContentResolver().openInputStream(it.uri)) {
                android.graphics.BitmapRegionDecoder dec =
                        android.graphics.BitmapRegionDecoder.newInstance(in, false);
                if (dec == null) return;
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 1;
                o.inPreferredConfig = Bitmap.Config.ARGB_8888;
                o.inScaled = false;
                Bitmap tile = dec.decodeRegion(rect, o);
                dec.recycle();
                if (tile != null) {
                    tile.setDensity(Bitmap.DENSITY_NONE);
                    runOnUiThread(() -> {
                        if (index == at) image.setTile(tile, rect);
                    });
                }
            } catch (Exception ignored) {}
        });
    }

    private final Runnable preloadTask = this::preloadNeighbors;

    private void preloadNeighbors() {
        // Suelta vistas previas lejanas para no crecer sin limite.
        synchronized (previewCache) {
            previewCache.keySet().removeIf(k -> Math.abs(k - index) > 3);
        }
        for (int d : new int[]{-2, -1, 1, 2}) {
            final int at = index + d;
            if (at < 0 || at >= items.size()) continue;
            synchronized (previewCache) {
                if (previewCache.containsKey(at) || bmpCache.containsKey(at)) continue;
            }
            Media.Item nb = items.get(at);
            if (nb.video) continue;
            previewExec.execute(() -> {
                Bitmap bmp = decode(nb.uri, 1600);
                if (bmp != null) {
                    synchronized (previewCache) { previewCache.put(at, bmp); }
                    runOnUiThread(() -> {
                        for (int i = 0; i < 3; i++)
                            if (pageIndex[i] == at && i != 1
                                    && bmpCache.get(at) == null)
                                pages[i].setImageBitmapKeepZoom(bmp);
                    });
                }
            });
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
            while (bounds.outWidth / (sample * 2) >= maxDim / 2
                    && bounds.outHeight / (sample * 2) >= maxDim / 2
                    && (bounds.outWidth / sample > maxDim
                        || bounds.outHeight / sample > maxDim)) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            opts.inScaled = false;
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

    /** v35: resolucion original (sin muestreo) hasta 8192px por lado y
     *  ~36 MP en memoria; solo fotos enormes se muestrean lo minimo. */
    private Bitmap decodeFull(Uri uri) {
        lastDecodeCapped = false;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0) { lastDecodeCapped = true; return decode(uri, 6144); }
            int sample = 1;
            while (bounds.outWidth / sample > 8192
                    || bounds.outHeight / sample > 8192
                    || (long) (bounds.outWidth / sample)
                            * (bounds.outHeight / sample) > 36_000_000L) sample *= 2;
            if (sample > 1) lastDecodeCapped = true;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            // v37: faltaba inScaled=false en la completa (la vista
            // previa si lo tenia): con escala por densidad el bitmap
            // podia quedar reducido segun el dpi del archivo.
            opts.inScaled = false;
            opts.inDensity = 0;
            opts.inTargetDensity = 0;
            Bitmap bmp;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return null;
            // Verificacion de dimensiones: lo decodificado debe ser el
            // original (o el original/muestra si es enorme >36MP).
            int expW = bounds.outWidth / sample, expH = bounds.outHeight / sample;
            if (bmp.getWidth() < expW * 0.9 || bmp.getHeight() < expH * 0.9)
                lastDecodeCapped = true;
            bmp.setDensity(Bitmap.DENSITY_NONE);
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
        } catch (OutOfMemoryError e) {
            lastDecodeCapped = true;
            return decode(uri, 6144);
        } catch (Exception e) {
            return null;
        }
    }

    private void updateFavBtn() {
        boolean fav = MainActivity.favorites(this).contains(MainActivity.canonicalFav(cur().uri.toString()));
        favStar.setText(fav ? "★" : "☆");
        favStar.setTextColor(fav ? 0xFFFFD54F : Color.WHITE);
    }

    private void toggleFavorite() {
        Set<String> favs = MainActivity.favorites(this);
        String key = MainActivity.canonicalFav(cur().uri.toString());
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

    private void delete() {
        // v33: Borrar elimina PERMANENTEMENTE (sin papelera, para que
        // no queden archivos .trashed- visibles desde la PC), con la
        // confirmación manual de Android.
        new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                .setTitle("Eliminar permanentemente")
                .setMessage("¿Eliminar permanentemente \"" + cur().name
                        + "\"? No se podrá recuperar.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (d, w) -> {
                    try {
                        startIntentSenderForResult(android.provider.MediaStore.createDeleteRequest(getContentResolver(), java.util.Collections.singletonList(cur().uri)).getIntentSender(), 42, null, 0, 0, 0);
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
                bmpCache.clear(); previewCache.clear(); fullLoaded.clear();
                Media.dataDirty = true;
                show(index);
            }
            return;
        }
        if (Ops.onActivityResult(this, req, res)) return;
        if (req == 42 && res == RESULT_OK) {
            Media.dataDirty = true;
            bmpCache.clear(); previewCache.clear(); fullLoaded.clear();
            Toast.makeText(this, "Eliminado", Toast.LENGTH_SHORT).show();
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
            TextView row = new OutlineTextView(this);
            row.setText(opts[i]);
            row.setTextColor(0xFF111111);
            row.setTextSize(30);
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
        Fonts.applyRed(menu); // v31: recuadro blanco, rojo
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
                    bmpCache.remove(index); fullLoaded.remove(index);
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
                        bmpCache.clear(); previewCache.clear(); fullLoaded.clear();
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
        if (it.video) { MainActivity.openVideo(this, items, index); return; } // v42
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(it.uri, it.mime != null ? it.mime : "*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(i, "Abrir con")); }
        catch (Exception e) { Toast.makeText(this, "Ninguna app puede abrirlo", Toast.LENGTH_SHORT).show(); }
    }
}
