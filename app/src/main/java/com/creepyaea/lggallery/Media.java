package com.creepyaea.lggallery;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Modelo y acceso a MediaStore (Android 13+ / scoped storage). Código original. */
public final class Media {
    private Media() {}

    public static final class Item {
        public final Uri uri;
        public final String name;
        public final String bucket;
        public final String bucketId;
        public final long dateTaken;   // ms
        public final long size;
        public final int width, height;
        public final long duration;    // ms, solo video
        public final boolean video;
        public final String mime;
        public final String relativePath;

        Item(Uri uri, String name, String bucket, String bucketId, long dateTaken, long size,
             int width, int height, long duration, boolean video, String mime, String relativePath) {
            this.uri = uri; this.name = name; this.bucket = bucket; this.bucketId = bucketId;
            this.dateTaken = dateTaken; this.size = size; this.width = width; this.height = height;
            this.duration = duration; this.video = video; this.mime = mime; this.relativePath = relativePath;
        }
    }

    public static final class Album {
        public final String id, name;
        public int count;
        public Item cover;
        public final List<Item> items = new ArrayList<>();
        public long totalSize;
        public long latest, oldest;
        Album(String id, String name) { this.id = id; this.name = name; }
    }

    /** Lista compartida entre la cuadrícula y el visor (evita parcelar miles de items). */
    public static List<Item> currentList = new ArrayList<>();
    public static int currentIndex = 0;

    /** Selección pendiente pedida desde el visor (Mover/Copiar): MainActivity
     *  entra a modo selección con este elemento preseleccionado (v6). */
    public static String pendingSelectAction; // "MOVER" o "COPIAR"
    public static String pendingSelectUri;
    public static String pendingAlbumId;
    public static String pendingAlbumName;
    public static boolean pendingSlideshow;
    /** El visor cambió datos (borrar/renombrar/bloquear/favorito): recargar al volver. */
    public static boolean dataDirty;

    private static final String[] PROJ = {
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH
    };

    /** Fotos + videos mezclados, más recientes primero. */
    public static List<Item> loadAll(Context ctx) {
        List<Item> out = new ArrayList<>();
        query(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, out);
        query(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, out);
        Collections.sort(out, (a, b) -> Long.compare(b.dateTaken, a.dateTaken));
        return out;
    }

    private static void query(Context ctx, Uri collection, boolean video, List<Item> out) {
        String[] proj = PROJ;
        if (video) {
            proj = new String[PROJ.length + 1];
            System.arraycopy(PROJ, 0, proj, 0, PROJ.length);
            proj[PROJ.length] = MediaStore.Video.Media.DURATION;
        }
        try (Cursor c = ctx.getContentResolver().query(collection, proj, null, null,
                MediaStore.MediaColumns.DATE_MODIFIED + " DESC")) {
            if (c == null) return;
            int iId = c.getColumnIndexOrThrow(PROJ[0]);
            int iName = c.getColumnIndexOrThrow(PROJ[1]);
            int iBucket = c.getColumnIndexOrThrow(PROJ[2]);
            int iBucketId = c.getColumnIndexOrThrow(PROJ[3]);
            int iTaken = c.getColumnIndexOrThrow(PROJ[4]);
            int iMod = c.getColumnIndexOrThrow(PROJ[5]);
            int iSize = c.getColumnIndexOrThrow(PROJ[6]);
            int iW = c.getColumnIndexOrThrow(PROJ[7]);
            int iH = c.getColumnIndexOrThrow(PROJ[8]);
            int iMime = c.getColumnIndexOrThrow(PROJ[9]);
            int iPath = c.getColumnIndexOrThrow(PROJ[10]);
            int iDur = video ? c.getColumnIndex(MediaStore.Video.Media.DURATION) : -1;
            while (c.moveToNext()) {
                long taken = c.getLong(iTaken);
                if (taken <= 0) taken = c.getLong(iMod) * 1000L;
                String bucket = c.getString(iBucket);
                out.add(new Item(
                        ContentUris.withAppendedId(collection, c.getLong(iId)),
                        c.getString(iName),
                        bucket == null ? "Sin álbum" : bucket,
                        String.valueOf(c.getLong(iBucketId)),
                        taken, c.getLong(iSize), c.getInt(iW), c.getInt(iH),
                        iDur >= 0 ? c.getLong(iDur) : 0, video,
                        c.getString(iMime), c.getString(iPath)));
            }
        } catch (Exception e) {
            // Sin permiso o colección vacía: se devuelve lo acumulado.
        }
    }

    /**
     * Identidad de álbum como en la v12: el BUCKET_ID de MediaStore.
     * (La clave "pm/" de la v13 que fusionaba Pictures/X con Movies/X
     * en la identidad se descartó en la v17 junto con el resto de
     * cambios v13-v16 que rompieron abrir álbumes.)
     *
     * twinKey solo sirve para MOSTRAR juntos los gemelos por NOMBRE de
     * álbum: Pictures/X, Movies/X y Download/X son un solo álbum X, y
     * el álbum Download (ruta "Download", solo fotos) se fusiona con
     * Movies/Download y Pictures/Download, donde viven los videos y
     * fotos remapeados al mover/copiar a Download (MediaStore no
     * permite videos en Download ni fotos en Movies). La identidad y
     * la ruta de apertura siguen siendo las de la v12; abrir el álbum
     * fusionado muestra los items de todos sus gemelos.
     */
    public static String twinKey(Item it) {
        String rel = it.relativePath == null ? "" : it.relativePath;
        String lower = rel.toLowerCase(java.util.Locale.US).trim();
        while (lower.endsWith("/")) lower = lower.substring(0, lower.length() - 1);
        for (String primary : new String[]{"pictures", "movies", "download"}) {
            if (lower.equals(primary)) return primary; // p. ej. "Download"
            if (lower.startsWith(primary + "/"))
                return lower.substring(primary.length() + 1);
        }
        return null;
    }

    public static List<Album> albumsOf(List<Item> items) {
        Map<String, Album> map = new LinkedHashMap<>();
        for (Item it : items) {
            Album a = map.get(it.bucketId);
            if (a == null) { a = new Album(it.bucketId, it.bucket); map.put(it.bucketId, a); }
            a.count++;
            a.items.add(it);
            a.totalSize += it.size;
            if (a.latest == 0 || it.dateTaken > a.latest) a.latest = it.dateTaken;
            if (a.oldest == 0 || it.dateTaken < a.oldest) a.oldest = it.dateTaken;
            if (a.cover == null) a.cover = it; // primero según el orden de la lista
        }
        return new ArrayList<>(map.values());
    }

    // ---------- Miniaturas con caché en memoria ----------
    // v10: cola con prioridad. Las miniaturas visibles (thumb) van primero;
    // la precarga (preload) va detrás y calienta la caché mientras el
    // usuario está en Álbumes, para que al entrar a un álbum la primera
    // foto ya esté en caché y nunca se vea el mosaico gris (antes la
    // portada se cacheaba a 420px y la primera foto se pedía a 360px:
    // clave distinta = caché fría = gris hasta salir y volver a entrar).
    private static final AtomicLong SEQ = new AtomicLong();
    private static final class Task implements Runnable, Comparable<Task> {
        final int priority; final long seq; final Runnable body;
        Task(int priority, Runnable body) {
            this.priority = priority; this.body = body; this.seq = SEQ.getAndIncrement();
        }
        public void run() { body.run(); }
        public int compareTo(Task o) {
            int c = Integer.compare(priority, o.priority);
            return c != 0 ? c : Long.compare(seq, o.seq);
        }
    }
    private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(
            6, 6, 0L, TimeUnit.MILLISECONDS, new PriorityBlockingQueue<>(),
            r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
    // v12: caché mayor (128 MB) y miniaturas de cuadrícula a 360px: con
    // 64 MB y bitmaps de 420px, al bajar la lista de álbumes las portadas
    // de arriba se expulsaban y al volver tardaban en reaparecer.
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(128 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
    };
    // v12: portadas de álbum fijadas en su propia caché: nunca compiten
    // con las miniaturas de fotos ni se expulsan al hacer scroll.
    private static final LruCache<String, Bitmap> COVER_CACHE = new LruCache<String, Bitmap>(32 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
    };
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    // v12: vistas esperando la misma miniatura. Antes cada enlace (bind)
    // encolaba OTRA tarea para la misma uri: al hacer scroll se inundaba
    // el pool con duplicados y las portadas visibles esperaban detrás.
    private static final Map<String, List<WeakReference<ImageView>>> WAITERS =
            new ConcurrentHashMap<>();

    // Una sola clave por elemento (sin tamaño): la portada del álbum y la
    // primera foto dentro del álbum comparten miniatura en caché.
    private static String keyOf(Uri uri) { return uri.toString(); }

    /** Precarga en segundo plano (prioridad baja) las miniaturas de los
     *  primeros {@code limit} elementos: al abrir el álbum ya están. */
    public static void preload(Context ctx, List<Item> items, int px, int limit) {
        preload(ctx, items, px, limit, 5);
    }

    /** Precarga solo la portada de un álbum en la caché fijada (v12). */
    public static void preloadCover(Context ctx, Item cover) {
        if (ctx == null || cover == null) return;
        String key = keyOf(cover.uri);
        if (COVER_CACHE.get(key) != null || CACHE.get(key) != null) {
            Bitmap hit = CACHE.get(key);
            if (hit != null) COVER_CACHE.put(key, hit);
            return;
        }
        if (!IN_FLIGHT.add(key)) return;
        Context app = ctx.getApplicationContext();
        POOL.execute(new Task(2, () -> {
            try {
                Bitmap bmp = loadThumb(app, cover.uri, 360);
                if (bmp != null) { COVER_CACHE.put(key, bmp); CACHE.put(key, bmp); }
            } finally { IN_FLIGHT.remove(key); notifyWaiters(key); }
        }));
    }

    public static void preload(Context ctx, List<Item> items, int px, int limit,
                               int priority) {
        if (ctx == null || items == null) return;
        // v12: no inundar la cola con precargas (12 por álbum x muchos
        // álbumes tapaban las miniaturas visibles tras hacer scroll).
        if (POOL.getQueue().size() > 48) return;
        Context app = ctx.getApplicationContext();
        int n = Math.min(limit, items.size());
        for (int i = 0; i < n; i++) {
            Uri uri = items.get(i).uri;
            String key = keyOf(uri);
            if (CACHE.get(key) != null || !IN_FLIGHT.add(key)) continue;
            POOL.execute(new Task(priority, () -> {
                try {
                    if (CACHE.get(key) == null) {
                        Bitmap bmp = loadThumb(app, uri, Math.min(Math.max(px, 256), 360));
                        if (bmp != null) CACHE.put(key, bmp);
                    }
                } finally { IN_FLIGHT.remove(key); notifyWaiters(key); }
            }));
        }
    }

    /** Portada de álbum: caché fijada primero, síncrona si está (v12). */
    public static void thumbCover(ImageView iv, Uri uri, boolean video) {
        String key = keyOf(uri);
        Bitmap hit = COVER_CACHE.get(key);
        if (hit == null) hit = CACHE.get(key);
        if (hit != null) {
            iv.setTag(key);
            iv.setImageBitmap(hit);
            COVER_CACHE.put(key, hit);
            return;
        }
        thumbAttempt(iv, uri, 360, video, 0, true);
    }

    private static void notifyWaiters(String key) {
        List<WeakReference<ImageView>> ws = WAITERS.remove(key);
        if (ws == null) return;
        Bitmap bmp = CACHE.get(key);
        if (bmp == null) bmp = COVER_CACHE.get(key);
        if (bmp == null) {
            // La precarga falló: reintentar desde una vista que espera,
            // para que no quede el marcador para siempre (v12).
            for (WeakReference<ImageView> ref : ws) {
                ImageView iv = ref.get();
                if (iv != null && key.equals(iv.getTag())) {
                    iv.post(() -> {
                        if (key.equals(iv.getTag()) && CACHE.get(key) == null)
                            thumbAttempt(iv, Uri.parse(key), 360, false, 1, true);
                    });
                    break;
                }
            }
            return;
        }
        Bitmap result = bmp;
        for (WeakReference<ImageView> ref : ws) {
            ImageView iv = ref.get();
            if (iv != null) iv.post(() -> {
                if (key.equals(iv.getTag())) iv.setImageBitmap(result);
            });
        }
    }

    public static void thumb(ImageView iv, Uri uri, int px) {
        thumb(iv, uri, px, false);
    }

    public static void thumb(ImageView iv, Uri uri, int px, boolean video) {
        thumbAttempt(iv, uri, px, video, 0);
    }

    // v11: marcador intencional (pizarra + glifo) en vez del recuadro gris
    // fantasma. También cubre imágenes con transparencia total/parcial:
    // el fondo del mosaico ya no es gris, es blanco.
    private static Bitmap placeholder(boolean video) {
        Bitmap b = Bitmap.createBitmap(420, 420, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        c.drawColor(0xFF42577A);
        android.graphics.Paint paint = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFFFFFFFF);
        paint.setTextAlign(android.graphics.Paint.Align.CENTER);
        paint.setTextSize(150f);
        c.drawText(video ? "▶" : "▦", 210f, 275f, paint);
        return b;
    }
    private static final Bitmap PLACEHOLDER_IMG = placeholder(false);
    private static final Bitmap PLACEHOLDER_VID = placeholder(true);

    private static void thumbAttempt(ImageView iv, Uri uri, int px,
                                     boolean video, int attempt) {
        thumbAttempt(iv, uri, px, video, attempt, false);
    }

    private static void thumbAttempt(ImageView iv, Uri uri, int px,
                                     boolean video, int attempt, boolean cover) {
        String key = keyOf(uri);
        boolean sameKey = key.equals(iv.getTag());
        iv.setTag(key);
        Bitmap hit = cover ? COVER_CACHE.get(key) : null;
        if (hit == null) hit = CACHE.get(key);
        if (hit != null) {
            iv.setImageBitmap(hit);
            if (cover) COVER_CACHE.put(key, hit);
            return;
        }
        if (!sameKey || iv.getDrawable() == null) {
            // Vista reciclada de otro elemento: marcador pizarra con glifo
            // mientras llega la miniatura real (nunca gris vacío). Si ya
            // muestra el marcador de ESTA uri, se deja y se sigue cargando
            // (antes un retorno temprano dejaba el marcador para siempre
            // tras bajar/subir la lista: portadas desaparecidas, v12).
            iv.setBackgroundColor(0xFFFFFFFF);
            iv.setImageBitmap(video ? PLACEHOLDER_VID : PLACEHOLDER_IMG);
        }
        // Deduplicar: si ya hay una carga en curso para esta uri, esta
        // vista solo se apunta como espera; no se encola otra tarea.
        WAITERS.computeIfAbsent(key,
                k -> Collections.synchronizedList(new ArrayList<>()))
                .add(new WeakReference<>(iv));
        if (!IN_FLIGHT.add(key)) return;
        Context app = iv.getContext().getApplicationContext();
        int want = px > 420 ? px : 360;
        POOL.execute(new Task(0, () -> {
            Bitmap bmp = CACHE.get(key);
            if (bmp == null) bmp = loadThumb(app, uri, want);
            if (bmp != null) {
                CACHE.put(key, bmp);
                if (cover) COVER_CACHE.put(key, bmp);
            }
            IN_FLIGHT.remove(key);
            if (bmp != null) {
                notifyWaiters(key);
            } else if (attempt < 2) {
                // Reintento único por uri (no por vista), con espera.
                iv.postDelayed(() -> {
                    // Solo si la vista sigue mostrando ESTA uri: si se
                    // recicló para otra foto, no robársela (v12).
                    if (key.equals(iv.getTag()) && CACHE.get(key) == null)
                        thumbAttempt(iv, uri, px, video, attempt + 1, cover);
                }, 600L * (attempt + 1));
            } else {
                WAITERS.remove(key); // queda el marcador con glifo
            }
        }));
    }

    /** loadThumbnail con respaldos: tamaños menores, decodificar el flujo
     *  con muestreo + orientación EXIF, y fotograma de video. */
    private static Bitmap loadThumb(Context app, Uri uri, int px) {
        ContentResolver cr = app.getContentResolver();
        for (int size : new int[]{px, 256, 128}) {
            try {
                Bitmap b = cr.loadThumbnail(uri, new Size(size, size),
                        new CancellationSignal());
                if (b != null) return b;
            } catch (Exception ignored) {}
        }
        // Respaldo foto: decodificar con inSampleSize (PNG/JPG que
        // loadThumbnail rechaza, p. ej. iconos guardados como imagen).
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream in = cr.openInputStream(uri)) {
                if (in != null) BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                int sample = 1;
                while (bounds.outWidth / (sample * 2) >= px
                        && bounds.outHeight / (sample * 2) >= px) sample *= 2;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                Bitmap bmp;
                try (java.io.InputStream in = cr.openInputStream(uri)) {
                    bmp = in == null ? null
                            : BitmapFactory.decodeStream(in, null, opts);
                }
                if (bmp != null) return applyExif(app, uri, bmp);
            }
        } catch (Exception ignored) {}
        // Respaldo video: fotograma con MediaMetadataRetriever.
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(app, uri);
            Bitmap frame = mmr.getFrameAtTime(0,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame != null) {
                int w = frame.getWidth(), h = frame.getHeight();
                if (Math.max(w, h) > px) {
                    float sc = (float) px / Math.max(w, h);
                    frame = Bitmap.createScaledBitmap(frame,
                            Math.max(1, Math.round(w * sc)),
                            Math.max(1, Math.round(h * sc)), true);
                }
                return frame;
            }
        } catch (Exception ignored) {
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }
        return null;
    }

    private static Bitmap applyExif(Context app, Uri uri, Bitmap bmp) {
        try (java.io.InputStream in =
                     app.getContentResolver().openInputStream(uri)) {
            if (in == null) return bmp;
            int ori = new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int deg = ori == ExifInterface.ORIENTATION_ROTATE_90 ? 90
                    : ori == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : ori == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            if (deg == 0) return bmp;
            Matrix mx = new Matrix();
            mx.postRotate(deg);
            return Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), mx, true);
        } catch (Exception e) {
            return bmp;
        }
    }

    public static String fmtSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.0f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    public static String fmtDuration(long ms) {
        long s = ms / 1000;
        return String.format("%d:%02d", s / 60, s % 60);
    }
}
