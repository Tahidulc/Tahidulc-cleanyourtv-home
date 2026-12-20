package com.gathin.tvhomephone;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The app: one main-thread handler and one pool for network reads, shared by every screen. */
public class App extends Application {
    public static final Handler main = new Handler(Looper.getMainLooper());
    public static final ExecutorService io = Executors.newFixedThreadPool(4);
    public static App app;

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            com.gathin.broadcast.MatchdayPlates.trim();
            com.gathin.tvhomephone.live.ComingUpPics.trim();
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        app = this;
        // Settings › Appearance: the colour theme and the programme times, before any screen is made.
        com.gathin.tvhomephone.live.Theme.apply(this);
        com.gathin.tvhomephone.live.Times.load(this);
        // How the picture's quality reads in its box (lines or names), before any is drawn.
        com.gathin.tvhomephone.live.QualityLabels.load(this);
        // An unexpected close noted (its kind and where, never its words), to be passed on (CrashNote).
        CrashNote.install(this);
        // A start's timing in the performance log, behind its debug flag (debug builds, or log.tag.TvHomeStart at DEBUG).
        com.gathin.tvhomephone.live.StartClock.on = (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                || android.util.Log.isLoggable(com.gathin.tvhomephone.live.StartClock.TAG, android.util.Log.DEBUG);
        // Each part's start-up (the sync client, the alerts), set up in their own packages.
        Startup.run(this);
        // Button sounds (Settings › Appearance): a tap's click and the back sound on every screen, hooked as each opens.
        com.gathin.broadcast.ButtonSound.install(this, () -> TapSounds.on(this), new TapSounds());
        com.gathin.tvhomephone.sports.Espn.wornKept(this);   // the kits named for today's games
    }
}
