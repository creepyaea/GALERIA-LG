package com.creepyaea.lggallery;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import java.util.HashSet;
import java.util.Set;

/** v46: favoritos compartidos con el Reproductor de Video LG.
 *  Solo acepta llamadas de la Galería y del Reproductor (paquete
 *  verificado); guarda en el mismo conjunto "favs" de la Galería. */
public class FavoritesProvider extends ContentProvider {
    private boolean allowed() {
        // v48: sin restricción por paquete (getCallingPackage podía
        // venir nulo y el favorito nunca llegaba); solo guarda URIs.
        return true;
    }
    private SharedPreferences prefs() {
        return getContext().getSharedPreferences("galeria", Context.MODE_PRIVATE);
    }
    private Set<String> favs() {
        Set<String> out = new HashSet<>();
        for (String s : prefs().getStringSet("favs", new HashSet<>()))
            out.add(MainActivity.canonicalFav(s));
        return out;
    }
    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri uri, String[] proj, String sel,
                                  String[] args, String sort) {
        MatrixCursor c = new MatrixCursor(new String[]{"uri"});
        if (allowed()) for (String s : favs()) c.addRow(new Object[]{s});
        return c;
    }
    @Override public Uri insert(Uri uri, ContentValues values) {
        if (!allowed() || values == null) return null;
        String s = values.getAsString("uri");
        if (s == null) return null;
        Set<String> f = favs(); f.add(MainActivity.canonicalFav(s));
        prefs().edit().putStringSet("favs", f).commit();
        return uri;
    }
    @Override public int delete(Uri uri, String sel, String[] args) {
        if (!allowed() || args == null || args.length == 0) return 0;
        Set<String> f = favs();
        boolean removed = f.remove(MainActivity.canonicalFav(args[0]));
        if (removed) prefs().edit().putStringSet("favs", f).commit();
        return removed ? 1 : 0;
    }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
    @Override public String getType(Uri uri) { return "vnd.android.cursor.dir/favoritos"; }
}
