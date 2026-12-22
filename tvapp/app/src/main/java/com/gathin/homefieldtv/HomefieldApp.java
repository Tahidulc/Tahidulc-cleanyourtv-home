package com.gathin.homefieldtv;

import android.app.Application;

/**
 * Homefield TV's process as it starts (the app, a reminder's alarm or the TV starting): Guard first, so that whatever
 * goes wrong from here is noted for Settings' If something goes wrong, and an error off the main thread never closes the
 * app. Each playlist update's timing goes to the memory log (UpdateLog: durations and counts only), and a start's (StartClock)
 * behind its debug flag.
 */
public final class HomefieldApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Guard.install(this);
        // Button sounds (Settings → General): OK's click and Back's sound on every screen, hooked as each one opens.
        com.gathin.broadcast.ButtonSound.install(this, () -> com.gathin.homefieldtv.prefs.General.buttonSounds(this), null);
        com.gathin.homefieldtv.engine.UpdateLog.sink = line -> MemLog.note(this, line);
        // A start's timing (StartClock) too, behind its debug flag: debug builds, or log.tag.HomefieldStart set to DEBUG.
        com.gathin.homefieldtv.engine.StartClock.on = (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                || android.util.Log.isLoggable(com.gathin.homefieldtv.engine.StartClock.TAG, android.util.Log.DEBUG);
        com.gathin.homefieldtv.engine.StartClock.sink = line -> MemLog.note(this, line);
        // Home, Movies and TV Shows opening (one line each, in every build): how long the family waits for the rows.
        com.gathin.homefieldtv.engine.RowClock.sink = line -> MemLog.note(this, line);
        // The Coming up posters' photos (ComingUpPhotos): never looked for or made ready while the app opens or a channel
        // starts, and kept sharp enough for the largest they are drawn here (the Sports row's, on this screen).
        com.gathin.broadcast.ComingUpPhotos.setGate(() -> com.gathin.homefieldtv.engine.StartQuiet.holding()
                || com.gathin.homefieldtv.engine.StreamGate.starting());
        com.gathin.broadcast.ComingUpPhotos.setScale(getResources().getDisplayMetrics().heightPixels / 1080f * SportsScreen.COMING_K);
        // The poster worker's artwork (PosterArt, its address set on the phone) for the live pop-ups' plates as well as the
        // posters: nothing read until one is drawn, off the main thread.
        com.gathin.broadcast.PosterArt.install(this);
        // A playlist that couldn't be refreshed, or whose login was refused or has ended: said once while the app is open.
        PlaylistNotice.install(this);
        // Debug builds only: the main thread's disk and network reads and writes logged (never on the family's TV).
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 && !Guard.underTest()) {
            android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites()
                    .detectNetwork().penaltyLog().build());
        }
    }
}
