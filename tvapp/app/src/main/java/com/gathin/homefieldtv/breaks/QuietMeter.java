package com.gathin.homefieldtv.breaks;

import java.nio.ByteBuffer;

/**
 * The sound's near silence, for the break intros' black-and-silent watch (BlackWatch): the live player's sound chain
 * (AudioTap) hands it each buffer's loudness while a watch is on, and it keeps the quiet runs (their start and end, in
 * SystemClock.uptimeMillis, the picture's copies' clock). The sound is decoded a little ahead of the picture, so a quiet
 * run counts for a black one when the two meet within a margin. Nothing is kept of the sound itself.
 *
 * <p>Fed on the player's thread, read on the main thread.
 */
public final class QuietMeter {
    /** A buffer quieter than this (RMS of full scale: about -50 dBFS) is near silent. */
    public static final double QUIET_RMS = 0.0032;
    /** The level is known while a buffer has come this recently. */
    public static final long FRESH_MS = 700L;

    private long runStart = -1, lastStart = -1, lastEnd = -1, heardAt = -1;

    /** A buffer's loudness at t: quiet or not. */
    public synchronized void feed(boolean quiet, long t) {
        heardAt = t;
        if (quiet) {
            if (runStart < 0) runStart = t;
        } else if (runStart >= 0) {
            lastStart = runStart;
            lastEnd = t;
            runStart = -1;
        }
    }

    /**
     * Pure but for what was fed: the sound between from and to (ms) as now stands: SOUND_QUIET when a quiet run of at
     * least minMs meets it, SOUND_LOUD when none does, SOUND_UNKNOWN when no sound has come lately.
     */
    public synchronized int around(long from, long to, long minMs, long now) {
        if (heardAt < 0 || now - heardAt > FRESH_MS) return BlackWatch.SOUND_UNKNOWN;
        if (runStart >= 0 && now - runStart >= minMs && runStart <= to && now >= from) return BlackWatch.SOUND_QUIET;
        if (lastStart >= 0 && lastEnd - lastStart >= minMs && lastStart <= to && lastEnd >= from) return BlackWatch.SOUND_QUIET;
        return BlackWatch.SOUND_LOUD;
    }

    /** Start again (another channel, the watch stopped). */
    public synchronized void reset() {
        runStart = lastStart = lastEnd = heardAt = -1;
    }

    /**
     * Pure: whether a buffer of interleaved PCM (16-bit, or float) from its position to its limit is near silent, read
     * every stride-th sample (the buffer is left as it was).
     */
    public static boolean quiet(ByteBuffer b, boolean isFloat, int stride) {
        int bytes = isFloat ? 4 : 2, step = Math.max(1, stride) * bytes;
        double sum = 0;
        int n = 0;
        for (int i = b.position(); i + bytes <= b.limit(); i += step) {
            double v = isFloat ? b.getFloat(i) : b.getShort(i) / 32768.0;
            sum += v * v;
            n++;
        }
        return n == 0 || Math.sqrt(sum / n) < QUIET_RMS;
    }
}
