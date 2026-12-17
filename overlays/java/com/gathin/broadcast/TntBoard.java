package com.gathin.broadcast;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;

/**
 * TNT Sports Primetime (CompBug.Kind.TNT_PRIME), laid out by StackedBoard (StackedPainter): matte obsidian, dark mode.
 * The header in the competition's colour with a matte-satin finish (the Premier League's Sky blue); a row a club in
 * graphite, the kit's own vivid colour behind its crest, falling away across it into the charcoal behind the code and the
 * score; razor-sharp white words with no shadow; a faint white rule before the score; the clock's tab matte obsidian.
 * Opaque, drawn once for its size and colours.
 */
final class TntBoard extends StackedPainter {
    static final int OBSIDIAN = 0xFF0B0C0E, GRAPHITE_TOP = 0xFF23262B, GRAPHITE_FOOT = 0xFF17191D;
    static final float EDGE = 0.03f, ROUND = 0.03f;
    private final int[] fade = new int[3];
    private final float[] stops = new float[3];

    TntBoard(CompBug c) {
        super(c, EDGE, ROUND);
    }

    @Override int tint(int kit) {
        return GRAPHITE_TOP;
    }

    @Override int codeInk(int tint, int kit) {
        return WHITE;
    }

    @Override int headInk(int head) {
        return WHITE;
    }

    @Override int shadow() {
        return 0;
    }

    @Override void under(Canvas cv, float w, float h, StackedBoard.Geo g, float tabW) {
        dropShadow(cv, h, 0x8C000000, 0.022f, 0.01f);
        solid(OBSIDIAN);
        cv.drawPath(outline, fill);
        cv.save();
        cv.clipPath(outline);
        // the header: matte satin, a soft fall and a faint line of light along its top
        fall(g.t, g.headB, CompBug.lighter(head, 0.05f), CompBug.darker(head, 0.14f));
        cv.drawRect(g.l, g.t, g.r, g.headB, fill);
        hairAcross(cv, g.t + 1f, g.l, g.r, 0x1FFFFFFF);
        for (int side = 1; side <= 2; side++) {
            int kit = side == 1 ? homeKit : awayKit;
            float top = g.rowTop(side), foot = g.rowFoot(side);
            fall(top, foot, GRAPHITE_TOP, GRAPHITE_FOOT);
            cv.drawRect(g.l, top, g.r, foot, fill);
            // the kit's colour behind the crest, falling into the charcoal across the code
            float end = g.codeL + (g.codeR - g.codeL) * 0.8f;
            fade[0] = kit;
            fade[1] = (kit & 0xFFFFFF) | 0x30000000;
            fade[2] = kit & 0xFFFFFF;
            stops[0] = (g.crestR - g.l) / (end - g.l);
            stops[1] = (g.codeL - g.l) / (end - g.l);
            stops[2] = 1f;
            fill.setColor(WHITE);
            fill.setShader(new LinearGradient(g.l, 0, end, 0, fade, stops, Shader.TileMode.CLAMP));
            cv.drawRect(g.l, top, end, foot, fill);
            hairDown(cv, g.ruleX, top + g.rowH * 0.2f, foot - g.rowH * 0.2f, 0x40FFFFFF);
        }
        hairAcross(cv, g.row1B, g.l, g.r, 0x33000000);
        hairAcross(cv, g.headB, g.l, g.r, 0x59000000);
        solid(OBSIDIAN);
        cv.drawRect(g.l, g.row2B, g.l + tabW, g.b, fill);
        cv.restore();
    }
}
