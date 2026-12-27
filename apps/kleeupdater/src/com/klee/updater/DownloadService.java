package com.klee.updater;

import android.app.Service;
import android.content.Intent;
import android.app.NotificationManager;
import android.os.IBinder;

/** Indirme surerken sureci ayakta tutar ve ilerlemeyi bildirimde gosterir. */
public class DownloadService extends Service {
    private Updater u; private int shown = -1;
    private final Runnable tick = this::tick;
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) {
        u = Updater.get(this);
        startForeground(3, build());
        u.listen(tick);
        u.download(() -> { u.unlisten(tick); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
            if (u.phase == Updater.Phase.READY) getSystemService(NotificationManager.class).notify(1, u.note(getString(R.string.s_ready), getString(R.string.d_ready, u.status.get("staged"))).build()); });
        return START_NOT_STICKY;
    }
    private void tick() { if (u.percent / 2 != shown / 2) getSystemService(NotificationManager.class).notify(3, build()); }
    private android.app.Notification build() {
        shown = u.percent;
        return u.note(getString(R.string.s_down), "%" + u.percent).setProgress(100, u.percent, false).setOngoing(true).setAutoCancel(false).build();
    }
}
