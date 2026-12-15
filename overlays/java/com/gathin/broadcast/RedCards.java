package com.gathin.broadcast;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The red cards on the scoreboard, the same on Homefield TV and the phone, on every look: a small red card beside the
 * name (or crest) of each side that has had a player sent off, one card a red card (fanned a little like a hand, at most
 * three drawn and a small "×N" for more), on the side of the name nearest the score where the look has room for it.
 *
 * <p>How many: the game's summary events as ESPN lists them (a straight red, a second yellow), less any VAR has taken
 * back, read by read (count), each read held until the picture reaches it (AsSeen, Tally) as the red card's own pop-up
 * is: the card comes on the board as its pop-up does, never before. A new game starts again from none.
 *
 * <p>How it looks: an upright rounded card in card red with a thin dark edge round it and a white one inside it, so it
 * shows on any kit; sized from the name's capitals (about 0.7 of their height wide, a real card's 2:3), never squeezed
 * (the name gives way instead, as the boards' names already do); the newest one drops in and settles (IN_MS), no sound.
 */
public final class RedCards {
    private RedCards() { }

    /** Card red, and its edges. */
    public static final int RED = 0xFFE0242B, EDGE_DARK = 0x99000000, EDGE_LIGHT = 0xE6FFFFFF;
    /** The most cards drawn; more are "×N" after them. */
    public static final int MOST_DRAWN = 3;
    /** The newest card's drop and settle. */
    public static final long IN_MS = 250L;
    /** A card's width and height for the name's capital height. */
    public static final float WIDE = 0.7f, TALL = 1.05f;
    /** Each card after the first steps on this share of a card's width (they overlap a little, fanned; more with "×N"). */
    static final float STEP = 0.62f, STEP_MORE = 0.45f;
    /** The least of its room a name keeps beside its cards (past that the cards are drawn smaller). */
    static final float NAME_FLOOR = 0.4f;
    /** Between the name and the cards, as a share of a card's width. */
    static final float GAP = 0.5f;
    /** The fan's tilt per card from the middle one, in degrees. */
    static final float TILT = 7f;

    // ---- how many ------------------------------------------------------------------------------------------------------

    /** Pure: whether an event's words are a sending-off: a red card, a second yellow (not one taken back). */
    public static boolean isRed(String what) {
        String w = low(what);
        if (w.isEmpty() || takenBack(w)) return false;
        return w.contains("red card") || w.contains("second yellow") || w.contains("yellow-red") || w.contains("yellowred")
                || w.contains("yellow red") || w.equals("red");
    }

    /** Pure: whether an event takes a red card back (VAR overturned, rescinded, downgraded, cancelled). */
    public static boolean isTakenBack(String what, String text) {
        String w = low(what) + " " + low(text);
        return (w.contains("red card") || w.contains("sending off") || w.contains("sent off")) && takenBack(w);
    }

    private static boolean takenBack(String w) {
        return w.contains("cancel") || w.contains("overturn") || w.contains("rescind") || w.contains("revoke")
                || w.contains("withdrawn") || w.contains("downgrad") || w.contains("taken back") || w.contains("no red card");
    }

    private static String low(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).trim();
    }

    /**
     * Pure: each side's players sent off so far, {home, away}, from ESPN's summary events ({minute, what, player, side,
     * key, ...}): a straight red and a second yellow each count, a player once (a second yellow listed with its red card
     * too); one VAR takes back (overturned, rescinded) no longer does (the same player's, else that side's latest).
     */
    public static int[] count(List<String[]> events) {
        List<String[]> reds = new ArrayList<>();
        if (events != null) {
            for (String[] e : events) {
                if (e == null || e.length < 4) continue;
                if (isTakenBack(e[1], e[2])) {
                    String[] gone = null;
                    for (String[] r : reds) if (same(r[3], e[3]) && e[2] != null && !e[2].isEmpty() && e[2].equals(r[2])) gone = r;
                    if (gone == null) for (String[] r : reds) if (same(r[3], e[3]) || e[3] == null || e[3].isEmpty()) gone = r;
                    if (gone != null) reds.remove(gone);
                } else if (isRed(e[1]) && !sentOffAlready(reds, e)) {
                    reds.add(e);
                }
            }
        }
        int[] n = new int[2];
        for (String[] r : reds) {
            if ("home".equals(r[3])) n[0]++;
            else if ("away".equals(r[3])) n[1]++;
        }
        return n;
    }

    /** Whether a red is one more line for a player already sent off (a second yellow listed with its red card too). */
    private static boolean sentOffAlready(List<String[]> reds, String[] e) {
        if (e[2] == null || e[2].isEmpty()) return false;
        for (String[] r : reds) if (same(r[3], e[3]) && e[2].equals(r[2])) return true;
        return false;
    }

    private static boolean same(String a, String b) {
        return a != null && a.equals(b);
    }

    /** Pure: the latest red card's (or red taken back's) minute in the events, as AsSeen.at(); -1 for none. */
    public static int latest(List<String[]> events) {
        int most = -1;
        if (events != null) {
            for (String[] e : events) {
                if (e == null || e.length < 4) continue;
                if (isRed(e[1]) || isTakenBack(e[1], e[2])) most = Math.max(most, AsSeen.minuteAt(e[0]));
            }
        }
        return most;
    }

    /**
     * One game's red cards as the picture has shown them: each summary read's count kept with what it could give away
     * (AsSeen.Reads), the newest the picture has reached on the board; and on the phone, the red card alerts already shown
     * for it (their own wait for the stream). A new game starts from none.
     */
    public static final class Tally {
        private final AsSeen.Reads<int[]> reads = new AsSeen.Reads<>();
        private final Set<String> alerted = new HashSet<>();
        private String game = "";
        private final int[] seen = new int[2], shown = new int[2];
        private final long[] since = new long[2];

        /** A summary read of game (its events, stamped with when it came and what it could give away). */
        public void read(String game, AsSeen.Stamp stamp, List<String[]> events) {
            if (stamp == null) return;
            to(game);
            reads.add(stamp, count(events));
        }

        /** A red card's alert for game shown now (its key, as the game's reds list it). */
        public void alerted(String game, String key) {
            if (key == null) return;
            to(game);
            alerted.add(key);
        }

        /**
         * Each side's red cards on the board now, {home, away}, for game as the picture p shows it: the newest read it has
         * reached (the last such while none is), or the red card alerts shown for the game's reds ({key, player, minute,
         * side}) where more. Notes when a side's count went up (since).
         */
        public int[] now(String game, AsSeen.Picture p, long now, List<String[]> gameReds) {
            to(game);
            int[] picked = p == null ? null : reads.pick(p);
            if (picked != null) {
                seen[0] = picked[0];
                seen[1] = picked[1];
            }
            int[] fromAlerts = new int[2];
            if (gameReds != null && !alerted.isEmpty()) {
                for (String[] r : gameReds) {
                    if (r == null || r.length < 4 || !alerted.contains(r[0])) continue;
                    if ("home".equals(r[3])) fromAlerts[0]++;
                    else if ("away".equals(r[3])) fromAlerts[1]++;
                }
            }
            for (int i = 0; i < 2; i++) {
                int n = Math.max(seen[i], fromAlerts[i]);
                if (n > shown[i]) since[i] = now;
                shown[i] = n;
            }
            return shown.clone();
        }

        /** When side's (0 home, 1 away) latest card came on the board (0: none yet). */
        public long since(int side) {
            return side == 0 || side == 1 ? since[side] : 0L;
        }

        /** The game whose cards these are ("" none). */
        public String game() {
            return game;
        }

        private void to(String g) {
            String id = g == null ? "" : g;
            if (!id.equals(game)) {
                clear();
                game = id;
            }
        }

        /** Let go: none for any game. */
        public void clear() {
            reads.clear();
            alerted.clear();
            game = "";
            seen[0] = seen[1] = shown[0] = shown[1] = 0;
            since[0] = since[1] = 0L;
        }
    }

    // ---- where -------------------------------------------------------------------------------------------------------

    /** Pure: a card's width for capitals cap high. */
    public static float cardW(float cap) {
        return cap * WIDE;
    }

    /** Pure: a card's height for capitals cap high. */
    public static float cardH(float cap) {
        return cap * TALL;
    }

    /** Pure: the cards drawn for n red cards (at most MOST_DRAWN). */
    public static int drawn(int n) {
        return Math.max(0, Math.min(MOST_DRAWN, n));
    }

    /** Pure: "×N" after the cards for more than MOST_DRAWN; "" otherwise. */
    public static String more(int n) {
        return n > MOST_DRAWN ? "×" + n : "";
    }

    /** Pure: the "×N" words' size for capitals cap high. */
    public static float moreSize(float cap) {
        return cap * 0.85f;
    }

    /** Pure: the step from one card to the next for n red cards (closer with "×N" after them), as a share of a card's width. */
    static float step(int n) {
        return n > MOST_DRAWN ? STEP_MORE : STEP;
    }

    /** Pure: between the cards and "×N", as a share of a card's width. */
    static final float MORE_GAP = 0.2f;

    private static final Paint INK = new Paint(Paint.ANTI_ALIAS_FLAG), CARD = new Paint(Paint.ANTI_ALIAS_FLAG);

    static {
        INK.setTypeface(Typeface.DEFAULT_BOLD);
    }

    /** The "×N" words' width for capitals cap high (0 for none). */
    public static float moreW(int n, float cap) {
        String m = more(n);
        if (m.isEmpty()) return 0f;
        synchronized (INK) {
            INK.setTextSize(moreSize(cap));
            return INK.measureText(m);
        }
    }

    /** The width the cards take for n red cards, capitals cap high: the fan and any "×N" (0 for none). */
    public static float groupW(int n, float cap) {
        int c = drawn(n);
        if (c <= 0) return 0f;
        float w = cardW(cap);
        float g = w + (c - 1) * w * step(n);
        // the fan's tilt reaches out a little past the end cards
        if (c > 1) g += w * 0.12f;
        float m = moreW(n, cap);
        return m > 0 ? g + w * MORE_GAP + m : g;
    }

    /** The room a name gives its n red cards, capitals cap high: the gap and the cards (0 for none). */
    public static float reserve(int n, float cap) {
        return n <= 0 ? 0f : cardW(cap) * GAP + groupW(n, cap);
    }

    /**
     * Pure: a name and its n red cards (capitals cap high) laid out together, as a look lays the name alone: about x (align
     * 0 centred, -1 from x, 1 up to x) in maxW (0: any width), its natural width textW, the cards on the toward side (1
     * right, -1 left) after a small gap. The name keeps its place on the side away from the cards (from x, up to x) or the
     * pair is centred where the name was; the name gives way to fit (never under NAME_FLOOR of its room: past that the
     * cards shrink, the last resort). Returns {the name's left, its width, the cards' left, the cards' scale (1 their own size)}.
     */
    public static float[] place(float textW, float x, float maxW, int align, int toward, int n, float cap) {
        float gap = n <= 0 ? 0f : cardW(cap) * GAP, group = groupW(n, cap);
        return place(textW, x, maxW, align, toward, gap, group);
    }

    /** Pure: place() with the gap and the cards' width given. */
    public static float[] place(float textW, float x, float maxW, int align, int toward, float gap, float group) {
        float scale = 1f, reserve = gap + group;
        float room = maxW > 1f ? maxW - reserve : 0f;
        if (maxW > 1f && room < maxW * NAME_FLOOR) {
            room = maxW * NAME_FLOOR;
            scale = reserve > 0 ? (maxW - room) / reserve : 1f;
            reserve = maxW - room;
        }
        float tw = room > 0 ? Math.min(textW, room) : textW;
        float total = tw + reserve;
        float left = align < 0 ? x : align > 0 ? x - total : x - total / 2f;
        if (toward >= 0) return new float[]{left, tw, left + tw + gap * scale, scale};
        return new float[]{left + reserve, tw, left, scale};
    }

    // ---- drawing --------------------------------------------------------------------------------------------------------

    /** Tests: each group of cards drawn, its bounds (null: not noted). */
    public static List<RectF> noted;

    /** Pure: how far the newest card has come in, since it came at since (0 none: all there), at now. */
    public static float in(long since, long now) {
        if (since <= 0 || now < since) return 1f;
        return Math.min(1f, (now - since) / (float) IN_MS);
    }

    /** Whether the newest card is still coming in. */
    public static boolean coming(long since, long now) {
        return in(since, now) < 1f;
    }

    /**
     * n red cards drawn from left along, their middles on cy, for capitals cap high: up to MOST_DRAWN cards fanned a little,
     * the newest (the last) dropping in and settling as in goes 0 to 1, then "×N" in ink for more.
     */
    public static void draw(Canvas cv, float left, float cy, float cap, int n, float in, int ink) {
        int c = drawn(n);
        if (cv == null || c <= 0 || cap <= 0) return;
        float w = cardW(cap), h = cardH(cap), rad = w * 0.18f;
        float x0 = left + (c > 1 ? w * 0.06f : 0f);
        synchronized (CARD) {
            for (int i = 0; i < c; i++) {
                float cx = x0 + i * w * step(n) + w / 2f;
                float tilt = c > 1 ? (i - (c - 1) / 2f) * TILT : 0f;
                float dy = 0f, k = 1f;
                int alpha = 255;
                if (i == c - 1 && in < 1f) {
                    float e = settle(Math.max(0f, in));
                    dy = -(1f - e) * h * 0.9f;
                    k = 1f + 0.3f * (1f - Math.min(1f, e));
                    alpha = Math.round(255 * Math.min(1f, Math.max(0f, in) * 2.5f));
                }
                cv.save();
                cv.translate(cx, cy + dy);
                cv.rotate(tilt, 0, h / 2f);
                cv.scale(k, k);
                RectF r = new RectF(-w / 2f, -h / 2f, w / 2f, h / 2f);
                // a thin dark edge round it (it shows on a light kit), the red, a white edge inside it (on a red one)
                CARD.setShader(null);
                CARD.setStyle(Paint.Style.STROKE);
                CARD.setStrokeWidth(Math.max(1.2f, w * 0.16f));
                CARD.setColor(EDGE_DARK);
                CARD.setAlpha(Math.round((EDGE_DARK >>> 24) * alpha / 255f));
                cv.drawRoundRect(r, rad, rad, CARD);
                CARD.setStyle(Paint.Style.FILL);
                CARD.setColor(RED);
                CARD.setAlpha(alpha);
                cv.drawRoundRect(r, rad, rad, CARD);
                // a little light across its top, as a card catches it
                CARD.setColor(0x33FFFFFF);
                CARD.setAlpha(Math.round(0x33 * alpha / 255f));
                cv.drawRoundRect(new RectF(r.left, r.top, r.right, r.top + h * 0.42f), rad, rad, CARD);
                float e = Math.max(0.8f, w * 0.07f);
                CARD.setStyle(Paint.Style.STROKE);
                CARD.setStrokeWidth(e);
                CARD.setColor(EDGE_LIGHT);
                CARD.setAlpha(Math.round((EDGE_LIGHT >>> 24) * alpha / 255f));
                r.inset(e * 0.9f, e * 0.9f);
                cv.drawRoundRect(r, Math.max(0f, rad - e), Math.max(0f, rad - e), CARD);
                CARD.setStyle(Paint.Style.FILL);
                cv.restore();
            }
        }
        float end = left + w + (c - 1) * w * step(n) + (c > 1 ? w * 0.12f : 0f);
        String m = more(n);
        if (!m.isEmpty()) {
            synchronized (INK) {
                INK.setTextSize(moreSize(cap));
                INK.setColor(ink);
                INK.setTextAlign(Paint.Align.LEFT);
                Paint.FontMetrics fm = INK.getFontMetrics();
                cv.drawText(m, end + w * MORE_GAP, cy - (fm.ascent + fm.descent) / 2f, INK);
            }
        }
        if (noted != null) noted.add(new RectF(left, cy - h / 2f, left + groupW(n, cap), cy + h / 2f));
    }

    /** An ease out with a small overshoot: the card drops a touch past its place and settles. */
    static float settle(float t) {
        float s = 1.4f, u = t - 1f;
        return 1f + u * u * ((s + 1f) * u + s);
    }
}
