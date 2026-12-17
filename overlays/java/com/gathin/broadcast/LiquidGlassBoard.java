package com.gathin.broadcast;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;

/**
 * Apple tvOS Liquid Glass (CompBug.Kind.LIQUID_GLASS), laid out by StackedBoard (StackedPainter): refined frosted glass,
 * faked over an opaque ground (nothing is blurred live). The header frosted in the competition's colour (the Premier
 * League's Sky blue) with a soft light along its top and a one-pixel luminous white line inside it; each club's row a
 * rounded panel of its own, a little apart, frosted in its kit's colour, a soft sheen in its top half and a crisp
 * one-pixel rim of light; a faint rule before the score; white words; the clock in a dark frosted tab ringed with a
 * one-pixel light. Drawn once for its size and colours.
 */
final class LiquidGlassBoard extends StackedPainter {
    static final int BASE_TOP = 0xFF1C2029, BASE_FOOT = 0xFF0C0E12;
    static final float EDGE = 0.05f, ROUND = 0.11f;
    private final int[] rim = {0xD9FFFFFF, 0x40FFFFFF, 0x1FFFFFFF};

    LiquidGlassBoard(CompBug c) {
        super(c, EDGE, ROUND);
    }

    /** The room between the panels, a share of a row's height. */
    private static float gap(StackedBoard.Geo g) {
        return Math.max(1f, g.rowH * 0.07f);
    }

    @Override int tint(int kit) {
        return StackedBoard.glassTint(BoardColours.mix(0xFF000000 | kit, BASE_TOP, 0.12f));
    }

    @Override int codeInk(int tint, int kit) {
        return WHITE;
    }

    @Override int headInk(int head) {
        return WHITE;
    }

    @Override int shadow() {
        return 0x66000000;
    }

    @Override void panel(StackedBoard.Geo g, int side, float[] out) {
        float gp = gap(g);
        out[0] = g.l + gp;
        out[1] = g.rowTop(side) + gp * (side == 1 ? 0.9f : 0.45f);
        out[2] = g.r - gp;
        out[3] = g.rowFoot(side) - gp * (side == 1 ? 0.45f : 0.9f);
    }

    @Override float panelRadius(StackedBoard.Geo g) {
        return g.rowH * 0.3f;
    }

    private final float[] box = new float[4];

    @Override void under(Canvas cv, float w, float h, StackedBoard.Geo g, float tabW) {
        dropShadow(cv, h, 0x80000000, 0.035f, 0.014f);
        fall(g.t, g.b, BASE_TOP, BASE_FOOT);
        cv.drawPath(outline, fill);
        cv.save();
        cv.clipPath(outline);
        float rad = Math.min(g.radius, Math.min(g.headH, (g.r - g.l) / 4f));
        // the header: frosted in the competition's colour, a soft light over its top half, a luminous line inside it
        // (a panel of its own, its foot a little above the rows', as theirs are apart)
        float hb = g.headB - gap(g) * 0.45f;
        fall(g.t, hb, BoardColours.mix(head, WHITE, 0.16f), BoardColours.mix(head, BASE_FOOT, 0.22f));
        r.set(g.l, g.t, g.r, hb);
        cv.drawRoundRect(r, rad, rad, fill);
        fall(g.t, g.t + g.headH * 0.55f, 0x38FFFFFF, 0x00FFFFFF);
        cv.drawRect(g.l, g.t, g.r, g.t + g.headH * 0.55f, fill);
        line.setShader(null);
        line.setColor(0x8CFFFFFF);
        line.setStrokeWidth(1f);
        r.set(g.l + 1.5f, g.t + 1.5f, g.r - 1.5f, hb - 0.5f);
        cv.drawRoundRect(r, Math.max(0f, rad - 1.5f), Math.max(0f, rad - 1.5f), line);
        // each row its own frosted panel in its kit's colour
        float pr = panelRadius(g);
        for (int side = 1; side <= 2; side++) {
            int tint = side == 1 ? homeTint : awayTint;
            panel(g, side, box);
            float top = box[1], foot = box[3];
            fall(top, foot, BoardColours.mix(tint, WHITE, 0.2f), BoardColours.mix(tint, BASE_FOOT, 0.28f));
            cv.drawPath(rows[side - 1], fill);
            cv.save();
            cv.clipPath(rows[side - 1]);
            fall(top, (top + foot) / 2f, 0x33FFFFFF, 0x00FFFFFF);
            cv.drawRect(box[0], top, box[2], (top + foot) / 2f, fill);
            cv.restore();
            hairDown(cv, g.ruleX, top + (foot - top) * 0.22f, foot - (foot - top) * 0.22f, 0x4DFFFFFF);
            // its rim of light: bright along its top, faint at its foot
            line.setColor(WHITE);
            line.setShader(new LinearGradient(0, top, 0, foot, rim, null, Shader.TileMode.CLAMP));
            line.setStrokeWidth(1f);
            r.set(box[0] + 0.5f, top + 0.5f, box[2] - 0.5f, foot - 0.5f);
            cv.drawRoundRect(r, pr, pr, line);
            line.setShader(null);
        }
        // the clock's tab: dark frosted glass ringed with a line of light
        float gp = gap(g), tr = Math.min(g.tabH * 0.45f, pr);
        r.set(g.l + gp, g.row2B + gp * 0.45f, g.l + tabW - gp * 0.5f, g.b - gp * 0.6f);
        fall(r.top, r.bottom, 0xFF2B303A, 0xFF14171C);
        cv.drawRoundRect(r, tr, tr, fill);
        line.setColor(0x66FFFFFF);
        r.inset(0.5f, 0.5f);
        cv.drawRoundRect(r, tr, tr, line);
        cv.restore();
        // the whole of it: a faint light round its edge
        line.setColor(0x33FFFFFF);
        line.setStrokeWidth(1f);
        cv.drawPath(outline, line);
    }
}
