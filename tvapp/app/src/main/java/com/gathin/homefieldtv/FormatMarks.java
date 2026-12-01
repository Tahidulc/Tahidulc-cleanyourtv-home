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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What really plays drawn as marks, each in its own box, all the same size (the family's "I want them in boxes … all
 * the same size as other boxes"): one thin outlined box BOX_W times its height wide for every mark, holding one thing
 * centred and scaled to fit: the format's own logo where the app has it (Outfit.format: HDR10, HDR10+, Dolby Vision,
 * Dolby Atmos; Dolby's for Dolby Digital, Digital+, TrueHD and AC-4), else white letters (UHD, 4K UHD, HD, 50 FPS, 5.1,
 * 7.1, HLG, DTS, AD, DD+), or subtitles as the captions glyph. Never two things in one box ("Dolby Digital+ 5.1" is
 * three: Dolby's logo, DD+, 5.1), never a logo outside one; "Dolby Vision → HDR10" is two boxes with a small arrow
 * between. Used by the live card's badge row, the film player's chips and its tag; each word's pieces worked out once
 * and kept, nothing made a frame.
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
            text(u, out);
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
        if (!lead.isEmpty()) out.add(new Piece(TEXT, lead));
        if (!r.isEmpty()) text(r, out);
    }

    /** Words in a box, the channels at their end in a box of their own ("AAC STEREO": AAC, then STEREO). */
    private static void text(String u, List<Piece> out) {
        Matcher m = CHANNELS.matcher(u);
        if (m.matches()) {
            out.add(new Piece(TEXT, m.group(1).trim()));
            out.add(new Piece(TEXT, m.group(2)));
        } else {
            out.add(new Piece(TEXT, u));
        }
    }

    private static final Pattern CHANNELS = Pattern.compile("(.*\\S)\\s+(7\\.1|5\\.1|STEREO|MONO)");

    /** Every box's width, as times its height: one width for all, wide enough for the widest (Dolby Atmos's logo). */
    static final float BOX_W = 4f;

    /** A row's paints and sizes: the boxes' height and the gap between them (design px). */
    static final class Style {
        final float h, gap;
        final TextPaint text;
        final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();

        /** h: the boxes' height (design px), the words' colour, the outline's. */
        Style(float h, int ink, int outline) {
            this.h = h;
            this.gap = Math.max(6f, h * 0.27f);
            text = Type.paint(h * 0.5f, Type.BOLD, ink);
            text.setLetterSpacing(0.05f);
            line.setStyle(Paint.Style.STROKE);
            line.setColor(outline);
            pic.setColor(ink);
        }
    }

    /** One piece's width (screen px): every box alike; an arrow its own small width. */
    static float width(Piece p, Style s) {
        return p.kind == ARROW ? s.text.measureText("→") + Ui.f(s.gap) : Ui.f(s.h * BOX_W);
    }

    /** A word's boxes' width, gap apart. */
    static float width(Context c, String word, Style s) {
        List<Piece> ps = pieces(word);
        float w = 0f;
        for (int i = 0; i < ps.size(); i++) w += width(ps.get(i), s) + (i > 0 ? Ui.f(s.gap) : 0f);
        return w;
    }

    /** A row of words' boxes' width, gap apart. */
    static float width(Context c, List<String> words, Style s) {
        float w = 0f;
        int n = 0;
        for (String word : words) {
            if (word == null || word.isEmpty()) continue;
            w += width(c, word, s) + (n++ > 0 ? Ui.f(s.gap) : 0f);
        }
        return w;
    }

    /** A word's boxes from x on cy, each holding one thing centred and scaled to fit; its width. */
    static float draw(Canvas c, Context ctx, float x, float cy, String word, Style s) {
        List<Piece> ps = pieces(word);
        float x0 = x, h = Ui.f(s.h);
        for (int i = 0; i < ps.size(); i++) {
            Piece p = ps.get(i);
            if (i > 0) x += Ui.f(s.gap);
            float w = width(p, s);
            if (p.kind == ARROW) {
                c.drawText("→", x + Ui.f(s.gap) / 2f, Type.centred(s.text, cy), s.text);
                x += w;
                continue;
            }
            float sw = Math.max(1f, Ui.f(1.5f));
            s.line.setStrokeWidth(sw);
            s.r.set(x + sw / 2f, cy - h / 2f + sw / 2f, x + w - sw / 2f, cy + h / 2f - sw / 2f);
            c.drawRoundRect(s.r, Ui.f(s.h * 0.2f), Ui.f(s.h * 0.2f), s.line);
            float roomW = w - Ui.f(s.h * 0.5f), roomH = h - Ui.f(s.h * 0.34f), mid = x + w / 2f;
            Bitmap b = p.kind == LOGO ? Outfit.format(ctx, p.what) : null;
            if (b != null) {
                float k = Math.min(roomW / b.getWidth(), roomH / b.getHeight());
                float bw = b.getWidth() * k, bh = b.getHeight() * k;
                s.r.set(mid - bw / 2f, cy - bh / 2f, mid + bw / 2f, cy + bh / 2f);
                c.drawBitmap(b, null, s.r, s.pic);
            } else if (p.kind == SUBS) {
                RoundButton.glyph(c, Dark.CAPTIONS, mid, cy, h * 0.72f, s.text.getColor());
            } else {
                float tw = s.text.measureText(p.what), k = tw > roomW ? roomW / tw : 1f;
                c.save();
                c.scale(k, k, mid, cy);
                c.drawText(p.what, mid - tw / 2f, Type.centred(s.text, cy), s.text);
                c.restore();
            }
            x += w;
        }
        return x - x0;
    }

    /** A row of words' boxes from x on cy, gap apart, as far as right goes; its width. */
    static float row(Canvas c, Context ctx, float x, float cy, float right, List<String> words, Style s) {
        float x0 = x;
        for (String w : words) {
            if (w == null || w.isEmpty()) continue;
            float ww = width(ctx, w, s);
            if (x + ww > right) break;
            draw(c, ctx, x, cy, w, s);
            x += ww + Ui.f(s.gap);
        }
        return x - x0;
    }
}
