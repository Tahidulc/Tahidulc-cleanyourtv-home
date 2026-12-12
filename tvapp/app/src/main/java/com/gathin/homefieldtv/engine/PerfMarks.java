package com.gathin.homefieldtv.engine;

/**
 * Timing lines for the log under the tag HFPerf (Log.i, always on, cheap): a channel change from its key to the new
 * picture's first frame (each change; whether the channels either side had been made ready ahead, ZapAhead), and the
 * pictures' fetch and decode times (sampled: the first few, then one in PIC_EVERY). A mark is a clock read; nothing of a
 * stream or a picture's address is ever written, only times and sizes.
 *
 * <pre>
 *   adb logcat -s HFPerf
 *   HFPerf: zap 412 ms key→first frame (tune→frame 405 ms, ready ahead)
 *   HFPerf: pic fetch 182 ms 41 KB · decode 9 ms 342×513→230×345 (#17)
 * </pre>
 */
public final class PerfMarks {
    private PerfMarks() {}

    public static final String TAG = "HFPerf";
    /** A key down this long before a tune is not its key (the tune came some other way). */
    static final long KEY_FOR_MS = 3_000L;
    /** The pictures' lines: each of the first PIC_FIRST, then one in PIC_EVERY. */
    static final int PIC_FIRST = 4, PIC_EVERY = 16;

    private static volatile long keyAt, tuneAt, fromAt;
    private static volatile int hitsAtTune;
    private static volatile long lastZapMs = -1;
    private static int pics;

    /** The clock (ms, monotonic). */
    static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    /** A key that may change the channel went down. */
    public static void zapKey() {
        keyAt = now();
    }

    /** A new channel tuned to (LiveTv.play): timed from its key when there was one just now, else from here. */
    public static void zapTuned() {
        long now = now(), key = keyAt;
        tuneAt = now;
        fromAt = key > 0 && now - key < KEY_FOR_MS ? key : now;
        keyAt = 0;
        hitsAtTune = ZapAhead.CACHE.hits();
    }

    /** The channel tuned to has drawn its first frame: its line written (once per change). */
    public static void zapFramed() {
        long tune = tuneAt;
        if (tune == 0) return;
        tuneAt = 0;
        long now = now();
        long ms = now - fromAt;
        lastZapMs = ms;
        boolean ahead = ZapAhead.CACHE.hits() > hitsAtTune;
        log("zap " + ms + " ms key→first frame (tune→frame " + (now - tune) + " ms" + (ahead ? ", ready ahead)" : ")"));
    }

    /** The last change's time from its key to its first frame (ms; -1 before one). */
    public static long lastZapMs() {
        return lastZapMs;
    }

    /** Pure: whether the n'th picture (from 1) is one whose times are written. */
    public static boolean sampled(int n) {
        return n > 0 && (n <= PIC_FIRST || n % PIC_EVERY == 0);
    }

    /** Whether the next picture's times are written (counts it). */
    public static synchronized boolean pic() {
        return sampled(++pics);
    }

    /**
     * A picture's times: fetchMs/bytes (-1 when it came from the disk), decodeMs, its size as stored and as kept.
     * Written only for a sampled one (pic()).
     */
    public static void picLine(long fetchMs, long bytes, long decodeMs, int srcW, int srcH, int outW, int outH) {
        StringBuilder b = new StringBuilder("pic ");
        if (fetchMs >= 0) b.append("fetch ").append(fetchMs).append(" ms ").append(Math.max(0, bytes) / 1024).append(" KB · ");
        else b.append("disk · ");
        b.append("decode ").append(decodeMs).append(" ms ").append(srcW).append('×').append(srcH).append('→').append(outW)
                .append('×').append(outH);
        synchronized (PerfMarks.class) {
            b.append(" (#").append(pics).append(')');
        }
        log(b.toString());
    }

    static void log(String line) {
        try {
            android.util.Log.i(TAG, line);
        } catch (RuntimeException ignored) {
            // no log here (a plain JVM)
        }
    }

    /** Tests: nothing timed. */
    public static void reset() {
        keyAt = tuneAt = fromAt = 0;
        lastZapMs = -1;
        synchronized (PerfMarks.class) {
            pics = 0;
        }
    }
}
