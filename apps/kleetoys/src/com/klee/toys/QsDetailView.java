package com.klee.toys;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.appcompat.widget.SeslSeekBar;
import androidx.appcompat.widget.SwitchCompat;

/**
 * Hizli panel popup'inin icerigi. SystemUI surecinde calisir (ROM'daki KleeDetail bu sinifi APK'dan yukler),
 * bu yuzden LedController.get() KULLANILMAZ; durum ve komutlar LedProvider uzerinden gider.
 */
public class QsDetailView extends FrameLayout {
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler io;
    private final ViewGroup modes, styles, colors;
    private final View stylesScroll;
    private final SeslSeekBar bri;
    private final SwitchCompat power;
    private boolean on;
    private int mode, anim, accent, level = 4;
    private int[] c = new int[4];
    private PendingIntent ask;
    private boolean dragging;
    private int sent; // yanit bekleyen komutlar: eski durum gelip secimi geri atlatmasin

    private final ContentObserver observer = new ContentObserver(main) { @Override public void onChange(boolean self) { load(); } };

    public QsDetailView(Context pkg) {
        super(theme(pkg));
        LayoutInflater.from(getContext()).inflate(R.layout.qs_native, this, true);
        modes = findViewById(R.id.modes); styles = findViewById(R.id.styles); colors = findViewById(R.id.colors);
        stylesScroll = findViewById(R.id.styles_scroll); bri = findViewById(R.id.bri);
        power = findViewById(R.id.power_switch);
        findViewById(R.id.power).setOnClickListener(v -> {
            if (!on && mode == LedController.MUSIC && ask != null) choose(mode); else send(on ? LedService.STOP : LedService.ON, 0);
        });
        for (int i = 0; i < 3; i++) { final int m = i; chip(modes, LedController.MODE_NAMES[i], true, () -> choose(m)); }
        for (int s : LedController.SWATCH) {
            View v = LayoutInflater.from(getContext()).inflate(R.layout.qs_color, colors, false);
            ((ImageView) v.findViewById(R.id.dot)).setColorFilter(0xff000000 | s);
            v.setContentDescription(getContext().getString(R.string.cat_colors) + String.format(" #%06X", s));
            v.setOnClickListener(x -> {
                if (mode == LedController.ANIM) accent = s; else c = new int[]{s, s, s, s};
                send(LedService.COLOR, s);
            });
            colors.addView(v);
        }
        bri.setMax(4);
        bri.setThumb(getContext().getDrawable(R.drawable.qs_thumb));
        bri.setThumbTintList(null);
        bri.setOnSeekBarChangeListener(new SeslSeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeslSeekBar s, int v, boolean user) {
                if (user && v != level) { level = v; send(LedService.BRI, LedController.LEVELS[v]); }
            }
            @Override public void onStartTrackingTouch(SeslSeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeslSeekBar s) { dragging = false; }
        });
        setAlpha(0); // ilk durum gelene kadar yanlis secim gorunmesin
    }

    /** Panel her iki temada da koyu zeminli, yazilar beyaz: gece kaynaklari sabit. */
    private static Context theme(Context pkg) {
        Configuration cf = new Configuration(pkg.getResources().getConfiguration());
        cf.uiMode = (cf.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_YES;
        return new ContextThemeWrapper(pkg.createConfigurationContext(cf), R.style.KleeTheme);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        thread = new HandlerThread("klee-popup"); thread.start(); io = new Handler(thread.getLooper());
        getContext().getContentResolver().registerContentObserver(LedProvider.URI, false, observer);
        load();
    }

    @Override protected void onDetachedFromWindow() {
        getContext().getContentResolver().unregisterContentObserver(observer);
        thread.quitSafely(); io = null;
        super.onDetachedFromWindow();
    }

    private void load() {
        if (io != null) io.post(() -> {
            Bundle b = ask("state", null);
            if (b != null) main.post(() -> apply(b));
        });
    }

    private Bundle ask(String method, String arg) {
        try { return getContext().getContentResolver().call(LedProvider.URI, method, arg, null); }
        catch (RuntimeException e) { Log.w("klee-led", "popup: " + method, e); return null; }
    }

    /** Ekran hemen degisir, komut arka planda gider. */
    private void send(String action, int value) {
        on = !LedService.STOP.equals(action); // servis her komutta isigi yakar
        render();
        if (io == null) return;
        sent++;
        io.post(() -> { ask(action, String.valueOf(value)); main.postDelayed(() -> { if (--sent == 0) load(); }, 250); });
    }

    private void apply(Bundle b) {
        if (sent > 0 || dragging) return;
        b.setClassLoader(getClass().getClassLoader());
        on = b.getBoolean("on"); mode = b.getInt("mode"); anim = b.getInt("anim"); accent = b.getInt("accent"); level = b.getInt("level");
        c = b.getIntArray("colors");
        ask = b.getParcelable("ask", PendingIntent.class);
        render();
        if (getAlpha() == 0) animate().alpha(1).setDuration(120);
    }

    private void choose(int m) {
        if (m == LedController.MUSIC && ask != null) { // ses izni yok: sayfada sorulur
            try { ask.send(); getContext().sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)); }
            catch (Exception e) { Log.w("klee-led", "izin sayfasi", e); }
            return;
        }
        mode = m;
        send(LedService.MODE, m);
    }

    private void chip(ViewGroup to, int text, boolean fill, Runnable r) {
        TextView t = (TextView) LayoutInflater.from(getContext()).inflate(fill ? R.layout.qs_chip : R.layout.qs_chip_wrap, to, false);
        t.setText(text);
        t.setOnClickListener(v -> r.run());
        to.addView(t);
    }

    private void select(ViewGroup g, int sel) {
        for (int i = 0; i < g.getChildCount(); i++) {
            TextView t = (TextView) g.getChildAt(i);
            t.setBackgroundResource(i == sel ? R.drawable.chip_on : R.drawable.chip_off);
            t.setTextColor(0xfffcfcff);
            t.setSelected(i == sel);
        }
    }

    private int shownFor = -1;

    private void render() {
        power.setChecked(on);
        ((TextView) findViewById(R.id.power_text)).setText(on ? R.string.on : R.string.off);
        findViewById(R.id.power).setContentDescription(getContext().getString(R.string.title) + ", " + getContext().getString(on ? R.string.on : R.string.off));
        select(modes, mode);
        if (shownFor != mode) { // alt satir moda gore: hazir renkler ya da animasyonlar
            shownFor = mode;
            styles.removeAllViews();
            if (mode == LedController.STATIC) for (int i = 0; i < 3; i++) {
                final int p = i;
                chip(styles, LedController.PRESET_NAMES[i], false, () -> { c = LedController.PRESETS[p].clone(); send(LedService.PRESET, p); });
            } else if (mode == LedController.ANIM) for (int i = 0; i < Engine.ANIMS; i++) {
                final int a = i;
                chip(styles, LedController.ANIM_NAMES[i], false, () -> { anim = a; send(LedService.ANIM, a); });
            }
            final int at = mode == LedController.ANIM ? anim : 0;
            stylesScroll.setScrollX(0);
            stylesScroll.post(() -> { // secili animasyon ekran disinda kalmasin
                View v = styles.getChildAt(at);
                if (v != null && v.getRight() > stylesScroll.getWidth()) stylesScroll.scrollTo(v.getLeft() - stylesScroll.getWidth() / 4, 0);
            });
        }
        stylesScroll.setVisibility(mode == LedController.MUSIC ? GONE : VISIBLE);
        int preset = LedController.CUSTOM;
        for (int i = 0; i < 3; i++) if (java.util.Arrays.equals(c, LedController.PRESETS[i])) preset = i;
        select(styles, mode == LedController.ANIM ? anim : preset);

        boolean useColor = mode == LedController.STATIC || mode == LedController.ANIM && (anim == 0 || anim == 2);
        colors.setVisibility(useColor ? VISIBLE : mode == LedController.MUSIC ? GONE : INVISIBLE);
        int sel = mode == LedController.ANIM ? accent : c[0] == c[1] && c[1] == c[2] && c[2] == c[3] ? c[0] : -1;
        for (int i = 0; i < colors.getChildCount(); i++)
            colors.getChildAt(i).findViewById(R.id.ring).setVisibility(LedController.SWATCH[i] == sel ? VISIBLE : INVISIBLE);
        if (!dragging && bri.getProgress() != level) bri.setProgress(level);
    }
}
