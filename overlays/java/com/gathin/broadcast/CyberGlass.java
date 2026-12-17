package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Holographic Cyber Glass (CompBug.Kind.CYBER_GLASS), laid out by StackedBoard: the competition's header (its icon, its
 * name in capitals, in its colour as the Sky boards have it: the Premier League in Sky's blue), a row a club in glass
 * tinted by the kit it wears (TilesBoard's kits, taken only as deep as white words need: StackedBoard.glassTint) with a
 * large crest cut to the row, its code, a glowing hairline and the score, the clock in a tab docked under the rows at
 * the bottom left (the minutes added in a red tag in it, before kick-off Homefield's mark and the countdown).
 *
 * <p>The ground is opaque (a dark frosted under-layer, so nothing of a broadcaster's own board shows through) and the glass
 * is faked over it: a gloss in each row, a diagonal light over the top half, a prismatic sheen along the rim, fine
 * scanlines and an iridescent bevel, with a soft shadow under it all. None of it is blurred live: those layers are drawn
 * once into two bitmaps (under the crests, over them) for the board's size and colours, made again only when one of
 * those changes; a frame draws the two bitmaps, the crests, the logo and the words, and makes nothing.
 */
final class CyberGlass {
    /** The opaque frosted ground's top and foot. */
    static final int BASE_TOP = 0xFF151B2B, BASE_FOOT = 0xFF070A12;
    /** The room kept round it for its shadow, and its corners' radius, as shares of its height. */
    static final float EDGE = 0.045f, ROUND = 0.075f;
    private static final int WHITE = 0xFFFFFFFF, RED = AddedTime.RED;

    private final CompBug c;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            img = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), layer = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private final Path outline = new Path(), path = new Path();
    /** The glass's layers as last drawn (under the crests, over them) and what they were drawn for. */
    private Bitmap under, over;
    private int keyW = -1, keyH = -1, keyHead, keyHome, keyAway;
    private float keyTab = -1;
    /** Times a layer was drawn (tests: a clock's tick draws none). */
    int builds;
    private StackedBoard.Geo g;
    private float geoW = -1, geoH = -1;

    CyberGlass(CompBug c) {
        this.c = c;
        line.setStyle(Paint.Style.STROKE);
    }

    // ---- width ------------------------------------------------------------------------------------------------------

    /** Its blocks for a board h high (CompBug.segs): the crest section (it opens out of it), then the rest; their sum its natural width. */
    float[] segs(CompBug.Data d, float h) {
        float code = Math.max(c.measure("WWW", 100f, CompBug.outfit(), CompBug.W900, 0.04f),
                Math.max(c.measure(d.home, 100f, CompBug.outfit(), CompBug.W900, 0.04f), c.measure(d.away, 100f, CompBug.outfit(), CompBug.W900, 0.04f)));
        float name = c.measure(CompBug.title(d.comp), 100f, CompBug.outfit(), CompBug.W900, 0.06f);
        float w = StackedBoard.natural(h, EDGE, code / 100f, name / 100f);
        StackedBoard.Geo at = StackedBoard.geo(w, h, EDGE, ROUND);
        float first = Math.min(w, at.crestR);
        return new float[]{first, w - first};
    }

    private StackedBoard.Geo geo(float w, float h) {
        if (g == null || geoW != w || geoH != h) {
            g = StackedBoard.geo(w, h, EDGE, ROUND);
            geoW = w;
            geoH = h;
        }
        return g;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    void draw(Canvas cv, CompBug.Data d, float w, float h, String[] sc) {
        StackedBoard.Geo g = geo(w, h);
        int head = KitBoards.skyColour(d.compKind, d.compSlug, d.comp);
        int home = StackedBoard.glassTint(c.kitOf(d, true).body), away = StackedBoard.glassTint(c.kitOf(d, false).body);
        // the clock's tab: as wide as what it says (its words set smaller where it would be wider than it may be)
        String clk = KitBoards.clockText(d);
        float cs = g.clockSize, content = tabContent(d, clk, cs);
        float most = g.tabMost - g.tabH * 0.7f;
        if (content > most && content > 0f) {
            cs = StackedBoard.fit(cs, content, most);
            content = tabContent(d, clk, cs);
        }
        float tabW = StackedBoard.tabWidth(g, content);
        layers(w, h, g, head, home, away, tabW);
        cv.drawBitmap(under, 0, 0, layer);
        for (int side = 1; side <= 2; side++) crest(cv, g, side == 1 ? d.homeCrest : d.awayCrest, side);
        cv.drawBitmap(over, 0, 0, layer);
        // the words, crisp white with a soft dark shadow under them
        c.textShadow(Math.max(1f, h * 0.012f), 0f, h * 0.006f, 0x99000000);
        try {
            header(cv, d, g);
            for (int side = 1; side <= 2; side++) row(cv, d, g, side, sc);
            if (sc == null && !d.preOn && !d.figuresAway && d.score != null && !d.score.isEmpty() && !d.score.equals(clk)) {
                c.lwords(cv, d.score, g.scoreCx, (g.headB + g.row2B) / 2f, g.scoreSize * 0.6f, (g.r - g.ruleX) * 0.85f, WHITE,
                        CompBug.outfit(), 0, CompBug.W900, 0.02f);
            }
            tab(cv, d, g, clk, cs, tabW);
        } finally {
            c.textShadow(0f, 0f, 0f, 0);
        }
    }

    /** The header: the competition's icon at the left, its name in capitals after it (set smaller to fit). */
    private void header(Canvas cv, CompBug.Data d, StackedBoard.Geo g) {
        float cy = (g.t + g.headB) / 2f, lx = g.l + g.headH * 0.3f + g.logoH * 0.6f;
        c.compMark(cv, d, lx, cy, g.logoH, g.logoH * 1.6f, 1f);
        String name = CompBug.title(d.comp);
        float x = lx + g.logoH * 0.7f + g.headH * 0.2f;
        c.lwords(cv, name, x, cy, g.headSize, g.r - g.headH * 0.4f - x, WHITE, CompBug.outfit(), -1, CompBug.W900, 0.06f);
    }

    /** A club's row: its code (its red cards beside it: RedCards), the score in its column. */
    private void row(Canvas cv, CompBug.Data d, StackedBoard.Geo g, int side, String[] sc) {
        float cy = (g.rowTop(side) + g.rowFoot(side)) / 2f;
        c.lname(cv, d, side, 1, side == 1 ? d.home : d.away, g.codeL, cy, g.codeSize, g.codeR - g.codeL, WHITE, CompBug.outfit(), -1,
                CompBug.W900, 0.04f);
        if (sc == null || d.figuresAway) return;
        float size = StackedBoard.fit(g.scoreSize, c.numWm(d, g.scoreSize), (g.r - g.ruleX) * 0.8f);
        c.weight(CompBug.W900);
        c.scoreOne(cv, d, sc[side - 1], side, g.scoreCx, cy, size, WHITE, CompBug.outfit());
        c.weight(CompBug.W760);
    }

    /** A crest large in its section, a little cut at its top and foot, kept to the row; a faint ring where there is none yet. */
    private void crest(Canvas cv, StackedBoard.Geo g, Bitmap b, int side) {
        float top = g.rowTop(side), foot = g.rowFoot(side), cx = (g.l + g.crestR) / 2f, cy = (top + foot) / 2f;
        if (b == null || b.isRecycled() || b.getWidth() < 1 || b.getHeight() < 1) {
            line.setShader(null);
            line.setColor(0x40FFFFFF);
            line.setStrokeWidth(g.hair);
            cv.drawCircle(cx, cy, g.rowH * 0.3f, line);
            return;
        }
        float s = g.rowH * 1.22f, k = Math.min(s / b.getWidth(), s / b.getHeight()), bw = b.getWidth() * k, bh = b.getHeight() * k;
        r.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f);
        cv.save();
        cv.clipRect(g.l, top, g.crestR, foot);
        cv.drawBitmap(b, null, r, img);
        cv.restore();
    }

    /** The clock tab's words' width at size: the clock (its widest sample), its extra-time half or the time before kick-off, the minutes' tag. */
    private float tabContent(CompBug.Data d, String clk, float size) {
        if (d.preOn) {
            float words = d.pre == null || d.pre.isEmpty() ? 0f : c.lwm(d.pre, size * 0.6f, 0.08f) + size * 0.35f;
            return size * 1.05f + size * 0.35f + words + c.lwm(KitBoards.sampleOf(d), size, 0.02f);
        }
        float w = c.lwm(KitBoards.sample(clk), size, 0.02f);
        if (CompBug.extraTime(d)) w += c.lwm(d.et, size * 0.6f, 0.1f) + size * 0.35f;
        if (d.added != null && !d.added.isEmpty()) w += size * 0.35f + tagW(d.added, size);
        return w;
    }

    private float tagW(String added, float size) {
        return c.lwm(added, size * 0.78f, 0.02f) + size * 0.5f;
    }

    /** The clock's tab's words, from its left: before kick-off Homefield's mark, its words and the countdown; else the clock and its tag. */
    private void tab(Canvas cv, CompBug.Data d, StackedBoard.Geo g, String clk, float size, float tabW) {
        float cy = (g.row2B + g.b) / 2f, x = g.l + g.tabH * 0.35f, right = g.l + tabW - g.tabH * 0.35f;
        if (d.preOn) {
            float ms = size * 1.05f;
            fill.setShader(null);
            PreStrip.mark(cv, fill, path, x, cy - ms / 2f, ms, 1f);
            x += ms + size * 0.35f;
            if (d.pre != null && !d.pre.isEmpty()) {
                float pw = c.lwm(d.pre, size * 0.6f, 0.08f);
                c.lwords(cv, d.pre, x, cy, size * 0.6f, pw + 1f, 0xFFD6E2F2, CompBug.outfit(), -1, CompBug.W800, 0.08f);
                x += pw + size * 0.35f;
            }
            c.lwords(cv, clk, x, cy, size, Math.max(1f, right - x), CompBug.faded(WHITE, d.prePulse), CompBug.outfit(), -1, CompBug.W800, 0.02f);
            return;
        }
        if (clk.isEmpty()) return;
        if (CompBug.extraTime(d)) {
            float ew = c.lwm(d.et, size * 0.6f, 0.1f);
            c.lwords(cv, d.et, x, cy, size * 0.6f, ew + 1f, TwoLegs.AMBER, CompBug.outfit(), -1, CompBug.W800, 0.1f);
            x += ew + size * 0.35f;
        }
        boolean added = d.added != null && !d.added.isEmpty();
        float tw = added ? tagW(d.added, size) : 0f;
        float cw = Math.min(c.lwm(clk, size, 0.02f), Math.max(1f, right - x - (added ? tw + size * 0.35f : 0f)));
        c.lwords(cv, clk, x, cy, size, cw + 1f, WHITE, CompBug.outfit(), -1, CompBug.W800, 0.02f);
        if (!added) return;
        float tl = x + cw + size * 0.35f, th = size * 1.1f;
        r.set(tl, cy - th / 2f, tl + tw, cy + th / 2f);
        fill.setShader(null);
        fill.setColor(RED);
        cv.drawRoundRect(r, th * 0.22f, th * 0.22f, fill);
        c.lwords(cv, d.added, tl + tw / 2f, cy, size * 0.78f, tw - size * 0.2f, WHITE, CompBug.outfit(), 0, CompBug.W900, 0.02f);
    }

    // ---- the glass's layers, drawn once for a size and colours -----------------------------------------------------------

    private void layers(float w, float h, StackedBoard.Geo g, int head, int home, int away, float tabW) {
        int iw = Math.max(1, (int) Math.ceil(w)), ih = Math.max(1, (int) Math.ceil(h));
        if (under != null && keyW == iw && keyH == ih && keyHead == head && keyHome == home && keyAway == away && keyTab == tabW) return;
        keyW = iw;
        keyH = ih;
        keyHead = head;
        keyHome = home;
        keyAway = away;
        keyTab = tabW;
        builds++;
        // a new size: new pictures (the old let go, never recycled: a frame on its way to the screen may still hold them);
        // the same size: drawn again in place
        if (under == null || under.getWidth() != iw || under.getHeight() != ih) {
            under = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888);
            over = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888);
        } else {
            under.eraseColor(0);
            over.eraseColor(0);
        }
        shape(g, tabW);
        drawUnder(new Canvas(under), h, g, head, home, away, tabW);
        drawOver(new Canvas(over), w, h, g);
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
    }

    private void drawUnder(Canvas cv, float h, StackedBoard.Geo g, int head, int home, int away, float tabW) {
        // a soft dark shadow under it (blurred here, once)
        fill.setShader(null);
        fill.setColor(0xA6000000);
        fill.setMaskFilter(new BlurMaskFilter(Math.max(1f, h * 0.03f), BlurMaskFilter.Blur.NORMAL));
        cv.save();
        cv.translate(0, h * 0.014f);
        cv.drawPath(outline, fill);
        cv.restore();
        fill.setMaskFilter(null);
        // the opaque frosted ground
        fill.setColor(0xFFFFFFFF);
        fill.setShader(new LinearGradient(0, g.t, 0, g.b, BASE_TOP, BASE_FOOT, Shader.TileMode.CLAMP));
        cv.drawPath(outline, fill);
        cv.save();
        cv.clipPath(outline);
        // the header in the competition's colour, lit from its top
        int[] sh = KitBoards.skyShades(head);
        fill.setColor(0xFFFFFFFF);
        fill.setShader(new LinearGradient(0, g.t, 0, g.headB, BoardColours.mix(sh[0], WHITE, 0.1f), BoardColours.mix(sh[1], 0xFF000000, 0.2f),
                Shader.TileMode.CLAMP));
        cv.drawRect(g.l, g.t, g.r, g.headB, fill);
        // each row a gloss of its kit's glass: lighter at its top, its colour, deep at its foot
        for (int side = 1; side <= 2; side++) {
            int tint = side == 1 ? home : away;
            float top = g.rowTop(side), foot = g.rowFoot(side);
            fill.setColor(0xFFFFFFFF);
            fill.setShader(new LinearGradient(0, top, 0, foot, new int[]{BoardColours.mix(tint, WHITE, 0.26f), tint,
                    BoardColours.mix(tint, BASE_FOOT, 0.4f)}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(g.l, top, g.r, foot, fill);
            // the crest section lit a little from the left, the score's column a little deeper (its figures stand out)
            fill.setColor(0xFFFFFFFF);
            fill.setShader(new LinearGradient(g.l, 0, g.crestR, 0, 0x1FFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            cv.drawRect(g.l, top, g.crestR, foot, fill);
            fill.setShader(null);
            fill.setColor(0x33000000);
            cv.drawRect(g.ruleX, top, g.r, foot, fill);
        }
        // the clock's tab: the dark glass touched with the header's colour
        fill.setColor(0xFFFFFFFF);
        fill.setShader(new LinearGradient(0, g.row2B, 0, g.b, BoardColours.mix(BASE_TOP, head, 0.28f), BASE_FOOT, Shader.TileMode.CLAMP));
        cv.drawRect(g.l, g.row2B, g.l + tabW, g.b, fill);
        fill.setShader(null);
        // the seams: dark under the header, a faint light line between the rows and over the tab
        fill.setColor(0x73000000);
        cv.drawRect(g.l, g.headB - g.hair, g.r, g.headB, fill);
        fill.setColor(0x2EFFFFFF);
        cv.drawRect(g.l, g.row1B - g.hair / 2f, g.r, g.row1B + g.hair / 2f, fill);
        fill.setColor(0x59000000);
        cv.drawRect(g.l, g.row2B, g.l + tabW, g.row2B + g.hair, fill);
        // the glowing hairline before each score: a soft cyan glow, then its crisp core, both fading at their ends
        for (int side = 1; side <= 2; side++) {
            float top = g.rowTop(side) + g.rowH * 0.16f, foot = g.rowFoot(side) - g.rowH * 0.16f;
            fill.setColor(0xFFFFFFFF);
            fill.setShader(new LinearGradient(0, top, 0, foot, new int[]{0x0066E8FF, 0x4D66E8FF, 0x0066E8FF}, null, Shader.TileMode.CLAMP));
            cv.drawRect(g.ruleX - g.hair * 2.5f, top, g.ruleX + g.hair * 2.5f, foot, fill);
            fill.setColor(0xFFFFFFFF);
            fill.setShader(new LinearGradient(0, top, 0, foot, new int[]{0x00E6F8FF, 0xF2E6F8FF, 0x00E6F8FF}, null, Shader.TileMode.CLAMP));
            cv.drawRect(g.ruleX - g.hair / 2f, top, g.ruleX + g.hair / 2f, foot, fill);
        }
        fill.setShader(null);
        cv.restore();
    }

    /** The prismatic colours along its rim and bevel: cyan, violet, silver. */
    private static final int[] RIM = {0x5532E6FF, 0x55A46BFF, 0x55E9EEF6, 0x5532E6FF},
            BEVEL = {0xF0DDF8FF, 0xF07FE7FF, 0xF0CDBEFF, 0xF0F1F4FA, 0xF0A9F0FF};

    private void drawOver(Canvas cv, float w, float h, StackedBoard.Geo g) {
        float bw = Math.max(1f, h * 0.011f), panel = g.row2B - g.t;
        cv.save();
        cv.clipPath(outline);
        // a diagonal light over the top half: strong at the top left, gone along a line falling to the left
        path.reset();
        path.moveTo(g.l, g.t);
        path.lineTo(g.r, g.t);
        path.lineTo(g.r, g.t + panel * 0.16f);
        path.lineTo(g.l, g.t + panel * 0.56f);
        path.close();
        fill.setColor(0xFFFFFFFF);
        fill.setShader(new LinearGradient(g.l, g.t, g.l + (g.r - g.l) * 0.3f, g.t + panel * 0.7f, 0x2EFFFFFF, 0x05FFFFFF, Shader.TileMode.CLAMP));
        cv.drawPath(path, fill);
        // and a faint streak across it
        float sx = g.l + (g.r - g.l) * 0.18f, sw = (g.r - g.l) * 0.07f, lean = panel * 0.55f;
        path.reset();
        path.moveTo(sx, g.t);
        path.lineTo(sx + sw, g.t);
        path.lineTo(sx + sw - lean, g.t + panel * 0.5f);
        path.lineTo(sx - lean, g.t + panel * 0.5f);
        path.close();
        fill.setColor(0xFFFFFFFF);
        fill.setShader(new LinearGradient(0, g.t, 0, g.t + panel * 0.5f, 0x1CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawPath(path, fill);
        // fine scanlines, about 7 % dark
        fill.setShader(null);
        fill.setColor(0x12000000);
        float step = Math.max(2f, h * 0.024f), lh = Math.max(1f, step * 0.42f);
        for (float y = g.t; y < g.b; y += step) cv.drawRect(g.l, y, g.r, y + lh, fill);
        // the prismatic sheen along the rim, inside it
        line.setColor(0xFFFFFFFF);
        line.setShader(new LinearGradient(g.l, g.t, g.r, g.b, RIM, null, Shader.TileMode.CLAMP));
        line.setStrokeWidth(Math.max(2f, h * 0.04f));
        cv.drawPath(outline, line);
        cv.restore();
        // the bevel: a soft cyan glow, then a crisp iridescent silver-cyan line on the edge, a light line inside its top
        line.setShader(null);
        line.setColor(0x2E66E8FF);
        line.setStrokeWidth(bw * 3.5f);
        cv.drawPath(outline, line);
        line.setColor(0xFFFFFFFF);
        line.setShader(new LinearGradient(g.l, g.t, g.r, g.b, BEVEL, null, Shader.TileMode.CLAMP));
        line.setStrokeWidth(bw);
        cv.drawPath(outline, line);
        line.setShader(null);
        float rad = Math.min(g.radius, g.headH);
        fill.setColor(0x4DFFFFFF);
        cv.drawRect(g.l + rad, g.t + bw, g.r - rad, g.t + bw * 1.8f, fill);
    }
}
