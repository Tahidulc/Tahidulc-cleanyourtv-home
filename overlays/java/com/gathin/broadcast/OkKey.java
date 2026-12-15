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

    /** Where a line's words put the remote's Back key (drawn as the key with its curved arrow). */
    public static final String BACK = "[BACK]";

    /**
     * Pure: the line cut at its keys: words, then a key, words, a key, ... ending with words. keys[i] says which key
     * follows words[i]: true for Back, false for OK. "[OK] set  ·  [BACK] close" is {"", " set  ·  ", " close"}
     * with keys {false, true}.
     */
    static String[] cut(String text, java.util.List<Boolean> keys) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (text == null) text = "";
        int from = 0;
        while (true) {
            int ok = text.indexOf(TOKEN, from), back = text.indexOf(BACK, from);
            if (ok < 0 && back < 0) break;
            boolean isBack = ok < 0 || (back >= 0 && back < ok);
            int at = isBack ? back : ok;
            out.add(text.substring(from, at));
            keys.add(isBack);
            from = at + (isBack ? BACK.length() : TOKEN.length());
        }
        out.add(text.substring(from));
        return out.toArray(new String[0]);
    }

    /** How wide a line is with its keys drawn in (gap: the room either side of each key). */
    public static float width(String text, Paint p, float gap) {
        String[] parts = cut(text, new java.util.ArrayList<>());
        float w = 0f, key = size(p);
        for (int i = 0; i < parts.length; i++) {
            w += p.measureText(parts[i].trim());
            if (i < parts.length - 1) w += key + (parts[i].trim().isEmpty() ? 0f : gap) + (parts[i + 1].trim().isEmpty() ? 0f : gap);
        }
        return w;
    }

    private static final Paint ARROW = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final android.graphics.Path BEND = new android.graphics.Path();

    /**
     * The remote's Back key, d across, its middle at cx, cy: the same disc and ring as the OK key, and in it the curved
     * arrow printed on the remote's Back button (a line from the right that bends up and over, ending in a head
     * pointing left). Main thread.
     */
    public static void drawBack(Canvas c, float cx, float cy, float d, int fill, int ring, int ink) {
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
        float w = Math.max(1f, d * 0.085f);
        ARROW.setStyle(Paint.Style.STROKE);
        ARROW.setStrokeWidth(w);
        ARROW.setStrokeCap(Paint.Cap.ROUND);
        ARROW.setStrokeJoin(Paint.Join.ROUND);
        ARROW.setColor(ink);
        // the bend: from low right, up the right side and over the top to the left
        float a = d * 0.17f;                                   // the bend's radius
        float bx = cx + d * 0.03f, by = cy - d * 0.02f;        // the bend's middle
        BEND.reset();
        BEND.moveTo(bx + a, cy + d * 0.2f);
        BEND.lineTo(bx + a, by);
        BEND.arcTo(new android.graphics.RectF(bx - a, by - a, bx + a, by + a), 0f, -90f, false);
        BEND.lineTo(cx - d * 0.2f, by - a);
        c.drawPath(BEND, ARROW);
        // its head, pointing left
        float hx = cx - d * 0.22f, hy = by - a, h = d * 0.11f;
        BEND.reset();
        BEND.moveTo(hx + h, hy - h);
        BEND.lineTo(hx, hy);
        BEND.lineTo(hx + h, hy + h);
        c.drawPath(BEND, ARROW);
    }

    /**
     * A line of words in p with each "[OK]" drawn as the key, starting at x (its baseline at y); the key's colours fill,
     * ring and ink. Returns where it ended.
     */
    public static float line(Canvas c, String text, float x, float y, Paint p, float gap, int fill, int ring, int ink) {
        java.util.List<Boolean> keys = new java.util.ArrayList<>();
        String[] parts = cut(text, keys);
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
                if (keys.get(i)) drawBack(c, x + key / 2f, mid, key, fill, ring, ink);
                else draw(c, x + key / 2f, mid, key, fill, ring, ink);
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

    /**
     * Pure: where a hint's words name the remote's OK key, as the start of each such "OK". It is the key when it is a
     * word on its own and reads as one: the whole line ("OK"); "OK:", "OK," or "OK ·"; "OK" then two spaces
     * (a hint's gap); "OK" then a word in lower case ("OK to", "OK plays", "OK on"); or after "Hold", "Long", "press",
     * "Press" or "then". Not "OK!" or "OK Computer": a title's own word stays as it is.
     */
    public static int[] keysIn(String s) {
        if (s == null || s.length() < 2 || s.indexOf("OK") < 0) return NONE;
        int[] out = new int[4];
        int n = 0;
        for (int i = s.indexOf("OK"); i >= 0; i = s.indexOf("OK", i + 2)) {
            if (i > 0 && Character.isLetterOrDigit(s.charAt(i - 1))) continue;
            if (i > 0 && s.charAt(i - 1) == '[') continue;
            int j = i + 2;
            if (j < s.length() && Character.isLetterOrDigit(s.charAt(j))) continue;
            if (!reads(s, i, j)) continue;
            if (n == out.length) out = java.util.Arrays.copyOf(out, n * 2);
            out[n++] = i;
        }
        return n == 0 ? NONE : java.util.Arrays.copyOf(out, n);
    }

    private static final int[] NONE = new int[0];

    private static boolean reads(String s, int i, int j) {
        if (i == 0 && j == s.length()) return true;
        String before = s.substring(0, i).trim();
        for (String w : new String[]{"Hold", "Long", "press", "Press", "then", "hold"}) {
            if (before.endsWith(w) && (before.length() == w.length() || !Character.isLetter(before.charAt(before.length() - w.length() - 1)))) return true;
        }
        if (j == s.length()) return false;
        char a = s.charAt(j);
        if (a == ':' || a == ',' || a == ')') return true;
        if (a != ' ') return false;
        if (j + 1 >= s.length()) return false;
        char b = s.charAt(j + 1);
        if (b == ' ' || b == '·' || b == ' ') return true;
        return Character.isLowerCase(b);
    }

    /**
     * Draws a line of words as Canvas.drawText(s, x, y, p) would, but with each "OK" that names the remote's key (keysIn)
     * drawn as the key: a round button as wide as the word was (so a line's layout is unchanged), in the words' colour,
     * its "OK" cut in dark (light words) or white (dark words). Honours p's alignment. Main thread.
     */
    public static void text(Canvas c, String s, float x, float y, Paint p) {
        int[] at = keysIn(s);
        if (at.length == 0) {
            c.drawText(s, x, y, p);
            return;
        }
        Paint.Align align = p.getTextAlign();
        float keyW = p.measureText("OK");
        float total = 0f;
        int from = 0;
        for (int i : at) {
            total += p.measureText(s, from, i) + keyW;
            from = i + 2;
        }
        total += p.measureText(s, from, s.length());
        float left = align == Paint.Align.CENTER ? x - total / 2f : align == Paint.Align.RIGHT ? x - total : x;
        p.setTextAlign(Paint.Align.LEFT);
        int col = p.getColor();
        float lum = (0.299f * ((col >> 16) & 0xFF) + 0.587f * ((col >> 8) & 0xFF) + 0.114f * (col & 0xFF)) / 255f;
        int alpha = (col >>> 24) & 0xFF;
        int ink = ((lum > 0.55f ? 0x11131A : 0xFFFFFF)) | (alpha << 24);
        float d = Math.min(keyW, p.getTextSize() * 1.3f), cy = y - p.getTextSize() * 0.36f;
        from = 0;
        for (int i : at) {
            if (i > from) {
                c.drawText(s, from, i, left, y, p);
                left += p.measureText(s, from, i);
            }
            draw(c, left + keyW / 2f, cy, d, col, 0, ink);
            left += keyW;
            from = i + 2;
        }
        if (from < s.length()) c.drawText(s, from, s.length(), left, y, p);
        p.setTextAlign(align);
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
