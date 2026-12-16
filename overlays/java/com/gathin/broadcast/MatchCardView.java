package com.gathin.broadcast;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/**
 * The match card over the picture (MatchCard), the whole screen its box and the card in its middle: played once from its
 * frames drawn ready (only moved, clipped and faded as it plays), the swish as it opens and as it fades (the host's
 * sound), then done. On the lighter tiers a plain fade in, held, and out, nothing moving. Homefield TV's board and the
 * phone's each keep one.
 */
public final class MatchCardView extends View {
    private MatchCard.Frames frames;
    private ValueAnimator run;
    private long at;
    private boolean plain;
    private Runnable done;

    public MatchCardView(Context c) {
        super(c);
        setVisibility(GONE);
        setWillNotDraw(false);
    }

    /** Whether a card is up (or on its way). */
    public boolean busy() {
        return frames != null;
    }

    /**
     * f played now: swish() as it opens and as it fades, then() once it has gone (its bitmaps let go). plain: the lighter
     * tiers' fade.
     */
    public void play(MatchCard.Frames f, boolean plain, Runnable swish, Runnable then) {
        play(f, plain, swish, swish, then);
    }

    /** f played now: swishIn() as it opens, swishOut() as it fades, then() once it has gone. */
    public void play(MatchCard.Frames f, boolean plain, Runnable swishIn, Runnable swishOut, Runnable then) {
        stop();
        frames = f;
        this.plain = plain;
        done = then;
        at = 0;
        setAlpha(1f);
        setVisibility(VISIBLE);
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(MatchCard.TOTAL_MS);
        va.setInterpolator(null);
        va.addUpdateListener(a -> {
            at = Math.round((float) a.getAnimatedValue() * MatchCard.TOTAL_MS);
            // the lighter tiers: the view's own alpha, in over 0.3 s, out over the last 0.3 s
            if (this.plain) setAlpha(Math.max(0f, Math.min(1f, at / 300f) * Math.min(1f, (MatchCard.TOTAL_MS - at) / 300f)));
            invalidate();
        });
        va.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator a) {
                if (!cancelled) finish();
            }
        });
        run = va;
        if (swishIn != null) postDelayed(swishIn, plain ? 0 : MatchCard.OPEN_MS);
        if (swishOut != null) postDelayed(swishOut, MatchCard.FADE_MS);
        swishRun = swishIn;
        swishOutRun = swishOut;
        va.start();
    }

    private Runnable swishRun, swishOutRun;

    /** Shown at once at ms into its run (previews). */
    public void showAt(MatchCard.Frames f, long ms) {
        stop();
        frames = f;
        at = ms;
        setVisibility(VISIBLE);
        invalidate();
    }

    /** Away at once, nothing more to come from it. */
    public void stop() {
        if (run != null) {
            run.cancel();
            run = null;
        }
        if (swishRun != null) {
            removeCallbacks(swishRun);
            swishRun = null;
        }
        if (swishOutRun != null) {
            removeCallbacks(swishOutRun);
            swishOutRun = null;
        }
        MatchCard.Frames f = frames;
        frames = null;
        done = null;
        if (f != null) f.recycle();
        setVisibility(GONE);
    }

    private void finish() {
        Runnable then = done;
        MatchCard.Frames f = frames;
        frames = null;
        done = null;
        run = null;
        swishRun = null;
        swishOutRun = null;
        setVisibility(GONE);
        setAlpha(1f);
        if (f != null) f.recycle();
        if (then != null) then.run();
    }

    @Override protected void onDraw(Canvas cv) {
        MatchCard.Frames f = frames;
        if (f == null) return;
        if (plain) {
            // a plain fade (the view's alpha): the card whole and still
            MatchCard.draw(cv, f, 1500L, getWidth(), getHeight());
            return;
        }
        MatchCard.draw(cv, f, at, getWidth(), getHeight());
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stop();
    }
}
