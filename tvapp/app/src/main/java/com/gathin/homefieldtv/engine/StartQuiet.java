package com.gathin.homefieldtv.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * The live picture first as the app starts: the start's work that can wait (the catalogue read, the refreshes' first
 * look, the update look, the launcher's cards, the pictures ahead of being asked for) is held until the channel the app
 * opened on has drawn its first frame and played on SETTLE_MS, then done on the quiet thread (Exec.quiet: background
 * priority, one piece at a time, STEP_MS apart), so the player's own threads, the network and the collector are the
 * stream's while it starts. With no stream to wait for it goes NO_STREAM_MS after the start; a stream that never shows a
 * frame (a dead channel) holds it MOST_MS at most.
 *
 * <p>Only TvActivity arms it (begin), so a reminder's alarm, the launcher's cards provider and the JVM tests go on at
 * once as before. Any thread.
 */
public final class StartQuiet {
    private StartQuiet() {}

    /** How long the first frame plays before the held work starts. */
    public static final long SETTLE_MS = 4_000L;
    /** With no stream expected (Start on: Home, the guide, films): how long after the start the held work waits. */
    public static final long NO_STREAM_MS = 2_500L;
    /** The most it is held, the first frame or not. */
    public static final long MOST_MS = 15_000L;
    /** The pause after each piece of held work, so the pieces come one by one rather than all at once. */
    public static final long STEP_MS = 250L;

    private static boolean armed, released, expect;
    private static long begunAt, askedAt, framedAt;
    private static final List<Runnable> held = new ArrayList<>();
    private static final Runnable tick = StartQuiet::tick;

    /**
     * The app's first screen being made (TvActivity.onCreate): the start's work held from now. expectStream: a stream is
     * on its way (Start on: Last channel, the launcher's channel), so the held work waits for its first frame however long
     * the channels take to read (MOST_MS at most).
     */
    public static void begin(boolean expectStream) {
        long now = StreamGate.now();
        begin(now, expectStream);
        schedule(now);
    }

    static synchronized void begin(long now, boolean expectStream) {
        armed = true;
        released = false;
        expect = expectStream;
        begunAt = now;
        askedAt = 0;
        framedAt = 0;
    }

    /** A stream was asked of the player (LiveTv.prepare): the held work waits for its first frame. */
    public static void streamAsked() {
        streamAsked(StreamGate.now());
    }

    static synchronized void streamAsked(long now) {
        if (armed && !released && askedAt == 0) askedAt = now;
    }

    /** The live picture's first frame is up (LiveTv.onRenderedFirstFrame): the held work goes SETTLE_MS on. */
    public static void framed() {
        long now = StreamGate.now();
        if (framed(now)) {
            schedule(now);
            perfFrame(now);
        }
    }

    /** The timing log (Perf): the app's start to the first frame, and the process's own start to it. */
    private static void perfFrame(long now) {
        long since;
        synchronized (StartQuiet.class) {
            since = now - begunAt;
        }
        long process = -1;
        try {
            process = android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis();
        } catch (RuntimeException ignored) {
            // not known here
        }
        Perf.ms("start.firstFrame", since, "process=" + process + "ms");
    }

    /** The first frame noted at now; true when it is the first since begin(). */
    static synchronized boolean framed(long now) {
        if (!armed || released || framedAt != 0) return false;
        framedAt = now;
        return true;
    }

    /** Whether the start's work is being held now (the stream starting or settling). */
    public static synchronized boolean holding() {
        return armed && !released;
    }

    /** r once the stream has settled (on the quiet thread); on the quiet thread at once when nothing is held. Once per r. */
    public static void after(Runnable r) {
        synchronized (StartQuiet.class) {
            if (armed && !released) {
                if (!held.contains(r)) held.add(r);
                return;
            }
        }
        Exec.quiet(r);
    }

    /**
     * Pure: when the held work goes (StreamGate.now()'s clock). The first frame: SETTLE_MS after it; a stream asked for or
     * expected, no frame yet: MOST_MS after the start; nothing to wait for: NO_STREAM_MS after the start. Never past MOST_MS.
     */
    static long dueAt(long begunAt, boolean expect, long askedAt, long framedAt) {
        long most = begunAt + MOST_MS;
        if (framedAt > 0) return Math.min(most, framedAt + SETTLE_MS);
        if (askedAt > 0 || expect) return most;
        return begunAt + NO_STREAM_MS;
    }

    /** Looked at again now: the held work let go when it is due. True when nothing is held any more. */
    static boolean poll(long now) {
        List<Runnable> go;
        synchronized (StartQuiet.class) {
            if (!armed || released) return true;
            if (now < dueAt(begunAt, expect, askedAt, framedAt)) return false;
            released = true;
            go = new ArrayList<>(held);
            held.clear();
        }
        for (Runnable r : go) {
            Exec.quiet(() -> {
                r.run();
                step();
            });
        }
        return true;
    }

    /** The quiet thread's breath between two pieces of held work (none in previews and tests that run it at once). */
    private static void step() {
        if (Exec.inline) return;
        try {
            Thread.sleep(STEP_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void tick() {
        long now = StreamGate.now();
        if (!poll(now)) schedule(now);
    }

    /** The next look on the main thread, when the held work is next due. */
    private static void schedule(long now) {
        long due;
        synchronized (StartQuiet.class) {
            if (!armed || released) return;
            due = dueAt(begunAt, expect, askedAt, framedAt);
        }
        Exec.main.removeCallbacks(tick);
        Exec.main.postDelayed(tick, Math.max(0L, due - now) + 20L);
    }

    /** How many pieces of work are held now (the tests). */
    static synchronized int heldCount() {
        return held.size();
    }

    /** Tests: as before any start (nothing held, nothing armed). */
    static synchronized void reset() {
        armed = false;
        released = false;
        expect = false;
        held.clear();
        begunAt = askedAt = framedAt = 0;
        Exec.main.removeCallbacks(tick);
    }
}
