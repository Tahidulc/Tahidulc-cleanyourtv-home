package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Canvas;
import android.text.TextPaint;
import android.view.View;

/**
 * The date and the clock at the top right of the live picture while its information panel is up (the card that pops up
 * on a channel change, and the OK panel with Recently Watched), as the guide shows them (TabBar): "Tue 2 Dec  14:50" in
 * the guide's clock font and size, right-aligned at its place, with a soft shadow so it reads on any picture (the family:
 * "make sure the time and date show in the top right-hand corner"). With Settings → Appearance → Clock off, the date alone.
 *
 * <p>Nothing else is at the top right then: the format tag goes as soon as anything covers the picture, and the
 * scoreboard and logo extras are put away while a panel is up (BoardGate.plain). Its words are made once a minute and
 * only its own rect is drawn again (invalidate(rect)); hidden, nothing is posted.
 */
final class CornerClock extends View {
    private final TextPaint p = Type.clock(Type.CLOCK, Type.SEMIBOLD, Look07.L1);
    private String words = "";
    private long minute = -1;
    private final Runnable tick = this::tick;

    CornerClock(Context c) {
        super(c);
        p.setShadowLayer(Ui.f(6f), 0f, Ui.f(1.5f), 0x99000000);
        setVisibility(GONE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Pure: the date and the clock as one string ("Tue 2 Dec" and the clock, an en space between; the date alone with no clock). */
    static String words(String date, String clock) {
        return clock == null || clock.isEmpty() ? date : date + " " + clock;
    }

    /** Shown with the panel, or not. */
    void show(boolean on) {
        removeCallbacks(tick);
        if (on) {
            refresh();
            setVisibility(VISIBLE);
            schedule();
        } else {
            setVisibility(GONE);
        }
    }

    boolean shown() {
        return getVisibility() == VISIBLE;
    }

    /** The words drawn now (tests). */
    String said() {
        return words;
    }

    private void refresh() {
        long now = System.currentTimeMillis();
        long m = now / 60_000L;
        if (m == minute && !words.isEmpty()) return;
        minute = m;
        words = words(Ui.shortDate(now, true), Ui.cornerClock(now));
    }

    private void schedule() {
        long now = System.currentTimeMillis();
        postDelayed(tick, 60_000L - now % 60_000L + 50L);
    }

    private void tick() {
        if (getVisibility() != VISIBLE) return;
        refresh();
        // Only its own words' rect drawn again.
        float right = Ui.f(1920f - Look07.CLOCK_RIGHT), w = p.measureText(words) + Ui.f(24f);
        invalidate(Math.max(0, Math.round(right - w)), 0, getWidth(), Math.round(Ui.f(Look07.CLOCK_TOP + 56f)));
        schedule();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(tick);
    }

    @Override protected void onDraw(Canvas c) {
        if (words.isEmpty()) return;
        float right = Ui.f(1920f - Look07.CLOCK_RIGHT);
        OkKey.text(c, words, right - p.measureText(words), Ui.f(Look07.CLOCK_TOP + 31f), p);
    }
}
