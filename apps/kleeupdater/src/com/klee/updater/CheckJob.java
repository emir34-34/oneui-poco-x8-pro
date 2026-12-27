package com.klee.updater;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Gunde bir: yalniz bilgi dosyasina bakar. Indirme ve yeniden baslatma hep kullanicinin elinde. */
public class CheckJob extends JobService {
    @Override public boolean onStartJob(JobParameters p) {
        Updater u = Updater.get(this);
        u.check(() -> { u.notifyOffer(); jobFinished(p, u.phase == Updater.Phase.ERROR && "network".equals(u.error)); });
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { return true; }
}
