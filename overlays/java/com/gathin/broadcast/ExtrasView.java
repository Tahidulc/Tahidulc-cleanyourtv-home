package com.gathin.broadcast;

import android.content.Context;
import android.view.View;

/**
 * One of the board's extras over the picture (SpotlightBar, BanTab, AggBar): in with a short fade and slide (a plain
 * fade in Lite), out with a short fade; drawn again only when what it shows changes. Its host places it.
 */
public abstract class ExtrasView extends View {
    final ExtrasInk ink;
    boolean lite;
    private boolean going;

    ExtrasView(Context c) {
        super(c);
        ink = new ExtrasInk(c);
        setWillNotDraw(false);
        setVisibility(GONE);
    }

    /** Lite (the weak TVs): in and out as a plain fade. */
    public void lite(boolean on) {
        lite = on;
    }

    /** Whether it is up (not on its way out). */
    public boolean up() {
        return getVisibility() == VISIBLE && !going;
    }

    /** In (from dx, dy of a slide) or out; nothing when it is already so. */
    public void show(boolean on, float dx, float dy) {
        if (on) {
            if (up()) return;
            animate().cancel();
            going = false;
            setAlpha(0f);
            setTranslationX(lite ? 0f : dx);
            setTranslationY(lite ? 0f : dy);
            setVisibility(VISIBLE);
            animate().alpha(1f).translationX(0f).translationY(0f).setDuration(lite ? 200L : 320L).withEndAction(null).start();
        } else {
            if (getVisibility() != VISIBLE || going) return;
            animate().cancel();
            going = true;
            animate().alpha(0f).setDuration(220L).withEndAction(this::gone).start();
        }
    }

    /** Gone at once (the game let go, the board away). */
    public void gone() {
        animate().cancel();
        going = false;
        setVisibility(GONE);
        setAlpha(1f);
        setTranslationX(0f);
        setTranslationY(0f);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        animate().cancel();
    }
}
