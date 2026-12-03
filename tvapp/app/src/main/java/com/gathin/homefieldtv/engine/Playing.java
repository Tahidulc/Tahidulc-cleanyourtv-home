package com.gathin.homefieldtv.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Whether a player is playing now (live TV's, the film player's: each as its PlayLock is held), for the work that can
 * wait: the automatic refresh of the playlists, the films and series and the guide waits while something plays, so it
 * never takes the line (or the account's one connection) or the TV's time from the picture, and goes once nothing does
 * (whenQuiet), at most Library.REFRESH_WAIT_MS later all the same. As the phone app's PlayLock does. Any thread.
 */
public final class Playing {
    private Playing() {}

    private static int playing;
    private static final List<Runnable> waiting = new ArrayList<>();

    /** A player started (true) or stopped playing. */
    public static void set(boolean on) {
        List<Runnable> run = null;
        synchronized (Playing.class) {
            playing = Math.max(0, playing + (on ? 1 : -1));
            if (playing == 0 && !waiting.isEmpty()) {
                run = new ArrayList<>(waiting);
                waiting.clear();
            }
        }
        if (run != null) for (Runnable r : run) Exec.io(r);
    }

    public static synchronized boolean busy() {
        return playing > 0;
    }

    /** r once nothing plays (off the main thread; at once when nothing does). The same r waits once. */
    public static void whenQuiet(Runnable r) {
        synchronized (Playing.class) {
            if (playing > 0) {
                if (!waiting.contains(r)) waiting.add(r);
                return;
            }
        }
        Exec.io(r);
    }

    /** Tests: nothing playing, nothing waiting. */
    static synchronized void reset() {
        playing = 0;
        waiting.clear();
    }
}
