package com.gathin.tvhomephone;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.widget.Checkable;

import androidx.recyclerview.widget.RecyclerView;

import com.gathin.broadcast.ButtonSound;

/**
 * Button sounds on the phone (Settings › Appearance, on as the app comes): the click as something is tapped and the back
 * sound as the phone goes back (its back swipe or button reaches every screen as a Back key: ButtonSound). A tap is a
 * finger down and up again on a button, a row, a card or a tab (a view that does something when tapped) without
 * sliding or holding; a scroll, a swipe or a long press is no tap. A tapped "Back" arrow sounds as Back does. Android's
 * own touch sound is kept off the views tapped while ours are on, so nothing sounds twice.
 */
public final class TapSounds implements ButtonSound.Touches {
    static final String PREFS = "button_sounds";

    /** The setting (ButtonSound.KEY), on as the app comes. */
    public static boolean on(Context c) {
        return prefs(c).getBoolean(ButtonSound.KEY, ButtonSound.DEFAULT_ON);
    }

    /** Kept, and heard (or not) from the next tap on. */
    public static void set(Context c, boolean on) {
        ButtonSound.on = on;
        prefs(c).edit().putBoolean(ButtonSound.KEY, on).apply();
    }

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Pure: a view's words that make it a way back ("Back", "Back to Settings"), so it sounds as Back does. */
    static boolean backWords(CharSequence words) {
        if (words == null) return false;
        String w = words.toString().trim();
        return w.equalsIgnoreCase("back") || w.regionMatches(true, 0, "back to ", 0, 8);
    }

    /** Pure: whether a finger's way down and up is a tap: one finger, not slid past slop, not held into a long press. */
    static boolean tap(float dx, float dy, float slop, long held, long longPress, boolean longClickable) {
        if (dx * dx + dy * dy > slop * slop) return false;
        return !(longClickable && held >= longPress);
    }

    private float downX, downY, slop = -1;
    private long downAt;
    private int longPress;
    /** The view a finger came down on (null: nothing tappable, or a slide or a second finger since). */
    private View target;
    private final int[] at = new int[2];

    @Override public void touch(Window w, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (slop < 0) {
                    ViewConfiguration vc = ViewConfiguration.get(w.getContext());
                    slop = vc.getScaledTouchSlop();
                    longPress = ViewConfiguration.getLongPressTimeout();
                }
                downX = e.getRawX();
                downY = e.getRawY();
                downAt = e.getEventTime();
                View decor = w.peekDecorView();
                target = null;
                if (decor == null) return;
                decor.getLocationOnScreen(at);
                View v = hit(decor, downX - at[0], downY - at[1]);
                if (v == null) return;
                // ours instead of Android's touch sound while ours are on; Android's as it was with ours off
                v.setSoundEffectsEnabled(!ButtonSound.on);
                if (ButtonSound.on && !scrolling(v)) target = v;
                return;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                target = null;
                return;
            case MotionEvent.ACTION_MOVE:
                if (target != null && !tap(e.getRawX() - downX, e.getRawY() - downY, slop, 0, 1, false)) target = null;
                return;
            case MotionEvent.ACTION_UP: {
                View v = target;
                target = null;
                if (v == null || !v.isAttachedToWindow()) return;
                if (!tap(e.getRawX() - downX, e.getRawY() - downY, slop, e.getEventTime() - downAt, longPress, v.isLongClickable())) return;
                ButtonSound.play(backWords(v.getContentDescription()) ? ButtonSound.BACK : ButtonSound.CLICK);
                return;
            }
            default:
        }
    }

    /** A view that does something when tapped: clickable, enabled, with something to do (a cover that only stops touches is not). */
    private static boolean tappable(View v) {
        return v.isEnabled() && v.isClickable() && (v.hasOnClickListeners() || v instanceof Checkable);
    }

    /**
     * The tappable view under (x, y) (v's own coordinates), as Android hands a touch down: the topmost child under it
     * first, then the ones under that, then v itself; null for none.
     */
    private static View hit(View v, float x, float y) {
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View ch = g.getChildAt(i);
                if (ch.getVisibility() != View.VISIBLE) continue;
                float cx = x + g.getScrollX() - ch.getX(), cy = y + g.getScrollY() - ch.getY();
                if (cx < 0 || cy < 0 || cx >= ch.getWidth() || cy >= ch.getHeight()) continue;
                View found = hit(ch, cx, cy);
                if (found != null) return found;
            }
        }
        return tappable(v) ? v : null;
    }

    /** A finger down on a list still moving only stops it: no tap. */
    private static boolean scrolling(View v) {
        for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) {
            if (p instanceof RecyclerView && ((RecyclerView) p).getScrollState() != RecyclerView.SCROLL_STATE_IDLE) return true;
        }
        return false;
    }
}
