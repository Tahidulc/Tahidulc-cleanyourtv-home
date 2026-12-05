package com.gathin.tvhome;

import android.app.Activity;
import android.os.Debug;
import android.os.Handler;
import android.os.Process;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.Window;

/**
 * Home's timings, for the memory log (MemoryWatch, memlog.txt), so a TV can be measured from its log alone, release
 * builds included:
 * <ul>
 * <li>once each time Home is made, an event line: from the process's start and from Home's onCreate to its first frame
 *     on the screen, how long Home took to build (HomeV2.create), and the Java and native memory then
 *     ("event=home-first-frame proc=2140ms create=610ms build=480ms java=21480K nat=38112K");</li>
 * <li>each minute, on the minute's line: Home's frames (FrameStats: how many, slow and frozen ones, p90, the worst,
 *     those drawn while no key was pressed for five seconds) and the last return to Home, from its onResume to the
 *     first frame after it ("back=120ms").</li>
 * </ul>
 * Android's own frame figures (FrameMetrics), handed to the log's thread, only while Home is in front: nothing per
 * frame on the main thread, and nothing at all while an app is in front.
 */
final class PerfLog {
    private PerfLog() { }

    static final FrameStats FRAMES = new FrameStats();

    private static volatile long lastKeyAt = Long.MIN_VALUE / 2;
    private static volatile long createAt, builtMs;
    private static volatile boolean firstPending;
    private static volatile long resumedAt;
    private static volatile long backMs = -1;
    private static Window watched;
    private static Window.OnFrameMetricsAvailableListener listener;

    /** A key on Home (HomeV2.key). */
    static void key() {
        lastKeyAt = SystemClock.uptimeMillis();
    }

    /** Home's onCreate begins (MainActivity). */
    static void creating() {
        createAt = SystemClock.uptimeMillis();
        firstPending = true;
    }

    /** Home is built (HomeV2's constructor and create, begun at the uptime since). */
    static void built(long since) {
        builtMs = SystemClock.uptimeMillis() - since;
    }

    /** Home in front (onResume): its frames counted until unwatch. */
    static void watch(Activity a) {
        Handler h = MemoryWatch.handler();
        if (h == null || a == null) return;
        Window w = a.getWindow();
        if (w == watched) return;
        unwatch();
        resumedAt = SystemClock.uptimeMillis();
        listener = (win, m, dropped) -> frame(m);
        try {
            w.addOnFrameMetricsAvailableListener(listener, h);
            watched = w;
        } catch (RuntimeException e) {
            listener = null;
        }
    }

    /** Home leaves the front (onPause). */
    static void unwatch() {
        Window w = watched;
        Window.OnFrameMetricsAvailableListener l = listener;
        watched = null;
        listener = null;
        if (w == null || l == null) return;
        try {
            w.removeOnFrameMetricsAvailableListener(l);
        } catch (RuntimeException ignored) {
            // already gone with its window
        }
    }

    /** The log's thread: one frame of Home's. */
    private static void frame(FrameMetrics m) {
        long total = m.getMetric(FrameMetrics.TOTAL_DURATION);
        // When the frame was done, on the uptime clock (the vsync it was meant for, and how long it took).
        long doneMs = (m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP) + total) / 1_000_000L;
        FRAMES.add(total, doneMs - lastKeyAt > FrameStats.IDLE_MS);
        long resumed = resumedAt;
        if (resumed > 0) {
            resumedAt = 0;
            backMs = Math.max(0, doneMs - resumed);
        }
        if (firstPending) {
            firstPending = false;
            long proc = doneMs - Process.getStartUptimeMillis();
            Runtime rt = Runtime.getRuntime();
            MemoryWatch.note(MemoryWatch.event("home-first-frame", "proc=" + proc + "ms create=" + (doneMs - createAt)
                    + "ms build=" + builtMs + "ms java=" + (rt.totalMemory() - rt.freeMemory()) / 1024 + "K nat="
                    + Debug.getNativeHeapAllocatedSize() / 1024 + "K"));
        }
    }

    /** The minute's part of the log's line: Home's frames, and the last return to Home ("back=-" when none). */
    static String takeLine() {
        long b = backMs;
        backMs = -1;
        return FRAMES.takeLine() + " back=" + (b < 0 ? "-" : b + "ms");
    }
}
