package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.homefieldtv.engine.Exec;

import java.util.ArrayList;
import java.util.List;

/**
 * The small tag at the top right over the picture, in the 07 look, for SHOW_MS as a film or channel starts and when its
 * source or sound track changes: what really plays ("4K UHD · Dolby Vision · Dolby Atmos 7.1", TrackFormats), on dark
 * frosted glass, a pill 52 high, its values as marks (FormatMarks: HDR10's, Dolby Vision's and Dolby Atmos's logos, the
 * rest in thin outlined boxes) with quiet dots between them. It fades in and out (alpha on its
 * own small layer, FADE_IN_MS and FADE_OUT_MS); on the Lite tier it comes and goes with no fade.
 *
 * <p>Its own view the size of the pill (and its shadow), so a fade's layer is that small: laid out once for its words
 * (again only when they change), drawn from kept widths, nothing made a frame. place(): its top (design px), lower under
 * the film overlay's clock while that is up.
 */
final class FormatTag extends View {
    static final long SHOW_MS = 5_000L, FADE_IN_MS = 220L, FADE_OUT_MS = 260L;
    /** Its right edge's margin, its top on the plain picture and under the overlay's clock, its height (design px). */
    static final float RIGHT = 70f, TOP = 48f, UNDER_CLOCK = 128f, H = 52f, PAD = 24f, DOT_GAP = 14f;
    /** Room round the pill for its shadow (design px). */
    static final float SHADOW = 40f;

    private final TextPaint dotP = Type.paint(22f, Type.SEMIBOLD, Look07.L3);
    private final Frost glass = new Frost(Look07.MAT_DARK);
    /** Its words as marks (FormatMarks: the formats' logos where there are some), 28 high in the 52 high pill. */
    private final FormatMarks.Style marks = new FormatMarks.Style(28f, Look07.L1, 0x99FFFFFF);
    private final RectF r = new RectF();
    private final List<String> words = new ArrayList<>(3);
    private float[] xs = new float[0];
    private float pillW;
    private boolean on;
    private final Runnable hide = () -> hide(true);

    FormatTag(Context c) {
        super(c);
        setVisibility(GONE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Shadows.prepare(Look07.SH_PILL, H / 2f);
    }

    /** Its place in a FrameLayout over the whole screen: the top right, its pill's top at TOP. */
    static FrameLayout.LayoutParams params() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.topMargin = Math.round(Ui.f(TOP - SHADOW));
        lp.rightMargin = Math.round(Ui.f(RIGHT - SHADOW));
        return lp;
    }

    /** Shown with these words for SHOW_MS (again from now when it was already up). */
    void show(List<String> w) {
        if (w == null || w.isEmpty()) {
            hide(true);
            return;
        }
        set(w);
        removeCallbacks(hide);
        postDelayed(hide, SHOW_MS);
        if (on) return;
        on = true;
        animate().cancel();
        if (Motion.lite() || Exec.inline) {
            setAlpha(1f);
            setVisibility(VISIBLE);
            return;
        }
        if (getVisibility() != VISIBLE) {
            setAlpha(0f);
            setVisibility(VISIBLE);
        }
        animate().alpha(1f).setStartDelay(0).setDuration(FADE_IN_MS).setInterpolator(Fade.EASE).withLayer().start();
    }

    /** New words while it shows (the sound's way out found, the picture's size): laid out again, its time unchanged. */
    void update(List<String> w) {
        if (!on || w == null || w.isEmpty() || w.equals(words)) return;
        set(w);
    }

    /** Gone: faded out (fade) or at once (and always at once on the Lite tier). */
    void hide(boolean fade) {
        removeCallbacks(hide);
        if (!on && getVisibility() != VISIBLE) return;
        on = false;
        animate().cancel();
        if (!fade || Motion.lite() || Exec.inline || getVisibility() != VISIBLE) {
            setVisibility(GONE);
            setAlpha(1f);
            return;
        }
        animate().alpha(0f).setStartDelay(0).setDuration(FADE_OUT_MS).setInterpolator(Fade.EASE).withLayer().withEndAction(() -> {
            if (on) return;
            setVisibility(GONE);
            setAlpha(1f);
        }).start();
    }

    /** Whether it shows (or is fading in): false once it starts going. */
    boolean showing() {
        return on;
    }

    /** The words it shows, for the tests. */
    List<String> words() {
        return words;
    }

    /** Its pill's top (design px): TOP on the plain picture, UNDER_CLOCK under the film overlay's clock. */
    void place(float top) {
        float ty = Ui.f(top - TOP);
        if (getTranslationY() != ty) setTranslationY(ty);
    }

    private void set(List<String> w) {
        if (w.equals(words) && xs.length == w.size()) return;
        words.clear();
        words.addAll(w);
        xs = new float[w.size()];
        float x = Ui.f(PAD), dot = dotP.measureText("·");
        for (int i = 0; i < w.size(); i++) {
            if (i > 0) x += Ui.f(DOT_GAP) * 2 + dot;
            xs[i] = x;
            x += FormatMarks.width(getContext(), w.get(i), marks);
        }
        pillW = x + Ui.f(PAD);
        requestLayout();
        invalidate();
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int pad = Math.round(Ui.f(SHADOW));
        setMeasuredDimension(Math.round(pillW) + pad * 2, Math.round(Ui.f(H)) + pad * 2);
    }

    @Override protected void onDraw(Canvas c) {
        if (words.isEmpty()) return;
        float pad = Ui.f(SHADOW), h = Ui.f(H);
        r.set(pad, pad, pad + pillW, pad + h);
        Shadows.draw(c, r, h / 2f, Look07.SH_PILL, 1f);
        glass.draw(c, r, h / 2f, 1f);
        float base = Type.centred(dotP, r.centerY()), dotW = dotP.measureText("·");
        for (int i = 0; i < words.size(); i++) {
            if (i > 0) OkKey.text(c, "·", r.left + xs[i] - Ui.f(DOT_GAP) - dotW, base, dotP);
            FormatMarks.draw(c, getContext(), r.left + xs[i], r.centerY(), words.get(i), marks);
        }
    }
}
