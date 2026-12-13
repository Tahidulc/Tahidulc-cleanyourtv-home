package com.gathin.homefieldtv;

import android.os.SystemClock;
import android.view.Choreographer;

import com.gathin.homefieldtv.engine.Perf;

/**
 * The main thread watched while a screen is on show, for the HFPerf log (Perf), cheaply: a frame callback each frame that
 * compares the frame's time with the last one's and, when the gap is over STALL_MS, writes one line with what the main
 * thread was last told it was doing (tag: a constant word set at a few places: a key, a screen pushed, Home's rows made,
 * the guide or the catalogue taken in). No stacks, no message logging; nothing at all while the app is out of sight.
 * Also times a coming back (onResume after the app was out of sight, the process already up): its first frame and how
 * long the screen on top took to be shown again, so a warm start can be measured as a cold one is (start.firstFrame).
 *
 * <pre>
 *   HFPerf: main.stall 1240 ms home.publish
 *   HFPerf: resume.firstFrame 182 ms screen=HomeScreen shown=41ms
 * </pre>
 */
final class MainWatch implements Choreographer.FrameCallback {
    /** A gap between two frames longer than this is written (a key or an animation visibly held up). */
    static final long STALL_MS = 200L;

    private static final MainWatch WATCH = new MainWatch();

    private boolean on;
    private long lastNanos;
    /** A coming back being timed: when onResume began (uptime ms; 0: none), the screen and how long shown() took. */
    private long resumeAt;
    private String resumeScreen = "";
    private long shownMs;
    private int framesSinceResume;

    private MainWatch() {}

    /** What the main thread does next, for a stall's line (a constant word). */
    static void tag(String what) {
        Perf.tag(what);
    }

    /** Pure: the stall a frame at nowNanos shows after one at lastNanos (ms), or 0 when it is under STALL_MS (or none). */
    static long stallMs(long lastNanos, long nowNanos) {
        if (lastNanos <= 0 || nowNanos <= lastNanos) return 0;
        long ms = (nowNanos - lastNanos) / 1_000_000L;
        return ms > STALL_MS ? ms : 0;
    }

    /** A screen is on show (the activity resumed): watched from its next frame. Main thread. */
    static void start() {
        if (!Perf.on || WATCH.on) return;
        WATCH.on = true;
        WATCH.lastNanos = 0;
        Choreographer.getInstance().postFrameCallback(WATCH);
    }

    /** Out of sight (the activity paused): no longer watched, no frame asked for. Main thread. */
    static void stop() {
        if (!WATCH.on) return;
        WATCH.on = false;
        WATCH.resumeAt = 0;
        Choreographer.getInstance().removeFrameCallback(WATCH);
    }

    /** Coming back from out of sight (a warm start): from began (uptime ms), screen on top shown in shownMs. */
    static void resumed(long began, String screen, long shownMs) {
        if (!Perf.on) return;
        WATCH.resumeAt = began;
        WATCH.resumeScreen = screen == null ? "" : screen;
        WATCH.shownMs = shownMs;
        WATCH.framesSinceResume = 0;
    }

    @Override public void doFrame(long frameTimeNanos) {
        if (!on) return;
        long stall = stallMs(lastNanos, frameTimeNanos);
        if (stall > 0) Perf.ms("main.stall", stall, Perf.tag());
        lastNanos = frameTimeNanos;
        if (resumeAt > 0 && ++framesSinceResume >= 2) {
            // The frame after the first drawn since onResume: that first frame is on the screen.
            Perf.ms("resume.firstFrame", SystemClock.uptimeMillis() - resumeAt, "screen=" + resumeScreen + " shown=" + shownMs + "ms");
            resumeAt = 0;
        }
        Choreographer.getInstance().postFrameCallback(this);
    }
}
