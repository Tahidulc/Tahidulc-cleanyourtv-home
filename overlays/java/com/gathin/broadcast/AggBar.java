package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

/**
 * The aggregate's slim bar by the board in a tie's second leg (TwoLegs; the approved mock-ups 05, 05-b, 05-c), the same on
 * Homefield TV and the phone, in the board's look: an AGG chip, the aggregate and "· 2nd leg" over the first leg's score
 * with its home side's crest ("1st leg  Harbourside 2–1 Riverside"), or who is ahead on away goals on an amber line where
 * the competition still counts them; in extra time one line, its AGG chip amber ("· penalties if level at 120"). Its size
 * from its line's height (tallFor, widthFor); nothing measured while drawing.
 */
public final class AggBar extends ExtrasView {
    /** What it says, and the second line's club (its crest, its colour). */
    public static final class Data {
        public TwoLegs.Line line;
        public Bitmap crest;
        public int colour = 0xFF3A3F55;
    }

    private Data data = new Data();
    private PreStrip.Look look = new PreStrip.Look();
    private boolean light;
    private String said = "";

    public AggBar(Context c) {
        super(c);
    }

    /** What it says (drawn again only when its words change). */
    public void set(Data d) {
        Data n = d == null ? new Data() : d;
        String key = key(n);
        data = n;
        if (key.equals(said)) return;
        said = key;
        invalidate();
    }

    private static String key(Data d) {
        TwoLegs.Line l = d.line;
        return l == null ? "" : l.chip + l.agg + l.note + l.second + l.et + l.awayGoals + System.identityHashCode(d.crest);
    }

    public Data data() {
        return data;
    }

    public void look(PreStrip.Look l, boolean light) {
        if (l == null || l.equals(look) && light == this.light) return;
        look = l;
        this.light = light;
        invalidate();
    }

    private boolean twoRows() {
        return data.line != null && !data.line.et && !data.line.second.isEmpty();
    }

    /** Its height for a line line high: two lines, one in extra time. */
    public int tallFor(int line) {
        return twoRows() ? Math.round(line * 1.85f) : line;
    }

    /** The width it wants at hh high. */
    public int widthFor(int hh) {
        TwoLegs.Line l = data.line;
        if (l == null) return 0;
        float r1 = twoRows() ? hh / 1.85f : hh, u = r1;
        float top = u * 0.25f + ExtrasInk.width(ink.heavy, l.chip, u * 0.34f, 0.12f) + u * 0.36f + u * 0.25f
                + ExtrasInk.width(ink.heavy, l.agg, u * 0.56f, 0f) + u * 0.25f + ExtrasInk.width(ink.semi, "· " + l.note, u * 0.36f, 0f) + u * 0.4f;
        if (!twoRows()) return Math.round(top);
        float r2 = hh - r1;
        float second = l.awayGoals ? u * 0.25f + r2 * 0.3f + r2 * 0.6f + ExtrasInk.width(ink.semi, l.second, r2 * 0.46f, 0f) + u * 0.5f
                : u * 0.25f + ExtrasInk.width(ink.semi, "1st leg", r2 * 0.44f, 0f) + r2 * 0.3f + r2 * 0.6f + r2 * 0.2f
                + ExtrasInk.width(ink.semi, l.second, r2 * 0.48f, 0f) + u * 0.4f;
        return Math.round(Math.max(top, second));
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), hh = getHeight();
        TwoLegs.Line l = data.line;
        if (w <= 0 || hh <= 0 || l == null) return;
        boolean two = twoRows();
        float r1 = two ? hh / 1.85f : hh, u = r1, rad = Math.min(u * 0.22f, hh * 0.2f);
        int ground = l.et && !light ? 0xF21C1E26 : light ? ExtrasInk.WHITE : 0xFF000000 | look.ground;
        int inkC = light ? ExtrasInk.OBSIDIAN : look.ink, dim = light ? ExtrasInk.SKY_DIM : look.dim;
        ink.fill.setShader(null);
        ink.fill.setColor(0x38000000);
        ink.r.set(u * 0.03f, u * 0.05f, w, hh);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        ink.fill.setColor(ground);
        ink.r.set(0, 0, w - u * 0.03f, hh - u * 0.04f);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        // the first line: AGG, the aggregate, its note
        float cy = (two ? r1 : hh - u * 0.04f) / 2f, x = u * 0.25f;
        float chipW = ExtrasInk.width(ink.heavy, l.chip, u * 0.34f, 0.12f) + u * 0.36f;
        ink.fill.setColor(l.et ? TwoLegs.AMBER : light ? 0xFF121316 : 0xFFFFFFFF);
        ink.r.set(x, cy - u * 0.3f, x + chipW, cy + u * 0.3f);
        c.drawRoundRect(ink.r, u * 0.09f, u * 0.09f, ink.fill);
        int chipInk = l.et ? TwoLegs.AMBER_INK : light ? 0xFFFFFFFF : 0xFF000000 | look.ground;
        if (!l.et && !light && BoardColours.luminance(0xFF000000 | look.ground) > 0.45) chipInk = ExtrasInk.OBSIDIAN;
        ink.words(c, ink.heavy, l.chip, x + chipW / 2f, cy, u * 0.34f, 0.12f, 0f, chipInk, 0);
        x += chipW + u * 0.25f;
        x += ink.words(c, ink.heavy, l.agg, x, cy, u * 0.56f, 0f, 0f, inkC, -1) + u * 0.25f;
        ink.words(c, ink.semi, "· " + l.note, x, cy, u * 0.36f, 0f, w - x - u * 0.3f, dim, -1);
        if (!two) return;
        // the line between, then the first leg's score (or who is ahead on away goals)
        float r2 = hh - u * 0.04f - r1, cy2 = r1 + r2 / 2f;
        ink.fill.setColor(ExtrasInk.withAlpha(dim, 0.35f));
        c.drawRect(u * 0.25f, r1 - Math.max(1f, u * 0.015f), w - u * 0.3f, r1 + Math.max(1f, u * 0.015f), ink.fill);
        float cd = r2 * 0.6f;
        x = u * 0.25f;
        if (l.awayGoals) {
            ink.fill.setColor(0xFFE69A3C);
            ink.r.set(x, cy2 - r2 * 0.36f, w - u * 0.3f, cy2 + r2 * 0.36f);
            c.drawRoundRect(ink.r, u * 0.06f, u * 0.06f, ink.fill);
            ink.crest(c, data.crest, data.colour, x + r2 * 0.3f + cd / 2f - r2 * 0.1f, cy2, cd);
            ink.words(c, ink.semi, l.second, x + r2 * 0.3f + cd + r2 * 0.05f, cy2, r2 * 0.46f, 0f, w - x - cd - u * 0.6f, 0xFF2A1A06, -1);
            return;
        }
        x += ink.words(c, ink.semi, "1st leg", x, cy2, r2 * 0.44f, 0f, 0f, dim, -1) + r2 * 0.3f;
        ink.crest(c, data.crest, data.colour, x + cd / 2f, cy2, cd);
        x += cd + r2 * 0.2f;
        ink.words(c, ink.semi, l.second, x, cy2, r2 * 0.48f, 0f, w - x - u * 0.3f, inkC, -1);
    }
}
