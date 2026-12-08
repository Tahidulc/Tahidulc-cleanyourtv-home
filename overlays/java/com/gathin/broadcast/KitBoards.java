package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The kit boards: Tiles' data in three more shapes, drawn by CompBug like every other look (so the goal's band, VAR's
 * scan, half time's face, the shootout, the pop-outs and full time come with them). Each side wears the kit it wears in
 * the game (TilesBoard.choose, as Tiles), the competition's colour and its icon (never its name) stand where the board
 * keeps them, the clock and the scores are in tabular figures.
 * <ul>
 * <li>Tiles V2: one bar slanted to the right, the home and away wings in their kits with the crests, the score on the
 * competition's colour between them with its icon faint behind, the clock in a small slanted pill under it.</li>
 * <li>Stacked card: a corner card, the competition and the clock on a header, a row a club (its kit's strip, crest, code
 * and score in a recessed cell).</li>
 * <li>Broadcast Bar: one flat row of seven segments: the competition, home's kit strip, home, a seam, away (mirrored),
 * away's kit strip, the clock; the minutes added in a small tab under the clock.</li>
 * </ul>
 * Flat and matte (no blur, gloss or glass): their paths are made again only when their size changes, their gradients kept
 * (CompBug.lgradient), and their widths come from the clock's widest sample, so a clock's tick never changes their width.
 */
public final class KitBoards {
    /** How many rows high each is drawn (its box): V2 the bar and its clock pill; the card; the bar and its added-time tab. */
    public static final float V2_TALL = 1.5f, STACK_TALL = 2.4f, BAR_TALL = 1.3f;
    /** V2's slant: how far across it leans for each row up (about 13 degrees). */
    public static final float V2_SLANT = 0.23f;
    /** The Premier League's purple: the competition's colour where the game's is the PL's or not known. */
    public static final int PL_PURPLE = 0xFF38003C;
    /** The matte charcoal of the club rows (top, foot), the recessed score cell, the seam, a divider. */
    public static final int CHARCOAL_TOP = 0xFF1E1F22, CHARCOAL_FOOT = 0xFF17181B, CELL = 0xFF111214, SEAM = 0xFF0C0D0F,
            DIVIDER = 0x14FFFFFF;
    private static final int WHITE = 0xFFFFFFFF, RED = AddedTime.RED;

    /** Pure: one of the kit boards (not Tiles itself). */
    public static boolean is(CompBug.Kind k) {
        return k == CompBug.Kind.TILES_V2 || k == CompBug.Kind.STACK_CARD || k == CompBug.Kind.BROADCAST_BAR;
    }

    /** Pure: the competition's colour on these boards: its own (TilesBoard's), the PL's purple for the PL's and for none. */
    public static int compColour(CompBug.Kind watched, String name) {
        CompBug.Kind k = TilesBoard.compOf(watched, name);
        if (k == null || k == CompBug.Kind.PL || k == CompBug.Kind.PL_US || k == CompBug.Kind.R2016) return PL_PURPLE;
        return 0xFF000000 | TilesBoard.compColour(k);
    }

    /**
     * Pure: the pop-outs' colours on these boards (cards, subs, added time, the stats): the competition's colour as the board
     * has it, its ink by the contrast rule, as TilesBoard.strip does for Tiles. {ground, ink, dim, block}, all opaque.
     */
    public static int[] strip(CompBug.Kind watched, String watchedName) {
        int panel = compColour(watched, watchedName);
        TextInk.Pick p = TextInk.pick(panel);
        int ground = TextInk.under(panel, p.scrim), ink = p.ink;
        int dim = BoardColours.legible(BoardColours.mix(ink, ground, 0.28f), ground, TextInk.MIN);
        int block = ink == TextInk.WHITE ? BoardColours.mix(ground, 0xFF000000, 0.4f) : BoardColours.mix(ground, 0xFFFFFFFF, 0.55f);
        return new int[]{ground, ink, dim, block};
    }

    /** Pure: a shootout's kicks scored in a score that carries them ("1–1 (4–3)", "1-1 4-3 pens"), {home, away}; else null. */
    public static String[] pens(String score) {
        if (score == null) return null;
        Matcher m = DIGITS.matcher(score);
        String[] n = new String[4];
        int i = 0;
        while (i < 4 && m.find()) n[i++] = m.group();
        return i == 4 && score.indexOf(':') < 0 ? new String[]{n[2], n[3]} : null;
    }

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    /** Pure: what the clock shows: PEN and the kicks during a shootout, else the clock (or before kick-off, its time). */
    public static String clockText(CompBug.Data d) {
        String[] p = pens(d.score);
        if (p != null) return "PEN " + p[0] + "–" + p[1];
        return CompBug.splitClock(d, false);
    }

    /** Pure: the clock's widest sample for its width (a clock of five letters or fewer is as wide as 88:88). */
    public static String sample(String clock) {
        return clock == null || clock.length() <= 5 ? "88:88" : clock;
    }

    private final CompBug c;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            img = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final PorterDuffColorFilter white = new PorterDuffColorFilter(WHITE, PorterDuff.Mode.SRC_IN),
            crestShade = new PorterDuffColorFilter(0x66000000, PorterDuff.Mode.SRC_IN);
    private final RectF r = new RectF();
    /** The shapes, made again only when the board's size or blocks change (key). */
    private final Path outer = new Path(), pill = new Path(), home = new Path(), mid = new Path(), away = new Path(), tab = new Path();
    private final float[] key = new float[10], pts = new float[8];
    private CompBug.Kind keyKind;
    /** Each side's plain kit for a board told no kits (its club's colour), kept while the colour is the same. */
    private TilesBoard.Kit plainHome, plainAway;

    KitBoards(CompBug c) {
        this.c = c;
        line.setStyle(Paint.Style.STROKE);
    }

    // ---- widths -----------------------------------------------------------------------------------------------------

    /** The blocks along a board for a row u high (CompBug.segs): the same sums for its width and its drawing. */
    float[] segs(CompBug.Kind k, CompBug.Data d, float u) {
        switch (k) {
            case TILES_V2: {
                float sl = u * V2_SLANT, e = u * 0.06f, wing = u * 1.62f;
                return new float[]{e + sl * 0.5f + wing, v2Centre(d, u), wing + sl * 0.5f + e};
            }
            case STACK_CARD: {
                float h = u * STACK_TALL, rowH = h * 0.35f, e = u * 0.06f;
                float code = codesW(d, rowH * 0.42f) + u * 0.3f;
                float cell = Math.max(rowH * 0.8f, c.numWm(d, rowH * 0.58f) + rowH * 0.38f);
                float[] s = {e + u * 0.28f + u * 0.2f, rowH * 0.64f + u * 0.22f, code, cell, u * 0.16f + e};
                // the header's room: the icon, the clock and the minutes added
                float hh = h * 0.3f, need = e * 2f + u * 0.44f + hh * 0.7f + u * 0.3f + c.lwm(sample(clockText(d)), hh * 0.46f, 0.02f)
                        + c.lwm("+10", hh * 0.36f, 0.02f) + u * 0.35f, sum = 0;
                for (float v : s) sum += v;
                if (need > sum) s[2] += need - sum;
                return s;
            }
            case BROADCAST_BAR: default: {
                float e = u * 0.05f, code = codesW(d, u * 0.42f);
                float cell = Math.max(u * 0.86f, c.numWm(d, u * 0.6f) + u * 0.34f);
                float section = u * 0.2f + u * 0.72f + u * 0.18f + code + u * 0.22f + cell + u * 0.14f;
                float clock = Math.max(u * 1.45f, c.lwm(sample(clockText(d)), u * 0.42f, 0.02f) + u * 0.6f) + e;
                return new float[]{u * 1.2f + e, u * 0.28f, section, u * 0.14f, section, u * 0.28f, clock};
            }
        }
    }

    /** V2's middle panel: the score with room either side, and the clock's pill under it, never narrower than 2.1 rows. */
    private float v2Centre(CompBug.Data d, float u) {
        float size = u * 0.56f, num = c.numWm(d, size), dash = c.lwm("–", size, 0f);
        float score = num * 2f + dash + size * 1.3f;
        float clock = c.lwm(sample(clockText(d)), u * 0.27f, 0.02f) + u * 0.6f;
        return Math.max(u * 2.1f, Math.max(score + u * 0.7f, clock + u * V2_SLANT + u * 0.5f));
    }

    /** The wider of the clubs' codes, never narrower than three wide letters (so the board keeps its width game to game). */
    private float codesW(CompBug.Data d, float size) {
        return Math.max(c.lwm("WWW", size, 0.04f), Math.max(c.lwm(d.home, size, 0.04f), c.lwm(d.away, size, 0.04f)));
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    void draw(Canvas cv, CompBug.Kind k, CompBug.Data d, float[] x, float u, float h, String[] sc) {
        c.weight(CompBug.W800);
        try {
            switch (k) {
                case TILES_V2: v2(cv, d, x, u, sc); break;
                case STACK_CARD: stack(cv, d, x, u, h, sc); break;
                default: bar(cv, d, x, u, sc); break;
            }
        } finally {
            c.weight(CompBug.W760);
        }
    }

    /** Whether the shapes are as last made for this board (and remembers these for next time). */
    private boolean same(CompBug.Kind k, float a, float b, float cc, float dd, float e, float f, float g, float hh, float i, float j) {
        boolean same = keyKind == k && key[0] == a && key[1] == b && key[2] == cc && key[3] == dd && key[4] == e && key[5] == f
                && key[6] == g && key[7] == hh && key[8] == i && key[9] == j;
        keyKind = k;
        key[0] = a; key[1] = b; key[2] = cc; key[3] = dd; key[4] = e; key[5] = f; key[6] = g; key[7] = hh; key[8] = i; key[9] = j;
        return same;
    }

    /** Tiles V2: the slanted bar (wings in the kits, the score on the competition's colour), the clock's pill under it. */
    private void v2(Canvas cv, CompBug.Data d, float[] x, float u, String[] sc) {
        float sl = u * V2_SLANT, k = V2_SLANT, e = u * 0.06f, left = x[0] + e, right = x[3] - e, x1 = x[1], x2 = x[2];
        float cx = (x1 + x2) / 2f;
        int comp = compColour(d.compKind, d.comp);
        String clk = clockText(d);
        float pw = Math.max(u * 1.25f, c.lwm(sample(clk), u * 0.27f, 0.02f) + u * 0.6f), pTop = u * 0.9f, pBot = u * 1.42f;
        if (!same(CompBug.Kind.TILES_V2, left, right, x1, x2, u, pw, 0, 0, 0, 0)) {
            quad(outer, left + sl, 0, right, 0, right - sl, u, left, u, u * 0.16f);
            float t = cx - (pTop - u / 2f) * k, b = cx - (pBot - u / 2f) * k;
            quad(pill, t - pw / 2f, pTop, t + pw / 2f, pTop, b + pw / 2f, pBot, b - pw / 2f, pBot, u * 0.12f);
            quad(home, left + sl, 0, x1 + sl / 2f, 0, x1 - sl / 2f, u, left, u, 0);
            quad(mid, x1 + sl / 2f, 0, x2 + sl / 2f, 0, x2 - sl / 2f, u, x1 - sl / 2f, u, 0);
            quad(away, x2 + sl / 2f, 0, right, 0, right - sl, u, x2 - sl / 2f, u, 0);
        }
        // soft drop shadows (two flat steps, no blur), the pill's under the bar's
        shadow(cv, pill, u);
        shadow(cv, outer, u);
        // the clock's pill: the competition's colour (red in added time), a fine light edge, the clock in white
        fillPath(cv, pill, d.stoppage ? RED : comp);
        edge(cv, pill, 0x33FFFFFF, u);
        float pc = cx - ((pTop + pBot) / 2f - u / 2f) * k, pcy = (u + pBot) / 2f;
        c.lwords(cv, clk, pc, pcy, u * 0.27f, pw - u * 0.3f, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        // the minutes added: a small red pill joined to the clock's right
        if (d.added != null && !d.added.isEmpty()) {
            float aw = c.lwm(d.added, u * 0.24f, 0.02f) + u * 0.34f, al = pc + pw / 2f - u * 0.08f - (u * 0.04f) * k;
            float at = pcy - u * 0.17f, ab = pcy + u * 0.17f;
            r.set(al, at, al + aw, ab);
            fill.setShader(null);
            fill.setColor(RED);
            cv.drawRoundRect(r, u * 0.09f, u * 0.09f, fill);
            c.lwords(cv, d.added, al + aw / 2f, pcy, u * 0.24f, aw, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
        // the bar: the kits' wings and the competition's panel, clipped to its rounded outline
        int saved = cv.save();
        cv.clipPath(outer);
        kitIn(cv, home, kit(d, true), left, x1 + sl / 2f, u);
        kitIn(cv, away, kit(d, false), x2 - sl / 2f, right, u);
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, 0, 0, u, CompBug.lighter(comp, 0.05f), CompBug.darker(comp, 0.06f)));
        cv.drawPath(mid, fill);
        fill.setShader(null);
        mark(cv, d, cx, u / 2f, u * 0.78f, (x2 - x1) * 0.5f, 0.12f);
        // the seams between the wings and the panel: a fine dark line along each slant
        line.setColor(0x40000000);
        line.setStrokeWidth(Math.max(1f, u * 0.025f));
        cv.drawLine(x1 + sl / 2f, 0, x1 - sl / 2f, u, line);
        cv.drawLine(x2 + sl / 2f, 0, x2 - sl / 2f, u, line);
        cv.restoreToCount(saved);
        edge(cv, outer, 0x1FFFFFFF, u);
        // the crests in the middle of their wings
        float hw = (left + sl / 2f + x1) / 2f, aw2 = (x2 + right - sl / 2f) / 2f, cs = u * 0.74f;
        crest(cv, d.homeCrest, d.home, kit(d, true), hw, u / 2f, cs, u);
        crest(cv, d.awayCrest, d.away, kit(d, false), aw2, u / 2f, cs, u);
        if (d.figuresAway) return;
        float size = u * 0.56f;
        if (sc != null) {
            float num = c.numWm(d, size), dash = c.lwm("–", size, 0f), half = dash / 2f + size * 0.42f + num / 2f;
            c.lwords(cv, "–", cx, u / 2f, size * 0.9f, 0, WHITE, CompBug.outfit(), 0, CompBug.W800, 0f);
            c.scoreOne(cv, d, sc[0], 1, cx - half, u / 2f, size, WHITE, CompBug.outfit());
            c.scoreOne(cv, d, sc[1], 2, cx + half, u / 2f, size, WHITE, CompBug.outfit());
        } else if (d.score != null && !d.score.isEmpty()) {
            c.lwords(cv, d.score, cx, u / 2f, size * 0.7f, x2 - x1 - u * 0.6f, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
    }

    /** Stacked card: the header (the competition's icon, the clock), then a row a club; clipped to its rounded card. */
    private void stack(Canvas cv, CompBug.Data d, float[] x, float u, float h, String[] sc) {
        float e = u * 0.06f, left = x[0] + e, right = x[5] - e, foot = h - u * 0.08f, ch = foot, rad = ch * 0.14f;
        int comp = compColour(d.compKind, d.comp);
        if (!same(CompBug.Kind.STACK_CARD, left, right, foot, u, 0, 0, 0, 0, 0, 0)) {
            outer.reset();
            r.set(left, 0, right, foot);
            outer.addRoundRect(r, rad, rad, Path.Direction.CW);
        }
        shadow(cv, outer, u);
        float hh = ch * 0.3f, rowH = (ch - hh) / 2f, strip = u * 0.28f;
        int saved = cv.save();
        cv.clipPath(outer);
        // the header in the competition's colour, a faint fall from top to foot, a dark hairline under it
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, 0, 0, hh, CompBug.lighter(comp, 0.07f), CompBug.darker(comp, 0.08f)));
        cv.drawRect(left, 0, right, hh, fill);
        fill.setShader(null);
        mark(cv, d, left + u * 0.22f + hh * 0.35f, hh / 2f, hh * 0.62f, hh * 1.1f, 1f);
        String clk = clockText(d);
        float clockRight = right - u * 0.22f, cs = hh * 0.46f, cw = c.lwm(clk, cs, 0.02f);
        if (d.stoppage) {
            r.set(clockRight - cw - u * 0.14f, hh * 0.2f, clockRight + u * 0.1f, hh * 0.8f);
            fill.setColor(RED);
            cv.drawRoundRect(r, u * 0.1f, u * 0.1f, fill);
        }
        c.lwords(cv, clk, clockRight, hh / 2f, cs, right - left - hh * 1.4f, WHITE, CompBug.outfit(), 1, CompBug.W800, 0.02f);
        if (d.added != null && !d.added.isEmpty()) {
            float as = hh * 0.36f, aw = c.lwm(d.added, as, 0.02f) + u * 0.24f, ar = clockRight - cw - u * (d.stoppage ? 0.24f : 0.14f);
            r.set(ar - aw, hh * 0.24f, ar, hh * 0.76f);
            fill.setColor(RED);
            cv.drawRoundRect(r, u * 0.08f, u * 0.08f, fill);
            c.lwords(cv, d.added, ar - aw / 2f, hh / 2f, as, aw, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
        fill.setColor(0x73000000);
        cv.drawRect(left, hh - Math.max(1f, u * 0.025f), right, hh, fill);
        // the clubs' rows, matte charcoal, a fine divider between them
        for (int side = 1; side <= 2; side++) {
            float t = hh + rowH * (side - 1), b = t + rowH, cy = (t + b) / 2f;
            fill.setColor(0xFF000000);
            fill.setShader(c.lgradient(0, t, 0, b, CHARCOAL_TOP, CHARCOAL_FOOT));
            cv.drawRect(left, t, right, b, fill);
            fill.setShader(null);
            boolean homeSide = side == 1;
            kitStrip(cv, kit(d, homeSide), left, t, left + strip, b);
            float box = rowH * 0.64f;
            crestIn(cv, homeSide ? d.homeCrest : d.awayCrest, x[1], cy - box / 2f, box);
            c.lwords(cv, homeSide ? d.home : d.away, x[2], cy, rowH * 0.42f, x[3] - x[2] - u * 0.2f, WHITE, CompBug.outfit(), -1,
                    CompBug.W800, 0.04f);
            cell(cv, x[3], t + rowH * 0.14f, x[4], b - rowH * 0.14f, u);
            if (sc != null && !d.figuresAway) {
                c.scoreOne(cv, d, sc[side - 1], side, (x[3] + x[4]) / 2f, cy, rowH * 0.58f, WHITE, CompBug.outfit());
            }
        }
        fill.setColor(DIVIDER);
        cv.drawRect(left + strip, hh + rowH - Math.max(1f, u * 0.02f) / 2f, right, hh + rowH + Math.max(1f, u * 0.02f) / 2f, fill);
        cv.restoreToCount(saved);
        edge(cv, outer, 0x1FFFFFFF, u);
        topLight(cv, left + rad, right - rad, u);
    }

    /** Broadcast Bar: one flat row of seven segments, symmetrical about its seam; the minutes added under the clock. */
    private void bar(Canvas cv, CompBug.Data d, float[] x, float u, String[] sc) {
        float e = u * 0.05f, left = x[0] + e, right = x[7] - e, rad = u * 0.3f;
        int comp = compColour(d.compKind, d.comp);
        float capL = x[6], capW = right - capL, tw = capW * 0.7f, tl = capL + (capW - tw) / 2f;
        if (!same(CompBug.Kind.BROADCAST_BAR, left, right, capL, u, 0, 0, 0, 0, 0, 0)) {
            outer.reset();
            r.set(left, 0, right, u);
            outer.addRoundRect(r, rad, rad, Path.Direction.CW);
            tab.reset();
            r.set(tl, u * 0.5f, tl + tw, u * 1.26f);
            tab.addRoundRect(r, u * 0.12f, u * 0.12f, Path.Direction.CW);
        }
        boolean added = d.added != null && !d.added.isEmpty();
        // the minutes added: a small red tab under the clock's endcap (the bar covers its top): the bar's width never changes
        if (added) {
            shadow(cv, tab, u);
            fillPath(cv, tab, RED);
            c.lwords(cv, d.added, tl + tw / 2f, u * 1.08f, u * 0.24f, tw - u * 0.1f, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
        shadow(cv, outer, u);
        int saved = cv.save();
        cv.clipPath(outer);
        // the competition's endcap: its colour, a faint fall, its icon alone in white
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, 0, 0, u, CompBug.lighter(comp, 0.07f), CompBug.darker(comp, 0.08f)));
        cv.drawRect(left, 0, x[1], u, fill);
        // the clock's endcap: the same (red in added time)
        int clockGround = d.stoppage ? RED : comp;
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, 0, 0, u, CompBug.lighter(clockGround, 0.07f), CompBug.darker(clockGround, 0.08f)));
        cv.drawRect(x[6], 0, right, u, fill);
        // the clubs' sections in matte charcoal
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, 0, 0, u, CHARCOAL_TOP, CHARCOAL_FOOT));
        cv.drawRect(x[2], 0, x[3], u, fill);
        cv.drawRect(x[4], 0, x[5], u, fill);
        fill.setShader(null);
        kitStrip(cv, kit(d, true), x[1], 0, x[2], u);
        kitStrip(cv, kit(d, false), x[5], 0, x[6], u);
        // the seam: a dark groove with a faint light edge either side
        fill.setColor(SEAM);
        cv.drawRect(x[3], 0, x[4], u, fill);
        float px = Math.max(1f, u * 0.02f);
        fill.setColor(DIVIDER);
        cv.drawRect(x[3], 0, x[3] + px, u, fill);
        cv.drawRect(x[4] - px, 0, x[4], u, fill);
        mark(cv, d, (left + x[1]) / 2f, u / 2f, u * 0.62f, x[1] - left - u * 0.2f, 1f);
        String clk = clockText(d);
        c.lwords(cv, clk, (x[6] + right) / 2f, u / 2f, u * 0.42f, right - x[6] - u * 0.2f, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        // home: crest, code, score cell; away the mirror of it about the seam
        float box = u * 0.72f, cellW = Math.max(u * 0.86f, c.numWm(d, u * 0.6f) + u * 0.34f), cy = u / 2f;
        crestIn(cv, d.homeCrest, x[2] + u * 0.2f, cy - box / 2f, box);
        crestIn(cv, d.awayCrest, x[5] - u * 0.2f - box, cy - box / 2f, box);
        float codeW = x[3] - x[2] - u * (0.2f + 0.72f + 0.18f + 0.22f + 0.14f) - cellW;
        c.lwords(cv, d.home, x[2] + u * 1.1f, cy, u * 0.42f, codeW, WHITE, CompBug.outfit(), -1, CompBug.W800, 0.04f);
        c.lwords(cv, d.away, x[5] - u * 1.1f, cy, u * 0.42f, codeW, WHITE, CompBug.outfit(), 1, CompBug.W800, 0.04f);
        float hl = x[3] - u * 0.14f - cellW, ar = x[4] + u * 0.14f;
        cell(cv, hl, u * 0.13f, hl + cellW, u * 0.87f, u);
        cell(cv, ar, u * 0.13f, ar + cellW, u * 0.87f, u);
        if (sc != null && !d.figuresAway) {
            c.scoreOne(cv, d, sc[0], 1, hl + cellW / 2f, cy, u * 0.6f, WHITE, CompBug.outfit());
            c.scoreOne(cv, d, sc[1], 2, ar + cellW / 2f, cy, u * 0.6f, WHITE, CompBug.outfit());
        }
        cv.restoreToCount(saved);
        edge(cv, outer, 0x1FFFFFFF, u);
        topLight(cv, left + rad, right - rad, u);
    }

    // ---- parts ------------------------------------------------------------------------------------------------------

    /** A four-cornered shape through its corners (clockwise from top-left), each corner rounded by rad (0: sharp). */
    private void quad(Path p, float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, float rad) {
        pts[0] = ax; pts[1] = ay; pts[2] = bx; pts[3] = by; pts[4] = cx; pts[5] = cy; pts[6] = dx; pts[7] = dy;
        p.reset();
        if (rad <= 0f) {
            p.moveTo(ax, ay);
            p.lineTo(bx, by);
            p.lineTo(cx, cy);
            p.lineTo(dx, dy);
            p.close();
            return;
        }
        for (int i = 0; i < 4; i++) {
            float px = pts[i * 2], py = pts[i * 2 + 1];
            int pv = (i + 3) % 4, nx = (i + 1) % 4;
            float vx = pts[pv * 2] - px, vy = pts[pv * 2 + 1] - py, wx = pts[nx * 2] - px, wy = pts[nx * 2 + 1] - py;
            float lv = (float) Math.hypot(vx, vy), lw = (float) Math.hypot(wx, wy);
            float kv = Math.min(0.5f, rad / Math.max(1e-3f, lv)), kw = Math.min(0.5f, rad / Math.max(1e-3f, lw));
            float sx = px + vx * kv, sy = py + vy * kv;
            if (i == 0) p.moveTo(sx, sy);
            else p.lineTo(sx, sy);
            p.quadTo(px, py, px + wx * kw, py + wy * kw);
        }
        p.close();
    }

    /** A soft drop shadow under a shape: two flat, faint steps below it (no blur). */
    private void shadow(Canvas cv, Path p, float u) {
        fill.setShader(null);
        fill.setColor(0x24000000);
        cv.save();
        cv.translate(0, u * 0.05f);
        cv.drawPath(p, fill);
        cv.translate(0, -u * 0.025f);
        fill.setColor(0x2E000000);
        cv.drawPath(p, fill);
        fill.setColor(0xFF000000);
        cv.restore();
    }

    private void fillPath(Canvas cv, Path p, int colour) {
        fill.setShader(null);
        fill.setColor(colour);
        cv.drawPath(p, fill);
    }

    /** A fine light edge round a shape (its 1dp highlight). */
    private void edge(Canvas cv, Path p, int colour, float u) {
        line.setColor(colour);
        line.setStrokeWidth(Math.max(1f, u * 0.025f));
        cv.drawPath(p, line);
    }

    /** A brighter fine line along the top edge, between the corners. */
    private void topLight(Canvas cv, float l, float rr, float u) {
        float w = Math.max(1f, u * 0.025f);
        fill.setShader(null);
        fill.setColor(0x2EFFFFFF);
        cv.drawRect(l, w * 0.5f, rr, w * 1.5f, fill);
    }

    /** The kit a side wears (TilesBoard.choose's), else a plain one in its club's colour (kept, not made each draw). */
    private TilesBoard.Kit kit(CompBug.Data d, boolean homeSide) {
        TilesBoard.Kit k = homeSide ? d.homeKit : d.awayKit;
        if (k != null) return k;
        int col = CompBug.solid(homeSide ? d.homeColour : d.awayColour);
        if (homeSide) {
            if (plainHome == null || plainHome.body != col) plainHome = new TilesBoard.Kit("home", col, col, null, 0, false);
            return plainHome;
        }
        if (plainAway == null || plainAway.body != col) plainAway = new TilesBoard.Kit("away", col, col, null, 0, false);
        return plainAway;
    }

    /** A wing in its kit: the body, then the kit's pattern (Tiles' own) stretched across the wing's box, inside its shape. */
    private void kitIn(Canvas cv, Path shape, TilesBoard.Kit kit, float l, float rr, float u) {
        cv.save();
        cv.clipPath(shape);
        fill.setShader(null);
        fill.setColor(CompBug.solid(kit.body));
        cv.drawRect(l, 0, rr, u, fill);
        cv.translate(l, 0);
        cv.scale((rr - l) / u, 1f);
        c.pattern(cv, kit, 0, 0, u);
        cv.restore();
    }

    /** A narrow kit strip, full height: the body, and its second colour as the right half where the kit has a pattern. */
    private void kitStrip(Canvas cv, TilesBoard.Kit kit, float l, float t, float rr, float b) {
        fill.setShader(null);
        fill.setColor(CompBug.solid(kit.body));
        cv.drawRect(l, t, rr, b, fill);
        if (kit.pattern != TilesBoard.Pattern.PLAIN && kit.second != kit.body) {
            fill.setColor(CompBug.solid(kit.second));
            if (kit.pattern == TilesBoard.Pattern.HOOPS) cv.drawRect(l, (t + b) / 2f, rr, b, fill);
            else cv.drawRect((l + rr) / 2f, t, rr, b, fill);
        }
    }

    /** A recessed score cell: near black, rounded, a faint edge and a dark line inside its top. */
    private void cell(Canvas cv, float l, float t, float rr, float b, float u) {
        float rad = u * 0.2f;
        r.set(l, t, rr, b);
        fill.setShader(null);
        fill.setColor(CELL);
        cv.drawRoundRect(r, rad, rad, fill);
        float w = Math.max(1f, u * 0.02f);
        fill.setColor(0x66000000);
        cv.drawRect(l + rad * 0.6f, t + w * 0.5f, rr - rad * 0.6f, t + w * 1.5f, fill);
        line.setColor(0x12FFFFFF);
        line.setStrokeWidth(w);
        r.inset(w / 2f, w / 2f);
        cv.drawRoundRect(r, rad, rad, line);
    }

    /** A crest fitted in a square box (nothing where there is none: the code stands beside it). */
    private void crestIn(Canvas cv, Bitmap b, float l, float t, float size) {
        if (!fit(b, l, t, size)) return;
        img.setColorFilter(null);
        img.setAlpha(255);
        cv.drawBitmap(b, null, r, img);
    }

    /** V2's crest in the middle of its wing with a subtle shadow under it; with none, the club's code in the kit's ink. */
    private void crest(Canvas cv, Bitmap b, String code, TilesBoard.Kit kit, float cx, float cy, float size, float u) {
        if (fit(b, cx - size / 2f, cy - size / 2f, size)) {
            r.offset(u * 0.02f, u * 0.035f);
            img.setColorFilter(crestShade);
            cv.drawBitmap(b, null, r, img);
            r.offset(-u * 0.02f, -u * 0.035f);
            img.setColorFilter(null);
            cv.drawBitmap(b, null, r, img);
            return;
        }
        TextInk.Pick ink = TilesBoard.codeInk(kit);
        c.lwords(cv, code, cx, cy, u * 0.36f, size * 1.4f, ink.ink, CompBug.outfit(), 0, CompBug.W800, 0.04f);
    }

    private boolean fit(Bitmap b, float l, float t, float size) {
        if (b == null || b.isRecycled() || b.getWidth() < 1 || b.getHeight() < 1) return false;
        float k = Math.min(size / b.getWidth(), size / b.getHeight()), w = b.getWidth() * k, hh = b.getHeight() * k;
        r.set(l + (size - w) / 2f, t + (size - hh) / 2f, l + (size + w) / 2f, t + (size + hh) / 2f);
        return true;
    }

    /** The competition's icon alone (CompBug.tilesIcon: never its name), in white at a strength, about (cx, cy). */
    private void mark(Canvas cv, CompBug.Data d, float cx, float cy, float hh, float maxW, float alpha) {
        Bitmap logo = c.tilesIcon(d.logo, TilesBoard.compOf(d.compKind, d.comp));
        if (logo == null || logo.isRecycled() || logo.getHeight() <= 0 || maxW <= 1f) return;
        float ww = Math.min(hh * logo.getWidth() / logo.getHeight(), maxW), h2 = ww * logo.getHeight() / logo.getWidth();
        r.set(cx - ww / 2f, cy - h2 / 2f, cx + ww / 2f, cy + h2 / 2f);
        img.setColorFilter(white);
        img.setAlpha(Math.round(255 * alpha));
        cv.drawBitmap(logo, null, r, img);
        img.setAlpha(255);
        img.setColorFilter(null);
    }
}
