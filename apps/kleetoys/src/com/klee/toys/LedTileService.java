package com.klee.toys;

import android.content.Intent;
import android.graphics.Color;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;
import android.widget.RemoteViews;

/**
 * Hizli panel tusu. sem* metotlari Samsung'un TileService eklentileri: Android SDK'sinda olmadiklari icin
 * @Override yazilamiyor, framework ayni imzayi ezdigimiz icin cagiriyor (proguard.pro adlari korur).
 */
public class LedTileService extends TileService {
    private final Runnable sync = this::sync;

    // Popup acilinca SystemUI onStopListening cagirir; popup canli kalsin diye dinleme servis yasadikca surer.
    @Override public void onCreate() { super.onCreate(); LedController.get(this).listen(sync); }
    @Override public void onStartListening() { sync(); }
    @Override public void onDestroy() { LedController.get(this).unlisten(sync); super.onDestroy(); }

    @Override public void onClick() { toggle(!LedController.get(this).isOn()); }

    private void toggle(boolean on) {
        if (!on) LedService.turnOff(this);
        else if (LedController.get(this).canPlay()) LedService.turnOn(this);
        else startActivityAndCollapse(LedProvider.askMic(this));
    }

    private void sync() {
        LedController led = LedController.get(this);
        Tile t = getQsTile();
        if (t != null) {
            t.setState(led.isOn() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            t.setSubtitle(getString(led.isOn() ? LedController.MODE_NAMES[led.mode()] : R.string.off));
            t.updateTile();
        }
        try {
            if (!LedProvider.nativePopup) TileService.class.getMethod("semUpdateDetailView").invoke(this);
            TileService.class.getMethod("semFireToggleStateChanged", boolean.class, boolean.class).invoke(this, led.isOn(), true);
        } catch (ReflectiveOperationException e) { Log.w("klee-led", "popup yenilenemedi", e); }
    }

    // ---------------- Samsung popup'i ----------------
    public CharSequence semGetDetailViewTitle() { return getString(R.string.title); }
    public Intent semGetSettingsIntent() { return new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }
    // One UI 9 popup'i anahtari yalniz acilirken okuyor; canli kalsin diye anahtar QsDetailView'in icinde.
    public boolean semIsToggleButtonExists() { return false; }
    public boolean semIsToggleButtonChecked() { return LedController.get(this).isOn(); }
    public void semSetToggleButtonChecked(boolean on) { toggle(on); }

    public RemoteViews semGetDetailView() {
        LedController led = LedController.get(this);
        int mode = led.mode();
        RemoteViews v = new RemoteViews(getPackageName(), R.layout.qs_detail);

        for (int i = 0; i < 3; i++) {
            RemoteViews b = chip(R.layout.qs_chip, getString(LedController.MODE_NAMES[i]), i == mode, LedService.MODE, i);
            boolean mic = i == LedController.MUSIC && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0;
            if (mic) b.setOnClickPendingIntent(R.id.chip, LedProvider.askMic(this));
            v.addView(R.id.modes, b);
        }

        if (mode == LedController.ANIM) {
            RemoteViews row = null;
            for (int i = 0; i < Engine.ANIMS; i++) {
                if (i % 2 == 0) { row = new RemoteViews(getPackageName(), R.layout.qs_row); v.addView(R.id.styles, row(row, i, led)); }
            }
        } else if (mode == LedController.STATIC) {
            RemoteViews row = new RemoteViews(getPackageName(), R.layout.qs_row);
            for (int i = 0; i < 3; i++)
                row.addView(R.id.row, chip(R.layout.qs_chip, getString(LedController.PRESET_NAMES[i]), i == led.preset(), LedService.PRESET, i));
            v.addView(R.id.styles, row);
        }
        v.setViewVisibility(R.id.styles, mode == LedController.MUSIC ? 8 : 0);

        boolean colors = mode == LedController.STATIC || mode == LedController.ANIM && led.usesAccent();
        v.setViewVisibility(R.id.colors, colors ? 0 : 8);
        if (colors) {
            int[] c = led.colors();
            int sel = mode == LedController.ANIM ? led.accent() : c[0] == c[1] && c[1] == c[2] && c[2] == c[3] ? c[0] : -1;
            for (int s : LedController.SWATCH) {
                RemoteViews d = new RemoteViews(getPackageName(), R.layout.qs_color);
                d.setInt(R.id.dot, "setColorFilter", Color.BLACK | s);
                d.setViewVisibility(R.id.ring, s == sel ? 0 : 4);
                d.setContentDescription(R.id.dot, getString(R.string.cat_colors) + String.format(" #%06X", s));
                d.setOnClickPendingIntent(R.id.color, LedService.pending(this, LedService.COLOR, s));
                v.addView(R.id.colors, d);
            }
        }

        for (int i = 0; i < 5; i++) {
            RemoteViews b = new RemoteViews(getPackageName(), R.layout.qs_level);
            b.setInt(R.id.bar, "setBackgroundResource", i <= led.levelIndex() ? R.drawable.qs_level_on : R.drawable.qs_level_off);
            b.setContentDescription(R.id.level, getString(R.string.brightness) + " " + LedController.LEVELS[i] + "%");
            b.setOnClickPendingIntent(R.id.level, LedService.pending(this, LedService.BRI, LedController.LEVELS[i]));
            v.addView(R.id.levels, b);
        }
        return v;
    }

    private RemoteViews row(RemoteViews row, int first, LedController led) {
        for (int i = first; i < Math.min(first + 2, Engine.ANIMS); i++)
            row.addView(R.id.row, chip(R.layout.qs_chip, getString(LedController.ANIM_NAMES[i]), i == led.anim(), LedService.ANIM, i));
        return row;
    }

    private RemoteViews chip(int layout, String text, boolean on, String action, int value) {
        RemoteViews b = new RemoteViews(getPackageName(), layout);
        b.setTextViewText(R.id.chip, text);
        b.setTextColor(R.id.chip, 0xffffffff);
        b.setInt(R.id.chip, "setBackgroundResource", on ? R.drawable.chip_on : R.drawable.chip_off);
        b.setOnClickPendingIntent(R.id.chip, LedService.pending(this, action, value));
        return b;
    }
}
