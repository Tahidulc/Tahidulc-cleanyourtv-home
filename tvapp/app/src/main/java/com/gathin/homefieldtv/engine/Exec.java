package com.gathin.homefieldtv.engine;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The app's threads: a few for reading playlists, guides, catalogues and pictures; one of its own for the quick work
 * worked out from them (the lists the screens show, search, Home's rows), so that never waits behind a download; and the
 * main thread's handler. Something going wrong off the main thread, out of memory too, is noted (Problems: its kind and
 * where, never its message) rather than closing the app; out of memory there also lets go of what can be read again
 * (lowOnMemory). On the TV (guardMain), what the threads hand back to the main thread is guarded the same way: a reading
 * that comes back wrong is noted and left, never the app closed for it.
 */
public final class Exec {
    private Exec() {}

    private static final ExecutorService IO = Executors.newFixedThreadPool(3);
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "homefield-work");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    /**
     * The quiet thread: the start's own work that can wait (StartQuiet: the catalogue read, the refreshes' first look, the
     * update look, the launcher's cards), one at a time at Android's background priority, so it never takes a core or the
     * collector's time from the live picture starting. Never the player's threads (those are Media3's own).
     */
    public static final int QUIET_THREADS = 1;
    /** The quiet thread's name (the tests: the work ran there). */
    public static final String QUIET_NAME = "homefield-quiet";
    /** The quiet thread's Linux id once it is running (0 before): hurryQuiet() raises it while someone waits. */
    private static volatile int quietTid;
    private static final ExecutorService QUIET = Executors.newFixedThreadPool(QUIET_THREADS, r -> {
        Thread t = new Thread(() -> {
            quietTid = android.os.Process.myTid();
            background();
            r.run();
        }, QUIET_NAME);
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final AtomicInteger busy = new AtomicInteger();
    public static final Handler main = new Handler(Looper.getMainLooper());
    /** Previews and tests: work that would go off the main thread runs at once on the caller's. */
    public static volatile boolean inline;
    /** Out of memory on a thread: run on the main thread to let go of what can be read again (Guard.relieve). */
    public static volatile Runnable lowOnMemory;
    /** On the TV (Guard): what is handed back to the main thread is guarded too (never in the JVM tests: there it fails loudly). */
    public static volatile boolean guardMain;

    /** Off the main thread (at once, in a preview). */
    public static void io(Runnable r) {
        if (inline) r.run();
        else IO.execute(guarded(r));
    }

    /** Quick work off the main thread, on its own thread, in the order asked (at once, in a preview). */
    public static void work(Runnable r) {
        if (inline) r.run();
        else WORK.execute(guarded(r));
    }

    /**
     * Work of the start's that can wait, on the quiet thread (background priority, one at a time, in the order asked; at
     * once in a preview). Each piece starts at background priority again, even after hurryQuiet().
     */
    public static void quiet(Runnable r) {
        if (inline) {
            r.run();
            return;
        }
        Runnable g = guarded(r);
        QUIET.execute(() -> {
            background();
            g.run();
        });
    }

    /**
     * Short work nobody waits on that should not queue behind long work either (the quiet thread's films read, the IO
     * threads' downloads of a guide, minutes each): on a thread of its own, at background priority (at once in a preview).
     */
    public static void alone(String name, Runnable r) {
        if (inline) {
            r.run();
            return;
        }
        Runnable g = guarded(r);
        Thread t = new Thread(() -> {
            background();
            g.run();
        }, name);
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /**
     * Someone waits for what the quiet thread is doing now (a screen asked for the catalogue it is reading): it goes on
     * at the ordinary priority until its piece is done.
     */
    public static void hurryQuiet() {
        int tid = quietTid;
        if (tid == 0 || inline) return;
        try {
            android.os.Process.setThreadPriority(tid, android.os.Process.THREAD_PRIORITY_DEFAULT);
        } catch (RuntimeException ignored) {
            // not allowed here: it finishes at its own pace
        }
    }

    /** The calling thread at Android's background priority (the quiet thread's). */
    private static void background() {
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        } catch (RuntimeException ignored) {
            // not allowed here: Java's lowest priority stands
        }
    }

    /** lower()'s answer when the thread's priority couldn't be read (restore() then leaves it be). */
    public static final int UNKNOWN_PRIORITY = Integer.MIN_VALUE;

    /**
     * Long work nobody is waiting on (a guide parsed and stored, the lean film store made) on a shared thread (Exec.IO):
     * the calling thread at Android's background priority until restore(the answer), so it never takes a core or the
     * collector's time from the main thread. Returns the priority it had (UNKNOWN_PRIORITY when it couldn't be read).
     */
    public static int lower() {
        int was;
        try {
            was = android.os.Process.getThreadPriority(android.os.Process.myTid());
        } catch (RuntimeException e) {
            return UNKNOWN_PRIORITY;
        }
        background();
        return was;
    }

    /** The calling thread back at the priority lower() returned (the pool's next job runs as it would have). */
    public static void restore(int was) {
        if (was == UNKNOWN_PRIORITY) return;
        try {
            android.os.Process.setThreadPriority(was);
        } catch (RuntimeException ignored) {
            // not allowed here: nothing more to do
        }
    }

    /** On the main thread, next. */
    public static void main(Runnable r) {
        main.post(guardMain ? onMain(r) : r);
    }

    /** r, any error it has on the main thread noted and left (the app carries on). */
    public static Runnable onMain(Runnable r) {
        return () -> {
            try {
                r.run();
            } catch (RuntimeException | OutOfMemoryError | StackOverflowError e) {
                trouble(e);
            }
        };
    }

    /** Something that went wrong and was carried on through: noted; out of memory lets go of what can be read again. */
    public static void trouble(Throwable e) {
        try {
            android.util.Log.w("HomefieldTv", "background work failed: " + e.getClass().getSimpleName());
            Problems.background(Thread.currentThread(), e);
            Runnable low = lowOnMemory;
            if (low != null && Problems.isOom(e)) main.post(low);
        } catch (Throwable ignored) {
            // nothing more to do
        }
    }

    /** Tests: how much is waiting for, or running on, the threads off the main one. */
    public static int busy() {
        return busy.get();
    }

    private static Runnable guarded(Runnable r) {
        busy.incrementAndGet();
        return () -> {
            try {
                r.run();
            } catch (Throwable e) {
                // Never the message: it can hold a playlist's address. The app carries on, out of memory too.
                trouble(e);
            } finally {
                busy.decrementAndGet();
            }
        };
    }
}
