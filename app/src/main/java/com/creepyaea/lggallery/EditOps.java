package com.creepyaea.lggallery;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.List;

/**
 * v24: guardar foto editada (girada/recortada) sobre el original.
 * Orden de intentos: escritura directa MediaStore -> consentimiento
 * createWriteRequest -> SAF con autorización guardada ("Autorizar todo")
 * -> copia en el mismo álbum con sufijo, avisando claramente.
 */
public final class EditOps {
    private EditOps() {}

    public static final int REQ_WRITE_EDIT = 76;
    public static final int REQ_SAF_EDIT = 77;

    public interface Done { void done(boolean ok, String message); }

    private static Media.Item pendingItem;
    private static Bitmap pendingBmp;
    private static String pendingSuffix;
    private static Done pendingDone;
    private static boolean triedConsent;

    // ---------- Decodificación orientada (EXIF) ----------
    /** Decodifica aplicando rotación EXIF; maxDim limita el lado mayor. */
    public static Bitmap decodeOriented(Activity a, Uri uri, int maxDim) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0) return null;
            int sample = 1;
            while (bounds.outWidth / sample > maxDim
                    || bounds.outHeight / sample > maxDim) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return null;
            int rot = 0;
            try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                int o = new ExifInterface(in).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL);
                if (o == ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
                else if (o == ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
                else if (o == ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
            } catch (Exception ignored) {}
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                Bitmap r = Bitmap.createBitmap(bmp, 0, 0,
                        bmp.getWidth(), bmp.getHeight(), m, true);
                if (r != bmp) bmp.recycle();
                bmp = r;
            }
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    public static Bitmap rotate(Bitmap bmp, int degrees) {
        int d = ((degrees % 360) + 360) % 360;
        if (d == 0) return bmp;
        Matrix m = new Matrix();
        m.postRotate(d);
        return Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
    }

    // ---------- Formato ----------
    private static Bitmap.CompressFormat formatOf(Media.Item it) {
        String mime = it.mime == null ? "" : it.mime.toLowerCase();
        String name = it.name == null ? "" : it.name.toLowerCase();
        if (mime.contains("png") || name.endsWith(".png"))
            return Bitmap.CompressFormat.PNG;
        if (mime.contains("webp") || name.endsWith(".webp"))
            return Bitmap.CompressFormat.WEBP_LOSSY;
        return Bitmap.CompressFormat.JPEG;
    }

    private static byte[] encode(Media.Item it, Bitmap bmp) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int quality = formatOf(it) == Bitmap.CompressFormat.PNG ? 100 : 95;
        if (!bmp.compress(formatOf(it), quality, bos))
            throw new Exception("no se pudo codificar la imagen editada");
        return bos.toByteArray();
    }

    static String folderOf(Media.Item it) {
        String rp = it.relativePath == null ? "" : it.relativePath.trim();
        while (rp.startsWith("/")) rp = rp.substring(1);
        while (rp.endsWith("/")) rp = rp.substring(0, rp.length() - 1);
        if (!rp.isEmpty()) return rp;
        return it.bucket == null ? "Pictures" : it.bucket;
    }

    // ---------- Guardar ----------
    /** suffix: "_girada" o "_recortada" para la copia de respaldo. */
    public static void saveEdited(Activity a, Media.Item it, Bitmap bmp,
                                  String suffix, Done done) {
        pendingItem = it; pendingBmp = bmp; pendingSuffix = suffix;
        pendingDone = done; triedConsent = false;
        Ops.showProgress(a, "Guardando", 1);
        new Thread(() -> {
            String err = tryOverwrite(a, it, bmp);
            if (err == null) { finish(a, true, "Guardado sobre el original"); return; }
            if ("CONSENT".equals(err) && !triedConsent) {
                triedConsent = true;
                a.runOnUiThread(() -> {
                    Ops.hideProgress();
                    try {
                        PendingIntent pi = MediaStore.createWriteRequest(
                                a.getContentResolver(),
                                Collections.singletonList(it.uri));
                        a.startIntentSenderForResult(pi.getIntentSender(),
                                REQ_WRITE_EDIT, null, 0, 0, 0);
                    } catch (Exception e) {
                        // Sin consentimiento posible: vía SAF.
                        Ops.showProgress(a, "Guardando", 1);
                        new Thread(() -> safOrCopy(a, it, bmp, suffix)).start();
                    }
                });
                return;
            }
            safOrCopy(a, it, bmp, suffix);
        }).start();
    }

    /** null = ok; "CONSENT" = pide permiso; otro = motivo. */
    private static String tryOverwrite(Activity a, Media.Item it, Bitmap bmp) {
        try {
            byte[] bytes = encode(it, bmp);
            try (OutputStream out = a.getContentResolver()
                    .openOutputStream(it.uri, "wt")) {
                if (out == null) return "Android no abrió el archivo para escribir";
                out.write(bytes);
                out.flush();
            }
            afterWrite(a, it, bmp, bytes.length);
            return null;
        } catch (RecoverableSecurityException e) {
            return "CONSENT";
        } catch (SecurityException e) {
            return "CONSENT";
        } catch (Exception e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    private static void afterWrite(Activity a, Media.Item it, Bitmap bmp, long size) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.WIDTH, bmp.getWidth());
            cv.put(MediaStore.Images.Media.HEIGHT, bmp.getHeight());
            cv.put(MediaStore.Images.Media.SIZE, size);
            cv.put(MediaStore.Images.Media.DATE_MODIFIED,
                    System.currentTimeMillis() / 1000);
            a.getContentResolver().update(it.uri, cv, null, null);
        } catch (Exception ignored) {}
        Media.dataDirty = true;
        scan(a, folderOf(it) + "/" + it.name);
    }

    private static void scan(Activity a, String relative) {
        try {
            MediaScannerConnection.scanFile(a,
                    new String[]{"/storage/emulated/0/" + relative},
                    null, null);
        } catch (Exception ignored) {}
    }

    // ---------- SAF ----------
    private static void safOrCopy(Activity a, Media.Item it, Bitmap bmp, String suffix) {
        Uri grant = findCoveringGrant(a, folderOf(it));
        if (grant != null) {
            String err = safOverwrite(a, grant, it, bmp);
            if (err == null) { finish(a, true, "Guardado sobre el original"); return; }
            saveCopy(a, it, bmp, suffix, err);
            return;
        }
        // Pedir autorización de carpeta (una vez; queda guardada).
        a.runOnUiThread(() -> {
            Ops.hideProgress();
            if (a.isFinishing() || a.isDestroyed()) return;
            new AlertDialog.Builder(a, R.style.DialogAnimTheme)
                    .setTitle("Autorizar carpeta")
                    .setMessage("Android pide tu autorización para guardar "
                            + "sobre el original en la carpeta "
                            + folderOf(it) + ".\n\nToca «Autorizar todo» y "
                            + "concede el Almacenamiento interno una sola "
                            + "vez; o cancela y se guardará una copia en el "
                            + "mismo álbum.")
                    .setNegativeButton("Guardar copia", (d, w) -> {
                        Ops.showProgress(a, "Guardando", 1);
                        new Thread(() -> saveCopy(a, it, bmp, suffix,
                                "sin autorización de carpeta")).start();
                    })
                    .setPositiveButton("Autorizar todo", (d, w) -> {
                        try {
                            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                                    | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
                            Uri root = DocumentsContract.buildTreeDocumentUri(
                                    "com.android.externalstorage.documents",
                                    "primary:");
                            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, root);
                            a.startActivityForResult(i, REQ_SAF_EDIT);
                        } catch (Exception e) {
                            Ops.showProgress(a, "Guardando", 1);
                            new Thread(() -> saveCopy(a, it, bmp, suffix,
                                    e.getMessage())).start();
                        }
                    })
                    .setCancelable(false)
                    .show();
        });
    }

    private static String treePath(Uri tree) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(tree);
            int colon = docId.indexOf(':');
            if (colon < 0) return null;
            return docId.substring(colon + 1);
        } catch (Exception e) { return null; }
    }

    private static boolean covers(String granted, String dest) {
        if (granted == null) return false;
        if (granted.isEmpty()) return true; // raíz
        return dest.equals(granted) || dest.startsWith(granted + "/");
    }

    private static Uri findCoveringGrant(Activity a, String dest) {
        Uri best = null;
        int bestLen = -1;
        List<android.content.UriPermission> perms =
                a.getContentResolver().getPersistedUriPermissions();
        for (android.content.UriPermission p : perms) {
            if (!p.isWritePermission()) continue;
            String path = treePath(p.getUri());
            if (path != null && covers(path, dest) && path.length() > bestLen) {
                best = p.getUri();
                bestLen = path.length();
            }
        }
        return best;
    }

    /** Busca el documento del archivo dentro del árbol autorizado. */
    private static Uri safFileUri(Activity a, Uri tree, Media.Item it) throws Exception {
        String granted = treePath(tree);
        String folder = folderOf(it);
        String rel = granted == null || granted.isEmpty() ? folder
                : folder.substring(Math.min(granted.length() + 1, folder.length()));
        String parentDocId = DocumentsContract.getTreeDocumentId(tree);
        if (!rel.isEmpty()) {
            for (String seg : rel.split("/")) {
                if (seg.isEmpty()) continue;
                parentDocId = findChild(a, tree, parentDocId, seg);
                if (parentDocId == null) return null;
            }
        }
        String fileDocId = findChild(a, tree, parentDocId, it.name);
        if (fileDocId == null) return null;
        return DocumentsContract.buildDocumentUriUsingTree(tree, fileDocId);
    }

    private static String findChild(Activity a, Uri tree, String parentDocId,
                                    String name) throws Exception {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(
                tree, parentDocId);
        try (Cursor c = a.getContentResolver().query(children,
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                if (name.equals(c.getString(1))) return c.getString(0);
            }
        }
        return null;
    }

    private static String safOverwrite(Activity a, Uri tree, Media.Item it, Bitmap bmp) {
        try {
            Uri doc = safFileUri(a, tree, it);
            if (doc == null) return "no se encontró el archivo en la carpeta autorizada";
            byte[] bytes = encode(it, bmp);
            try (OutputStream out = a.getContentResolver().openOutputStream(doc, "wt")) {
                if (out == null) return "Android no abrió el archivo para escribir";
                out.write(bytes);
                out.flush();
            }
            afterWrite(a, it, bmp, bytes.length);
            return null;
        } catch (Exception e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    // ---------- Copia de respaldo en el mismo álbum ----------
    private static void saveCopy(Activity a, Media.Item it, Bitmap bmp,
                                 String suffix, String why) {
        try {
            String name = it.name == null ? "foto" : it.name;
            int dot = name.lastIndexOf('.');
            String base = dot > 0 ? name.substring(0, dot) : name;
            String ext = dot > 0 ? name.substring(dot) : ".jpg";
            String copyName = base + suffix + ext;
            String folder = folderOf(it);
            byte[] bytes = encode(it, bmp);
            Uri dest = null;
            if (Ops.allowedForType(false, folder)) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, copyName);
                cv.put(MediaStore.Images.Media.MIME_TYPE,
                        it.mime != null ? it.mime : "image/jpeg");
                cv.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Ops.exactPath(folder));
                cv.put(MediaStore.Images.Media.IS_PENDING, 1);
                dest = a.getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (dest != null) {
                    try (OutputStream out = a.getContentResolver()
                            .openOutputStream(dest)) {
                        out.write(bytes);
                        out.flush();
                    }
                    ContentValues done = new ContentValues();
                    done.put(MediaStore.Images.Media.IS_PENDING, 0);
                    done.put(MediaStore.Images.Media.WIDTH, bmp.getWidth());
                    done.put(MediaStore.Images.Media.HEIGHT, bmp.getHeight());
                    a.getContentResolver().update(dest, done, null, null);
                }
            }
            if (dest == null) {
                // Carpeta arbitraria: copia vía SAF si hay autorización.
                Uri grant = findCoveringGrant(a, folder);
                if (grant != null) dest = safCreateCopy(a, grant, it, copyName, bytes);
            }
            if (dest != null) {
                Media.dataDirty = true;
                scan(a, folder + "/" + copyName);
                finish(a, true, "No se pudo guardar sobre el original ("
                        + why + "). Se guardó una copia «" + copyName
                        + "» en el mismo álbum");
            } else {
                finish(a, false, "No se pudo guardar la foto editada: " + why);
            }
        } catch (Exception e) {
            finish(a, false, "No se pudo guardar la foto editada: "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private static Uri safCreateCopy(Activity a, Uri tree, Media.Item it,
                                     String copyName, byte[] bytes) {
        try {
            String granted = treePath(tree);
            String folder = folderOf(it);
            String rel = granted == null || granted.isEmpty() ? folder
                    : folder.substring(Math.min(granted.length() + 1, folder.length()));
            String parentDocId = DocumentsContract.getTreeDocumentId(tree);
            if (!rel.isEmpty()) {
                for (String seg : rel.split("/")) {
                    if (seg.isEmpty()) continue;
                    String child = findChild(a, tree, parentDocId, seg);
                    if (child == null) {
                        Uri parentUri = DocumentsContract
                                .buildDocumentUriUsingTree(tree, parentDocId);
                        Uri created = DocumentsContract.createDocument(
                                a.getContentResolver(), parentUri,
                                DocumentsContract.Document.MIME_TYPE_DIR, seg);
                        if (created == null) return null;
                        child = DocumentsContract.getDocumentId(created);
                    }
                    parentDocId = child;
                }
            }
            Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, parentDocId);
            Uri doc = DocumentsContract.createDocument(a.getContentResolver(),
                    parentUri, it.mime != null ? it.mime : "image/jpeg", copyName);
            if (doc == null) return null;
            try (OutputStream out = a.getContentResolver().openOutputStream(doc, "wt")) {
                out.write(bytes);
                out.flush();
            }
            return doc;
        } catch (Exception e) {
            return null;
        }
    }

    private static void finish(Activity a, boolean ok, String message) {
        Done done = pendingDone;
        pendingItem = null; pendingBmp = null; pendingDone = null;
        a.runOnUiThread(() -> {
            Ops.hideProgress();
            if (done != null) done.done(ok, message);
        });
    }

    /** Llamar desde onActivityResult de la actividad que guardó. */
    public static boolean onActivityResult(Activity a, int req, int res, Intent data) {
        if (req == REQ_WRITE_EDIT) {
            Media.Item it = pendingItem;
            Bitmap bmp = pendingBmp;
            String suffix = pendingSuffix;
            if (it == null || bmp == null) return true;
            Ops.showProgress(a, "Guardando", 1);
            new Thread(() -> {
                if (res == Activity.RESULT_OK) {
                    String err = tryOverwrite(a, it, bmp);
                    if (err == null) {
                        finish(a, true, "Guardado sobre el original");
                        return;
                    }
                }
                safOrCopy(a, it, bmp, suffix);
            }).start();
            return true;
        }
        if (req == REQ_SAF_EDIT) {
            Media.Item it = pendingItem;
            Bitmap bmp = pendingBmp;
            String suffix = pendingSuffix;
            if (it == null || bmp == null) return true;
            Uri tree = (res == Activity.RESULT_OK && data != null)
                    ? data.getData() : null;
            if (tree == null) {
                Ops.showProgress(a, "Guardando", 1);
                new Thread(() -> saveCopy(a, it, bmp, suffix,
                        "no autorizaste la carpeta")).start();
                return true;
            }
            try {
                int flags = data.getFlags()
                        & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                if (flags == 0)
                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                a.getContentResolver().takePersistableUriPermission(tree, flags);
            } catch (Exception ignored) {}
            Ops.showProgress(a, "Guardando", 1);
            final Uri t = tree;
            new Thread(() -> {
                String path = treePath(t);
                if (path == null || !covers(path, folderOf(it))) {
                    saveCopy(a, it, bmp, suffix,
                            "la carpeta elegida no cubre " + folderOf(it));
                    return;
                }
                String err = safOverwrite(a, t, it, bmp);
                if (err == null) finish(a, true, "Guardado sobre el original");
                else saveCopy(a, it, bmp, suffix, err);
            }).start();
            return true;
        }
        return false;
    }
}
