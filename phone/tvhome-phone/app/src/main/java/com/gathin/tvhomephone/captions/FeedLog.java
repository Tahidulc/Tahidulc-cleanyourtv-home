package com.gathin.tvhomephone.captions;

/**
 * Which part of the stream each part of the sound given to the recogniser came from, when it is read ahead of the
 * picture: the recogniser counts the sound it was given (16 kHz samples from its start); the picture plays by the
 * stream's own time. A mark says "the sample numbered so was at this time in the stream"; the sound runs on evenly from
 * each mark to the next (a new one after every gap, jump or drift). The last marks are kept. Pure Java; any thread.
 */
public final class FeedLog {
    static final int MAX = 48;

    private final long[] index = new long[MAX], timeUs = new long[MAX];
    private int n;

    /** From the sample numbered so, the sound is the stream's from timeUs on. */
    public synchronized void mark(long sample, long streamUs) {
        // The same place marked again takes the new time; one before the last mark drops what it overtakes.
        while (n > 0 && index[n - 1] >= sample) n--;
        if (n == MAX) {
            System.arraycopy(index, 1, index, 0, MAX - 1);
            System.arraycopy(timeUs, 1, timeUs, 0, MAX - 1);
            n--;
        }
        index[n] = sample;
        timeUs[n] = streamUs;
        n++;
    }

    /** The stream's time (µs) the sample numbered so is expected at by the last mark; Long.MIN_VALUE with no mark. */
    public synchronized long expectUs(long sample) {
        if (n == 0) return Long.MIN_VALUE;
        return timeUs[n - 1] + (sample - index[n - 1]) * 1_000_000L / Pcm.RATE;
    }

    /**
     * The stream's time (ms) of a place in the sound given (ms from the recogniser's start); Long.MIN_VALUE with no
     * mark. A place before the first mark is taken as running evenly up to it.
     */
    public synchronized long streamMs(long posMs) {
        if (n == 0) return Long.MIN_VALUE;
        long sample = posMs * Pcm.RATE / 1000;
        int i = n - 1;
        while (i > 0 && index[i] > sample) i--;
        return (timeUs[i] + (sample - index[i]) * 1_000_000L / Pcm.RATE) / 1000;
    }

    public synchronized boolean isEmpty() {
        return n == 0;
    }

    public synchronized int marks() {
        return n;
    }

    public synchronized void clear() {
        n = 0;
    }
}
