package com.klee.updater;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;

/** Ayarlar aramasinda "Yazilim guncellemesi" sonucu. Samsung'da bunu FotaAgent sagliyordu; sutunlar ve call() yanitlari onunkiyle ayni. */
public class SearchProvider extends ContentProvider {
    static final String[] RAW = {"rank", "title", "summaryOn", "summaryOff", "entries", "keywords", "screenTitle", "className", "iconResId",
        "intentAction", "intentTargetPackage", "intentTargetClass", "key", "user_id", "payload_type", "payload"};

    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        String path = String.valueOf(u.getPath());
        if (path.endsWith("/indexables_raw")) {
            MatrixCursor c = new MatrixCursor(RAW); Context x = getContext(); Object[] r = new Object[RAW.length];
            r[1] = r[6] = x.getString(R.string.title); r[5] = x.getString(R.string.search_keywords); r[8] = R.drawable.ic_update;
            r[9] = "com.wssyncmldm.SOFTWARE_UPDATE_SETTINGS"; r[10] = x.getPackageName(); r[11] = MainActivity.class.getName(); r[12] = "update_check_screen";
            c.addRow(r); return c;
        }
        return path.endsWith("/non_indexables_key") ? new MatrixCursor(new String[]{"key"}) : null;
    }

    @Override public Bundle call(String m, String arg, Bundle b) {
        if (b == null) b = new Bundle();
        String loc = getContext().getResources().getConfiguration().getLocales().toString();
        switch (m) {
            case "secGetVersion": b.putString("key_version", "1"); return b;
            case "secCheckLocale": b.putString("key_locale", loc); return b;
            case "secGetFingerprint":
                long v = 0; try { v = getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0).getLongVersionCode(); } catch (Exception e) { }
                b.putString("key_fingerprint", v + loc); return b;
            default: return super.call(m, arg, b);
        }
    }

    @Override public String getType(Uri u) { return "vnd.android.cursor.dir/indexables_raw"; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
