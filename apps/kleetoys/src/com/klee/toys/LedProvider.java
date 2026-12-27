package com.klee.toys;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.app.PendingIntent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/** SystemUI icinde cizilen popup'in (QsDetailView) durum/komut kapisi. Yalniz STATUS_BAR_SERVICE izni olanlar (SystemUI) girebilir. */
public class LedProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://com.klee.toys.led");
    private static final String PERM = "android.permission.STATUS_BAR_SERVICE";
    /** Popup SystemUI'da canli ciziliyor; RemoteViews yenilemesi gerekmez. */
    static volatile boolean nativePopup;

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Context c = getContext();
        if (android.os.Binder.getCallingUid() != android.os.Process.myUid()) c.enforceCallingOrSelfPermission(PERM, "KleeToys");
        LedController led = LedController.get(c);
        nativePopup = true;
        if (!"state".equals(method)) {
            long id = android.os.Binder.clearCallingIdentity();
            try { c.startForegroundService(LedService.command(c, method, Integer.parseInt(arg))); }
            finally { android.os.Binder.restoreCallingIdentity(id); }
            return null;
        }
        Bundle b = new Bundle();
        b.putBoolean("on", led.isOn());
        b.putInt("mode", led.mode());
        b.putInt("anim", led.anim());
        b.putInt("accent", led.accent());
        b.putInt("level", led.levelIndex());
        b.putIntArray("colors", led.colors());
        if (!led.micOk()) b.putParcelable("ask", askMic(c));
        return b;
    }

    static PendingIntent askMic(Context c) {
        return PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class).setAction(MainActivity.ASK_MIC)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
