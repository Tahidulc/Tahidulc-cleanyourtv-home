package com.gathin.broadcast;

import android.graphics.Canvas;
import android.graphics.Typeface;

/**
 * Swiss Minimalist (CompBug.Kind.SWISS), laid out by StackedBoard (StackedPainter): the International Typographic Style.
 * Flat matte fills only, no gradient, glow, shadow or bevel: the header in the competition's colour (the Premier League's
 * Sky blue), a row a club in its kit's own colour, the clock's tab matte charcoal; crisp one-pixel hairlines between the
 * header, the rows and their columns; a radius of a few pixels; Inter, the neutral grotesque the apps carry, set tight, in
 * white or near-black, whichever reads on its ground at 4.5 to 1 (StackedBoard.inkOn).
 */
final class SwissBoard extends StackedPainter {
    /** The matte charcoal of its ground and its clock's tab. */
    static final int CHARCOAL = 0xFF151618;
    static final float EDGE = 0.012f, ROUND = 0.022f;

    SwissBoard(CompBug c) {
        super(c, EDGE, ROUND);
    }

    @Override Typeface face() {
        return CompBug.inter();
    }

    @Override float codeEm() {
        return -0.01f;
    }

    @Override float headEm() {
        return 0.01f;
    }

    @Override int tint(int kit) {
        return 0xFF000000 | kit;
    }

    @Override int codeInk(int tint, int kit) {
        return StackedBoard.inkOn(tint, TextInk.MIN);
    }

    @Override int shadow() {
        return 0;
    }

    @Override float tagRound() {
        return 0.08f;
    }

    @Override void under(Canvas cv, float w, float h, StackedBoard.Geo g, float tabW) {
        solid(CHARCOAL);
        cv.drawPath(outline, fill);
        cv.save();
        cv.clipPath(outline);
        solid(head);
        cv.drawRect(g.l, g.t, g.r, g.headB, fill);
        for (int side = 1; side <= 2; side++) {
            int tint = side == 1 ? homeTint : awayTint, rule = StackedBoard.inkOn(tint, TextInk.MIN) == TextInk.WHITE ? 0x8CFFFFFF : 0x590B1020;
            float top = g.rowTop(side), foot = g.rowFoot(side);
            solid(tint);
            cv.drawRect(g.l, top, g.r, foot, fill);
            // the grid: the crest's column and the score's, each a hairline
            hairDown(cv, g.crestR, top, foot, rule);
            hairDown(cv, g.ruleX, top + g.rowH * 0.18f, foot - g.rowH * 0.18f, rule);
        }
        solid(CHARCOAL);
        cv.drawRect(g.l, g.row2B, g.l + tabW, g.b, fill);
        // between the header, the rows and the tab: white hairlines
        hairAcross(cv, g.headB, g.l, g.r, 0xE6FFFFFF);
        hairAcross(cv, g.row1B, g.l, g.r, 0xE6FFFFFF);
        hairAcross(cv, g.row2B, g.l, g.l + tabW, 0xE6FFFFFF);
        cv.restore();
    }
}
