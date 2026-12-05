package com.gathin.tvhome;

import java.util.Locale;

/**
 * A minute of Home's frames, added up for the memory log's line (PerfLog): how many were drawn, how many took longer
 * than a frame at 60 Hz (slow) or than 700 ms (frozen), the slowest and the 90th percentile, and how many were drawn
 * while nobody had pressed a key for IDLE_MS (idle: Home at rest should draw almost none). Fixed buckets, no list kept:
 * the same few hundred bytes however many frames. Plain Java, for the tests.
 */
final class FrameStats {
    /** A frame at 60 Hz, in nanoseconds; longer is a slow frame (it missed its turn on the screen). */
    static final long BUDGET_NS = 16_666_667L;
    static final long FROZEN_NS = 700_000_000L;
    /** No key pressed for this long: frames drawn are idle ones. */
    static final long IDLE_MS = 5_000L;
    /** Buckets of 2 ms up to 200 ms, the last for anything longer. */
    private static final int BUCKET_MS = 2, BUCKETS = 101;

    private final int[] buckets = new int[BUCKETS];
    private int frames, slow, frozen, idle;
    private long worstNs;

    /** A frame drawn in ns nanoseconds, idle when no key was pressed for IDLE_MS before it. */
    synchronized void add(long ns, boolean idleNow) {
        if (ns < 0) return;
        frames++;
        if (ns > BUDGET_NS) slow++;
        if (ns > FROZEN_NS) frozen++;
        if (idleNow) idle++;
        if (ns > worstNs) worstNs = ns;
        buckets[(int) Math.min(BUCKETS - 1, ns / 1_000_000L / BUCKET_MS)]++;
    }

    synchronized int frames() {
        return frames;
    }

    synchronized int slow() {
        return slow;
    }

    synchronized int idle() {
        return idle;
    }

    /** The p-th percentile (0 to 100), in whole milliseconds (the top of its bucket); 0 without frames. */
    synchronized int percentileMs(int p) {
        if (frames == 0) return 0;
        long want = (long) Math.ceil(frames * Math.max(0, Math.min(100, p)) / 100.0);
        long seen = 0;
        for (int i = 0; i < BUCKETS; i++) {
            seen += buckets[i];
            if (seen >= want && seen > 0) return i == BUCKETS - 1 ? (int) (worstNs / 1_000_000L) : (i + 1) * BUCKET_MS;
        }
        return (int) (worstNs / 1_000_000L);
    }

    /**
     * The line's part ("frames=1200 slow=14(1.2%) frozen=0 p90=10ms worst=48ms idle=0"), then everything set back to
     * nothing for the next minute. "frames=0" when Home drew nothing (or was not in front).
     */
    synchronized String takeLine() {
        String s;
        if (frames == 0) {
            s = "frames=0";
        } else {
            s = String.format(Locale.ROOT, "frames=%d slow=%d(%.1f%%) frozen=%d p90=%dms worst=%dms idle=%d",
                    frames, slow, 100.0 * slow / frames, frozen, percentileMs(90), worstNs / 1_000_000L, idle);
        }
        java.util.Arrays.fill(buckets, 0);
        frames = slow = frozen = idle = 0;
        worstNs = 0;
        return s;
    }
}
