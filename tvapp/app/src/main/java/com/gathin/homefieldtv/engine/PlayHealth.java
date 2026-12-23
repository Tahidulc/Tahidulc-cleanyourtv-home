package com.gathin.homefieldtv.engine;

/**
 * How the live picture is doing, as its player last said (LiveTv each second: what it has buffered; PlayDiag each
 * minute: what the stream takes and what the line was measured to give), for the one piece of work that may share the
 * line with it: the guide read again after a read that failed (Library: GUIDE_RETRY). That goes ahead only while the
 * line has room (room()), and its download is let go of once the buffer drains (draining()). Nothing said lately (a
 * film, a stream with no measure of the line: MPEG-TS, which comes at the stream's own pace): no room. Any thread.
 */
public final class PlayHealth {
    private PlayHealth() {}

    /** The line must give this many times what the stream takes. */
    static final int TIMES = 3;
    /** The buffer the picture must hold before the line is shared, and what it may not fall under while it is. */
    static final long HEALTHY_MS = 10_000L, LOW_MS = 6_000L;
    /** How old the minute's measure and the second's may be. */
    static final long MINUTE_FRESH_MS = 150_000L, SECOND_FRESH_MS = 5_000L;

    private static long estBps, streamBps, minuteAt, bufferedMs, bufferedAt;

    /** The minute's measure: Media3's estimate of the line (0: none), what the stream took. */
    public static synchronized void minute(long estimateBps, long rateBps) {
        estBps = estimateBps;
        streamBps = rateBps;
        minuteAt = Clock.now();
    }

    /** What the live player has buffered now. */
    public static synchronized void buffered(long ms) {
        bufferedMs = ms;
        bufferedAt = Clock.now();
    }

    /** Live TV let go of its stream: nothing known. */
    public static synchronized void clear() {
        estBps = streamBps = minuteAt = bufferedMs = bufferedAt = 0;
    }

    /** What is buffered now, -1 when the player hasn't said in SECOND_FRESH_MS. */
    public static synchronized long bufferedNow() {
        return bufferedAt > 0 && Clock.now() - bufferedAt <= SECOND_FRESH_MS ? bufferedMs : -1;
    }

    /** Whether the line has room for a download beside the picture now. */
    public static synchronized boolean room() {
        long now = Clock.now();
        boolean fresh = minuteAt > 0 && now - minuteAt <= MINUTE_FRESH_MS && bufferedAt > 0 && now - bufferedAt <= SECOND_FRESH_MS;
        return fresh && room(estBps, streamBps, bufferedMs);
    }

    /** Pure: the line measured at TIMES what the stream takes, and HEALTHY_MS buffered. */
    static boolean room(long estimateBps, long rateBps, long bufferedMs) {
        return rateBps > 0 && estimateBps >= TIMES * rateBps && bufferedMs >= HEALTHY_MS;
    }

    /** Pure: the buffer that was startMs when the download began has drained: under half of it, or under LOW_MS. */
    static boolean draining(long startMs, long nowMs) {
        return nowMs >= 0 && nowMs < Math.max(LOW_MS, startMs / 2);
    }

    /** The clock (the tests stand in for it). */
    static final class Clock {
        static volatile java.util.function.LongSupplier source = android.os.SystemClock::elapsedRealtime;

        static long now() {
            return source.getAsLong();
        }
    }
}
