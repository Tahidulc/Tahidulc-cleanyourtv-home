package com.gathin.broadcast;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;

/**
 * Official Broadcast Satin (CompBug.Kind.BROADCAST_SATIN), laid out by StackedBoard (StackedPainter): an authoritative,
 * high-contrast league look. The header in the competition's colour with a satin fall (the Premier League's Sky blue); a
 * row a club in its kit's own colour, a faint satin sheen from top to foot; a crisp white rule before the score; heavy
 * white words, dark on a very light kit (StackedBoard.inkOn at 3 to 1); the clock's tab matte black; all of it framed by
 * a sharp one-pixel metallic silver-white line. Opaque, drawn once for its size and colours.
 */
final class SatinBoard extends StackedPainter {
    static final int BLACK = 0xFF0A0A0B;
    static final float EDGE = 0.03f, ROUND = 0.03f;
    private static final int[] SILVER = {0xFFF6F8FB, 0xFFB4BBC6, 0xFFEEF1F5, 0xFF9EA6B2};
    private final int[] satin = new int[3];
    private static final float[] SATIN_AT = {0f, 0.45f, 1f};

    SatinBoard(CompBug c) {
        super(c, EDGE, ROUND);
    }

    @Override int tint(int kit) {
        return 0xFF000000 | kit;
    }

    @Override int headInk(int head) {
        return WHITE;
    }

    @Override int shadow() {
        return 0x73000000;
    }

    @Override void under(Canvas cv, float w, float h, StackedBoard.Geo g, float tabW) {
        dropShadow(cv, h, 0x80000000, 0.022f, 0.01f);
        solid(BLACK);
        cv.drawPath(outline, fill);
        cv.save();
        cv.clipPath(outline);
        // the header: a satin fall in the competition's colour
        satin[0] = CompBug.lighter(head, 0.16f);
        satin[1] = head;
        satin[2] = CompBug.darker(head, 0.2f);
        fill.setColor(WHITE);
        fill.setShader(new LinearGradient(0, g.t, 0, g.headB, satin, SATIN_AT, Shader.TileMode.CLAMP));
        cv.drawRect(g.l, g.t, g.r, g.headB, fill);
        for (int side = 1; side <= 2; side++) {
            int tint = side == 1 ? homeTint : awayTint;
            float top = g.rowTop(side), foot = g.rowFoot(side);
            fall(top, foot, CompBug.lighter(tint, 0.07f), CompBug.darker(tint, 0.08f));
            cv.drawRect(g.l, top, g.r, foot, fill);
            int ink = codeInk(tint, tint);
            hairDown(cv, g.ruleX, top + g.rowH * 0.16f, foot - g.rowH * 0.16f, ink == WHITE ? 0xF2FFFFFF : 0x990B1020);
        }
        hairAcross(cv, g.row1B, g.l, g.r, 0x4D000000);
        hairAcross(cv, g.headB, g.l, g.r, 0x66000000);
        solid(BLACK);
        cv.drawRect(g.l, g.row2B, g.l + tabW, g.b, fill);
        hairAcross(cv, g.row2B, g.l, g.l + tabW, 0x8CC9CED6);
        cv.restore();
        // the frame: a sharp one-pixel metallic silver-white line
        line.setColor(WHITE);
        line.setShader(new LinearGradient(g.l, g.t, g.r, g.b, SILVER, null, Shader.TileMode.CLAMP));
        line.setStrokeWidth(1f);
        cv.drawPath(outline, line);
        line.setShader(null);
    }
}
