package com.gathin.tvhomephone.live;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.view.NestedScrollingChild3;
import androidx.core.view.NestedScrollingChildHelper;
import androidx.core.view.NestedScrollingParent3;
import androidx.core.view.NestedScrollingParentHelper;
import androidx.core.view.ViewCompat;

import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.glass.Motion;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * P2, pull to refresh with a tuning dial (the PhonePull mock-up), round Live TV's channel list and guide: pulled down past
 * their top, the list follows the finger (at half its pace) and a small dial comes up behind it, an arc ring with ticks
 * in Homefield's yellow and a needle. Let go past THRESHOLD_DP, the playlist is read again (Library.refresh, the app's
 * own, through Refresher) while the dial spins and the needle swings under "Tuning your playlist · N channels"; then the
 * list springs back with a slight overshoot. Let go before, it just springs back.
 * <p>
 * It is the guide's nested scrolling parent and passes everything on to its own parent first (Fold, which folds the
 * header away and brings it back), so the pull only takes what is left: a finger pulling down with the rows at their
 * top and the header all out. Flings never pull. Only the children's translation, the dial's rotation and alpha move.
 */
@SuppressLint("ViewConstructor")
final class TuningPull extends FrameLayout implements NestedScrollingParent3, NestedScrollingChild3 {
    /** What reads the playlist again: done(n) with its channels after (or below 0 when it didn't). */
    interface Refresher {
        void refresh(java.util.function.IntConsumer done);

        /** The channels in it now, for the line while it reads. */
        int count();
    }

    /** How far to pull to refresh, and where the list waits while it does (dp). */
    static final float THRESHOLD_DP = 96, HOLD_DP = 120, MOST_DP = 170;
    /** The finger's pull counts this much. */
    static final float DRAG = 0.5f;
    /** The mock-up's phases (4.5 s loop): in 10 to 30 %, spinning 30 to 70 % (a turn and a half), back by 88 %. */
    static final long BACK_MS = Motion.ms(1.6f), SPIN_MS = Motion.ms(2.4f), LEAST_SPIN_MS = 700, DIAL_OUT_MS = Motion.ms(0.6f);
    static final int YELLOW = 0xFFF4C23D;

    private final NestedScrollingParentHelper parent = new NestedScrollingParentHelper(this);
    private final NestedScrollingChildHelper child;
    private final int[] spare = new int[2], offset = new int[2], unused = new int[2];
    private final LinearLayoutHead head;
    private final Dial dial;
    private final View needle;
    private final TextView words;
    private final float threshold, hold, most;
    private ObjectAnimator spin, swing;
    private ValueAnimator back;
    private Refresher refresher;
    private float pulled;
    private boolean refreshing, touching;
    private long spunAt;

    TuningPull(Context c) {
        super(c);
        child = new NestedScrollingChildHelper(this);
        setNestedScrollingEnabled(true);
        threshold = Ui.dp(c, THRESHOLD_DP);
        hold = Ui.dp(c, HOLD_DP);
        most = Ui.dp(c, MOST_DP);
        head = new LinearLayoutHead(c);
        int size = Ui.dp(c, 56);
        FrameLayout box = new FrameLayout(c);
        dial = new Dial(c);
        box.addView(dial, new LayoutParams(size, size));
        needle = new View(c);
        needle.setBackground(Ui.round(c, 0xFFFFFFFF, 1.5f));
        int nh = Ui.dp(c, 22);
        LayoutParams np = new LayoutParams(Ui.dp(c, 3), nh, Gravity.CENTER_HORIZONTAL);
        np.topMargin = size / 2 - nh;
        box.addView(needle, np);
        needle.setPivotX(Ui.dp(c, 1.5f));
        needle.setPivotY(nh);
        needle.setRotation(-60f);
        head.addView(box, new android.widget.LinearLayout.LayoutParams(size, size));
        words = TvLook.guideText(c, "", 13, 0xBFEBEBF5, TvLook.NAME);
        words.setGravity(Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams wp = new android.widget.LinearLayout.LayoutParams(-2, -2);
        wp.topMargin = Ui.dp(c, 10);
        head.addView(words, wp);
        words.setAlpha(0f);
        head.setAlpha(0f);
        LayoutParams hp = new LayoutParams(-1, -2, Gravity.TOP);
        hp.topMargin = Ui.dp(c, 14);
        addView(head, hp);
    }

    void setRefresher(Refresher r) {
        refresher = r;
    }

    boolean refreshing() {
        return refreshing;
    }

    /** How far the list is pulled down now (px). */
    float pulled() {
        return pulled;
    }

    /** The dial and its line, behind the list. */
    View head() {
        return head;
    }

    // ---- pure -----------------------------------------------------------------------------------------------------

    /** Pure: how far the list goes for a finger's pull (px): DRAG of it, easing off towards most. */
    static float travel(float finger, float most) {
        if (finger <= 0) return 0;
        float t = finger * DRAG;
        return t < most * 0.6f ? t : Math.min(most, most * 0.6f + (t - most * 0.6f) * 0.4f);
    }

    /** Pure: let go here, it refreshes. */
    static boolean triggers(float pulled, float threshold) {
        return pulled >= threshold;
    }

    /** Pure: the line under the dial, "Tuning your playlist · 25,044 channels". */
    static String line(Context c, int channels) {
        return c.getString(R.string.hf_tuning_line, NumberFormat.getIntegerInstance(Locale.UK).format(Math.max(0, channels)));
    }

    // ---- the pull --------------------------------------------------------------------------------------------------

    private float finger;

    private void pullTo(float px) {
        pulled = Math.max(0f, px);
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v != head) v.setTranslationY(pulled);
        }
        if (refreshing) return;
        float k = Math.min(1f, pulled / threshold);
        head.setAlpha(k);
        dial.setScaleX(0.6f + 0.4f * k);
        dial.setScaleY(0.6f + 0.4f * k);
        dial.setRotation(-90f + 90f * k);
        needle.setRotation(-60f + 100f * k);
    }

    /** Let go: refresh past the threshold, else back. */
    private void release() {
        if (refreshing) return;
        if (triggers(pulled, threshold) && refresher != null) start();
        else springBack();
    }

    /** Reads the playlist again (as a pull past the threshold does). */
    void start() {
        if (refreshing || refresher == null) return;
        refreshing = true;
        boolean reduced = Motion.reduced(getContext());
        words.setText(line(getContext(), refresher.count()));
        head.setAlpha(1f);
        words.setAlpha(1f);
        dial.setScaleX(1f);
        dial.setScaleY(1f);
        animateTo(hold, reduced, null);
        spunAt = System.currentTimeMillis();
        if (!reduced) {
            spin = ObjectAnimator.ofFloat(dial, View.ROTATION, 0f, 360f);
            spin.setDuration(SPIN_MS * 2 / 3);
            spin.setRepeatCount(ValueAnimator.INFINITE);
            spin.setInterpolator(new LinearInterpolator());
            spin.start();
            swing = ObjectAnimator.ofFloat(needle, View.ROTATION, -60f, 40f, -20f);
            swing.setDuration(SPIN_MS);
            swing.setRepeatCount(ValueAnimator.INFINITE);
            swing.setRepeatMode(ValueAnimator.REVERSE);
            swing.start();
        }
        refresher.refresh(n -> {
            if (n >= 0) words.setText(line(getContext(), n));
            long wait = reduced ? 0 : Math.max(0, LEAST_SPIN_MS - (System.currentTimeMillis() - spunAt));
            postDelayed(this::finish, wait);
        });
    }

    /** The read is over: the dial away, the list springs back. */
    private void finish() {
        if (!refreshing) return;
        refreshing = false;
        if (spin != null) spin.cancel();
        if (swing != null) swing.cancel();
        spin = swing = null;
        springBack();
    }

    private void springBack() {
        boolean reduced = Motion.reduced(getContext());
        if (reduced) {
            head.setAlpha(0f);
            words.setAlpha(0f);
        } else {
            head.animate().alpha(0f).setDuration(DIAL_OUT_MS).setInterpolator(Motion.EASE_OUT)
                    .withEndAction(() -> words.setAlpha(0f)).start();
        }
        animateTo(0f, reduced, null);
    }

    private void animateTo(float px, boolean reduced, Runnable end) {
        if (back != null) back.cancel();
        back = null;
        if (reduced || pulled == px) {
            pullTo(px);
            if (end != null) end.run();
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(px == 0 ? BACK_MS : Motion.ms(0.9f));
        a.setInterpolator(px == 0 ? Motion.SPRING : Motion.GROW);
        float from = pulled;
        // The fraction, never the boxed value: nothing made per frame.
        a.addUpdateListener(x -> pullTo(from + (px - from) * x.getAnimatedFraction()));
        back = a;
        a.start();
    }

    // ---- nested scrolling: the parent's side ---------------------------------------------------------------------

    @Override public boolean onStartNestedScroll(@NonNull View c, @NonNull View target, int axes, int type) {
        return isEnabled() && (axes & ViewCompat.SCROLL_AXIS_VERTICAL) != 0;
    }

    @Override public void onNestedScrollAccepted(@NonNull View c, @NonNull View target, int axes, int type) {
        parent.onNestedScrollAccepted(c, target, axes, type);
        startNestedScroll(axes & ViewCompat.SCROLL_AXIS_VERTICAL, type);
        if (type == ViewCompat.TYPE_TOUCH) {
            touching = true;
            finger = pulled / DRAG;
            if (back != null && !refreshing) back.cancel();
        }
    }

    @Override public void onNestedPreScroll(@NonNull View target, int dx, int dy, @NonNull int[] consumed, int type) {
        // Pushed back up while pulled: the pull gives way first.
        if (dy > 0 && pulled > 0 && !refreshing && type == ViewCompat.TYPE_TOUCH) {
            float before = finger;
            finger = Math.max(0f, finger - dy);
            consumed[1] = Math.round(before - finger);
            pullTo(travel(finger, most));
        }
        int[] more = spare;
        more[0] = more[1] = 0;
        if (dispatchNestedPreScroll(dx - consumed[0], dy - consumed[1], more, null, type)) {
            consumed[0] += more[0];
            consumed[1] += more[1];
        }
    }

    @Override public void onNestedScroll(@NonNull View target, int dxC, int dyC, int dxU, int dyU, int type, @NonNull int[] consumed) {
        int before = consumed[1];
        dispatchNestedScroll(dxC, dyC, dxU, dyU, offset, type, consumed);
        int left = dyU - (consumed[1] - before);
        if (left < 0 && type == ViewCompat.TYPE_TOUCH && !refreshing && !target.canScrollVertically(-1)) {
            finger += -left;
            consumed[1] += left;
            pullTo(travel(finger, most));
        }
    }

    @Override public void onNestedScroll(@NonNull View target, int dxC, int dyC, int dxU, int dyU, int type) {
        unused[0] = unused[1] = 0;
        onNestedScroll(target, dxC, dyC, dxU, dyU, type, unused);
    }

    @Override public void onStopNestedScroll(@NonNull View target, int type) {
        parent.onStopNestedScroll(target, type);
        if (type == ViewCompat.TYPE_TOUCH && touching) {
            touching = false;
            if (pulled > 0) release();
        }
        stopNestedScroll(type);
    }

    @Override public boolean onNestedPreFling(@NonNull View target, float vx, float vy) {
        // Pulled: the list is held, no fling under it.
        if (pulled > 0) return true;
        return dispatchNestedPreFling(vx, vy);
    }

    @Override public boolean onNestedFling(@NonNull View target, float vx, float vy, boolean consumed) {
        return dispatchNestedFling(vx, vy, consumed);
    }

    @Override public int getNestedScrollAxes() {
        return parent.getNestedScrollAxes();
    }

    // The framework's own (a ScrollView's), always a touch.

    @Override public boolean onStartNestedScroll(@NonNull View c, @NonNull View target, int axes) {
        return onStartNestedScroll(c, target, axes, ViewCompat.TYPE_TOUCH);
    }

    @Override public void onNestedScrollAccepted(@NonNull View c, @NonNull View target, int axes) {
        onNestedScrollAccepted(c, target, axes, ViewCompat.TYPE_TOUCH);
    }

    @Override public void onNestedPreScroll(@NonNull View target, int dx, int dy, @NonNull int[] consumed) {
        onNestedPreScroll(target, dx, dy, consumed, ViewCompat.TYPE_TOUCH);
    }

    @Override public void onNestedScroll(@NonNull View target, int dxC, int dyC, int dxU, int dyU) {
        onNestedScroll(target, dxC, dyC, dxU, dyU, ViewCompat.TYPE_TOUCH);
    }

    @Override public void onStopNestedScroll(@NonNull View target) {
        onStopNestedScroll(target, ViewCompat.TYPE_TOUCH);
    }

    // ---- nested scrolling: the child's side (on to Fold) --------------------------------------------------------

    @Override public void setNestedScrollingEnabled(boolean enabled) {
        if (child != null) child.setNestedScrollingEnabled(enabled);
    }

    @Override public boolean isNestedScrollingEnabled() {
        return child != null && child.isNestedScrollingEnabled();
    }

    @Override public boolean startNestedScroll(int axes, int type) {
        return child.startNestedScroll(axes, type);
    }

    @Override public boolean startNestedScroll(int axes) {
        return child.startNestedScroll(axes);
    }

    @Override public void stopNestedScroll(int type) {
        child.stopNestedScroll(type);
    }

    @Override public void stopNestedScroll() {
        child.stopNestedScroll();
    }

    @Override public boolean hasNestedScrollingParent(int type) {
        return child.hasNestedScrollingParent(type);
    }

    @Override public boolean hasNestedScrollingParent() {
        return child.hasNestedScrollingParent();
    }

    @Override public void dispatchNestedScroll(int dxC, int dyC, int dxU, int dyU, int[] off, int type, @NonNull int[] consumed) {
        child.dispatchNestedScroll(dxC, dyC, dxU, dyU, off, type, consumed);
    }

    @Override public boolean dispatchNestedScroll(int dxC, int dyC, int dxU, int dyU, int[] off, int type) {
        return child.dispatchNestedScroll(dxC, dyC, dxU, dyU, off, type);
    }

    @Override public boolean dispatchNestedScroll(int dxC, int dyC, int dxU, int dyU, int[] off) {
        return child.dispatchNestedScroll(dxC, dyC, dxU, dyU, off);
    }

    @Override public boolean dispatchNestedPreScroll(int dx, int dy, int[] consumed, int[] off, int type) {
        return child.dispatchNestedPreScroll(dx, dy, consumed, off, type);
    }

    @Override public boolean dispatchNestedPreScroll(int dx, int dy, int[] consumed, int[] off) {
        return child.dispatchNestedPreScroll(dx, dy, consumed, off);
    }

    @Override public boolean dispatchNestedFling(float vx, float vy, boolean consumed) {
        return child.dispatchNestedFling(vx, vy, consumed);
    }

    @Override public boolean dispatchNestedPreFling(float vx, float vy) {
        return child.dispatchNestedPreFling(vx, vy);
    }

    @Override protected void onDetachedFromWindow() {
        if (spin != null) spin.cancel();
        if (swing != null) swing.cancel();
        if (back != null) back.cancel();
        super.onDetachedFromWindow();
    }

    /** The dial and its line, centred. */
    private static final class LinearLayoutHead extends android.widget.LinearLayout {
        LinearLayoutHead(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    /** The dial: a faint ring, a quarter arc in yellow and four ticks, drawn once (it turns as a whole). */
    static final class Dial extends View {
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
                tick = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();

        Dial(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(3.4f * d);
            ring.setColor(0x2EFFFFFF);
            arc.set(ring);
            arc.setColor(YELLOW);
            arc.setStrokeCap(Paint.Cap.ROUND);
            tick.setStrokeWidth(1.2f * d);
            tick.setColor(0x8CFFFFFF);
        }

        @Override protected void onDraw(@NonNull Canvas cv) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h), r = s * 0.44f, cx = w / 2f, cy = h / 2f;
            box.set(cx - r, cy - r, cx + r, cy + r);
            cv.drawCircle(cx, cy, r, ring);
            cv.drawArc(box, -90f, 90f, false, arc);
            float in = s * 0.36f, out = s * 0.28f;
            cv.drawLine(cx, cy - in, cx, cy - out, tick);
            cv.drawLine(cx + in, cy, cx + out, cy, tick);
            cv.drawLine(cx, cy + in, cx, cy + out, tick);
            cv.drawLine(cx - in, cy, cx - out, cy, tick);
        }
    }
}
