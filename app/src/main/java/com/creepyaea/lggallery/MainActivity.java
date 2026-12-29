package com.creepyaea.lggallery;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AnimationUtils;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.AbsListView;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Galería estilo LG (v10): barra azul pizarra, cuadrícula uniforme de álbumes,
 * cajón lateral (Álbumes/Videos/Favoritos),
 * menú de 3 puntos y diálogo al dejar presionado un álbum, según capturas del usuario.
 */
public class MainActivity extends Activity {
    static final int SLATE = 0xFF42577A;
    // Seleccionado (v7): azul transparente al 60% sobre la miniatura + ✓ blanco.
    static final int SELECT_BLUE = 0x990078FF;
    static final int SLATE_DARK = 0xFF364A68;

    static final int M_ALBUMS = 0, M_VIDEOS = 2,
            M_FAVORITES = 4, M_ALBUM = 5, M_SETTINGS = 7, M_HELP = 8,
            M_DESTINATION = 9;

    private List<Media.Item> all = new ArrayList<>();
    private int mode = M_ALBUMS;
    private String albumId, albumName;
    private boolean selectMode = false; // selección de álbumes (Borrar/Ocultar/Mostrar)
    private String albumAction = null; // "BORRAR" | "OCULTAR" | "MOSTRAR" | "PREFERIDO" (v25)
    private boolean unhideMode = false; // cuadrícula solo con álbumes ocultos (v12)
    private final Set<String> selectedAlbums = new java.util.LinkedHashSet<>(); // orden de toque (preferidos v26)
    // Modo selección de fotos/videos (v6, captura LG): MOVER/COPIAR/COMPARTIR/BORRAR
    private String mediaAction = null; // null = sin selección; "GENERICO" = presión larga
    private final Set<String> selectedItems = new HashSet<>();
    private List<Media.Item> currentGridItems = new ArrayList<>();
    private int currentAlbumsCount = 0;
    private Set<String> lockedCache = new HashSet<>();
    private LinearLayout topBar;
    private String pendingNewAlbum;
    // v34: carpetas del álbum(es) que se está borrando, para eliminar
    // también la carpeta vacía (y gemelos) tras el borrado permanente.
    private List<String> pendingDeleteFolders;
    // v10: pantalla "Seleccione el destino" (captura LG) para Mover/Copiar.
    private String destAction;            // "MOVER" o "COPIAR"
    private List<Media.Item> destItems;
    private int destReturnMode = M_ALBUM;

    private FrameLayout content, drawerOverlay, rootFrame;
    private View drawerPanel, drawerDim; // v31: gesto de cajón siguiendo el dedo
    private float edgeDownX, edgeDownY; private boolean edgeTracking, drawerDragging, drawerOpening;
    private PinchGridView currentGrid;
    private BaseAdapter currentAdapter;
    private TextView title;
    private View bottomBar;
    private PopupWindow popup;
    private android.window.OnBackInvokedCallback backCallback;
    private int pendingAnim = 0; // 1 = avanzar (PowerPoint push), -1 = retroceder
    private int bottomInset = 0;
    private TextView fastThumb, fastBubble;
    private boolean fastDragging = false;
    // v17: fundido de la pastilla como en la v12 (clickable=false antes
    // de desvanecer; GONE al terminar la animación).
    private final Runnable hideFast = () -> {
        if (fastDragging) return;
        if (fastThumb != null) {
            final TextView thumb = fastThumb;
            thumb.setClickable(false);
            thumb.animate().alpha(0f).setDuration(300).withEndAction(() -> {
                if (!fastDragging) thumb.setVisibility(View.GONE);
            }).start();
        }
        if (fastBubble != null) {
            final TextView bubble = fastBubble;
            bubble.animate().alpha(0f).setDuration(300).withEndAction(() ->
                    bubble.setVisibility(View.GONE)).start();
        }
    };
    private interface FastLabel { String label(int pos); }
    private Runnable nearEndAction; // v12: carga progresiva al llegar al final

    // ---------- Preferencias ----------
    public static SharedPreferences prefs(Activity a) {
        return a.getSharedPreferences("galeria", MODE_PRIVATE);
    }
    /** v46: URI canónica de favorito: el Reproductor usa el volumen
     *  real (external_primary/UUID) y la Galería "external"; sin
     *  normalizar, la misma foto/video serían favoritos distintos. */
    public static String canonicalFav(String s) {
        if (s == null) return "";
        try {
            android.net.Uri u = android.net.Uri.parse(s);
            java.util.List<String> seg = u.getPathSegments();
            if ("media".equals(u.getAuthority()) && seg.size() >= 4
                    && ("video".equals(seg.get(seg.size() - 3))
                        || "images".equals(seg.get(seg.size() - 3)))) {
                return "content://media/external/" + seg.get(seg.size() - 3)
                        + "/media/" + seg.get(seg.size() - 1);
            }
        } catch (Exception ignored) {}
        return s;
    }
    public static Set<String> favorites(Activity a) {
        Set<String> out = new HashSet<>();
        for (String s : prefs(a).getStringSet("favs", new HashSet<>()))
            out.add(canonicalFav(s));
        // v48: también el archivo compartido Download/LGApps/
        // favoritos.txt que escribe el Reproductor (tercera vía).
        try (android.database.Cursor c = a.getContentResolver().query(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                new String[]{android.provider.MediaStore.Downloads._ID},
                android.provider.MediaStore.Downloads.DISPLAY_NAME + "=? AND "
                        + android.provider.MediaStore.Downloads.RELATIVE_PATH + " LIKE ?",
                new String[]{"favoritos.txt", "%LGApps%"}, null)) {
            while (c != null && c.moveToNext()) {
                android.net.Uri u = android.content.ContentUris.withAppendedId(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        c.getLong(0));
                try (java.io.BufferedReader r = new java.io.BufferedReader(
                        new java.io.InputStreamReader(
                                a.getContentResolver().openInputStream(u), "UTF-8"))) {
                    String line;
                    while ((line = r.readLine()) != null)
                        if (!line.trim().isEmpty()) out.add(canonicalFav(line.trim()));
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        try {
            java.io.File f = new java.io.File(
                    android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS),
                    "LGApps/favoritos.txt");
            if (f.exists()) try (java.io.BufferedReader r =
                    new java.io.BufferedReader(new java.io.InputStreamReader(
                            new java.io.FileInputStream(f), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null)
                    if (!line.trim().isEmpty()) out.add(canonicalFav(line.trim()));
            }
        } catch (Exception ignored) {}
        return out;
    }
    public static Set<String> locked(Activity a) {
        return new HashSet<>(prefs(a).getStringSet("locked", new HashSet<>()));
    }
    private boolean sortAsc() { return prefs(this).getBoolean("sortAsc", false); }
    // v27: orden de ÁLBUMES: "recent" / "old" / "nameAZ" / "nameZA".
    // Con nombre A-Z/Z-A, mover/copiar una foto a un álbum ya NO lo
    // sube hasta arriba (el orden no depende de la fecha). Sin pref
    // guardada se migra desde sortAsc (recientes/antiguos).
    private String albumSort() {
        String m = prefs(this).getString("albumSort", null);
        if (m != null) return m;
        return sortAsc() ? "old" : "recent";
    }
    private void setAlbumSort(String mode) {
        SharedPreferences.Editor e = prefs(this).edit()
                .putString("albumSort", mode);
        if ("recent".equals(mode)) e.putBoolean("sortAsc", false);
        if ("old".equals(mode)) e.putBoolean("sortAsc", true);
        e.apply();
    }
    private boolean showLocked() { return prefs(this).getBoolean("showLocked", false); }
    private boolean showDuration() { return prefs(this).getBoolean("showDuration", true); }
    // v33: Borrar SIEMPRE elimina PERMANENTEMENTE (createDeleteRequest),
    // sin papelera: lo borrado a la papelera quedaba como archivos
    // .trashed- ocultos en el teléfono pero visibles al conectar a la
    // PC. Sin opción en Ajustes; la preferencia vieja se limpia al
    // abrir la app (ver onCreate).
    private int albumColumns() { return clampCols(prefs(this).getInt("albumColumns", 3)); }
    private int mediaColumns() {
        return clampCols(prefs(this).getInt("mediaColumns", prefs(this).getInt("columns", 3)));
    }
    private static int clampCols(int c) { return Math.max(PinchGridView.MIN_COLS, Math.min(PinchGridView.MAX_COLS, c)); }
    // v26: álbumes preferidos ILIMITADOS, en el orden en que Tadeo los
    // eligió. Se guardan como lista ordenada (ids separados por \n);
    // el preferido único de v25 ("preferredAlbum") se migra solo.
    private java.util.List<String> preferredAlbums() {
        java.util.List<String> out = new ArrayList<>();
        String raw = prefs(this).getString("preferredAlbums", null);
        if (raw != null) {
            for (String id : raw.split("\n"))
                if (!id.trim().isEmpty() && !out.contains(id.trim()))
                    out.add(id.trim());
            return out;
        }
        String old = prefs(this).getString("preferredAlbum", null);
        if (old != null) out.add(old);
        return out;
    }
    private boolean isPreferred(String albumId) {
        return albumId != null && preferredAlbums().contains(albumId);
    }
    private void savePreferredAlbums(java.util.List<String> ids) {
        prefs(this).edit()
                .putString("preferredAlbums", String.join("\n", ids))
                .remove("preferredAlbum")
                .apply();
    }
    // v12: álbumes ocultos (solo dentro de la app, persistente).
    private Set<String> hiddenAlbums() {
        return new HashSet<>(prefs(this).getStringSet("hiddenAlbums", new HashSet<>()));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // v25/v33: no existe opción de borrado en Ajustes; desde v33
        // Borrar siempre es permanente, así que la preferencia vieja
        // «deletePermanent» ya no manda nada y se limpia.
        if (prefs(this).contains("deletePermanent"))
            prefs(this).edit().remove("deletePermanent").apply();
        // Predictive back (Android 13+): sin registrar este callback, el sistema
        // cierra la actividad sin llamar a onBackPressed (ese era el error de la v2).
        backCallback = () -> { if (!handleBack()) finish(); };
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        buildUi();
        if (hasPermission()) load();
        else requestFullMediaAccess();
    }

    @Override protected void onResume() {
        super.onResume();
        resetVideoFlip(this); // v39
        cleanupTouchOverlays(); // v42 toques del centro al volver
        if (Media.pendingSelectAction != null) {
            // Mover/Copiar pedido desde el visor: entrar a selección con el
            // elemento actual preseleccionado, en su álbum. v8: si la
            // cuadrícula de ese álbum ya está en pantalla, entrar EN SITIO
            // sin load()/showMode(): reconstruirla dejaba los mosaicos en
            // blanco mientras las miniaturas se recargaban (bug reportado
            // dentro de álbumes; en Álbumes no pasaba porque no se recargaba).
            boolean sameAlbumGrid = mode == M_ALBUM && currentGrid != null
                    && Media.pendingAlbumId != null
                    && Media.pendingAlbumId.equals(albumId)
                    && !currentGridItems.isEmpty();
            mediaAction = Media.pendingSelectAction;
            selectedItems.clear();
            if (Media.pendingSelectUri != null) selectedItems.add(Media.pendingSelectUri);
            albumId = Media.pendingAlbumId;
            albumName = Media.pendingAlbumName;
            mode = M_ALBUM;
            Media.pendingSelectAction = null;
            Media.pendingSelectUri = null;
            if (sameAlbumGrid) refreshSelectionUi();
            else if (hasPermission() && !all.isEmpty()) showMode();
            else if (hasPermission()) load();
            else showMode();
            return;
        }
        // v8: NO recargar en cada onResume. Antes load()->showMode()
        // destruía la cuadrícula al volver del visor/cámara/compartir y
        // las miniaturas del álbum (muchas, algunas de video lentas)
        // tardaban en volver: pantalla en blanco. Solo recargar si el
        // visor marcó cambios (borrar/renombrar/bloquear/favorito).
        if (hasPermission() && (all.isEmpty() || Media.dataDirty)) {
            Media.dataDirty = false;
            load();
        }
    }


    /** v42: al volver del visor/reproductor, ninguna vista transparente
     *  puede quedar tapando los mosaicos del centro: cajon saliente que
     *  no termino su animacion (hijos aun clicables), popup, pastilla/
     *  burbuja de scroll rapido y estado de gesto de la cuadricula. */
    private void cleanupTouchOverlays() {
        if (popup != null) { try { popup.dismiss(); } catch (Exception ignored) {} popup = null; }
        fastDragging = false;
        if (fastThumb != null) {
            fastThumb.removeCallbacks(hideFast);
            fastThumb.animate().cancel();
            fastThumb.setClickable(false); fastThumb.setVisibility(View.GONE);
        }
        if (fastBubble != null) {
            fastBubble.animate().cancel();
            fastBubble.setClickable(false); fastBubble.setVisibility(View.GONE);
        }
        if (rootFrame != null) {
            for (int i = rootFrame.getChildCount() - 1; i >= 0; i--) {
                View child = rootFrame.getChildAt(i);
                if ("drawerClosing".equals(child.getTag())
                        || (child != content && drawerOverlay == null
                            && child instanceof FrameLayout
                            && ((FrameLayout) child).getChildCount() == 2
                            && child != bottomBar
                            && rootFrame.indexOfChild(child) > 1)) {
                    disableTouchRecursive(child);
                    rootFrame.removeView(child);
                }
            }
        }
        edgeTracking = false; drawerDragging = false;
        if (currentGrid != null) {
            currentGrid.resetGestureState();
            currentGrid.setPressed(false);
            for (int i = 0; i < currentGrid.getChildCount(); i++) {
                View c = currentGrid.getChildAt(i);
                c.clearAnimation(); c.setPressed(false);
                c.setAlpha(1f); c.setScaleX(1f); c.setScaleY(1f);
            }
            // Re-enlazar visibles: listeners de toque frescos en cada mosaico.
            if (currentAdapter != null)
                currentGrid.post(() -> {
                    if (currentAdapter != null) currentAdapter.notifyDataSetChanged();
                });
        }
    }

    private static void disableTouchRecursive(View v) {
        v.setClickable(false); v.setLongClickable(false);
        v.setOnTouchListener((x, e) -> false);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++)
                disableTouchRecursive(g.getChildAt(i));
        }
    }

    private boolean hasPermission() {
        if (!true) // Android 10-12
            return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        return checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                || (android.os.Build.VERSION.SDK_INT >= 34 && checkSelfPermission(
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        == PackageManager.PERMISSION_GRANTED);
    }

    /** Acceso COMPLETO a fotos y videos (no el parcial de Android 14+). */
    private boolean hasFullMediaAccess() {
        if (!true) return hasPermission();
        return checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
    }

    /** Acceso parcial: el usuario eligió solo algunas fotos/videos. */
    private boolean hasPartialMediaAccess() {
        return android.os.Build.VERSION.SDK_INT >= 34 && !hasFullMediaAccess()
                && checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        == PackageManager.PERMISSION_GRANTED;
    }

    private void requestFullMediaAccess() {
        if (!true) { // Android 10-12
            requestPermissions(true
                    ? new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}
                    : new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            return;
        }
        requestPermissions(android.os.Build.VERSION.SDK_INT >= 34
                ? new String[]{Manifest.permission.READ_MEDIA_IMAGES,
                        Manifest.permission.READ_MEDIA_VIDEO,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}
                : new String[]{Manifest.permission.READ_MEDIA_IMAGES,
                        Manifest.permission.READ_MEDIA_VIDEO}, 1);
    }

    private void openAppSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Abre Ajustes → Apps → Galería → Permisos",
                    Toast.LENGTH_LONG).show();
        }
    }

    /**
     * v18: requisito de permiso explícito antes de mover/copiar/eliminar.
     * - Sin ningún acceso: se pide el permiso y no se ejecuta.
     * - Acceso parcial (solo algunas fotos): se explica y se ofrece dar
     *   acceso completo; puede continuar así si quiere.
     * - Acceso completo: se ejecuta directo.
     */
    private void withMediaPermission(String accion, Runnable proceed) {
        if (hasFullMediaAccess()) { proceed.run(); return; }
        if (!hasPermission()) {
            Toast.makeText(this,
                    "Primero concede el permiso de fotos y videos para " + accion,
                    Toast.LENGTH_LONG).show();
            requestFullMediaAccess();
            return;
        }
        new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                .setTitle("Acceso limitado a tus fotos")
                .setMessage("Solo diste acceso a algunas fotos y videos. "
                        + "Para " + accion + " sin errores conviene dar acceso "
                        + "completo a Fotos y videos. Android pedirá tu "
                        + "confirmación manual cuando haga falta.")
                .setNegativeButton("Cancelar", null)
                .setNeutralButton("Continuar así", (d, w) -> proceed.run())
                .setPositiveButton("Dar acceso completo", (d, w) -> {
                    requestFullMediaAccess();
                    Toast.makeText(this,
                            "Elige «Permitir todo» y vuelve a intentarlo",
                            Toast.LENGTH_LONG).show();
                })
                .show();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (hasPermission()) load();
        else showEmpty("Sin permiso para ver tus fotos.\n\nToca aquí para intentarlo de nuevo.",
                this::requestFullMediaAccess);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    private int screenW() { return getResources().getDisplayMetrics().widthPixels; }

    // ---------- Estructura: barra pizarra + contenido + cajón ----------
    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        rootFrame = root;
        root.setBackgroundColor(Color.WHITE);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, match());

        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(SLATE);
        topBar.setPadding(dp(6), dp(6), dp(6), dp(6));
        col.addView(topBar);

        content = new FrameLayout(this);
        content.setBackgroundColor(Color.WHITE);
        col.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // v9: la barra inferior va ANCLADA al fondo del FrameLayout raíz
        // con altura fija, FUERA de la columna vertical. En la v8 era el
        // tercer hijo de la columna (topBar / content weight=1 / bottomBar)
        // y al hacerse visible en selección dentro de un álbum se expandía
        // a toda la pantalla (fondo gris #E8ECF1 con CANCELAR/MOVER flotando
        // a media pantalla, captura del usuario), colapsando la cuadrícula
        // a altura cero. Anclada con altura fija no puede taparla; el
        // contenido recibe padding inferior cuando la barra se muestra.
        bottomBar = buildSelectBar();
        bottomBar.setVisibility(View.GONE);
        bottomBar.setElevation(dp(8));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        blp.gravity = Gravity.BOTTOM;
        root.addView(bottomBar, blp);

        root.setOnApplyWindowInsetsListener((v, in) -> {
            bottomInset = in.getSystemWindowInsetBottom();
            col.setPadding(0, in.getSystemWindowInsetTop(), 0, bottomInset);
            col.setBackgroundColor(SLATE);
            content.setBackgroundColor(mode == M_SETTINGS ? 0xFFD9A400 : mode == M_HELP ? 0xFF8B0000 : Color.WHITE); // v43 ayuda rojo oscuro
            if (bottomBar.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams lp =
                        (FrameLayout.LayoutParams) bottomBar.getLayoutParams();
                lp.bottomMargin = bottomInset;
                bottomBar.setLayoutParams(lp);
            }
            return in;
        });
        Fonts.apply(root); // v26: Olde English en toda la app
        setContentView(root);
        showMode();
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private ImageButton barIcon(int res, String desc) { return barIcon(res, desc, 0); }
    private ImageButton barIcon(int res, String desc, int color) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(res);
        if (color != 0) b.setColorFilter(color); // v43 colores pedidos
        b.setContentDescription(desc);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        return b;
    }

    private View buildSelectBar() {
        // Contenedor vacío; el contenido se reconstruye en refreshBottomBar()
        // según el modo (álbumes o selección de fotos estilo LG).
        return new LinearLayout(this);
    }

    /** Barra superior según pantalla (capturas LG v6). */
    private void rebuildTopBar() {
        if (topBar == null) return;
        topBar.removeAllViews();
        if (mode == M_DESTINATION) {
            // Captura LG: "Seleccione el destino" + icono nuevo álbum (🖼+).
            title = barTitle("Seleccione el destino");
            topBar.addView(title, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ImageButton newAlbum = barIcon(R.drawable.ic_new_album, "Nuevo álbum");
            newAlbum.setOnClickListener(v -> showNewAlbumDialog(name ->
                    performDestination(name, "Pictures/" + name + "/")));
            topBar.addView(newAlbum);
            return;
        }
        if (mediaAction != null || (selectMode && mode == M_ALBUMS)) {
            // Selección (fotos o álbumes, igual interfaz v12):
            // ☐ Selec. todo ......... N / seleccionado(s)
            boolean albumSel = mediaAction == null;
            int selCount = albumSel ? selectedAlbums.size() : selectedItems.size();
            // v26: preferidos es selección múltiple ilimitada, igual
            // interfaz que Borrar (con «Selec. todo» y conteo).
            boolean allSel = albumSel
                    ? selCount > 0 && selCount >= currentAlbumsCount
                    : !currentGridItems.isEmpty()
                            && selectedItems.size() >= currentGridItems.size();
            TextView check = new OutlineTextView(this);
            check.setText(allSel ? "☑" : "☐");
            check.setTextColor(Color.WHITE);
            check.setTextSize(32);
            check.setPadding(dp(10), dp(4), dp(6), dp(4));
            check.setOnClickListener(v -> { if (albumSel) toggleSelectAllAlbums(); else toggleSelectAll(); });
            topBar.addView(check);
            TextView selAll = new OutlineTextView(this);
            selAll.setText("Selec. todo");
            selAll.setTextColor(Color.WHITE);
            selAll.setTextSize(30);
            selAll.setOnClickListener(v -> { if (albumSel) toggleSelectAllAlbums(); else toggleSelectAll(); });
            topBar.addView(selAll, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout countCol = new LinearLayout(this);
            countCol.setOrientation(LinearLayout.VERTICAL);
            countCol.setGravity(Gravity.END);
            TextView count = new OutlineTextView(this);
            count.setText(String.valueOf(selCount));
            count.setTextColor(Color.WHITE);
            count.setTextSize(25);
            count.setGravity(Gravity.END);
            countCol.addView(count);
            TextView selLabel = new OutlineTextView(this);
            selLabel.setText(selCount == 1 ? "seleccionado" : "seleccionados");
            selLabel.setTextColor(Color.WHITE);
            selLabel.setTextSize(22);
            selLabel.setGravity(Gravity.END);
            countCol.addView(selLabel);
            countCol.setPadding(0, 0, dp(8), 0);
            topBar.addView(countCol);
            title = new OutlineTextView(this); // título oculto, showMode lo sigue usando
            return;
        }
        if (mode == M_ALBUM) {
            // Interior de álbum: ← Nombre ....... cámara compartir papelera ⋮
            ImageButton back = barIcon(R.drawable.ic_back, "Regresar", 0xFF00E676); // v43 verde
            back.setOnClickListener(v -> navigateTo(M_ALBUMS, false));
            topBar.addView(back);
            title = barTitle(albumName == null ? "Álbum" : albumName);
            topBar.addView(title, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            topBar.addView(cameraBtn());
            ImageButton share = barIcon(R.drawable.ic_share, "Compartir", 0xFFFF6D00); // v43 naranja
            share.setOnClickListener(v -> enterMediaSelection("COMPARTIR", null));
            topBar.addView(share);
            ImageButton trash = barIcon(R.drawable.ic_trash, "Borrar", 0xFF00E5FF); // v43 cian
            trash.setOnClickListener(v -> enterMediaSelection("BORRAR", null));
            topBar.addView(trash);
            ImageButton more = barIcon(R.drawable.ic_more, "Más opciones", 0xFFAA00FF); // v43 morado
            more.setOnClickListener(this::showAlbumOverflow);
            topBar.addView(more);
            return;
        }
        ImageButton burger = barIcon(R.drawable.ic_menu, "Menú", 0xFFAA00FF); // v43 morado
        burger.setOnClickListener(v -> openDrawer());
        topBar.addView(burger);
        title = barTitle("Álbumes");
        topBar.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(cameraBtn());
        if (mode == M_ALBUMS || mode == M_VIDEOS || mode == M_FAVORITES) {
            ImageButton trashMain = barIcon(R.drawable.ic_trash, "Borrar", Color.BLACK); // v47 negro principal
            trashMain.setOnClickListener(v -> {
                if (mode == M_ALBUMS) enterAlbumSelection("BORRAR");
                else enterMediaSelection("BORRAR", null);
            });
            topBar.addView(trashMain);
        }
        ImageButton more = barIcon(R.drawable.ic_more, "Más opciones", 0xFF00E676); // v43 verde
        more.setOnClickListener(this::showOverflow);
        topBar.addView(more);
    }

    private TextView barTitle(String t) {
        TextView tv = new OutlineTextView(this);
        tv.setText(t);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(32);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(dp(10), 0, dp(8), 0);
        return tv;
    }

    private ImageButton cameraBtn() {
        ImageButton cam = barIcon(R.drawable.ic_camera, "Cámara", 0xFFFF1744); // v43 roja
        cam.setOnClickListener(v -> {
            try { startActivity(new Intent(MediaStore.ACTION_IMAGE_CAPTURE)); }
            catch (Exception e) { Toast.makeText(this, "No hay cámara disponible", Toast.LENGTH_SHORT).show(); }
        });
        return cam;
    }

    /** Barra inferior: selección de álbumes o de fotos (CANCELAR / ACCIÓN). */
    private void refreshBottomBar() {
        if (bottomBar == null) return;
        // v9 defensivo: altura fija y anclaje al fondo siempre, pase lo que
        // pase con el resto del layout; el contenido se desplaza hacia
        // arriba con padding para que la barra nunca tape mosaicos.
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        blp.gravity = Gravity.BOTTOM;
        blp.bottomMargin = bottomInset;
        bottomBar.setLayoutParams(blp);
        LinearLayout bar = (LinearLayout) bottomBar;
        bar.removeAllViews();
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        if (mode == M_DESTINATION) {
            bar.setVisibility(View.GONE);
        } else if (mediaAction != null) {
            // Como la captura: fondo gris claro, botones pizarra en mayúsculas
            // alineados a la derecha.
            bar.setBackgroundColor(0xFFE8ECF1);
            bar.setPadding(dp(8), dp(8), dp(8), dp(8));
            View spacer = new View(this);
            bar.addView(spacer, weight());
            bar.addView(slateCapsBtn("CANCELAR", v -> exitMediaSelection()));
            if ("GENERICO".equals(mediaAction)) {
                // v13: Detalles del elemento seleccionado sin abrirlo:
                // el diálogo exacto de la captura LG (Ops.showDetails),
                // no el menú/detalles del álbum.
                bar.addView(slateCapsBtn("DETALLES", v -> {
                    List<Media.Item> sel = selectedMediaItems();
                    if (sel.size() == 1) Ops.showDetails(this, sel.get(0));
                    else Toast.makeText(this,
                            "Selecciona un solo elemento para ver sus Detalles",
                            Toast.LENGTH_SHORT).show();
                }));
                bar.addView(slateCapsBtn("MOVER", v -> runMediaAction("MOVER")));
                bar.addView(slateCapsBtn("COPIAR", v -> runMediaAction("COPIAR")));
                bar.addView(slateCapsBtn("COMPARTIR", v -> runMediaAction("COMPARTIR")));
                bar.addView(slateCapsBtn("BORRAR", v -> runMediaAction("BORRAR")));
            } else {
                final String act = mediaAction;
                bar.addView(slateCapsBtn(act, v -> runMediaAction(act)));
            }
            bar.setVisibility(View.VISIBLE);
        } else if (selectMode && mode == M_ALBUMS) {
            // v12: misma interfaz que la selección de fotos (copiar/mover):
            // fondo gris claro, CANCELAR / ACCIÓN pizarra a la derecha.
            bar.setBackgroundColor(0xFFE8ECF1);
            bar.setPadding(dp(8), dp(8), dp(8), dp(8));
            View spacer2 = new View(this);
            bar.addView(spacer2, weight());
            bar.addView(slateCapsBtn("CANCELAR", v -> exitAlbumSelection()));
            String act = albumAction == null ? "BORRAR"
                    : "PREFERIDO".equals(albumAction) ? "GUARDAR" : albumAction;
            bar.addView(slateCapsBtn(act, v -> runAlbumAction()));
            bar.setVisibility(View.VISIBLE);
        } else {
            bar.setVisibility(View.GONE);
        }
        if (content != null) {
            int pad = bar.getVisibility() == View.VISIBLE ? dp(64) : 0;
            content.setPadding(0, 0, 0, pad);
        }
    }

    private Button slateCapsBtn(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(true);
        b.setTextColor(SLATE);
        b.setTextSize(16); // v28: se mantiene para que quepan los 6 botones de selección
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setMinWidth(0); b.setMinimumWidth(0); // v13: que quepan DETALLES+MOVER+COPIAR+COMPARTIR+BORRAR
        b.setPadding(dp(6), dp(8), dp(6), dp(8));
        b.setTypeface(Fonts.bold(this));
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setOnClickListener(l);
        return b;
    }

    // ---------- Modo selección de fotos/videos ----------
    /**
     * Refresca SOLO barras y marcas de selección sobre la cuadrícula que ya
     * está en pantalla. En la v6 cada entrada/toque de selección llamaba a
     * showMode(), que destruía la cuadrícula entera y creaba mosaicos nuevos:
     * cada mosaico nuevo volvía a pedir su miniatura y la cola de cargas
     * (con tareas viejas de vistas ya descartadas por delante) dejaba la
     * pantalla en blanco. Actualizando en sitio, las miniaturas ya cargadas
     * se quedan visibles, como en la captura LG.
     */
    private void refreshSelectionUi() {
        rebuildTopBar();
        refreshBottomBar();
        if (title != null && mediaAction == null) {
            if (mode == M_ALBUM) title.setText(albumName);
            else if (mode == M_ALBUMS) title.setText("PREFERIDO".equals(albumAction) ? "Álbumes preferidos" : unhideMode ? "Álbumes ocultos" : selectMode ? "Seleccionar álbumes" : "Álbumes");
            else if (mode == M_VIDEOS) title.setText("Videos");
            else if (mode == M_FAVORITES) title.setText("Favoritos");
        }
        // v8: actualizar SOLO velo/✓ de los mosaicos visibles, sin
        // notifyDataSetChanged(): re-enlazar la cuadrícula de fotos
        // volvía a pedir miniaturas y la dejaba en blanco. Las
        // miniaturas ya visibles no se tocan.
        lockedCache = locked(this);
        if (content != null) { content.clearAnimation(); content.setAlpha(1f); }
        updateVisibleSelection();
        // v9 defensivo: si hay datos pero la cuadrícula quedó sin hijos
        // tras el layout (pantalla en blanco reportada), forzar re-enlace.
        if (currentGrid != null && currentAdapter != null
                && currentAdapter.getCount() > 0) {
            final PinchGridView g = currentGrid;
            final BaseAdapter ad = currentAdapter;
            g.post(() -> {
                if (g == currentGrid && g.getChildCount() == 0
                        && ad.getCount() > 0) {
                    ad.notifyDataSetChanged();
                    g.requestLayout();
                    g.invalidate();
                }
            });
        }
    }

    /** Marca/desmarca en sitio los mosaicos visibles (álbumes o fotos). */
    private void updateVisibleSelection() {
        if (currentGrid == null || currentAdapter == null) return;
        int first = currentGrid.getFirstVisiblePosition();
        for (int i = 0; i < currentGrid.getChildCount(); i++) {
            View child = currentGrid.getChildAt(i);
            int pos = first + i;
            if (pos < 0 || pos >= currentAdapter.getCount()) continue;
            child.clearAnimation();
            child.setAlpha(1f); child.setScaleX(1f); child.setScaleY(1f);
            Object tag = child.getTag();
            Object item = currentAdapter.getItem(pos);
            if (tag instanceof PhotoHolder && item instanceof Media.Item)
                applyPhotoSelection((PhotoHolder) tag, (Media.Item) item);
            else if (tag instanceof AlbumHolder && item instanceof Media.Album)
                applyAlbumSelection((AlbumHolder) tag, (Media.Album) item);
        }
    }

    private void applyPhotoSelection(PhotoHolder h, Media.Item it) {
        boolean sel = mediaAction != null && selectedItems.contains(it.uri.toString());
        h.overlay.setVisibility(sel ? View.VISIBLE : View.GONE);
        h.check.setVisibility(sel ? View.VISIBLE : View.GONE);
        h.lock.setVisibility(lockedCache.contains(it.uri.toString())
                ? View.VISIBLE : View.GONE);
    }

    private void applyAlbumSelection(AlbumHolder h, Media.Album a) {
        boolean sel = selectMode && selectedAlbums.contains(a.id);
        h.overlay.setVisibility(sel ? View.VISIBLE : View.GONE);
        h.check.setVisibility(sel ? View.VISIBLE : View.GONE);
        h.corner.setVisibility(View.GONE); // v12: sin ☐ de esquina, como fotos
    }

    private void enterMediaSelection(String action, Media.Item preselect) {
        mediaAction = action;
        selectedItems.clear();
        if (preselect != null) selectedItems.add(preselect.uri.toString());
        refreshSelectionUi();
    }

    private void exitMediaSelection() {
        mediaAction = null;
        selectedItems.clear();
        refreshSelectionUi();
    }

    /** Entra a selección de álbumes (BORRAR/OCULTAR/MOSTRAR/PREFERIDO) con
     *  la misma interfaz que la selección de fotos: velo azul 60% + ✓
     *  (v12). PREFERIDO (v25) es selección única sobre TODOS los álbumes
     *  (también los ocultos), con los preferidos actuales ya marcados. */
    private void enterAlbumSelection(String action) {
        albumAction = action;
        selectMode = true;
        selectedAlbums.clear();
        if ("PREFERIDO".equals(action)) {
            // v26: sin límite; los preferidos actuales ya vienen marcados
            // en su orden guardado.
            selectedAlbums.addAll(preferredAlbums());
            unhideMode = false;
            mode = M_ALBUMS;
            showMode(); // reconstruir: en esta selección se ven todos
            Toast.makeText(this,
                    "Toca los álbumes preferidos que quieras y da GUARDAR",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (mode == M_ALBUMS && currentGrid != null && !unhideMode) refreshSelectionUi();
        else { mode = M_ALBUMS; showMode(); }
        String verb = "BORRAR".equals(action) ? "borrar"
                : "OCULTAR".equals(action) ? "ocultar" : "mostrar";
        Toast.makeText(this, "Toca los álbumes que quieras " + verb,
                Toast.LENGTH_SHORT).show();
    }

    private void exitAlbumSelection() {
        boolean wasPreferred = "PREFERIDO".equals(albumAction);
        selectMode = false;
        albumAction = null;
        selectedAlbums.clear();
        // Al salir de PREFERIDO hay que reconstruir: esa cuadrícula
        // incluía también los álbumes ocultos.
        if (unhideMode || wasPreferred) { unhideMode = false; showMode(); }
        else refreshSelectionUi();
    }

    private void toggleSelectAllAlbums() {
        List<Media.Album> albums = visibleAlbums();
        if (selectedAlbums.size() >= albums.size()) selectedAlbums.clear();
        else for (Media.Album a : albums) selectedAlbums.add(a.id);
        refreshSelectionUi();
    }

    private void runAlbumAction() {
        if ("PREFERIDO".equals(albumAction)) {
            // v26: ilimitados, en orden de selección. Sin selección =
            // sin preferidos. Los elegidos que estaban ocultos dejan de
            // estarlo para verse primeros con su ★.
            java.util.List<String> chosen = new ArrayList<>(selectedAlbums);
            if (!chosen.isEmpty()) {
                Set<String> hidden = hiddenAlbums();
                if (hidden.removeAll(chosen))
                    prefs(this).edit().putStringSet("hiddenAlbums", hidden).apply();
            }
            savePreferredAlbums(chosen);
            selectMode = false; albumAction = null; selectedAlbums.clear();
            unhideMode = false;
            showMode();
            Toast.makeText(this, chosen.isEmpty() ? "Sin álbumes preferidos"
                    : chosen.size() + " álbum(es) preferido(s)",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (selectedAlbums.isEmpty()) {
            Toast.makeText(this, "Selecciona al menos un álbum", Toast.LENGTH_SHORT).show();
            return;
        }
        if ("BORRAR".equals(albumAction)) { confirmDeleteSelected(); return; }
        Set<String> hidden = hiddenAlbums();
        if ("OCULTAR".equals(albumAction)) {
            animateAlbumTilesOut(() -> {
                hidden.addAll(selectedAlbums);
                prefs(this).edit().putStringSet("hiddenAlbums", hidden).apply();
                Toast.makeText(this, selectedAlbums.size() + " álbum(es) oculto(s). "
                        + "Puedes mostrarlos desde el menú ⋮", Toast.LENGTH_LONG).show();
                selectMode = false; albumAction = null; selectedAlbums.clear();
                showMode();
            });
        } else if ("MOSTRAR".equals(albumAction)) {
            hidden.removeAll(selectedAlbums);
            prefs(this).edit().putStringSet("hiddenAlbums", hidden).apply();
            Toast.makeText(this, selectedAlbums.size() + " álbum(es) visible(s) de nuevo",
                    Toast.LENGTH_SHORT).show();
            selectMode = false; albumAction = null; selectedAlbums.clear();
            unhideMode = false;
            showMode();
        }
    }

    /** Transición al eliminar/ocultar: los mosaicos seleccionados se
     *  encogen y desvanecen (~300 ms) antes de ejecutar la acción (v12). */
    private void animateAlbumTilesOut(Runnable after) {
        animateSelectedTilesOut(true, after);
    }

    private void animateSelectedTilesOut(boolean albums, Runnable after) {
        if (currentGrid == null) { after.run(); return; }
        int first = currentGrid.getFirstVisiblePosition();
        boolean any = false;
        for (int i = 0; i < currentGrid.getChildCount(); i++) {
            View child = currentGrid.getChildAt(i);
            int pos = first + i;
            if (currentAdapter == null || pos < 0 || pos >= currentAdapter.getCount()) continue;
            Object item = currentAdapter.getItem(pos);
            boolean sel = albums
                    ? item instanceof Media.Album
                            && selectedAlbums.contains(((Media.Album) item).id)
                    : item instanceof Media.Item
                            && selectedItems.contains(((Media.Item) item).uri.toString());
            if (!sel) continue;
            any = true;
            child.setPivotX(child.getWidth() / 2f);
            child.setPivotY(child.getHeight() / 2f);
            child.animate().scaleX(0.6f).scaleY(0.6f).alpha(0f)
                    .setDuration(300)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .start();
        }
        if (any) currentGrid.postDelayed(after, 320);
        else after.run();
    }

    private void toggleSelectAll() {
        if (selectedItems.size() >= currentGridItems.size()) selectedItems.clear();
        else for (Media.Item it : currentGridItems) selectedItems.add(it.uri.toString());
        refreshSelectionUi();
    }

    private List<Media.Item> selectedMediaItems() {
        List<Media.Item> out = new ArrayList<>();
        for (Media.Item it : currentGridItems)
            if (selectedItems.contains(it.uri.toString())) out.add(it);
        // Preseleccionado desde el visor podría no estar en la cuadrícula
        // si está bloqueado/oculto: buscarlo en todo el catálogo.
        if (out.size() < selectedItems.size()) {
            for (Media.Item it : all)
                if (selectedItems.contains(it.uri.toString()) && !out.contains(it)) out.add(it);
        }
        return out;
    }

    private void runMediaAction(String action) {
        List<Media.Item> items = selectedMediaItems();
        if (items.isEmpty()) {
            Toast.makeText(this, "Selecciona al menos un elemento", Toast.LENGTH_SHORT).show();
            return;
        }
        switch (action) {
            case "COMPARTIR":
                shareItems(items, "Compartir");
                exitMediaSelection();
                break;
            case "BORRAR":
                confirmDeletePermanent(items, "¿Eliminar " + items.size()
                        + " elemento(s) permanentemente? No se podrán recuperar.");
                break;
            case "MOVER":
            case "COPIAR":
                // v10 (captura LG): pantalla completa de álbumes
                // "Seleccione el destino", no un diálogo de lista.
                destAction = action;
                destItems = items;
                destReturnMode = mode;
                mode = M_DESTINATION;
                pendingAnim = 1;
                showMode();
                break;
        }
    }

    /** Tocar un álbum en "Seleccione el destino" (o crear uno nuevo):
     *  ejecuta el Mover/Copiar pendiente y regresa con confirmación. */
    private void performDestination(String name, String path) {
        List<Media.Item> items = destItems;
        String action = destAction;
        if (items == null || items.isEmpty() || action == null) {
            destItems = null; destAction = null;
            mode = M_ALBUMS; showMode(); return;
        }
        // v18: primero el requisito de permiso; el destino pendiente se
        // conserva si el usuario cancela el diálogo de acceso limitado.
        withMediaPermission("MOVER".equals(action) ? "mover" : "copiar", () -> {
            destItems = null; destAction = null;
            // Círculo girando INMEDIATO, antes de tocar MediaStore, y
            // se queda hasta que la acción completa o falla.
            Ops.showProgress(this,
                    "MOVER".equals(action) ? "Moviendo" : "Copiando", items.size());
            Ops.Done done = (ok, fail, error) -> {
                Ops.hideProgress();
                Ops.toastResult(this,
                        ("MOVER".equals(action) ? "Movidos a " : "Copiados a ") + name,
                        ok, fail, error);
                mediaAction = null; selectedItems.clear();
                mode = M_ALBUMS;
                load();
            };
            if ("MOVER".equals(action)) Ops.moveItems(this, items, path, done);
            else Ops.copyItems(this, items, path, done);
        });
    }

    private static String albumPath(Media.Album a) {
        String path = a.cover != null && a.cover.relativePath != null
                ? a.cover.relativePath : "Pictures/" + a.name + "/";
        return path.endsWith("/") ? path : path + "/";
    }

    private Button whiteBtn(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.TRANSPARENT);
        return b;
    }
    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    // ---------- Datos ----------
    private void load() {
        Media.onScanDone = () -> runOnUiThread(this::load); // v49
        new Thread(() -> {
            List<Media.Item> items = Media.loadAll(this);
            runOnUiThread(() -> { all = items; showMode(); });
        }).start();
    }

    /** Items visibles: respeta bloqueados y clasificación recientes/antiguos. */
    private List<Media.Item> visibleItems() {
        Set<String> lock = locked(this);
        boolean show = showLocked();
        List<Media.Item> out = new ArrayList<>();
        for (Media.Item it : all) {
            if (!show && lock.contains(it.uri.toString())) continue;
            out.add(it);
        }
        Collections.sort(out, (a, b) -> sortAsc()
                ? Long.compare(a.dateTaken, b.dateTaken)
                : Long.compare(b.dateTaken, a.dateTaken));
        return out;
    }

    private List<Media.Album> visibleAlbums() {
        List<Media.Album> albums = Media.albumsOf(visibleItems());
        // v17 (ajuste post-v12, solo de presentación): Pictures/X y
        // Movies/X se muestran como UN álbum en la cuadrícula y en
        // "Seleccione el destino", porque un video copiado/movido a un
        // álbum de fotos vive en Movies/X. La identidad del álbum sigue
        // siendo el bucketId de la v12 (el del primer gemelo).
        List<Media.Album> merged = new ArrayList<>();
        java.util.Map<String, Media.Album> byTwin = new java.util.HashMap<>();
        for (Media.Album a : albums) {
            String twin = a.cover != null ? Media.twinKey(a.cover) : null;
            Media.Album prev = twin != null ? byTwin.get(twin) : null;
            if (prev == null) {
                merged.add(a);
                if (twin != null) byTwin.put(twin, a);
            } else {
                prev.items.addAll(a.items);
                prev.count += a.count;
                prev.totalSize += a.totalSize;
                if (a.latest > prev.latest) prev.latest = a.latest;
                if (prev.oldest == 0 || (a.oldest != 0 && a.oldest < prev.oldest))
                    prev.oldest = a.oldest;
                Collections.sort(prev.items, (x, y) -> sortAsc()
                        ? Long.compare(x.dateTaken, y.dateTaken)
                        : Long.compare(y.dateTaken, x.dateTaken));
                if (!prev.items.isEmpty()) prev.cover = prev.items.get(0);
            }
        }
        albums = merged;
        // v12: álbumes ocultos fuera de la cuadrícula (salvo en modo
        // "Mostrar álbumes ocultos", donde solo se ven esos).
        // v25: al establecer el preferido se muestran TODOS los álbumes.
        Set<String> hidden = hiddenAlbums();
        if ((!hidden.isEmpty() || unhideMode)
                && !"PREFERIDO".equals(albumAction)) {
            albums.removeIf(a -> unhideMode != hidden.contains(a.id));
        }
        // v27: orden elegido en Ajustes. Por nombre usa Collator en
        // español (acentos/ñ bien) y desempata por fecha reciente.
        final String sortMode = albumSort();
        final java.text.Collator coll =
                java.text.Collator.getInstance(new java.util.Locale("es", "MX"));
        coll.setStrength(java.text.Collator.SECONDARY);
        Collections.sort(albums, (a, b) -> {
            if ("nameAZ".equals(sortMode) || "nameZA".equals(sortMode)) {
                int c = coll.compare(a.name == null ? "" : a.name,
                        b.name == null ? "" : b.name);
                if (c == 0) c = Long.compare(b.latest, a.latest);
                return "nameZA".equals(sortMode) ? -c : c;
            }
            return "old".equals(sortMode)
                    ? Long.compare(a.latest, b.latest)
                    : Long.compare(b.latest, a.latest);
        });
        // v26: preferidos primero, en el orden en que se eligieron;
        // el resto conserva el orden por fecha de arriba.
        java.util.List<String> prefsList = preferredAlbums();
        if (!prefsList.isEmpty()) {
            java.util.List<Media.Album> front = new ArrayList<>();
            for (String id : prefsList)
                for (Media.Album a : albums)
                    if (id.equals(a.id) && !front.contains(a)) front.add(a);
            albums.removeAll(front);
            albums.addAll(0, front);
        }
        return albums;
    }

    private List<Media.Item> itemsOfAlbum(String id) {
        // v12: por bucketId. v17: además el gemelo Pictures/X <-> Movies/X
        // para que los videos movidos/copiados se vean en el álbum.
        List<Media.Item> vis = visibleItems();
        Set<String> twins = new HashSet<>();
        for (Media.Item it : vis) {
            if (id.equals(it.bucketId)) {
                String t = Media.twinKey(it);
                if (t != null) twins.add(t);
            }
        }
        List<Media.Item> out = new ArrayList<>();
        for (Media.Item it : vis) {
            if (id.equals(it.bucketId)) { out.add(it); continue; }
            String t = Media.twinKey(it);
            if (t != null && twins.contains(t)) out.add(it);
        }
        return out;
    }

    // ---------- Navegación / pantallas ----------
    private void showMode() {
        if (content == null) return;
        rebuildTopBar();
        refreshBottomBar();
        content.removeAllViews();
        content.setBackgroundColor(mode == M_SETTINGS ? 0xFFD9A400 : mode == M_HELP ? 0xFF8B0000 : Color.WHITE); // v43 ayuda rojo oscuro
        switch (mode) {
            case M_ALBUMS: title.setText("PREFERIDO".equals(albumAction) ? "Álbumes preferidos" : unhideMode ? "Álbumes ocultos" : selectMode ? "Seleccionar álbumes" : "Álbumes"); showAlbums(); break;
            case M_VIDEOS: title.setText("Videos"); showGrid(filter(it -> it.video), "No hay videos."); break;
            case M_FAVORITES: {
                title.setText("Favoritos");
                Set<String> favs = favorites(this);
                showGrid(filter(it -> favs.contains(canonicalFav(it.uri.toString()))),
                        "Aún no tienes favoritos.\nMarca una foto con ★ en el visor.");
                break;
            }
            case M_ALBUM: {
                title.setText(albumName);
                showGrid(itemsOfAlbum(albumId), "Este álbum está vacío.");
                break;
            }
            case M_DESTINATION: title.setText("Seleccione el destino"); showAlbums(); break;
            case M_SETTINGS: title.setText("Ajustes"); showSettings(); break;
            case M_HELP: title.setText("Ayuda"); showHelp(); break;
        }
        Fonts.apply(content); Fonts.apply(topBar); Fonts.apply(bottomBar);
        if (mode == M_HELP) Fonts.applyColor(content, Color.WHITE); // v43 legible sobre rojo oscuro
        if (pendingAnim != 0) {
            int anim = pendingAnim > 0 ? R.anim.ppt_push_in : R.anim.ppt_pop_in;
            pendingAnim = 0;
            content.startAnimation(AnimationUtils.loadAnimation(this, anim));
        }
    }

    /** Cambia de pantalla con transición estilo PowerPoint (push / pop). */
    private void navigateTo(int target, boolean forward) {
        mode = target;
        pendingAnim = forward ? 1 : -1;
        showMode();
    }

    private interface Pred { boolean test(Media.Item it); }
    private List<Media.Item> filter(Pred p) {
        List<Media.Item> out = new ArrayList<>();
        for (Media.Item it : visibleItems()) if (p.test(it)) out.add(it);
        return out;
    }

    private void showEmpty(String msg, Runnable onTap) {
        currentGrid = null; currentAdapter = null;
        content.removeAllViews();
        TextView tv = new OutlineTextView(this);
        tv.setText(msg);
        tv.setTextColor(0xFF666666);
        tv.setTextSize(25);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(28), dp(28), dp(28), dp(28));
        if (onTap != null) tv.setOnClickListener(v -> onTap.run());
        content.addView(tv, match());
    }

    // ---------- Inicio: cuadrícula uniforme de álbumes (todos iguales) ----------
    private void showAlbums() {
        nearEndAction = null;
        lockedCache = locked(this);
        List<Media.Album> albums = visibleAlbums();
        currentAlbumsCount = albums.size();
        if (albums.isEmpty()) {
            showEmpty(unhideMode ? "No hay álbumes ocultos."
                    : "No se encontraron fotos ni videos.", null);
            return;
        }
        PinchGridView grid = new PinchGridView(this);
        grid.setNumColumns(albumColumns());
        grid.setHorizontalSpacing(dp(2));
        grid.setVerticalSpacing(dp(2));
        grid.setBackgroundColor(Color.WHITE);
        currentAdapter = new AlbumAdapter(albums);
        grid.setAdapter(currentAdapter);
        currentGrid = grid;
        // v17 = v12: toque del mosaico + respaldo OnItemClick de la
        // cuadrícula, ambos directos a albumTap, sin anti-doble-toque.
        // v21: posición 0 = relleno; el álbum real es pos-1.
        grid.setOnItemClickListener((p, v, pos, id) -> {
            if (pos > 0) albumTap(albums.get(pos - 1));
        });
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos > 0 && !selectMode && mode != M_DESTINATION)
                albumDialog(albums.get(pos - 1));
            return true;
        });
        attachPinch(grid, true);
        content.addView(grid, match());
        // v10: calentar la caché mientras se ven los álbumes: portada y
        // primeras 12 fotos de cada álbum, para que al entrar la primera
        // foto ya esté cargada y no aparezca el mosaico gris.
        if (mode == M_ALBUMS || mode == M_DESTINATION) {
            // v12: precargar SOLO portadas (caché fijada). Antes 12 fotos
            // por álbum inundaban la cola y al bajar/subir las portadas
            // visibles esperaban detrás de cientos de precargas.
            for (Media.Album a : albums) Media.preloadCover(this, a.cover, (screenW() / albumColumns()) * 2); // v38: doble de la celda
        }
        attachFastScroller(grid, albums.size() + 1,
                pos -> albums.get(Math.max(0,
                        Math.min(pos - 1, albums.size() - 1))).name);
    }

    private class AlbumAdapter extends BaseAdapter {
        private final List<Media.Album> albums;
        AlbumAdapter(List<Media.Album> albums) { this.albums = albums; }
        // v21: +1 por el recuadro de relleno en la posición 0.
        public int getCount() { return albums.size() + 1; }
        public Object getItem(int p) { return p == 0 ? null : albums.get(p - 1); }
        public long getItemId(int p) { return p; }
        public View getView(int pos, View convert, ViewGroup parent) {
            int cell = screenW() / albumColumns();
            if (pos == 0) {
                FrameLayout ph = isPlaceholder(convert)
                        ? (FrameLayout) convert : buildPlaceholderTile();
                ph.setLayoutParams(new GridView.LayoutParams(cell, cell));
                return ph;
            }
            FrameLayout tile;
            if (convert instanceof FrameLayout && convert.getTag() instanceof AlbumHolder) {
                tile = (FrameLayout) convert; // reciclar: la miniatura ya cargada no se pierde
            } else {
                tile = buildAlbumTile();
            }
            bindAlbumTile(tile, albums.get(pos - 1), cell);
            tile.setLayoutParams(new GridView.LayoutParams(cell, cell));
            return tile;
        }
    }

    private static class AlbumHolder {
        ImageView iv; TextView label, play, star, lock, corner, check;
        View overlay;
    }

    /**
     * Pellizcar para cambiar columnas (2 a 6), como la Galería LG original:
     * juntar los dedos encoge los mosaicos en vivo y caben más columnas;
     * abrirlos los agranda. El gesto lo intercepta PinchGridView en
     * dispatchTouchEvent (en la v4 el OnTouchListener nunca recibía los
     * eventos de dos dedos porque los mosaicos clicables los consumían).
     */
    private void attachPinch(PinchGridView grid, boolean albumsGrid) {
        grid.setPinchListener(new PinchGridView.PinchListener() {
            @Override public int getColumns() {
                return albumsGrid ? albumColumns() : mediaColumns();
            }
            @Override public void onPinchColumns(int cols) {
                // En vivo: guardar y reacomodar siguiendo a los dedos.
                prefs(MainActivity.this).edit()
                        .putInt(albumsGrid ? "albumColumns" : "mediaColumns", cols)
                        .apply();
                grid.setNumColumns(cols);
                if (grid.getAdapter() instanceof BaseAdapter) {
                    ((BaseAdapter) grid.getAdapter()).notifyDataSetChanged();
                }
                animatePinchReflow(grid);
            }
            @Override public void onPinchEnd(int cols) {
                Toast.makeText(MainActivity.this, cols + " columnas",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** Transición al pellizcar: los mosaicos escalan/desvanecen a su nuevo
     *  tamaño (~250 ms) en vez de saltar de golpe. */
    private void animatePinchReflow(PinchGridView grid) {
        grid.post(() -> {
            for (int i = 0; i < grid.getChildCount(); i++) {
                View child = grid.getChildAt(i);
                child.setPivotX(child.getWidth() / 2f);
                child.setPivotY(child.getHeight() / 2f);
                child.setScaleX(0.88f);
                child.setScaleY(0.88f);
                child.setAlpha(0.55f);
                child.animate().scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(250)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
            }
        });
    }


    // v21 (pedido de Tadeo): recuadro de relleno sacrificado en la
    // posición 0 de álbumes, fotos/videos y "Seleccione el destino".
    // El primer mosaico real nunca respondía al toque; con el relleno
    // delante, el primer álbum/foto real queda en la posición 1.
    // El relleno no se puede tocar ni seleccionar y no cuenta en
    // conteos ni en "Selec. todo" (esos usan las listas reales).
    private FrameLayout buildPlaceholderTile() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(SLATE);
        // v22: imagen de Tadeo llenando el recuadro de relleno,
        // igual afuera en Álbumes que adentro de un álbum.
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.placeholder_galeria);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setClickable(false);
        iv.setFocusable(false);
        f.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        f.setClickable(false);
        f.setLongClickable(false);
        f.setFocusable(false);
        f.setFocusableInTouchMode(false);
        f.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        f.setTag("placeholder");
        return f;
    }

    private boolean isPlaceholder(View v) {
        return v != null && "placeholder".equals(v.getTag());
    }

    private FrameLayout buildAlbumTile() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Color.WHITE);
        AlbumHolder h = new AlbumHolder();
        h.iv = new ImageView(this);
        h.iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(h.iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View grad = new View(this);
        // v32: degradado más fuerte para que el azul rey sin contorno
        // se lea sobre portadas oscuras y claras.
        grad.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xCC000000}));
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(96));
        glp.gravity = Gravity.BOTTOM;
        f.addView(grad, glp);

        // v32: nombre y conteo del álbum en azul rey (antes blanco con
        // contorno blanco: se veía muy blanco). v34: mini contorno
        // AMARILLO BRILLOSO muy delgado (~0.025x), pedido de Tadeo.
        OutlineTextView albumLabel = new OutlineTextView(this);
        albumLabel.setOutline(OutlineTextView.BRIGHT_YELLOW, 0.025f);
        albumLabel.setTextColor(OutlineTextView.ROYAL_BLUE);
        h.label = albumLabel;
        h.label.setMaxLines(2);
        h.label.setEllipsize(TextUtils.TruncateAt.END);
        h.label.setPadding(dp(10), 0, dp(8), dp(8));
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.gravity = Gravity.BOTTOM | Gravity.START;
        f.addView(h.label, llp);

        h.play = new OutlineTextView(this);
        h.play.setText("▶");
        h.play.setTextColor(Color.WHITE);
        h.play.setTextSize(27);
        h.play.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0x33000000);
        circle.setStroke(dp(2), Color.WHITE);
        h.play.setBackground(circle);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(44), dp(44));
        plp.gravity = Gravity.CENTER;
        f.addView(h.play, plp);

        h.star = badge("★", 0xFFFFD54F);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.gravity = Gravity.TOP | Gravity.END;
        slp.setMargins(0, dp(6), dp(8), 0);
        f.addView(h.star, slp);

        h.lock = badge("🔒", Color.WHITE);
        FrameLayout.LayoutParams klp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.gravity = Gravity.TOP | Gravity.START;
        klp.setMargins(dp(8), dp(6), 0, 0);
        f.addView(h.lock, klp);

        // Selección v7: velo azul transparente 60% + ✓ blanco grande.
        h.overlay = new View(this);
        h.overlay.setBackgroundColor(SELECT_BLUE);
        f.addView(h.overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        h.check = bigCheck();
        FrameLayout.LayoutParams chlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chlp.gravity = Gravity.CENTER;
        f.addView(h.check, chlp);

        h.corner = new OutlineTextView(this);
        h.corner.setText("☐");
        h.corner.setTextSize(32);
        h.corner.setTextColor(Color.WHITE);
        h.corner.setPadding(dp(4), 0, dp(4), 0);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.TOP | Gravity.END;
        clp.setMargins(0, dp(6), dp(6), 0);
        f.addView(h.corner, clp);

        f.setTag(h);
        return f;
    }

    private TextView bigCheck() {
        TextView check = new OutlineTextView(this);
        check.setText("✓");
        check.setTextColor(Color.WHITE);
        check.setTextSize(51);
        check.setTypeface(Fonts.bold(this));
        check.setGravity(Gravity.CENTER);
        return check;
    }

    private void bindAlbumTile(FrameLayout f, Media.Album a, int cell) {
        AlbumHolder h = (AlbumHolder) f.getTag();
        f.setAlpha(1f); f.setScaleX(1f); f.setScaleY(1f);
        if (a.cover != null) Media.thumbCover(h.iv, a.cover.uri, a.cover.video, cell * 2); // v38
        else h.iv.setImageBitmap(null);
        h.label.setText(a.count + "\n" + a.name);
        h.label.setTextSize(albumColumns() >= 5 ? 18 : 25); // v31: letra un poco más grande
        h.play.setVisibility(a.cover != null && a.cover.video ? View.VISIBLE : View.GONE);
        h.star.setVisibility(isPreferred(a.id) ? View.VISIBLE : View.GONE);
        boolean hasLocked = false;
        if (showLocked()) {
            Set<String> lock = locked(this);
            for (Media.Item it : a.items) if (lock.contains(it.uri.toString())) { hasLocked = true; break; }
        }
        h.lock.setVisibility(hasLocked ? View.VISIBLE : View.GONE);
        boolean sel = selectMode && selectedAlbums.contains(a.id);
        h.overlay.setVisibility(sel ? View.VISIBLE : View.GONE);
        h.check.setVisibility(sel ? View.VISIBLE : View.GONE);
        h.corner.setVisibility(View.GONE); // v12: sin ☐ de esquina, como fotos
        // v17 = v12: el mosaico atiende el toque directamente.
        // v18 (primer mosaico que nunca abría): ningún hijo puede
        // quedarse con el toque ni con el foco. El primer mosaico es
        // el que GridView marca seleccionado/enfocado al aparecer, y
        // un hijo enfocable/clicable ahí se comía el toque; en los
        // demás mosaicos no pasaba. Hijos no clicables, sin foco, y
        // el mosaico bloquea el foco de sus descendientes.
        for (int i = 0; i < f.getChildCount(); i++) {
            View child = f.getChildAt(i);
            child.setClickable(false);
            child.setLongClickable(false);
            child.setFocusable(false);
            child.setFocusableInTouchMode(false);
        }
        f.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        f.setClickable(true);
        f.setLongClickable(true);
        f.setFocusable(false);
        f.setFocusableInTouchMode(false);
        f.setOnClickListener(v -> albumTap(a));
        f.setOnLongClickListener(v -> {
            if (!selectMode && mode != M_DESTINATION) albumDialog(a);
            return true;
        });
    }

    private void albumTap(Media.Album a) {
        // v17: cuerpo exacto de la v12.
        if (mode == M_DESTINATION) {
            performDestination(a.name, albumPath(a));
        } else if (selectMode) {
            // v26: preferidos también es selección múltiple (sin límite).
            if (selectedAlbums.contains(a.id)) selectedAlbums.remove(a.id);
            else selectedAlbums.add(a.id);
            refreshSelectionUi();
        } else {
            Media.preload(this, a.items, (screenW() / mediaColumns()) * 2, 18, 1); // v38
            albumId = a.id; albumName = a.name;
            navigateTo(M_ALBUM, true);
        }
    }

    private TextView badge(String t, int color) {
        TextView tv = new OutlineTextView(this);
        tv.setText(t);
        tv.setTextColor(color);
        tv.setTextSize(26);
        return tv;
    }

    private void mediaTap(List<Media.Item> items, int pos) {
        // v17: como la v12 (toque de la cuadrícula, sin anti-doble-toque).
        Media.Item it = items.get(pos);
        if (mediaAction == null) {
            if (it.video) openVideo(this, items, pos); // v42 lista del album
            else openViewer(items, pos);
        } else {
            String k = it.uri.toString();
            if (selectedItems.contains(k)) selectedItems.remove(k);
            else selectedItems.add(k);
            refreshSelectionUi();
        }
    }

    // ---------- Cuadrícula de fotos/videos ----------
    private void showGrid(List<Media.Item> items, String emptyMsg) {
        lockedCache = locked(this);
        currentGridItems = items;
        // La barra de selección muestra el conteo: refrescarla con la lista.
        rebuildTopBar();
        refreshBottomBar();
        if (items.isEmpty()) { showEmpty(emptyMsg, null); return; }
        PinchGridView grid = new PinchGridView(this);
        grid.setNumColumns(mediaColumns());
        grid.setHorizontalSpacing(dp(2));
        grid.setVerticalSpacing(dp(2));
        grid.setBackgroundColor(Color.WHITE);
        // v12: carga progresiva. Álbumes enormes (Download) entraban lento
        // o con error al enlazar miles de mosaicos y pedir todas las
        // miniaturas de golpe; ahora la cuadrícula aparece de inmediato
        // con el primer bloque y se agregan más al acercarse al final.
        final List<Media.Item> shown = new ArrayList<>(
                items.subList(0, Math.min(240, items.size())));
        final PhotoAdapter adapter = new PhotoAdapter(shown, items);
        currentAdapter = adapter;
        grid.setAdapter(currentAdapter);
        currentGrid = grid;
        // v21: posición 0 = relleno; el elemento real es pos-1 y ese
        // índice real es el que usa el visor.
        grid.setOnItemClickListener((p, v, pos, id) -> {
            if (pos > 0) mediaTap(items, pos - 1);
        });
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            // v23 (fotos de Tadeo): presión larga = menú del elemento
            // (Compartir/Borrar/Bloquear/Renombrar/Detalles), como el LG
            // original. La selección múltiple sigue en la barra superior
            // (compartir/papelera) y en el menú ⋮ del álbum.
            if (pos > 0 && mediaAction == null)
                itemDialog(items.get(pos - 1));
            return true;
        });
        attachPinch(grid, false);
        content.addView(grid, match());
        Media.preload(this, items, (screenW() / mediaColumns()) * 2, 18, 1); // v38: doble de la celda
        nearEndAction = () -> {
            if (shown.size() < items.size()) {
                int from = shown.size();
                shown.addAll(items.subList(from,
                        Math.min(from + 240, items.size())));
                adapter.notifyDataSetChanged();
            }
        };
        attachFastScroller(grid, items.size() + 1, pos -> {
            Media.Item it = items.get(Math.max(0,
                    Math.min(pos - 1, items.size() - 1)));
            String fecha = new SimpleDateFormat("MMM yyyy", new Locale("es", "MX"))
                    .format(new Date(it.dateTaken));
            return fecha + "  ·  " + Math.max(1, pos) + "/" + items.size();
        });
    }

    /**
     * Botón de scroll rápido estilo LG (video del usuario): pastilla verde
     * azulado con ≡ en el borde derecho; aparece al deslizar la cuadrícula,
     * se desvanece tras ~1.5 s sin uso y al arrastrarla desplaza la lista
     * proporcionalmente con burbuja de posición. Solo la pastilla captura
     * el arrastre: no interfiere con pellizco, toques ni presión larga.
     */
    private void attachFastScroller(PinchGridView grid, int count, FastLabel labeler) {
        if (count <= 12) return; // listas cortas no lo necesitan
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0FB5A3);
        bg.setCornerRadii(new float[]{dp(24), dp(24), 0, 0, 0, 0, dp(24), dp(24)});
        fastThumb = new OutlineTextView(this);
        fastThumb.setText("≡");
        fastThumb.setTextColor(Color.WHITE);
        fastThumb.setTextSize(34);
        fastThumb.setTypeface(Fonts.bold(this));
        fastThumb.setGravity(Gravity.CENTER);
        fastThumb.setBackground(bg);
        fastThumb.setElevation(dp(6));
        fastThumb.setAlpha(0f);
        fastThumb.setVisibility(View.GONE);
        fastThumb.setClickable(false);
        fastThumb.setFocusable(false);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(dp(38), dp(76));
        tlp.gravity = Gravity.TOP | Gravity.END;
        content.addView(fastThumb, tlp);

        fastBubble = new OutlineTextView(this);
        fastBubble.setTextColor(Color.WHITE);
        fastBubble.setTextSize(25);
        fastBubble.setTypeface(Fonts.bold(this));
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(SLATE);
        bb.setCornerRadius(dp(20));
        fastBubble.setBackground(bb);
        fastBubble.setPadding(dp(16), dp(8), dp(16), dp(8));
        fastBubble.setElevation(dp(6));
        fastBubble.setAlpha(0f);
        fastBubble.setVisibility(View.GONE);
        fastBubble.setClickable(false);
        fastBubble.setFocusable(false);
        FrameLayout.LayoutParams bubLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bubLp.gravity = Gravity.TOP | Gravity.END;
        bubLp.rightMargin = dp(48);
        content.addView(fastBubble, bubLp);

        final TextView thumb = fastThumb, bubble = fastBubble;
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int state) {
                if (state != SCROLL_STATE_IDLE) showFast(thumb, bubble);
                else {
                    // v12: al parar el scroll, la pastilla deja de capturar
                    // toques de inmediato, el gesto de pellizco se resetea
                    // y los mosaicos visibles se re-enlazan (portadas en
                    // caché síncronas): bajar y volver a subir ya no deja
                    // la lista sin portadas ni sin respuesta al toque.
                    thumb.setClickable(false);
                    bubble.setVisibility(View.GONE);
                    scheduleHideFast(thumb);
                    grid.resetGestureState();
                    grid.post(() -> {
                        if (grid == currentGrid && currentAdapter != null)
                            currentAdapter.notifyDataSetChanged();
                    });
                }
            }
            @Override public void onScroll(AbsListView v, int first, int visible, int total) {
                if (nearEndAction != null && first + visible >= total - 30)
                    nearEndAction.run();
                if (fastDragging || total <= visible) return;
                float frac = (float) first / Math.max(1, total - visible);
                positionFast(grid, thumb, bubble, frac, labeler.label(first), false);
            }
        });
        // v17 = v12: la pastilla atiende su arrastre directamente.
        thumb.setOnTouchListener((v, e) -> {
            int[] loc = new int[2];
            grid.getLocationOnScreen(loc);
            float trackH = Math.max(1, grid.getHeight() - thumb.getHeight());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    fastDragging = true;
                    if (grid.getParent() != null)
                        grid.getParent().requestDisallowInterceptTouchEvent(true);
                    showFast(thumb, bubble);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    fastDragging = false;
                    scheduleHideFast(thumb);
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float frac = (e.getRawY() - loc[1] - thumb.getHeight() / 2f) / trackH;
                    frac = Math.max(0f, Math.min(1f, frac));
                    int pos = Math.round(frac * (count - 1));
                    grid.setSelection(pos);
                    positionFast(grid, thumb, bubble, frac, labeler.label(pos), true);
                    break;
                }
            }
            return true;
        });
    }

    private void showFast(TextView thumb, TextView bubble) {
        thumb.removeCallbacks(hideFast);
        thumb.animate().cancel();
        thumb.setVisibility(View.VISIBLE);
        thumb.setClickable(true);
        thumb.setAlpha(1f);
    }

    private void scheduleHideFast(TextView thumb) {
        thumb.removeCallbacks(hideFast);
        thumb.postDelayed(hideFast, 1500);
    }

    private void positionFast(PinchGridView grid, TextView thumb, TextView bubble,
                              float frac, String label, boolean showBubble) {
        int trackH = Math.max(0, grid.getHeight() - thumb.getHeight());
        int top = Math.round(frac * trackH);
        if (thumb.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) thumb.getLayoutParams();
            lp.topMargin = top;
            thumb.setLayoutParams(lp);
        }
        if (showBubble) {
            bubble.setText(label);
            bubble.setVisibility(View.VISIBLE);
            bubble.setAlpha(1f);
            if (bubble.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams lp =
                        (FrameLayout.LayoutParams) bubble.getLayoutParams();
                lp.topMargin = Math.max(0, top + thumb.getHeight() / 2 - dp(20));
                bubble.setLayoutParams(lp);
            }
        }
    }

    /** Menú ⋮ dentro de un álbum: Mover, Copiar, Compartir, Detalles… */
    private void showAlbumOverflow(View anchor) {
        boolean asc = sortAsc();
        String[] items = {"Mover", "Copiar", "Compartir", "Detalles",
                asc ? "Clasificar: más recientes" : "Clasificar: más antiguos",
                "Presentación"};
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setBackgroundColor(Color.WHITE);
        menu.setElevation(dp(8));
        for (int i = 0; i < items.length; i++) {
            TextView row = new OutlineTextView(this);
            row.setText(items[i]);
            row.setTextColor(0xFF111111);
            row.setTextSize(30);
            row.setPadding(dp(20), dp(16), dp(20), dp(16));
            final int idx = i;
            row.setOnClickListener(v -> {
                if (popup != null) popup.dismiss();
                albumOverflowAction(idx);
            });
            menu.addView(row);
            if (i < items.length - 1) {
                View div = new View(this);
                div.setBackgroundColor(Color.TRANSPARENT);
                menu.addView(div, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            }
        }
        Fonts.applyRed(menu); // v31: recuadro blanco, rojo
        popup = new PopupWindow(menu, (int) (screenW() * 0.72f),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setAnimationStyle(R.style.PopupAnim);
        popup.setOutsideTouchable(true);
        popup.showAsDropDown(anchor, -((int) (screenW() * 0.72f)) + dp(44), 0);
    }

    private void albumOverflowAction(int idx) {
        switch (idx) {
            case 0: enterMediaSelection("MOVER", null); break;
            case 1: enterMediaSelection("COPIAR", null); break;
            case 2: enterMediaSelection("COMPARTIR", null); break;
            case 3:
                for (Media.Album a : visibleAlbums())
                    if (a.id.equals(albumId)) { albumDetails(a); break; }
                break;
            case 4:
                setAlbumSort(sortAsc() ? "recent" : "old");
                Toast.makeText(this, sortAsc() ? "Más antiguos primero"
                        : "Más recientes primero", Toast.LENGTH_SHORT).show();
                showMode();
                break;
            case 5: {
                List<Media.Item> items = itemsOfAlbum(albumId);
                if (!items.isEmpty()) { Media.pendingSlideshow = true; openViewer(items, 0); }
                break;
            }
        }
    }

    private void openViewer(List<Media.Item> items, int pos) {
        Media.currentList = new ArrayList<>(items);
        Media.currentIndex = pos;
        startActivity(new Intent(this, ViewerActivity.class));
        // Transición estilo PowerPoint al abrir el visor.
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,
                    R.anim.ppt_push_in, R.anim.ppt_push_out);
        } else {
            overridePendingTransition(R.anim.ppt_push_in, R.anim.ppt_push_out);
        }
    }

    private static boolean videoFlipRunning;

    /** v39: al volver del reproductor, pantalla normal (sin giro residual). */
    static void resetVideoFlip(Activity act) {
        if (act.getWindow() != null) {
            View decor = act.getWindow().getDecorView();
            decor.animate().cancel();
            decor.setRotationY(0f);
            decor.setTranslationX(0f);
            decor.setScaleX(1f); decor.setScaleY(1f);
            decor.setAlpha(1f);
        }
        videoFlipRunning = false;
    }

    /**
     * Reproducir video con otra app: Android pregunta cuál usar / cuál dejar
     * por defecto. v40: transición HORIZONTAL (el giro 3D de v39 se veía
     * trabado): la pantalla actual se desliza a la izquierda saliendo por
     * la orilla (~220 ms) y entonces aparece el reproductor. Aplica desde
     * la cuadrícula y desde el visor (▶).
     */
    public static void openVideo(Activity act, Media.Item it) {
        java.util.List<Media.Item> one = new ArrayList<>(); one.add(it);
        openVideo(act, one, 0);
    }

    /** v42: pasa los videos del album + indice, siguiente automatico.
     *  v43: ventana max 200 alrededor del tocado: la lista completa de
     *  un album grande (URIs+titulos+ClipData) puede pasar el limite
     *  Binder (~1MB) y el Intent muere sin reproducir nada. Titulos
     *  recortados a 80. Si aun falla, respaldo con solo ese video. */
    public static void openVideo(Activity act, List<Media.Item> album, int pos) {
        if (videoFlipRunning) return;
        Media.Item it = album.get(pos);
        java.util.List<Media.Item> vids = new ArrayList<>();
        int cur = 0;
        for (Media.Item x : album) {
            if (!x.video) continue;
            if (x == it) cur = vids.size();
            vids.add(x);
        }
        if (vids.isEmpty()) { vids.add(it); cur = 0; }
        final int MAX = 200;
        int from = Math.max(0, Math.min(cur - MAX / 2, vids.size() - MAX));
        int to = Math.min(vids.size(), from + MAX);
        ArrayList<String> uris = new ArrayList<>(), titles = new ArrayList<>();
        android.content.ClipData clip = null;
        for (int k = from; k < to; k++) {
            Media.Item x = vids.get(k);
            uris.add(x.uri.toString());
            String n = x.name == null ? "Video" : x.name;
            int dot = n.lastIndexOf('.');
            if (dot > 0) n = n.substring(0, dot);
            if (n.length() > 80) n = n.substring(0, 80);
            titles.add(n);
            if (clip == null) clip = android.content.ClipData.newUri(
                    act.getContentResolver(), "videos", x.uri);
            else clip.addItem(new android.content.ClipData.Item(x.uri));
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(it.uri, it.mime != null ? it.mime : "video/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.putStringArrayListExtra("uris", uris);
        i.putStringArrayListExtra("titles", titles);
        i.putExtra("index", cur - from);
        if (clip != null) i.setClipData(clip);
        View decor = act.getWindow() != null ? act.getWindow().getDecorView() : null;
        if (decor == null || decor.getWidth() == 0) { launchVideo(act, i, null, it); return; }
        videoFlipRunning = true;
        act.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(Color.BLACK));
        decor.setBackgroundColor(Color.BLACK);
        decor.setTranslationX(0f);
        decor.setRotationY(0f);
        decor.setPivotX(decor.getWidth() / 2f);
        decor.setPivotY(decor.getHeight() / 2f);
        // v43: transicion GIRATORIA (giro completo sobre el eje vertical
        // encogiendo, como remolino) y aparece el reproductor.
        decor.animate().rotationY(360f).scaleX(0.15f).scaleY(0.15f).alpha(0.25f)
                .setDuration(420)
                .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    launchVideo(act, i, decor, it);
                    decor.postDelayed(() -> {
                        decor.setRotationY(0f); decor.setScaleX(1f);
                        decor.setScaleY(1f); decor.setAlpha(1f);
                        videoFlipRunning = false;
                    }, 700);
                }).start();
    }

    private static void launchVideo(Activity act, Intent i, View decor, Media.Item single) {
        try {
            act.startActivity(i); // sin chooser: el sistema muestra "Abrir con / Siempre"
            // Sin transición del sistema: el deslizamiento ya hizo el efecto.
            if (Build.VERSION.SDK_INT >= 34) {
                act.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0);
            } else {
                act.overridePendingTransition(0, 0);
            }
        } catch (ActivityNotFoundException e) {
            if (decor != null) {
                decor.animate().rotationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(180)
                        .withEndAction(() -> videoFlipRunning = false).start();
            } else videoFlipRunning = false;
            Toast.makeText(act, "No hay ninguna app reproductora de video instalada",
                    Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            // v43: p.ej. TransactionTooLarge con album enorme: respaldo
            // con SOLO el video tocado, que siempre cabe y reproduce.
            try {
                Intent one = new Intent(Intent.ACTION_VIEW);
                one.setDataAndType(single.uri,
                        single.mime != null ? single.mime : "video/*");
                one.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                act.startActivity(one);
            } catch (Exception e2) {
                Toast.makeText(act, "No se pudo abrir el video",
                        Toast.LENGTH_LONG).show();
            }
            if (decor != null) decor.postDelayed(() -> {
                decor.setRotationY(0f); decor.setScaleX(1f);
                decor.setScaleY(1f); decor.setAlpha(1f);
                videoFlipRunning = false;
            }, 500); else videoFlipRunning = false;
        }
    }

    private static class PhotoHolder {
        ImageView iv; TextView videoBadge, lock, check;
        View overlay;
    }

    private FrameLayout buildPhotoTile() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Color.WHITE);
        PhotoHolder h = new PhotoHolder();
        h.iv = new ImageView(this);
        h.iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(h.iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        h.videoBadge = new OutlineTextView(this);
        h.videoBadge.setTextColor(Color.WHITE);
        h.videoBadge.setTextSize(18);
        h.videoBadge.setBackgroundColor(0x88000000);
        h.videoBadge.setPadding(dp(6), dp(2), dp(6), dp(2));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM | Gravity.END;
        f.addView(h.videoBadge, blp);
        h.lock = badge("🔒", Color.WHITE);
        FrameLayout.LayoutParams klp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.gravity = Gravity.TOP | Gravity.START;
        klp.setMargins(dp(6), dp(4), 0, 0);
        f.addView(h.lock, klp);
        // Selección v7: velo azul transparente 60% + ✓ blanco grande,
        // la miniatura se sigue viendo debajo (captura LG).
        h.overlay = new View(this);
        h.overlay.setBackgroundColor(SELECT_BLUE);
        f.addView(h.overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        h.check = bigCheck();
        FrameLayout.LayoutParams chlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chlp.gravity = Gravity.CENTER;
        f.addView(h.check, chlp);
        f.setTag(h);
        return f;
    }

    private void bindPhotoTile(FrameLayout f, Media.Item it,
                               List<Media.Item> fullItems, int pos, int cell) {
        // v18: igual que el mosaico de álbum (que sí funciona), el de
        // foto atiende su toque directamente y ningún hijo roba el
        // toque/foco: el primer mosaico de la cuadrícula también
        // quedaba sordo. El OnItemClick de la cuadrícula queda de
        // respaldo.
        PhotoHolder h = (PhotoHolder) f.getTag();
        for (int i = 0; i < f.getChildCount(); i++) {
            View child = f.getChildAt(i);
            child.setClickable(false);
            child.setLongClickable(false);
            child.setFocusable(false);
            child.setFocusableInTouchMode(false);
        }
        f.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        f.setClickable(true);
        f.setLongClickable(true);
        f.setFocusable(false);
        f.setFocusableInTouchMode(false);
        f.setOnClickListener(v -> mediaTap(fullItems, pos));
        f.setOnLongClickListener(v -> {
            if (mediaAction == null) itemDialog(it); // v23: menú LG
            return true;
        });
        f.setAlpha(1f); f.setScaleX(1f); f.setScaleY(1f);
        Media.thumb(h.iv, it.uri, cell * 2, it.video); // v38: doble de la celda
        if (it.video) {
            h.videoBadge.setText(showDuration() ? "▶ " + Media.fmtDuration(it.duration) : "▶");
            h.videoBadge.setVisibility(View.VISIBLE);
        } else h.videoBadge.setVisibility(View.GONE);
        applyPhotoSelection(h, it);
    }

    private class PhotoAdapter extends BaseAdapter {
        private final List<Media.Item> items;
        private final List<Media.Item> fullItems;
        PhotoAdapter(List<Media.Item> items, List<Media.Item> fullItems) {
            this.items = items; this.fullItems = fullItems;
        }
        // v21: +1 por el recuadro de relleno en la posición 0; el
        // índice real (pos-1) es el que se pasa al visor/selección.
        public int getCount() { return items.size() + 1; }
        public Object getItem(int p) { return p == 0 ? null : items.get(p - 1); }
        public long getItemId(int p) { return p; }
        public View getView(int pos, View convert, ViewGroup parent) {
            int cell = screenW() / mediaColumns();
            if (pos == 0) {
                FrameLayout ph = isPlaceholder(convert)
                        ? (FrameLayout) convert : buildPlaceholderTile();
                ph.setLayoutParams(new GridView.LayoutParams(cell, cell));
                return ph;
            }
            FrameLayout f;
            if (convert instanceof FrameLayout && convert.getTag() instanceof PhotoHolder) {
                f = (FrameLayout) convert; // reciclar sin perder la miniatura
            } else {
                f = buildPhotoTile();
            }
            bindPhotoTile(f, items.get(pos - 1), fullItems, pos - 1, cell);
            f.setLayoutParams(new GridView.LayoutParams(cell, cell));
            return f;
        }
    }


    // v31: gesto de cajón siguiendo el dedo. Deslizar a la derecha desde
    // el borde izquierdo abre el menú lateral; deslizar a la izquierda
    // con el cajón abierto lo cierra. Solo gestos horizontales claros:
    // el scroll vertical, el pellizco y los toques en álbumes no se tocan.
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        int act = e.getActionMasked();
        float panelW = screenW() * 0.85f;
        if (act == android.view.MotionEvent.ACTION_POINTER_DOWN) {
            edgeTracking = false; // pellizco: no es gesto de cajón
            if (drawerDragging) { settleDrawer(); return true; }
        } else if (act == android.view.MotionEvent.ACTION_DOWN) {
            edgeDownX = e.getRawX(); edgeDownY = e.getRawY();
            drawerDragging = false;
            // Abrir: solo desde el borde izquierdo y sin cajón abierto.
            // Cerrar: con cajón abierto, desde cualquier punto.
            edgeTracking = drawerOverlay != null || edgeDownX <= dp(28);
        } else if (act == android.view.MotionEvent.ACTION_MOVE && edgeTracking) {
            float dx = e.getRawX() - edgeDownX, dy = e.getRawY() - edgeDownY;
            if (!drawerDragging) {
                if (Math.abs(dy) > dp(14) && Math.abs(dy) >= Math.abs(dx)) {
                    edgeTracking = false; // scroll vertical: no interceptar
                } else if (drawerOverlay == null && dx > dp(14) && dx > Math.abs(dy)) {
                    openDrawer();
                    if (drawerPanel != null) {
                        drawerPanel.animate().cancel();
                        if (drawerDim != null) drawerDim.animate().cancel();
                        drawerDragging = true; drawerOpening = true;
                        sendCancel(e);
                    }
                } else if (drawerOverlay != null && dx < -dp(14) && -dx > Math.abs(dy)) {
                    if (drawerPanel != null) {
                        drawerPanel.animate().cancel();
                        drawerDragging = true; drawerOpening = false;
                        sendCancel(e);
                    }
                }
            }
            if (drawerDragging && drawerPanel != null) {
                float tx = drawerOpening
                        ? Math.max(-panelW, Math.min(0f, -panelW + dx))
                        : Math.max(-panelW, Math.min(0f, dx));
                drawerPanel.setTranslationX(tx);
                if (drawerDim != null)
                    drawerDim.setAlpha(1f + tx / panelW);
                return true;
            }
        } else if ((act == android.view.MotionEvent.ACTION_UP
                || act == android.view.MotionEvent.ACTION_CANCEL) && drawerDragging) {
            settleDrawer(e.getRawX() - edgeDownX);
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private void sendCancel(android.view.MotionEvent e) {
        android.view.MotionEvent c = android.view.MotionEvent.obtain(e);
        c.setAction(android.view.MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(c);
        c.recycle();
    }

    private void settleDrawer() { settleDrawer(0f); }

    private void settleDrawer(float dx) {
        drawerDragging = false; edgeTracking = false;
        if (drawerPanel == null) return;
        float panelW = screenW() * 0.85f;
        boolean open = drawerOpening ? dx > panelW * 0.3f
                : dx > -panelW * 0.3f;
        if (!open) { closeDrawer(); return; }
        drawerPanel.animate().translationX(0f).setDuration(220)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        if (drawerDim != null) drawerDim.animate().alpha(1f).setDuration(220).start();
    }

    // ---------- Cajón lateral (3 líneas) ----------
    private void openDrawer() {
        if (drawerOverlay != null) return;
        FrameLayout root = rootFrame;
        if (root == null) return;

        drawerOverlay = new FrameLayout(this);
        View dim = new View(this);
        drawerDim = dim;
        dim.setBackgroundColor(0x88000000);
        dim.setOnClickListener(v -> closeDrawer());
        FrameLayout.LayoutParams dlp = match();
        dlp.topMargin = dp(62);
        drawerOverlay.addView(dim, dlp);

        LinearLayout panel = new LinearLayout(this);
        drawerPanel = panel;
        panel.setOrientation(LinearLayout.VERTICAL);
        // v30: menú lateral verde medio (menos oscuro que v29).
        panel.setBackgroundColor(0xFF1E7A4F);
        panel.setElevation(dp(8));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF1E7A4F);
        scroll.setFillViewport(true);
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setBackgroundColor(0xFF1E7A4F);
        menu.addView(sectionHeader("TIPO DE VISUALIZACIÓN"));
        menu.addView(drawerRow("▦", "Álbumes", M_ALBUMS));
        menu.addView(drawerRow("▶", "Videos", M_VIDEOS));
        menu.addView(sectionHeader("MI ÁLBUM"));
        menu.addView(drawerRow("★", "Favoritos", M_FAVORITES));
        scroll.addView(menu);
        panel.addView(scroll, match());
        // v30: tocar dentro del cajón (fuera de una fila) o deslizar
        // hacia la izquierda dentro de él también lo cierra.
        final float[] downX = {0f}; final long[] downT = {0L};
        View.OnTouchListener drawerTouch = (v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                downX[0] = e.getRawX(); downT[0] = e.getEventTime();
            } else if (e.getAction() == android.view.MotionEvent.ACTION_UP) {
                float dx = e.getRawX() - downX[0];
                if (dx < -dp(60)) { closeDrawer(); return true; }
                // Toque corto sin desplazamiento sobre el panel: cerrar.
                // (Las filas consumen su propio toque y ya cierran al
                // elegir; esto cubre encabezados y espacio vacío.)
                if (Math.abs(dx) < dp(12)
                        && e.getEventTime() - downT[0] < 300) {
                    closeDrawer(); return true;
                }
            }
            return false;
        };
        panel.setOnTouchListener(drawerTouch);
        scroll.setOnTouchListener(drawerTouch);
        menu.setOnTouchListener(drawerTouch);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                (int) (screenW() * 0.85f), ViewGroup.LayoutParams.MATCH_PARENT);
        plp.gravity = Gravity.START;
        plp.topMargin = dp(62); // debajo de la barra superior, como en la captura
        drawerOverlay.addView(panel, plp);
        Fonts.apply(drawerOverlay);
        root.addView(drawerOverlay, match());
        title.setText("Galería");
        // Animación de entrada: el cajón se desliza desde la izquierda.
        dim.setAlpha(0f);
        dim.animate().alpha(1f).setDuration(300).start();
        panel.setTranslationX(-(screenW() * 0.85f));
        panel.animate().translationX(0f).setDuration(340)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    private void closeDrawer() {
        // v17 = v12: salida animada del cajón (sin Dispositivos cercanos).
        if (drawerOverlay == null) {
            showMode();
            return;
        }
        final FrameLayout overlay = drawerOverlay;
        drawerOverlay = null; drawerPanel = null; drawerDim = null;
        showMode();
        View dim = overlay.getChildAt(0);
        View panel = overlay.getChildAt(1);
        // v18: el cajón saliente cubre el lado izquierdo (primer
        // mosaico) durante su animación: que no capture toques desde
        // el primer instante del cierre.
        overlay.setTag("drawerClosing"); // v42
        disableTouchRecursive(overlay); // v42: hijos tambien, no solo el marco
        overlay.postDelayed(() -> { // v42: aunque la animacion no termine
            if (overlay.getParent() instanceof ViewGroup)
                ((ViewGroup) overlay.getParent()).removeView(overlay);
        }, 400);
        dim.animate().alpha(0f).setDuration(260).start();
        panel.animate().translationX(-(screenW() * 0.85f)).setDuration(300)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    if (overlay.getParent() instanceof ViewGroup)
                        ((ViewGroup) overlay.getParent()).removeView(overlay);
                }).start();
    }

    private TextView sectionHeader(String t) {
        TextView h = new OutlineTextView(this);
        h.setText(t);
        h.setTextColor(0xFF777777);
        h.setTextSize(25);
        h.setTypeface(Fonts.bold(this));
        h.setBackgroundColor(Color.TRANSPARENT);
        h.setPadding(dp(18), dp(14), dp(18), dp(14));
        return h;
    }

    private View drawerRow(String glyph, String label, int targetMode) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(12), dp(18), dp(12));
        boolean selected = mode == targetMode || (targetMode == M_ALBUMS && mode == M_ALBUM);
        row.setBackgroundColor(selected ? 0xFF2E9E63 : Color.TRANSPARENT);

        TextView icon = new OutlineTextView(this);
        icon.setText(glyph);
        icon.setTextColor(Color.WHITE);
        icon.setTextSize(31);
        icon.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(SLATE);
        icon.setBackground(circle);
        row.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

        TextView tv = new OutlineTextView(this);
        tv.setText(label);
        tv.setTextSize(32);
        tv.setTextColor(selected ? SLATE : 0xFF111111);
        if (selected) tv.setTypeface(Fonts.bold(this));
        tv.setPadding(dp(18), 0, 0, 0);
        row.addView(tv);
        row.setOnClickListener(v -> {
            mode = targetMode;
            selectMode = false;
            albumAction = null;
            unhideMode = false;
            selectedAlbums.clear();
            mediaAction = null;
            selectedItems.clear();
            pendingAnim = 1;
            closeDrawer();
        });
        // divisor fino
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row);
        View div = new View(this);
        div.setBackgroundColor(Color.TRANSPARENT);
        wrap.addView(div, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return wrap;
    }

    // ---------- Menú de 3 puntos ----------
    private void showOverflow(View anchor) {
        // v12: "Ocultar álbumes" y, si hay ocultos, "Mostrar álbumes ocultos".
        java.util.List<String[]> entries = new ArrayList<>();
        entries.add(new String[]{"Nuevo álbum", "nuevo"});
        entries.add(new String[]{"Borrar", "borrar"});
        entries.add(new String[]{"Ocultar álbumes", "ocultar"});
        if (!hiddenAlbums().isEmpty())
            entries.add(new String[]{"Mostrar álbumes ocultos", "mostrar"});
        entries.add(new String[]{"Establecer álbumes preferidos", "preferido"});
        entries.add(new String[]{"Exhibir archivos bloqueados"
                + (showLocked() ? "  \u2713" : ""), "bloqueados"});
        entries.add(new String[]{"Ajustes", "ajustes"});
        entries.add(new String[]{"Ayuda", "ayuda"});
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setBackgroundColor(0xFFFFD6E8); // v43 rosa claro
        menu.setElevation(dp(8));
        for (int i = 0; i < entries.size(); i++) {
            TextView row = new OutlineTextView(this);
            row.setText(entries.get(i)[0]);
            row.setTextColor(0xFF111111);
            row.setTextSize(30);
            row.setPadding(dp(20), dp(16), dp(20), dp(16));
            final String act = entries.get(i)[1];
            row.setOnClickListener(v -> {
                if (popup != null) popup.dismiss();
                overflowAction(act);
            });
            menu.addView(row);
            if (i < entries.size() - 1) {
                View div = new View(this);
                div.setBackgroundColor(Color.TRANSPARENT);
                menu.addView(div, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            }
        }
        Fonts.applyRed(menu); // v31: recuadro blanco, rojo
        popup = new PopupWindow(menu, (int) (screenW() * 0.78f),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setAnimationStyle(R.style.PopupAnim);
        popup.setOutsideTouchable(true);
        popup.showAsDropDown(anchor, -((int) (screenW() * 0.78f)) + dp(44), 0);
    }

    private void overflowAction(String act) {
        switch (act) {
            case "nuevo": newAlbumDialog(); break;
            case "borrar": enterAlbumSelection("BORRAR"); break;
            case "ocultar": enterAlbumSelection("OCULTAR"); break;
            case "mostrar":
                unhideMode = true;
                enterAlbumSelection("MOSTRAR");
                break;
            case "preferido": preferredDialog(); break;
            case "bloqueados": {
                boolean now = !showLocked();
                prefs(this).edit().putBoolean("showLocked", now).apply();
                Toast.makeText(this, now ? "Mostrando archivos bloqueados \uD83D\uDD12"
                        : "Archivos bloqueados ocultos", Toast.LENGTH_SHORT).show();
                showMode();
                break;
            }
            case "ajustes": navigateTo(M_SETTINGS, true); break;
            case "ayuda": navigateTo(M_HELP, true); break;
        }
    }

    private interface NamePicked { void picked(String name); }

    /** Nombre sugerido "Álbum_1", "Álbum_2"… si ya existe (captura LG). */
    private String suggestedAlbumName() {
        Set<String> names = new HashSet<>();
        for (Media.Album a : visibleAlbums()) names.add(a.name);
        for (int i = 1; ; i++) {
            String n = "Álbum_" + i;
            if (!names.contains(n)) return n;
        }
    }

    /**
     * Diálogo "Nuevo álbum" exacto como la captura LG (v10): blanco,
     * campo con nombre sugerido seleccionado y borde turquesa, botones
     * CANCELAR / GUARDAR pizarra en mayúsculas abajo a la derecha y
     * teclado abierto. Lo usan el icono 🖼+ de "Seleccione el destino"
     * y el menú ⋮ de Álbumes.
     */
    private void showNewAlbumDialog(NamePicked onSave) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Color.WHITE);
        col.setPadding(dp(26), dp(22), dp(26), dp(10));

        TextView titleTv = new OutlineTextView(this);
        titleTv.setText("Nuevo álbum");
        titleTv.setTextColor(Color.BLACK);
        titleTv.setTextSize(34);
        titleTv.setTypeface(Fonts.bold(this));
        col.addView(titleTv);

        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(30);
        input.setTextColor(Color.BLACK);
        GradientDrawable border = new GradientDrawable();
        border.setColor(Color.WHITE);
        border.setStroke(dp(2), 0xFF12B5A5); // turquesa de la captura
        border.setCornerRadius(dp(3));
        input.setBackground(border);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        String suggested = suggestedAlbumName();
        input.setText(suggested);
        input.setSelectAllOnFocus(true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(22);
        col.addView(input, ilp);

        AlertDialog dlg = new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                .setView(col).create();

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        btns.addView(slateCapsBtn("CANCELAR", v -> dlg.dismiss()));
        btns.addView(slateCapsBtn("GUARDAR", v -> {
            String name = input.getText().toString().trim()
                    .replaceAll("[/\\\\:*?\"<>|]", "");
            if (name.isEmpty()) {
                Toast.makeText(this, "Escribe un nombre", Toast.LENGTH_SHORT).show();
                return;
            }
            dlg.dismiss();
            onSave.picked(name);
        }));
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp2.topMargin = dp(14);
        col.addView(btns, blp2);

        dlg.setOnShowListener(d -> {
            input.requestFocus();
            input.selectAll();
            if (dlg.getWindow() != null) {
                dlg.getWindow().setSoftInputMode(
                        android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
        });
        dlg.show(); Fonts.apply(dlg); // v31 rojo en recuadro blanco
    }

    private void newAlbumDialog() {
        showNewAlbumDialog(name -> {
            pendingNewAlbum = name;
            // v34: crear la carpeta física Pictures/<nombre> desde ya,
            // aunque se cancele el selector, para que se vea en el
            // gestor de archivos (antes solo existía si entraba un
            // archivo, y los videos iban a Movies/<nombre>).
            new Thread(() -> Ops.ensureAlbumFolder(this, "Pictures/" + name)).start();
            Intent i = new Intent(MediaStore.ACTION_PICK_IMAGES);
            i.setType("*/*");
            i.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, 50);
            try { startActivityForResult(i, 11); }
            catch (Exception e) {
                i.setType("image/*");
                try { startActivityForResult(i, 11); }
                catch (Exception e2) {
                    Toast.makeText(this, "Selector no disponible", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    /**
     * v25 (pedido de Tadeo): establecer el preferido ya no es un diálogo
     * de lista; muestra TODOS los álbumes con la misma interfaz de
     * selección que Borrar (velo azul 60% + ✓ blanco), selección múltiple ilimitada (v26)
     * y barra CANCELAR/GUARDAR. Sin selección al guardar = sin preferidos.
     */
    private void preferredDialog() {
        if (Media.albumsOf(visibleItems()).isEmpty()) {
            Toast.makeText(this, "No hay álbumes", Toast.LENGTH_SHORT).show();
            return;
        }
        enterAlbumSelection("PREFERIDO");
    }

    // ---------- Diálogo al dejar presionado un álbum ----------
    // v23 (foto de Tadeo): título = nombre del álbum, opciones
    // Compartir / Borrar / Renombrar / Detalles, en ese orden.
    private void albumDialog(Media.Album a) {
        new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                .setTitle(a.name)
                .setItems(new String[]{"Compartir", "Borrar", "Renombrar",
                        "Detalles"}, (d, which) -> {
                    if (which == 0) shareItems(a.items, "Compartir álbum");
                    else if (which == 1) confirmDeletePermanent(a.items,
                            "¿Eliminar permanentemente todo el álbum \"" + a.name
                                    + "\" (" + a.count + " elementos) y su carpeta? "
                                    + "No se podrán recuperar.",
                            albumFoldersFor(java.util.Collections.singletonList(a)));
                    else if (which == 2) renameAlbumDialog(a);
                    else albumDetails(a);
                }).show();
    }

    /** Renombrar álbum: mismo diálogo que "Nuevo álbum", nombre actual
     *  seleccionado; valida duplicados sin cerrar el diálogo. */
    private void renameAlbumDialog(Media.Album a) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Color.WHITE);
        col.setPadding(dp(26), dp(22), dp(26), dp(10));

        TextView titleTv = new OutlineTextView(this);
        titleTv.setText("Renombrar");
        titleTv.setTextColor(Color.BLACK);
        titleTv.setTextSize(34);
        titleTv.setTypeface(Fonts.bold(this));
        col.addView(titleTv);

        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(30);
        input.setTextColor(Color.BLACK);
        GradientDrawable border = new GradientDrawable();
        border.setColor(Color.WHITE);
        border.setStroke(dp(2), 0xFF12B5A5); // turquesa de la captura LG
        border.setCornerRadius(dp(3));
        input.setBackground(border);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        input.setText(a.name);
        input.setSelectAllOnFocus(true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(22);
        col.addView(input, ilp);

        AlertDialog dlg = new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                .setView(col).create();

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        btns.addView(slateCapsBtn("CANCELAR", v -> dlg.dismiss()));
        btns.addView(slateCapsBtn("GUARDAR", v -> {
            String name = input.getText().toString().trim();
            String err = Ops.validateName(name);
            if (err == null && name.equals(a.name)) err = "Es el mismo nombre";
            if (err == null) {
                for (Media.Album other : Media.albumsOf(all)) {
                    if (!other.id.equals(a.id)
                            && other.name.equalsIgnoreCase(name)) {
                        err = "Ya existe un álbum llamado " + name;
                        break;
                    }
                }
            }
            if (err != null) {
                Toast.makeText(this, err, Toast.LENGTH_LONG).show();
                return; // se queda abierto para corregir
            }
            dlg.dismiss();
            boolean wasHidden = hiddenAlbums().contains(a.id);
            boolean wasPreferred = isPreferred(a.id);
            Ops.renameAlbum(this, a, name, (ok, fail, error) -> {
                if (fail == 0) {
                    Toast.makeText(this, "Álbum renombrado a " + name,
                            Toast.LENGTH_SHORT).show();
                } else {
                    Ops.toastResult(this, "Renombrado", ok, fail, error);
                }
                if (ok > 0)
                    refreshAfterAlbumRename(a.id, name, wasHidden, wasPreferred, 0);
                else load();
            });
        }));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(14);
        col.addView(btns, blp);

        dlg.setOnShowListener(d -> {
            input.requestFocus();
            input.selectAll();
            if (dlg.getWindow() != null) {
                dlg.getWindow().setSoftInputMode(
                        android.view.WindowManager.LayoutParams
                                .SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
        });
        dlg.show(); Fonts.apply(dlg); // v31 rojo en recuadro blanco
    }

    /**
     * Tras renombrar, el bucketId del álbum cambia: pasar las referencias
     * de oculto/preferido al id nuevo (buscándolo por nombre tras recargar;
     * el escaneo SAF puede tardar un poco, se reintenta).
     */
    private void refreshAfterAlbumRename(String oldId, String newName,
                                         boolean wasHidden,
                                         boolean wasPreferred, int attempt) {
        new Thread(() -> {
            List<Media.Item> items = Media.loadAll(this);
            String newId = null;
            for (Media.Item it : items) {
                if (newName.equals(it.bucket)) { newId = it.bucketId; break; }
            }
            final String found = newId;
            runOnUiThread(() -> {
                if (found == null && attempt < 4) {
                    if (content != null) content.postDelayed(() ->
                            refreshAfterAlbumRename(oldId, newName, wasHidden,
                                    wasPreferred, attempt + 1), 700);
                    return;
                }
                if (found != null && !found.equals(oldId)) {
                    if (wasHidden) {
                        Set<String> hidden = hiddenAlbums();
                        hidden.remove(oldId);
                        hidden.add(found);
                        prefs(this).edit()
                                .putStringSet("hiddenAlbums", hidden).apply();
                    }
                    if (wasPreferred) {
                        java.util.List<String> pl = preferredAlbums();
                        int ix = pl.indexOf(oldId);
                        if (ix >= 0) pl.set(ix, found);
                        else if (!pl.contains(found)) pl.add(found);
                        savePreferredAlbums(pl);
                    }
                }
                all = items;
                showMode();
            });
        }).start();
    }

    private void albumDetails(Media.Album a) {
        SimpleDateFormat fmt = new SimpleDateFormat("d MMM yyyy", new Locale("es", "MX"));
        String path = a.cover != null && a.cover.relativePath != null ? a.cover.relativePath : "—";
        String msg = "Nombre: " + a.name
                + "\nElementos: " + a.count
                + "\nTamaño total: " + Media.fmtSize(a.totalSize)
                + "\nUbicación: " + path
                + "\nMás antiguo: " + fmt.format(new Date(a.oldest))
                + "\nMás reciente: " + fmt.format(new Date(a.latest))
                + (isPreferred(a.id) ? "\n★ Álbum preferido" : "");
        new AlertDialog.Builder(this, R.style.DialogAnimTheme).setTitle("Detalles").setMessage(msg)
                .setPositiveButton("Cerrar", null).show();
    }

    // v23 (foto de Tadeo): título = nombre sin extensión, opciones
    // Compartir / Borrar / Bloquear / Renombrar / Detalles, en ese orden.
    private void itemDialog(Media.Item it) {
        boolean isLocked = locked(this).contains(it.uri.toString());
        String title = it.name == null ? "" : it.name;
        int dot = title.lastIndexOf('.');
        if (dot > 0) title = title.substring(0, dot);
        String[] opts = {"Compartir", "Borrar",
                isLocked ? "Desbloquear" : "Bloquear", "Renombrar", "Detalles"};
        new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                .setTitle(title)
                .setItems(opts, (d, which) -> {
                    List<Media.Item> one = Collections.singletonList(it);
                    switch (which) {
                        case 0: shareItems(one, "Compartir"); break;
                        case 1: confirmDeletePermanent(one,
                                "¿Eliminar permanentemente \"" + it.name
                                        + "\"? No se podrá recuperar."); break;
                        case 2: toggleLocked(it); break;
                        case 3: Ops.renameItem(this, it, (ok, fail, error) -> {
                            if (fail == 0) {
                                Toast.makeText(this, "Renombrado",
                                        Toast.LENGTH_SHORT).show();
                                load();
                            } else {
                                Ops.toastResult(this, "Renombrado", ok, fail,
                                        error);
                            }
                        }); break;
                        case 4: itemDetails(it); break;
                    }
                }).show();
    }

    private void itemDetails(Media.Item it) {
        Ops.showDetails(this, it);
    }

    private void toggleLocked(Media.Item it) {
        Set<String> lock = locked(this);
        String key = it.uri.toString();
        if (lock.contains(key)) {
            lock.remove(key);
            Toast.makeText(this, "Archivo desbloqueado", Toast.LENGTH_SHORT).show();
        } else {
            lock.add(key);
            Toast.makeText(this, "Archivo bloqueado 🔒 Se ocultará salvo que actives "
                    + "\"Exhibir archivos bloqueados\"", Toast.LENGTH_LONG).show();
        }
        prefs(this).edit().putStringSet("locked", lock).apply();
        showMode();
    }

    private void toggleFavorite(Media.Item it) {
        Set<String> favs = favorites(this);
        String key = canonicalFav(it.uri.toString());
        if (favs.contains(key)) favs.remove(key); else favs.add(key);
        prefs(this).edit().putStringSet("favs", favs).apply();
        showMode();
    }

    private void shareItems(List<Media.Item> items, String chooserTitle) {
        if (items.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<>();
        for (Media.Item it : items) uris.add(it.uri);
        Intent i;
        if (uris.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(i, chooserTitle)); }
        catch (Exception e) { Toast.makeText(this, "No se pudo compartir", Toast.LENGTH_SHORT).show(); }
    }

    private boolean deletePermissionGatePassed = false;

    private void confirmDeletePermanent(List<Media.Item> items, String msg) {
        confirmDeletePermanent(items, msg, null);
    }

    /** folders != null solo al borrar álbum(es): tras eliminar los
     *  elementos se borra también la carpeta vacía y sus gemelos. */
    private void confirmDeletePermanent(List<Media.Item> items, String msg,
                                        List<String> folders) {
        if (items.isEmpty() && (folders == null || folders.isEmpty())) return;
        if (!deletePermissionGatePassed
                && !hasFullMediaAccess() && hasPartialMediaAccess()) {
            final String msg0 = msg;
            withMediaPermission("eliminar", () -> {
                deletePermissionGatePassed = true;
                confirmDeletePermanent(items, msg0, folders);
            });
            return;
        }
        deletePermissionGatePassed = false;
        if (!hasPermission()) { withMediaPermission("eliminar", () -> {}); return; }
        new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                .setTitle("Eliminar permanentemente")
                .setMessage(msg)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (d, w) -> {
                    pendingDeleteFolders = folders;
                    if (items.isEmpty()) {
                        // Álbum sin elementos: solo queda la carpeta.
                        List<String> f = pendingDeleteFolders;
                        pendingDeleteFolders = null;
                        cleanupAlbumFolders(f, true);
                    } else deletePermanent(items);
                })
                .show();
    }

    /** Carpetas reales de los álbumes + gemelos Pictures/Movies/Download. */
    private List<String> albumFoldersFor(List<Media.Album> albums) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (Media.Album a : albums) {
            for (Media.Item it : a.items) {
                String rel = it.relativePath == null ? ""
                        : it.relativePath.replace('\\', '/').trim();
                while (rel.startsWith("/")) rel = rel.substring(1);
                while (rel.endsWith("/")) rel = rel.substring(0, rel.length() - 1);
                if (!rel.contains("/")) continue; // raíz primaria: no se borra
                out.add(rel);
                String[] parts = rel.split("/", 2);
                if (parts[0].equalsIgnoreCase("Pictures")
                        || parts[0].equalsIgnoreCase("Movies")
                        || parts[0].equalsIgnoreCase("Download")) {
                    for (String primary : new String[]{"Pictures", "Movies", "Download"})
                        out.add(primary + "/" + parts[1]);
                }
            }
        }
        return new ArrayList<>(out);
    }

    private void deletePermanent(List<Media.Item> items) {
        // v12: transición al eliminar (mosaicos se encogen/desvanecen)
        // antes de pedir la confirmación del sistema. Si el usuario
        // cancela en el diálogo del sistema, onActivityResult restaura.
        boolean albums = mode == M_ALBUMS;
        if (albums && selectedAlbums.isEmpty()) {
            // Borrado de un álbum desde presión larga: animar su mosaico.
            Set<String> uris = new HashSet<>();
            for (Media.Item it : items) uris.add(it.uri.toString());
            for (Media.Album a : visibleAlbums())
                if (a.cover != null && uris.contains(a.cover.uri.toString()))
                    selectedAlbums.add(a.id);
        }
        if (mediaAction == null && !albums) {
            // Borrado de un elemento desde diálogo: marcarlo para animarlo.
            selectedItems.clear();
            for (Media.Item it : items) selectedItems.add(it.uri.toString());
        }
        animateSelectedTilesOut(albums, () -> launchDelete(items));
    }

    private void launchDelete(List<Media.Item> items) {
        // v33: Borrar elimina PERMANENTEMENTE con la confirmación
        // manual de Android (createDeleteRequest). Nada va a la
        // papelera: así no quedan archivos .trashed- ocultos en el
        // teléfono que luego aparecen al conectar a la PC.
        List<Uri> uris = new ArrayList<>();
        for (Media.Item it : items) uris.add(it.uri);
        try {
            this.startIntentSenderForResult(android.provider.MediaStore.createDeleteRequest(this.getContentResolver(), uris).getIntentSender(), 42, null, 0, 0, 0);
        } catch (Exception e) {
            restoreTiles();
            Toast.makeText(this, "No se pudo eliminar: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    /** Deshace la animación de eliminar si se canceló (v12). */
    private void restoreTiles() {
        if (currentGrid != null) {
            for (int i = 0; i < currentGrid.getChildCount(); i++) {
                View child = currentGrid.getChildAt(i);
                child.animate().cancel();
                child.setAlpha(1f); child.setScaleX(1f); child.setScaleY(1f);
            }
        }
        updateVisibleSelection();
    }

    private void confirmDeleteSelected() {
        if (selectedAlbums.isEmpty()) {
            Toast.makeText(this, "Selecciona al menos un álbum", Toast.LENGTH_SHORT).show();
            return;
        }
        List<Media.Item> items = new ArrayList<>();
        List<Media.Album> chosen = new ArrayList<>();
        for (Media.Album a : visibleAlbums())
            if (selectedAlbums.contains(a.id)) { chosen.add(a); items.addAll(a.items); }
        confirmDeletePermanent(items, "¿Eliminar permanentemente "
                + selectedAlbums.size() + " álbum(es) (" + items.size()
                + " elementos) y su(s) carpeta(s)? No se podrán recuperar.",
                albumFoldersFor(chosen));
    }


    // ---------- Limpieza .trashed y carpetas vacías (v34) ----------
    /**
     * Busca archivos en la papelera del sistema (IS_TRASHED, los
     * .trashed- que se ven en la PC) y ofrece eliminarlos
     * PERMANENTEMENTE. Desde v33 Borrar ya no crea .trashed- nuevos
     * (createDeleteRequest en cuadrícula/selección/álbumes/visor y
     * originales al mover; SAF deleteDocument); los que queden son de
     * antes de v33 o de otras apps. No se borra nada sin confirmación
     * en la app y en el diálogo de Android.
     */
    private void cleanTrashedDialog() {
        Toast.makeText(this, "Buscando archivos .trashed…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            List<Uri> uris = new ArrayList<>();
            long[] totalSize = {0};
            String[] err = {null};
            Uri[] collections = {MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI};
            // La papelera del sistema (IS_TRASHED) existe desde Android 11;
            // en Android 10 no hay .trashed que limpiar.
            if (!true) collections = new Uri[0];
            for (Uri collection : collections) {
                try {
                    Bundle args = new Bundle();
                    args.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED,
                            MediaStore.MATCH_ONLY);
                    try (Cursor c = getContentResolver().query(collection,
                            new String[]{MediaStore.MediaColumns._ID,
                                    MediaStore.MediaColumns.SIZE},
                            args, null)) {
                        if (c == null) continue;
                        while (c.moveToNext()) {
                            Uri u = android.content.ContentUris
                                    .withAppendedId(collection, c.getLong(0));
                            if (!uris.contains(u)) {
                                uris.add(u);
                                totalSize[0] += Math.max(0, c.getLong(1));
                            }
                        }
                    }
                } catch (Throwable t) {
                    if (err[0] == null) err[0] = t.getClass().getSimpleName()
                            + (t.getMessage() != null ? ": " + t.getMessage() : "");
                }
            }
            runOnUiThread(() -> {
                if (uris.isEmpty()) {
                    new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                            .setTitle("Sin archivos .trashed")
                            .setMessage("No se encontraron fotos ni videos en "
                                    + "la papelera del sistema. Borrar en esta "
                                    + "app ya es permanente y no crea archivos "
                                    + ".trashed- nuevos."
                                    + (err[0] != null ? "\n\nAviso: " + err[0] : ""))
                            .setPositiveButton("OK", null)
                            .show();
                    return;
                }
                new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                        .setTitle("Limpiar archivos .trashed viejos")
                        .setMessage("Se encontraron " + uris.size()
                                + " archivo(s) en la papelera del sistema ("
                                + Media.fmtSize(totalSize[0]) + "). Son de "
                                + "borrados anteriores o de otras apps.\n\n"
                                + "¿Eliminarlos permanentemente? No se podrán "
                                + "recuperar y ya no aparecerán en la PC.")
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Eliminar", (d, w) -> {
                            try {
                                this.startIntentSenderForResult(android.provider.MediaStore.createDeleteRequest(this.getContentResolver(), uris).getIntentSender(), 43, null, 0, 0, 0);
                            } catch (Exception e) {
                                Toast.makeText(this, "No se pudo limpiar: "
                                        + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                        })
                        .show();
            });
        }).start();
    }

    private List<String> pendingCleanupFolders() {
        List<String> out = new ArrayList<>();
        String raw = prefs(this).getString("pendingFolderCleanup", "");
        for (String f : raw.split("\\n"))
            if (!f.trim().isEmpty() && !out.contains(f.trim())) out.add(f.trim());
        return out;
    }

    private void savePendingCleanupFolders(List<String> folders) {
        prefs(this).edit().putString("pendingFolderCleanup",
                folders == null ? "" : String.join("\n", folders)).apply();
    }

    /** Tras borrar un álbum: eliminar también su carpeta vacía y
     *  gemelos. Si Android no deja sin autorización, se pide
     *  «Autorizar todo» una vez y se reintenta; si se cancela, queda
     *  pendiente en Ajustes → LIMPIEZA. */
    private void cleanupAlbumFolders(List<String> folders, boolean prompt) {
        if (folders == null || folders.isEmpty()) return;
        new Thread(() -> {
            List<String> remaining = Ops.deleteEmptyAlbumFolders(this, folders);
            runOnUiThread(() -> {
                savePendingCleanupFolders(remaining);
                if (remaining.isEmpty()) {
                    Toast.makeText(this, "Carpeta(s) eliminada(s) por completo",
                            Toast.LENGTH_LONG).show();
                    if (mode == M_SETTINGS) showMode();
                    return;
                }
                if (!prompt) {
                    Toast.makeText(this, "La carpeta vacía sigue ahí: "
                            + String.join(", ", remaining)
                            + ". Puedes eliminarla en Ajustes → LIMPIEZA.",
                            Toast.LENGTH_LONG).show();
                    if (mode == M_SETTINGS) showMode();
                    return;
                }
                new AlertDialog.Builder(this, R.style.DialogAnimTheme)
                        .setTitle("Eliminar la carpeta vacía")
                        .setMessage("Los elementos ya se eliminaron "
                                + "permanentemente. Queda la carpeta vacía: "
                                + String.join(", ", remaining) + ".\n\n"
                                + "Android pide autorizar el almacenamiento "
                                + "para quitarla. Toca «Autorizar todo» y "
                                + "concede «Almacenamiento interno» una sola vez.")
                        .setNegativeButton("Ahora no", (d, w) ->
                                Toast.makeText(this, "Queda pendiente en "
                                        + "Ajustes → LIMPIEZA",
                                        Toast.LENGTH_LONG).show())
                        .setPositiveButton("Autorizar todo", (d, w) ->
                                launchFolderCleanupPicker())
                        .show();
            });
        }).start();
    }

    private void launchFolderCleanupPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try {
                Uri tree = DocumentsContract.buildTreeDocumentUri(
                        "com.android.externalstorage.documents", "primary:");
                i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                        DocumentsContract.buildDocumentUriUsingTree(tree, "primary:"));
            } catch (Exception ignored) {}
            startActivityForResult(i, 44);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir el selector de carpeta",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Ajustes ----------
    private void showSettings() {
        ScrollView scroll = new ScrollView(this);
        // v29: TODO Ajustes azul completo (contenido, scroll, columna,
        // encabezados y filas transparentes encima), no solo columnas.
        content.setBackgroundColor(0xFFD9A400);
        scroll.setBackgroundColor(0xFFD9A400);
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFFD9A400);

        col.addView(sectionHeader("PERMISOS"));
        String acceso = hasFullMediaAccess()
                ? "Acceso completo a fotos y videos: concedido ✓"
                : hasPartialMediaAccess()
                        ? "Acceso limitado: solo algunas fotos y videos. "
                                + "Toca para dar acceso completo."
                        : "Sin acceso a fotos y videos. Toca para concederlo.";
        col.addView(radioRow(acceso, hasFullMediaAccess(), () -> {
            if (!hasFullMediaAccess()) requestFullMediaAccess();
        }));
        TextView permNote = new OutlineTextView(this);
        permNote.setText("Al mover o eliminar, Android pedirá tu "
                + "confirmación manual en su diálogo. Para carpetas que "
                + "Android no deja escribir por la vía normal, la app "
                + "pedirá autorizar el almacenamiento una sola vez "
                + "(«Autorizar todo»).");
        permNote.setTextColor(0xFF666666);
        permNote.setPadding(dp(18), dp(8), dp(18), dp(16));
        col.addView(permNote);

        col.addView(sectionHeader("CLASIFICAR POR"));
        col.addView(radioRow("Más recientes primero",
                "recent".equals(albumSort()), () -> {
            setAlbumSort("recent");
            showMode();
        }));
        col.addView(radioRow("Más antiguos primero",
                "old".equals(albumSort()), () -> {
            setAlbumSort("old");
            showMode();
        }));
        // v27: por nombre; así un álbum no se mueve hasta arriba al
        // mover/copiar una foto a él.
        col.addView(radioRow("Nombre (A-Z)",
                "nameAZ".equals(albumSort()), () -> {
            setAlbumSort("nameAZ");
            showMode();
        }));
        col.addView(radioRow("Nombre (Z-A)",
                "nameZA".equals(albumSort()), () -> {
            setAlbumSort("nameZA");
            showMode();
        }));

        col.addView(sectionHeader("LIMPIEZA"));
        col.addView(radioRow("Limpiar archivos .trashed viejos", false,
                this::cleanTrashedDialog));
        List<String> pendingFolders = pendingCleanupFolders();
        if (!pendingFolders.isEmpty()) {
            col.addView(radioRow("Eliminar carpetas vacías pendientes ("
                    + pendingFolders.size() + ")", false,
                    () -> cleanupAlbumFolders(pendingFolders, true)));
        }
        TextView cleanNote = new OutlineTextView(this);
        cleanNote.setText("Borrar ya es permanente (sin papelera). Los "
                + "archivos .trashed- que aún veas en la PC son de "
                + "borrados anteriores a la v33 o de otras apps; esta "
                + "limpieza los busca y los elimina permanentemente "
                + "con tu confirmación.");
        cleanNote.setTextColor(0xFF666666);
        cleanNote.setPadding(dp(18), dp(8), dp(18), dp(16));
        col.addView(cleanNote);

        col.addView(sectionHeader("ÁLBUMES OCULTOS"));
        col.addView(radioRow("Mostrar álbumes ocultos (" + hiddenAlbums().size() + ")",
                false, () -> {
                    if (hiddenAlbums().isEmpty()) {
                        Toast.makeText(this, "No hay álbumes ocultos",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    unhideMode = true;
                    enterAlbumSelection("MOSTRAR");
                }));
        col.addView(sectionHeader("VISUALIZACIÓN"));
        col.addView(switchRow("Exhibir archivos bloqueados", showLocked(), v -> {
            prefs(this).edit().putBoolean("showLocked", v).apply();
        }));
        col.addView(switchRow("Mostrar duración de videos", showDuration(), v -> {
            prefs(this).edit().putBoolean("showDuration", v).apply();
        }));
        for (int c = PinchGridView.MIN_COLS; c <= PinchGridView.MAX_COLS; c++) {
            final int cols = c;
            col.addView(radioRow("Fotos y videos: " + cols + " columnas",
                    mediaColumns() == cols, () -> {
                        prefs(this).edit().putInt("mediaColumns", cols).apply();
                        showMode();
                    }));
        }
        for (int c = PinchGridView.MIN_COLS; c <= PinchGridView.MAX_COLS; c++) {
            final int cols = c;
            col.addView(radioRow("Álbumes: " + cols + " columnas",
                    albumColumns() == cols, () -> {
                        prefs(this).edit().putInt("albumColumns", cols).apply();
                        showMode();
                    }));
        }

        TextView note = new OutlineTextView(this);
        note.setText("La clasificación por fecha se aplica a las fotos dentro "
                + "de los álbumes, los videos y los favoritos. El orden por "
                + "nombre (A-Z / Z-A) ordena los álbumes por su nombre: al "
                + "mover o copiar una foto a un álbum, ese álbum ya no se "
                + "mueve hasta arriba. Los álbumes preferidos siempre van "
                + "primero, en el orden en que los elegiste.");
        note.setTextColor(0xFF666666);
        note.setPadding(dp(18), dp(16), dp(18), dp(16));
        col.addView(note);

        scroll.addView(col);
        content.addView(scroll, match());
    }

    private View radioRow(String label, boolean checked, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(14), dp(18), dp(14));
        TextView radio = new OutlineTextView(this);
        radio.setText(checked ? "◉" : "○");
        radio.setTextSize(34);
        radio.setTextColor(SLATE);
        row.addView(radio);
        TextView tv = new OutlineTextView(this);
        tv.setText(label);
        tv.setTextSize(27);
        tv.setTextColor(0xFF111111);
        tv.setPadding(dp(14), 0, 0, 0);
        row.addView(tv);
        row.setOnClickListener(v -> action.run());
        return withDivider(row);
    }

    private interface BoolAction { void run(boolean v); }
    private View switchRow(String label, boolean checked, BoolAction action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(10), dp(18), dp(10));
        TextView tv = new OutlineTextView(this);
        tv.setText(label);
        tv.setTextSize(27);
        tv.setTextColor(0xFF111111);
        row.addView(tv, weight());
        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((b, v) -> action.run(v));
        row.addView(sw);
        return withDivider(row);
    }

    private View withDivider(View row) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row);
        View div = new View(this);
        div.setBackgroundColor(Color.TRANSPARENT);
        wrap.addView(div, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return wrap;
    }

    // ---------- Ayuda ----------
    private void showHelp() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF8B0000); // v43 rojo oscuro
        OutlineTextView tv = new OutlineTextView(this);
        tv.setOutlineEnabled(false);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(25);
        tv.setPadding(dp(20), dp(18), dp(20), dp(24));
        tv.setText("Cómo usar la Galería\n\n"
                + "• Inicio (Álbumes): todos los álbumes se ven del mismo tamaño. "
                + "El número es la cantidad de elementos y ★ marca tus álbumes preferidos, "
                + "que se fija al principio.\n\n"
                + "• Al deslizar una cuadrícula larga aparece a la derecha una pastilla verde con ≡: arrástrala para desplazarte rápido por toda la lista.\n\n"
                + "• Pellizca la cuadrícula para cambiar el tamaño: junta los dedos "
                + "para ver más columnas (hasta 6) y ábrelos para ver menos (hasta 2), como en la galería LG original. "
                + "Funciona en Álbumes y dentro de cada álbum, en Videos y Favoritos.\n\n"
                + "• Deja presionado un álbum para Compartir, Borrar, Renombrar o ver sus Detalles; deja presionada una foto o video para Compartir, Borrar, Bloquear, Renombrar o ver sus Detalles. "
                + "Deja presionada una foto para entrar a selección múltiple; con un solo elemento seleccionado, DETALLES muestra su título, fecha, tipo, duración, resolución, tamaño y ruta. Al mover/copiar se muestra un círculo girando hasta terminar.\n\n"
                + "• Dentro de un álbum: ← regresa a Álbumes; los iconos de compartir "
                + "y papelera abren la selección de fotos, y el menú ⋮ trae Mover, "
                + "Copiar, Compartir y Detalles. En selección, toca las fotos (✓), "
                + "usa \"Selec. todo\" y confirma con el botón de abajo "
                + "(MOVER, COPIAR, COMPARTIR o BORRAR). Al dar MOVER o COPIAR "
                + "aparece la pantalla \"Seleccione el destino\" con tus álbumes: "
                + "toca uno para pasar ahí los elementos, o toca el icono de "
                + "nuevo álbum (arriba a la derecha) para crear uno nuevo "
                + "(\"Álbum_1\"…) y usarlo como destino. Android puede pedirte "
                + "permiso de escritura.\n\n"
                + "• En el visor, el menú ⋮ trae SmartShare (compartir con "
                + "vía Android), Mover, Copiar, Bloquear, "
                + "Renombrar y Detalles; ★ marca favorito.\n\n"
                + "• Menú ☰ (izquierda): Álbumes, Videos y Favoritos.\n\n"
                + "• Menú ⋮ (derecha): Nuevo álbum, Borrar, Ocultar álbumes, "
                + "Mostrar álbumes ocultos (si hay alguno), Establecer álbum "
                + "preferidos, Exhibir archivos bloqueados, Ajustes y Ayuda. "
                + "Borrar y Ocultar usan la misma selección azul con ✓ que "
                + "Mover/Copiar. Establecer álbumes preferidos muestra todos "
                + "los álbumes con esa misma selección: toca los que quieras, "
                + "sin límite (velo azul con ✓) y da GUARDAR; quedan primeros "
                + "con ★ en el orden en que los elegiste. "
                + "Los álbumes ocultos solo se ocultan en esta app.\n\n"
                + "• En Ajustes puedes clasificar por más recientes, más antiguos o por nombre (A-Z / Z-A); por nombre, un álbum no se mueve hasta arriba al moverle una foto.\n\n"
                + "• Archivos bloqueados: se ocultan de la galería hasta que actives "
                + "\"Exhibir archivos bloqueados\". Es un bloqueo dentro de esta app; "
                + "otras apps aún pueden ver los archivos.\n\n"
                + "• Al eliminar verás la transición de los mosaicos encogiéndose "
                + "y lo borrado se elimina PERMANENTEMENTE (sin papelera): "
                + "no se puede recuperar y no quedan archivos .trashed- nuevos. "
                + "Al borrar un álbum también se elimina su carpeta vacía y "
                + "sus gemelos (Pictures/Movies/Download); si Android pide "
                + "autorizar el almacenamiento para quitarla, la app lo pide "
                + "una vez. Los .trashed- viejos (de antes o de otras apps) "
                + "se limpian en Ajustes → LIMPIEZA → «Limpiar archivos "
                + ".trashed viejos».\n\n"
                + "• Nuevo álbum crea la carpeta física Pictures/<nombre> "
                + "(fotos y videos juntos), para que se vea en tu gestor de "
                + "archivos aunque quede vacía.\n\n"
                + "• Mover copia primero al destino y después Android te pedirá "
                + "confirmar la eliminación de los originales (no es mover a "
                + "la papelera: la copia ya quedó en el álbum destino). Toca "
                + "Permitir en el diálogo del sistema y el movimiento se "
                + "completa. Copiar no "
                + "necesita ese permiso. Al mover o copiar verás un círculo "
                + "girando hasta que la acción termine.\n\n"
                + "• El primer recuadro con imagen de cada cuadrícula es un "
                + "relleno: no se puede abrir ni seleccionar, así el primer "
                + "álbum o foto real siempre responde al toque.\n\n"
                + "• Si mueves o copias a una carpeta que Android no deja "
                + "escribir por la vía normal (por ejemplo SECCIONES o un "
                + "video a Download), la app te pedirá autorización una sola "
                + "vez: elige «Autorizar todo» y concede el Almacenamiento "
                + "interno completo, así ya no se pide carpeta por carpeta "
                + "y el archivo llegará exacto al destino, sin crear álbumes "
                + "nuevos.\n\n"
                + "• Permisos (Ajustes → PERMISOS): da acceso completo a fotos "
                + "y videos (no solo a algunas). Al mover o eliminar, Android "
                + "pedirá tu confirmación manual en su diálogo.\n\n"
                + "• Los videos se reproducen con la app que elijas: al tocar uno, "
                + "Android pregunta qué reproductor usar y si quieres dejarlo por defecto.\n\n"
                + "• En el visor: desliza para cambiar de foto, pellizca o toca dos veces "
                + "para zoom, y toca una vez para ocultar los botones.");
        scroll.addView(tv);
        content.addView(scroll, match());
    }

    // ---------- Resultados (eliminar, selector) ----------
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        // v14: NO load() aquí. Si el usuario autorizó el permiso, Ops
        // reintenta mover/renombrar en segundo plano con el círculo
        // girando y avisa por su callback Done (que ya hace load() al
        // terminar); recargar de inmediato reconstruía la pantalla
        // "Seleccione el destino" detrás del spinner. Si canceló, el
        // callback también ya corrió y recargó.
        if (Ops.onActivityResult(this, req, res, data)) return;
        if (req == 42 && res == RESULT_OK) {
            selectMode = false;
            albumAction = null;
            selectedAlbums.clear();
            mediaAction = null;
            selectedItems.clear();
            Toast.makeText(this, "Eliminado(s) permanentemente",
                    Toast.LENGTH_SHORT).show();
            List<String> folders = pendingDeleteFolders;
            pendingDeleteFolders = null;
            load();
            // v34: si era un álbum, quitar también su carpeta vacía.
            if (folders != null && !folders.isEmpty())
                cleanupAlbumFolders(folders, true);
        } else if (req == 42) {
            pendingDeleteFolders = null;
            restoreTiles(); // canceló en el diálogo del sistema
        } else if (req == 43 && res == RESULT_OK) {
            Toast.makeText(this, "Archivos .trashed eliminados permanentemente",
                    Toast.LENGTH_LONG).show();
            load();
            if (mode == M_SETTINGS) showMode();
        } else if (req == 43) {
            Toast.makeText(this, "Limpieza cancelada; los .trashed siguen ahí",
                    Toast.LENGTH_LONG).show();
        } else if (req == 44) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                try {
                    int flags = data.getFlags()
                            & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    getContentResolver().takePersistableUriPermission(
                            data.getData(), flags);
                } catch (Exception ignored) {}
                cleanupAlbumFolders(pendingCleanupFolders(), false);
            } else {
                Toast.makeText(this, "La carpeta vacía sigue ahí; queda "
                        + "pendiente en Ajustes → LIMPIEZA",
                        Toast.LENGTH_LONG).show();
            }
        } else if (req == 11 && res != RESULT_OK && pendingNewAlbum != null) {
            String album = pendingNewAlbum;
            pendingNewAlbum = null;
            Toast.makeText(this, "Carpeta Pictures/" + album + " creada "
                    + "(vacía). Ábrela en tu gestor de archivos o mueve "
                    + "fotos a ella desde la Galería.",
                    Toast.LENGTH_LONG).show();
            load();
        } else if (req == 11 && res == RESULT_OK && data != null && pendingNewAlbum != null) {
            List<Uri> uris = pickedUris(data);
            String album = pendingNewAlbum;
            pendingNewAlbum = null;
            if (uris.isEmpty()) return;
            Toast.makeText(this, "Creando álbum \"" + album + "\"…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                int copied = 0;
                for (Uri u : uris) if (copyToAlbum(u, album)) copied++;
                int done = copied;
                runOnUiThread(() -> {
                    Toast.makeText(this, "Álbum \"" + album + "\" creado con "
                            + done + " elemento(s) en Pictures/" + album,
                            Toast.LENGTH_LONG).show();
                    mode = M_ALBUMS;
                    load();
                });
            }).start();
        } else if (req == 12 && res == RESULT_OK && data != null) {
            List<Uri> uris = pickedUris(data);
            if (!uris.isEmpty()) {
                List<Media.Item> fake = new ArrayList<>();
                for (Uri u : uris) fake.add(new Media.Item(u, "", "", "", 0, 0, 0, 0, 0,
                        false, getContentResolver().getType(u), ""));
                shareItems(fake, "Enviar a dispositivo cercano");
            }
        }
    }

    private List<Uri> pickedUris(Intent data) {
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++)
                uris.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData() != null) uris.add(data.getData());
        return uris;
    }

    /** Copia un elemento elegido a Pictures/<álbum> vía MediaStore. */
    private boolean copyToAlbum(Uri src, String album) {
        try {
            String mime = getContentResolver().getType(src);
            boolean video = mime != null && mime.startsWith("video");
            String name = null;
            try (Cursor c = getContentResolver().query(src,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) name = c.getString(0);
            }
            if (name != null) name = name.replaceAll("[/\\:*?\"<>|]", " ").trim();
            if (name == null || name.isEmpty()) name = "GaleriaLG_" + System.currentTimeMillis()
                    + (video ? ".mp4" : ".jpg");
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            if (mime != null) cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            // v34: fotos Y videos del álbum nuevo en Pictures/<álbum>
            // (antes los videos iban a Movies/<álbum> y en el gestor
            // no se veía un solo álbum completo).
            Ops.ensureAlbumFolder(this, "Pictures/" + album);
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Ops.guardPath(video, "Pictures/" + album));
            cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri collection = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            Uri dest = getContentResolver().insert(collection, cv);
            if (dest == null) return false;
            try (InputStream in = getContentResolver().openInputStream(src);
                 OutputStream out = getContentResolver().openOutputStream(dest)) {
                if (in == null || out == null) return false;
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            getContentResolver().update(dest, done, null, null);
            try {
                android.media.MediaScannerConnection.scanFile(this,
                        new String[]{"/storage/emulated/0/Pictures/"
                                + album + "/" + name},
                        new String[]{mime}, null);
            } catch (Exception ignored) {}
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** @return true si el retroceso se consumió dentro de la app. */
    private boolean handleBack() {
        if (popup != null && popup.isShowing()) { popup.dismiss(); return true; }
        if (drawerOverlay != null) { closeDrawer(); return true; }
        if (mode == M_DESTINATION) {
            // Cancelar destino: volver a la selección tal como estaba.
            destItems = null; destAction = null;
            mode = destReturnMode;
            pendingAnim = -1;
            showMode();
            return true;
        }
        if (mediaAction != null) { exitMediaSelection(); return true; }
        if (selectMode) { exitAlbumSelection(); return true; }
        if (mode != M_ALBUMS) { navigateTo(M_ALBUMS, false); return true; }
        return false; // solo en el inicio de Álbumes se sale de la app
    }

    @Override public void onBackPressed() {
        if (!handleBack()) super.onBackPressed();
    }
}
