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
        return textPx * 1.32f;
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

    /**
     * A plain glyph (no "OK" lettering): the key centred at (cx, cy), d across: a ring (the arrow pad), its four arrows, and the filled round OK key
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


    /** Where a line's words put the key. */
    public static final String TOKEN = "[OK]";
    /** The key's own colours: a dark disc, light letters (on a light ground: dark()). */
    public static final int DISC = 0xFF1A1D26, RING = 0x8CFFFFFF, INK = 0xFFFFFFFF;

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** The key, d across, its middle at cx, cy: disc in fill, a ring of ring (0: none), "OK" in ink. Main thread. */
    public static void draw(Canvas c, float cx, float cy, float d, int fill, int ring, int ink) {
        float r = d / 2f;
        P.setShader(null);
        P.setStyle(Paint.Style.FILL);
        P.setColor(fill);
        c.drawCircle(cx, cy, r, P);
        if (ring != 0) {
            P.setStyle(Paint.Style.STROKE);
            P.setStrokeWidth(Math.max(1f, d * 0.07f));
            P.setColor(ring);
            c.drawCircle(cx, cy, r - d * 0.07f / 2f, P);
            P.setStyle(Paint.Style.FILL);
        }
        P.setColor(ink);
        P.setTypeface(Typeface.DEFAULT_BOLD);
        P.setTextSize(d * 0.40f);
        P.setLetterSpacing(0.02f);
        float w = P.measureText("OK");
        Paint.FontMetrics fm = P.getFontMetrics();
        c.drawText("OK", cx - w / 2f, cy - (fm.ascent + fm.descent) / 2f, P);
        P.setLetterSpacing(0f);
    }

    /** The key at a line's height: about 1.35 times its words' size across. */
    public static float size(Paint words) {
        return words.getTextSize() * 1.35f;
    }

    /** Pure: the line's parts around the key: "[OK] Set a reminder" as {"", "Set a reminder"}; none: {text}. */
    public static String[] parts(String text) {
        if (text == null) return new String[]{""};
        java.util.List<String> out = new java.util.ArrayList<>();
        int from = 0;
        for (int at = text.indexOf(TOKEN); at >= 0; at = text.indexOf(TOKEN, from)) {
            out.add(text.substring(from, at));
            from = at + TOKEN.length();
        }
        out.add(text.substring(from));
        return out.toArray(new String[0]);
    }

    /** How wide a line is with its keys drawn in (gap: the room either side of each key). */
    public static float width(String text, Paint p, float gap) {
        String[] parts = parts(text);
        float w = 0f, key = size(p);
        for (int i = 0; i < parts.length; i++) {
            w += p.measureText(parts[i].trim());
            if (i < parts.length - 1) w += key + (parts[i].trim().isEmpty() ? 0f : gap) + (parts[i + 1].trim().isEmpty() ? 0f : gap);
        }
        return w;
    }

    /**
     * A line of words in p with each "[OK]" drawn as the key, starting at x (its baseline at y); the key's colours fill,
     * ring and ink. Returns where it ended.
     */
    public static float line(Canvas c, String text, float x, float y, Paint p, float gap, int fill, int ring, int ink) {
        String[] parts = parts(text);
        float key = size(p);
        Paint.FontMetrics fm = p.getFontMetrics();
        float mid = y + (fm.ascent + fm.descent) / 2f;
        for (int i = 0; i < parts.length; i++) {
            String s = parts[i].trim();
            if (!s.isEmpty()) {
                c.drawText(s, x, y, p);
                x += p.measureText(s);
            }
            if (i < parts.length - 1) {
                if (!s.isEmpty()) x += gap;
                draw(c, x + key / 2f, mid, key, fill, ring, ink);
                x += key;
                if (!parts[i + 1].trim().isEmpty()) x += gap;
            }
        }
        return x;
    }

    /** As line(), its middle at cx. */
    public static void centred(Canvas c, String text, float cx, float y, Paint p, float gap, int fill, int ring, int ink) {
        line(c, text, cx - width(text, p, gap) / 2f, y, p, gap, fill, ring, ink);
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
