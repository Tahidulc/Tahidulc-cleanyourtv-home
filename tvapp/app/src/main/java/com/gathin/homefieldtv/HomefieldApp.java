package com.gathin.homefieldtv;

import android.app.Application;

/**
 * Homefield TV's process as it starts (the app, a reminder's alarm or the TV starting): Guard first, so that whatever
 * goes wrong from here is noted for Settings' If something goes wrong, and an error off the main thread never closes the
 * app. Each playlist update's timing goes to the memory log (UpdateLog: durations and counts only).
 */
public final class HomefieldApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Guard.install(this);
        com.gathin.homefieldtv.engine.UpdateLog.sink = line -> MemLog.note(this, line);
    }
}
