package com.gathin.homefieldtv.engine;

import java.io.InterruptedIOException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The playlists' and guides' reads from the family's provider (the player API, xmltv.php, an M3U: never a stream), at
 * most AT_ONCE at a time, and none starting while a stream starts (StreamGate.starting: they wait for it, at most
 * MOST_WAIT_MS), so a channel being tuned to has the line to itself and the provider never sees more than its one
 * stream. Independent reads (an account's live, film and series lists) go side by side on their own threads (in()),
 * never on Exec's, so a read waiting for another never holds up the app's other work.
 */
public final class ApiGate {
    private ApiGate() {}

    /** The most reads at once (the provider's player API answers several; its streams are counted apart). */
    public static final int AT_ONCE = 3;
    /** The longest a read waits for a stream to finish starting before it goes ahead all the same. */
    static final long MOST_WAIT_MS = 2 * StreamGate.START_MS;

    private static final Semaphore PERMITS = new Semaphore(AT_ONCE, true);
    private static final AtomicInteger OPEN = new AtomicInteger(), MOST = new AtomicInteger();
    private static final ExecutorService SIDE = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "homefield-api");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /** A read about to connect: waits while a stream starts (at most MOST_WAIT_MS), then for its turn (AT_ONCE). */
    static void enter() throws InterruptedIOException {
        long until = StreamGate.now() + MOST_WAIT_MS;
        try {
            while (StreamGate.starting() && StreamGate.now() < until) {
                Thread.sleep(Math.max(10L, Math.min(100L, StreamGate.startingLeft())));
            }
            PERMITS.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("asked to stop");
        }
        MOST.accumulateAndGet(OPEN.incrementAndGet(), Math::max);
    }

    /** A read done (its answer closed). */
    static void leave() {
        OPEN.decrementAndGet();
        PERMITS.release();
    }

    /** Reads open now, and the most at once since the tests last asked (then from now). */
    static int open() {
        return OPEN.get();
    }

    static int takeMost() {
        return MOST.getAndSet(OPEN.get());
    }

    /** Work that reads from the provider, on a thread of its own (it takes its turn at each read: enter()). */
    static <T> Future<T> in(Callable<T> work) {
        return SIDE.submit(work);
    }
}
