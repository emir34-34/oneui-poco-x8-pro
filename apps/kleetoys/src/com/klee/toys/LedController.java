package com.klee.toys;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/** Isigin tek durum kaynagi: sayfa, hizli panel tusu ve popup yalniz bunu kullanir. */
final class LedController {
    static final int STATIC = 0, ANIM = 1, MUSIC = 2;
    static final int CUSTOM = -1;
    static final int[][] PRESETS = {
            {0xffff00, 0xff00ff, 0x00ffff, 0xffffff},
            {0xff0000, 0x0000ff, 0x00ff00, 0xffff00},
            {0xff0000, 0x0000ff, 0x0000ff, 0xff0000}};
    static final int[] PRESET_NAMES = {R.string.p_rainbow, R.string.p_four, R.string.p_mirror};
    static final int[] MODE_NAMES = {R.string.m_static, R.string.m_anim, R.string.m_music};
    static final int[] ANIM_NAMES = {R.string.a0, R.string.a1, R.string.a2, R.string.a3, R.string.a4, R.string.a5, R.string.a6};
    static final int[] SWATCH = {0xff0000, 0xff6000, 0xffff00, 0x00ff00, 0x00ffff, 0x0000ff, 0xff00ff, 0xffffff};
    static final int[] LEVELS = {20, 40, 60, 80, 100};

    private static LedController self;
    private final Context ctx;
    private final SharedPreferences sp;
    final Engine engine;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Runnable> listeners = new CopyOnWriteArraySet<>();
    private final Runnable notify = this::tell;

    static synchronized LedController get(Context c) {
        if (self == null) self = new LedController(c.getApplicationContext());
        return self;
    }

    private LedController(Context c) {
        ctx = c;
        sp = c.getSharedPreferences("klee", Context.MODE_PRIVATE);
        if (!sp.contains("music")) { // 0.5: mod 2 = HyperOS, 3 = bas
            int m = sp.getInt("mode", STATIC);
            sp.edit().putInt("mode", Math.min(m, MUSIC)).putInt("music", m == 3 ? 1 : 0).apply();
        }
        engine = new Engine(c);
        engine.led.brightness = level(brightness());
        engine.accent = accent();
    }

    private void tell() {
        for (Runnable r : listeners) r.run();
        ctx.getContentResolver().notifyChange(LedProvider.URI, null);
    }

    void listen(Runnable r) { listeners.add(r); }
    void unlisten(Runnable r) { listeners.remove(r); }
    private void changed() { main.removeCallbacks(notify); main.post(notify); }

    boolean isOn() { return engine.mode() != Engine.OFF; }
    int mode() { return sp.getInt("mode", STATIC); }
    int anim() { return Math.min(sp.getInt("anim", 0), Engine.ANIMS - 1); }
    int accent() { return sp.getInt("accent", 0x00ffff); }
    int brightness() { return sp.getInt("bri", 100); }
    boolean hyper() { return sp.getInt("music", 0) == 0 && Engine.hyperAvailable(ctx); }
    /** Yalniz bu animasyonlar secilen rengi kullanir. */
    boolean usesAccent() { return anim() == 0 || anim() == 2; }

    int[] colors() {
        int[] c = new int[4];
        for (int i = 0; i < 4; i++) c[i] = sp.getInt("c" + i, PRESETS[1][i]);
        return c;
    }

    int preset() {
        int[] c = colors();
        for (int i = 0; i < PRESETS.length; i++) if (Arrays.equals(c, PRESETS[i])) return i;
        return CUSTOM;
    }

    /** Parlaklik kademesi (0-4): en yakin olan. */
    int levelIndex() { return Math.max(0, Math.min(4, Math.round(brightness() / 20f) - 1)); }

    boolean canPlay() {
        return mode() != MUSIC || micOk();
    }

    boolean micOk() {
        return ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    void setMode(int m) { sp.edit().putInt("mode", m).apply(); refresh(); }
    void setAnim(int a) { sp.edit().putInt("anim", a).apply(); refresh(); }
    void setMusic(boolean hyper) { sp.edit().putInt("music", hyper ? 0 : 1).apply(); refresh(); }
    void setAccent(int c) { sp.edit().putInt("accent", c & 0xffffff).apply(); engine.accent = c & 0xffffff; changed(); }

    void setColors(int[] c) {
        SharedPreferences.Editor e = sp.edit();
        for (int i = 0; i < 4; i++) e.putInt("c" + i, c[i] & 0xffffff);
        e.apply();
        refresh();
    }

    void setBrightness(int v) {
        sp.edit().putInt("bri", v).apply();
        engine.led.brightness = level(v);
        changed();
    }

    private static float level(int v) { return Math.max(0.03f, v / 100f); }

    /** Isigi yakar; yalniz LedService on plana gectikten sonra cagirir. */
    void start() {
        sp.edit().putBoolean("run", true).apply();
        play();
        changed();
    }

    void stop() {
        sp.edit().putBoolean("run", false).apply();
        engine.stop();
        changed();
    }

    /** Sistem servisi yeniden baslattiysa devam edilsin mi. */
    boolean wasRunning() { return sp.getBoolean("run", false); }

    private void refresh() { if (isOn()) play(); changed(); }

    private void play() {
        if (!canPlay()) { engine.stop(); return; }
        switch (mode()) {
            case ANIM: engine.setAnim(anim()); break;
            case MUSIC: engine.setMusic(hyper()); break;
            default: engine.setStatic(colors());
        }
    }
}
