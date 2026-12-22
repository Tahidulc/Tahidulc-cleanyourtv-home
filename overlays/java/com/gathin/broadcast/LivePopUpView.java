package com.gathin.broadcast;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * A live pop-up plate over the picture (LivePopUpPlates: the diagonal banner, the trophy goal alert), the same on the TV
 * and the phone: the bitmap drawn once off the main thread, shown as it is (nothing made while it moves, no layout while
 * it is up). It springs in (a quick scale from IN_FROM with a touch of overshoot, fading in), holds for its time, then
 * shrinks a little as it fades out (OK or Back sooner: dismiss()); on the lighter tiers a plain fade. Its sound plays as
 * it comes in and as it goes (the host's: the pop-up sound chosen, quick). One at a time (the host's busy).
 */
public final class LivePopUpView extends View {
    /** The host's sound as it comes in (true) and as it goes (false). */
    public interface Sound {
        void play(boolean in);
    }

    /** Coming in (the spring settling), going: ms. */
    public static final long IN_MS = 420L, OUT_MS = 240L;
    /** The size it springs in from, and shrinks to as it goes. */
    public static final float IN_FROM = 0.86f, OUT_TO = 0.94f;

    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dst = new Rect();
    private final Handler h = new Handler(Looper.getMainLooper());
    private Bitmap plate;
    private String kind = "";
    private Runnable gone;
    private Sound sound;
    private ValueAnimator anim;
    private boolean out, going;
    private final Runnable away = this::dismiss;

    public LivePopUpView(Context c) {
        super(c);
        setVisibility(GONE);
        setWillNotDraw(false);
        setFocusable(false);
    }

    /** One bitmap drawn with its alpha: no layer of its own needed to fade. */
    @Override public boolean hasOverlappingRendering() {
        return false;
    }

    /**
     * This plate up now for hold ms (then away by itself), springing from its pivot (fractions of its own size: the
     * corner nearest where it sits) unless still; sound as it comes and goes; gone() once it has gone.
     */
    public void show(String kind, Bitmap plate, long hold, boolean still, float pivotX, float pivotY, Sound sound, Runnable gone) {
        h.removeCallbacks(away);
        cancel();
        Bitmap was = this.plate;
        this.plate = plate;
        this.kind = kind == null ? "" : kind;
        this.gone = gone;
        this.sound = sound;
        out = true;
        going = false;
        if (was != null && was != plate && !was.isRecycled()) was.recycle();
        setContentDescription(this.kind);
        setVisibility(VISIBLE);
        setPivotX(Math.max(0, getLayoutParams() != null && getLayoutParams().width > 0 ? getLayoutParams().width : plate.getWidth()) * pivotX);
        setPivotY(Math.max(0, getLayoutParams() != null && getLayoutParams().height > 0 ? getLayoutParams().height : plate.getHeight()) * pivotY);
        if (sound != null) sound.play(true);
        float from = still ? 1f : IN_FROM;
        setScaleX(from);
        setScaleY(from);
        setAlpha(0f);
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(IN_MS);
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float s = still ? 1f : from + (1f - from) * LivePopUpPlates.spring(t);
            setScaleX(s);
            setScaleY(s);
            setAlpha(Math.min(1f, t * 2.4f));
        });
        anim.start();
        // away by itself hold ms after it began to come (a goal's nine seconds), never before it has settled
        h.postDelayed(away, Math.max(IN_MS + 1_000L, hold));
        invalidate();
    }

    /** Away now (OK, Back, its time over): its sound, shrinking a little as it fades, then gone. */
    public void dismiss() {
        h.removeCallbacks(away);
        if (!out || going) return;
        going = true;
        cancel();
        if (sound != null) sound.play(false);
        float s0 = getScaleX(), a0 = getAlpha();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(OUT_MS);
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue(), e = t * t;
            float s = s0 + (OUT_TO - s0) * e;
            setScaleX(s);
            setScaleY(s);
            setAlpha(a0 * (1f - e));
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator animation) {
                if (!cancelled) end();
            }
        });
        anim.start();
    }

    /** Away at once (the screen going, the board switched off): no sound, gone() told. */
    public void stop() {
        h.removeCallbacks(away);
        cancel();
        if (out || getVisibility() == VISIBLE) end();
    }

    private void cancel() {
        ValueAnimator a = anim;
        anim = null;
        if (a != null) a.cancel();
    }

    private void end() {
        out = false;
        going = false;
        setVisibility(GONE);
        setAlpha(1f);
        setScaleX(1f);
        setScaleY(1f);
        Bitmap b = plate;
        plate = null;
        if (b != null && !b.isRecycled()) b.recycle();
        Runnable r = gone;
        gone = null;
        sound = null;
        if (r != null) r.run();
    }

    /** Whether it is up (coming, held or going). */
    public boolean isOut() {
        return out;
    }

    /** Whether it has gone (or never came). */
    public boolean isOver() {
        return !out;
    }

    /** Whether it is on its way out. */
    public boolean isGoing() {
        return going;
    }

    /** The kind up ("" none): the moment's ("restart" a goal's, "kickoff", "second", "full"). */
    public String kind() {
        return out ? kind : "";
    }

    /** Tests and previews: the plate as it is drawn (null: none). */
    public Bitmap plate() {
        return plate;
    }

    @Override protected void onDraw(Canvas c) {
        Bitmap b = plate;
        if (b == null || b.isRecycled()) return;
        dst.set(0, 0, getWidth(), getHeight());
        c.drawBitmap(b, null, dst, p);
    }

    @Override protected void onDetachedFromWindow() {
        h.removeCallbacks(away);
        cancel();
        super.onDetachedFromWindow();
    }
}
