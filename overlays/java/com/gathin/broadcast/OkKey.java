package com.gathin.broadcast;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

/**
 * The remote's OK key, drawn wherever a hint says "press OK": a round button as the centre of a TV remote's D-pad, a
 * thin ring of the D-pad round it, "OK" in its middle. Drawn straight on a canvas (draw) or as a view's picture (a
 * Drawable: new OkKey(ink, ground)). No picture files.
 */
public final class OkKey extends Drawable {
    private final int ink, ground;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);

    /** ink: the button's colour; ground: the "OK" on it (the colour round it reads best). */
    public OkKey(int ink, int ground) {
        this.ink = ink;
        this.ground = ground;
    }

    /** Pure: the size of a key for a line of text size px (as wide as tall). */
    public static float size(float textPx) {
        return textPx * 1.25f;
    }

    /**
     * The key centred on (cx, cy), d across: the D-pad's ring (ink, faint), the round button inside it (ink), "OK" in the
     * ground's colour. Paint p is used and left as it was found but for its colour, style and text settings.
     */
    public static void draw(Canvas c, Paint p, float cx, float cy, float d, int ink, int ground) {
        float r = d / 2f;
        Paint.Style was = p.getStyle();
        Typeface face = p.getTypeface();
        Paint.Align align = p.getTextAlign();
        float size = p.getTextSize();
        // the D-pad's ring round the button
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, r * 0.12f));
        p.setColor((ink & 0x00FFFFFF) | 0x66000000);
        c.drawCircle(cx, cy, r - p.getStrokeWidth() / 2f, p);
        // the button
        p.setStyle(Paint.Style.FILL);
        p.setColor(ink);
        c.drawCircle(cx, cy, r * 0.74f, p);
        // its "OK"
        p.setColor(ground);
        p.setTypeface(Typeface.create(face == null ? Typeface.DEFAULT : face, Typeface.BOLD));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(r * 0.62f);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText("OK", cx, cy - (fm.ascent + fm.descent) / 2f, p);
        p.setStyle(was);
        p.setTypeface(face);
        p.setTextAlign(align);
        p.setTextSize(size);
    }

    @Override public void draw(Canvas c) {
        float d = Math.min(getBounds().width(), getBounds().height());
        draw(c, paint, getBounds().exactCenterX(), getBounds().exactCenterY(), d, ink, ground);
    }

    @Override public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override public void setColorFilter(ColorFilter cf) {
        paint.setColorFilter(cf);
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
