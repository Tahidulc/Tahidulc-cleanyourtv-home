package com.gathin.tvhomephone.live;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import com.gathin.broadcast.SideStats;
import com.gathin.broadcast.StatArt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The game's stats sliding out sideways from the scoreboard over the picture (ScoreBoard), in line with it and as high
 * as it (BoardSide), as broadcasters' stat bars come out of their score bug: one stat at a time, for a few seconds each,
 * the next turning up into its place, then back in under the board; the same as Homefield TV's. Each is its name and its
 * figures (SideStats' kinds): each side's figure with a bar between them split in the clubs' colours ("bar"); two
 * figures with a line between ("text"); each side's last five as coloured squares ("form"); one line ("one"); FotMob's
 * momentum drawn in as a wave from the left, home above and away below in their colours, then who is on top ("wave",
 * BoardFx.wave); a player's picture, his name and rating in his side's colour ("player"); a small pitch with every shot
 * ("map"; both StatArt). Beside a taller board (Stacked, Card) the name sits over the figures.
 *
 * <p>Each page's box hugs its own stat (its name, figures, bar, wave, picture or pitch and its pads), at least
 * StatArt.LEAST board heights wide and at most StatArt.most (a long line goes in two rather than wider), its words kept to
 * the board's side; the view is as wide as its widest page and the ground eases from one page's width to the next as
 * they turn, its near end staying under the board. Laid out (layout) once as its stats come out and when its size
 * changes, so nothing overlaps at any size (a short room takes the bar or the wave in first, then draws it all smaller)
 * and nothing is made while it is drawn: the paints, the parts, each page's width and the wave's and the map's values
 * are all kept.
 */
final class BoardStats extends BoardSide {
    /** How long each stat shows; the turn from one to the next. */
    static final long EACH_MS = 4000L, TURN_MS = 300L;
    /** A player's page and the shot map stay a little longer (a picture to take in). */
    static final long PICTURE_MS = 5500L;
    private static final int WIN = 0xFF2DB560, DRAW = 0xFF8C94A8, LOSS = 0xFFE04848;

    private final List<String[]> items = new ArrayList<>();
    /** Each stat's parts as laid out for the size now, and what it draws from (the wave's values, the map's shots). */
    private final List<Parts> laid = new ArrayList<>();
    private final List<List<int[]>> waves = new ArrayList<>();
    private final List<float[]> maps = new ArrayList<>();
    private float laidW = -1, laidH = -1, laidOver = -1, laidUnit = -1;
    private boolean laidLeft;
    /** Each page's own box width as laid out (its words' room and its ends), for its ground. */
    private float[] wide = new float[0];
    private int at;
    /** The turn to this stat: 0 the last one, 1 this one. */
    private float turn = 1f;
    private int homeColour = 0xFFE5333B, awayColour = 0xFF4F8BFF;
    private ValueAnimator turning;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Paint.FontMetrics metrics = new Paint.FontMetrics();
    private final Runnable nextOne = this::next;
    private final com.gathin.broadcast.BoardFx fx = new com.gathin.broadcast.BoardFx();
    private final com.gathin.broadcast.StatArt art = new com.gathin.broadcast.StatArt();
    /** The players' pictures by their names (as SideStats.topRated gives them), set as they arrive. */
    private final Map<String, Bitmap> photos = new HashMap<>();
    /** When the stat out now came in (uptime: the wave draws in from then; 0 all drawn). */
    private long itemAt;
    /** Checks only: how many times it was laid out. */
    int layouts;

    BoardStats(Context c) {
        super(c);
        text.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        text.setFontFeatureSettings("tnum");
        art.typeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
    }

    /** The clubs' colours for the bars, the wave and the players' frames (on a dark strip a very dark one lightened). */
    void colours(int home, int away) {
        if (home == homeColour && away == awayColour) return;
        homeColour = home;
        awayColour = away;
        if (isOut()) invalidate();
    }

    /** A player's picture arrived (by his name, as the stat names him): drawn from the next frame. */
    void photo(String name, Bitmap b) {
        if (name == null || b == null) return;
        photos.put(name, b);
        if (isOut()) invalidate();
    }

    /** Whether it has a player's picture already. */
    boolean hasPhoto(String name) {
        return name != null && photos.containsKey(name);
    }

    /** Pure: a colour too dark for a dark strip mixed two fifths of the way to white; any other as it is. */
    static int visible(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        if ((r * 299 + g * 587 + b * 114) / 1000 >= 80) return c;
        r += (255 - r) * 2 / 5;
        g += (255 - g) * 2 / 5;
        b += (255 - b) * 2 / 5;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private int colour(boolean home) {
        int c = home ? homeColour : awayColour;
        return look.light ? BoardDrop.legible(c, true) : visible(c);
    }

    /** What is out is the quick line after a card or a substitution (SideStats.afterCard, afterSubs). */
    private boolean quick;

    /**
     * The stats pages: detailed pop-ups, read while they stay up (the pop-up sound's Rush in Mixed); the quick line after
     * a card or a substitution a quick one (the swish).
     */
    @Override protected boolean detailed() {
        return !quick;
    }

    /** Out with these {name, home, away[, kind, ...]}, one after another, then back in. */
    void show(List<String[]> list) {
        show(list, false);
    }

    /** Out with these; quick: the quick line after a card or a substitution, a quick pop-up for its sound. */
    void show(List<String[]> list, boolean quick) {
        if (list == null || list.isEmpty()) return;
        this.quick = quick;
        removeCallbacks(nextOne);
        if (turning != null) turning.cancel();
        take(list);
        at = 0;
        turn = 1f;
        itemAt = android.os.SystemClock.uptimeMillis() + SLIDE_MS;
        slideOut();
        postDelayed(nextOne, SLIDE_MS + eachMs(items.get(0)));
    }

    /** Previews: shown at once, this far out, on this stat (the wave all drawn). */
    void showNow(List<String[]> list, int index, float howFar) {
        removeCallbacks(nextOne);
        take(list);
        at = Math.max(0, Math.min(index, items.size() - 1));
        turn = 1f;
        itemAt = 0;
        outNow(howFar);
    }

    /** The stats taken, with what each draws from read now (never while drawing). */
    private void take(List<String[]> list) {
        items.clear();
        items.addAll(list);
        waves.clear();
        maps.clear();
        for (String[] s : items) {
            String k = SideStats.kind(s);
            waves.add("wave".equals(k) ? SideStats.waveValues(s[1]) : null);
            maps.add("map".equals(k) ? SideStats.mapValues(s[1]) : null);
        }
        laidW = -1;
    }

    /** The stats out now (tests). */
    List<String[]> showing() {
        return new ArrayList<>(items);
    }

    /** Pure: how long n stats take (each EACH_MS), out, each in turn and back in. */
    static long showFor(int n) {
        return 2 * SLIDE_MS + n * EACH_MS + Math.max(0, n - 1) * TURN_MS;
    }

    /** Pure: the home side's share of a stat, from its two numbers; a half when neither has any (SideStats.share). */
    static float share(String home, String away) {
        return SideStats.share(home, away);
    }

    /** Pure: the momentum's values for a wave stat as "minute:value" by commas (SideStats.waveCode). */
    static String waveCode(List<int[]> values) {
        return SideStats.waveCode(values);
    }

    /** Pure: the values back from waveCode (SideStats.waveValues). */
    static List<int[]> waveValues(String code) {
        return SideStats.waveValues(code);
    }

    /** Pure: how long n stats of these take, out, each in turn and back in. */
    static long showFor(List<String[]> list) {
        long t = 2 * SLIDE_MS;
        for (int i = 0; i < list.size(); i++) t += eachMs(list.get(i)) + (i > 0 ? TURN_MS : 0);
        return t;
    }

    /** Pure: how long a stat shows: the wave long enough to draw in and be read, a picture's a little longer, any other EACH_MS. */
    static long eachMs(String[] s) {
        String k = SideStats.kind(s);
        if ("wave".equals(k)) return com.gathin.broadcast.BoardFx.WAVE_MS;
        return "player".equals(k) || "map".equals(k) ? PICTURE_MS : EACH_MS;
    }

    private void next() {
        if (!isOut()) return;
        if (at + 1 >= items.size()) {
            fold(null);
            return;
        }
        at++;
        itemAt = android.os.SystemClock.uptimeMillis() + TURN_MS / 2;
        pageSwish();
        if (turning != null) turning.cancel();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(TURN_MS);
        va.addUpdateListener(a -> {
            turn = (float) a.getAnimatedValue();
            invalidate();
        });
        turning = va;
        va.start();
        postDelayed(nextOne, TURN_MS + eachMs(items.get(at)));
    }

    @Override protected void onFolding() {
        removeCallbacks(nextOne);
        if (turning != null) turning.cancel();
        turn = 1f;
    }

    @Override protected void onGone() {
        // a new game's players next time
        if (photos.size() > 12) photos.clear();
    }

    // ---- size --------------------------------------------------------------------------------------------------------

    /**
     * Its width for these at strip height h (after place()): the widest page's own box (each hugs what it shows, at least
     * StatArt.LEAST board heights), never wider than StatArt.most (a long line goes in two first), nor room.
     */
    int widthFor(List<String[]> list, int h, int room) {
        float most = StatArt.most(room, getResources().getDisplayMetrics().widthPixels, unit), over = around(h);
        float widest = 0;
        for (String[] s : list) widest = Math.max(widest, parts(s, h, most - over, leftOf).inner + over);
        return Math.round(Math.min(most, widest));
    }

    /** A little more room at its ends than an alert's, so a box hugging its stat still breathes (about 22 px at 1080p). */
    @Override protected float pad(float h) {
        return look.apart ? h * 0.42f : unit * 0.52f;
    }

    /** The room its ends keep at strip height h: its pads and its tucked end. */
    float around(float h) {
        return 2 * pad(h) + (look.apart ? 0 : tuck);
    }

    /** Beside a taller board: the name over the figures. */
    private boolean twoRows(int h) {
        return h >= unit * 1.45f;
    }

    private static int formN(String f) {
        return f == null ? 0 : Math.min(5, f.length());
    }

    /**
     * One stat laid out in its own box at strip height h, its words' room room at most, its words measured here (at
     * layout, never while drawing): as wide as it needs (at least StatArt.LEAST board heights), a line too long for the
     * room in two; its parts from 0 to its inner, kept to the board's side of it (nearEnd: its right).
     */
    Parts parts(String[] s, int h, float room, boolean nearEnd) {
        boolean two = twoRows(h);
        String k = SideStats.kind(s), name = s[0] == null ? "" : s[0].toUpperCase(Locale.UK);
        float vs = unit * (two ? 0.46f : 0.44f), ns = unit * (two ? 0.3f : 0.31f);
        float hw, aw = 0;
        switch (k) {
            case "form":
                hw = 0;
                break;
            case "wave":
                hw = WAVE * unit;
                aw = measure(s[2], vs, 0f);
                break;
            case "map":
                hw = 0;
                aw = measure(s[2], vs * 0.86f, 0f);
                break;
            case "player":
                hw = measure(s[1], vs, 0f);
                aw = measure(s[2], vs * 0.86f, 0f) + unit * 0.36f;
                break;
            case "one":
                hw = measure(s[1], vs, 0f);
                break;
            default:
                hw = measure(s[1], vs, 0f);
                aw = measure(s[2], vs, 0f);
        }
        float nw = measure(name, ns, 0.1f);
        int hn = formN(s[1]), an = formN(s[2]);
        Parts p = layout(k, nw, hw, aw, hn, an, unit, h, 0f, room, two, null, nearEnd);
        String[] lines = null;
        if (p.need > room + 0.5f && ("one".equals(k) || "wave".equals(k))) {
            // Too long for the room: in two lines (each as short as it can be) rather than wider.
            String t = "one".equals(k) ? s[1] : s[2];
            text.setTextSize(lineSize(unit, h, two));
            int cut = StatArt.wrapAt(text, t);
            if (cut > 0) {
                lines = new String[]{t.substring(0, cut), t.substring(cut + 1)};
                float lw = Math.max(text.measureText(lines[0]), text.measureText(lines[1]));
                if ("one".equals(k)) hw = lw;
                else aw = lw;
                p = layout(k, nw, hw, aw, hn, an, unit, h, 0f, room, two, lines, nearEnd);
            }
        }
        float inner = StatArt.hug(p.need, StatArt.LEAST * unit - around(h), room);
        return layout(k, nw, hw, aw, hn, an, unit, h, 0f, inner, two, lines, nearEnd);
    }

    private float measure(String v, float size, float spacing) {
        text.setTextSize(size);
        text.setLetterSpacing(spacing);
        float w = text.measureText(v == null ? "" : v);
        text.setLetterSpacing(0f);
        return w;
    }

    // ---- where each part goes ----------------------------------------------------------------------------------------

    /**
     * The bar's width as drawn, the least it gives way to and the most it grows to under a long name (in board heights);
     * the wave's and its least.
     */
    static final float BAR = 2.4f, BAR_LEAST = 1.2f, BAR_MOST = 4f, WAVE = 3.4f, WAVE_LEAST = 1.6f;

    /**
     * One stat's parts as laid out, each {left, top, right, bottom} in the strip, unscaled: the name first, then the
     * figures. It is drawn scaled by k about (start, the strip's middle); need is what it needs across (before k), inner
     * the room it was laid out in (its box's words' width); lines a long line in two (null: one), drawn at lineSize.
     */
    static final class Parts {
        final List<float[]> boxes = new ArrayList<>();
        float k = 1f, need, inner, bar, nameSize, valueSize, lineSize, start, mid;
        boolean two;
        String kind = "bar";
        String[] lines;
    }

    /** Pure: the size of a line in two (smaller than a figure's, both lines in the room for the figures). */
    static float lineSize(float unit, float h, boolean two) {
        float room = two ? h * 0.62f : h;
        return Math.min(unit * (two ? 0.46f : 0.44f) * 0.86f, room / 2.4f);
    }

    /** As below, in one line, kept to the start. */
    static Parts layout(String kind, float nameW, float homeW, float awayW, int homeN, int awayN, float unit, float h,
            float start, float end, boolean two) {
        return layout(kind, nameW, homeW, awayW, homeN, awayN, unit, h, start, end, two, null, false);
    }

    /**
     * Pure: where one stat's parts go in a strip h high, its words' room from start to end, unit the board's height;
     * nameW, homeW, awayW its words' widths as measured (a player's rating with its chip's ends; the map's label in awayW;
     * the longer line's when in two), homeN and awayN each side's squares (form), lines a long line in two (one's or the
     * wave's words; null: one line). In one row the name stands at the start and the figures at the end, a gap at least
     * between; beside a taller board the name sits over the figures, both kept to the board's side (nearEnd: the end), a
     * bar growing under a longer name. A short room takes the bar (or the wave) in first, then draws it all smaller: the
     * parts never overlap and never leave the strip.
     */
    static Parts layout(String kind, float nameW, float homeW, float awayW, int homeN, int awayN, float unit, float h,
            float start, float end, boolean two, String[] lines, boolean nearEnd) {
        Parts p = new Parts();
        p.kind = kind == null ? "bar" : kind;
        p.two = two;
        p.start = start;
        p.mid = h / 2f;
        p.lines = lines != null && lines.length == 2 && ("one".equals(p.kind) || "wave".equals(p.kind)) ? lines : null;
        boolean wrapped = p.lines != null;
        p.nameSize = unit * (two ? 0.3f : 0.31f);
        p.valueSize = unit * (two ? 0.46f : 0.44f);
        p.lineSize = lineSize(unit, h, two);
        float room = Math.max(1f, end - start), gapName = unit * 0.45f;
        p.inner = room;
        float groupY = two ? (wrapped ? h * 0.34f : h * 0.42f) : 0f, groupH = two ? (wrapped ? h * 0.62f : h * 0.48f) : h;
        float square = unit * 0.46f, squareGap = unit * 0.06f;
        float homeF = homeN == 0 ? 0 : homeN * square + (homeN - 1) * squareGap, awayF = awayN == 0 ? 0 : awayN * square + (awayN - 1) * squareGap;
        boolean wave = "wave".equals(p.kind), bar = "bar".equals(p.kind);
        // The bar's, the wave's, the disc's or the pitch's own width.
        float disc = Math.min(groupH * 0.86f, unit * 0.9f), pitchH = Math.min(groupH * 0.84f, unit * 0.86f);
        p.bar = wave ? homeW : "player".equals(p.kind) ? disc : "map".equals(p.kind) ? pitchH * com.gathin.broadcast.StatArt.PITCH_ASPECT : BAR * unit;
        float group = groupWidth(p, homeW, awayW, homeF, awayF, unit);
        float need = two ? Math.max(nameW, group) : nameW + gapName + group;
        if (need > room && (bar || wave)) {
            p.bar = Math.max(wave ? Math.min(WAVE_LEAST * unit, homeW) : BAR_LEAST * unit, p.bar - (need - room));
            group = groupWidth(p, homeW, awayW, homeF, awayF, unit);
            need = two ? Math.max(nameW, group) : nameW + gapName + group;
        }
        p.need = need;
        p.k = Math.min(1f, room / Math.max(1f, need));
        // A longer name over it: the bar grows to its width, up to BAR_MOST.
        float spare = p.k < 1f || !two ? 0f : Math.min(room, Math.max(nameW, group)) - group;
        if (bar && spare > 0f && p.bar < BAR_MOST * unit) {
            p.bar = Math.min(BAR_MOST * unit, p.bar + spare);
            group = groupWidth(p, homeW, awayW, homeF, awayF, unit);
        }
        float far = p.k < 1f ? start + need : end;
        float nameY = two ? (wrapped ? h * 0.06f : h * 0.1f) : 0f, nameH = two ? (wrapped ? h * 0.26f : h * 0.34f) : h;
        float nameX = two ? (nearEnd ? far - nameW : start) : start;
        p.boxes.add(box(nameX, nameY + nameH / 2f, nameW, p.nameSize));
        float x = two ? (nearEnd ? far - group : start) : far - group, gy = groupY + groupH / 2f;
        float lh = p.lineSize * 1.18f;
        switch (p.kind) {
            case "one":
                if (wrapped) {
                    p.boxes.add(box(x, gy - lh / 2f, homeW, p.lineSize));
                    p.boxes.add(box(x, gy + lh / 2f, homeW, p.lineSize));
                } else {
                    p.boxes.add(box(x, gy, homeW, p.valueSize));
                }
                break;
            case "wave":
                p.boxes.add(new float[]{x, groupY + groupH * 0.16f, x + p.bar, groupY + groupH * 0.84f});
                if (wrapped) {
                    p.boxes.add(box(x + p.bar + unit * 0.3f, gy - lh / 2f, awayW, p.lineSize));
                    p.boxes.add(box(x + p.bar + unit * 0.3f, gy + lh / 2f, awayW, p.lineSize));
                } else if (awayW > 0) {
                    p.boxes.add(box(x + p.bar + unit * 0.3f, gy, awayW, p.valueSize));
                }
                break;
            case "player":
                // his picture, his name, his rating in a chip of his side's colour
                p.boxes.add(new float[]{x, gy - p.bar / 2f, x + p.bar, gy + p.bar / 2f});
                p.boxes.add(box(x + p.bar + unit * 0.22f, gy, homeW, p.valueSize));
                p.boxes.add(box(x + p.bar + unit * 0.44f + homeW, gy, awayW, p.valueSize * 1.2f));
                break;
            case "map":
                p.boxes.add(new float[]{x, gy - pitchH / 2f, x + p.bar, gy + pitchH / 2f});
                if (awayW > 0) p.boxes.add(box(x + p.bar + unit * 0.3f, gy, awayW, p.valueSize * 0.86f));
                break;
            case "form":
                for (int i = 0; i < homeN; i++) p.boxes.add(box(x + i * (square + squareGap), gy, square, square));
                float ax = x + homeF + unit * 0.4f;
                for (int i = 0; i < awayN; i++) p.boxes.add(box(ax + i * (square + squareGap), gy, square, square));
                break;
            case "text": {
                p.boxes.add(box(x, gy, homeW, p.valueSize));
                float lw = Math.max(1f, unit * 0.03f), lx = x + homeW + unit * 0.3f;
                p.boxes.add(new float[]{lx - lw / 2f, groupY + groupH * 0.26f, lx + lw / 2f, groupY + groupH * 0.74f});
                p.boxes.add(box(lx + unit * 0.3f, gy, awayW, p.valueSize));
                break;
            }
            default: {
                p.boxes.add(box(x, gy, homeW, p.valueSize));
                float left = x + homeW + unit * 0.22f, t = Math.max(3f, unit * 0.12f);
                p.boxes.add(new float[]{left, gy - t / 2f, left + p.bar, gy + t / 2f});
                p.boxes.add(box(left + p.bar + unit * 0.22f, gy, awayW, p.valueSize));
            }
        }
        return p;
    }

    private static float groupWidth(Parts p, float homeW, float awayW, float homeF, float awayF, float unit) {
        switch (p.kind) {
            case "one":
                return homeW;
            case "wave":
            case "map":
                return p.bar + (awayW > 0 ? unit * 0.3f + awayW : 0f);
            case "player":
                return p.bar + unit * 0.44f + homeW + awayW;
            case "form":
                return homeF + unit * 0.4f + awayF;
            case "text":
                return homeW + unit * 0.6f + awayW;
            default:
                return homeW + unit * 0.44f + p.bar + awayW;
        }
    }

    private static float[] box(float x, float cy, float w, float size) {
        return new float[]{x, cy - size / 2f, x + w, cy + size / 2f};
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    /**
     * Laid out again only when its size or room changed (never each frame): each page in its own box, as wide as it needs
     * up to the view's width (full), its width kept (wide).
     */
    private void layOut(int full, int h) {
        float over = around(h);
        if (laidW == full && laidH == h && laidOver == over && laidUnit == unit && laidLeft == leftOf && laid.size() == items.size()) return;
        laid.clear();
        if (wide.length != items.size()) wide = new float[items.size()];
        for (int i = 0; i < items.size(); i++) {
            Parts p = parts(items.get(i), h, full - over, leftOf);
            laid.add(p);
            wide[i] = Math.min(full, p.inner + over);
        }
        laidW = full;
        laidH = h;
        laidOver = over;
        laidUnit = unit;
        laidLeft = leftOf;
        layouts++;
    }

    /** Its ground as wide as the page out now, easing from the last page's width to this one's as they turn. */
    @Override protected float groundWidth(int full, int h) {
        if (items.isEmpty()) return full;
        layOut(full, h);
        int i = Math.min(at, items.size() - 1);
        return turn < 1f && i > 0 ? StatArt.between(wide[i - 1], wide[i], turn) : wide[i];
    }

    /** The width of each page's box as laid out for its size now (tests), in order. */
    float[] pageWidths() {
        if (getWidth() > 0 && getHeight() - head - strap > 0) layOut(getWidth(), getHeight() - head - strap);
        return wide.clone();
    }

    @Override protected void content(Canvas cv, int w, int h) {
        if (items.isEmpty()) return;
        layOut(getWidth(), h);
        int i = Math.min(at, items.size() - 1);
        // One at a time, never two over each other: the last goes up and out, then this one comes up into its place.
        if (turn < 1f && i > 0) item(cv, i - 1, h, -h * 0.6f * turn, 1f - turn, false);
        item(cv, i, h, h * 0.6f * (1f - turn), turn, true);
        if ("wave".equals(laid.get(i).kind) && itemAt > 0
                && android.os.SystemClock.uptimeMillis() - itemAt < com.gathin.broadcast.BoardFx.WAVE_IN) {
            postInvalidateOnAnimation();
        }
    }

    /** One stat at height offset dy, faded to alpha: its parts where layout() put them, smaller when its room is short. */
    private void item(Canvas cv, int index, int h, float dy, float alpha, boolean current) {
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        if (a <= 0) return;
        String[] s = items.get(index);
        Parts p = laid.get(index);
        int saved = cv.save();
        // Its parts from 0 across its own box, which starts at the strip's words' start.
        cv.translate(start, dy);
        if (p.k < 1f) cv.scale(p.k, p.k, 0f, h / 2f);
        float[] n = p.boxes.get(0);
        words(cv, s[0], true, n[0], n[1], n[3] - n[1], p.nameSize, 0.1f, look.dim, a, Paint.Align.LEFT);
        switch (p.kind) {
            case "one": {
                float[] v = p.boxes.get(1);
                if (p.lines != null) {
                    float[] v2 = p.boxes.get(2);
                    words(cv, p.lines[0], false, v[0], v[1], v[3] - v[1], p.lineSize, 0f, look.ink, a, Paint.Align.LEFT);
                    words(cv, p.lines[1], false, v2[0], v2[1], v2[3] - v2[1], p.lineSize, 0f, look.ink, a, Paint.Align.LEFT);
                } else {
                    words(cv, s[1], false, v[0], v[1], v[3] - v[1], p.valueSize, 0f, look.ink, a, Paint.Align.LEFT);
                }
                break;
            }
            case "wave": {
                float[] wv = p.boxes.get(1);
                float drawnBy = current && itemAt > 0 ? com.gathin.broadcast.BoardFx.waveDrawn(android.os.SystemClock.uptimeMillis() - itemAt) : 1f;
                fx.wave(cv, wv[0], wv[1], wv[2], wv[3], waves.get(index), drawnBy, colour(true), colour(false), look.ink, a / 255f);
                if (p.lines != null) {
                    float[] v = p.boxes.get(2), v2 = p.boxes.get(3);
                    words(cv, p.lines[0], false, v[0], v[1], v[3] - v[1], p.lineSize, 0f, look.ink, a, Paint.Align.LEFT);
                    words(cv, p.lines[1], false, v2[0], v2[1], v2[3] - v2[1], p.lineSize, 0f, look.ink, a, Paint.Align.LEFT);
                } else if (p.boxes.size() > 2) {
                    float[] v = p.boxes.get(2);
                    words(cv, s[2], false, v[0], v[1], v[3] - v[1], p.valueSize, 0f, look.ink, a, Paint.Align.LEFT);
                }
                break;
            }
            case "player": {
                float[] d = p.boxes.get(1), v = p.boxes.get(2), c = p.boxes.get(3);
                boolean home = !"2".equals(s.length > 4 ? s[4] : "1");
                String full = s.length > 5 ? s[5] : s[1];
                int side = colour(home);
                art.photo(cv, (d[0] + d[2]) / 2f, (d[1] + d[3]) / 2f, (d[2] - d[0]) / 2f, photos.get(full),
                        com.gathin.broadcast.StatArt.initials(full), side, look.ink, a / 255f);
                words(cv, s[1], false, v[0], v[1], v[3] - v[1], p.valueSize, 0f, look.ink, a, Paint.Align.LEFT);
                // the rating on a chip in his side's colour, its words legible on it
                fill.setColor(side);
                fill.setAlpha(a);
                r.set(c[0], c[1], c[2], c[3]);
                cv.drawRoundRect(r, (c[3] - c[1]) / 2f, (c[3] - c[1]) / 2f, fill);
                fill.setAlpha(255);
                words(cv, s[2], false, (c[0] + c[2]) / 2f, c[1], c[3] - c[1], p.valueSize * 0.86f, 0f,
                        chipInk(side), a, Paint.Align.CENTER);
                break;
            }
            case "map": {
                float[] m = p.boxes.get(1);
                art.pitch(cv, m[0], m[1], m[2], m[3], maps.get(index), colour(true), colour(false), look.ink, a / 255f);
                if (p.boxes.size() > 2) {
                    float[] v = p.boxes.get(2);
                    words(cv, s[2], false, v[0], v[1], v[3] - v[1], p.valueSize * 0.86f, 0f, look.ink, a, Paint.Align.LEFT);
                }
                break;
            }
            case "form": {
                int hn = formN(s[1]);
                for (int k = 1; k < p.boxes.size(); k++) {
                    String f = k <= hn ? s[1] : s[2];
                    int ci = k <= hn ? k - 1 : k - 1 - hn;
                    if (f != null && ci < f.length()) square(cv, f.charAt(ci), p.boxes.get(k), a);
                }
                break;
            }
            case "text": {
                float[] v1 = p.boxes.get(1), line = p.boxes.get(2), v2 = p.boxes.get(3);
                words(cv, s[1], false, v1[0], v1[1], v1[3] - v1[1], p.valueSize, 0f, look.ink, a, Paint.Align.LEFT);
                fill.setColor(look.dim);
                fill.setAlpha(a / 2);
                cv.drawRect(line[0], line[1], line[2], line[3], fill);
                fill.setAlpha(255);
                words(cv, s[2], false, v2[0], v2[1], v2[3] - v2[1], p.valueSize, 0f, look.ink, a, Paint.Align.LEFT);
                break;
            }
            default: {
                float[] v1 = p.boxes.get(1), b = p.boxes.get(2), v2 = p.boxes.get(3);
                words(cv, s[1], false, v1[0], v1[1], v1[3] - v1[1], p.valueSize, 0f, look.ink, a, Paint.Align.LEFT);
                bar(cv, b[0], b[2], (b[1] + b[3]) / 2f, SideStats.share(s[1], s[2]), a);
                words(cv, s[2], false, v2[0], v2[1], v2[3] - v2[1], p.valueSize, 0f, look.ink, a, Paint.Align.LEFT);
            }
        }
        cv.restoreToCount(saved);
    }

    /** The bar: each club's share in its colour, a hair apart. */
    private void bar(Canvas cv, float left, float right, float mid, float share, int a) {
        float t = Math.max(3f, unit * 0.12f), br = t / 2f, gap = Math.max(1f, unit * 0.03f);
        float split = left + (right - left) * share;
        fill.setColor(colour(true));
        fill.setAlpha(a);
        r.set(left, mid - br, Math.max(left + br * 2, split - gap), mid + br);
        cv.drawRoundRect(r, br, br, fill);
        fill.setColor(colour(false));
        fill.setAlpha(a);
        r.set(Math.min(right - br * 2, split + gap), mid - br, right, mid + br);
        cv.drawRoundRect(r, br, br, fill);
        fill.setAlpha(255);
    }

    /** One of a side's last five as a square (won green, drawn grey, lost red) with its letter. */
    private void square(Canvas cv, char ch, float[] b, int a) {
        char c = Character.toUpperCase(ch);
        float sz = b[2] - b[0], rad = sz * 0.18f;
        fill.setColor(c == 'W' ? WIN : c == 'L' ? LOSS : DRAW);
        fill.setAlpha(a);
        r.set(b[0], b[1], b[2], b[3]);
        cv.drawRoundRect(r, rad, rad, fill);
        fill.setAlpha(255);
        text.setTextSize(sz * 0.6f);
        text.setColor(0xFFFFFFFF);
        text.setAlpha(a);
        text.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = metrics;
        text.getFontMetrics(fm);
        cv.drawText(LETTERS, letter(c), 1, (b[0] + b[2]) / 2f, b[1] + (b[3] - b[1]) / 2f - (fm.ascent + fm.descent) / 2f, text);
    }

    /** Pure: the ink on a chip of colour c: white or near black, whichever reads better on it. */
    static int chipInk(int c) {
        int ground = c | 0xFF000000;
        return com.gathin.broadcast.BoardColours.contrast(com.gathin.broadcast.TextInk.WHITE, ground)
                >= com.gathin.broadcast.BoardColours.contrast(com.gathin.broadcast.TextInk.NEAR_BLACK, ground)
                ? com.gathin.broadcast.TextInk.WHITE : com.gathin.broadcast.TextInk.NEAR_BLACK;
    }

    /** The form's letters, drawn from here (no string made for a letter). */
    private static final char[] LETTERS = {'W', 'D', 'L'};

    private static int letter(char c) {
        return c == 'W' ? 0 : c == 'L' ? 2 : 1;
    }

    /** Words at x (from it, or centred on it), in the middle of (y, rowH); a name in capitals with its spacing. */
    private void words(Canvas cv, String s, boolean upper, float x, float y, float rowH, float size, float spacing, int colour, int a,
            Paint.Align align) {
        if (s == null || s.isEmpty()) return;
        text.setTextSize(size);
        text.setLetterSpacing(spacing);
        text.setColor(colour);
        text.setAlpha(Math.round(a * ((colour >>> 24) / 255f)));
        text.setTextAlign(align);
        Paint.FontMetrics fm = metrics;
        text.getFontMetrics(fm);
        cv.drawText(upper ? upper(s) : s, x, y + rowH / 2f - (fm.ascent + fm.descent) / 2f, text);
        text.setLetterSpacing(0f);
    }

    /** The names in capitals, kept once made (each page's few), so none is made while drawing. */
    private final Map<String, String> uppers = new HashMap<>();

    private String upper(String s) {
        String u = uppers.get(s);
        if (u == null) {
            if (uppers.size() > 64) uppers.clear();
            u = s.toUpperCase(Locale.UK);
            uppers.put(s, u);
        }
        return u;
    }
}
