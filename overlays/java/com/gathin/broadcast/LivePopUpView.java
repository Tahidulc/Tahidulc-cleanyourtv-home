package com.gathin.broadcast;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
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
 *
 * <p>A card poster (PosterPops) comes in its look's own way (motion: the family, "the correct animation that suits each
 * poster"), drawn from the one bitmap in moving pieces (no layers, nothing made): the sofa's rises; the split panels'
 * strips drop in one after another; the glow's halves slide in and meet with a flash; the grunge profiles' slam
 * together with a short shake; the face-off's fades up from black as it settles; the six slices wipe in one by one.
 * Its bar comes up from under it last. Nothing moves while it is held; it goes back the way it came, quicker.
 */
public final class LivePopUpView extends View {
    /** The host's sound as it comes in (true) and as it goes (false). */
    public interface Sound {
        void play(boolean in);
    }

    /** Coming in (the spring settling), going: ms. */
    public static final long IN_MS = 420L, OUT_MS = 240L;
    /** How it comes in: the plates' spring, or a card poster's way (the look's: PosterPops.motion). */
    public static final int SPRING = 0, RISE = 1, STRIPS = 2, MEET = 3, SLAM = 4, FADE = 5, SLICES = 6;
    /** A card poster coming in and going: ms. */
    public static final long CARD_IN_MS = 680L, CARD_OUT_MS = 320L;
    /** Of its way in: the picture's pieces are in by PICTURE, the bar comes up from BAR_FROM on. */
    static final float PICTURE = 0.8f, BAR_FROM = 0.5f;
    /** The size it springs in from, and shrinks to as it goes. */
    public static final float IN_FROM = 0.86f, OUT_TO = 0.94f;

    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG), flash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect dst = new Rect();
    private final Handler h = new Handler(Looper.getMainLooper());
    private Bitmap plate;
    private String kind = "";
    private Runnable gone;
    private Sound sound;
    private ValueAnimator anim;
    private boolean out, going;
    private int motion = SPRING, band;
    /** A card poster's way in, 0 (nothing of it) to 1 (all there). */
    private float prog = 1f;
    private boolean pieces;
    private final Path slant = new Path();
    private final Rect src = new Rect();
    private final android.graphics.RectF to = new android.graphics.RectF();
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

    /** A card poster's way in (before show): its look's motion and its bar's height in its own pixels; SPRING for a plate. */
    public void motion(int motion, int band) {
        this.motion = motion;
        this.band = Math.max(0, band);
    }

    /** Pure: a piece's own time within the picture's: piece i of n, each starting a step after the one before, 0 to 1. */
    public static float piece(float t, int i, int n, float step) {
        float span = 1f / (1f + (n - 1) * step);
        return Math.max(0f, Math.min(1f, (t - i * step * span) / span));
    }

    /** Pure: easing out (fast then settling), 0 to 1. */
    public static float ease(float t) {
        float u = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - u * u * u;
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
        pieces = motion != SPRING && !still;
        prog = 1f;
        if (pieces) {
            // a card poster: its pieces drawn as they come (onDraw), the view itself still
            setScaleX(1f);
            setScaleY(1f);
            setAlpha(1f);
            prog = 0f;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(CARD_IN_MS);
            anim.setInterpolator(new android.view.animation.LinearInterpolator());
            anim.addUpdateListener(a -> {
                prog = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
            h.postDelayed(away, Math.max(CARD_IN_MS + 1_000L, hold));
            invalidate();
            return;
        }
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
        float s0 = getScaleX(), a0 = getAlpha(), p0 = prog;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(pieces ? CARD_OUT_MS : OUT_MS);
        if (pieces) anim.setInterpolator(new android.view.animation.LinearInterpolator());
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue(), e = t * t;
            if (pieces) {
                // back the way it came, the last of it fading
                prog = p0 * (1f - t);
                setAlpha(t < 0.6f ? 1f : 1f - (t - 0.6f) / 0.4f);
                invalidate();
                return;
            }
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
        prog = 1f;
        pieces = false;
        motion = SPRING;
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
        if (!pieces || prog >= 1f) {
            p.setAlpha(255);
            c.drawBitmap(b, null, dst, p);
            return;
        }
        pieces(c, b);
        p.setAlpha(255);
    }

    /** Tests and previews: the card as it is at this much of its way in (0 to 1), whatever the animation's clock says. */
    public void at(float progress) {
        if (anim != null) anim.cancel();
        anim = null;
        pieces = motion != SPRING;
        prog = Math.max(0f, Math.min(1f, progress));
        invalidate();
    }

    /**
     * A card poster part of the way in (prog): the picture's pieces in its look's way (each its own part of the picture,
     * moved or uncovered: never the bar's rows, never another piece's), then the bar up from under it.
     */
    private void pieces(Canvas c, Bitmap b) {
        int w = getWidth(), h = getHeight(), top = Math.max(1, h - band);
        int bw = b.getWidth(), bh = b.getHeight(), cut = Math.max(1, Math.round(bh * (top / (float) Math.max(1, h))));
        float t = Math.min(1f, prog / PICTURE);
        if (motion == RISE) {
            // the whole card up from a third of its height below, fading in
            float e = ease(prog);
            c.save();
            c.translate(0f, (1f - e) * h * 0.34f);
            p.setAlpha(Math.round(255 * Math.min(1f, prog * 2.2f)));
            c.drawBitmap(b, null, dst, p);
            c.restore();
            return;
        }
        float shake = 0f;
        c.save();
        c.clipRect(0f, 0f, w, top);
        switch (motion) {
            case STRIPS: {
                // four strips, left to right, each dropping into its place from above
                int n = 4;
                for (int i = 0; i < n; i++) {
                    float e = ease(piece(t, i, n, 0.55f));
                    if (e <= 0f) continue;
                    float dy = -(1f - e) * top;
                    src.set(bw * i / n, 0, bw * (i + 1) / n, cut);
                    to.set(w * i / (float) n, dy, w * (i + 1) / (float) n, top + dy);
                    p.setAlpha(Math.round(255 * Math.min(1f, e * 1.6f)));
                    c.drawBitmap(b, src, to, p);
                }
                break;
            }
            case MEET:
            case SLAM: {
                // the two halves in from their sides: the glow's easing to meet, the grunge's gathering speed and slamming
                float e = motion == SLAM ? t * t * t : ease(t);
                if (motion == SLAM && prog > PICTURE) {
                    float u = (prog - PICTURE) / (1f - PICTURE);
                    shake = (float) Math.sin(u * Math.PI * 4) * w * 0.012f * (1f - u);
                }
                p.setAlpha(Math.round(255 * Math.min(1f, t * 3f)));
                float away = (1f - e) * w / 2f;
                src.set(0, 0, bw / 2, cut);
                to.set(shake - away, 0f, shake - away + w / 2f, top);
                c.drawBitmap(b, src, to, p);
                src.set(bw / 2, 0, bw, cut);
                to.set(shake + away + w / 2f, 0f, shake + away + w, top);
                c.drawBitmap(b, src, to, p);
                // the flash where they meet: up as they close, gone by the end
                float f = prog < PICTURE ? Math.max(0f, (prog - PICTURE * 0.8f) / (PICTURE * 0.2f)) : (1f - prog) / (1f - PICTURE);
                if (f > 0f) {
                    flash.setColor(0xFFFFFFFF);
                    flash.setAlpha(Math.round((motion == SLAM ? 150 : 210) * f));
                    float half = w * (0.012f + 0.03f * f);
                    c.drawRect(w / 2f - half + shake, 0f, w / 2f + half + shake, top, flash);
                    flash.setAlpha(Math.round(46 * f));
                    c.drawRect(0f, 0f, w, top, flash);
                }
                break;
            }
            case SLICES: {
                // six slanted slices, one after another, uncovered downwards then upwards in turn
                int n = 6;
                float lean = top * 0.16f;
                src.set(0, 0, bw, cut);
                to.set(0f, 0f, w, top);
                for (int i = 0; i < n; i++) {
                    float e = ease(piece(t, i, n, 0.5f));
                    if (e <= 0f) continue;
                    float x0 = i == 0 ? -lean : w * i / (float) n, x1 = i == n - 1 ? w + lean : w * (i + 1) / (float) n;
                    slant.rewind();
                    slant.moveTo(x0 + lean / 2f, 0f);
                    slant.lineTo(x1 + lean / 2f, 0f);
                    slant.lineTo(x1 - lean / 2f, top);
                    slant.lineTo(x0 - lean / 2f, top);
                    slant.close();
                    c.save();
                    c.clipPath(slant);
                    if (i % 2 == 0) c.clipRect(0f, 0f, w, top * e);
                    else c.clipRect(0f, top * (1f - e), w, top);
                    p.setAlpha(Math.round(255 * Math.min(1f, e * 1.8f)));
                    c.drawBitmap(b, src, to, p);
                    c.restore();
                }
                break;
            }
            case FADE:
            default: {
                // up from black, settling from a little large
                float e = ease(t);
                flash.setColor(0xFF000000);
                flash.setAlpha(Math.round(255 * Math.min(1f, prog * 5f)));
                float r = PosterPops.radius(band);
                c.drawRoundRect(0f, 0f, w, top + r, r, r, flash);
                float k = 1.1f - 0.1f * e;
                c.scale(k, k, w / 2f, top / 2f);
                src.set(0, 0, bw, cut);
                to.set(0f, 0f, w, top);
                p.setAlpha(Math.round(255 * e));
                c.drawBitmap(b, src, to, p);
                break;
            }
        }
        c.restore();
        // the bar, last: up from under the card's foot
        float eb = ease((prog - BAR_FROM) / (1f - BAR_FROM));
        if (eb <= 0f || band <= 0) return;
        c.save();
        c.clipRect(0f, top, w, h);
        float down = (1f - eb) * band;
        src.set(0, cut, bw, bh);
        to.set(shake, top + down, shake + w, h + down);
        p.setAlpha(Math.round(255 * eb));
        c.drawBitmap(b, src, to, p);
        c.restore();
    }

    @Override protected void onDetachedFromWindow() {
        h.removeCallbacks(away);
        cancel();
        super.onDetachedFromWindow();
    }
}
