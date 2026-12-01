package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import com.gathin.broadcast.Outfit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What really plays drawn as marks (the family's "put logos for each box"): the formats' own logos where the app has
 * them (Outfit.format: HDR10, HDR10+, Dolby Vision, Dolby Atmos, and Dolby's for Dolby Digital, Digital+, TrueHD and
 * AC-4), drawn alone at the mark's height; everything else a clean monochrome mark in their style, white letters in a
 * thin outlined box (UHD, 4K UHD, HD, 50 FPS, 5.1, 7.1, HLG, DTS, AD), and subtitles as the captions glyph in one.
 * "Dolby Vision → HDR10" is the two marks with an arrow between. Used by the live card's badge row, the film player's
 * chips and its tag; each word's pieces worked out once and kept, nothing made a frame.
 */
final class FormatMarks {
    private FormatMarks() {}

    /** A piece: a logo (its Outfit mark), words in a box, the captions glyph in a box, an arrow. */
    static final int LOGO = 0, TEXT = 1, SUBS = 2, ARROW = 3;

    static final class Piece {
        final int kind;
        final String what;

        Piece(int kind, String what) {
            this.kind = kind;
            this.what = what;
        }

        @Override public String toString() {
            return (kind == LOGO ? "logo:" : kind == TEXT ? "text:" : kind == SUBS ? "subs" : "→") + (kind <= TEXT ? what : "");
        }
    }

    private static final Map<String, List<Piece>> KEPT = new HashMap<>();

    /** Pure: a word's pieces ("Dolby Atmos 7.1": the Atmos logo, then 7.1 in a box). */
    static synchronized List<Piece> pieces(String word) {
        List<Piece> had = KEPT.get(word);
        if (had != null) return had;
        List<Piece> out = new ArrayList<>(3);
        String w = word == null ? "" : word.trim();
        String[] sides = w.split("\\s*→\\s*");
        for (int i = 0; i < sides.length; i++) {
            if (i > 0) out.add(new Piece(ARROW, ""));
            one(sides[i], out);
        }
        if (KEPT.size() > 200) KEPT.clear();
        KEPT.put(word, out);
        return out;
    }

    private static void one(String s, List<Piece> out) {
        String u = s.toUpperCase(Locale.ROOT).trim();
        if (u.isEmpty()) return;
        if (u.equals("S") || u.equals("CC") || u.equals("SUBTITLES")) {
            out.add(new Piece(SUBS, ""));
            return;
        }
        if (u.equals("HDR10+")) {
            out.add(new Piece(LOGO, "HDR10+"));
            return;
        }
        if (u.equals("HDR10")) {
            out.add(new Piece(LOGO, "HDR10"));
            return;
        }
        String rest = null, logo = null, lead = "";
        if (u.equals("DV") || u.startsWith("DOLBY VISION")) {
            logo = "DOLBY VISION";
            rest = u.equals("DV") ? "" : u.substring("DOLBY VISION".length());
        } else if (u.startsWith("DOLBY ATMOS") || u.startsWith("ATMOS")) {
            logo = "DOLBY ATMOS";
            rest = u.substring(u.startsWith("ATMOS") ? 5 : "DOLBY ATMOS".length());
        } else if (u.startsWith("DOLBY DIGITAL+")) {
            logo = "DOLBY";
            lead = "DD+";
            rest = u.substring("DOLBY DIGITAL+".length());
        } else if (u.startsWith("DOLBY DIGITAL")) {
            logo = "DOLBY";
            lead = "DD";
            rest = u.substring("DOLBY DIGITAL".length());
        } else if (u.startsWith("DOLBY TRUEHD")) {
            logo = "DOLBY";
            lead = "TRUEHD";
            rest = u.substring("DOLBY TRUEHD".length());
        } else if (u.startsWith("DOLBY AC-4")) {
            logo = "DOLBY";
            lead = "AC-4";
            rest = u.substring("DOLBY AC-4".length());
        } else if (u.equals("DOLBY") || u.equals("DD") || u.equals("DD+")) {
            out.add(new Piece(LOGO, "DOLBY"));
            if (!u.equals("DOLBY")) out.add(new Piece(TEXT, u));
            return;
        }
        if (logo == null) {
            out.add(new Piece(TEXT, u));
            return;
        }
        out.add(new Piece(LOGO, logo));
        String r = rest.trim();
        // "(DECODED TO 5.1)": what it is decoded to, after an arrow; "(NOT SUPPORTED)" as words.
        if (r.startsWith("(DECODED")) {
            String to = r.replace("(DECODED TO", "").replace("(DECODED", "").replace(")", "").trim();
            out.add(new Piece(ARROW, ""));
            if (!to.isEmpty()) out.add(new Piece(TEXT, to));
            return;
        }
        r = r.replace("(", "").replace(")", "").trim();
        String text = (lead + " " + r).trim();
        if (!text.isEmpty()) out.add(new Piece(TEXT, text));
    }

    /** A row's paints and sizes: the marks' height, the boxes' padding and the gap between marks (screen px). */
    static final class Style {
        final float h, pad, gap;
        final TextPaint text;
        final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();

        /** h: the marks' height (design px), their words' colour, the outline's. */
        Style(float h, int ink, int outline) {
            this.h = h;
            this.pad = Math.max(6f, h * 0.3f);
            this.gap = Math.max(6f, h * 0.27f);
            text = Type.paint(h * 0.5f, Type.BOLD, ink);
            text.setLetterSpacing(0.05f);
            line.setStyle(Paint.Style.STROKE);
            line.setColor(outline);
            pic.setColor(ink);
        }
    }

    /** The width of one piece at this style (screen px). */
    static float width(Context c, Piece p, Style s) {
        float h = Ui.f(s.h);
        switch (p.kind) {
            case LOGO: {
                Bitmap b = Outfit.format(c, p.what);
                if (b == null) return s.text.measureText(p.what) + Ui.f(s.pad) * 2;
                return b.getWidth() * logoH(p.what, h) / b.getHeight();
            }
            case SUBS: return h * 1.25f;
            case ARROW: return s.text.measureText("→");
            default: return s.text.measureText(p.what) + Ui.f(s.pad) * 2;
        }
    }

    /** A word's marks' width (its pieces with the small gaps inside it). */
    static float width(Context c, String word, Style s) {
        List<Piece> ps = pieces(word);
        float w = 0f;
        for (int i = 0; i < ps.size(); i++) w += width(c, ps.get(i), s) + (i > 0 ? Ui.f(s.gap) * 0.6f : 0f);
        return w;
    }

    /** A row of words' marks' width, gap apart. */
    static float width(Context c, List<String> words, Style s) {
        float w = 0f;
        for (int i = 0; i < words.size(); i++) w += width(c, words.get(i), s) + (i > 0 ? Ui.f(s.gap) : 0f);
        return w;
    }

    /** Logos with their own frame (HDR10's) fill the mark's height; the word logos (Dolby's) sit a little smaller. */
    private static float logoH(String mark, float h) {
        return mark.startsWith("HDR10") ? h : h * 0.72f;
    }

    /** A word's marks from x on cy; its width. */
    static float draw(Canvas c, Context ctx, float x, float cy, String word, Style s) {
        List<Piece> ps = pieces(word);
        float x0 = x, h = Ui.f(s.h);
        for (int i = 0; i < ps.size(); i++) {
            Piece p = ps.get(i);
            if (i > 0) x += Ui.f(s.gap) * 0.6f;
            float w = width(ctx, p, s);
            if (p.kind == LOGO && Outfit.format(ctx, p.what) != null) {
                Bitmap b = Outfit.format(ctx, p.what);
                float lh = logoH(p.what, h);
                s.r.set(x, cy - lh / 2f, x + w, cy + lh / 2f);
                c.drawBitmap(b, null, s.r, s.pic);
            } else if (p.kind == ARROW) {
                c.drawText("→", x, Type.centred(s.text, cy), s.text);
            } else {
                float sw = Math.max(1f, Ui.f(1.5f));
                s.line.setStrokeWidth(sw);
                s.r.set(x + sw / 2f, cy - h / 2f + sw / 2f, x + w - sw / 2f, cy + h / 2f - sw / 2f);
                c.drawRoundRect(s.r, Ui.f(s.h * 0.2f), Ui.f(s.h * 0.2f), s.line);
                if (p.kind == SUBS) RoundButton.glyph(c, Dark.CAPTIONS, x + w / 2f, cy, h * 0.78f, s.text.getColor());
                else c.drawText(p.what, x + Ui.f(s.pad), Type.centred(s.text, cy), s.text);
            }
            x += w;
        }
        return x - x0;
    }

    /** A row of words' marks from x on cy, gap apart, as far as right goes; its width. */
    static float row(Canvas c, Context ctx, float x, float cy, float right, List<String> words, Style s) {
        float x0 = x;
        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i);
            if (w == null || w.isEmpty()) continue;
            float ww = width(ctx, w, s);
            if (x + ww > right) break;
            draw(c, ctx, x, cy, w, s);
            x += ww + Ui.f(s.gap);
        }
        return x - x0;
    }
}
