package com.gathin.broadcast;

import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * The remote's OK key as a small glyph, for a key hint in place of the word "OK": the round centre key inside the ring of
 * the arrow pad, its four arrows as short ticks on the ring. Drawn straight onto a canvas (into a cached bitmap: no text
 * laid out for it), in two colours: the key and what is drawn on it.
 */
public final class OkKey {
    private OkKey() {
    }

    /** Pure: the glyph's width (= height) for a line of text size s. */
    public static float size(float s) {
        return s * 1.32f;
    }

    /**
     * The glyph centred at (cx, cy), d across: a ring (the arrow pad), its four arrows, and the filled round OK key
     * within. key: the ring and key's colour; on: the arrows' and the key's centre dot's colour (the ground under it).
     */
    public static void draw(Canvas c, float cx, float cy, float d, int key, int on) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = d / 2f;
        // the arrow pad: a ring
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, d * 0.1f));
        p.setColor(key);
        c.drawCircle(cx, cy, r - p.getStrokeWidth() / 2f, p);
        // its four arrows: short ticks across the ring
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1f, d * 0.06f));
        p.setColor(on);
        float a = r - d * 0.05f, t = d * 0.035f;
        c.drawLine(cx - t, cy - a, cx + t, cy - a, p);
        c.drawLine(cx - t, cy + a, cx + t, cy + a, p);
        c.drawLine(cx - a, cy - t, cx - a, cy + t, p);
        c.drawLine(cx + a, cy - t, cx + a, cy + t, p);
        // the OK key itself: round, filled, with the pressed dot
        p.setStyle(Paint.Style.FILL);
        p.setColor(key);
        c.drawCircle(cx, cy, r * 0.56f, p);
        p.setColor(on);
        c.drawCircle(cx, cy, r * 0.14f, p);
    }
}
