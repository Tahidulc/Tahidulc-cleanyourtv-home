package com.gathin.tvhomephone.live;

import java.io.InterruptedIOException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The playlists' and guides' reads from the family's provider (the player API, xmltv.php, an M3U: never a stream), at
 * most AT_ONCE at a time, and none starting while a stream starts (streamStarting: START_MS from when the player is
 * given a stream; they wait for it, at most MOST_WAIT_MS), so a channel being tuned to has the line to itself and the
 * provider never sees more than its one stream. Independent reads (an account's live, film and series lists) go side by
 * side on their own threads (in()), never on App.io's, so a read waiting for another holds nothing else up.
 */
final class ApiGate {
    private ApiGate() {}

    static final int AT_ONCE = 3;
    static final long START_MS = 3_000L, MOST_WAIT_MS = 2 * START_MS;

    private static final Semaphore PERMITS = new Semaphore(AT_ONCE, true);
    private static final AtomicInteger OPEN = new AtomicInteger(), MOST = new AtomicInteger();
    private static volatile long startedAt;
    private static final ExecutorService SIDE = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "playlist-api");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    /** A stream is being opened (Streams.source): the reads wait START_MS. */
    static void streamStarting() {
        startedAt = now();
    }

    /** Whether a stream is starting now. */
    static boolean starting() {
        long at = startedAt;
        return at != 0 && now() - at < START_MS;
    }

    /** Tests: as if a stream had just started, or (false) none for a while. */
    static void startedNow(boolean now) {
        startedAt = now ? now() : 0;
    }

    /** A read about to connect: waits while a stream starts (at most MOST_WAIT_MS), then for its turn (AT_ONCE). */
    static void enter() throws InterruptedIOException {
        long until = now() + MOST_WAIT_MS;
        try {
            while (starting() && now() < until) Thread.sleep(50);
            PERMITS.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("asked to stop");
        }
        MOST.accumulateAndGet(OPEN.incrementAndGet(), Math::max);
    }

    static void leave() {
        OPEN.decrementAndGet();
        PERMITS.release();
    }

    /** The most reads at once since last asked (then from now). */
    static int takeMost() {
        return MOST.getAndSet(OPEN.get());
    }

    /** Work that reads from the provider, on a thread of its own. */
    static <T> Future<T> in(Callable<T> work) {
        return SIDE.submit(work);
    }
}
