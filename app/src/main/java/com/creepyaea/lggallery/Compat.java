package com.creepyaea.lggallery;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.IntentSender;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Compatibilidad Android 10 (API 29) en adelante sin cambiar la
 * interfaz ni el comportamiento en Android 13/16:
 * - Retroceso predictivo (API 33+) por reflexión; antes onBackPressed.
 * - Borrado permanente: createDeleteRequest (API 30+); en Android 10
 *   delete directo y, si Android lo pide, el consentimiento por
 *   elemento de RecoverableSecurityException (API 29), reintentando
 *   al volver. Nunca papelera.
 * - Escritura: createWriteRequest (API 30+); en Android 10 el
 *   consentimiento capturado de la operación que falló, o SAF.
 */
final class Compat {
    private Compat() {}

    static boolean atLeast(int api) { return Build.VERSION.SDK_INT >= api; }

    // ---------- Retroceso predictivo (API 33+) ----------
    static Object registerBack(Activity a, Runnable action) {
        if (!atLeast(33)) return null; // Android 10-12: onBackPressed
        try {
            Class<?> cbClass = Class.forName("android.window.OnBackInvokedCallback");
            Object cb = Proxy.newProxyInstance(cbClass.getClassLoader(),
                    new Class<?>[]{cbClass},
                    (proxy, method, args) -> {
                        if ("onBackInvoked".equals(method.getName())) action.run();
                        return null;
                    });
            Object dispatcher = Activity.class
                    .getMethod("getOnBackInvokedDispatcher").invoke(a);
            Class<?> dispClass = Class.forName("android.window.OnBackInvokedDispatcher");
            int priority = dispClass.getField("PRIORITY_DEFAULT").getInt(null);
            dispClass.getMethod("registerOnBackInvokedCallback", int.class, cbClass)
                    .invoke(dispatcher, priority, cb);
            return cb;
        } catch (Throwable ignored) {
            return null; // onBackPressed sigue como respaldo
        }
    }

    // ---------- Borrado permanente ----------
    private static List<Uri> pendingDelete;
    private static int pendingDeleteReq = -1;
    private static IntConsumer pendingDeleteDone;

    /**
     * Pide eliminar permanentemente. En API 30+ es el diálogo en lote
     * de siempre y el resultado llega a onActivityResult con req.
     * En Android 10 se borra directo; done recibe RESULT_OK/CANCELED
     * (los llamadores lo convierten en su onActivityResult de siempre).
     */
    static void startDelete(Activity a, Collection<Uri> uris, int req,
                            IntConsumer done) throws Exception {
        List<Uri> list = new ArrayList<>();
        if (uris != null) for (Uri u : uris)
            if (u != null && !list.contains(u)) list.add(u);
        if (atLeast(30)) {
            PendingIntent pi = MediaStore.createDeleteRequest(
                    a.getContentResolver(), list);
            a.startIntentSenderForResult(pi.getIntentSender(), req, null, 0, 0, 0);
            return;
        }
        pendingDelete = list;
        pendingDeleteReq = req;
        pendingDeleteDone = done;
        deletePending(a);
    }

    private static void deletePending(Activity a) {
        new Thread(() -> {
            List<Uri> list = pendingDelete;
            if (list == null) return;
            List<Uri> remaining = new ArrayList<>(list);
            IntentSender consent = null;
            for (Uri u : list) {
                try {
                    a.getContentResolver().delete(u, null, null);
                    remaining.remove(u);
                } catch (RecoverableSecurityException e) {
                    consent = e.getUserAction().getActionIntent().getIntentSender();
                    break; // este y los siguientes esperan el consentimiento
                } catch (Throwable ignored) {
                    remaining.remove(u); // sin acceso: no bloquear los demás
                }
            }
            final IntentSender sender = consent;
            a.runOnUiThread(() -> {
                if (pendingDelete == null) return;
                if (sender != null && !remaining.isEmpty()) {
                    pendingDelete = remaining;
                    try {
                        a.startIntentSenderForResult(sender, pendingDeleteReq,
                                null, 0, 0, 0);
                        return;
                    } catch (Throwable ignored) { /* cae a cancelado */ }
                }
                IntConsumer done = pendingDeleteDone;
                pendingDelete = null; pendingDeleteReq = -1; pendingDeleteDone = null;
                if (done != null) done.accept(sender == null
                        ? Activity.RESULT_OK : Activity.RESULT_CANCELED);
            });
        }).start();
    }

    /** Llamar al inicio de onActivityResult. true = ya atendido. */
    static boolean onActivityResult(Activity a, int req, int res) {
        if (pendingDelete == null || req != pendingDeleteReq) return false;
        if (res != Activity.RESULT_OK) {
            IntConsumer done = pendingDeleteDone;
            pendingDelete = null; pendingDeleteReq = -1; pendingDeleteDone = null;
            if (done != null) done.accept(Activity.RESULT_CANCELED);
            return true;
        }
        deletePending(a); // consentimiento dado: reintentar lo que falta
        return true;
    }

    // ---------- Escritura con consentimiento ----------
    private static IntentSender capturedConsent;

    /** Guarda el consentimiento de una operación que Android rechazó
     *  (solo hace falta en Android 10; en 11+ manda createWriteRequest). */
    static void captureConsent(Throwable e) {
        if (e instanceof RecoverableSecurityException) {
            try {
                capturedConsent = ((RecoverableSecurityException) e)
                        .getUserAction().getActionIntent().getIntentSender();
            } catch (Throwable ignored) {}
        }
    }

    static void startWrite(Activity a, Collection<Uri> uris, int req)
            throws Exception {
        if (atLeast(30)) {
            PendingIntent pi = MediaStore.createWriteRequest(
                    a.getContentResolver(), new ArrayList<>(uris));
            a.startIntentSenderForResult(pi.getIntentSender(), req, null, 0, 0, 0);
            return;
        }
        IntentSender sender = capturedConsent;
        capturedConsent = null;
        if (sender == null)
            throw new IOException("Android 10 no dio consentimiento de escritura");
        a.startIntentSenderForResult(sender, req, null, 0, 0, 0);
    }

    // ---------- Volumen de almacenamiento ----------
    /** Carpeta raíz de un volumen. StorageVolume.getDirectory es
     *  API 30+; en Android 10 se usa la ruta clásica del volumen. */
    static File volumeDirectory(android.os.storage.StorageVolume v) {
        if (v == null) return null;
        if (atLeast(30)) {
            try { return v.getDirectory(); } catch (Throwable ignored) { return null; }
        }
        if (v.isPrimary()) return android.os.Environment.getExternalStorageDirectory();
        String uuid = v.getUuid();
        return uuid == null ? null : new File("/storage/" + uuid);
    }
}
