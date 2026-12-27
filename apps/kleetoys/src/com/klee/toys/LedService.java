package com.klee.toys;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.IBinder;
import android.util.Log;

/** Efektler ekran kapaliyken de surebilsin diye on plan servisi. Popup dugmeleri de komutlarini buraya yollar. */
public class LedService extends Service {
    static final String ON = "on", STOP = "com.klee.toys.STOP";
    static final String MODE = "mode", ANIM = "anim", COLOR = "color", PRESET = "preset", BRI = "bri";

    static Intent command(Context c, String action, int value) {
        return new Intent(c, LedService.class).setAction(action).setData(Uri.parse("klee:" + action + "/" + value)).putExtra("v", value);
    }

    /** RemoteViews dugmesi icin; her komutun verisi farkli oldugundan birbirini ezmez. */
    static PendingIntent pending(Context c, String action, int value) {
        return PendingIntent.getForegroundService(c, 0, command(c, action, value), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void turnOn(Context c) { c.startForegroundService(command(c, ON, 0)); }
    static void turnOff(Context c) { c.startForegroundService(command(c, STOP, 0)); }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        LedController led = LedController.get(this);
        String a = intent == null ? (led.wasRunning() ? ON : STOP) : String.valueOf(intent.getAction());
        int v = intent == null ? 0 : intent.getIntExtra("v", 0);
        switch (a) {
            case MODE: led.setMode(v); break;
            case ANIM: led.setAnim(v); break;
            case BRI: led.setBrightness(v); break;
            case PRESET: led.setColors(LedController.PRESETS[v]); break;
            case COLOR:
                if (led.mode() == LedController.ANIM) led.setAccent(v); else led.setColors(new int[]{v, v, v, v});
                break;
            default:
        }
        // startForegroundService ile gelindi: kapatirken bile once on plana gecmek gerekir.
        foreground(led.mode() == LedController.MUSIC && led.canPlay() && !STOP.equals(a));
        if (STOP.equals(a) || !led.canPlay()) {
            led.stop();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!led.isOn()) led.start();
        return START_STICKY;
    }

    private void foreground(boolean music) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("led", getString(R.string.notif_ch), NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "led")
                .setSmallIcon(R.drawable.ic_klee_led_glyph)
                .setContentTitle(getString(R.string.title))
                .setContentText(getString(R.string.notif_text))
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, getString(R.string.notif_stop), pending(this, STOP, 0)).build())
                .setOngoing(true)
                .build();
        try {
            startForeground(7, n, music ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE : ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE);
        } catch (RuntimeException e) {
            Log.w("klee-led", "mikrofon turu verilmedi", e);
            startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE);
        }
    }

    @Override public void onDestroy() { LedController.get(this).engine.stop(); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
