package com.klee.updater;

import android.Manifest;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SeslProgressBar;
import dev.oneuiproject.oneui.layout.ToolbarLayout;
import dev.oneuiproject.oneui.widget.CardItemView;
import dev.oneuiproject.oneui.widget.SwitchItemView;
import java.util.Map;
import kotlin.Unit;

/** Ayarlar > Yazilim guncelleme. Durum Updater'da; burasi gosterir ve komut verir. */
public class MainActivity extends AppCompatActivity {
    private Updater u;
    private boolean syncing;
    private final Runnable sync = this::sync;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        u = Updater.get(this);
        setContentView(R.layout.activity_main);
        ((ToolbarLayout) findViewById(R.id.toolbar)).setShowNavigationButtonAsBack(true);
        SwitchItemView auto = findViewById(R.id.auto), wifi = findViewById(R.id.wifi);
        auto.setSaveFromParentEnabled(false); wifi.setSaveFromParentEnabled(false);
        auto.setOnCheckedChangedListener((id, on) -> { if (!syncing) u.setAuto(on); return Unit.INSTANCE; });
        wifi.setOnCheckedChangedListener((id, on) -> { if (!syncing) u.setWifiOnly(on); return Unit.INSTANCE; });
        findViewById(R.id.revert).setOnClickListener(v -> ask(R.string.revert, getString(R.string.revert_ask), R.string.revert_ok, () -> u.command("revert")));
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0 && !u.prefs.getBoolean("asked", false)) {
            u.prefs.edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override protected void onStart() { super.onStart(); u.listen(sync); if (!u.busy()) u.refresh(); sync(); }
    @Override protected void onStop() { u.unlisten(sync); super.onStop(); }

    private void ask(int title, String text, int ok, Runnable r) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(text).setNegativeButton(R.string.cancel, null).setPositiveButton(ok, (d, w) -> r.run()).show();
    }
    private void download() {
        Runnable go = () -> startForegroundService(new Intent(this, DownloadService.class));
        if (u.wifiOnly() && u.metered()) ask(R.string.metered, getString(R.string.metered_ask, size()), R.string.b_down, go); else go.run();
    }
    private void reboot() { ask(R.string.b_reboot, getString(R.string.reboot_ask), R.string.b_reboot, () -> getSystemService(PowerManager.class).reboot(null)); }
    private String size() { return Formatter.formatShortFileSize(this, Long.parseLong(u.offer.get("size"))); }

    private void text(int id, String s) { TextView t = findViewById(id); t.setText(s); t.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE); }
    private void button(int id, int label, Runnable r) {
        Button b = findViewById(id); b.setVisibility(r == null ? View.GONE : View.VISIBLE);
        if (r != null) { b.setText(label); b.setOnClickListener(v -> r.run()); }
    }
    private void show(int id, boolean on) { findViewById(id).setVisibility(on ? View.VISIBLE : View.GONE); }

    private String errorText(String e) {
        switch (e == null ? "" : e) {
            case "network": return getString(R.string.e_net);
            case "no-space": return getString(R.string.e_space);
            case "bad-signature": case "bad-format": case "bad-image": return getString(R.string.e_bad);
            case "dev-module": return getString(R.string.e_dev);
            case "no-service": case "denied": return getString(R.string.e_service);
            default: return getString(R.string.e_other, e);
        }
    }

    private void sync() {
        syncing = true;
        Map<String, String> s = u.status; Map<String, String> o = u.offer; Updater.Phase p = u.phase;
        String base = s.getOrDefault("base", ""), active = s.getOrDefault("active", ""), title, detail = null, notes = null;
        switch (p) {
            case CHECKING: title = getString(R.string.s_check); break;
            case LATEST: title = getString(R.string.s_latest); break;
            case AVAILABLE: title = getString(R.string.s_new); detail = o.get("version") + " · " + size(); notes = u.notes("notes"); break;
            case RELEASE: title = getString(R.string.s_release); detail = getString(R.string.d_release, o.get("release")); notes = u.notes("release_notes"); break;
            case DOWNLOADING: title = getString(R.string.s_down); detail = o.get("version") + " · %" + u.percent; notes = u.notes("notes"); break;
            case VERIFYING: title = getString(R.string.s_verify); detail = o.get("version"); break;
            case READY: title = getString(R.string.s_ready); detail = getString(R.string.d_ready, s.get("staged")); break;
            case REVERT: title = getString(R.string.s_revert); detail = getString(R.string.d_revert); break;
            case ERROR: title = getString(R.string.s_error); detail = errorText(u.error); break;
            default: title = getString(R.string.s_idle);
        }
        text(R.id.version, active.isEmpty() ? base : active);
        text(R.id.state, title); text(R.id.detail, detail);
        show(R.id.notes_box, notes != null && !notes.isEmpty()); text(R.id.notes, notes);
        SeslProgressBar bar = findViewById(R.id.progress);
        bar.setVisibility(u.busy() ? View.VISIBLE : View.GONE);
        bar.setIndeterminate(p != Updater.Phase.DOWNLOADING); bar.setProgress(u.percent);
        Runnable check = () -> u.check(null);
        if (p == Updater.Phase.AVAILABLE) { button(R.id.main, R.string.b_down, this::download); button(R.id.second, 0, null); }
        else if (p == Updater.Phase.RELEASE) {
            String url = o.getOrDefault("release_url", "");
            button(R.id.main, R.string.b_page, !url.startsWith("https://") ? null : () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)))); button(R.id.second, R.string.b_check, check);
        } else if (p == Updater.Phase.READY || p == Updater.Phase.REVERT) {
            button(R.id.main, R.string.b_reboot, this::reboot); button(R.id.second, p == Updater.Phase.READY ? R.string.b_drop : R.string.b_keep, () -> u.command("cancel"));
        } else if (p == Updater.Phase.DOWNLOADING) { button(R.id.main, 0, null); button(R.id.second, R.string.cancel, () -> u.cancel = true); }
        else { button(R.id.main, R.string.b_check, u.busy() ? null : check); button(R.id.second, 0, null); }

        String rb = s.get("rolledback"), er = s.get("error");
        text(R.id.warn, rb != null ? getString(R.string.rolledback, rb) : er != null && active.isEmpty() && !er.equals("wrong-base") ? errorText(er) : null);
        ((SwitchItemView) findViewById(R.id.auto)).setChecked(u.auto());
        ((SwitchItemView) findViewById(R.id.wifi)).setChecked(u.wifiOnly());
        boolean can = !active.isEmpty() && !u.busy() && p != Updater.Phase.REVERT;
        show(R.id.revert_box, can);
        if (can) ((CardItemView) findViewById(R.id.revert)).setSummary(getString(R.string.revert_sum, s.getOrDefault("previous", "").isEmpty() ? base : s.get("previous")));
        long at = u.prefs.getLong("checked", 0);
        text(R.id.last, at == 0 ? null : getString(R.string.last, DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)));
        syncing = false;
    }
}
