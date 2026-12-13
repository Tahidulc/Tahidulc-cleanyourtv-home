package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * The stats beside the scoreboard's two drawn parts the TV's and the phone's BoardStats share (SideStats' "player" and
 * "map"): a player's picture in a round frame in his side's colour (his initials on it when there is none), and a small
 * pitch with every shot on it (the home side shooting right, a dot each, bigger the better the chance, solid on target,
 * a ring off it, gold for a goal). Every paint and path made once: nothing is made while drawing. And each page's own
 * size: its box hugging what it shows (at least LEAST board heights, at most MOST_SHARE of the screen, a long line in two).
 */
public final class StatArt {
    /** A goal's gold, as the shot map's. */
    public static final int GOLD = 0xFFF5C518;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final Paint.FontMetrics metrics = new Paint.FontMetrics();
    private final RectF r = new RectF();
    private final android.graphics.Rect src = new android.graphics.Rect();

    public StatArt() {
        line.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
    }

    /** The typeface for a picture's initials (the board's own lettering). */
    public void typeface(android.graphics.Typeface t) {
        text.setTypeface(t);
    }

    /**
     * A player's picture in a circle at (cx, cy), radius rad: its top part (his face) cut round, a ring in his side's
     * colour; with none, the circle in that colour with his initials in ink. alpha 0 to 1.
     */
    public void photo(Canvas cv, float cx, float cy, float rad, Bitmap b, String initials, int ring, int ink, float alpha) {
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        if (a <= 0 || rad <= 0) return;
        fill.setColor(ring | 0xFF000000);
        fill.setAlpha(a);
        cv.drawCircle(cx, cy, rad, fill);
        if (b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0) {
            float in = rad * 0.86f;
            int bw = b.getWidth(), bh = b.getHeight(), side = Math.min(bw, bh);
            // A square from its top middle: the face, as the alerts' pictures are framed.
            src.set((bw - side) / 2, 0, (bw - side) / 2 + side, side);
            r.set(cx - in, cy - in, cx + in, cy + in);
            clip.reset();
            clip.addCircle(cx, cy, in, Path.Direction.CW);
            int n = cv.save();
            cv.clipPath(clip);
            fill.setColor(0xFF1A2040);
            fill.setAlpha(a);
            cv.drawCircle(cx, cy, in, fill);
            image.setAlpha(a);
            cv.drawBitmap(b, src, r, image);
            cv.restoreToCount(n);
        } else if (initials != null && !initials.isEmpty()) {
            text.setColor(ink);
            text.setAlpha(a);
            text.setTextSize(rad * 0.9f);
            Paint.FontMetrics fm = metrics;
            text.getFontMetrics(fm);
            cv.drawText(initials, cx, cy - (fm.ascent + fm.descent) / 2f, text);
        }
        fill.setAlpha(255);
    }

    /** Pure: a name's initials ("Ayo Bennett": "AB"; one name: its first letter). */
    public static String initials(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return "";
        int sp = n.lastIndexOf(' ');
        return sp < 0 ? n.substring(0, 1).toUpperCase(java.util.Locale.UK)
                : (n.substring(0, 1) + n.substring(sp + 1, sp + 2)).toUpperCase(java.util.Locale.UK);
    }

    // ---- each page's own size (the boards' BoardStats) ------------------------------------------------------------------

    /** A page's box at least this many board heights wide (a short stat is never a sliver), and at most this share of the screen. */
    public static final float LEAST = 3.6f, MOST_SHARE = 0.4f;

    /**
     * Pure: the widest a page's box may be, room the room beside the board, screen the screen's width, unit the board's
     * height: MOST_SHARE of the screen (six board heights at the least, for a small screen), never more than room.
     */
    public static float most(float room, float screen, float unit) {
        return Math.max(1f, Math.min(room, Math.max(screen * MOST_SHARE, unit * 6f)));
    }

    /** Pure: a page's words' room: what it needs (need), at least least, at most room. */
    public static float hug(float need, float least, float room) {
        return Math.max(1f, Math.min(room, Math.max(need, least)));
    }

    /** Pure: the size between two pages' at t (0 the last, 1 this one), eased as the board's pages turn. */
    public static float between(float last, float now, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        k = 1f - (1f - k) * (1f - k) * (1f - k);
        return last + (now - last) * k;
    }

    /**
     * Where to break words in two lines so the longer of them is the shortest it can be (p at the size they are drawn): the
     * space's index; -1 with no space. Measured at layout, never while drawing.
     */
    public static int wrapAt(Paint p, String s) {
        if (s == null) return -1;
        int best = -1;
        float bestW = Float.MAX_VALUE;
        for (int i = s.indexOf(' '); i > 0; i = s.indexOf(' ', i + 1)) {
            float w = Math.max(p.measureText(s, 0, i), p.measureText(s, i + 1, s.length()));
            if (w < bestW) {
                bestW = w;
                best = i;
            }
        }
        return best;
    }

    /** The pitch's width over its height (105 by 68, as FotMob's). */
    public static final float PITCH_ASPECT = 105f / 68f;

    /**
     * A small pitch in (l, t, rr, b) with every shot on it (SideStats.mapValues: {x, y, side, what, xg} each): its lines in
     * ink faintly, each shot a dot in its side's colour, bigger the better the chance, solid on target, a ring off it, gold
     * for a goal. alpha 0 to 1.
     */
    public void pitch(Canvas cv, float l, float t, float rr, float b, float[] shots, int homeColour, int awayColour, int ink, float alpha) {
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        if (a <= 0 || rr <= l || b <= t) return;
        float w = rr - l, h = b - t, sw = Math.max(1f, h * 0.025f);
        fill.setColor(0xFF1F6F3A);
        fill.setAlpha(Math.round(a * 0.55f));
        r.set(l, t, rr, b);
        cv.drawRoundRect(r, h * 0.06f, h * 0.06f, fill);
        line.setColor(ink);
        line.setAlpha(Math.round(a * 0.45f));
        line.setStrokeWidth(sw);
        cv.drawRoundRect(r, h * 0.06f, h * 0.06f, line);
        cv.drawLine(l + w / 2f, t, l + w / 2f, b, line);
        cv.drawCircle(l + w / 2f, t + h / 2f, h * 0.13f, line);
        // the boxes
        float bw = w * 16.5f / 105f, bh = h * 40.3f / 68f;
        cv.drawRect(l, t + (h - bh) / 2f, l + bw, t + (h + bh) / 2f, line);
        cv.drawRect(rr - bw, t + (h - bh) / 2f, rr, t + (h + bh) / 2f, line);
        if (shots == null) return;
        float base = Math.max(1.2f, h * 0.035f);
        for (int i = 0; i + 4 < shots.length; i += 5) {
            float x = l + w * shots[i], y = t + h * shots[i + 1];
            boolean home = shots[i + 2] == 1f;
            int what = Math.round(shots[i + 3]);
            float rad = base + h * 0.09f * (float) Math.sqrt(Math.max(0f, Math.min(1f, shots[i + 4])));
            int colour = what == 2 ? GOLD : (home ? homeColour : awayColour) | 0xFF000000;
            if (what == 0) {
                line.setColor(colour);
                line.setAlpha(Math.round(a * 0.9f));
                line.setStrokeWidth(Math.max(1f, rad * 0.35f));
                cv.drawCircle(x, y, rad, line);
            } else {
                fill.setColor(colour);
                fill.setAlpha(a);
                cv.drawCircle(x, y, rad, fill);
            }
        }
        fill.setAlpha(255);
        line.setAlpha(255);
    }
}
