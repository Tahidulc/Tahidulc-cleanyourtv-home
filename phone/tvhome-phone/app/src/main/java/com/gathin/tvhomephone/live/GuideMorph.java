package com.gathin.tvhomephone.live;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gathin.tvhomephone.glass.Motion;

/**
 * P5, on a tablet: the programme grows into the player (the TabletMorph mock-up). The programme's cell, its colour and
 * its words, expands from where it was tapped to the player's place (the guide's picture, or the whole screen for
 * full screen) over GROW_MS, its corners going from the cell's to the player's, its words fading out early; then the
 * player's controls fade in. Back from full screen, it shrinks back into the cell. A shared element done by hand over
 * the fragment: only its bounds (laid out again with nothing to measure), its outline and alpha change, and nothing
 * is made per frame. With Remove animations on, there is none: the player is just there.
 */
@SuppressLint("ViewConstructor")
final class GuideMorph extends FrameLayout {
    static final long GROW_MS = 450, WORDS_MS = Motion.ms(0.4f), FADE_MS = Motion.ms(0.4f);
    /** The cell's corners (dp). */
    static final float CELL_RADIUS_DP = 14f;

    private final Rect from = new Rect(), to = new Rect();
    private final LinearLayout words;
    private final float cellRadius;
    private float fromRadius, toRadius, radius;
    private ValueAnimator run;

    GuideMorph(Context c, int colour, String when, String title) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(true);
        cellRadius = Ui.dp(c, CELL_RADIUS_DP);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{colour | 0xFF000000, mix(colour, 0.45f), 0xFF0E0806});
        setBackground(g);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        setClipToOutline(true);
        setElevation(Ui.dp(c, 8));
        words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), 0);
        TextView w = TvLook.guideText(c, when, 13, 0xA6EBEBF5, TvLook.WORDS);
        words.addView(w);
        TextView t = TvLook.guideText(c, title, 17, TvLook.L1, TvLook.TITLE);
        t.setSingleLine(true);
        t.setPadding(0, Ui.dp(c, 4), 0, 0);
        words.addView(t);
        addView(words, new LayoutParams(-2, -2));
    }

    /** Pure: a colour darkened towards black by k (0 as it is, 1 black), opaque. */
    static int mix(int colour, float k) {
        int r = Math.round(((colour >> 16) & 0xFF) * (1 - k)), g = Math.round(((colour >> 8) & 0xFF) * (1 - k)),
                b = Math.round((colour & 0xFF) * (1 - k));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Pure: a + (b - a) * f, rounded. */
    static int lerp(int a, int b, float f) {
        return Math.round(a + (b - a) * f);
    }

    /** The bounds and corners at f of the way from the cell to the player (f past 1 with the curve's settle). */
    void at(float f) {
        int l = lerp(from.left, to.left, f), t = lerp(from.top, to.top, f), r = lerp(from.right, to.right, f),
                b = lerp(from.bottom, to.bottom, f);
        float rad = fromRadius + (toRadius - fromRadius) * Math.max(0f, Math.min(1f, f));
        if (rad != radius) {
            radius = rad;
            invalidateOutline();
        }
        // Only its own bounds: its words keep their size (FrameLayout lays them out again where they are).
        // Kept in its params too (fields only), so a layout of the frame meanwhile leaves it where it is.
        if (getLayoutParams() instanceof LayoutParams) {
            LayoutParams lp = (LayoutParams) getLayoutParams();
            lp.width = Math.max(1, r - l);
            lp.height = Math.max(1, b - t);
            lp.leftMargin = l;
            lp.topMargin = t;
        }
        measure(MeasureSpec.makeMeasureSpec(Math.max(1, r - l), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(1, b - t), MeasureSpec.EXACTLY));
        layout(l, t, r, b);
    }

    float radiusNow() {
        return radius;
    }

    View words() {
        return words;
    }

    /**
     * Grows over parent from cell to player (both in parent's coordinates), the words fading out early, the corners to
     * playerRadius; end runs as it has filled the player's place.
     */
    void grow(FrameLayout parent, Rect cell, Rect player, float playerRadius, Runnable end) {
        from.set(cell);
        to.set(player);
        fromRadius = cellRadius;
        toRadius = playerRadius;
        radius = cellRadius;
        if (getParent() == null) {
            LayoutParams lp = new LayoutParams(cell.width(), cell.height(), android.view.Gravity.TOP | android.view.Gravity.START);
            lp.leftMargin = cell.left;
            lp.topMargin = cell.top;
            parent.addView(this, lp);
        }
        go(1f, end);
        words.animate().alpha(0f).setDuration(WORDS_MS).setInterpolator(Motion.EASE_OUT).start();
    }

    /** Back: from where it is now (the player's place) into the cell, the words coming back, then gone. */
    void shrink(Rect cell, Runnable end) {
        Rect now = new Rect(getLeft(), getTop(), getRight(), getBottom());
        from.set(now);
        to.set(cell);
        fromRadius = radius;
        toRadius = cellRadius;
        setAlpha(1f);
        go(1f, () -> animate().alpha(0f).setDuration(FADE_MS).withEndAction(() -> {
            gone();
            if (end != null) end.run();
        }).start());
        words.animate().alpha(1f).setStartDelay(GROW_MS / 2).setDuration(WORDS_MS).start();
    }

    /** Fades off the player it has grown into (the guide's picture shows, its controls coming in). */
    void fadeAway() {
        animate().alpha(0f).setDuration(FADE_MS).setInterpolator(Motion.EASE_OUT).withEndAction(this::gone).start();
    }

    void gone() {
        if (run != null) run.cancel();
        animate().cancel();
        if (getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) getParent()).removeView(this);
    }

    private void go(float target, Runnable end) {
        if (run != null) run.cancel();
        at(0f);
        ValueAnimator a = ValueAnimator.ofFloat(0f, target);
        a.setDuration(GROW_MS);
        a.setInterpolator(Motion.GROW);
        a.addUpdateListener(x -> at(x.getAnimatedFraction()));
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator x) {
                at(1f);
                if (!cancelled && end != null) end.run();
            }
        });
        run = a;
        a.start();
    }

}
