package com.gathin.homefieldtv.captions;

import java.util.Arrays;

/**
 * How long after a word is said the recogniser gives it, measured as it goes: every time a word's own time is known
 * against the sound that had been taken in when it came, the gap is noted; the middle of the last few is the lag (one
 * odd reading, a word held back over a pause, moves nothing). It starts from the engine's own guess. Pure Java; the
 * main thread.
 */
public final class LagMeter {
    static final int KEEP = 15;
    static final long LEAST_MS = 80, MOST_MS = 3_000;

    private final long[] last = new long[KEEP];
    private final long[] sorted = new long[KEEP];
    private final long first;
    private int n, at;

    public LagMeter(long firstGuessMs) {
        first = clamp(firstGuessMs);
    }

    private static long clamp(long ms) {
        return Math.max(LEAST_MS, Math.min(MOST_MS, ms));
    }

    /** A reading: a word came this long after it was said. Wild ones (a clock that jumped) are left out. */
    public void add(long lagMs) {
        if (lagMs < 0 || lagMs > 4 * MOST_MS) return;
        last[at] = clamp(lagMs);
        at = (at + 1) % KEEP;
        if (n < KEEP) n++;
    }

    /** The lag now (ms): the middle of the last readings, the first guess until there are three. */
    public long ms() {
        if (n < 3) return first;
        System.arraycopy(last, 0, sorted, 0, n);
        Arrays.sort(sorted, 0, n);
        return sorted[n / 2];
    }

    public int count() {
        return n;
    }

    public void clear() {
        n = at = 0;
    }
}
