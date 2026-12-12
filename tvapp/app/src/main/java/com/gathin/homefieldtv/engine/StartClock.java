package com.gathin.homefieldtv.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A start of the app timed, for the memory log (MemLog) behind a debug flag (on: debug builds, or log.tag.HomefieldStart
 * set to DEBUG): how long each disk copy took to read (the channels, the guide, the films and series), when the first
 * screen was drawn and when the first refresh began, as one line some seconds after the start:
 *
 * <pre>
 *   start paint=0.41s home=0.62s cache.live=0.09s cache.guide=0.03s cache.films=0.21s films.merge=0.05s refresh=- net=0
 * </pre>
 *
 * Durations and counts only. Each step is kept the first time it is noted after begin() (a refresh later doesn't
 * change the start's line); net counts the reads from providers before the first screen was drawn (none when the
 * copies are there).
 */
public final class StartClock {
    private StartClock() {}

    public static final String TAG = "HomefieldStart";
    /** Whether the line is written (the steps are noted all the same: the tests read them). */
    public static volatile boolean on;
    /** Where the line goes (MemLog.note on the TV). */
    public static volatile java.util.function.Consumer<String> sink;

    private static long t0 = StreamGate.now();
    private static final Map<String, Long> steps = new LinkedHashMap<>();
    private static final List<String> marks = new ArrayList<>();
    private static volatile boolean painted, written, armed;
    private static int net;
    /** What waits for the first screen to be drawn (the refreshes): run then, off the main thread. */
    private static final List<Runnable> waiting = new ArrayList<>();
    /** The most the refreshes wait for the first screen (a screen that never says it drew). */
    public static final long PAINT_WAIT_MS = 4_000L;

    /** The app's first screen being made (TvActivity.onCreate): the clock from now. */
    public static synchronized void begin() {
        t0 = StreamGate.now();
        steps.clear();
        marks.clear();
        painted = false;
        written = false;
        armed = true;
        net = 0;
    }

    /**
     * r once the first screen is up (off the main thread): at once when it is, or when nothing is being started
     * (begin() not called: the tests, a reminder's alarm). While the live picture the app opened on is still starting or
     * settling (StartQuiet), it waits for that too, and then goes on the quiet thread.
     */
    public static void whenPainted(Runnable r) {
        synchronized (StartClock.class) {
            if (armed && !painted) {
                if (!waiting.contains(r)) waiting.add(r);
                return;
            }
        }
        if (StartQuiet.holding()) StartQuiet.after(r);
        else r.run();
    }

    /** A step's time (ms), the first time it is noted since begin(). */
    static synchronized void note(String step, long ms) {
        if (!steps.containsKey(step)) steps.put(step, ms);
    }

    /** A point reached ("paint", "home", "refresh"), as the time since begin(), the first time. */
    public static void mark(String what) {
        List<Runnable> run = null;
        synchronized (StartClock.class) {
            if (steps.containsKey(what)) return;
            steps.put(what, StreamGate.now() - t0);
            marks.add(what);
            if ("paint".equals(what)) {
                painted = true;
                run = new ArrayList<>(waiting);
                waiting.clear();
            }
        }
        // The stream the app opened on first (StartQuiet: held until it has settled, then on the quiet thread).
        if (run != null) for (Runnable r : run) {
            if (StartQuiet.holding()) StartQuiet.after(r);
            else Exec.io(r);
        }
    }

    /** Tests: as before any start (nothing waits). */
    static synchronized void reset() {
        armed = false;
        painted = false;
        waiting.clear();
        steps.clear();
        marks.clear();
        net = 0;
    }

    /** A read from a provider (Fetch): counted while the first screen is still to be drawn. */
    static synchronized void fetched() {
        if (!painted) net++;
    }

    /** The first screen is up. */
    public static boolean painted() {
        return painted;
    }

    /** A step's time since begin() or its own length (ms), or -1 when not noted. */
    static synchronized long step(String what) {
        Long v = steps.get(what);
        return v == null ? -1 : v;
    }

    /** Reads from providers before the first screen was drawn. */
    static synchronized int netBeforePaint() {
        return net;
    }

    /** The line as it is now. */
    public static synchronized String line() {
        StringBuilder b = new StringBuilder("start");
        for (Map.Entry<String, Long> e : steps.entrySet()) {
            b.append(' ').append(e.getKey()).append('=').append(String.format(Locale.ROOT, "%.2fs", e.getValue() / 1000.0));
        }
        if (!steps.containsKey("refresh")) b.append(" refresh=-");
        b.append(" net=").append(net);
        return b.toString();
    }

    /** The line written once (when on), some seconds after the start. */
    public static void write() {
        java.util.function.Consumer<String> s = sink;
        if (!on || s == null || written) return;
        written = true;
        s.accept(line());
    }
}
