package com.klee.toys;

import android.Manifest;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SeslSeekBar;
import androidx.appcompat.widget.SeslSwitchBar;
import androidx.picker3.app.SeslColorPickerDialog;
import dev.oneuiproject.oneui.layout.ToolbarLayout;
import dev.oneuiproject.oneui.widget.RadioItemView;
import dev.oneuiproject.oneui.widget.RadioItemViewGroup;
import java.util.function.IntConsumer;

/** Samsung Ayarlar'dan acilan sayfa. Durum LedController'da; burasi yalniz gosterir ve komut verir. */
public class MainActivity extends AppCompatActivity {
    static final String ASK_MIC = "com.klee.toys.ASK_MIC";
    private static final int[] MODE_ICONS = {R.drawable.ic_mode_static, R.drawable.ic_mode_anim, R.drawable.ic_mode_music};
    private static final int[] CORNER_NAMES = {R.string.c_tl, R.string.c_tr, R.string.c_br, R.string.c_bl};

    private LedController led;
    private SeslSwitchBar sw;
    private SeslSeekBar bri;
    private TextView briText;
    private ViewGroup modes, presets, corners, accents;
    private RadioItemViewGroup anims, musics;
    private boolean syncing;
    private final Runnable sync = this::sync;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        led = LedController.get(this);
        setContentView(R.layout.activity_main);
        ToolbarLayout tb = findViewById(R.id.toolbar);
        tb.setShowNavigationButtonAsBack(true);
        sw = tb.getSwitchBar();
        modes = findViewById(R.id.modes); presets = findViewById(R.id.presets); corners = findViewById(R.id.corners);
        accents = findViewById(R.id.accents); anims = findViewById(R.id.anims); musics = findViewById(R.id.musics);
        bri = findViewById(R.id.bri); briText = findViewById(R.id.bri_text);

        sw.addOnSwitchChangeListener((v, on) -> { if (!syncing) power(on); });
        ((RingPreviewView) findViewById(R.id.preview)).setOnCorner(this::pickCorner);

        for (int i = 0; i < 3; i++) {
            final int m = i;
            View v = add(modes, R.layout.item_mode, LedController.MODE_NAMES[i], () -> choose(m));
            ((ImageView) v.findViewById(R.id.icon)).setImageResource(MODE_ICONS[i]);
        }
        for (int i = 0; i < 3; i++) {
            final int[] c = LedController.PRESETS[i];
            dot(add(presets, R.layout.item_dot, LedController.PRESET_NAMES[i], () -> led.setColors(c)), false, c);
        }
        for (int i = 0; i < 4; i++) { final int k = i; add(corners, R.layout.item_dot, CORNER_NAMES[i], () -> pickCorner(k)); }
        for (int c : LedController.SWATCH) add(accents, R.layout.item_dot, 0, () -> led.setAccent(c));
        add(accents, R.layout.item_dot, 0, () -> pick(led.accent(), led::setAccent));

        for (int i = 0; i < Engine.ANIMS; i++) radio(anims, i, getString(LedController.ANIM_NAMES[i]), null);
        radio(musics, 0, "HyperOS", getString(R.string.hyper_sum));
        radio(musics, 1, getString(R.string.m_klee), getString(R.string.bass_sum));
        anims.setOnCheckedChangeListener((g, id) -> { if (!syncing && id > 0) led.setAnim(id - 1); });
        musics.setOnCheckedChangeListener((g, id) -> {
            if (syncing || id <= 0) return;
            if (id == 1 && !Engine.hyperAvailable(this)) { toast(R.string.no_hyper); sync(); return; }
            led.setMusic(id == 1);
        });

        bri.setOnSeekBarChangeListener(new SeslSeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeslSeekBar s, int v, boolean user) { if (user) led.setBrightness(v); }
            @Override public void onStartTrackingTouch(SeslSeekBar s) { }
            @Override public void onStopTrackingTouch(SeslSeekBar s) { }
        });
        findViewById(R.id.qs_add).setOnClickListener(v -> getSystemService(StatusBarManager.class).requestAddTileService(
                new ComponentName(this, LedTileService.class), getString(R.string.title), Icon.createWithResource(this, R.drawable.ic_qs_led),
                getMainExecutor(), r -> { if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) toast(R.string.qs_added); }));
        if (b == null) handle(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handle(i); }
    private void handle(Intent i) { if (ASK_MIC.equals(i.getAction())) choose(LedController.MUSIC); }

    @Override protected void onStart() { super.onStart(); led.listen(sync); sync(); }
    @Override protected void onStop() { led.unlisten(sync); super.onStop(); }

    // ---------------- Komutlar ----------------
    private void power(boolean on) {
        if (!on) LedService.turnOff(this);
        else if (led.canPlay()) LedService.turnOn(this);
        else { askMic(); sync(); }
    }

    /** Muzik modu ses izni ister; izin yoksa once sorulur, verilmezse mod degismez. */
    private void choose(int mode) {
        if (mode == LedController.MUSIC && !micOk()) { askMic(); return; }
        led.setMode(mode);
        if (led.isOn()) LedService.turnOn(this); // on plan turu moda gore degisir
    }

    private boolean micOk() { return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
    private void askMic() { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1); }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code != 1) return;
        if (micOk()) choose(LedController.MUSIC); else toast(R.string.mic);
    }

    private void pickCorner(int k) {
        int[] c = led.colors();
        pick(c[k], v -> { int[] n = led.colors(); n[k] = v; led.setColors(n); });
    }

    private void pick(int now, IntConsumer done) {
        SeslColorPickerDialog d = new SeslColorPickerDialog(this, c -> done.accept(c & 0xffffff), now | 0xff000000, new int[0], false);
        d.setTransparencyControlEnabled(false);
        d.show();
    }

    private void toast(int s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ---------------- Gorunum ----------------
    private View add(ViewGroup to, int layout, int label, Runnable click) {
        View v = getLayoutInflater().inflate(layout, to, false);
        TextView t = v.findViewById(R.id.label);
        if (label == 0) t.setVisibility(View.GONE); else t.setText(label);
        v.setOnClickListener(x -> click.run());
        to.addView(v);
        return v;
    }

    private void radio(RadioItemViewGroup g, int i, String title, String sum) {
        RadioItemView v = new RadioItemView(this, null);
        v.setId(i + 1);
        v.setSaveFromParentEnabled(false); // secim LedController'dan gelir
        v.setTitle(title);
        if (sum != null) v.setSummary(sum);
        v.setShowTopDivider(i > 0);
        g.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void dot(View v, boolean selected, int... c) {
        ((ImageView) v.findViewById(R.id.dot)).setImageDrawable(new DotsDrawable(getColor(R.color.klee_dot_edge), c));
        v.findViewById(R.id.ring).setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        v.setSelected(selected);
    }

    private void show(int id, boolean on) { findViewById(id).setVisibility(on ? View.VISIBLE : View.GONE); }

    private void sync() {
        syncing = true;
        int mode = led.mode();
        sw.setChecked(led.isOn());
        for (int i = 0; i < 3; i++) {
            ((CompoundButton) modes.getChildAt(i).findViewById(R.id.radio)).setChecked(i == mode);
            modes.getChildAt(i).setSelected(i == mode);
        }
        show(R.id.sec_static, mode == LedController.STATIC);
        show(R.id.sec_anim, mode == LedController.ANIM);
        show(R.id.sec_accent, led.usesAccent());
        show(R.id.sec_music, mode == LedController.MUSIC);

        int[] c = led.colors();
        for (int i = 0; i < 3; i++) dot(presets.getChildAt(i), i == led.preset(), LedController.PRESETS[i]);
        for (int i = 0; i < 4; i++) dot(corners.getChildAt(i), false, c[i]);
        boolean known = false;
        int n = LedController.SWATCH.length;
        for (int i = 0; i < n; i++) {
            boolean s = LedController.SWATCH[i] == led.accent();
            known |= s;
            dot(accents.getChildAt(i), s, LedController.SWATCH[i]);
            accents.getChildAt(i).setContentDescription(String.format("#%06X", LedController.SWATCH[i]));
        }
        dot(accents.getChildAt(n), !known, (int[]) null);
        accents.getChildAt(n).setContentDescription(getString(R.string.p_custom));

        anims.check(led.anim() + 1);
        musics.check(led.hyper() ? 1 : 2);
        if (bri.getProgress() != led.brightness()) bri.setProgress(led.brightness());
        briText.setText(led.brightness() + "%");
        syncing = false;
    }
}
