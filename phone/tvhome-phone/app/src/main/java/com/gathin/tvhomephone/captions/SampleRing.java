package com.gathin.tvhomephone.captions;

import java.util.concurrent.locks.ReentrantLock;

/**
 * One track's sound as the player loaded it, still encoded, kept for the look-ahead (AudioTee): whole samples with their
 * times, the newest of them, in one array written round and round (nothing is made per sample). The player's loading
 * thread writes; the look-ahead's own thread reads behind it. The writer never waits: a sample that comes while the
 * reader is inside is let go and the reader told there is a gap. Samples whose time is not after the last one's take
 * the place of those they repeat (a stream changing quality, a jump back), so the times only ever go up. Pure Java.
 */
final class SampleRing {
    /** The most samples kept: sound at 48 kHz is about 47 samples a second. */
    static final int SLOTS = 4096;
    /** The array as it starts, and the most it grows to when what it holds is younger than SPAN_US. */
    static final int FIRST_BYTES = 512 * 1024, MOST_BYTES = 3 * 1024 * 1024;
    /** The sound kept behind the newest at most; and the stretch a full array should hold before it is left as it is. */
    static final long KEEP_US = 60_000_000L, SPAN_US = 45_000_000L;

    /** What add() says. */
    static final int ADDED = 0, MISSED = 1, TOO_BIG = 2;

    /** A sample read out: its bytes (the array is the reader's own, grown as needed), its time, and what it is. */
    static final class Sample {
        byte[] data = new byte[4096];
        int size, flags;
        long timeUs, seq;
        /** The track's format when it was loaded (the caller's own object). */
        Object format;
        /** The ring's count of gaps and take-backs when this was read: a change means the sound before isn't its neighbour. */
        int epoch;
    }

    private final ReentrantLock lock = new ReentrantLock();
    private final int most;
    private byte[] data;
    private final long[] time = new long[SLOTS];
    private final int[] at = new int[SLOTS], size = new int[SLOTS], flag = new int[SLOTS];
    private final Object[] format = new Object[SLOTS];
    /** The samples held are first..next-1; the next one's bytes go at writeAt. */
    private long first, next;
    private int writeAt;
    private int epoch;
    private boolean gap;
    private volatile long missed;

    SampleRing() {
        this(FIRST_BYTES, MOST_BYTES);
    }

    SampleRing(int firstBytes, int mostBytes) {
        most = Math.max(firstBytes, mostBytes);
        data = new byte[firstBytes];
    }

    /** A whole sample from the loading thread. Never waits: MISSED when the reader is inside just now. */
    int add(byte[] src, int off, int len, long timeUs, int flags, Object fmt) {
        if (len <= 0 || len > most / 4) return TOO_BIG;
        if (!lock.tryLock()) {
            missed++;
            gap = true;
            return MISSED;
        }
        try {
            // Not after the last one: the stream took back what it had sent from here on (the new samples replace them).
            boolean back = false;
            while (next > first && time[slot(next - 1)] >= timeUs) {
                next--;
                writeAt = at[slot(next)];
                format[slot(next)] = null;
                back = true;
            }
            if (back || gap) epoch++;
            gap = false;
            while (next > first && time[slot(first)] < timeUs - KEEP_US) dropFirst();
            if (next - first == SLOTS) dropFirst();
            room(len, timeUs);
            int s = slot(next);
            System.arraycopy(src, off, data, writeAt, len);
            at[s] = writeAt;
            size[s] = len;
            time[s] = timeUs;
            flag[s] = flags;
            format[s] = fmt;
            writeAt += len;
            next++;
            return ADDED;
        } finally {
            lock.unlock();
        }
    }

    private static int slot(long seq) {
        return (int) (seq % SLOTS);
    }

    private void dropFirst() {
        format[slot(first)] = null;
        first++;
    }

    /** Room for len bytes at writeAt: the oldest samples in the way go; a bigger array when they are still young. */
    private void room(int len, long timeUs) {
        if (writeAt + len > data.length || overlaps(len)) {
            boolean young = next > first && timeUs - time[slot(first)] < SPAN_US;
            if (young && data.length < most) grow(len);
        }
        if (writeAt + len > data.length) {
            // No room before the end: round to the start. What lies from here to the end is the oldest there is.
            while (next > first && at[slot(first)] >= writeAt) dropFirst();
            writeAt = 0;
        }
        while (overlaps(len)) dropFirst();
    }

    /** Whether the oldest sample lies where the next len bytes go (the oldest are always the next to be written over). */
    private boolean overlaps(int len) {
        if (next == first) return false;
        int a = at[slot(first)];
        return a >= writeAt && a < writeAt + len;
    }

    /** The array made twice as big (to its most), the samples laid out afresh from its start in their order. */
    private void grow(int len) {
        int want = Math.min(most, Math.max(data.length * 2, data.length + len));
        byte[] big = new byte[want];
        int to = 0;
        for (long q = first; q < next; q++) {
            int s = slot(q);
            System.arraycopy(data, at[s], big, to, size[s]);
            at[s] = to;
            to += size[s];
        }
        data = big;
        writeAt = to;
    }

    /**
     * The sample numbered seq copied into out, from the look-ahead's thread; false when it hasn't come yet. One that
     * has already gone gives the oldest still held instead (out.seq says which came, out.epoch that there was a gap).
     */
    boolean read(long seq, Sample out) {
        lock.lock();
        try {
            if (seq < first) {
                seq = first;
                epoch++;
            }
            if (seq >= next) return false;
            int s = slot(seq);
            if (out.data.length < size[s]) out.data = new byte[Math.max(size[s], out.data.length * 2)];
            System.arraycopy(data, at[s], out.data, 0, size[s]);
            out.size = size[s];
            out.flags = flag[s];
            out.timeUs = time[s];
            out.format = format[s];
            out.seq = seq;
            out.epoch = epoch;
            return true;
        } finally {
            lock.unlock();
        }
    }

    /** The first sample at or after a time: its number (the next to come when none is that late yet). */
    long find(long timeUs) {
        lock.lock();
        try {
            long lo = first, hi = next;
            while (lo < hi) {
                long mid = (lo + hi) >>> 1;
                if (time[slot(mid)] < timeUs) lo = mid + 1;
                else hi = mid;
            }
            return lo;
        } finally {
            lock.unlock();
        }
    }

    /** What the picture has passed is let go (the look-ahead's thread, as it reads on). */
    void dropBefore(long timeUs) {
        lock.lock();
        try {
            while (next > first && time[slot(first)] < timeUs) dropFirst();
        } finally {
            lock.unlock();
        }
    }

    /** The oldest and the newest sample's times (µs); Long.MIN_VALUE when empty. */
    long firstUs() {
        lock.lock();
        try {
            return next == first ? Long.MIN_VALUE : time[slot(first)];
        } finally {
            lock.unlock();
        }
    }

    long lastUs() {
        lock.lock();
        try {
            return next == first ? Long.MIN_VALUE : time[slot(next - 1)];
        } finally {
            lock.unlock();
        }
    }

    /**
     * The count of gaps and take-backs so far: when it has changed, the samples' numbers no longer say where the
     * reader was, and it finds its place again by the time it had got to.
     */
    int epoch() {
        lock.lock();
        try {
            return epoch;
        } finally {
            lock.unlock();
        }
    }

    /** The number the next sample to come will have. */
    long next() {
        lock.lock();
        try {
            return next;
        } finally {
            lock.unlock();
        }
    }

    int count() {
        lock.lock();
        try {
            return (int) (next - first);
        } finally {
            lock.unlock();
        }
    }

    /** Samples let go because the reader was inside (for the tests and the log). */
    long missed() {
        return missed;
    }

    /** The bytes the array takes now. */
    int bytes() {
        lock.lock();
        try {
            return data.length;
        } finally {
            lock.unlock();
        }
    }

    /** Everything goes, and the array back to its first size. */
    void clear() {
        lock.lock();
        try {
            java.util.Arrays.fill(format, null);
            first = next;
            writeAt = 0;
            epoch++;
            if (data.length > FIRST_BYTES) data = new byte[Math.min(FIRST_BYTES, data.length)];
        } finally {
            lock.unlock();
        }
    }
}
