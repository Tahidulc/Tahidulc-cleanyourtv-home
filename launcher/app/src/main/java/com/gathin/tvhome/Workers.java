package com.gathin.tvhome;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Home's worker threads: named (a trace or a crash says "home-pics-3", not "pool-3-thread-4") and at background
 * priority, below the main thread and the graphics thread.
 *
 * <p>Home's readers and picture decoders ran at the main thread's own priority: a page of posters decoding on six
 * threads at once took the CPU's four cores from the main thread while it moved the focus, and each D-pad press waited
 * its turn (the TCL's MediaTek has four small cores). At background priority they still have the whole CPU when Home is
 * still, and give way the moment it has a frame to draw. Plain Java where it can be: the priority is Android's, and a
 * JVM test (where Android's Process is a stub) gets plain threads.
 */
final class Workers {
    private Workers() { }

    /** Android's THREAD_PRIORITY_BACKGROUND (a nice of 10). */
    static final int BACKGROUND = 10;

    /** A pool of n threads named name-1, name-2 and so on, at background priority. */
    static ExecutorService pool(String name, int n) {
        return n <= 1 ? Executors.newSingleThreadExecutor(factory(name)) : Executors.newFixedThreadPool(n, factory(name));
    }

    /** One thread, as pool(name, 1). */
    static ExecutorService one(String name) {
        return pool(name, 1);
    }

    /** The threads' factory: named, at background priority, not holding the process up as it ends. */
    static ThreadFactory factory(String name) {
        AtomicInteger count = new AtomicInteger();
        return r -> {
            Thread t = new Thread(() -> {
                lower();
                r.run();
            }, name + "-" + count.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
    }

    /** This thread at background priority (nothing on the JVM, where Android's Process is a stub). */
    static void lower() {
        try {
            android.os.Process.setThreadPriority(BACKGROUND);
        } catch (RuntimeException | LinkageError ignored) {
            // the tests' plain JVM
        }
    }
}
