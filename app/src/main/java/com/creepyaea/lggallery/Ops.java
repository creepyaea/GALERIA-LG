package com.creepyaea.lggallery;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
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
    public static final int REQ_TRASH_AFTER_COPY = 73;
    public static final int REQ_SAF_TREE = 74; // v21 autorización de carpeta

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
        {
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
            progressLabel = new TextView(a);
            progressLabel.setTextColor(Color.BLACK);
            progressLabel.setTextSize(17);
            progressLabel.setGravity(Gravity.CENTER);
            progressLabel.setPadding(0, dp(a, 16), 0, 0);
            col.addView(progressLabel);
            progressDlg = new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                    .setView(col).setCancelable(false).create();
            updateProgress(verb, 0, total);
            if (!a.isFinishing() && !a.isDestroyed()) progressDlg.show();
        }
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

        TextView title = new TextView(a);
        title.setText("Detalles");
        title.setTextColor(Color.BLACK);
        title.setTextSize(22);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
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

        TextView body = new TextView(a);
        body.setText(sb.toString());
        body.setTextColor(Color.BLACK);
        body.setTextSize(17);
        body.setLineSpacing(0, 1.25f);
        col.addView(body);

        AlertDialog dlg = new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                .setView(col).create();
        TextView ok = new TextView(a);
        ok.setText("OK");
        ok.setTextColor(MainActivity.SLATE);
        ok.setTextSize(17);
        ok.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        ok.setGravity(Gravity.END);
        ok.setPadding(dp(a, 16), dp(a, 14), dp(a, 6), dp(a, 10));
        ok.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        col.addView(ok, lp);
        dlg.show();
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
                + "y el original quedó intacto: " + it.name;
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

    private static String errText(Exception e) {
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
            List<Media.Item> copied = new ArrayList<>();
            List<String> failedNames = new ArrayList<>();
            int fail = 0, n = 0;
            String[] firstErr = {null};
            for (Media.Item it : items) {
                String err;
                if (allowedForType(it.video, dest)) {
                    err = copyOne(a, it, dest);
                } else if (safTree != null) {
                    err = copyOneSaf(a, it, dest, safTree);
                } else {
                    err = "No autorizaste la carpeta " + dest
                            + "; el original quedó intacto: " + it.name;
                }
                if (err == null) copied.add(it);
                else { fail++; failedNames.add(it.name);
                    if (firstErr[0] == null) firstErr[0] = err; }
                updateProgress(verb, ++n, items.size());
            }
            int f = fail;
            String errOut = firstErr[0];
            if (f > 1 && errOut != null)
                errOut = errOut + "\nNo se pudieron completar (" + f + "): "
                        + String.join(", ", failedNames);
            final String errFinal = errOut;
            a.runOnUiThread(() -> { hideProgress(); done.done(copied, f, errFinal); });
        }).start();
    }

    // ---------- SAF: autorización de carpeta destino (v21) ----------
    private static List<Media.Item> pendingSafItems;
    private static String pendingSafDest;
    private static String pendingSafVerb;
    private static CopyDone pendingSafDone;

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

    /** Continúa la copia pendiente con la carpeta autorizada (o sin ella). */
    private static void finishSaf(Activity a, Uri tree) {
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
        } catch (Exception e) {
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
        } catch (Exception e) {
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

    /** true si el usuario concedió "administrar medios" (MANAGE_MEDIA). */
    public static boolean canManageMedia(Activity a) {
        try { return MediaStore.canManageMedia(a); }
        catch (Exception e) { return false; }
    }

    /**
     * Borrado directo (solo con MANAGE_MEDIA concedido): sin diálogo de
     * consentimiento por operación. Papelera = IS_TRASHED; permanente =
     * delete. Corre fuera del hilo UI con el círculo girando.
     */
    public static void deleteDirect(Activity a, List<Media.Item> items,
                                    boolean permanent, Done done) {
        showProgress(a, "Eliminando", items.size());
        new Thread(() -> {
            int ok = 0, fail = 0, n = 0;
            String[] firstErr = {null};
            for (Media.Item it : items) {
                try {
                    int r;
                    if (permanent) {
                        r = a.getContentResolver().delete(it.uri, null, null);
                    } else {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.MediaColumns.IS_TRASHED, 1);
                        r = a.getContentResolver().update(it.uri, cv, null, null);
                    }
                    if (r > 0) ok++;
                    else { fail++; if (firstErr[0] == null)
                        firstErr[0] = "MediaStore no eliminó " + it.name; }
                } catch (Exception e) {
                    fail++; if (firstErr[0] == null) firstErr[0] = errText(e);
                }
                updateProgress("Eliminando", ++n, items.size());
            }
            int o = ok, f = fail;
            a.runOnUiThread(() -> { hideProgress(); done.done(o, f, firstErr[0]); });
        }).start();
    }

    /** Explicación breve (una vez) + diálogo de consentimiento de Android. */
    private static void askDeleteOriginals(Activity a, List<Media.Item> copied) {
        if (canManageMedia(a)) {
            // Con MANAGE_MEDIA no hace falta el diálogo de Android.
            List<Media.Item> it2 = pendingItems; Done d = pendingDone;
            pendingItems = null; pendingDone = null;
            deleteDirect(a, copied, MainActivity.deletePermanent(a),
                    (ok, fail, err) -> { if (d != null) d.done(ok, fail,
                            err != null ? err + "; quedan duplicados" : null); });
            return;
        }
        Runnable launch = () -> {
            List<Uri> uris = new ArrayList<>();
            for (Media.Item it : copied) uris.add(it.uri);
            try {
                PendingIntent pi = MainActivity.deletePermanent(a)
                        ? MediaStore.createDeleteRequest(a.getContentResolver(), uris)
                        : MediaStore.createTrashRequest(a.getContentResolver(), uris, true);
                a.startIntentSenderForResult(pi.getIntentSender(),
                        REQ_TRASH_AFTER_COPY, null, 0, 0, 0);
            } catch (Exception e) {
                List<Media.Item> it2 = pendingItems; Done d = pendingDone;
                pendingItems = null; pendingDone = null;
                if (d != null) d.done(0, it2 == null ? copied.size() : it2.size(),
                        "se copió al destino pero no se pudo pedir el permiso "
                        + "de Android para eliminar los originales: " + errText(e)
                        + "; quedan duplicados");
            }
        };
        boolean explained = MainActivity.prefs(a)
                .getBoolean("moveConsentExplained", false);
        if (explained) { launch.run(); return; }
        new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                .setTitle("Permiso de Android")
                .setMessage("Android te pedirá permiso para completar el "
                        + "movimiento: las copias ya están en el destino y "
                        + "falta eliminar los originales. Toca Permitir en "
                        + "el diálogo siguiente.")
                .setNegativeButton("Cancelar", (d, w) -> {
                    List<Media.Item> it2 = pendingItems; Done dn = pendingDone;
                    pendingItems = null; pendingDone = null;
                    if (dn != null) dn.done(0, it2 == null ? copied.size() : it2.size(),
                            "se copió al destino pero cancelaste eliminar los "
                            + "originales; quedan duplicados");
                })
                .setPositiveButton("Continuar", (d, w) -> {
                    MainActivity.prefs(a).edit()
                            .putBoolean("moveConsentExplained", true).apply();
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

    // ---------- Renombrar ----------
    public static void renameItem(Activity a, Media.Item it, Done done) {
        String name = it.name == null ? "" : it.name;
        String base = name, ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) { base = name.substring(0, dot); ext = name.substring(dot); }
        final String extension = ext;
        EditText input = new EditText(a);
        input.setText(base);
        input.setSingleLine(true);
        input.setSelection(base.length());
        new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                .setTitle("Renombrar")
                .setView(input)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (d, w) -> {
                    String n = input.getText().toString().trim()
                            .replaceAll("[/\\\\:*?\"<>|]", "");
                    if (n.isEmpty()) {
                        Toast.makeText(a, "Escribe un nombre", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String newName = n.toLowerCase(Locale.US)
                            .endsWith(extension.toLowerCase(Locale.US)) ? n : n + extension;
                    String renameErr = tryRename(a, it, newName);
                    if (renameErr == null) { done.done(1, 0, null); return; }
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
                        pendingItems = null;
                        done.done(0, 1, "no se pudo pedir el permiso de Android: "
                                + errText(e));
                    }
                }).show();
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
        if (req != REQ_WRITE_RENAME && req != REQ_TRASH_AFTER_COPY) return false;
        List<Media.Item> items = pendingItems;
        Done done = pendingDone;
        String newName = pendingNewName;
        pendingItems = null; pendingDone = null; pendingDestPath = null; pendingNewName = null;
        if (items == null || done == null) return true;
        if (req == REQ_TRASH_AFTER_COPY) {
            if (res == Activity.RESULT_OK) done.done(items.size(), 0, null);
            else done.done(0, items.size(),
                    "se copió al destino pero no autorizaste el permiso de "
                    + "Android para eliminar los originales; quedan duplicados");
            return true;
        }
        // Renombrar
        if (res != Activity.RESULT_OK) {
            done.done(0, items.size(),
                    "no autorizaste el permiso que pidió Android para modificar "
                    + "archivos que no creó esta app");
            return true;
        }
        showProgress(a, "Renombrando", items.size());
        new Thread(() -> {
            int ok = 0, fail = 0, n = 0;
            String[] firstErr = {null};
            for (Media.Item it : items) {
                String err = tryRename(a, it, newName);
                if (err == null) ok++;
                else { fail++; if (firstErr[0] == null) firstErr[0] = err; }
                updateProgress("Renombrando", ++n, items.size());
            }
            int o = ok, f = fail;
            a.runOnUiThread(() -> { hideProgress(); done.done(o, f, firstErr[0]); });
        }).start();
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
                + "el acceso completo a fotos y videos y la opción "
                + "«Permitir administrar medios».";
        Runnable show = () -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                    .setTitle("No se pudo completar")
                    .setMessage(msg)
                    .setPositiveButton("OK", null)
                    .show();
        };
        if (Looper.myLooper() == Looper.getMainLooper()) show.run();
        else a.runOnUiThread(show);
    }
}
