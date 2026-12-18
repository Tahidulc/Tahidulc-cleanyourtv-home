package com.gathin.tvhomephone.sports;

import android.content.Context;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

/** The alerts started with the app and after a restart: their channels, the 15-minute check, and one check now. */
public final class SportsStartup {
    private SportsStartup() {}

    public static void start(Context c) {
        Notifier.channels(c);
        // The Coming up posters' photos (ComingUpPhotos): never looked for or made ready while a stream starts (nor in
        // the app's first seconds), kept sharp enough for Sports' widest card here, and only with the poster look.
        com.gathin.broadcast.ComingUpPhotos.setGate(com.gathin.tvhomephone.live.StreamGate::starting);
        com.gathin.broadcast.ComingUpPhotos.setScale(com.gathin.broadcast.ComingUpView.CARD_MOST_DP
                * c.getResources().getDisplayMetrics().density / com.gathin.broadcast.ComingUpArt.W);
        com.gathin.broadcast.ComingUpPhotos.setOn(com.gathin.broadcast.ComingUp.poster(ComingUpPhone.look(c)));
        // Coming up's posters as kept last (ComingUpShelf) read into memory now, off the main thread: Sports and Home show
        // them the moment they open.
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        com.gathin.tvhomephone.App.io.execute(() -> ComingUpPhone.warmShelf(app));
        Constraints net = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        WorkManager w = WorkManager.getInstance(c);
        w.enqueueUniquePeriodicWork("sports-check", ExistingPeriodicWorkPolicy.KEEP,
                new PeriodicWorkRequest.Builder(AlertWorker.class, 15, TimeUnit.MINUTES).setConstraints(net).build());
        w.enqueueUniqueWork("sports-now", ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(AlertWorker.class).setConstraints(net).build());
    }
}
