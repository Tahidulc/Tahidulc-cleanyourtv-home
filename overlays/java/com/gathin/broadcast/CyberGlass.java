package com.gathin.broadcast;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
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
final class CyberGlass extends StackedPainter {
    /** The opaque frosted ground's top and foot. */
    static final int BASE_TOP = 0xFF151B2B, BASE_FOOT = 0xFF070A12;
    /** The room kept round it for its shadow, and its corners' radius, as shares of its height. */
    static final float EDGE = 0.045f, ROUND = 0.075f;

    CyberGlass(CompBug c) {
        super(c, EDGE, ROUND);
    }

    @Override int tint(int kit) {
        return StackedBoard.glassTint(kit);
    }

    @Override int codeInk(int tint, int kit) {
        return WHITE;
    }

    @Override int headInk(int head) {
        return WHITE;
    }

    @Override boolean finish() {
        return true;
    }

    @Override void under(Canvas cv, float w, float h, StackedBoard.Geo g, float tabW) {
        drawUnder(cv, h, g, head, homeTint, awayTint, tabW);
    }

    @Override void over(Canvas cv, float w, float h, StackedBoard.Geo g, float tabW) {
        drawOver(cv, w, h, g);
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
