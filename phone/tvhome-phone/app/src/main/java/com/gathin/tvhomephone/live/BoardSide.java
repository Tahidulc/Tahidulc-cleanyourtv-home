package com.gathin.tvhomephone.live;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * What slides out sideways from the scoreboard over the picture (ScoreBoard), in line with it and as high as it, as
 * broadcasters' captions come out of their score bug: the stats (BoardStats) and the alerts (BoardDrop). In the board's
 * own look (OverlayBug.StripLook): its ground, square at its near end, which tucks under the board, and round at its
 * far end; beside a pill board (Glass, Minimal), a pill of its own a little apart. Out to the board's right, or to its
 * left when the board is nearer the screen's right. Out from under the board far end first, and back in the same way.
 * It may stand in a box taller than its strip (head: room above it, for a goal's scorer standing up out of it).
 *
 * <p>Or, with the family's Notifications set to pop up on screen (PopUps), the same strip on its own away from the board
 * (detach, in the player's layout rather than beside the board): round at both ends, nothing tucked, unfolding from its
 * own edge as it slides out of the board (far end first, PopUps.UNFOLD_MS) from the side PopUps.unfoldsFromRight says,
 * with the swish at the pop-ups' level, and folding back to that edge with it again (a plain fade with Android's
 * animations removed, its alpha the view's own). Under its strip it may grow a panel (panel, grow: VAR's explanation),
 * the same ground reaching down round it. Nothing made while drawing.
 */
abstract class BoardSide extends View {
    static final long SLIDE_MS = 420L;

    protected OverlayBug.StripLook look = new OverlayBug.StripLook();
    /** The board's height in pixels: what the words and their room are sized from. */
    protected float unit;
    /** How far its near end tucks under the board, in pixels (beside a pill: none, it stands apart). */
    protected int tuck;
    /** Room above its strip in its own box, in pixels (its strip is the box's foot, as high as the board). */
    protected int head;
    /** Room under its strip for the sponsor's strap (Stride), in pixels: 0 for none. */
    protected int strap;
    /** The light passing across the strap as it comes out (0 to 1; outside that, none). */
    private float sweep = -1f;
    private ValueAnimator sweeping;

    /** The sponsor's strap under it, px high with its gap (0: none). */
    void strap(int px) {
        if (strap == px) return;
        strap = px;
        invalidate();
    }

    /** Pure: the room the sponsor's strap takes under a strip h high, its gap included. */
    static int strapRoom(int h) {
        return com.gathin.broadcast.Stride.strapHeight(h) + com.gathin.broadcast.Stride.gap(h);
    }
    /** Out to the board's left: its near end on its right. */
    protected boolean leftOf;
    /** On its own, no board up to come out of: round at both ends, nothing tucked. */
    protected boolean alone;
    /** A pop-up on screen (PopUps), not out of the board; sliding up as it comes (else down); a plain fade. */
    protected boolean detached;
    private boolean slidesUp = true, plainFade;
    /** A pop-up unfolding from its right edge (else its left), and folding back to it. */
    private boolean fromRight;
    /** Room under its strip for a panel growing down out of it, px (0: none), and how far it has grown (0 to 1). */
    protected int panel;
    protected float grow;
    /** The swishes it has played, and the last one's gain (tests). */
    int swishes;
    float swishGain;
    /** Whether its last move was coming in (else going). */
    private boolean comingNow = true;
    private final float[] popNow = new float[2];
    /** 0 in under the board, 1 all the way out. */
    protected float out;
    /** Where its words go, from start to end, in pixels (set as it is drawn). */
    protected float start, end;
    protected final float dp;
    private ValueAnimator sliding;
    private Runnable after;
    private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF box = new RectF();
    /** Its corners, each {x, y}: top left, top right, bottom right, bottom left. */
    private final float[] corners = new float[8];

    BoardSide(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        unit = 30 * dp;
        setVisibility(GONE);
    }

    /**
     * Set for a board unit pixels high in this look, its near end tucked so far under it, on the board's left or right,
     * with head pixels of room above its strip.
     */
    void place(OverlayBug.StripLook s, float unit, int tuck, boolean leftOf, int head) {
        look = s;
        this.unit = Math.max(12 * dp, unit);
        this.tuck = s.apart ? 0 : Math.max(0, tuck);
        this.leftOf = leftOf;
        this.head = Math.max(0, head);
        if (isOut()) invalidate();
    }

    boolean leftOf() {
        return leftOf;
    }

    /** On its own (no board up): round at both ends, nothing tucked under anything. */
    void alone(boolean on) {
        alone = on;
        if (on) tuck = 0;
    }

    /**
     * A pop-up on screen (on), after place(): round at both ends, nothing tucked, its stripe at its right end; sliding up
     * (else down) as it comes, or a plain fade. Off: out of the board again, as placed.
     */
    void detach(boolean on, boolean up, boolean plain) {
        detached = on;
        slidesUp = up;
        plainFade = plain;
        if (on) {
            tuck = 0;
            leftOf = false;
            alone = true;
        } else {
            if (getTranslationY() != 0f) setTranslationY(0f);
            if (getAlpha() != 1f) setAlpha(1f);
            fromRight = false;
            panel = 0;
            grow = 0f;
        }
    }

    /** A pop-up: unfolding from its right edge (else its left), and folding back to it (PopUps.unfoldsFromRight). */
    void unfoldFrom(boolean right) {
        fromRight = right;
    }

    /** Whether a pop-up unfolds from its right edge (tests). */
    boolean unfoldsFromRight() {
        return fromRight;
    }

    /** The room under its strip for a panel growing down out of it, px (0: none). */
    void panel(int px) {
        panel = Math.max(0, px);
        if (panel == 0) grow = 0f;
    }

    /** Its last move was coming in (out rising), else going. */
    protected boolean comingIn() {
        return comingNow;
    }

    /** A pop-up that comes in a plain fade, nothing moving (the lighter tiers). */
    protected boolean plainFade() {
        return plainFade;
    }

    /** The height a pop-up's slide in is a share of (PopUps.slide): its strip's. */
    protected int slideHeight() {
        return getHeight() - head - strap - panel;
    }

    /** Its slide as it comes in now, drawn by the view itself here (its translation): 0. */
    protected float popDy() {
        return 0f;
    }

    /** Whether it is a pop-up on screen now. */
    boolean detached() {
        return detached;
    }

    /** Pure: the room its ends keep (the pads, the tucked end, the far end's colour), for its words' width at strip height h. */
    static float ends(OverlayBug.StripLook s, float unit, float h, int tuck, boolean stripe) {
        float pad = s.apart ? h * 0.42f : unit * 0.3f;
        return 2 * pad + (s.apart ? 0 : tuck) + (stripe ? stripeW(unit) : 0);
    }

    static float stripeW(float unit) {
        return Math.max(3f, unit * 0.09f);
    }

    /** Pure: fast out, settling in (a cubic). */
    static float ease(float t) {
        float u = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - u * u * u;
    }

    /** Out from under the board (shown at once when it already is). */
    protected void slideOut() {
        // The sponsor's strap: a light across it once it is out.
        if (!isOut() && strap > 0) {
            if (sweeping != null) sweeping.cancel();
            ValueAnimator sv = ValueAnimator.ofFloat(0f, 1f);
            sv.setStartDelay(SLIDE_MS);
            sv.setDuration(900);
            sv.addUpdateListener(a -> {
                sweep = (float) a.getAnimatedValue();
                invalidate();
            });
            sweeping = sv;
            sv.start();
        }
        if (!isOut()) swish();
        goingIn = false;
        if (!isOut()) out = 0f;
        after = null;
        if (!detached && getAlpha() != 1f) setAlpha(1f);
        if (detached && out <= 0f) setAlpha(plainFade ? 0f : 1f);
        setVisibility(VISIBLE);
        to(1f, null);
    }

    /** On its way back in under the board. */
    private boolean goingIn;

    /**
     * The line-ups' tab swish, panned to where it is on the screen, for each of its moves: out from under the board, each
     * turn of its pages (the next stat, the alert's next page, the second eleven) and back in. Not with the switch off.
     * The pop-up sound chosen (PlayerIntro.popSound): its coming-in sound for these, its going-out one going back in.
     */
    protected void swish() {
        swish(true);
    }

    /**
     * Whether what it shows now is a detailed pop-up, one that stays up to be read (the stats, the line-ups), for the
     * pop-up sound chosen (Mixed: Rush for these, the swish for the quick ones); quick unless it says so.
     */
    protected boolean detailed() {
        return false;
    }

    /** The swish as it comes out (in: the pop-up sound's coming in) or goes back in under the board. */
    protected void swish(boolean in) {
        swishAs(detailed(), in);
    }

    /**
     * A turn of its pages (the next stat, an alert's next page, an explanation growing down): the quick pop-up's sound,
     * so a detailed one's long Rush in Mixed is heard once as it comes out, not again at every turn.
     */
    protected void pageSwish() {
        swishAs(false, true);
    }

    private void swishAs(boolean detailed, boolean in) {
        if (!PlayerIntro.swishOn(getContext())) return;
        int[] at = new int[2];
        getLocationOnScreen(at);
        int sw = getResources().getDisplayMetrics().widthPixels;
        float pan = sw > 0 ? Math.max(-0.6f, Math.min(0.6f, ((at[0] + getWidth() / 2f) / sw * 2f - 1f) * 0.6f)) : 0f;
        // A pop-up on screen: the same swish at the level of the pop-ups' own sounds under the programme.
        float gain = detached ? com.gathin.broadcast.PopUps.gain(com.gathin.broadcast.Sfx.level) : 0.7f;
        swishes++;
        swishGain = gain;
        com.gathin.broadcast.Sfx.play(getContext(), PlayerIntro.popSfx(getContext(), detailed, in), pan, gain);
    }

    /** Back in under the board; then() once it is away (at once if it is): waiting ones run in turn. */
    void fold(Runnable then) {
        if (!isOut()) {
            onFolding();
            if (then != null) then.run();
            return;
        }
        Runnable was = after;
        after = then == null ? was : was == null ? then : () -> {
            was.run();
            then.run();
        };
        onFolding();
        // A swish going back in too, once (not again for a fold asked for while it is already on its way): the going-out sound.
        if (!goingIn) swish(false);
        goingIn = true;
        to(0f, () -> {
            goingIn = false;
            setVisibility(GONE);
            onGone();
            Runnable a = after;
            after = null;
            if (a != null) a.run();
        });
    }

    /** Away at once (the board going, the small window). */
    void gone() {
        if (sliding != null) sliding.cancel();
        goingIn = false;
        after = null;
        out = 0f;
        if (getTranslationY() != 0f) setTranslationY(0f);
        if (getAlpha() != 1f) setAlpha(1f);
        onFolding();
        onGone();
        setVisibility(GONE);
    }

    /** Whether it is out (or on its way out or in). */
    boolean isOut() {
        return getVisibility() == VISIBLE;
    }

    /** Previews: this far out at once. */
    /** How long its last move in or out takes from end to end (tests). */
    long moveMs() {
        return sliding == null ? 0L : sliding.getDuration();
    }

    protected void outNow(float f) {
        if (sliding != null) sliding.cancel();
        out = Math.max(0f, Math.min(1f, f));
        if (getTranslationY() != 0f) setTranslationY(0f);
        if (getAlpha() != 1f) setAlpha(1f);
        setVisibility(VISIBLE);
        invalidate();
    }

    /** A pop-up with a timeline of its own (BroadcastPop): how long coming in (else going) takes, ms; 0: the slide as usual. */
    protected long timelineMs(boolean coming) {
        return 0L;
    }

    /** Folding back in, or gone: its own timers stopped. */
    protected void onFolding() {
    }

    /** Gone: what it showed let go. */
    protected void onGone() {
    }

    private void to(float target, Runnable then) {
        if (sliding != null) sliding.cancel();
        ValueAnimator va = ValueAnimator.ofFloat(out, target);
        boolean coming = target > out;
        comingNow = coming;
        // A pop-up fading (animations removed): in over IN_MS, out over OUT_MS (PopUps); unfolding from its edge, or out of
        // the board: SLIDE_MS (PopUps.UNFOLD_MS), eased as the board's.
        boolean fade = detached && plainFade;
        // A broadcast pop-up (BroadcastPop) runs its own timeline, evenly: in over its IN_MS, out over its OUT_MS.
        long own = fade ? 0L : timelineMs(coming);
        long ms = fade ? (coming ? com.gathin.broadcast.PopUps.IN_MS : com.gathin.broadcast.PopUps.OUT_MS) : own > 0 ? own : SLIDE_MS;
        va.setDuration(Math.max(1, Math.round(ms * Math.abs(target - out))));
        if (fade || own > 0) va.setInterpolator(null);
        va.addUpdateListener(a -> {
            out = (float) a.getAnimatedValue();
            if (fade) {
                // Its alpha and slide, the view's own: coming, sliding and fading in; going, fading where it is.
                if (coming) {
                    com.gathin.broadcast.PopUps.in(out, slideHeight(), slidesUp, plainFade, popNow);
                    setTranslationY(popNow[1]);
                    setAlpha(popNow[0]);
                } else {
                    if (getTranslationY() != 0f) setTranslationY(0f);
                    setAlpha(Math.max(0f, out));
                }
                return;
            }
            invalidate();
        });
        va.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator a) {
                if (!cancelled && then != null) then.run();
            }
        });
        sliding = va;
        va.start();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (sliding != null) sliding.cancel();
        onFolding();
    }

    /** Its far end's colour (0: none), and the lower half's when it is two clubs' (0: the same). */
    protected int stripe() {
        return 0;
    }

    protected int stripeLow() {
        return 0;
    }

    /** What it shows on its strip, between start and end, h high (the canvas at the strip's top). */
    private final Paint markPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final android.graphics.PorterDuffColorFilter markWhite = new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN);
    /** A pop-up's icon tinted (StripLook.markTint), made again only when its colour changes, never per frame. */
    private android.graphics.PorterDuffColorFilter markTinted;
    private int markTintOf;

    private android.graphics.PorterDuffColorFilter tint(int colour) {
        if (markTinted == null || markTintOf != colour) {
            markTintOf = colour;
            markTinted = new android.graphics.PorterDuffColorFilter(colour | 0xFF000000, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        return markTinted;
    }

    /** Where the logo mark was drawn last (in the strip's own coordinates; empty: none), for tests. */
    protected final RectF markBox = new RectF();

    /** Whether the logo mark may be drawn at all (a pop-out turns it off where it has no room beside its words). */
    protected boolean marksAllowed() {
        return true;
    }

    /** The room (px) kept at the far end for the logo mark so the words never run over it (0: none kept, the mark where it was). */
    protected float markRoom(float h) {
        return 0f;
    }

    /** The logo mark's width in a strip h high (as high as most of the strip, at its own shape, not wider than 1.8 h). */
    protected float markWidth(float h) {
        if (look.mark == null || look.mark.isRecycled() || look.mark.getHeight() <= 0) return 0f;
        return Math.min(h * 0.9f * look.mark.getWidth() / look.mark.getHeight(), h * 1.8f);
    }

    protected abstract void content(Canvas cv, int w, int h);

    /** The panel grown below px under its strip h high (clipped to its ground). */
    protected void under(Canvas cv, int w, int h, float below) {
    }

    /** What stands up out of its strip into the room above it (the canvas at the strip's top, nothing over the board). */
    protected void over(Canvas cv, int w, int h) {
    }

    /**
     * How wide its ground is drawn in a view full px wide, strip h high (the stats: each page's own width, eased between
     * pages); the ground keeps its near end where it is (under the board) and the rest of the view stays clear. Default: all.
     */
    protected float groundWidth(int full, int h) {
        return full;
    }

    /** The room between its ends and its words at strip height h (ends() keeps the same). */
    protected float pad(float h) {
        return look.apart ? h * 0.42f : unit * 0.3f;
    }

    @Override protected void onDraw(Canvas cv) {
        int full = getWidth(), h = getHeight() - head - strap - panel;
        if (full <= 0 || h <= 0 || out <= 0f) return;
        // Its ground as wide as what it shows now, its near end where it always is (on the right when out to the left).
        int w = Math.max(1, Math.min(full, Math.round(groundWidth(full, h))));
        int outer = cv.save();
        // (a pop-up's near end at the edge it unfolds from)
        if ((detached ? fromRight : leftOf) && w < full) cv.translate(full - w, 0);
        // A pop-up fading stands whole where it is (its alpha and slide the view's own); else it unfolds from its edge as the
        // strip comes out of the board, far end first.
        float seen = detached && plainFade ? w : w * ease(out), below = panel * grow;
        boolean fromEnd = detached ? fromRight : leftOf;
        cv.save();
        // Never over the board: its tucked end (and the room above it) stay out of sight.
        if (leftOf) cv.clipRect(0, 0, w - tuck, getHeight());
        else cv.clipRect(tuck, 0, w, getHeight());
        // Out from under the board, its far end first.
        cv.translate(fromEnd ? w - seen : seen - w, head);
        float rad = look.apart ? h / 2f : Math.min(8 * dp, Math.max(3 * dp, h * look.round));
        float near = look.apart || alone ? rad : 0f, left = leftOf ? rad : near, right = leftOf ? near : rad;
        corners[0] = corners[1] = corners[6] = corners[7] = left;
        corners[2] = corners[3] = corners[4] = corners[5] = right;
        box.set(0, 0, w, h + below);
        shape.reset();
        shape.addRoundRect(box, corners, Path.Direction.CW);
        ground.setColor(look.ground);
        cv.drawPath(shape, ground);
        cv.save();
        cv.clipPath(shape);
        float markRes = markRoom(h);
        markBox.setEmpty();
        if (look.mark != null && !look.mark.isRecycled() && look.mark.getHeight() > 0 && marksAllowed()) {
            // Tiles: the watched competition's logo, faint. Where the words keep clear of it (markRoom: a place of its own at
            // the far end) it sits there; else at the far end as it was.
            float mh, mw, mx;
            if (markRes > 0f) {
                mw = markRes - unit * 0.3f;
                mh = mw * look.mark.getHeight() / look.mark.getWidth();
                mx = leftOf ? unit * 0.15f : w - markRes + unit * 0.15f;
            } else {
                mh = h * 1.15f;
                mw = Math.min(mh * look.mark.getWidth() / look.mark.getHeight(), w * 0.3f);
                mh = mw * look.mark.getHeight() / look.mark.getWidth();
                mx = leftOf ? 0f + mw * 0.1f : w - mw * 1.1f;
            }
            box.set(mx, (h - mh) / 2f, mx + mw, (h + mh) / 2f);
            markBox.set(box);
            markPaint.setAlpha(Math.round(255 * look.markAlpha));
            markPaint.setColorFilter(!look.light ? markWhite : look.markTint != 0 ? tint(look.markTint) : null);
            cv.drawBitmap(look.mark, null, box, markPaint);
        }
        int top = look.flush ? 0 : stripe(), low = look.flush ? 0 : stripeLow();
        float sw = top != 0 ? stripeW(unit) : 0f;
        if (top != 0) {
            float x = leftOf ? 0 : w - sw;
            ground.setColor(top);
            cv.drawRect(x, 0, x + sw, low != 0 ? h / 2f : h, ground);
            if (low != 0) {
                ground.setColor(low);
                cv.drawRect(x, h / 2f, x + sw, h, ground);
            }
        }
        float pad = pad(h);
        start = leftOf ? sw + pad + markRes : tuck + pad;
        end = leftOf ? w - tuck - pad : w - sw - pad - markRes;
        content(cv, w, h);
        if (below > 0f) under(cv, w, h, below);
        cv.restore();
        over(cv, w, h);
        cv.restore();
        // Under it, the sponsor's strap (Stride), sliding out with it, its end at the far end.
        if (strap > 0) {
            int g = com.gathin.broadcast.Stride.gap(h);
            cv.save();
            cv.clipRect(leftOf ? 0 : tuck, 0, leftOf ? w - tuck : w, getHeight());
            cv.translate((fromEnd ? w - seen : seen - w), head + h + g);
            com.gathin.broadcast.Stride.draw(cv, leftOf ? 0 : tuck, 0, w - tuck, strap - g, look.ground, !leftOf, sweep);
            cv.restore();
        }
        cv.restoreToCount(outer);
    }
}
