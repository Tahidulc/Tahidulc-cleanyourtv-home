package com.gathin.tvhomephone.sports;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewOutlineProvider;

import com.gathin.broadcast.FixtureStills;

/**
 * A football fixture as its card poster: before kick-off with VS, on with LIVE and the score, over with FULL TIME and the
 * final score (the same card the scoreboard shows). A still picture from the few SportsStills keeps, 16:9 at the view's
 * width. It takes no room until its picture is made, and none when the game has no poster: the page's own look stays.
 */
final class FixtureStillView extends View {
    /** Told when the picture comes or goes (the page hides what the poster already says). */
    interface Shown {
        void changed(boolean on);
    }

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF box = new RectF();
    private final float radius;
    private FixtureStills.Want want;
    /** The picture wanted, and the one drawn (the game's last while its next is made; "": none). */
    private String key = "", showing = "";
    private Shown shown;
    private boolean on, seen, asking;
    private final Runnable again = () -> {
        asking = false;
        look();
    };

    FixtureStillView(Context c, float radiusDp) {
        super(c);
        radius = radiusDp * c.getResources().getDisplayMetrics().density;
        setVisibility(GONE);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        setClipToOutline(true);
    }

    void listen(Shown s) {
        shown = s;
    }

    /** Whether the poster is drawn now. */
    boolean on() {
        return on;
    }

    /** Main thread: the game as it stands and the family's channel for it (or null). Null game, or no posters: gone. */
    void show(Game g, String channel) {
        want = SportsStills.want(getContext(), g, channel);
        key = want == null ? "" : want.key();
        setContentDescription(g == null ? null : g.homeName + " v " + g.awayName);
        look();
    }

    /** Main thread: what is kept looked at again (a picture was made, the view came onto the screen, a goal). */
    void look() {
        String now = "";
        if (want != null) {
            FixtureStills s = SportsStills.stills(getContext());
            // made only for a view on the screen; one asked for before it and not started gives way
            if (s.kept(key) == null && seen) s.want(want);
            if (s.kept(key) != null) {
                now = key;
                SportsStills.remember(want.base(), key);
            } else {
                // a goal's picture still being made: the one before it stays till then
                String before = SportsStills.last(want.base());
                if (before != null && s.kept(before) != null) now = before;
            }
        }
        showing = now;
        boolean will = !now.isEmpty();
        if (will != on) {
            on = will;
            setVisibility(will ? VISIBLE : GONE);
            if (shown != null) shown.changed(will);
        }
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        seen(getWindowVisibility() == VISIBLE);
    }

    @Override protected void onDetachedFromWindow() {
        seen(false);
        removeCallbacks(again);
        asking = false;
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        seen(visibility == VISIBLE && isAttachedToWindow());
    }

    private void seen(boolean now) {
        if (now == seen) return;
        seen = now;
        if (now) {
            SportsStills.attach(this);
            look();
        } else {
            SportsStills.detach(this);
        }
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, Math.round(w * 9f / 16f));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        box.set(0, 0, w, h);
        clip.rewind();
        clip.addRoundRect(box, radius, radius, Path.Direction.CW);
    }

    @Override protected void onDraw(Canvas c) {
        Bitmap b = showing.isEmpty() ? null : SportsStills.stills(getContext()).kept(showing);
        if (b == null) {
            // let go since (only a few are kept): asked for again after this frame, gone until it is made
            if (!showing.isEmpty() && !asking) {
                asking = true;
                post(again);
            }
            return;
        }
        // (on the screen the outline rounds the corners; a picture drawn off it, a preview's, is clipped here)
        boolean soft = !c.isHardwareAccelerated();
        if (soft) {
            c.save();
            c.clipPath(clip);
        }
        c.drawBitmap(b, null, box, paint);
        if (soft) c.restore();
    }
}
