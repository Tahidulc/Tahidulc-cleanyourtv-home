package com.gathin.homefieldtv.engine;

/**
 * Timing lines for the log under the tag HFPerf (Log.i): a named step's time in ms and a few words more. Nothing of a
 * stream's or a playlist's address is ever written, only names, times and counts.
 *
 * <pre>
 *   adb logcat -s HFPerf
 *   HFPerf: start.firstFrame 1830 ms process=2410ms
 * </pre>
 */
public final class Perf {
    private Perf() {}

    public static final String TAG = PerfMarks.TAG;

    /** Whether these lines are written: off in the JVM tests (Robolectric), on on a TV. */
    public static volatile boolean on = !"robolectric".equals(android.os.Build.FINGERPRINT);

    /** One step's line: its name, its time (ms) and, when given, a few words more. */
    public static void ms(String what, long ms, String extra) {
        if (!on) return;
        PerfMarks.log(what + " " + ms + " ms" + (extra == null || extra.isEmpty() ? "" : " " + extra));
    }
}
