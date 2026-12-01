package com.gathin.homefieldtv.engine;

/**
 * A channel change timed from the remote's key to the new picture's first frame, behind a debug flag (on: a debug
 * build, or {@code adb shell setprop log.tag.HomefieldZap DEBUG} before the app starts). Each step is marked once per
 * change, on whichever thread it happens (the main thread, the stream's loading thread), and the whole line is written
 * to the log at the first frame:
 *
 * <pre>
 *   zap: press 112 · tune 1 · prepare 2 · wipe 2 · connected 164 · first byte 171 · ready 640 · first frame 655 ms
 * </pre>
 *
 * every figure from the key going down. Off, a mark is one read of a flag. Nothing of the stream (its address, the
 * login) is ever written: only the times.
 */
public final class ZapClock {
    private ZapClock() {}

    public static final String TAG = "HomefieldZap";
    /** The steps, in order: the key down, the press acted on (a held key's is when it is let go), the channel tuned,
     *  the player prepared, the wipe started, the stream connected (its answer's headers) and its first bytes, the
     *  player ready, the first frame drawn. */
    public static final int KEY = 0, PRESS = 1, TUNE = 2, PREPARE = 3, WIPE = 4, CONNECTED = 5, FIRST_BYTE = 6, READY = 7, FIRST_FRAME = 8;
    static final String[] NAMES = {"key", "press", "tune", "prepare", "wipe", "connected", "first byte", "ready", "first frame"};
    /** A key down this long before a tune is not its key (the tune came some other way). */
    static final long KEY_FOR_MS = 3_000L;

    /** Whether changes are timed (TvActivity sets it as the app starts; the tests set it themselves). */
    public static volatile boolean on;

    private static final long[] AT = new long[NAMES.length];
    private static long[] last;
    private static String lastLine = "";

    /** The clock (ms, monotonic). */
    static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    /** A channel key went down: a change may follow. */
    public static void key() {
        if (!on) return;
        synchronized (AT) {
            java.util.Arrays.fill(AT, 0L);
            AT[KEY] = now();
        }
    }

    /** A channel tuned to: the change's own steps start (from its key when there was one just now). */
    public static void tune() {
        if (!on) return;
        synchronized (AT) {
            long now = now(), key = AT[KEY];
            java.util.Arrays.fill(AT, 0L);
            AT[KEY] = key > 0 && now - key < KEY_FOR_MS ? key : now;
            AT[PRESS] = now;
            AT[TUNE] = now;
        }
    }

    /** A step of the change happened now (only its first time counts). */
    public static void mark(int step) {
        if (!on) return;
        synchronized (AT) {
            if (AT[TUNE] == 0 || AT[step] != 0) return;
            AT[step] = now();
            // From the first frame on, the change as it stands is the last one (a step after it, as in the previews'
            // still picture, still counted); written out once, at the first frame.
            if (AT[FIRST_FRAME] == 0) return;
            last = AT.clone();
            lastLine = line(last);
            if (step != FIRST_FRAME) return;
        }
        try {
            android.util.Log.d(TAG, lastLine);
        } catch (RuntimeException ignored) {
            // no log here (a plain JVM)
        }
    }

    /** The last change timed: each step's time from its key (ms; -1 for a step that didn't happen), or null. */
    public static long[] last() {
        synchronized (AT) {
            if (last == null) return null;
            long[] out = new long[last.length];
            for (int i = 0; i < out.length; i++) out[i] = last[i] == 0 ? -1 : last[i] - last[KEY];
            return out;
        }
    }

    /** The change under way: each step's time from its key so far (ms; -1: not yet), or null when none is. */
    public static long[] current() {
        synchronized (AT) {
            if (AT[TUNE] == 0) return null;
            long[] out = new long[AT.length];
            for (int i = 0; i < out.length; i++) out[i] = AT[i] == 0 ? -1 : AT[i] - AT[KEY];
            return out;
        }
    }

    /** The last change's line, as logged ("" before one). */
    public static String lastLine() {
        synchronized (AT) {
            return lastLine;
        }
    }

    /** Pure: a change's line from its marks (absolute times; 0 for a step that didn't happen). */
    public static String line(long[] at) {
        StringBuilder b = new StringBuilder("zap:");
        boolean first = true;
        for (int i = PRESS; i < at.length; i++) {
            if (at[i] == 0) continue;
            b.append(first ? " " : " · ").append(NAMES[i]).append(' ').append(at[i] - at[KEY]);
            first = false;
        }
        return b.append(" ms").toString();
    }

    /** Tests: nothing timed. */
    public static void reset() {
        synchronized (AT) {
            java.util.Arrays.fill(AT, 0L);
            last = null;
            lastLine = "";
        }
    }
}
