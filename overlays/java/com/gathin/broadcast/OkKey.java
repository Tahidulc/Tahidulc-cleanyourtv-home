package com.gathin.broadcast;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

/**
 * The remote's OK key as a little picture, where words would say "OK": the round centre button of a TV remote (TCL's and
 * most others'), a filled disc with a thin ring round it and "OK" in it, drawn at any size. The same on Homefield TV and
 * the phone. A line of words with "[OK]" in it is drawn with the key in that place (line()), so a hint reads "[OK] Set a
 * reminder" with the button itself. Nothing is made while it draws (one paint, kept).
 */
public final class OkKey {
    private OkKey() {}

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
}
