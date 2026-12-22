package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * A story card over the picture (Stories), the same on the TV and the phone: the card StoryArt drew, shown as it is
 * (nothing made while it is drawn, no layout while it is up), rising a little as it fades in, held for its time, then
 * fading out (OK or Back sooner, fold()); on the lighter tiers a plain fade. One at a time (StoryRun).
 */
public final class StoryView extends View {
    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dst = new Rect();
    private final Handler h = new Handler(Looper.getMainLooper());
    private Bitmap card;
    private String kind = "";
    private Runnable gone;
    private LivePopUpView.Sound sound;
    private boolean out;
    private final Runnable fold = this::fold;

    public StoryView(Context c) {
        super(c);
        setVisibility(GONE);
        setWillNotDraw(false);
        setFocusable(false);
    }

    /** This card out now for hold ms (then away by itself), rising from below unless still; gone() once it has gone. */
    public void show(String kind, Bitmap card, long hold, boolean still, Runnable gone) {
        show(kind, card, hold, still, null, gone);
    }

    /** As show, with its sound as it comes in and as it goes (the host's: the pop-up sound chosen; null: none). */
    public void show(String kind, Bitmap card, long hold, boolean still, LivePopUpView.Sound sound, Runnable gone) {
        h.removeCallbacks(fold);
        this.sound = sound;
        if (sound != null) sound.play(true);
        animate().cancel();
        Bitmap was = this.card;
        this.card = card;
        this.kind = kind == null ? "" : kind;
        this.gone = gone;
        out = true;
        if (was != null && was != card) was.recycle();
        setContentDescription(kind);
        setVisibility(VISIBLE);
        setAlpha(0f);
        setTranslationY(still ? 0f : getResources().getDisplayMetrics().density * 18f);
        animate().alpha(1f).translationY(0f).setDuration(Stories.IN_MS).withLayer().start();
        h.postDelayed(fold, Stories.IN_MS + Math.max(1_000L, hold));
        invalidate();
    }

    /** Away now (OK, Back, its time over): faded out, then gone. */
    public void fold() {
        h.removeCallbacks(fold);
        if (!out) return;
        out = false;
        LivePopUpView.Sound s = sound;
        sound = null;
        if (s != null) s.play(false);
        animate().cancel();
        animate().alpha(0f).setDuration(Stories.OUT_MS).withLayer().withEndAction(this::away).start();
    }

    /** Away at once (the channel changed, the board away): nothing told but gone(). */
    public void gone() {
        h.removeCallbacks(fold);
        animate().cancel();
        boolean was = out || getVisibility() == VISIBLE;
        out = false;
        sound = null;
        if (was) away();
    }

    private void away() {
        setVisibility(GONE);
        setAlpha(1f);
        setTranslationY(0f);
        Bitmap b = card;
        card = null;
        if (b != null) b.recycle();
        Runnable r = gone;
        gone = null;
        if (r != null) r.run();
    }

    /** Whether a card is out (or going). */
    public boolean isOut() {
        return out || getVisibility() == VISIBLE;
    }

    /** The kind of card out ("" none). */
    public String kind() {
        return isOut() ? kind : "";
    }

    /** Tests and previews: the card as it is drawn (null: none). */
    public Bitmap card() {
        return card;
    }

    @Override protected void onDraw(Canvas c) {
        Bitmap b = card;
        if (b == null || b.isRecycled()) return;
        dst.set(0, 0, getWidth(), getHeight());
        c.drawBitmap(b, null, dst, p);
    }

    @Override protected void onDetachedFromWindow() {
        h.removeCallbacks(fold);
        super.onDetachedFromWindow();
    }
}
