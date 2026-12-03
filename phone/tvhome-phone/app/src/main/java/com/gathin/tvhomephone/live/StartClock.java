package com.gathin.tvhomephone.live;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A start of the app timed (debug builds, or log.tag.TvHomeStart set to DEBUG: one line in the performance log, PerfLog,
 * some seconds after the start), and the first screen's gate: the refreshes that are due wait until the first screen
 * has been drawn (whenPainted), so the start reads only the phone's own copies and nothing from the providers.
 *
 * <pre>
 *   start paint=0.38s cache.live=0.07s cache.guide=0.02s refresh=1.10s net=0
 * </pre>
 */
public final class StartClock {
    private StartClock() {}

    public static final String TAG = "TvHomeStart";
    public static volatile boolean on;
    /** The most the refreshes wait for the first screen. */
    public static final long PAINT_WAIT_MS = 4_000L;

    private static long t0 = UpdateLog.now();
    private static final Map<String, Long> steps = new LinkedHashMap<>();
    private static final List<Runnable> waiting = new ArrayList<>();
    private static boolean armed, painted, written;
    private static int net;

    /** The app's first screen being made (MainActivity.onCreate): the clock from now, the gate shut until it is drawn. */
    public static synchronized void begin() {
        t0 = UpdateLog.now();
        steps.clear();
        armed = true;
        painted = false;
        written = false;
        net = 0;
    }

    /** r once the first screen is up (off the main thread): at once when it is, or when no start is under way. */
    static void whenPainted(Runnable r) {
        synchronized (StartClock.class) {
            if (armed && !painted) {
                if (!waiting.contains(r)) waiting.add(r);
                return;
            }
        }
        r.run();
    }

    /** A step's own length (ms), the first time it is noted since begin(). */
    static synchronized void note(String step, long ms) {
        if (!steps.containsKey(step)) steps.put(step, ms);
    }

    /** A point reached ("paint", "refresh"), as the time since begin(), the first time. */
    public static void mark(String what) {
        List<Runnable> run = null;
        synchronized (StartClock.class) {
            if (steps.containsKey(what)) return;
            steps.put(what, UpdateLog.now() - t0);
            if ("paint".equals(what)) {
                painted = true;
                run = new ArrayList<>(waiting);
                waiting.clear();
            }
        }
        if (run != null) for (Runnable r : run) com.gathin.tvhomephone.App.io.execute(r);
    }

    /** A read from a provider (Fetch): counted while the first screen is still to be drawn. */
    static synchronized void fetched() {
        if (armed && !painted) net++;
    }

    static synchronized int netBeforePaint() {
        return net;
    }

    static synchronized long step(String what) {
        Long v = steps.get(what);
        return v == null ? -1 : v;
    }

    /** Tests: as before any start (nothing waits). */
    static synchronized void reset() {
        armed = false;
        painted = false;
        waiting.clear();
        steps.clear();
        net = 0;
    }

    public static synchronized String line() {
        StringBuilder b = new StringBuilder("start");
        for (Map.Entry<String, Long> e : steps.entrySet()) {
            b.append(' ').append(e.getKey()).append('=').append(String.format(Locale.ROOT, "%.2fs", e.getValue() / 1000.0));
        }
        if (!steps.containsKey("refresh")) b.append(" refresh=-");
        return b.append(" net=").append(net).toString();
    }

    /** The line written once to the performance log (when on). Durations and counts only. */
    public static void write(android.content.Context c) {
        String l;
        synchronized (StartClock.class) {
            if (!on || written) return;
            written = true;
            l = line();
        }
        PerfLog.note(c, l);
    }
}
