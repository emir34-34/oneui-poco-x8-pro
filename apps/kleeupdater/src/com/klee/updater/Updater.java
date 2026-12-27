package com.klee.updater;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tek durum kaynagi: denetle, indir, kleeupd'ye ver. Sayfa, gunluk is ve bildirimler bunu kullanir. */
final class Updater {
    private static final String BASE_URL = "https://github.com/emir34-34/oneui-poco-x8-pro/releases/download/updates/";
    enum Phase { IDLE, CHECKING, LATEST, AVAILABLE, RELEASE, DOWNLOADING, VERIFYING, READY, REVERT, ERROR }
    private static Updater me;

    final Context c;
    final SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Set<Runnable> listeners = new LinkedHashSet<>();
    volatile Phase phase = Phase.IDLE;
    volatile String error;               // hata kodu
    volatile int percent;
    volatile boolean cancel;
    volatile Map<String, String> status = new HashMap<>();
    volatile Map<String, String> offer;  // son dogrulanmis manifest
    private volatile byte[] raw;

    static synchronized Updater get(Context c) { if (me == null) me = new Updater(c.getApplicationContext()); return me; }
    private Updater(Context c) { this.c = c; prefs = c.getSharedPreferences("updater", 0); }

    void listen(Runnable r) { listeners.add(r); }
    void unlisten(Runnable r) { listeners.remove(r); }
    private void changed() { ui.post(() -> { for (Runnable r : listeners.toArray(new Runnable[0])) r.run(); }); }
    private void set(Phase p, String e) { phase = p; error = e; changed(); }
    boolean busy() { return phase == Phase.CHECKING || phase == Phase.DOWNLOADING || phase == Phase.VERIFYING; }

    // ---------------- Ayarlar ----------------
    boolean auto() { return prefs.getBoolean("auto", true); }
    boolean wifiOnly() { return prefs.getBoolean("wifi", true); }
    void setAuto(boolean v) { prefs.edit().putBoolean("auto", v).apply(); schedule(true); }
    void setWifiOnly(boolean v) { prefs.edit().putBoolean("wifi", v).apply(); schedule(true); }

    void schedule(boolean force) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (!auto()) { js.cancel(1); return; }
        if (!force && js.getPendingJob(1) != null) return;
        js.schedule(new JobInfo.Builder(1, new ComponentName(c, CheckJob.class)).setPeriodic(24 * 3600_000L).setPersisted(true)
                .setRequiredNetworkType(wifiOnly() ? JobInfo.NETWORK_TYPE_UNMETERED : JobInfo.NETWORK_TYPE_ANY).build());
    }

    // ---------------- Durum ----------------
    /** Servisin durumunu okur; bekleyen yama ya da geri alma varsa asama ona gore belirlenir. */
    void refresh() { bg.execute(this::readStatus); }
    private void readStatus() {
        status = Daemon.status();
        if (status.containsKey("staged")) phase = Phase.READY;
        else if (status.containsKey("revert")) phase = Phase.REVERT;
        else if (phase == Phase.READY || phase == Phase.REVERT) phase = Phase.IDLE;
        changed();
    }

    void check(Runnable done) {
        if (busy()) { if (done != null) done.run(); return; }
        set(Phase.CHECKING, null);
        bg.execute(() -> { doCheck(); if (done != null) ui.post(done); });
    }

    private void doCheck() {
        readStatus();
        if (phase == Phase.READY || phase == Phase.REVERT) return;
        if (!status.containsKey("base")) { set(Phase.ERROR, "no-service"); return; }
        phase = Phase.CHECKING;
        byte[] m;
        try { m = fetch("klee-update.txt"); }
        catch (IOException e) { set(Phase.ERROR, "network"); return; }
        prefs.edit().putLong("checked", System.currentTimeMillis()).apply();
        String e = m == null ? "none" : Daemon.call("check", m, null);
        Map<String, String> f = m == null ? new HashMap<>() : fields(m);
        if (e == null) {
            if (status.containsKey("devmodule")) { set(Phase.ERROR, "dev-module"); return; }
            raw = m; offer = f; set(Phase.AVAILABLE, null); return;
        }
        // Yama bu tabana uygun degil / yeni degil: imza saglamsa buyuk surum duyurusuna bak
        boolean signed = e.equals("no-patch") || e.equals("wrong-base") || e.equals("not-newer");
        if (signed && number(f.get("release")) > number(status.get("base"))) { offer = f; set(Phase.RELEASE, null); return; }
        offer = null;
        if (signed || e.equals("none")) set(Phase.LATEST, null); else set(Phase.ERROR, e);
    }

    // ---------------- Indirme ----------------
    boolean metered() { return c.getSystemService(ConnectivityManager.class).isActiveNetworkMetered(); }

    /** DownloadService icinden cagrilir. */
    void download(Runnable done) {
        if (phase != Phase.AVAILABLE || raw == null) { done.run(); return; }
        cancel = false; percent = 0; set(Phase.DOWNLOADING, null);
        bg.execute(() -> { doDownload(); ui.post(done); });
    }

    private void doDownload() {
        Map<String, String> o = offer; File f = new File(c.getCacheDir(), "patch.part");
        long size = Long.parseLong(o.get("size")); String name = o.get("file"), tag = o.get("sha256");
        if (name == null || !name.matches("[A-Za-z0-9._-]+")) { set(Phase.ERROR, "bad-format"); return; }
        if (!tag.equals(prefs.getString("part", ""))) { f.delete(); prefs.edit().putString("part", tag).commit(); }   // baska surumun yarim dosyasi
        try {
            if (f.length() > size) f.delete();
            if (c.getCacheDir().getUsableSpace() < 2 * size - f.length() + (64L << 20)) { set(Phase.ERROR, "no-space"); return; }
            if (f.length() < size) fetchTo(name, f, size);
        } catch (IOException e) {
            android.util.Log.w("KleeUpdater", "indirme: " + e);
            if (cancel) set(Phase.AVAILABLE, null); else set(Phase.ERROR, "network");   // yarim dosya kalir, sonra kaldigi yerden surer
            return;
        }
        set(Phase.VERIFYING, null);
        String e = Daemon.call("stage", raw, f);
        f.delete();
        if (e != null) { set(Phase.ERROR, e); return; }
        phase = Phase.IDLE; readStatus();
    }

    private void fetchTo(String name, File f, long size) throws IOException {
        long at = f.length();
        HttpURLConnection h = open(name);
        if (at > 0) h.setRequestProperty("Range", "bytes=" + at + "-");
        try {
            int code = h.getResponseCode();
            if (code == 200) at = 0; else if (code != 206) throw new IOException("HTTP " + code);
            try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(f, at > 0)) {
                byte[] b = new byte[1 << 16]; int n;
                while ((n = in.read(b)) > 0) {
                    if (cancel) throw new IOException("iptal");
                    if ((at += n) > size) throw new IOException("fazla veri");
                    out.write(b, 0, n);
                    int p = (int) (at * 100 / size); if (p != percent) { percent = p; changed(); }
                }
                out.getFD().sync();
            }
            if (at != size) throw new IOException("eksik: " + at + "/" + size);
        } finally { h.disconnect(); }
    }

    /** null = dosya yok (henuz guncelleme yayinlanmamis). */
    private byte[] fetch(String name) throws IOException {
        HttpURLConnection h = open(name);
        try {
            int code = h.getResponseCode();
            if (code == 404) return null;
            if (code != 200) throw new IOException("HTTP " + code);
            return Daemon.readAll(h.getInputStream(), 65000);
        } finally { h.disconnect(); }
    }

    private HttpURLConnection open(String name) throws IOException {
        String t = testUrl();   // gelistirme: yalniz telefonun kendisi (adb reverse); imza denetimi ayni
        HttpURLConnection h = (HttpURLConnection) new URL((t.startsWith("http://127.0.0.1:") ? t : BASE_URL) + name).openConnection();
        h.setConnectTimeout(15000); h.setReadTimeout(30000); h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "klee-updater"); h.setRequestProperty("Accept-Encoding", "identity");
        return h;
    }

    private static String testUrl() {
        try { return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class, String.class).invoke(null, "debug.klee.update_url", ""); }
        catch (ReflectiveOperationException e) { return ""; }
    }

    void command(String cmd) { bg.execute(() -> { String e = Daemon.call(cmd, null, null); phase = Phase.IDLE; readStatus(); if (e != null) set(Phase.ERROR, e); }); }

    // ---------------- Metin ----------------
    static Map<String, String> fields(byte[] m) {
        Map<String, String> r = new HashMap<>();
        for (String l : new String(m, StandardCharsets.UTF_8).split("\n")) { int i = l.indexOf('='); if (i > 0) r.put(l.substring(0, i), l.substring(i + 1)); }
        return r;
    }
    static int number(String v) { try { return Integer.parseInt(v.substring(v.indexOf('-') + 1).split("\\.")[0]); } catch (RuntimeException e) { return -1; } }
    String notes(String key) {
        String l = Locale.getDefault().getLanguage().equals("tr") ? "tr" : "en", s = offer == null ? null : offer.get(key + "_" + l);
        return s == null ? "" : s.replace("\\n", "\n").replace("\\\\", "\\");
    }

    // ---------------- Bildirim ----------------
    static final String CH = "update";
    Notification.Builder note(String title, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, c.getString(R.string.title), NotificationManager.IMPORTANCE_DEFAULT));
        return new Notification.Builder(c, CH).setSmallIcon(R.drawable.ic_update_glyph).setContentTitle(title).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
    }
    void notifyOffer() {
        String v = phase == Phase.AVAILABLE ? offer.get("version") : phase == Phase.RELEASE ? offer.get("release") : null;
        if (v == null || v.equals(prefs.getString("notified", ""))) return;   // ayni surum icin bir kez
        prefs.edit().putString("notified", v).apply();
        c.getSystemService(NotificationManager.class).notify(1, note(c.getString(R.string.n_new), c.getString(R.string.n_new_text, v)).build());
    }
    /** Acilista: yama acilmayip geri alindiysa haber ver. */
    void bootCheck(Runnable done) {
        bg.execute(() -> {
            readStatus(); String r = status.get("rolledback");
            if (r != null && !r.equals(prefs.getString("rb_told", ""))) {
                prefs.edit().putString("rb_told", r).apply();
                c.getSystemService(NotificationManager.class).notify(2, note(c.getString(R.string.n_rb), c.getString(R.string.rolledback, r)).build());
            } else if (r == null) prefs.edit().remove("rb_told").apply();
            ui.post(done);
        });
    }
}
