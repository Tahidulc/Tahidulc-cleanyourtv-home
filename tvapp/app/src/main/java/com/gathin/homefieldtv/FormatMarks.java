package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;

import com.gathin.broadcast.Outfit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What really plays drawn as marks, each in its own box, all the same size (the family's "I want them in boxes … all
 * the same size as other boxes"), tight round what they hold ("narrower and tighter"): one thin outlined box BOX_W
 * times its height wide for every mark, holding one thing
 * centred and scaled to fit: the format's own logo where the app has it (Outfit.format: HDR10, HDR10+, Dolby Vision,
 * Dolby Atmos; Dolby's for Dolby Digital, Digital+, TrueHD and AC-4), else white letters (UHD, 4K UHD, HD, 50 FPS, 5.1,
 * 7.1, HLG, DTS, AD, DD+), or subtitles as the captions glyph. Never two things in one box ("Dolby Digital+ 5.1" is
 * three: Dolby's logo, DD+, 5.1), never a logo outside one; "Dolby Vision → HDR10" is two boxes with a small arrow
 * between. Used by the live card's badge row, the TV guide's programme panel (GuideBand: the same row, the same size),
 * the film player's chips and its tag; each word's pieces worked out once
 * and kept, nothing made a frame.
 *
 * Smoked glass (Style.smoked; the family's pick of six looks for the live card's and the guide's rows, "5 smoked
 * glass"): the same row and height, each box a pane of dark glass with a bright rim that fades down it, holding a
 * small icon and its word (a screen for the picture's size, stacked frames for frames a second, a speaker for the
 * sound's kind, two rings for its channels, a sun for HLG, a caption box and CC for subtitles; a format's own logo
 * keeps its own mark), and only as wide as what it holds.
 */
final class FormatMarks {
    private FormatMarks() {}

    /** A piece: a logo (its Outfit mark), words in a box, the captions glyph in a box, an arrow. */
    static final int LOGO = 0, TEXT = 1, SUBS = 2, ARROW = 3;

    static final class Piece {
        final int kind;
        final String what;

        /** The small icon a smoked box shows before it (iconFor), worked out once. */
        final int icon;

        Piece(int kind, String what) {
            this.kind = kind;
            this.what = what;
            this.icon = kind == SUBS ? ICON_SUBS : kind == ARROW ? ICON_NONE : iconFor(what);
        }

        @Override public String toString() {
            return (kind == LOGO ? "logo:" : kind == TEXT ? "text:" : kind == SUBS ? "subs" : "→") + (kind <= TEXT ? what : "");
        }
    }

    /** A smoked box's icons. */
    static final int ICON_NONE = -1, ICON_SCREEN = 0, ICON_FRAMES = 1, ICON_SPEAKER = 2, ICON_RINGS = 3, ICON_SUBS = 4,
            ICON_LIGHT = 5;

    /**
     * Pure: the icon for a box's words: the picture's size (UHD, 4K UHD, FHD, HD, SD, 1080P) a screen, frames a second
     * stacked frames, the sound's channels (STEREO, MONO, 5.1, 7.1) two rings, the picture's light (HLG, HDR, Dolby
     * Vision) a sun, anything else is sound (DD+, DTS, AD, Dolby) and a speaker.
     */
    static int iconFor(String what) {
        String u = what == null ? "" : what.trim().toUpperCase(Locale.ROOT);
        if (u.endsWith("FPS")) return ICON_FRAMES;
        switch (u) {
            case "UHD": case "4K UHD": case "4K": case "8K": case "QHD": case "FHD": case "HD": case "SD":
                return ICON_SCREEN;
            case "STEREO": case "MONO": case "5.1": case "7.1": case "2.0": case "2.1":
                return ICON_RINGS;
            case "HLG": case "HDR": case "SDR": case "HDR10": case "HDR10+": case "DOLBY VISION":
                return ICON_LIGHT;
            default:
                return LINES_WORD.matcher(u).matches() ? ICON_SCREEN : ICON_SPEAKER;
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
        // A line count keeps its small p or i ("1080p", "1080i").
        if (LINES_WORD.matcher(u).matches()) {
            out.add(new Piece(TEXT, u.toLowerCase(Locale.ROOT)));
            return;
        }
        Matcher m = CHANNELS.matcher(u);
        if (m.matches()) {
            out.add(new Piece(TEXT, m.group(1).trim()));
            out.add(new Piece(TEXT, m.group(2)));
        } else {
            out.add(new Piece(TEXT, u));
        }
    }

    private static final Pattern LINES_WORD = Pattern.compile("\\d{3,4}[PI]");
    private static final Pattern CHANNELS =Pattern.compile("(.*\\S)\\s+(7\\.1|5\\.1|STEREO|MONO)");

    // ---- the picture's quality: its lines or its name (Settings › Playback › Picture) ----------------------------------

    /** The usual picture heights: a height within SNAP of one is that one (1088 is 1080p). */
    static final int[] LINES = {4320, 2160, 1440, 1080, 720, 576, 480, 360, 240};
    static final int SNAP = 12;

    /** Pure: a picture's height as its lines: the usual one it is (within SNAP), else its own (900, 540, 800). */
    static int snap(int lines) {
        for (int l : LINES) if (Math.abs(lines - l) <= SNAP) return l;
        return lines;
    }

    /** Pure: whether a quality's name is 4K's (UHD, 4K, 4K UHD). */
    static boolean uhd(String name) {
        String u = name == null ? "" : name.toUpperCase(Locale.ROOT).trim();
        return u.equals("UHD") || u.equals("4K") || u.equals("4K UHD") || u.equals("2160P");
    }

    /** Pure: the lines a quality's name says (UHD and 4K 2160, QHD 1440, FHD 1080, HD 720, SD 576); 0 for none. */
    static int declared(String name) {
        String u = name == null ? "" : name.toUpperCase(Locale.ROOT).trim();
        if (uhd(u)) return 2160;
        switch (u) {
            case "QHD": return 1440;
            case "FHD": return 1080;
            case "HD": return 720;
            case "SD": return 576;
            default: return 0;
        }
    }

    /**
     * Pure: the quality's mark: for a picture of that name (UHD, QHD, FHD, HD, SD, or as the film player names it: 4K UHD,
     * 1080p) lines high (0: not known, the lines its name says), interlaced or not: its lines ("1080p", "1080i", "900p",
     * "2160p"), or with names (Quality labels: Names) its name, UHD, QHD, FHD, HD or SD (nameOf), a plain box of words.
     */
    static String quality(String name, int lines, boolean interlaced, boolean names) {
        if (name == null || name.isEmpty()) return "";
        if (names) return nameOf(name, lines);
        int l = lines > 0 ? snap(lines) : declared(name);
        if (l <= 0 && name.matches("\\d{3,4}[pPiI]")) return name.toLowerCase(Locale.ROOT);
        return l <= 0 ? name : l + (interlaced ? "i" : "p");
    }

    /** As above, as Settings has it now (progressive: the players don't say). */
    static String quality(String name, int lines) {
        return quality(name, lines, false, com.gathin.homefieldtv.prefs.Look.qualityNames);
    }

    /**
     * Pure: a quality's name: UHD for 4K (4K, 4K UHD, 2160p and any height from 1500: a scope film, 1600), QHD, FHD (1080p, 1080i, from 900),
     * HD (720p, from 650), SD under that; by its height when known, else by its name; a name not known as it is.
     */
    static String nameOf(String name, int lines) {
        String u = name == null ? "" : name.toUpperCase(Locale.ROOT).trim();
        // A name already: as it is (4K's, UHD).
        if (uhd(u)) return "UHD";
        if (u.equals("QHD") || u.equals("FHD") || u.equals("HD") || u.equals("SD")) return u;
        int l = lines > 0 ? lines : declared(u);
        if (l <= 0 && u.matches("\\d{3,4}[PI]")) l = Integer.parseInt(u.substring(0, u.length() - 1));
        if (l <= 0) return name;
        return l >= 1500 ? "UHD" : l >= 1300 ? "QHD" : l >= 900 ? "FHD" : l >= 650 ? "HD" : "SD";
    }

    /**
     * Pure: the marks a channel's own name (as the playlist gives it) says, in the badge row's order, for a channel whose
     * stream isn't playing: its quality (UHD, 4K or 2160p: 2160p; FHD or 1080p: 1080p; 1080i; HD or 720p: 720p; SD: 576p;
     * or their names, as Settings says), its HDR
     * (HDR10+, HDR10, DV for Dolby Vision, HLG, else HDR), its frames a second (fps as last seen, else as the name says:
     * "50FPS"), its sound (ATMOS, 7.1, 5.1); into out (cleared). "UK: Sky Cinema UHD HDR" gives UHD, HDR.
     */
    static void fromName(String name, int fps, List<String> out) {
        out.clear();
        String n = " " + (name == null ? "" : name).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9+.]+", " ") + " ";
        // Its quality as its lines (2160p, 1080p, 1080i, 720p, 576p) or its name, as Settings says.
        if (has(n, "UHD") || has(n, "4K") || has(n, "2160P")) out.add(quality("UHD", 0));
        else if (has(n, "1080I")) out.add(quality("FHD", 1080, true, com.gathin.homefieldtv.prefs.Look.qualityNames));
        else if (has(n, "FHD") || has(n, "1080P")) out.add(quality("FHD", 0));
        else if (has(n, "HD") || has(n, "720P")) out.add(quality("HD", 0));
        else if (has(n, "SD") || has(n, "576P") || has(n, "480P")) out.add(quality("SD", has(n, "480P") ? 480 : 0));
        if (has(n, "HDR10+")) out.add("HDR10+");
        else if (has(n, "HDR10")) out.add("HDR10");
        else if (has(n, "DV") || n.contains(" DOLBY VISION ") || has(n, "DOVI")) out.add("DV");
        else if (has(n, "HLG")) out.add("HLG");
        else if (has(n, "HDR")) out.add("HDR");
        if (fps <= 0) {
            Matcher m = FPS.matcher(n);
            if (m.find()) fps = Integer.parseInt(m.group(1));
        }
        if (fps > 0) out.add(fps + " FPS");
        if (has(n, "ATMOS")) out.add("ATMOS");
        else if (has(n, "7.1")) out.add("7.1");
        else if (has(n, "5.1")) out.add("5.1");
    }

    private static boolean has(String spaced, String word) {
        return spaced.contains(" " + word + " ");
    }

    private static final Pattern FPS = Pattern.compile(" (\\d{2,3}) ?FPS ");

    /**
     * Every box's width, as times its height: one width for all, tight round the widest words ("50 FPS"), 78 px on a box
     * 30 high (the family: "the boxes … are too wide and have too much free space. Make the boxes narrower and
     * tighter"); the room inside it (PAD_X each side, PAD_Y above and below: 64 x 22 on a box 30 high), and the gap
     * between boxes, all as times its height.
     */
    static final float BOX_W = 2.6f, PAD_X = 7f / 30f, PAD_Y = 4f / 30f, GAP = 8f / 30f;

    /** A logo longer than this (as times its height) is drawn as its mark and a word (iconWord). */
    static final float LONG = 4f;
    /** The mark's height and the gap after it (as times the box's height), the words' spacing then, the room kept each side of the two. */
    static final float ICON_H = 17f / 30f, ICON_GAP = 2f / 30f, WORD_SPACING = -0.07f, PAD_WORD = 3f / 30f;

    /** Pure: a long logo's word beside its mark: VISION, ATMOS, HDR10, HDR10+; null for one drawn whole. */
    static String word(String logo) {
        if (logo == null) return null;
        switch (logo) {
            case "DOLBY VISION": return "VISION";
            case "DOLBY ATMOS": return "ATMOS";
            case "HDR10": return "HDR10";
            case "HDR10+": return "HDR10+";
            default: return null;
        }
    }

    /**
     * Pure: how much of a long logo is its mark, as times the logo's height (at its left: Dolby's double D, 70 of 64;
     * HDR10's colours, 129 of 106).
     */
    static float iconOf(String logo) {
        return logo != null && logo.startsWith("DOLBY") ? 70f / 64f : 129f / 106f;
    }

    /**
     * Pure: a long logo's mark and word in a box w wide and h high (screen px), PAD_WORD in from each side: {the mark's
     * height, its width, the word's width, the scale both are drawn at (1: as they are; less only if they wouldn't fit)}.
     */
    static float[] iconWordLayout(String logo, String word, float w, float h, TextPaint p) {
        float ih = h * ICON_H, iw = ih * iconOf(logo), tw = p.measureText(word), room = w - h * PAD_WORD * 2f;
        float all = iw + h * ICON_GAP + tw;
        return new float[]{ih, iw, tw, all > room ? room / all : 1f};
    }

    /** A long logo's mark (the left of its picture) and its word, centred in the box from x, w wide. */
    private static void iconWord(Canvas c, Bitmap b, String logo, String word, float x, float w, float cy, Style s) {
        float h = Ui.f(s.h);
        float[] l = iconWordLayout(logo, word, w, h, s.word);
        float ih = l[0] * l[3], iw = l[1] * l[3], gap = h * ICON_GAP * l[3], tw = l[2] * l[3];
        float left = x + (w - iw - gap - tw) / 2f;
        s.src.set(0, 0, Math.min(b.getWidth(), Math.round(b.getHeight() * iconOf(logo))), b.getHeight());
        s.r.set(left, cy - ih / 2f, left + iw, cy + ih / 2f);
        c.drawBitmap(b, s.src, s.r, s.pic);
        float tx = left + iw + gap;
        c.save();
        c.scale(l[3], l[3], tx, cy);
        OkKey.text(c, word, tx, Type.centred(s.word, cy), s.word);
        c.restore();
    }

    /** A row's paints and sizes: the boxes' height and the gap between them (design px). */
    static final class Style {
        final float h, gap;
        final TextPaint text;
        final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        final android.graphics.Rect src = new android.graphics.Rect();
        /** A long logo's word beside its mark ("VISION", "ATMOS"): the words' size, a little condensed. */
        final TextPaint word;

        /** Smoked glass boxes (the class comment) rather than outlined ones. */
        final boolean smoked;
        /** Smoked: the pane, its rim, the lift under it, an icon's lines and its solid parts; each box's width, kept. */
        final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG),
                shade = new Paint(Paint.ANTI_ALIAS_FLAG), iconLine = new Paint(Paint.ANTI_ALIAS_FLAG),
                iconFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final IdentityHashMap<Piece, float[]> widths = new IdentityHashMap<>();
        /** The height (screen px) the pane's and rim's shading were made for. */
        private float shadedFor = -1f;

        /** h: the boxes' height (design px), the words' colour, the outline's. */
        Style(float h, int ink, int outline) {
            this(h, ink, outline, false);
        }

        /** Smoked glass boxes h high (design px), their words and icons in ink. */
        static Style smoked(float h, int ink) {
            return new Style(h, ink, 0, true);
        }

        private Style(float h, int ink, int outline, boolean smoked) {
            this.h = h;
            this.smoked = smoked;
            this.gap = smoked ? h * SMOKED_GAP : Math.max(6f, h * GAP);
            text = Type.paint(h * (smoked ? SMOKED_TEXT : 0.5f), smoked ? Type.SEMIBOLD : Type.BOLD, ink);
            text.setLetterSpacing(smoked ? 0.037f : 0.05f);
            word = Type.paint(h * (smoked ? SMOKED_TEXT : 0.5f), Type.BOLD, ink);
            word.setLetterSpacing(WORD_SPACING);
            line.setStyle(Paint.Style.STROKE);
            line.setColor(outline);
            pic.setColor(ink);
            rim.setStyle(Paint.Style.STROKE);
            shade.setColor(SMOKED_SHADE);
            iconLine.setStyle(Paint.Style.STROKE);
            iconLine.setStrokeCap(Paint.Cap.ROUND);
            iconLine.setStrokeJoin(Paint.Join.ROUND);
            iconLine.setStrokeWidth(1.9f);
            iconLine.setColor(ink);
            iconLine.setAlpha(Math.round(((ink >>> 24) & 0xFF) * SMOKED_ICON_INK));
            iconFill.setColor(ink);
            iconFill.setAlpha(Math.round(((ink >>> 24) & 0xFF) * SMOKED_ICON_INK));
        }

        /** The pane's and the rim's shading for boxes h screen px high: made once, again only if the height changes. */
        void shaded(float h) {
            if (h == shadedFor) return;
            shadedFor = h;
            glass.setShader(new LinearGradient(0f, 0f, 0f, h, SMOKED_TOP, SMOKED_FOOT, Shader.TileMode.CLAMP));
            rim.setShader(new LinearGradient(0f, 0f, 0f, h, SMOKED_RIM_TOP, SMOKED_RIM_FOOT, Shader.TileMode.CLAMP));
        }
    }

    /**
     * Smoked glass, as times the box's height (30 in the mock-up): the corners' radius 9, 10 kept each side, the icon
     * 16 with 6 after it, a logo's mark 16 with 5 after it, a logo drawn whole 14 high, the words 13.5, 6 between boxes,
     * the lift under the pane 2 down.
     */
    static final float SMOKED_R = 9f / 30f, SMOKED_PAD = 10f / 30f, SMOKED_ICON = 16f / 30f, SMOKED_ICON_GAP = 6f / 30f,
            SMOKED_MARK_GAP = 5f / 30f, SMOKED_LOGO_H = 14f / 30f, SMOKED_TEXT = 13.5f / 30f, SMOKED_GAP = 6f / 30f,
            SMOKED_LIFT = 2f / 30f, SMOKED_ICON_INK = 0.84f;
    /**
     * The pane: near-black blue glass a little lighter at its top (a light from above), over whatever is behind it; its
     * rim bright at the top and faint at the foot; the lift a soft dark line under it. (No blur: the panels behind the
     * rows are flat, and a blur a frame is what a TV cannot spare.)
     */
    static final int SMOKED_TOP = 0x8F10141C, SMOKED_FOOT = 0x8F05070B, SMOKED_RIM_TOP = 0x8AFFFFFF,
            SMOKED_RIM_FOOT = 0x33FFFFFF, SMOKED_SHADE = 0x38000000;

    /**
     * The icons' lines and solid parts on a 24-unit square (our own drawings), made once, the first time one is drawn
     * (so the pure parts of this class need no graphics).
     */
    private static final class Icons {
        static final Path[] LINES = new Path[6], SOLIDS = new Path[6];

        static {
            Path p = new Path();
            p.addRoundRect(3f, 5f, 21f, 17f, 2.4f, 2.4f, Path.Direction.CW);
            p.moveTo(8.5f, 20.4f);
            p.lineTo(15.5f, 20.4f);
            LINES[ICON_SCREEN] = p;
            p = new Path();
            p.addRoundRect(8.5f, 6f, 21f, 18f, 2.2f, 2.2f, Path.Direction.CW);
            p.moveTo(5.6f, 8f);
            p.lineTo(5.6f, 16f);
            p.moveTo(2.6f, 9.6f);
            p.lineTo(2.6f, 14.4f);
            LINES[ICON_FRAMES] = p;
            p = new Path();
            p.moveTo(15.4f, 8.8f);
            p.quadTo(17.4f, 12f, 15.4f, 15.2f);
            p.moveTo(18.2f, 6.2f);
            p.quadTo(22f, 12f, 18.2f, 17.8f);
            LINES[ICON_SPEAKER] = p;
            p = new Path();
            p.moveTo(3.5f, 9.6f);
            p.lineTo(7.6f, 9.6f);
            p.lineTo(12.2f, 5.6f);
            p.lineTo(12.2f, 18.4f);
            p.lineTo(7.6f, 14.4f);
            p.lineTo(3.5f, 14.4f);
            p.close();
            SOLIDS[ICON_SPEAKER] = p;
            p = new Path();
            p.addCircle(8.6f, 12f, 5.6f, Path.Direction.CW);
            p.addCircle(15.4f, 12f, 5.6f, Path.Direction.CW);
            LINES[ICON_RINGS] = p;
            p = new Path();
            p.addRoundRect(2.6f, 5f, 21.4f, 19f, 3f, 3f, Path.Direction.CW);
            p.moveTo(6.6f, 11f);
            p.lineTo(10.2f, 11f);
            p.moveTo(13.2f, 11f);
            p.lineTo(17.4f, 11f);
            p.moveTo(6.6f, 15f);
            p.lineTo(14.4f, 15f);
            LINES[ICON_SUBS] = p;
            p = new Path();
            p.addCircle(12f, 12f, 3.6f, Path.Direction.CW);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * i / 4.0;
                float cx = (float) Math.cos(a), sy = (float) Math.sin(a);
                p.moveTo(12f + cx * 6.6f, 12f + sy * 6.6f);
                p.lineTo(12f + cx * 9.2f, 12f + sy * 9.2f);
            }
            LINES[ICON_LIGHT] = p;
        }
    }

    /** An icon size screen px square with its top left at x, y. */
    private static void icon(Canvas c, int icon, float x, float y, float size, Style s) {
        if (icon < 0 || icon >= Icons.LINES.length) return;
        c.save();
        c.translate(x, y);
        c.scale(size / 24f, size / 24f);
        if (Icons.SOLIDS[icon] != null) c.drawPath(Icons.SOLIDS[icon], s.iconFill);
        if (Icons.LINES[icon] != null) c.drawPath(Icons.LINES[icon], s.iconLine);
        c.restore();
    }

    /** A smoked box's words: CC for subtitles, else what it holds. */
    static String smokedWords(Piece p) {
        return p.kind == SUBS ? "CC" : p.what;
    }

    /**
     * A smoked box's width (screen px), as wide as what it holds with SMOKED_PAD each side: a long logo's mark and
     * word, a logo drawn whole, else an icon and words. Worked out once a box and kept.
     */
    private static float smokedWidth(Context ctx, Piece p, Style s) {
        float[] kept = s.widths.get(p);
        if (kept != null) return kept[0];
        float h = Ui.f(s.h), inside;
        Bitmap b = p.kind == LOGO && ctx != null ? Outfit.format(ctx, p.what) : null;
        String said = b != null && b.getWidth() > LONG * b.getHeight() ? word(p.what) : null;
        if (said != null) {
            inside = h * SMOKED_ICON * iconOf(p.what) + h * SMOKED_MARK_GAP + s.word.measureText(said);
        } else if (b != null) {
            inside = h * SMOKED_LOGO_H * b.getWidth() / Math.max(1, b.getHeight());
        } else {
            inside = h * (SMOKED_ICON + SMOKED_ICON_GAP) + s.text.measureText(smokedWords(p));
        }
        float w = (float) Math.ceil(inside + h * SMOKED_PAD * 2f);
        if (ctx != null) s.widths.put(p, new float[]{w});
        return w;
    }

    /** One smoked box from x on cy, w wide: the pane, its rim, then what it holds from the left. */
    private static void smoked(Canvas c, Context ctx, Piece p, float x, float cy, float w, Style s) {
        float h = Ui.f(s.h), top = cy - h / 2f, r = h * SMOKED_R, sw = Math.max(1f, Ui.f(1f));
        s.shaded(h);
        s.r.set(x, top + h * SMOKED_LIFT, x + w, top + h + h * SMOKED_LIFT);
        c.drawRoundRect(s.r, r, r, s.shade);
        c.save();
        c.translate(0f, top);
        s.r.set(x, 0f, x + w, h);
        c.drawRoundRect(s.r, r, r, s.glass);
        s.rim.setStrokeWidth(sw);
        s.r.set(x + sw / 2f, sw / 2f, x + w - sw / 2f, h - sw / 2f);
        c.drawRoundRect(s.r, r - sw / 2f, r - sw / 2f, s.rim);
        c.restore();
        float tx = x + h * SMOKED_PAD, ic = h * SMOKED_ICON;
        Bitmap b = p.kind == LOGO ? Outfit.format(ctx, p.what) : null;
        String said = b != null && b.getWidth() > LONG * b.getHeight() ? word(p.what) : null;
        if (said != null) {
            float iw = ic * iconOf(p.what);
            s.src.set(0, 0, Math.min(b.getWidth(), Math.round(b.getHeight() * iconOf(p.what))), b.getHeight());
            s.r.set(tx, cy - ic / 2f, tx + iw, cy + ic / 2f);
            c.drawBitmap(b, s.src, s.r, s.pic);
            OkKey.text(c, said, tx + iw + h * SMOKED_MARK_GAP, Type.centred(s.word, cy), s.word);
        } else if (b != null) {
            float bh = h * SMOKED_LOGO_H, bw = bh * b.getWidth() / Math.max(1, b.getHeight());
            s.r.set(tx, cy - bh / 2f, tx + bw, cy + bh / 2f);
            c.drawBitmap(b, null, s.r, s.pic);
        } else {
            icon(c, p.icon, tx, cy - ic / 2f, ic, s);
            OkKey.text(c, smokedWords(p), tx + ic + h * SMOKED_ICON_GAP, Type.centred(s.text, cy), s.text);
        }
    }

    /** One piece's width (screen px): every box alike; an arrow its own small width. */
    static float width(Piece p, Style s) {
        return width(null, p, s);
    }

    /** The same; a smoked box is as wide as what it holds (ctx: for a logo's own shape). */
    static float width(Context ctx, Piece p, Style s) {
        if (p.kind == ARROW) return s.text.measureText("→") + Ui.f(s.gap);
        return s.smoked ? smokedWidth(ctx, p, s) : Ui.f(s.h * BOX_W);
    }

    /** A word's boxes' width, gap apart. */
    static float width(Context c, String word, Style s) {
        List<Piece> ps = pieces(word);
        float w = 0f;
        for (int i = 0; i < ps.size(); i++) w += width(c, ps.get(i), s) + (i > 0 ? Ui.f(s.gap) : 0f);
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
            float w = width(ctx, p, s);
            if (p.kind == ARROW) {
                OkKey.text(c, "→", x + Ui.f(s.gap) / 2f, Type.centred(s.text, cy), s.text);
                x += w;
                continue;
            }
            if (s.smoked) {
                smoked(c, ctx, p, x, cy, w, s);
                x += w;
                continue;
            }
            float sw = Math.max(1f, Ui.f(1.5f));
            s.line.setStrokeWidth(sw);
            s.r.set(x + sw / 2f, cy - h / 2f + sw / 2f, x + w - sw / 2f, cy + h / 2f - sw / 2f);
            c.drawRoundRect(s.r, Ui.f(s.h * 0.2f), Ui.f(s.h * 0.2f), s.line);
            // The room inside: a logo as tall as it (or as wide, the long Dolby ones), the words within it.
            float roomW = w - Ui.f(s.h * PAD_X * 2f), roomH = h - Ui.f(s.h * PAD_Y * 2f), mid = x + w / 2f;
            Bitmap b = p.kind == LOGO ? Outfit.format(ctx, p.what) : null;
            String said = b != null && b.getWidth() > LONG * b.getHeight() ? word(p.what) : null;
            if (said != null) {
                // A long logo (Dolby Vision's, Atmos's, HDR10's): its mark alone, then its word, never squashed small.
                iconWord(c, b, p.what, said, x, w, cy, s);
            } else if (b != null) {
                float k = Math.min(roomW / b.getWidth(), roomH / b.getHeight());
                float bw = b.getWidth() * k, bh = b.getHeight() * k;
                s.r.set(mid - bw / 2f, cy - bh / 2f, mid + bw / 2f, cy + bh / 2f);
                c.drawBitmap(b, null, s.r, s.pic);
            } else if (p.kind == SUBS) {
                RoundButton.glyph(c, Dark.CAPTIONS, mid, cy, roomH, s.text.getColor());
            } else {
                float tw = s.text.measureText(p.what), k = tw > roomW ? roomW / tw : 1f;
                c.save();
                c.scale(k, k, mid, cy);
                OkKey.text(c, p.what, mid - tw / 2f, Type.centred(s.text, cy), s.text);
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
