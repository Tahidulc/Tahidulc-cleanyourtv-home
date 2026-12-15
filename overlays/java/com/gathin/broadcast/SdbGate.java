package com.gathin.broadcast;

/**
 * When TheSportsDB may be asked next: its free key answers about thirty lookups a minute, so the lookups go one at a
 * time through a single queue, at least GAP_MS apart (never more than one in 1.2 s); and when it refuses (too many, or
 * "not found" for a while), it is rested 20 s, then 40 s, 80 s, 160 s at most as refusals follow one another, the rest
 * starting again from 20 s once it answers. Pure: the time is handed in.
 */
public final class SdbGate {
    /** At least this long between two lookups. */
    public static final long GAP_MS = 2_100L;
    /** The rests after one, two, three and more refusals in a row. */
    static final long[] REST_MS = {20_000L, 40_000L, 80_000L, 160_000L};

    private long lastAt = Long.MIN_VALUE / 4, restUntil;
    private int refusals;

    /** Pure: the rest after this many refusals in a row before it (0: the first). */
    public static long rest(int before) {
        return REST_MS[Math.max(0, Math.min(before, REST_MS.length - 1))];
    }

    /** How long until the next lookup may go: its turn after the last one, and any rest. */
    public synchronized long waitFor(long now) {
        return Math.max(0, Math.max(lastAt + GAP_MS, restUntil) - now);
    }

    /** How long it is still being rested (0: not). */
    public synchronized long restLeft(long now) {
        return Math.max(0, restUntil - now);
    }

    /** A lookup went out now. */
    public synchronized void sent(long now) {
        lastAt = now;
    }

    /** It refused: rested, longer each refusal in a row. Returns the rest. */
    public synchronized long refused(long now) {
        long r = rest(refusals);
        refusals++;
        restUntil = Math.max(restUntil, now + r);
        return r;
    }

    /** It answered: the next refusal rests it 20 s again. */
    public synchronized void answered() {
        refusals = 0;
    }

    /** Refusals in a row so far. */
    public synchronized int refusals() {
        return refusals;
    }

    /** Back to new (the tests). */
    synchronized void reset() {
        lastAt = Long.MIN_VALUE / 4;
        restUntil = 0;
        refusals = 0;
    }
}
