package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;

import com.gathin.homefieldtv.breaks.BlackWatch;
import com.gathin.homefieldtv.breaks.LogoWatch;

/**
 * The break intros' look at the live picture (BreakIntros), only while one of their windows is open: twice a second a
 * tiny copy of the whole frame (64 x 36, for a black picture: BlackWatch) and, on a channel whose logo spot is lined up,
 * of the spot and an area beside it (80 x 20, for its logo going: LogoWatch); ten times a second while the picture is
 * black, to time it. The copies are PixelCopy's of the live picture's surface, scaled down on the GPU, asked for and
 * read on a thread of their own at background priority, one at a time, so neither the main thread nor the picture
 * waits for them; nothing is made while it runs but the two small bitmaps, once.
 *
 * <p>A picture that can't be copied (tunnelled playback, a protected stream) tells the sink so, and is asked again only
 * every few seconds.
 */
final class PictureWatch {
    /** Where the live picture is. */
    interface Source {
        /** The live picture's SurfaceView, or null. */
        SurfaceView picture();

        /** The video's own size in pixels {width, height}: {0, 0} while not known. */
        int[] videoPixels();

        /** The channel's logo spot and its reference (LogoWatch.region), or null for none. */
        float[] logoRegion();
    }

    /** What the copies say (on the main thread; at: SystemClock.uptimeMillis of the copy). */
    interface Sink {
        void whole(boolean black, long at);

        /** The spot and its reference measured (LogoWatch.measures; null when that copy failed). */
        void logo(float[] measures, long at);

        /** The picture couldn't be copied, and why (once, as the copies start failing). */
        void unread(String why);
    }

    static final int WHOLE_W = 64, WHOLE_H = 36, SPOT_W = 80, SPOT_H = 20;
    /** Every half second; ten times a second while the picture is black; the logo no more than twice a second. */
    static final long EVERY_MS = 500L, BLACK_MS = 100L, LOGO_MS = 450L;
    /** After this many copies in a row fail, ask only every few seconds. */
    static final int FAILS = 6;
    static final long FAILED_MS = 5_000L;
    /** A copy that hasn't come back in this long is let go (its bitmaps with it). */
    static final long LOST_MS = 5_000L;
    /**
     * A copy is made on the app's drawing thread (HWUI's RenderThread), however small the bitmap: on a TV whose decoder's
     * frames must be untiled first (a 4K stream on the TCL: 600 to 1,000 ms a copy), nothing on the screen is drawn
     * meanwhile. A copy this slow, SLOW_COPIES times in a row, and the picture isn't copied again for that size of picture.
     */
    static final long SLOW_MS = 250L;
    static final int SLOW_COPIES = 2;

    private static HandlerThread thread;
    private static Handler worker;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Source source;
    private final Sink sink;
    private Bitmap whole, spot;
    private int[] wholePx, spotPx;
    private boolean running, busy, held;
    private long lastLogoAt, askedAt;
    /** The size of picture (width x height) whose copies proved too slow (SLOW_MS): not copied again. 0: none. */
    private long slowPixels;
    private int fails, slow, generation;
    private final Runnable step = this::step;

    PictureWatch(Source source, Sink sink) {
        this.source = source;
        this.sink = sink;
    }

    boolean running() {
        return running;
    }

    void start() {
        if (running) return;
        running = true;
        fails = 0;
        slow = 0;
        held = false;
        lastLogoAt = 0;
        generation++;
        if (busy) {
            // a copy from before still out: it keeps its bitmaps, the next ones are new
            whole = spot = null;
            wholePx = spotPx = null;
            busy = false;
        }
        main.removeCallbacks(step);
        main.post(step);
    }

    void stop() {
        running = false;
        generation++;
        main.removeCallbacks(step);
    }

    private void next(long ms) {
        main.removeCallbacks(step);
        if (running) main.postDelayed(step, ms);
    }

    /** Main thread: what to copy now, asked for on the copies' own thread. */
    private void step() {
        if (!running || held) return;
        long now = SystemClock.uptimeMillis();
        if (busy) {
            if (now - askedAt < LOST_MS) {
                next(BLACK_MS);
                return;
            }
            // lost: a fresh pair of bitmaps, so a late answer can't write into the next copy's
            whole = spot = null;
            wholePx = spotPx = null;
            busy = false;
        }
        SurfaceView sv = source.picture();
        int[] vp = source.videoPixels();
        Surface s = sv == null ? null : sv.getHolder().getSurface();
        if (s == null || !s.isValid() || vp == null || vp[0] <= 0 || vp[1] <= 0) {
            next(EVERY_MS * 2);
            return;
        }
        long pixels = (long) vp[0] * vp[1];
        if (pixels == slowPixels) {
            hold("copies of this picture (" + vp[0] + " x " + vp[1] + ") were too slow before");
            return;
        }
        float[] region = now - lastLogoAt >= LOGO_MS ? source.logoRegion() : null;
        Rect from = null;
        if (region != null) {
            Rect r = new Rect(Math.round(region[0] * vp[0]), Math.round(region[1] * vp[1]), Math.round(region[2] * vp[0]),
                    Math.round(region[3] * vp[1]));
            if (r.width() >= 4 && r.height() >= 2) {
                from = r;
                lastLogoAt = now;
            }
        }
        if (whole == null) {
            whole = Bitmap.createBitmap(WHOLE_W, WHOLE_H, Bitmap.Config.ARGB_8888);
            wholePx = new int[WHOLE_W * WHOLE_H];
        }
        if (from != null && spot == null) {
            spot = Bitmap.createBitmap(SPOT_W, SPOT_H, Bitmap.Config.ARGB_8888);
            spotPx = new int[SPOT_W * SPOT_H];
        }
        busy = true;
        askedAt = now;
        Job j = new Job(generation, pixels, s, from, region != null && region[4] > 0.5f, whole, wholePx, spot, spotPx);
        worker().post(() -> askWhole(j));
    }

    /** One copy's work: what it reads into, and what it found. */
    static final class Job {
        final int gen;
        final long pixels;
        final Surface surface;
        final Rect logoFrom;
        final boolean spotLeft;
        final Bitmap whole, spot;
        final int[] wholePx, spotPx;
        long at;
        /** How long the copies took (ms), the whole frame's and the spot's. */
        long took;
        boolean black;

        Job(int gen, long pixels, Surface surface, Rect logoFrom, boolean spotLeft, Bitmap whole, int[] wholePx, Bitmap spot,
                int[] spotPx) {
            this.gen = gen;
            this.pixels = pixels;
            this.surface = surface;
            this.logoFrom = logoFrom;
            this.spotLeft = spotLeft;
            this.whole = whole;
            this.wholePx = wholePx;
            this.spot = spot;
            this.spotPx = spotPx;
        }
    }

    /** The copies' thread: the whole frame asked for (its answer comes on this thread too). */
    private void askWhole(Job j) {
        j.at = SystemClock.uptimeMillis();
        try {
            PixelCopy.request(j.surface, j.whole, r -> wholeDone(j, r), worker());
        } catch (RuntimeException e) {
            hand(j, false, null, e.getClass().getSimpleName());
        }
    }

    private void wholeDone(Job j, int result) {
        if (result != PixelCopy.SUCCESS) {
            hand(j, false, null, "PixelCopy answered " + result);
            return;
        }
        try {
            j.whole.getPixels(j.wholePx, 0, WHOLE_W, 0, 0, WHOLE_W, WHOLE_H);
            j.black = BlackWatch.black(j.wholePx, j.wholePx.length);
        } catch (RuntimeException e) {
            hand(j, false, null, e.getClass().getSimpleName());
            return;
        }
        if (j.logoFrom == null || j.spot == null) {
            hand(j, true, null, null);
            return;
        }
        try {
            PixelCopy.request(j.surface, j.logoFrom, j.spot, r -> spotDone(j, r), worker());
        } catch (RuntimeException e) {
            hand(j, true, null, null);
        }
    }

    private void spotDone(Job j, int result) {
        float[] m = null;
        if (result == PixelCopy.SUCCESS) {
            try {
                j.spot.getPixels(j.spotPx, 0, SPOT_W, 0, 0, SPOT_W, SPOT_H);
                m = LogoWatch.measures(j.spotPx, SPOT_W, SPOT_H, j.spotLeft);
            } catch (RuntimeException e) {
                m = null;
            }
        }
        hand(j, true, m, null);
    }

    /** To the main thread with what a copy found. */
    private void hand(Job j, boolean ok, float[] measures, String why) {
        j.took = SystemClock.uptimeMillis() - j.at;
        main.post(() -> landed(j, ok, measures, why));
    }

    /** Main thread: a copy's reading handed to the sink, and the next asked for. */
    void landed(Job j, boolean ok, float[] measures, String why) {
        if (j.gen != generation) return;
        busy = false;
        if (!running || held) return;
        if (!ok) {
            fails++;
            if (fails == FAILS) sink.unread(why == null ? "the copy failed" : why);
            next(fails >= FAILS ? FAILED_MS : EVERY_MS);
            return;
        }
        fails = 0;
        sink.whole(j.black, j.at);
        if (j.logoFrom != null) sink.logo(measures, j.at);
        slow = j.took >= SLOW_MS ? slow + 1 : 0;
        if (slow >= SLOW_COPIES) {
            // The screen would stall for each copy: this size of picture isn't copied again (the channel's cues only).
            slowPixels = j.pixels;
            hold("each copy held the screen's drawing for " + j.took + " ms");
            return;
        }
        next(j.black ? BLACK_MS : EVERY_MS);
    }

    /** No more copies until the watch starts again (the sink told why). */
    private void hold(String why) {
        held = true;
        main.removeCallbacks(step);
        sink.unread(why);
    }

    /** Tests: a copy as it lands (its size of picture, how long it took). */
    Job landedForTest(long pixels, long took) {
        Job j = new Job(generation, pixels, null, null, false, null, null, null, null);
        j.took = took;
        busy = true;
        return j;
    }

    private static synchronized Handler worker() {
        if (worker == null) {
            thread = new HandlerThread("break-watch", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        return worker;
    }
}
