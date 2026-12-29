package com.creepyaea.lggallery;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Operaciones compartidas entre la cuadrícula y el visor (v6):
 * diálogo Detalles estilo LG y
 * Mover / Copiar / Renombrar vía MediaStore con permisos del sistema.
 */
public final class Ops {
    private Ops() {}

    public static final int REQ_WRITE_RENAME = 72;
    public static final int REQ_DELETE_AFTER_COPY = 73; // v25: eliminar originales al mover
    public static final int REQ_SAF_TREE = 74; // v21 autorización de carpeta
    public static final int REQ_WRITE_ALBUM_RENAME = 75; // v23 renombrar álbum

    /** error: motivo real del primer fallo (en español), o null si no hubo. */
    public interface Done { void done(int ok, int fail, String error); }

    private static List<Media.Item> pendingItems;
    private static String pendingDestPath;
    private static String pendingNewName;
    private static Done pendingDone;

    private static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density);
    }

    // ---------- Círculo girando durante Mover/Copiar (v13) ----------
    private static AlertDialog progressDlg;
    private static TextView progressLabel;

    /**
     * Diálogo modal con círculo girando hasta que la operación termina.
     * v18: si ya estamos en el hilo UI se muestra SINCRÓNICAMENTE, antes
     * de cualquier llamada a MediaStore. Antes se encolaba con
     * runOnUiThread y, si la operación fallaba al instante, el error
     * llegaba antes de que el círculo se viera (el usuario reportó que
     * no aparecía ninguna animación al mover/copiar).
     */
    public static void showProgress(Activity a, String verb, int total) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            showProgressNow(a, verb, total);
        } else {
            a.runOnUiThread(() -> showProgressNow(a, verb, total));
        }
    }

    private static void showProgressNow(Activity a, String verb, int total) {
        try {
            hideProgress();
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setBackgroundColor(Color.WHITE);
            col.setPadding(dp(a, 32), dp(a, 28), dp(a, 32), dp(a, 24));
            ProgressBar spin = new ProgressBar(a);
            spin.setIndeterminate(true);
            spin.getIndeterminateDrawable().setColorFilter(
                    0xFF0FB5A3, android.graphics.PorterDuff.Mode.SRC_IN);
            col.addView(spin, new LinearLayout.LayoutParams(dp(a, 56), dp(a, 56)));
            progressLabel = new OutlineTextView(a);
            progressLabel.setTextColor(Color.BLACK);
            progressLabel.setTextSize(26);
            progressLabel.setGravity(Gravity.CENTER);
            progressLabel.setPadding(0, dp(a, 16), 0, 0);
            col.addView(progressLabel);
            progressDlg = new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                    .setView(col).setCancelable(false).create();
            updateProgress(verb, 0, total);
            if (!a.isFinishing() && !a.isDestroyed()) progressDlg.show(); Fonts.apply(progressDlg); // v31 rojo en recuadro blanco
        } catch (Throwable ignored) { progressDlg = null; progressLabel = null; }
    }

    public static void updateProgress(String verb, int doneCount, int total) {
        if (progressLabel == null) return;
        String txt = verb + "…"
                + (total > 1 ? "\n" + doneCount + " de " + total : "");
        progressLabel.post(() -> { if (progressLabel != null) progressLabel.setText(txt); });
    }

    public static void hideProgress() {
        if (progressDlg != null) {
            try { progressDlg.dismiss(); } catch (Exception ignored) {}
            progressDlg = null; progressLabel = null;
        }
    }

    // ---------- Detalles (exacto como la captura LG) ----------
    public static void showDetails(Activity a, Media.Item it) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Color.WHITE);
        col.setPadding(dp(a, 26), dp(a, 22), dp(a, 26), dp(a, 10));

        TextView title = new OutlineTextView(a);
        title.setText("Detalles");
        title.setTextColor(Color.BLACK);
        title.setTextSize(34);
        title.setTypeface(Fonts.bold(a));
        col.addView(title);

        String name = it.name == null ? "" : it.name;
        String base = name;
        int dot = name.lastIndexOf('.');
        if (dot > 0) base = name.substring(0, dot);
        String date = new SimpleDateFormat("d/M/yy h:mm a", Locale.US)
                .format(new Date(it.dateTaken));
        StringBuilder sb = new StringBuilder();
        sb.append("\nTítulo : ").append(base);
        sb.append("\nDía y hora : ").append(date);
        sb.append("\nTipo : ").append(it.mime == null ? "—" : it.mime);
        if (it.video) {
            long s = it.duration / 1000;
            sb.append("\nDuración : ").append(String.format(Locale.US, "%02d:%02d", s / 60, s % 60));
        }
        sb.append("\nResolución : ")
          .append(it.width > 0 ? it.width + "x" + it.height : "—");
        sb.append("\nTamaño : ").append(fmtSizeLg(it.size));
        String rel = it.relativePath == null ? "" : it.relativePath;
        if (!rel.isEmpty() && !rel.endsWith("/")) rel += "/";
        sb.append("\nRuta : /storage/emulated/0/").append(rel).append(name);

        TextView body = new OutlineTextView(a);
        body.setText(sb.toString());
        body.setTextColor(Color.BLACK);
        body.setTextSize(26);
        body.setLineSpacing(0, 1.25f);
        col.addView(body);

        AlertDialog dlg = new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                .setView(col).create();
        TextView ok = new OutlineTextView(a);
        ok.setText("OK");
        ok.setTextColor(MainActivity.SLATE);
        ok.setTextSize(26);
        ok.setTypeface(Fonts.bold(a));
        ok.setGravity(Gravity.END);
        ok.setPadding(dp(a, 16), dp(a, 14), dp(a, 6), dp(a, 10));
        ok.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        col.addView(ok, lp);
        dlg.show(); Fonts.apply(dlg); // v31 rojo en recuadro blanco
    }

    private static String fmtSizeLg(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return Math.round(bytes / 1024.0) + " KB";
        double mb = bytes / (1024.0 * 1024.0);
        if (mb >= 10) return Math.round(mb) + " MB";
        return String.format(Locale.US, "%.1f MB", mb);
    }

    /**
     * v20 DESTINO EXACTO (pedido del usuario): mover/copiar va SOLO al
     * álbum elegido; nunca se remapea a Pictures/<álbum> ni
     * Movies/<álbum> creando álbumes gemelos nuevos. (La fusión de
     * gemelos preexistentes en pantalla se conserva, Media.twinKey.)
     *
     * Primarias permitidas por colección: Fotos DCIM/Pictures/Download;
     * Videos DCIM/Movies/Pictures (NO Download). Si el destino exacto
     * no está permitido para el tipo (video->Download, foto->Movies/X,
     * rutas Android/media/...), se intenta insertar por la colección
     * MediaStore.Files con la RELATIVE_PATH exacta; si Android lo
     * rechaza, el original queda intacto y se reporta en español,
     * sin crear ningún álbum alternativo.
     */
    static String destPathFor(Media.Item it, String destPath) {
        return exactPath(destPath);
    }

    /** Ruta destino saneada, SIN remapeo: el destino es el elegido. */
    public static String exactPath(String destPath) {
        String d = destPath == null ? "" : destPath.replace('\\', '/').trim();
        java.util.List<String> segs = new java.util.ArrayList<>();
        for (String seg : d.split("/")) {
            String t = seg.trim();
            if (t.isEmpty() || t.equals(".") || t.equals("..")) continue;
            segs.add(sanitizeSegment(t));
        }
        if (segs.isEmpty()) return "Pictures";
        String primary = canonicalPrimary(segs.get(0));
        if (primary != null) segs.set(0, primary);
        return String.join("/", segs);
    }

    /** Compatibilidad: ya no remapea, solo sanea el destino exacto. */
    public static String guardPath(boolean video, String destPath) {
        return exactPath(destPath);
    }

    /** true si la colección del tipo acepta esa ruta destino. */
    static boolean allowedForType(boolean video, String destPath) {
        String primary = canonicalPrimary(destPath.split("/")[0]);
        if (primary == null) return false;
        return video
                ? (primary.equals("DCIM") || primary.equals("Movies")
                        || primary.equals("Pictures"))
                : (primary.equals("DCIM") || primary.equals("Pictures")
                        || primary.equals("Download"));
    }

    /** Mensaje claro cuando Android rechaza el destino exacto. */
    static String notAllowedMsg(Media.Item it, String destPath) {
        String carpeta = destPath.split("/")[0];
        return "Android no permite guardar " + (it.video ? "videos" : "fotos")
                + " en la carpeta " + carpeta + " (" + destPath + "). "
                + "Elige otro álbum destino. No se creó ningún álbum nuevo "
                + "y el original quedó intacto: " + safeName(it);
    }

    private static String canonicalPrimary(String seg) {
        if (seg.equalsIgnoreCase("Pictures")) return "Pictures";
        if (seg.equalsIgnoreCase("Movies")) return "Movies";
        if (seg.equalsIgnoreCase("DCIM")) return "DCIM";
        if (seg.equalsIgnoreCase("Download")) return "Download";
        return null;
    }

    /** Segmento de carpeta sin caracteres que MediaStore rechaza. */
    private static String sanitizeSegment(String seg) {
        String t = seg.replaceAll("[\\/:*?\"<>|\u0000-\u001F]", " ").trim();
        while (t.endsWith(".") || t.endsWith(" "))
            t = t.substring(0, t.length() - 1).trim();
        return t.isEmpty() ? "Álbum" : t;
    }

    /** Nombre de archivo sin separadores de ruta ni caracteres inválidos. */
    private static String sanitizeDisplayName(String name, boolean video) {
        String n = name == null ? "" : name.replace('\\', '/');
        int slash = n.lastIndexOf('/');
        if (slash >= 0) n = n.substring(slash + 1);
        n = n.replaceAll("[/:*?\"<>|\u0000-\u001F]", " ").trim();
        while (n.endsWith(".") || n.endsWith(" "))
            n = n.substring(0, n.length() - 1).trim();
        if (n.isEmpty() || n.equals(".") || n.equals(".."))
            n = "Galeria_" + System.currentTimeMillis() + (video ? ".mp4" : ".jpg");
        return n;
    }

    /**
     * MIME válido para la colección destino, o null para omitirlo y
     * que MediaStore lo deduzca de la extensión. Un MIME que no
     * corresponde al tipo (o desconocido) hace que insert() lance
     * IllegalArgumentException.
     */
    private static String validMime(Media.Item it, String displayName) {
        String want = it.video ? "video/" : "image/";
        String mime = it.mime == null ? null : it.mime.trim().toLowerCase(Locale.US);
        if (mime != null && mime.startsWith(want) && !mime.contains("*")
                && !mime.contains(" ")) return mime;
        int dot = displayName.lastIndexOf('.');
        if (dot > 0 && dot < displayName.length() - 1) {
            String ext = displayName.substring(dot + 1).toLowerCase(Locale.US);
            String byExt = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (byExt != null && byExt.startsWith(want)) return byExt;
        }
        return null;
    }

    /** Nombre seguro: en Download DISPLAY_NAME puede venir nulo y
     *  String.join con un nulo lanzaba NullPointerException en el hilo
     *  de copia, cerrando la app al mover desde Download (v30). */
    static String safeName(Media.Item it) {
        return it == null || it.name == null || it.name.trim().isEmpty()
                ? "archivo sin nombre" : it.name;
    }

    private static String errText(Throwable e) {
        String m = e.getMessage();
        String tipo = e.getClass().getSimpleName();
        if (e instanceof SecurityException)
            return "Android no dio permiso para modificar el archivo (" + tipo
                    + (m != null ? ": " + m : "") + ")";
        return tipo + (m != null && !m.isEmpty() ? ": " + m : "");
    }

    // ---------- Copiar ----------
    /** Como Done, pero dice EXACTAMENTE qué elementos sí se copiaron. */
    public interface CopyDone {
        void done(List<Media.Item> copied, int fail, String error);
    }

    public static void copyItems(Activity a, List<Media.Item> items, String destPath, Done done) {
        copyItemsDetailed(a, items, destPath,
                (copied, fail, error) -> done.done(copied.size(), fail, error));
    }

    public static void copyItemsDetailed(Activity a, List<Media.Item> items,
                                         String destPath, CopyDone done) {
        copyItemsDetailed(a, items, destPath, "Copiando", done);
    }

    public static void copyItemsDetailed(Activity a, List<Media.Item> items,
                                         String destPath, String verb, CopyDone done) {
        String dest = exactPath(destPath);
        // v21: destino exacto cuya primaria MediaStore no acepta para
        // el tipo (foto/video a SECCIONES/..., video a Download,
        // foto a Movies/X) va por SAF: autorización de carpeta una
        // sola vez y escritura exacta ahí, sin álbumes gemelos.
        boolean needsSaf = false;
        for (Media.Item it : items)
            if (!allowedForType(it.video, dest)) { needsSaf = true; break; }
        Uri grant = needsSaf ? findCoveringGrant(a, dest) : null;
        if (needsSaf && grant == null) {
            pendingSafItems = new ArrayList<>(items);
            pendingSafDest = dest;
            pendingSafVerb = verb;
            pendingSafDone = done;
            hideProgress();
            askSafGrant(a, dest);
            return;
        }
        runCopy(a, items, dest, verb, grant, done);
    }

    private static void runCopy(Activity a, List<Media.Item> items, String dest,
                                String verb, Uri safTree, CopyDone done) {
        showProgress(a, verb, items.size());
        new Thread(() -> {
          try {
            // v34: la carpeta destino debe existir FÍSICAMENTE (no solo
            // como RELATIVE_PATH de MediaStore) para verse en gestores
            // de archivos; también se quita un .nomedia si lo hubiera.
            ensureAlbumFolder(a, dest);
            List<Media.Item> copied = new ArrayList<>();
            List<String> failedNames = new ArrayList<>();
            int fail = 0, n = 0;
            String[] firstErr = {null};
            for (Media.Item it : items) {
                String err;
                try {
                    if (it == null || it.uri == null) {
                        err = "elemento sin ruta válida en Download u otra carpeta";
                    } else if (allowedForType(it.video, dest)) {
                        err = copyOne(a, it, dest);
                    } else if (safTree != null) {
                        err = copyOneSaf(a, it, dest, safTree);
                    } else {
                        err = "No autorizaste la carpeta " + dest
                                + "; el original quedó intacto: " + safeName(it);
                    }
                } catch (Throwable t) {
                    // Nunca cerrar la app: el motivo va en el diálogo.
                    err = errText(t) + " [destino: " + dest + "]";
                }
                if (err == null) copied.add(it);
                else { fail++; failedNames.add(safeName(it));
                    if (firstErr[0] == null) firstErr[0] = err; }
                updateProgress(verb, ++n, items.size());
            }
            int f = fail;
            String errOut = firstErr[0];
            if (f > 1 && errOut != null)
                errOut = errOut + "\nNo se pudieron completar (" + f + "): "
                        + String.join(", ", failedNames);
            final String errFinal = errOut;
            a.runOnUiThread(() -> {
                hideProgress();
                try { done.done(copied, f, errFinal); }
                catch (Throwable t) { toastResult(a, verb, copied.size(), Math.max(f,1), errText(t)); }
            });
          } catch (Throwable t) {
            a.runOnUiThread(() -> {
                hideProgress();
                try { done.done(new ArrayList<>(), items.size(), errText(t)); }
                catch (Throwable ignored) { toastResult(a, verb, 0, items.size(), errText(t)); }
            });
          }
        }).start();
    }

    // ---------- SAF: autorización de carpeta destino (v21) ----------
    private static List<Media.Item> pendingSafItems;
    private static String pendingSafDest;
    private static String pendingSafVerb;
    private static CopyDone pendingSafDone;
    // v23: renombrar archivo/álbum también puede continuar por SAF.
    private static Media.Item pendingSafRenameItem;
    private static String pendingSafRenameName;
    private static Done pendingSafRenameDone;
    private static Media.Album pendingSafAlbum;
    private static boolean safAlbumReasked;
    private static String pendingSafAlbumName;
    private static Done pendingSafAlbumDone;

    /**
     * Explicación en español y selector de carpeta de Android.
     * v22: una sola autorización para TODO el almacenamiento interno
     * cubre cualquier destino (Download, SECCIONES, etc.) y ya no se
     * pide carpeta por carpeta en el gestor de Xiaomi. También se
     * puede autorizar solo la carpeta destino, como en v21.
     */
    private static void askSafGrant(Activity a, String dest) {
        String carpeta = dest.split("/")[0];
        new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                .setTitle("Autorizar carpeta")
                .setMessage("Android pide tu autorización para escribir en la "
                        + "carpeta " + carpeta + " (" + dest + ").\n\n"
                        + "Recomendado: autoriza \u00abAlmacenamiento interno\u00bb "
                        + "una sola vez y ya no se te pedirá carpeta por carpeta: "
                        + "servirá para Download, " + carpeta + " y cualquier "
                        + "otro destino. En el selector toca la carpeta principal "
                        + "del almacenamiento y \u00abUsar esta carpeta\u00bb / Permitir.\n\n"
                        + "Si prefieres, autoriza solo la carpeta " + carpeta + ".")
                .setNegativeButton("Cancelar", (d, w) -> finishSaf(a, null))
                .setNeutralButton("Solo " + carpeta,
                        (d, w) -> launchSafPicker(a, dest, false))
                .setPositiveButton("Autorizar todo",
                        (d, w) -> launchSafPicker(a, dest, true))
                .setCancelable(false)
                .show();
    }

    private static void launchSafPicker(Activity a, String dest, boolean root) {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try {
                // v22: raíz "primary:" para una autorización que cubre
                // todo (incl. Download, cuya carpeta a veces no se
                // puede elegir directo en Xiaomi); o la carpeta destino.
                String docId = root ? "primary:" : "primary:" + dest;
                Uri tree = DocumentsContract.buildTreeDocumentUri(
                        "com.android.externalstorage.documents", docId);
                i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                        DocumentsContract.buildDocumentUriUsingTree(tree, docId));
            } catch (Exception ignored) {}
            a.startActivityForResult(i, REQ_SAF_TREE);
        } catch (Exception e) {
            finishSaf(a, null);
        }
    }

    /** Continúa la operación pendiente con la carpeta autorizada (o sin ella). */
    private static void finishSaf(Activity a, Uri tree) {
        if (pendingSafRenameItem != null) {
            Media.Item it = pendingSafRenameItem;
            String newName = pendingSafRenameName;
            Done done = pendingSafRenameDone;
            pendingSafRenameItem = null; pendingSafRenameName = null;
            pendingSafRenameDone = null; pendingSafDest = null;
            if (done == null) return;
            if (tree == null) {
                done.done(0, 1, "no autorizaste la carpeta para renombrar "
                        + it.name + "; el nombre quedó igual");
                return;
            }
            runSafFileRename(a, it, newName, tree, done);
            return;
        }
        if (pendingSafAlbum != null) {
            Media.Album album = pendingSafAlbum;
            String newName = pendingSafAlbumName;
            Done done = pendingSafAlbumDone;
            pendingSafAlbum = null; pendingSafAlbumName = null;
            pendingSafAlbumDone = null; pendingSafDest = null;
            if (done == null) return;
            if (tree == null) {
                safAlbumReasked = false;
                done.done(0, album.count, "no autorizaste la carpeta para "
                        + "renombrar el álbum " + album.name
                        + "; el álbum quedó igual");
                return;
            }
            // Autorizar la carpeta del álbum no basta para renombrarla:
            // hace falta su carpeta padre o todo el almacenamiento.
            boolean cantRename = false;
            String reaskDest = null;
            for (java.util.Map.Entry<String, List<Media.Item>> e
                    : albumFolders(album).entrySet()) {
                if (folderNeedsSaf(e.getKey(), e.getValue(), newName)
                        && !coversParent(tree, e.getKey())
                        && findGrantForParent(a, parentOf(e.getKey())) == null) {
                    cantRename = true;
                    String parent = parentOf(e.getKey());
                    reaskDest = parent.isEmpty() ? e.getKey() : parent;
                    break;
                }
            }
            if (cantRename && !safAlbumReasked) {
                safAlbumReasked = true;
                pendingSafAlbum = album;
                pendingSafAlbumName = newName;
                pendingSafAlbumDone = done;
                pendingSafDest = reaskDest;
                final String dest2 = reaskDest;
                new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                        .setTitle("Autorizar carpeta")
                        .setMessage("Para renombrar el álbum hace falta "
                                + "autorizar su carpeta principal. Toca "
                                + "\u00abAutorizar todo\u00bb y concede "
                                + "\u00abAlmacenamiento interno\u00bb una "
                                + "sola vez.")
                        .setNegativeButton("Cancelar",
                                (d, w) -> finishSaf(a, null))
                        .setPositiveButton("Autorizar todo",
                                (d, w) -> launchSafPicker(a, dest2, true))
                        .setCancelable(false)
                        .show();
                return;
            }
            safAlbumReasked = false;
            runAlbumRename(a, album, newName, tree, done, true);
            return;
        }
        List<Media.Item> items = pendingSafItems;
        String dest = pendingSafDest, verb = pendingSafVerb;
        CopyDone done = pendingSafDone;
        pendingSafItems = null; pendingSafDest = null;
        pendingSafVerb = null; pendingSafDone = null;
        if (items == null || done == null) return;
        runCopy(a, items, dest, verb, tree, done);
    }

    /** Ruta primaria de un árbol SAF ("primary:SECCIONES/X" -> "SECCIONES/X"). */
    private static String treePath(Uri tree) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(tree);
            if (docId != null && docId.startsWith("primary:"))
                return docId.substring("primary:".length());
        } catch (Exception ignored) {}
        return null;
    }

    /** true si la carpeta autorizada es el destino o una carpeta padre. */
    private static boolean coversDest(String grantedPath, String dest) {
        if (grantedPath == null) return false;
        String g = grantedPath.replace('\\', '/');
        while (g.startsWith("/")) g = g.substring(1);
        while (g.endsWith("/")) g = g.substring(0, g.length() - 1);
        if (g.isEmpty()) return true; // raíz del almacenamiento
        return dest.equalsIgnoreCase(g)
                || dest.toLowerCase(Locale.US)
                        .startsWith(g.toLowerCase(Locale.US) + "/");
    }

    /** Autorización guardada que cubre el destino (la más específica). */
    private static Uri findCoveringGrant(Activity a, String dest) {
        Uri best = null;
        int bestLen = -1;
        try {
            for (android.content.UriPermission perm
                    : a.getContentResolver().getPersistedUriPermissions()) {
                if (!perm.isWritePermission()) continue;
                String path = treePath(perm.getUri());
                if (coversDest(path, dest) && path.length() > bestLen) {
                    best = perm.getUri();
                    bestLen = path.length();
                }
            }
        } catch (Exception ignored) {}
        return best;
    }

    /** Segmentos que faltan desde la carpeta autorizada hasta el destino. */
    private static List<String> remainingSegments(Uri tree, String dest) {
        List<String> out = new ArrayList<>();
        String granted = treePath(tree);
        String[] destSegs = dest.split("/");
        int skip = 0;
        if (granted != null && !granted.isEmpty()) {
            String[] gSegs = granted.split("/");
            if (coversDest(granted, dest)) skip = gSegs.length;
        }
        for (int i = skip; i < destSegs.length; i++)
            if (!destSegs[i].isEmpty()) out.add(destSegs[i]);
        return out;
    }

    /** Busca/crea subcarpetas dentro del árbol autorizado. */
    private static Uri resolveSafFolder(Activity a, Uri tree, String dest)
            throws Exception {
        String docId = DocumentsContract.getTreeDocumentId(tree);
        Uri folder = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        for (String seg : remainingSegments(tree, dest)) {
            Uri child = findSafChild(a, tree, docId, seg, true);
            if (child == null) {
                child = DocumentsContract.createDocument(
                        a.getContentResolver(), folder,
                        DocumentsContract.Document.MIME_TYPE_DIR, seg);
                if (child == null)
                    throw new java.io.IOException(
                            "no se pudo crear la carpeta " + seg);
            }
            folder = child;
            docId = DocumentsContract.getDocumentId(child);
        }
        return folder;
    }

    private static Uri findSafChild(Activity a, Uri tree, String parentDocId,
                                    String name, boolean dir) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(
                tree, parentDocId);
        try (Cursor c = a.getContentResolver().query(children, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                String n = c.getString(1), mime = c.getString(2);
                boolean isDir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                if (name.equalsIgnoreCase(n) && isDir == dir)
                    return DocumentsContract.buildDocumentUriUsingTree(
                            tree, c.getString(0));
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** @return null si copió exacto vía SAF; si no, el motivo real. */
    private static String copyOneSaf(Activity a, Media.Item it, String dest,
                                     Uri tree) {
        Uri doc = null;
        try {
            Uri folder = resolveSafFolder(a, tree, dest);
            String folderDocId = DocumentsContract.getDocumentId(folder);
            String name = sanitizeDisplayName(it.name, it.video);
            String base = name, ext = "";
            int dot = name.lastIndexOf('.');
            if (dot > 0) { base = name.substring(0, dot); ext = name.substring(dot); }
            String candidate = name;
            for (int i = 1; i < 100
                    && findSafChild(a, tree, folderDocId, candidate, false) != null; i++)
                candidate = base + " (" + i + ")" + ext;
            String mime = validMime(it, candidate);
            if (mime == null) mime = it.video ? "video/mp4" : "image/jpeg";
            doc = DocumentsContract.createDocument(
                    a.getContentResolver(), folder, mime, candidate);
            if (doc == null)
                return "Android no creó el archivo en " + dest;
            long copied = 0;
            try (InputStream in = a.getContentResolver().openInputStream(it.uri);
                 OutputStream out = a.getContentResolver().openOutputStream(doc)) {
                if (in == null) throw new java.io.IOException("no se pudo leer el original");
                if (out == null) throw new java.io.IOException("no se pudo escribir la copia");
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); copied += n; }
                out.flush();
            }
            if (copied == 0 && it.size > 0)
                throw new java.io.IOException("la copia quedó vacía (0 bytes)");
            if (it.size > 0 && copied != it.size)
                throw new java.io.IOException("la copia quedó incompleta ("
                        + copied + " de " + it.size + " bytes)");
            // Que aparezca en la galería/álbum sin esperar al escáner.
            String finalName = candidate;
            try (Cursor c = a.getContentResolver().query(doc, new String[]{
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null)) {
                if (c != null && c.moveToFirst() && c.getString(0) != null)
                    finalName = c.getString(0);
            } catch (Exception ignored) {}
            try {
                android.media.MediaScannerConnection.scanFile(a,
                        new String[]{"/storage/emulated/0/" + dest + "/" + finalName},
                        new String[]{mime}, null);
            } catch (Exception ignored) {}
            return null;
        } catch (Throwable e) {
            if (doc != null) {
                try { DocumentsContract.deleteDocument(a.getContentResolver(), doc); }
                catch (Exception ignored) {}
            }
            return errText(e) + " [destino: " + dest + "]";
        }
    }

    /** @return null si copió bien; si no, el motivo real del fallo. */
    private static String copyOne(Activity a, Media.Item it, String destPath) {
        // v20: destino EXACTO, sin remapeo a álbumes gemelos.
        destPath = exactPath(destPath);
        boolean exactViaFiles = !allowedForType(it.video, destPath);
        Uri dest = null;
        try {
            String name = dedupeName(a, it, destPath);
            // v18: inserción MÍNIMA y validada. Solo DISPLAY_NAME
            // saneado, MIME válido para el tipo (u omitido),
            // RELATIVE_PATH saneado sin diagonal final e IS_PENDING.
            // Nada de WIDTH/HEIGHT/DURATION/DATE_TAKEN en el insert:
            // son metadatos extraídos que MediaStore puede rechazar
            // con IllegalArgumentException según el fabricante.
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            String mime = validMime(it, name);
            if (mime != null) cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, destPath);
            cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
            // Destino permitido: colección del tipo. Destino exacto no
            // permitido (video->Download, foto->Movies/X): intento por
            // la colección Files con la RELATIVE_PATH exacta; si
            // Android lo rechaza, se reporta sin crear álbum alternativo.
            Uri collection = exactViaFiles
                    ? MediaStore.Files.getContentUri("external")
                    : it.video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            try {
                dest = a.getContentResolver().insert(collection, cv);
            } catch (IllegalArgumentException iae) {
                if (exactViaFiles) return notAllowedMsg(it, destPath);
                throw iae;
            }
            if (dest == null) {
                if (exactViaFiles) return notAllowedMsg(it, destPath);
                return "MediaStore no creó el archivo en " + destPath;
            }
            long copied = 0;
            try (InputStream in = a.getContentResolver().openInputStream(it.uri);
                 OutputStream out = a.getContentResolver().openOutputStream(dest)) {
                if (in == null) throw new java.io.IOException("no se pudo leer el original");
                if (out == null) throw new java.io.IOException("no se pudo escribir la copia");
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); copied += n; }
                out.flush();
            }
            if (copied == 0 && it.size > 0)
                throw new java.io.IOException("la copia quedó vacía (0 bytes)");
            if (it.size > 0 && copied != it.size)
                throw new java.io.IOException("la copia quedó incompleta ("
                        + copied + " de " + it.size + " bytes)");
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (a.getContentResolver().update(dest, done, null, null) == 0) {
                if (exactViaFiles) throw new IllegalArgumentException(
                        "no se pudo publicar en el destino exacto");
                throw new java.io.IOException("no se pudo publicar la copia en " + destPath);
            }
            // Fecha original: actualización aparte y NO fatal. Si el
            // fabricante la rechaza, la copia ya quedó hecha.
            if (it.dateTaken > 0) {
                try {
                    ContentValues dt = new ContentValues();
                    dt.put(MediaStore.MediaColumns.DATE_TAKEN, it.dateTaken);
                    a.getContentResolver().update(dest, dt, null, null);
                } catch (Exception ignored) {}
            }
            return null;
        } catch (Throwable e) {
            // No dejar filas IS_PENDING huérfanas invisibles.
            if (dest != null) {
                try { a.getContentResolver().delete(dest, null, null); }
                catch (Exception ignored) {}
            }
            if (exactViaFiles && e instanceof IllegalArgumentException)
                return notAllowedMsg(it, destPath);
            return errText(e) + " [destino: " + destPath + "]";
        }
    }

    /** Nombre sin choque en el destino: "foto (1).jpg", "foto (2).jpg"… */
    private static String dedupeName(Activity a, Media.Item it, String destPath) {
        String name = sanitizeDisplayName(it.name, it.video);
        Uri collection = it.video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String base = name, ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) { base = name.substring(0, dot); ext = name.substring(dot); }
        String candidate = name;
        for (int i = 1; i < 100; i++) {
            boolean exists = false;
            try (Cursor c = a.getContentResolver().query(collection,
                    new String[]{MediaStore.MediaColumns._ID},
                    "(" + MediaStore.MediaColumns.RELATIVE_PATH + "=? OR "
                            + MediaStore.MediaColumns.RELATIVE_PATH + "=?) AND "
                            + MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                    new String[]{destPath, destPath + "/", candidate}, null)) {
                exists = c != null && c.moveToFirst();
            } catch (Exception ignored) {}
            if (!exists) return candidate;
            candidate = base + " (" + i + ")" + ext;
        }
        return candidate;
    }

    // ---------- Mover (v15: copiar + eliminar original) ----------
    /**
     * Mover ya NO actualiza RELATIVE_PATH: eso fallaba según la carpeta
     * origen/destino (DCIM, Download, WhatsApp, SD, archivos de otras
     * apps) y por eso unas fotos sí y otras no, y los videos no llegaban.
     * Ahora Mover = copiar al destino (inserción MediaStore, colección
     * correcta por tipo) y después eliminar los originales con UN solo
     * diálogo de consentimiento en lote de Android. Si la copia de un
     * elemento falla, su original NO se elimina.
     */
    public static void moveItems(Activity a, List<Media.Item> items, String destPath, Done done) {
        if (items == null || items.isEmpty()) { done.done(0, 0, null); return; }
        List<Media.Item> todo = new ArrayList<>();
        int already = 0;
        for (Media.Item it : items) {
            if (samePath(it.relativePath, destPathFor(it, destPath))) already++;
            else todo.add(it);
        }
        if (todo.isEmpty()) { done.done(already, 0, null); return; }
        final int alreadyCount = already;
        copyItemsDetailed(a, todo, destPath, "Moviendo", (copied, copyFail, copyErr) -> {
            if (copied.isEmpty()) { done.done(alreadyCount, copyFail, copyErr); return; }
            // Solo se eliminan originales cuya copia sí se verificó.
            pendingItems = copied;
            pendingDone = (delOk, delFail, delErr) -> done.done(
                    alreadyCount + delOk,
                    copyFail + delFail,
                    delErr != null ? delErr : copyErr);
            askDeleteOriginals(a, copied);
        });
    }

    /**
     * Explicación breve (una vez) + diálogo de consentimiento de Android.
     * v25: los originales se ELIMINAN con createDeleteRequest. Antes se
     * mandaban a la papelera del sistema y el diálogo del
     * sistema decía «mover a la papelera», mensaje falso al mover: la
     * copia ya está en el destino y lo que falta es quitar el original.
     * Aplica a todo Mover (cuadrícula, visor y destino SAF), porque
     * todos pasan por moveItems(). Desde v33 Borrar normal también
     * elimina permanentemente: nada va a la papelera.
     */
    private static void askDeleteOriginals(Activity a, List<Media.Item> copied) {
        Runnable launch = () -> {
            List<Uri> uris = new ArrayList<>();
            for (Media.Item it : copied)
                if (it != null && it.uri != null && !uris.contains(it.uri)) uris.add(it.uri);
            if (uris.isEmpty()) {
                List<Media.Item> it2 = pendingItems; Done d = pendingDone;
                pendingItems = null; pendingDone = null;
                if (d != null) d.done(0, copied.size(),
                        "se copió al destino pero los originales no tienen ruta válida; quedan duplicados");
                return;
            }
            try {
                PendingIntent pi = MediaStore.createDeleteRequest(
                        a.getContentResolver(), uris);
                a.startIntentSenderForResult(pi.getIntentSender(),
                        REQ_DELETE_AFTER_COPY, null, 0, 0, 0);
            } catch (Throwable e) {
                List<Media.Item> it2 = pendingItems; Done d = pendingDone;
                pendingItems = null; pendingDone = null;
                if (d != null) d.done(0, it2 == null ? copied.size() : it2.size(),
                        "se copió al destino pero no se pudo pedir el permiso "
                        + "de Android para eliminar los originales: " + errText(e)
                        + "; quedan duplicados");
            }
        };
        boolean explained = MainActivity.prefs(a)
                .getBoolean("moveDeleteConsentExplained", false);
        if (explained) { launch.run(); return; }
        new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                .setTitle("Completar el movimiento")
                .setMessage("Las copias ya están en el álbum destino. "
                        + "Android te pedirá confirmar la eliminación de "
                        + "los originales para completar el movimiento "
                        + "(no van a la papelera). Toca Permitir en el "
                        + "diálogo siguiente.")
                .setNegativeButton("Cancelar", (d, w) -> {
                    List<Media.Item> it2 = pendingItems; Done dn = pendingDone;
                    pendingItems = null; pendingDone = null;
                    if (dn != null) dn.done(0, it2 == null ? copied.size() : it2.size(),
                            "se copió al destino pero cancelaste eliminar los "
                            + "originales; quedan duplicados");
                })
                .setPositiveButton("Continuar", (d, w) -> {
                    MainActivity.prefs(a).edit()
                            .putBoolean("moveDeleteConsentExplained", true).apply();
                    launch.run();
                })
                .setCancelable(false)
                .show();
    }

    private static boolean samePath(String a, String b) {
        if (a == null || b == null) return false;
        String x = a.replace('\\', '/').trim();
        String y = b.replace('\\', '/').trim();
        while (x.endsWith("/")) x = x.substring(0, x.length() - 1);
        while (y.endsWith("/")) y = y.substring(0, y.length() - 1);
        return x.equalsIgnoreCase(y);
    }

    // ---------- Renombrar (v23) ----------
    /** Nombre válido para archivo/álbum; null si está bien, si no el motivo. */
    public static String validateName(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "Escribe un nombre";
        String n = raw.trim();
        if (n.equals(".") || n.equals(".."))
            return "Ese nombre no es válido";
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if ("/\\:*?\"<>|".indexOf(c) >= 0 || c < 0x20)
                return "El nombre no puede llevar / \\ : * ? \" < > |";
        }
        if (n.endsWith("."))
            return "El nombre no puede terminar en punto";
        return null;
    }

    private static String baseName(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String extensionOf(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot) : "";
    }

    /** Carpeta del elemento sin diagonal final ("Pictures/X"). */
    private static String folderOf(Media.Item it) {
        String rel = it.relativePath == null ? "" : it.relativePath.replace('\\', '/').trim();
        while (rel.startsWith("/")) rel = rel.substring(1);
        while (rel.endsWith("/")) rel = rel.substring(0, rel.length() - 1);
        return rel;
    }

    /**
     * Diálogo "Renombrar" como el de "Nuevo álbum": blanco, campo con el
     * nombre actual seleccionado y borde turquesa, CANCELAR / GUARDAR
     * pizarra en mayúsculas. Si el nombre no es válido o ya existe, el
     * diálogo se queda abierto con el aviso.
     */
    private interface RenamePicked { String picked(String name); } // null=ok

    private static void showRenameDialog(Activity a, String initial,
                                         RenamePicked onSave) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Color.WHITE);
        col.setPadding(dp(a, 26), dp(a, 22), dp(a, 26), dp(a, 10));

        TextView titleTv = new OutlineTextView(a);
        titleTv.setText("Renombrar");
        titleTv.setTextColor(Color.BLACK);
        titleTv.setTextSize(34);
        titleTv.setTypeface(Fonts.bold(a));
        col.addView(titleTv);

        EditText input = new EditText(a);
        input.setSingleLine(true);
        input.setTextSize(30);
        input.setTextColor(Color.BLACK);
        GradientDrawable border = new GradientDrawable();
        border.setColor(Color.WHITE);
        border.setStroke(dp(a, 2), 0xFF12B5A5); // turquesa de la captura LG
        border.setCornerRadius(dp(a, 3));
        input.setBackground(border);
        input.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        input.setText(initial);
        input.setSelectAllOnFocus(true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(a, 22);
        col.addView(input, ilp);

        AlertDialog dlg = new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                .setView(col).create();

        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        btns.addView(slateCaps(a, "CANCELAR", v -> dlg.dismiss()));
        btns.addView(slateCaps(a, "GUARDAR", v -> {
            String err = onSave.picked(input.getText().toString());
            if (err != null) {
                Toast.makeText(a, err, Toast.LENGTH_LONG).show();
                return; // se queda abierto para corregir
            }
            dlg.dismiss();
        }));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(a, 14);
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

    private static TextView slateCaps(Activity a, String t,
                                      android.view.View.OnClickListener l) {
        TextView b = new OutlineTextView(a);
        b.setText(t);
        b.setTextColor(MainActivity.SLATE);
        b.setTextSize(25);
        b.setTypeface(Fonts.bold(a));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        b.setOnClickListener(l);
        return b;
    }

    /** true si ya hay un archivo con ese nombre en la misma carpeta. */
    private static boolean nameExistsInFolder(Activity a, Media.Item it,
                                              String newName) {
        String folder = folderOf(it);
        Uri[] collections = {MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI};
        for (Uri collection : collections) {
            try (Cursor c = a.getContentResolver().query(collection,
                    new String[]{MediaStore.MediaColumns._ID},
                    "(" + MediaStore.MediaColumns.RELATIVE_PATH + "=? OR "
                            + MediaStore.MediaColumns.RELATIVE_PATH + "=?) AND "
                            + MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                    new String[]{folder, folder + "/", newName}, null)) {
                if (c != null && c.moveToFirst()) return true;
            } catch (Exception ignored) {}
        }
        return false;
    }

    /** Renombrar una foto/video (presión larga, selección y visor). */
    public static void renameItem(Activity a, Media.Item it, Done done) {
        String ext = extensionOf(it.name);
        showRenameDialog(a, baseName(it.name), raw -> {
            String err = validateName(raw);
            if (err != null) return err;
            String n = raw.trim();
            if (!ext.isEmpty() && n.toLowerCase(Locale.US)
                    .endsWith(ext.toLowerCase(Locale.US)))
                n = n.substring(0, n.length() - ext.length()).trim();
            err = validateName(n);
            if (err != null) return err;
            String newName = n + ext; // se conserva la extensión
            if (newName.equals(it.name)) return "Es el mismo nombre";
            if (nameExistsInFolder(a, it, newName))
                return "Ya existe un archivo con ese nombre en esta carpeta";
            applyFileRename(a, it, newName, done, true);
            return null;
        });
    }

    private static void applyFileRename(Activity a, Media.Item it,
                                        String newName, Done done,
                                        boolean allowConsent) {
        String err = tryRename(a, it, newName);
        if (err == null) { done.done(1, 0, null); return; }
        Uri grant = findCoveringGrant(a, folderOf(it));
        if (grant != null) { runSafFileRename(a, it, newName, grant, done); return; }
        if (!allowConsent) { askSafForFileRename(a, it, newName, done); return; }
        pendingItems = new ArrayList<>();
        pendingItems.add(it);
        pendingNewName = newName;
        pendingDone = done;
        try {
            PendingIntent pi = MediaStore.createWriteRequest(
                    a.getContentResolver(),
                    java.util.Collections.singletonList(it.uri));
            a.startIntentSenderForResult(pi.getIntentSender(),
                    REQ_WRITE_RENAME, null, 0, 0, 0);
        } catch (Exception e) {
            pendingItems = null; pendingDone = null; pendingNewName = null;
            askSafForFileRename(a, it, newName, done);
        }
    }

    private static void askSafForFileRename(Activity a, Media.Item it,
                                            String newName, Done done) {
        String folder = folderOf(it);
        pendingSafRenameItem = it;
        pendingSafRenameName = newName;
        pendingSafRenameDone = done;
        pendingSafDest = folder.isEmpty() ? "Pictures" : folder;
        askSafGrant(a, pendingSafDest);
    }

    private static void runSafFileRename(Activity a, Media.Item it,
                                         String newName, Uri tree, Done done) {
        showProgress(a, "Renombrando", 1);
        new Thread(() -> {
            String err = safRenameFile(a, it, newName, tree);
            a.runOnUiThread(() -> {
                hideProgress();
                done.done(err == null ? 1 : 0, err == null ? 0 : 1, err);
            });
        }).start();
    }

    /** @return null si renombró vía SAF; si no, el motivo real. */
    private static String safRenameFile(Activity a, Media.Item it,
                                        String newName, Uri tree) {
        try {
            String folder = folderOf(it);
            Uri folderDoc = resolveSafFolder(a, tree, folder);
            String folderDocId = DocumentsContract.getDocumentId(folderDoc);
            if (findSafChild(a, tree, folderDocId, newName, false) != null)
                return "Ya existe un archivo con ese nombre en esta carpeta: "
                        + newName;
            Uri doc = findSafChild(a, tree, folderDocId, it.name, false);
            if (doc == null)
                return "No se encontró el archivo en la carpeta autorizada: "
                        + it.name;
            Uri renamed = DocumentsContract.renameDocument(
                    a.getContentResolver(), doc, newName);
            if (renamed == null)
                return "Android no renombró el archivo " + it.name;
            scanPaths(a, new String[]{
                    "/storage/emulated/0/" + folder + "/" + it.name,
                    "/storage/emulated/0/" + folder + "/" + newName});
            return null;
        } catch (Exception e) {
            return errText(e) + " [archivo: " + it.name + "]";
        }
    }


    // ---------- Carpetas físicas de álbum (v34) ----------
    /**
     * Asegura que la carpeta del álbum exista de verdad en el
     * almacenamiento y no esté oculta con .nomedia.
     *
     * Causa probable de «en la PC sí, en el gestor del teléfono no»:
     * un álbum creado solo como RELATIVE_PATH de MediaStore no tiene
     * carpeta física hasta que entra el primer archivo (y si se
     * cancela el selector, nunca se crea); además los videos del
     * álbum nuevo iban a Movies/<álbum> y las fotos a Pictures/<álbum>,
     * así que en el gestor no se veía un solo álbum completo. Desde
     * v34 el álbum nuevo vive en Pictures/<álbum> (fotos y videos) y
     * esta rutina crea la carpeta aunque quede vacía:
     * 1) SAF con la autorización guardada («Autorizar todo»), si hay;
     * 2) mkdir directo (suele fallar con scoped storage, inofensivo);
     * 3) inserción temporal IS_PENDING en MediaStore y borrado del
     *    temporal: MediaProvider crea el directorio padre al insertar
     *    y el directorio queda aunque el temporal se elimine.
     * Nunca deja el temporal publicado en la galería.
     */
    public static boolean ensureAlbumFolder(Activity a, String relativePath) {
        String dest = exactPath(relativePath);
        boolean ok = false;
        try {
            Uri grant = findCoveringGrant(a, dest);
            if (grant == null) grant = findGrantForParent(a, parentOf(dest));
            if (grant != null) {
                Uri folder = resolveSafFolder(a, grant, dest);
                ok = folder != null;
                if (ok) removeNoMediaSaf(a, grant, folder);
            }
        } catch (Throwable ignored) {}
        try {
            File dir = new File("/storage/emulated/0/" + dest);
            if (dir.isDirectory()) ok = true;
            else if (dir.mkdirs() && dir.isDirectory()) ok = true;
            File nm = new File(dir, ".nomedia");
            if (nm.isFile()) nm.delete();
        } catch (Throwable ignored) {}
        if (!ok) ok = ensureFolderViaPlaceholder(a, dest);
        try {
            android.media.MediaScannerConnection.scanFile(a,
                    new String[]{"/storage/emulated/0/" + dest}, null, null);
        } catch (Throwable ignored) {}
        return ok;
    }

    private static void removeNoMediaSaf(Activity a, Uri tree, Uri folder) {
        try {
            String docId = DocumentsContract.getDocumentId(folder);
            Uri nm = findSafChild(a, tree, docId, ".nomedia", false);
            if (nm != null)
                DocumentsContract.deleteDocument(a.getContentResolver(), nm);
        } catch (Throwable ignored) {}
    }

    /** Inserta un temporal pendiente solo para que MediaProvider cree
     *  el directorio del álbum; luego lo elimina (es propio, sin
     *  consentimiento). El temporal nunca se publica (IS_PENDING=1). */
    private static boolean ensureFolderViaPlaceholder(Activity a, String dest) {
        String primary = dest.split("/")[0];
        boolean video = primary.equals("Movies");
        if (!video && !primary.equals("Pictures") && !primary.equals("DCIM")
                && !primary.equals("Download")) return false;
        Uri tmp = null;
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME,
                    ".galeria-temporal-" + System.currentTimeMillis()
                            + (video ? ".mp4" : ".jpg"));
            cv.put(MediaStore.MediaColumns.MIME_TYPE,
                    video ? "video/mp4" : "image/jpeg");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, dest);
            cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri collection = video
                    ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            tmp = a.getContentResolver().insert(collection, cv);
            if (tmp == null) return false;
            try (OutputStream out = a.getContentResolver().openOutputStream(tmp)) {
                if (out != null) { out.write(new byte[]{0}); out.flush(); }
            } catch (Throwable ignored) {}
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (tmp != null) {
                try { a.getContentResolver().delete(tmp, null, null); }
                catch (Throwable ignored) {}
            }
        }
    }

    private static String normalizeFolder(String folder) {
        String f = folder == null ? "" : folder.replace('\\', '/').trim();
        while (f.startsWith("/")) f = f.substring(1);
        while (f.endsWith("/")) f = f.substring(0, f.length() - 1);
        return f;
    }

    /** Nunca se borra una raíz primaria (Pictures, Download…) ni la raíz. */
    private static boolean deletableFolder(String folder) {
        String f = normalizeFolder(folder);
        if (!f.contains("/")) return false;
        String first = f.split("/")[0];
        return !(f.equalsIgnoreCase("Pictures") || f.equalsIgnoreCase("Movies")
                || f.equalsIgnoreCase("DCIM") || f.equalsIgnoreCase("Download"))
                && !first.equals("..") && !f.contains("/../");
    }

    private static boolean trashOrTempName(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.US);
        return n.startsWith(".trashed-") || n.startsWith(".pending-")
                || n.equals(".nomedia") || n.startsWith(".galeria-temporal-");
    }

    /** Resuelve una carpeta SAF EXISTENTE sin crearla (para borrar). */
    private static Uri resolveExistingSafFolder(Activity a, Uri tree, String dest) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(tree);
            Uri folder = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
            for (String seg : remainingSegments(tree, dest)) {
                Uri child = findSafChild(a, tree, docId, seg, true);
                if (child == null) return null;
                folder = child;
                docId = DocumentsContract.getDocumentId(child);
            }
            return folder;
        } catch (Throwable ignored) { return null; }
    }

    /**
     * v34: borra por completo las carpetas de álbum ya vacías (tras
     * eliminar permanentemente sus elementos), incluidos gemelos
     * Pictures/X, Movies/X y Download/X que pase el llamador.
     * Solo borra la carpeta si está vacía o solo contiene restos
     * .trashed-/.pending-/.nomedia; si tiene otros archivos la deja
     * intacta y la reporta. Sin autorización SAF ni acceso directo
     * también la reporta, para pedir «Autorizar todo».
     * @return carpetas que NO se pudieron eliminar.
     */
    public static List<String> deleteEmptyAlbumFolders(Activity a,
                                                       List<String> folders) {
        List<String> remaining = new ArrayList<>();
        if (folders == null) return remaining;
        for (String raw : folders) {
            String folder = normalizeFolder(raw);
            if (!deletableFolder(folder)) continue;
            if (deleteFolderSaf(a, folder) || deleteFolderDirect(folder)
                    || !new File("/storage/emulated/0/" + folder).exists())
                continue;
            if (!remaining.contains(folder)) remaining.add(folder);
        }
        return remaining;
    }

    private static boolean deleteFolderSaf(Activity a, String folder) {
        try {
            Uri grant = findGrantForParent(a, parentOf(folder));
            if (grant == null) grant = findCoveringGrant(a, folder);
            if (grant == null) return false;
            Uri dir = resolveExistingSafFolder(a, grant, folder);
            if (dir == null) return true; // ya no existe
            String docId = DocumentsContract.getDocumentId(dir);
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(
                    grant, docId);
            List<Uri> trashChildren = new ArrayList<>();
            try (Cursor c = a.getContentResolver().query(children, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE},
                    null, null, null)) {
                if (c != null) while (c.moveToNext()) {
                    String name = c.getString(1);
                    boolean isDir = DocumentsContract.Document.MIME_TYPE_DIR
                            .equals(c.getString(2));
                    if (isDir || !trashOrTempName(name)) return false;
                    trashChildren.add(DocumentsContract
                            .buildDocumentUriUsingTree(grant, c.getString(0)));
                }
            }
            for (Uri child : trashChildren)
                DocumentsContract.deleteDocument(a.getContentResolver(), child);
            boolean gone = DocumentsContract.deleteDocument(
                    a.getContentResolver(), dir);
            return gone || resolveExistingSafFolder(a, grant, folder) == null;
        } catch (Throwable ignored) { return false; }
    }

    private static boolean deleteFolderDirect(String folder) {
        try {
            File dir = new File("/storage/emulated/0/" + folder);
            if (!dir.exists()) return true;
            if (!dir.isDirectory()) return false;
            File[] kids = dir.listFiles();
            if (kids != null) {
                for (File k : kids)
                    if (k.isDirectory() || !trashOrTempName(k.getName()))
                        return false;
                for (File k : kids) k.delete();
            }
            return dir.delete() || !dir.exists();
        } catch (Throwable ignored) { return false; }
    }

    private static void scanPaths(Activity a, String[] paths) {
        try {
            android.media.MediaScannerConnection.scanFile(a, paths, null, null);
        } catch (Exception ignored) {}
    }

    /** @return null si renombró bien; si no, el motivo real. */
    private static String tryRename(Activity a, Media.Item it, String newName) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, newName);
            return a.getContentResolver().update(it.uri, cv, null, null) > 0
                    ? null : "MediaStore no actualizó el nombre";
        } catch (Exception e) {
            return errText(e);
        }
    }

    // ---------- Renombrar álbum (v23) ----------
    /**
     * Renombra la carpeta del álbum (incluidos gemelos Pictures/X y
     * Movies/X: ambos quedan con el nombre nuevo, cada uno en su raíz).
     * Preferido: SAF renameDocument de la carpeta con la autorización
     * guardada (una operación por carpeta). Si no hay autorización y
     * MediaStore acepta la ruta nueva, actualización en lote de
     * RELATIVE_PATH con un solo consentimiento. Si la ruta no la acepta
     * MediaStore (SECCIONES/..., Download), se pide la autorización SAF.
     */
    public static void renameAlbum(Activity a, Media.Album album,
                                   String newName, Done done) {
        java.util.Map<String, List<Media.Item>> folders = albumFolders(album);
        if (folders.isEmpty()) {
            done.done(0, 1, "El álbum no tiene carpeta que renombrar");
            return;
        }
        boolean needsSaf = false;
        String firstSafFolder = null;
        for (java.util.Map.Entry<String, List<Media.Item>> e : folders.entrySet()) {
            if (folderNeedsSaf(e.getKey(), e.getValue(), newName)
                    && findGrantForParent(a, parentOf(e.getKey())) == null) {
                needsSaf = true;
                if (firstSafFolder == null) firstSafFolder = e.getKey();
            }
        }
        if (needsSaf) {
            pendingSafAlbum = album;
            pendingSafAlbumName = newName;
            pendingSafAlbumDone = done;
            String parent = parentOf(firstSafFolder);
            pendingSafDest = parent.isEmpty() ? firstSafFolder : parent;
            askSafGrant(a, pendingSafDest);
            return;
        }
        runAlbumRename(a, album, newName, null, done, true);
    }

    /** Carpetas reales del álbum: ruta -> elementos (gemelos incluidos). */
    private static java.util.Map<String, List<Media.Item>> albumFolders(
            Media.Album album) {
        java.util.Map<String, List<Media.Item>> map =
                new java.util.LinkedHashMap<>();
        for (Media.Item it : album.items) {
            String folder = folderOf(it);
            if (folder.isEmpty()) continue;
            map.computeIfAbsent(folder, k -> new ArrayList<>()).add(it);
        }
        return map;
    }

    private static String parentOf(String folder) {
        int slash = folder.lastIndexOf('/');
        return slash < 0 ? "" : folder.substring(0, slash);
    }

    private static String lastSegment(String folder) {
        int slash = folder.lastIndexOf('/');
        return slash < 0 ? folder : folder.substring(slash + 1);
    }

    private static String renamedFolder(String folder, String newName) {
        String parent = parentOf(folder);
        return parent.isEmpty() ? newName : parent + "/" + newName;
    }

    /** true si MediaStore no acepta la ruta nueva para algún elemento. */
    private static boolean folderNeedsSaf(String folder,
                                          List<Media.Item> items,
                                          String newName) {
        String newPath = renamedFolder(folder, newName);
        for (Media.Item it : items)
            if (!allowedForType(it.video, newPath)) return true;
        return false;
    }

    /**
     * Autorización que cubre la carpeta PADRE (para renombrar la carpeta
     * hija). Para álbumes en la raíz (Download) solo sirve la
     * autorización de todo el almacenamiento.
     */
    private static Uri findGrantForParent(Activity a, String parent) {
        Uri best = null;
        int bestLen = -1;
        try {
            for (android.content.UriPermission perm
                    : a.getContentResolver().getPersistedUriPermissions()) {
                if (!perm.isWritePermission()) continue;
                String path = treePath(perm.getUri());
                if (path == null) continue;
                boolean covers = parent.isEmpty()
                        ? path.isEmpty()
                        : coversDest(path, parent);
                if (covers && path.length() > bestLen) {
                    best = perm.getUri();
                    bestLen = path.length();
                }
            }
        } catch (Exception ignored) {}
        return best;
    }

    private static List<Media.Item> pendingAlbumConsentItems;
    private static java.util.Map<String, String> pendingAlbumNewPaths;
    private static Done pendingAlbumDone;
    private static int pendingAlbumOk;
    private static int pendingAlbumFail;
    private static String pendingAlbumErr;

    private static void runAlbumRename(Activity a, Media.Album album,
                                       String newName, Uri tree, Done done,
                                       boolean allowConsent) {
        java.util.Map<String, List<Media.Item>> folders = albumFolders(album);
        int total = 0;
        for (List<Media.Item> l : folders.values()) total += l.size();
        final int totalItems = total;
        showProgress(a, "Renombrando", totalItems);
        new Thread(() -> {
            int ok = 0, fail = 0, n = 0;
            List<String> failed = new ArrayList<>();
            String[] firstErr = {null};
            List<Media.Item> consentItems = new ArrayList<>();
            java.util.Map<String, String> consentPaths = new java.util.HashMap<>();
            for (java.util.Map.Entry<String, List<Media.Item>> e
                    : folders.entrySet()) {
                String folder = e.getKey();
                List<Media.Item> items = e.getValue();
                String newPath = renamedFolder(folder, newName);
                Uri safTree = null;
                if (tree != null && coversParent(tree, folder)) safTree = tree;
                else safTree = findGrantForParent(a, parentOf(folder));
                // SAF preferido cuando hay autorización que cubre la
                // carpeta padre: una operación por carpeta.
                boolean useSaf = safTree != null;
                if (useSaf) {
                    String err = safRenameFolder(a, folder, newName, safTree,
                            items);
                    if (err == null) ok += items.size();
                    else {
                        fail += items.size();
                        failed.add(folder);
                        if (firstErr[0] == null) firstErr[0] = err;
                    }
                    n += items.size();
                    updateProgress("Renombrando", n, totalItems);
                    continue;
                }
                if (folderNeedsSaf(folder, items, newName)) {
                    fail += items.size();
                    failed.add(folder);
                    if (firstErr[0] == null)
                        firstErr[0] = "Android no permite renombrar la carpeta "
                                + folder + " sin autorizarla. Concede "
                                + "«Autorizar todo» (Almacenamiento interno) "
                                + "cuando la app lo pida";
                    n += items.size();
                    updateProgress("Renombrando", n, totalItems);
                    continue;
                }
                for (Media.Item it : items) {
                    String err = tryMovePath(a, it, newPath);
                    if (err == null) ok++;
                    else if (allowConsent) {
                        consentItems.add(it);
                        consentPaths.put(it.uri.toString(), newPath);
                    } else {
                        fail++;
                        failed.add(safeName(it));
                        if (firstErr[0] == null) firstErr[0] = err;
                    }
                    updateProgress("Renombrando", ++n, totalItems);
                }
            }
            if (!consentItems.isEmpty() && allowConsent) {
                int okSoFar = ok, failSoFar = fail;
                String errSoFar = firstErr[0];
                a.runOnUiThread(() -> {
                    hideProgress();
                    pendingAlbumConsentItems = consentItems;
                    pendingAlbumNewPaths = consentPaths;
                    pendingAlbumDone = done;
                    pendingAlbumOk = okSoFar;
                    pendingAlbumFail = failSoFar;
                    pendingAlbumErr = errSoFar;
                    List<Uri> uris = new ArrayList<>();
                    for (Media.Item it : consentItems) uris.add(it.uri);
                    try {
                        PendingIntent pi = MediaStore.createWriteRequest(
                                a.getContentResolver(), uris);
                        a.startIntentSenderForResult(pi.getIntentSender(),
                                REQ_WRITE_ALBUM_RENAME, null, 0, 0, 0);
                    } catch (Exception ex) {
                        pendingAlbumConsentItems = null;
                        done.done(okSoFar, failSoFar + consentItems.size(),
                                "no se pudo pedir el permiso de Android para "
                                        + "renombrar el álbum: " + errText(ex));
                    }
                });
                return;
            }
            String errOut = firstErr[0];
            if (fail > 1 && errOut != null)
                errOut = errOut + "\nNo se pudieron renombrar (" + fail + "): "
                        + String.join(", ", failed);
            final int o = ok, f = fail;
            final String errFinal = errOut;
            a.runOnUiThread(() -> { hideProgress(); done.done(o, f, errFinal); });
        }).start();
    }

    private static boolean coversParent(Uri tree, String folder) {
        String path = treePath(tree);
        if (path == null) return false;
        String parent = parentOf(folder);
        return parent.isEmpty() ? path.isEmpty() : coversDest(path, parent);
    }

    /** @return null si renombró la carpeta vía SAF; si no, el motivo. */
    private static String safRenameFolder(Activity a, String folder,
                                          String newName, Uri tree,
                                          List<Media.Item> items) {
        try {
            String parent = parentOf(folder);
            Uri parentDoc = resolveSafFolder(a, tree, parent);
            String parentDocId = DocumentsContract.getDocumentId(parentDoc);
            if (findSafChild(a, tree, parentDocId, newName, true) != null)
                return "Ya existe una carpeta llamada " + newName
                        + (parent.isEmpty() ? "" : " en " + parent);
            Uri dir = findSafChild(a, tree, parentDocId,
                    lastSegment(folder), true);
            if (dir == null)
                return "No se encontró la carpeta " + folder
                        + " en el almacenamiento autorizado";
            Uri renamed = DocumentsContract.renameDocument(
                    a.getContentResolver(), dir, newName);
            if (renamed == null)
                return "Android no renombró la carpeta " + folder;
            String newPath = renamedFolder(folder, newName);
            List<String> paths = new ArrayList<>();
            for (Media.Item it : items) {
                paths.add("/storage/emulated/0/" + folder + "/" + it.name);
                paths.add("/storage/emulated/0/" + newPath + "/" + it.name);
            }
            scanPaths(a, paths.toArray(new String[0]));
            return null;
        } catch (Exception e) {
            return errText(e) + " [carpeta: " + folder + "]";
        }
    }

    /** @return null si cambió RELATIVE_PATH; si no, el motivo real. */
    private static String tryMovePath(Activity a, Media.Item it,
                                      String newPath) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, newPath);
            return a.getContentResolver().update(it.uri, cv, null, null) > 0
                    ? null : "MediaStore no actualizó la carpeta de " + it.name;
        } catch (Exception e) {
            return errText(e);
        }
    }

    /**
     * Llamar desde onActivityResult de ambas actividades.
     * @return true si el código era de Ops (ya se atendió).
     */
    public static boolean onActivityResult(Activity a, int req, int res) {
        return onActivityResult(a, req, res, null);
    }

    public static boolean onActivityResult(Activity a, int req, int res, Intent data) {
        if (req == REQ_SAF_TREE) {
            Uri tree = (res == Activity.RESULT_OK && data != null)
                    ? data.getData() : null;
            if (tree == null) { finishSaf(a, null); return true; }
            try {
                int flags = data.getFlags()
                        & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                if (flags == 0)
                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                a.getContentResolver().takePersistableUriPermission(tree, flags);
            } catch (Exception ignored) {}
            String dest = pendingSafDest;
            String path = treePath(tree);
            if (dest != null && path != null && !coversDest(path, dest)) {
                // Eligió otra carpeta: pedir de nuevo la correcta.
                new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                        .setTitle("Carpeta distinta")
                        .setMessage("Elegiste la carpeta "
                                + (path.isEmpty() ? "principal" : path)
                                + ", pero el destino es " + dest + ".\n\n"
                                + "Elige \u00abAlmacenamiento interno\u00bb (cubre "
                                + "todo, incluido Download) o la carpeta "
                                + dest.split("/")[0]
                                + " para que el archivo llegue exacto ahí.")
                        .setNegativeButton("Cancelar", (d, w) -> finishSaf(a, null))
                        .setNeutralButton("Solo " + dest.split("/")[0],
                                (d, w) -> launchSafPicker(a, dest, false))
                        .setPositiveButton("Autorizar todo",
                                (d, w) -> launchSafPicker(a, dest, true))
                        .setCancelable(false)
                        .show();
                return true;
            }
            finishSaf(a, tree);
            return true;
        }
        if (req == REQ_WRITE_ALBUM_RENAME) {
            List<Media.Item> items = pendingAlbumConsentItems;
            java.util.Map<String, String> paths = pendingAlbumNewPaths;
            Done done = pendingAlbumDone;
            int ok0 = pendingAlbumOk, fail0 = pendingAlbumFail;
            String err0 = pendingAlbumErr;
            pendingAlbumConsentItems = null; pendingAlbumNewPaths = null;
            pendingAlbumDone = null; pendingAlbumErr = null;
            if (items == null || done == null) return true;
            if (res != Activity.RESULT_OK) {
                done.done(ok0, fail0 + items.size(),
                        "no autorizaste el permiso que pidió Android para "
                                + "renombrar el álbum");
                return true;
            }
            showProgress(a, "Renombrando", items.size());
            new Thread(() -> {
                int ok = ok0, fail = fail0, n = 0;
                List<String> failed = new ArrayList<>();
                String[] firstErr = {err0};
                for (Media.Item it : items) {
                    String err = tryMovePath(a, it,
                            paths.get(it.uri.toString()));
                    if (err == null) ok++;
                    else {
                        fail++;
                        failed.add(safeName(it));
                        if (firstErr[0] == null) firstErr[0] = err;
                    }
                    updateProgress("Renombrando", ++n, items.size());
                }
                String errOut = firstErr[0];
                if (!failed.isEmpty() && errOut != null)
                    errOut = errOut + "\nNo se pudieron renombrar: "
                            + String.join(", ", failed);
                final int o = ok, f = fail;
                final String errFinal = errOut;
                a.runOnUiThread(() -> {
                    hideProgress();
                    done.done(o, f, errFinal);
                });
            }).start();
            return true;
        }
        if (req != REQ_WRITE_RENAME && req != REQ_DELETE_AFTER_COPY) return false;
        List<Media.Item> items = pendingItems;
        Done done = pendingDone;
        String newName = pendingNewName;
        pendingItems = null; pendingDone = null; pendingDestPath = null; pendingNewName = null;
        if (items == null || done == null) return true;
        if (req == REQ_DELETE_AFTER_COPY) {
            if (res == Activity.RESULT_OK) done.done(items.size(), 0, null);
            else done.done(0, items.size(),
                    "se copió al destino pero no autorizaste el permiso de "
                    + "Android para eliminar los originales; quedan duplicados");
            return true;
        }
        // Renombrar archivo tras el consentimiento de Android.
        if (res != Activity.RESULT_OK) {
            done.done(0, items.size(),
                    "no autorizaste el permiso que pidió Android para modificar "
                    + "archivos que no creó esta app");
            return true;
        }
        Media.Item it = items.get(0);
        String err = tryRename(a, it, newName);
        if (err == null) { done.done(1, 0, null); return true; }
        // MediaStore sigue sin dejar (carpeta arbitraria): vía SAF.
        Uri grant = findCoveringGrant(a, folderOf(it));
        if (grant != null) runSafFileRename(a, it, newName, grant, done);
        else askSafForFileRename(a, it, newName, done);
        return true;
    }

    public static void toastResult(Activity a, String verb, int ok, int fail,
                                   String error) {
        if (fail == 0) {
            Toast.makeText(a, verb + ": " + ok + " elemento(s) listo(s)",
                    Toast.LENGTH_LONG).show();
            return;
        }
        // v18: el error va en DIÁLOGO con el motivo exacto (clase y
        // mensaje de la excepción), no en un toast que se va: el
        // usuario puede leerlo/reportarlo tal cual.
        String msg = (ok > 0
                ? verb + ": " + ok + " listo(s), " + fail + " no se pudieron.\n\n"
                : "No se pudo completar la operación.\n\n")
                + "Motivo: " + (error != null ? error : "error desconocido")
                + "\n\nSi sigue fallando, revisa en Ajustes → PERMISOS "
                + "el acceso completo a fotos y videos.";
        Runnable show = () -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            try {
            new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                    .setTitle("No se pudo completar")
                    .setMessage(msg)
                    .setPositiveButton("OK", null)
                    .show();
            } catch (Throwable ignored) {}
        };
        if (Looper.myLooper() == Looper.getMainLooper()) show.run();
        else a.runOnUiThread(show);
    }
}
