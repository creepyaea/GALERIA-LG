package com.creepyaea.lggallery;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.Set;

/** v48: el Reproductor manda cada ★ por broadcast explícito además
 *  del proveedor y del archivo compartido; aquí se guarda en el
 *  mismo conjunto "favs" que muestra Favoritos. */
public class FavoritesReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent i) {
        if (i == null) return;
        String uri = i.getStringExtra("uri");
        if (uri == null) return;
        boolean fav = i.getBooleanExtra("fav", true);
        SharedPreferences p = ctx.getSharedPreferences("galeria", Context.MODE_PRIVATE);
        Set<String> f = new HashSet<>();
        for (String s : p.getStringSet("favs", new HashSet<>()))
            f.add(MainActivity.canonicalFav(s));
        String key = MainActivity.canonicalFav(uri);
        if (fav) f.add(key); else f.remove(key);
        p.edit().putStringSet("favs", f).commit();
        Media.dataDirty = true;
    }
}
