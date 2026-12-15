package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;

/**
 * The fixture poster (FixturePoster) playing over the picture, the same on Homefield TV and the phone: a full-screen
 * see-through view that draws the made poster each frame for FixturePoster.DURATION_MS, the family's swish as it comes
 * in and as it goes (Sfx.SWISH, through the host: its swish switch), then hands back (done, once). The channel's own
 * sound is left alone the whole time: nothing here lowers, ducks or pauses it; the swishes play on top. It neither makes
 * nor lets go of the poster's bitmaps: the host recycles them once it is gone.
 */
public final class FixturePosterView extends View {
    /** The swishes, as the host plays them (in: true; out: false). */
    public interface Sounds {
        void swish(boolean in);
    }

    private FixturePoster poster;
    private Sounds sounds;
    private Runnable done;
    private long start = -1;
    private boolean swishedIn, swishedOut, over;

    public FixturePosterView(Context c) {
        super(c);
        setWillNotDraw(false);
        setFocusable(false);
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Plays p from now; done (main thread, once) straight after its last frame, or when stopped. */
    public void play(FixturePoster p, Sounds s, Runnable then) {
        poster = p;
        sounds = s;
        done = then;
        start = SystemClock.uptimeMillis();
        swishedIn = swishedOut = over = false;
        postInvalidateOnAnimation();
    }

    /** Whether it is playing. */
    public boolean playing() {
        return poster != null && !over;
    }

    /** Stopped now (the screen covered, the board gone): no more frames, done not called. */
    public void stop() {
        over = true;
        poster = null;
        done = null;
    }

    /** How far in it is (ms), -1 before it plays. */
    public long at() {
        return start < 0 ? -1 : SystemClock.uptimeMillis() - start;
    }

    @Override protected void onDraw(Canvas cv) {
        FixturePoster p = poster;
        if (p == null || over || p.recycled()) return;
        long t = SystemClock.uptimeMillis() - start;
        if (!swishedIn && t >= FixturePoster.SWISH_IN_MS) {
            swishedIn = true;
            if (sounds != null) sounds.swish(true);
        }
        if (!swishedOut && t >= FixturePoster.SWISH_OUT_MS) {
            swishedOut = true;
            if (sounds != null) sounds.swish(false);
        }
        if (t >= FixturePoster.DURATION_MS) {
            finish();
            return;
        }
        p.draw(cv, t);
        postInvalidateOnAnimation();
    }

    private void finish() {
        if (over) return;
        over = true;
        Runnable then = done;
        done = null;
        poster = null;
        // after this frame, so the host may take the view away
        if (then != null) post(then);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // taken away mid-way (the host's own stop first): no more frames
        stop();
    }
}
