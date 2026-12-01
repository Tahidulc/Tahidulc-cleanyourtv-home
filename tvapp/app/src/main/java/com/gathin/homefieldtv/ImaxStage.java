package com.gathin.homefieldtv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.prefs.Imax;

import java.util.Arrays;

/**
 * What IMAX needs on the screen besides the picture itself: the change from one picture to the next over about 300 ms
 * (Tween), the black bars over and under (or beside) the frame where the picture, grown past the frame, would otherwise
 * show (Bars), and the small "IMAX" tag shown briefly when it turns on (Tag).
 */
final class ImaxStage {
    private ImaxStage() {}

    /** A picture's place as eight numbers: the video's x, y, width, height, then the frame's. */
    interface Sink {
        void set(int[] r);
    }

    /** Pure: the numbers a fraction t of the way from a to b. */
    static int[] lerp(int[] a, int[] b, float t) {
        int[] o = new int[a.length];
        for (int i = 0; i < o.length; i++) o[i] = Math.round(a[i] + (b[i] - a[i]) * t);
        return o;
    }

    /** The picture's place moved to a new one, over Imax.ANIMATE_MS when asked (at once in a preview, or the first time). */
    static final class Tween {
        private final Sink sink;
        private int[] cur, to;
        private ValueAnimator anim;

        Tween(Sink sink) {
            this.sink = sink;
        }

        void go(int[] target, boolean animate) {
            if (cur == null || !animate || Exec.inline || Arrays.equals(cur, target)) {
                cancel();
                cur = target.clone();
                to = cur;
                sink.set(cur);
                return;
            }
            if (Arrays.equals(to, target)) return;
            cancel();
            int[] from = cur.clone();
            to = target.clone();
            int[] end = to;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(Imax.ANIMATE_MS);
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
            anim.addUpdateListener(a -> {
                cur = lerp(from, end, (float) a.getAnimatedValue());
                sink.set(cur);
            });
            anim.start();
        }

        /** The place now (what was drawn last), or null before the first. */
        int[] now() {
            return cur;
        }

        void cancel() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
        }
    }

    /** Black over the screen outside the frame. */
    static final class Bars extends View {
        private final Paint paint = new Paint();
        private int fx, fy, fw, fh;
        private boolean all = true;

        Bars(Context c) {
            super(c);
            paint.setColor(Color.BLACK);
            setWillNotDraw(false);
        }

        /** The frame (in this view's pixels); the whole view when it is the same size as it. */
        void frame(int x, int y, int w, int h) {
            all = x <= 0 && y <= 0 && w >= getWidth() && h >= getHeight();
            if (fx == x && fy == y && fw == w && fh == h) return;
            fx = x;
            fy = y;
            fw = w;
            fh = h;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (all) return;
            int w = getWidth(), h = getHeight();
            c.drawRect(0, 0, w, fy, paint);
            c.drawRect(0, fy + fh, w, h, paint);
            c.drawRect(0, fy, fx, fy + fh, paint);
            c.drawRect(fx + fw, fy, w, fy + fh, paint);
        }
    }

    /** "IMAX" at the top right for a moment. */
    static final class Tag extends TextView {
        private final Runnable fade = () -> animate().alpha(0f).setDuration(300).start();

        Tag(Context c) {
            super(c);
            setTypeface(Type.face(Type.SEMIBOLD));
            setTextColor(0xFFFFFFFF);
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.f(24));
            setLetterSpacing(0.12f);
            setGravity(Gravity.CENTER);
            setPadding(Ui.px(16), Ui.px(6), Ui.px(16), Ui.px(6));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xAA000000);
            g.setCornerRadius(Ui.f(8));
            g.setStroke(Math.max(1, Ui.px(2)), 0xFF2D9CDB);
            setBackground(g);
            setAlpha(0f);
            setVisibility(View.GONE);
        }

        static FrameLayout.LayoutParams where() {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroupWrap, ViewGroupWrap, Gravity.TOP | Gravity.END);
            lp.topMargin = Ui.px(48);
            lp.rightMargin = Ui.px(64);
            return lp;
        }

        private static final int ViewGroupWrap = FrameLayout.LayoutParams.WRAP_CONTENT;

        /** The tag shown for about two seconds. */
        void flash(String words) {
            removeCallbacks(fade);
            setText(words);
            setVisibility(View.VISIBLE);
            animate().cancel();
            animate().alpha(1f).setDuration(150).start();
            postDelayed(fade, 2_000L);
        }
    }
}
