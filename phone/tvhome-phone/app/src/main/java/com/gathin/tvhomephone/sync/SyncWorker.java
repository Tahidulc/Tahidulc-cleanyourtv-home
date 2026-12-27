package com.gathin.tvhomephone.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** Every 15 minutes (WorkManager): a sync with every paired TV, the phone asleep or not; and a look for app updates. */
public class SyncWorker extends Worker {
    public SyncWorker(@NonNull Context c, @NonNull WorkerParameters p) {
        super(c, p);
    }

    @NonNull @Override public Result doWork() {
        Syncer.syncAll(getApplicationContext(), false);
        TapoAlerts.rebind(getApplicationContext());
        try {
            // Homefield's own updates: the TVs looked at every few hours, a newer version said once.
            com.gathin.tvhomephone.update.AppUpdate.background(getApplicationContext());
        } catch (RuntimeException e) {
            android.util.Log.w("TvHome", "update check", e);
        }
        return Result.success();
    }
}
