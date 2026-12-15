package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

/**
 * What the board's extras (SpotlightBar, BanTab, AggBar) draw with: the app's own lettering (Outfit) at three weights,
 * their colours from the board's look (PreStrip.Look; light for the Sky boards' white panels), a yellow or red card, a
 * crest in its roundel, words fitted to a width, and their way in and out (a short fade and slide; a plain fade in Lite).
 * Nothing here is made while drawing.
 */
final class ExtrasInk {
    static final int YELLOW = 0xFFFFD233, RED = 0xFFE5333B, WHITE = 0xFFFFFFFF, OBSIDIAN = 0xFF121316, SKY_DIM = 0xFF5B606B;

    final TextPaint semi = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
            bold = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
            heavy = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), img = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG),
            stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF r = new RectF();
    final Path path = new Path();
    private final Paint.FontMetrics fm = new Paint.FontMetrics();

    ExtrasInk(Context c) {
        semi.setTypeface(face(c, 600));
        bold.setTypeface(face(c, 700));
        heavy.setTypeface(face(c, 800));
        stroke.setStyle(Paint.Style.STROKE);
    }

    private static Typeface face(Context c, int weight) {
        try {
            Typeface t = Outfit.at(c, weight);
            if (t != null) return t;
        } catch (RuntimeException ignored) {
            // the system's then
        }
        return Typeface.DEFAULT_BOLD;
    }

    /** Words at size and letter spacing, measured. */
    static float width(TextPaint p, String s, float size, float spacing) {
        p.setTextSize(size);
        p.setLetterSpacing(spacing);
        return s == null || s.isEmpty() ? 0f : p.measureText(s);
    }

    /**
     * Words drawn with their middle at cy, from x (align -1), about it (0) or to it (1), in colour, set smaller to fit
     * most wide (never under 70 %) and ended with an ellipsis past that; their width.
     */
    float words(Canvas c, TextPaint p, String s, float x, float cy, float size, float spacing, float most, int colour, int align) {
        if (s == null || s.isEmpty()) return 0f;
        float w = width(p, s, size, spacing);
        if (most > 0f && w > most) {
            float k = Math.max(0.7f, most / w);
            w = width(p, s, size * k, spacing);
            if (w > most) {
                s = TextUtils.ellipsize(s, p, most, TextUtils.TruncateAt.END).toString();
                w = p.measureText(s);
            }
        }
        p.setColor(colour);
        p.getFontMetrics(fm);
        float l = align < 0 ? x : align == 0 ? x - w / 2f : x - w;
        c.drawText(s, l, cy - (fm.ascent + fm.descent) / 2f, p);
        return w;
    }

    /** A card w wide (h = 1.4 w) about its middle: filled in colour, or only outlined (out: a card still to come). */
    void card(Canvas c, float cx, float cy, float w, int colour, boolean out) {
        float h = w * 1.4f;
        r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        if (out) {
            stroke.setStrokeWidth(Math.max(1f, w * 0.12f));
            stroke.setColor(colour);
            r.inset(stroke.getStrokeWidth() / 2f, stroke.getStrokeWidth() / 2f);
            c.drawRoundRect(r, w * 0.14f, w * 0.14f, stroke);
        } else {
            fill.setColor(colour);
            c.drawRoundRect(r, w * 0.14f, w * 0.14f, fill);
        }
    }

    /** A club's crest in a white roundel d across about (cx, cy); without one its colour's disc. */
    void crest(Canvas c, Bitmap crest, int colour, float cx, float cy, float d) {
        fill.setColor(WHITE);
        c.drawCircle(cx, cy, d / 2f, fill);
        if (crest != null && !crest.isRecycled()) {
            float s = d * 0.74f, k = Math.min(s / crest.getWidth(), s / crest.getHeight());
            float w = crest.getWidth() * k, h = crest.getHeight() * k;
            r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
            c.drawBitmap(crest, null, r, img);
        } else {
            fill.setColor(0xFF000000 | colour);
            c.drawCircle(cx, cy, d * 0.36f, fill);
        }
    }

    /** A player's photo fitted into a circle d across (its top: faces), else his silhouette on his colour. */
    void face(Canvas c, Bitmap photo, int colour, float cx, float cy, float d) {
        fill.setColor(0xFF000000 | colour);
        c.drawCircle(cx, cy, d / 2f, fill);
        int saved = c.save();
        path.reset();
        path.addCircle(cx, cy, d / 2f, Path.Direction.CW);
        c.clipPath(path);
        if (photo != null && !photo.isRecycled()) {
            float k = Math.max(d / photo.getWidth(), d / photo.getHeight());
            float w = photo.getWidth() * k, h = photo.getHeight() * k;
            r.set(cx - w / 2f, cy - d / 2f, cx + w / 2f, cy - d / 2f + h);
            c.drawBitmap(photo, null, r, img);
        } else {
            silhouette(c, cx, cy + d * 0.12f, d * 0.9f, 0x66FFFFFF);
        }
        c.restoreToCount(saved);
    }

    /** A head and shoulders s high about (cx, cy) in colour: a player with no photo. */
    void silhouette(Canvas c, float cx, float cy, float s, int colour) {
        fill.setColor(colour);
        c.drawCircle(cx, cy - s * 0.2f, s * 0.2f, fill);
        r.set(cx - s * 0.4f, cy + s * 0.04f, cx + s * 0.4f, cy + s * 0.8f);
        c.drawRoundRect(r, s * 0.3f, s * 0.3f, fill);
    }

    static int withAlpha(int colour, float a) {
        int al = Math.round(((colour >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, a)));
        return al << 24 | colour & 0xFFFFFF;
    }

    /** Ink that reads on a ground: near-black on a light one, white on a dark one. */
    static int inkOn(int ground) {
        return BoardColours.luminance(0xFF000000 | ground) > 0.45 ? OBSIDIAN : WHITE;
    }
}
