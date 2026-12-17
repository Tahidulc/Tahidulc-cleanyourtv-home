package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * What the stacked boards share (StackedBoard's layout: Holographic Cyber Glass, Swiss Minimalist, Sky Sports Studio, TNT
 * Sports Primetime, Apple tvOS Liquid Glass, Official Broadcast Satin): the competition's header (its icon, its name in
 * capitals), a row a club (a large crest cut to the row, its code with its red cards, a hairline, the score in its column),
 * the clock in a tab docked under the rows at the bottom left (the minutes added in a red tag, before kick-off Homefield's
 * mark and the countdown). Each look gives its colours and draws its own grounds.
 *
 * <p>Laid out from the width and height it is drawn at (the menu's Width and Height), never stretched; its words set
 * smaller to fit (StackedBoard.fit). Its grounds are opaque and drawn once into bitmaps (under the crests, and over them
 * where the look has a finish) for its size and colours, made again only when one of those changes; a frame draws the
 * bitmaps, the crests, the logo and the words, and makes nothing.
 */
abstract class StackedPainter {
    static final int WHITE = 0xFFFFFFFF, RED = AddedTime.RED;

    final CompBug c;
    /** The room kept round it (its shadow's), and its corners' radius, as shares of its height. */
    final float edge, round;
    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            img = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), layer = new Paint(Paint.FILTER_BITMAP_FLAG);
    final RectF r = new RectF();
    /** Its outline, a path to draw with, and each row's panel (its crest is kept to it). */
    final Path outline = new Path(), path = new Path();
    final Path[] rows = {new Path(), new Path()};
    /** Its layers as last drawn (under the crests, over them) and what they were drawn for. */
    private Bitmap under, over;
    private int keyW = -1, keyH = -1, keyHead, keyHome, keyAway;
    private float keyTab = -1;
    /** Times its layers were drawn (tests: a clock's tick draws none). */
    int builds;
    private StackedBoard.Geo g;
    private float geoW = -1, geoH = -1;
    /** This frame's colours: the header's, each row's ground, each side's kit. */
    int head, homeTint, awayTint, homeKit, awayKit;

    StackedPainter(CompBug c, float edge, float round) {
        this.c = c;
        this.edge = edge;
        this.round = round;
        line.setStyle(Paint.Style.STROKE);
    }

    // ---- the look's own ---------------------------------------------------------------------------------------------

    /** Its face, the weight of its codes and header, and their letter spacing (em). */
    Typeface face() {
        return CompBug.outfit();
    }

    String weight() {
        return CompBug.W900;
    }

    float codeEm() {
        return 0.04f;
    }

    float headEm() {
        return 0.06f;
    }

    /** A row's ground for a kit's body. */
    abstract int tint(int kit);

    /** The words' colours: the header's, a row's code and score (its ground, its kit), the clock's tab's. */
    int headInk(int head) {
        return StackedBoard.inkOn(head, TextInk.MIN);
    }

    int codeInk(int tint, int kit) {
        return StackedBoard.inkOn(tint, StackedBoard.LARGE);
    }

    int scoreInk(int tint, int kit) {
        return codeInk(tint, kit);
    }

    int tabInk() {
        return WHITE;
    }

    /** The dark shadow under white words (0: none). */
    int shadow() {
        return 0x99000000;
    }

    /** How big a crest is, as a share of its row's height (over one: cut at its top and foot). */
    float crest() {
        return 1.22f;
    }

    /** The panels' grounds under the crests (opaque), drawn once for a size and colours; the panel paths made (shape). */
    abstract void under(Canvas cv, float w, float h, StackedBoard.Geo g, float tabW);

    /** Its finish over the crests (none: no layer for it). */
    boolean finish() {
        return false;
    }

    void over(Canvas cv, float w, float h, StackedBoard.Geo g, float tabW) {
    }

    /** A row's panel {left, top, right, foot}: the row as laid out, a look with apart rows inside it. */
    void panel(StackedBoard.Geo g, int side, float[] out) {
        out[0] = g.l;
        out[1] = g.rowTop(side);
        out[2] = g.r;
        out[3] = g.rowFoot(side);
    }

    /** A row's panel's corners' radius (0: square, the outline's corners only). */
    float panelRadius(StackedBoard.Geo g) {
        return 0f;
    }

    // ---- width ------------------------------------------------------------------------------------------------------

    /** Its blocks for a board h high (CompBug.segs): the crest section (it opens out of it), then the rest; their sum its natural width. */
    float[] segs(CompBug.Data d, float h) {
        Typeface f = face();
        String wt = weight();
        float code = Math.max(c.measure("WWW", 100f, f, wt, codeEm()), Math.max(c.measure(d.home, 100f, f, wt, codeEm()),
                c.measure(d.away, 100f, f, wt, codeEm())));
        float name = c.measure(CompBug.title(d.comp), 100f, f, wt, headEm());
        float w = StackedBoard.natural(h, edge, code / 100f, name / 100f);
        StackedBoard.Geo at = StackedBoard.geo(w, h, edge, round);
        float first = Math.min(w, at.crestR);
        return new float[]{first, w - first};
    }

    private StackedBoard.Geo geo(float w, float h) {
        if (g == null || geoW != w || geoH != h) {
            g = StackedBoard.geo(w, h, edge, round);
            geoW = w;
            geoH = h;
        }
        return g;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    private final float[] box = new float[4];

    void draw(Canvas cv, CompBug.Data d, float w, float h, String[] sc) {
        StackedBoard.Geo g = geo(w, h);
        head = StackedBoard.headGround(KitBoards.skyColour(d.compKind, d.compSlug, d.comp));
        homeKit = 0xFF000000 | c.kitOf(d, true).body;
        awayKit = 0xFF000000 | c.kitOf(d, false).body;
        homeTint = tint(homeKit);
        awayTint = tint(awayKit);
        // the clock's tab: as wide as what it says (its words set smaller where it would be wider than it may be)
        String clk = KitBoards.clockText(d);
        float cs = g.clockSize, content = tabContent(d, clk, cs);
        float most = g.tabMost - g.tabH * 0.7f;
        if (content > most && content > 0f) {
            cs = StackedBoard.fit(cs, content, most);
            content = tabContent(d, clk, cs);
        }
        float tabW = StackedBoard.tabWidth(g, content);
        layers(w, h, g, tabW);
        cv.drawBitmap(under, 0, 0, layer);
        for (int side = 1; side <= 2; side++) crest(cv, g, side == 1 ? d.homeCrest : d.awayCrest, side);
        if (over != null) cv.drawBitmap(over, 0, 0, layer);
        int sh = shadow();
        float sr = Math.max(1f, h * 0.012f), sy = h * 0.006f;
        try {
            int hi = headInk(head);
            shade(sh, hi, sr, sy);
            header(cv, d, g, hi);
            for (int side = 1; side <= 2; side++) {
                int tint = side == 1 ? homeTint : awayTint, kit = side == 1 ? homeKit : awayKit;
                int ci = codeInk(tint, kit), si = scoreInk(tint, kit);
                shade(sh, ci, sr, sy);
                row(cv, d, g, side, sc, ci, si);
            }
            if (sc == null && !d.preOn && !d.figuresAway && d.score != null && !d.score.isEmpty() && !d.score.equals(clk)) {
                int si = scoreInk(homeTint, homeKit);
                shade(sh, si, sr, sy);
                c.lwords(cv, d.score, g.scoreCx, (g.headB + g.row2B) / 2f, g.scoreSize * 0.6f, (g.r - g.ruleX) * 0.85f, si, face(), 0,
                        weight(), 0.02f);
            }
            shade(sh, tabInk(), sr, sy);
            tab(cv, d, g, clk, cs, tabW);
        } finally {
            c.textShadow(0f, 0f, 0f, 0);
        }
    }

    /** The shadow under the words next: the look's, under light words only. */
    private void shade(int sh, int ink, float radius, float dy) {
        if (sh != 0 && BoardColours.luminance(ink) > 0.5) c.textShadow(radius, 0f, dy, sh);
        else c.textShadow(0f, 0f, 0f, 0);
    }

    /** The header: the competition's icon at the left (in its words' colour), its name in capitals after it (set smaller to fit). */
    private void header(Canvas cv, CompBug.Data d, StackedBoard.Geo g, int ink) {
        float cy = (g.t + g.headB) / 2f, lx = g.l + g.headH * 0.3f + g.logoH * 0.6f;
        c.compMark(cv, d, lx, cy, g.logoH, g.logoH * 1.6f, 1f, ink);
        String name = CompBug.title(d.comp);
        float x = lx + g.logoH * 0.7f + g.headH * 0.2f;
        c.lwords(cv, name, x, cy, g.headSize, g.r - g.headH * 0.4f - x, ink, face(), -1, weight(), headEm());
    }

    /** A club's row: its code (its red cards beside it: RedCards), the score in its column. */
    private void row(Canvas cv, CompBug.Data d, StackedBoard.Geo g, int side, String[] sc, int codeInk, int scoreInk) {
        float cy = (g.rowTop(side) + g.rowFoot(side)) / 2f;
        c.lname(cv, d, side, 1, side == 1 ? d.home : d.away, g.codeL, cy, g.codeSize, g.codeR - g.codeL, codeInk, face(), -1, weight(), codeEm());
        if (sc == null || d.figuresAway) return;
        float wide = c.measure("0", g.scoreSize, face(), weight(), 0f);
        for (String s : sc) wide = Math.max(wide, c.measure(s, g.scoreSize, face(), weight(), 0f));
        float size = StackedBoard.fit(g.scoreSize, wide, (g.r - g.ruleX) * 0.8f);
        c.weight(weight());
        c.scoreOne(cv, d, sc[side - 1], side, g.scoreCx, cy, size, scoreInk, face());
        c.weight(CompBug.W760);
    }

    /** A crest large in its section, a little cut at its top and foot, kept to its row's panel; a faint ring where there is none yet. */
    private void crest(Canvas cv, StackedBoard.Geo g, Bitmap b, int side) {
        panel(g, side, box);
        float top = box[1], foot = box[3], cx = (box[0] + g.crestR) / 2f, cy = (top + foot) / 2f;
        if (b == null || b.isRecycled() || b.getWidth() < 1 || b.getHeight() < 1) {
            line.setShader(null);
            line.setColor(0x40FFFFFF);
            line.setStrokeWidth(g.hair);
            cv.drawCircle(cx, cy, g.rowH * 0.3f, line);
            return;
        }
        float s = g.rowH * crest(), k = Math.min(s / b.getWidth(), s / b.getHeight()), bw = b.getWidth() * k, bh = b.getHeight() * k;
        r.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f);
        cv.save();
        if (panelRadius(g) > 0f) cv.clipPath(rows[side - 1]);
        cv.clipRect(box[0], top, g.crestR, foot);
        cv.drawBitmap(b, null, r, img);
        cv.restore();
    }

    private float wm(String s, float size, float em) {
        return face() == CompBug.outfit() ? c.lwm(s, size, em) : c.measure(s, size, face(), CompBug.W800, em);
    }

    /** The clock tab's words' width at size: the clock (its widest sample), its extra-time half or the time before kick-off, the minutes' tag. */
    private float tabContent(CompBug.Data d, String clk, float size) {
        if (d.preOn) {
            float words = d.pre == null || d.pre.isEmpty() ? 0f : wm(d.pre, size * 0.6f, 0.08f) + size * 0.35f;
            return size * 1.05f + size * 0.35f + words + wm(KitBoards.sampleOf(d), size, 0.02f);
        }
        float w = wm(KitBoards.sample(clk), size, 0.02f);
        if (CompBug.extraTime(d)) w += wm(d.et, size * 0.6f, 0.1f) + size * 0.35f;
        if (d.added != null && !d.added.isEmpty()) w += size * 0.35f + tagW(d.added, size);
        return w;
    }

    private float tagW(String added, float size) {
        return wm(added, size * 0.78f, 0.02f) + size * 0.5f;
    }

    /** The clock's tab's words, from its left: before kick-off Homefield's mark, its words and the countdown; else the clock and its tag. */
    private void tab(Canvas cv, CompBug.Data d, StackedBoard.Geo g, String clk, float size, float tabW) {
        float cy = (g.row2B + g.b) / 2f, x = g.l + g.tabH * 0.35f, right = g.l + tabW - g.tabH * 0.35f;
        int ink = tabInk();
        Typeface f = face();
        if (d.preOn) {
            float ms = size * 1.05f;
            fill.setShader(null);
            PreStrip.mark(cv, fill, path, x, cy - ms / 2f, ms, 1f);
            x += ms + size * 0.35f;
            if (d.pre != null && !d.pre.isEmpty()) {
                float pw = wm(d.pre, size * 0.6f, 0.08f);
                c.lwords(cv, d.pre, x, cy, size * 0.6f, pw + 1f, BoardColours.mix(ink, 0xFF8A9BB5, 0.35f), f, -1, CompBug.W800, 0.08f);
                x += pw + size * 0.35f;
            }
            c.lwords(cv, clk, x, cy, size, Math.max(1f, right - x), CompBug.faded(ink, d.prePulse), f, -1, CompBug.W800, 0.02f);
            return;
        }
        if (clk.isEmpty()) return;
        if (CompBug.extraTime(d)) {
            float ew = wm(d.et, size * 0.6f, 0.1f);
            c.lwords(cv, d.et, x, cy, size * 0.6f, ew + 1f, TwoLegs.AMBER, f, -1, CompBug.W800, 0.1f);
            x += ew + size * 0.35f;
        }
        boolean added = d.added != null && !d.added.isEmpty();
        float tw = added ? tagW(d.added, size) : 0f;
        float cw = Math.min(wm(clk, size, 0.02f), Math.max(1f, right - x - (added ? tw + size * 0.35f : 0f)));
        c.lwords(cv, clk, x, cy, size, cw + 1f, ink, f, -1, CompBug.W800, 0.02f);
        if (!added) return;
        float tl = x + cw + size * 0.35f, th = size * 1.1f;
        r.set(tl, cy - th / 2f, tl + tw, cy + th / 2f);
        fill.setShader(null);
        fill.setColor(RED);
        cv.drawRoundRect(r, th * tagRound(), th * tagRound(), fill);
        c.lwords(cv, d.added, tl + tw / 2f, cy, size * 0.78f, tw - size * 0.2f, WHITE, f, 0, CompBug.W900, 0.02f);
    }

    /** The minutes' tag's corners, a share of its height. */
    float tagRound() {
        return 0.22f;
    }

    // ---- the layers, drawn once for a size and colours --------------------------------------------------------------

    private void layers(float w, float h, StackedBoard.Geo g, float tabW) {
        int iw = Math.max(1, (int) Math.ceil(w)), ih = Math.max(1, (int) Math.ceil(h));
        if (under != null && keyW == iw && keyH == ih && keyHead == head && keyHome == homeKit && keyAway == awayKit && keyTab == tabW) return;
        keyW = iw;
        keyH = ih;
        keyHead = head;
        keyHome = homeKit;
        keyAway = awayKit;
        keyTab = tabW;
        builds++;
        // a new size: new pictures (the old let go, never recycled: a frame on its way to the screen may still hold them);
        // the same size: drawn again in place
        if (under == null || under.getWidth() != iw || under.getHeight() != ih) {
            under = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888);
            over = finish() ? Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888) : null;
        } else {
            under.eraseColor(0);
            if (over != null) over.eraseColor(0);
        }
        shape(g, tabW);
        reset();
        under(new Canvas(under), w, h, g, tabW);
        if (over != null) {
            reset();
            over(new Canvas(over), w, h, g, tabW);
        }
        reset();
    }

    private void reset() {
        fill.setShader(null);
        fill.setMaskFilter(null);
        fill.setColor(WHITE);
        line.setShader(null);
        line.setColor(WHITE);
    }

    /** Its outline: the header's top corners round, the rows' foot round at the right, the tab hanging at the left, round at its foot. */
    private void shape(StackedBoard.Geo g, float tabW) {
        float rad = Math.min(g.radius, Math.min(g.headH, (g.r - g.l) / 4f)), tr = Math.min(rad, g.tabH * 0.5f);
        float tx = Math.min(g.r - rad, g.l + tabW), f = Math.min(tr * 0.8f, Math.max(0f, g.r - rad - tx));
        Path p = outline;
        p.reset();
        p.moveTo(g.l, g.t + rad);
        p.quadTo(g.l, g.t, g.l + rad, g.t);
        p.lineTo(g.r - rad, g.t);
        p.quadTo(g.r, g.t, g.r, g.t + rad);
        p.lineTo(g.r, g.row2B - rad);
        p.quadTo(g.r, g.row2B, g.r - rad, g.row2B);
        // the tab joined with a small inside curve, so it reads as one piece with the rows
        p.lineTo(tx + f, g.row2B);
        p.quadTo(tx, g.row2B, tx, g.row2B + f);
        p.lineTo(tx, g.b - tr);
        p.quadTo(tx, g.b, tx - tr, g.b);
        p.lineTo(g.l + tr, g.b);
        p.quadTo(g.l, g.b, g.l, g.b - tr);
        p.close();
        float pr = panelRadius(g);
        for (int side = 1; side <= 2; side++) {
            Path rp = rows[side - 1];
            rp.reset();
            panel(g, side, box);
            r.set(box[0], box[1], box[2], box[3]);
            if (pr > 0f) rp.addRoundRect(r, pr, pr, Path.Direction.CW);
            else rp.addRect(r, Path.Direction.CW);
        }
    }

    // ---- helpers for the looks' layers ------------------------------------------------------------------------------

    /** A soft dark shadow under its outline (blurred here, once), a little below it. */
    void dropShadow(Canvas cv, float h, int colour, float blur, float dy) {
        fill.setShader(null);
        fill.setColor(colour);
        fill.setMaskFilter(new BlurMaskFilter(Math.max(1f, h * blur), BlurMaskFilter.Blur.NORMAL));
        cv.save();
        cv.translate(0, h * dy);
        cv.drawPath(outline, fill);
        cv.restore();
        fill.setMaskFilter(null);
    }

    /** fill set to a fall from top to foot, from a to b (opaque: its own alpha). */
    void fall(float top, float foot, int a, int b) {
        fill.setColor(WHITE);
        fill.setShader(new LinearGradient(0, top, 0, foot, a, b, Shader.TileMode.CLAMP));
    }

    /** fill set to a fall across, from a at x0 to b at x1. */
    void across(float x0, float x1, int a, int b) {
        fill.setColor(WHITE);
        fill.setShader(new LinearGradient(x0, 0, x1, 0, a, b, Shader.TileMode.CLAMP));
    }

    /** fill one colour. */
    void solid(int colour) {
        fill.setShader(null);
        fill.setColor(colour);
    }

    /** A crisp one-pixel line down at x (on the pixel grid), from top to foot. */
    void hairDown(Canvas cv, float x, float top, float foot, int colour) {
        solid(colour);
        float px = (float) Math.floor(x);
        cv.drawRect(px, top, px + 1f, foot, fill);
    }

    /** A crisp one-pixel line across at y (on the pixel grid), from x0 to x1. */
    void hairAcross(Canvas cv, float y, float x0, float x1, int colour) {
        solid(colour);
        float py = (float) Math.floor(y);
        cv.drawRect(x0, py, x1, py + 1f, fill);
    }
}
