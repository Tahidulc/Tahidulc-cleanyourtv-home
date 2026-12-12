package com.gathin.homefieldtv.engine;

/**
 * A playlist's, a guide's or a catalogue's download (Fetch) paced while a picture needs the line: as the app starts and
 * its live picture settles (StartQuiet) at most START_BPS, while a channel or a film plays (Playing) at most PLAYING_BPS,
 * else as fast as it comes. The reads stay the same; only their speed is held back, so a big M3U, XMLTV or catalogue
 * never takes a stream's bandwidth on a slower line. One per download, on its reading thread.
 */
final class Pace {
    /** Bytes a second while the app's live picture starts and settles (4 Mbit/s). */
    static final long START_BPS = 512L * 1024;
    /** Bytes a second while a picture plays (16 Mbit/s): a live channel's own few Mbit/s left room on most lines. */
    static final long PLAYING_BPS = 2L * 1024 * 1024;
    /** The longest a single pause lasts (it is looked at again after). */
    static final long MOST_PAUSE_MS = 500L;

    /** The rate now: 0 for no limit. */
    static long rate() {
        if (StartQuiet.holding()) return START_BPS;
        if (Playing.busy()) return PLAYING_BPS;
        return 0;
    }

    /**
     * Pure: how long to pause (ms) after bytes were read in elapsedMs at a limit of bps bytes a second, so the reading
     * stays at or under it (0: none; bps 0: no limit). At most MOST_PAUSE_MS.
     */
    static long pauseMs(long bytes, long elapsedMs, long bps) {
        if (bps <= 0 || bytes <= 0) return 0;
        long due = bytes * 1000L / bps - elapsedMs;
        return due <= 0 ? 0 : Math.min(MOST_PAUSE_MS, due);
    }

    /** A connection's bytes read through a Pace. */
    static final class Paced extends java.io.FilterInputStream {
        private final Pace pace = new Pace();

        Paced(java.io.InputStream in) {
            super(in);
        }

        @Override public int read() throws java.io.IOException {
            int b = super.read();
            if (b >= 0) pace.read(1);
            return b;
        }

        @Override public int read(byte[] b, int off, int len) throws java.io.IOException {
            int r = super.read(b, off, len);
            pace.read(r);
            return r;
        }
    }

    private long rate = -1, since, bytes;

    /** n more bytes read: a pause when they came faster than the rate now (counted from when that rate began). */
    void read(int n) {
        if (n <= 0) return;
        long r = rate(), now = StreamGate.now();
        if (r != rate) {
            // A new rate (the start settled, a channel stopped): counted from now.
            rate = r;
            since = now;
            bytes = 0;
        }
        if (r <= 0) return;
        bytes += n;
        long wait = pauseMs(bytes, now - since, r);
        if (wait <= 0) return;
        try {
            Thread.sleep(wait);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
