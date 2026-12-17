package com.gathin.broadcast;

import android.graphics.Canvas;

/**
 * Sky Sports Studio (CompBug.Kind.SKY_STUDIO), laid out by StackedBoard (StackedPainter): a studio's light board. The
 * header in the competition's colour (the Premier League's Sky blue, the lion in white); a row a club on satin white
 * barely tinted by its kit, a crisp block in the kit's colour behind its crest, its code in that colour (taken darker
 * until it reads on the row at 4.5 to 1), the score in deep navy in a lightly shaded column; the clock's tab deep navy,
 * its words white. Opaque, drawn once for its size and colours.
 */
final class SkyStudioBoard extends StackedPainter {
    /** Its deep navy: the score's figures, the clock's tab. */
    static final int NAVY = 0xFF0B1A3D;
    /** The satin white its rows are made from. */
    static final int SATIN = 0xFFF6F7F9;
    static final float EDGE = 0.035f, ROUND = 0.04f;

    SkyStudioBoard(CompBug c) {
        super(c, EDGE, ROUND);
    }

    /** Pure: a row's satin, barely tinted by the kit. */
    static int satin(int kit) {
        return BoardColours.mix(0xFF000000 | kit, SATIN, 0.9f);
    }

    /** Pure: a code's colour on its satin row: the kit's own, taken darker until it reads at 4.5 to 1. */
    static int codeOn(int kit, int row) {
        return BoardColours.legible(0xFF000000 | kit, row, TextInk.MIN);
    }

    @Override int tint(int kit) {
        return satin(kit);
    }

    @Override int codeInk(int tint, int kit) {
        return codeOn(kit, tint);
    }

    @Override int scoreInk(int tint, int kit) {
        return NAVY;
    }

    @Override int shadow() {
        return 0x59000000;
    }

    @Override void under(Canvas cv, float w, float h, StackedBoard.Geo g, float tabW) {
        dropShadow(cv, h, 0x73000000, 0.025f, 0.012f);
        solid(NAVY);
        cv.drawPath(outline, fill);
        cv.save();
        cv.clipPath(outline);
        // the header: the competition's colour, lit a little from its top
        fall(g.t, g.headB, CompBug.lighter(head, 0.08f), CompBug.darker(head, 0.1f));
        cv.drawRect(g.l, g.t, g.r, g.headB, fill);
        for (int side = 1; side <= 2; side++) {
            int tint = side == 1 ? homeTint : awayTint, kit = side == 1 ? homeKit : awayKit;
            float top = g.rowTop(side), foot = g.rowFoot(side);
            // satin: white at its top, the tint, a touch greyer at its foot
            fall(top, foot, BoardColours.mix(tint, WHITE, 0.6f), BoardColours.mix(tint, 0xFFD9DEE6, 0.45f));
            cv.drawRect(g.l, top, g.r, foot, fill);
            // the kit's block behind the crest
            solid(kit);
            cv.drawRect(g.l, top, g.crestR, foot, fill);
            // the score's column shaded a little, a navy hairline before it
            solid(0x120B1A3D);
            cv.drawRect(g.ruleX, top, g.r, foot, fill);
            hairDown(cv, g.ruleX, top, foot, 0x2E0B1A3D);
        }
        hairAcross(cv, g.row1B, g.l, g.r, 0x260B1A3D);
        hairAcross(cv, g.headB, g.l, g.r, 0x330B1A3D);
        solid(NAVY);
        cv.drawRect(g.l, g.row2B, g.l + tabW, g.b, fill);
        cv.restore();
    }
}
