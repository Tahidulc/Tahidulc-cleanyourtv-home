package com.gathin.tvhomephone.live;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;

import com.gathin.tvhomephone.R;

import java.util.ArrayList;
import java.util.List;

/**
 * The picture's and sound's marks, as the TVs draw them: each in an outlined box of one height, side by side, and on
 * to a second line when the room runs out rather than off the edge. Each shows its logo, in white, in the box: the
 * picture's own (4K Ultra HD, HD 1080p, HD 720p, HD, SD: a chip with its letters cut out, then its words), HDR's
 * (Dolby Vision, HDR10, HDR10+, HDR HLG), and the sound's (Dolby Atmos, and Dolby for Dolby's other sound with its
 * channels beside it). The rest are worded: AAC Stereo, DTS 5.1, 5.1, and S for subtitles.
 */
final class Marks {
    private Marks() {}

    /** One mark: its logo (0 for words alone), its words, what a screen reader says for it. */
    static final class Mark {
        final int logo;
        final String words, spoken;

        Mark(int logo, String words, String spoken) {
            this.logo = logo;
            this.words = words;
            this.spoken = spoken;
        }

        @Override public String toString() {
            return logo != 0 ? "[" + spoken + "]" : words;
        }
    }

    /** The marks for a stream, in order: the picture, its HDR, the sound, subtitles. Pure. */
    static List<Mark> of(String video, boolean hd, String hdr, String audio, boolean subtitles) {
        List<Mark> out = new ArrayList<>();
        Mark p = pictureMark(video, hd);
        if (p != null) out.add(p);
        Mark h = hdr(hdr);
        if (h != null) out.add(h);
        out.addAll(sound(audio));
        if (subtitles) out.add(new Mark(0, "S", "Subtitles"));
        return out;
    }

    /** "4K UHD", "1080p HD", "720p HD", "SD"; "HD" when the stream is known only to be HD; "" when not known. Pure. */
    static String picture(String video, boolean hd) {
        String v = video == null ? "" : video.trim();
        switch (v) {
            case "4K": return "4K UHD";
            case "1080p": return "1080p HD";
            case "720p": return "720p HD";
            case "": return hd ? "HD" : "";
            default: return v;
        }
    }

    /**
     * The picture's mark: its lines ("2160p", "1080p", "720p", "576p", as the TVs show them), or (QualityLabels: names
     * chosen for its kind) its logo (4K Ultra HD, HD 1080p, HD 720p, HD, SD), its words otherwise; null when not known.
     * Pure but for the choice.
     */
    static Mark pictureMark(String video, boolean hd) {
        String words = picture(video, hd);
        // Quality labels: its lines (2160p, 1080p) or its name (UHD, FHD, HD, SD), a plain box of words either way.
        String label = words.isEmpty() ? null : QualityLabels.label(video, hd);
        if (label != null) return new Mark(0, label, label);
        switch (words) {
            case "": return null;
            case "4K UHD": return new Mark(R.drawable.fmt_4k, words, "4K Ultra HD");
            case "1080p HD": return new Mark(R.drawable.fmt_1080, words, "HD 1080p");
            case "720p HD": return new Mark(R.drawable.fmt_720, words, "HD 720p");
            case "HD": return new Mark(R.drawable.fmt_hd, words, "HD");
            case "SD": return new Mark(R.drawable.fmt_sd, words, "Standard definition");
            default: return new Mark(0, words, words);
        }
    }

    /** The HDR's mark: Dolby Vision's, HDR10's, HDR10+'s and HLG's logos; null for none. Pure. */
    static Mark hdr(String hdr) {
        String h = hdr == null ? "" : hdr.trim();
        if (h.isEmpty()) return null;
        if (h.equals("Dolby Vision")) return new Mark(R.drawable.fmt_dolby_vision, h, h);
        if (h.equals("HDR10+")) return new Mark(R.drawable.fmt_hdr10plus, h, "HDR10 plus");
        if (h.equals("HDR10")) return new Mark(R.drawable.fmt_hdr10, h, h);
        if (h.equals("HLG")) return new Mark(R.drawable.fmt_hlg, h, "HDR HLG");
        return new Mark(0, h, h);
    }

    /**
     * The sound's marks: Dolby Atmos's logo; Dolby's logo then its channels ("5.1", "Stereo") for Dolby's other sound;
     * otherwise its words ("AAC Stereo", "DTS 5.1"). Pure.
     */
    static List<Mark> sound(String audio) {
        List<Mark> out = new ArrayList<>();
        String a = audio == null ? "" : audio.trim();
        if (a.isEmpty()) return out;
        if (a.startsWith("Dolby Atmos")) {
            out.add(new Mark(R.drawable.fmt_dolby_atmos, "Dolby Atmos", "Dolby Atmos"));
            return out;
        }
        if (a.startsWith("Dolby")) {
            out.add(new Mark(R.drawable.fmt_dolby, "Dolby", a));
            String ch = channels(a);
            if (!ch.isEmpty()) out.add(new Mark(0, ch, ch));
            return out;
        }
        out.add(new Mark(0, a, a));
        return out;
    }

    /**
     * The marks the channel's logo carries beside its name, only what the stream itself has, in white: 4K (its logo),
     * the HDR's logo (Dolby Vision, HDR10, HDR10+, HLG), the sound's: Dolby Atmos's logo; Dolby's logo for Dolby's other
     * sound (Digital, Digital Plus, TrueHD, AC-4) with its surround channels; DTS; 5.1 or 7.1; Stereo. Nothing for HD or
     * SD pictures, mono or sound not known. Pure.
     */
    static List<Mark> logo(String video, String hdr, String audio) {
        List<Mark> out = new ArrayList<>();
        if ("4K".equals(video == null ? "" : video.trim())) out.add(new Mark(R.drawable.fmt_4k, "4K", "4K Ultra HD"));
        Mark h = hdr(hdr);
        if (h != null) out.add(h);
        String a = audio == null ? "" : audio.trim(), ch = channels(a);
        boolean surround = ch.equals("5.1") || ch.equals("7.1");
        if (a.startsWith("Dolby Atmos")) {
            out.add(new Mark(R.drawable.fmt_dolby_atmos, "Dolby Atmos", "Dolby Atmos"));
        } else if (a.startsWith("Dolby")) {
            out.add(new Mark(R.drawable.fmt_dolby, "Dolby", a.replace(" " + ch, "").trim()));
            if (surround) out.add(new Mark(0, ch, ch));
        } else if (a.startsWith("DTS")) {
            out.add(new Mark(0, a.split(" ")[0], a.split(" ")[0]));
            if (surround) out.add(new Mark(0, ch, ch));
        } else if (surround) {
            out.add(new Mark(0, ch, ch));
        } else if (ch.equals("Stereo")) {
            out.add(new Mark(0, "Stereo", "Stereo"));
        }
        return out;
    }

    /** The channels at the end of MediaTags' words ("Dolby Digital+ 5.1" → "5.1"), or "". Pure. */
    static String channels(String audio) {
        String a = audio == null ? "" : audio.trim();
        for (String c : new String[]{"7.1", "5.1", "Stereo", "Mono"}) {
            if (a.endsWith(" " + c)) return c;
        }
        int at = a.lastIndexOf(' ');
        String last = at < 0 ? "" : a.substring(at + 1);
        return last.endsWith("ch") || last.matches("\\d+") ? last : "";
    }

    /** Spoken all together, for the row's description. Pure. */
    static String spoken(List<Mark> marks) {
        StringBuilder b = new StringBuilder();
        for (Mark m : marks) {
            if (b.length() > 0) b.append(", ");
            b.append(m.spoken);
        }
        return b.toString();
    }

    // ---- the views ------------------------------------------------------------------------------------------------

    /**
     * The marks as a row of boxes boxPx tall (the words textSp in size), gapPx apart, wrapping on to more lines when
     * they don't fit; null for none.
     */
    static View row(Context c, List<Mark> marks, int boxPx, float textSp, int gapPx) {
        if (marks == null || marks.isEmpty()) return null;
        Flow row = new Flow(c, gapPx, Math.max(1, gapPx * 2 / 3));
        for (Mark m : marks) row.addView(box(c, m, boxPx, textSp));
        row.setContentDescription(spoken(marks));
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        return row;
    }

    /**
     * One mark in its outlined box, boxPx tall and BOX_W times that wide, every box the same (the family: "make the boxes
     * narrower and tighter"): its logo filling the room inside (a long one, over LONG times its height, as its mark and a
     * short bold word: Dolby's double D and VISION or ATMOS, never a squashed wordmark), or its words textSp in size (made
     * smaller only to fit).
     */
    static View box(Context c, Mark m, int boxPx, float textSp) {
        MarkBox b = new MarkBox(c, m, boxPx, textSp);
        b.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return b;
    }

    /** Every box's width as times its height; the room inside (each side, above and below) as times its height. */
    static final float BOX_W = 2.6f, PAD_X = 7f / 30f, PAD_Y = 4f / 30f;
    /** A logo longer than this is drawn as its mark and a word; the mark's height and the gap after it (times the box's). */
    static final float LONG = 4f, ICON_H = 18f / 30f, ICON_GAP = 2.5f / 30f;

    /** Pure: a long logo's word beside its mark (VISION, ATMOS, HDR10, HDR10+, UHD); null for one drawn whole. */
    static String word(int logo) {
        if (logo == R.drawable.fmt_dolby_vision) return "VISION";
        if (logo == R.drawable.fmt_dolby_atmos) return "ATMOS";
        if (logo == R.drawable.fmt_hdr10) return "HDR10";
        if (logo == R.drawable.fmt_hdr10plus) return "HDR10+";
        if (logo == R.drawable.fmt_4k) return "UHD";
        return null;
    }

    /** Pure: how much of a long logo is its mark at its left, as times its height (Dolby's double D, HDR's colours, 4K's chip). */
    static float iconOf(int logo) {
        if (logo == R.drawable.fmt_hdr10 || logo == R.drawable.fmt_hdr10plus) return 129f / 106f;
        if (logo == R.drawable.fmt_4k) return 186f / 128f;
        return 70f / 64f;
    }

    /** Pure: a box's width for its height. */
    static int boxWidth(int boxPx) {
        return Math.round(boxPx * BOX_W);
    }

    private static final java.util.Map<Integer, android.graphics.Bitmap> LOGOS = new java.util.HashMap<>();

    private static synchronized android.graphics.Bitmap logo(Context c, int res) {
        if (LOGOS.containsKey(res)) return LOGOS.get(res);
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inScaled = false;
        android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeResource(c.getResources(), res, o);
        LOGOS.put(res, b);
        return b;
    }

    /** One mark's box, drawn: its outline, then its logo, its mark and word, or its words. */
    static final class MarkBox extends View {
        final Mark mark;
        private final int boxPx;
        private final android.graphics.Paint line = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                pic = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        private final android.text.TextPaint text = new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF r = new android.graphics.RectF();
        private final android.graphics.Rect src = new android.graphics.Rect();

        MarkBox(Context c, Mark m, int boxPx, float textSp) {
            super(c);
            mark = m;
            this.boxPx = boxPx;
            line.setStyle(android.graphics.Paint.Style.STROKE);
            // A line 1.5dp wide on a box 22dp tall, in step with the box's size.
            line.setStrokeWidth(Math.max(1, Math.round(boxPx * 0.068f)));
            line.setColor(0xBFFFFFFF);
            text.setColor(0xFFFFFFFF);
            text.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
            text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSp, c.getResources().getDisplayMetrics()));
            setContentDescription(m.spoken);
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(boxWidth(boxPx), boxPx);
        }

        /** Tests: whether it is drawn as a long logo's mark and word, and that word. */
        String drawnWord() {
            return mark.logo != 0 && longLogo() ? word(mark.logo) : null;
        }

        private boolean longLogo() {
            android.graphics.Bitmap b = logo(getContext(), mark.logo);
            return b != null && word(mark.logo) != null && b.getWidth() > LONG * b.getHeight();
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), sw = line.getStrokeWidth();
            r.set(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f);
            c.drawRoundRect(r, h * 0.2f, h * 0.2f, line);
            float cy = h / 2f, mid = w / 2f;
            android.graphics.Bitmap b = mark.logo != 0 ? logo(getContext(), mark.logo) : null;
            if (b != null && longLogo()) {
                // Its mark (the left of the logo), then its word at the words' size, condensed a little.
                String word = word(mark.logo);
                text.setLetterSpacing(-0.03f);
                float ih = h * ICON_H, iw = ih * iconOf(mark.logo), gap = h * ICON_GAP, tw = text.measureText(word);
                float room = w - h * PAD_Y * 2f, k = Math.min(1f, room / (iw + gap + tw));
                float left = mid - (iw + gap + tw) * k / 2f;
                src.set(0, 0, Math.min(b.getWidth(), Math.round(b.getHeight() * iconOf(mark.logo))), b.getHeight());
                r.set(left, cy - ih * k / 2f, left + iw * k, cy + ih * k / 2f);
                c.drawBitmap(b, src, r, pic);
                float tx = left + (iw + gap) * k;
                c.save();
                c.scale(k, k, tx, cy);
                c.drawText(word, tx, cy - (text.descent() + text.ascent()) / 2f, text);
                c.restore();
            } else if (b != null) {
                float roomW = w - h * PAD_X * 2f, roomH = h - h * PAD_Y * 2f;
                float k = Math.min(roomW / b.getWidth(), roomH / b.getHeight()), bw = b.getWidth() * k, bh = b.getHeight() * k;
                r.set(mid - bw / 2f, cy - bh / 2f, mid + bw / 2f, cy + bh / 2f);
                c.drawBitmap(b, null, r, pic);
            } else {
                text.setLetterSpacing(0.04f);
                float roomW = w - h * PAD_X * 2f, tw = text.measureText(mark.words), k = tw > roomW ? roomW / tw : 1f;
                c.save();
                c.scale(k, k, mid, cy);
                c.drawText(mark.words, mid - tw / 2f, cy - (text.descent() + text.ascent()) / 2f, text);
                c.restore();
            }
        }
    }

    /** Its children side by side, gapX apart, on to the next line (gapY below) when the next doesn't fit. */
    static final class Flow extends ViewGroup {
        private final int gapX, gapY;
        /** Each line centred in the width (else from the start). */
        private boolean centre;

        /** With the marks' own gaps: 6dp across, 4dp between lines. */
        Flow(Context c) {
            this(c, Math.round(6 * c.getResources().getDisplayMetrics().density), Math.round(4 * c.getResources().getDisplayMetrics().density));
        }

        Flow(Context c, int gapX, int gapY) {
            super(c);
            this.gapX = gapX;
            this.gapY = gapY;
        }

        /** Each line centred in the width (the cover page's lines under Play on a phone). */
        void setCentre(boolean on) {
            centre = on;
            requestLayout();
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int mode = MeasureSpec.getMode(widthSpec);
            int room = mode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE
                    : MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, line = 0, widest = 0;
            int childWidth = MeasureSpec.makeMeasureSpec(Math.max(0, room == Integer.MAX_VALUE ? 0 : room),
                    room == Integer.MAX_VALUE ? MeasureSpec.UNSPECIFIED : MeasureSpec.AT_MOST);
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                v.measure(childWidth, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                if (x > 0 && x + w > room) {
                    y += line + gapY;
                    x = 0;
                    line = 0;
                }
                x += w;
                widest = Math.max(widest, x);
                x += gapX;
                line = Math.max(line, h);
            }
            int width = widest + getPaddingLeft() + getPaddingRight();
            int height = y + line + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int room = r - l - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, line = 0;
            List<View> row = new ArrayList<>();
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                if (x > 0 && x + w > room) {
                    place(row, y, line, room);
                    row.clear();
                    y += line + gapY;
                    x = 0;
                    line = 0;
                }
                row.add(v);
                x += w + gapX;
                line = Math.max(line, h);
            }
            place(row, y, line, room);
        }

        /** One line's boxes, each centred in the line's height (and the line in the width when centred). */
        private void place(List<View> row, int y, int line, int room) {
            int width = 0;
            for (View v : row) width += v.getMeasuredWidth() + (width > 0 ? gapX : 0);
            int x = getPaddingLeft() + (centre ? Math.max(0, (room - width) / 2) : 0);
            for (View v : row) {
                int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                int top = getPaddingTop() + y + (line - h) / 2;
                v.layout(x, top, x + w, top + h);
                x += w + gapX;
            }
        }
    }
}
