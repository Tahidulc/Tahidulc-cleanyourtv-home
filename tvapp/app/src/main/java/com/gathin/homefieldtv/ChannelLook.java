package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import com.gathin.broadcast.LogoTile;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.LogoPack;
import com.gathin.homefieldtv.prefs.ChannelEdits;

/**
 * A channel's cell, the logo alone, as the family asked ("I don't want channels numbers now. Also where the channel
 * logo is, I don't want a box around the logo and also get rid of the channel title and just stretch the logos to fill
 * the box but make it look good so it looks natural and not stretched"): wherever a channel's cell is drawn (the guide's
 * channel column, the channel list, the shelf guide's labels) it holds only the channel's logo, with no
 * number, no tile round it and no name, scaled up to fill the cell with the same room on every side (PAD of its shorter
 * side), centred, its own shape kept exactly (a wide logo fills the width, a tall one the height), read sharp from the
 * logo itself at the size drawn (Logos.drawCell: Pics' CELL modes). The channel's marks (▶ playing, its HD, the
 * catch-up mark, the favourite's star) are small quiet icons in the cell's right-hand corner, clear of the logo.
 *
 * <p>Behind it, as Settings › Appearance › Logos › Behind logos says: Logo's colour (as it comes): the cell filled with
 * the logo's own row colour (the shared rule, LogoColour) held to 07's approved deep, opaque shade (Logos.Tint.row), so
 * a pale logo stands out on it, falling softly from top to foot, a line of light along its top, a hairline round it and
 * a soft shadow under it; a logo with no real colour (or not read yet) on the neutral slate. None: nothing behind, the
 * logo on the plain 07 row (the halo rule for a faint one). Black tile: the cell black, the logo made ready for black.
 * Where the remote is, 07's focus on any of them: the cell lifts (1.035) with a 3 px white ring just outside it, a deep
 * shadow and a soft white glow. The channel's number is not drawn; the screens give it to accessibility (their content
 * descriptions), and number entry with the remote is as it was.
 *
 * <pre>
 *   ChannelLook.cell(c, cell, radius, channel, up, marks, quality, reserve, redraw)   cell: screen px; up: 0 to 1 (a
 *                       Lift07's value, so the focus follows 07's springy ease); marks: PLAYING | ARCHIVE | FAVOURITE;
 *                       quality: "HD", "4K" or ""; reserve: keep the marks' corner clear of the logo in every cell of
 *                       this kind (so every logo in a column is laid out alike, read once at one size)
 *   ChannelLook.logoBox(cell, reserve, out)                       where the logo goes (screen px)
 *   ChannelLook.lifted(cell, up, out)                             where the lifted cell is
 *   ChannelLook.colour(channel)                                   the cell's colour (its middle; 0: nothing behind)
 * </pre>
 *
 * Drawing makes nothing new: kept paints, the logo one picture read once at its box's size.
 */
final class ChannelLook {
    private ChannelLook() {}

    static final int PLAYING = 1, ARCHIVE = 2, FAVOURITE = 4;
    /** The room round the logo: this share of the cell's shorter side, the same on every side. */
    static final float PAD = 0.12f;
    /** The marks (design px): an icon's size, the column they stand in at the right, the gap to the logo, between them. */
    static final float MARK = 13f, MARKS_W = 22f, MARK_GAP = 6f, MARK_STEP = 5f;
    /** The quiet marks' colour (HD, catch-up), and the strong ones' opacity (▶ red, ★ amber). */
    static final int QUIET = 0xA8FFFFFF;
    static final int STRONG_ALPHA = 0xE6;

    private static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG), EDGE = new Paint(Paint.ANTI_ALIAS_FLAG),
            RING = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF R = new RectF(), O = new RectF(), B = new RectF();
    private static float preparedFor = -1f;
    /** The name in a logo's place (a channel with no logo at all), and a mark's HD; made on first use (Type is ready). */
    private static TextPaint nameP, chipP;
    private static TextFit names;

    static {
        EDGE.setStyle(Paint.Style.STROKE);
        RING.setStyle(Paint.Style.STROKE);
    }

    /** The cell's colours for a channel: its logo's (the slate's while it is read), or null when nothing is behind it. */
    static Logos.Tint tint(Channel ch) {
        Logos.Tint fixed = Logos.fixedTint();
        if (fixed != null) return fixed;
        if (Logos.behind() != Logos.COLOUR) return null;
        Logos.Tint t = ch == null ? null : Logos.tint(LogoPack.url(ch));
        return t == null ? Logos.Tint.WAITING : t;
    }

    /** The cell's colour (its middle): the logo's deep row, black for Black tile, 0 for None. */
    static int colour(Channel ch) {
        if (Logos.behind() == Logos.BLACK) return LogoTile.GROUND;
        Logos.Tint t = tint(ch);
        return t == null ? 0 : t.row;
    }

    /** How much the remote's cell grows (Light: not at all, its white ring alone). */
    private static float lift() {
        return Motion.light() ? 1f : Look07.CHANNEL_LIFT;
    }

    /** Where the cell is drawn lifted by up (0 to 1): grown about its middle. */
    static RectF lifted(RectF cell, float up, RectF out) {
        float k = Math.max(0f, Math.min(1.2f, up)), g = (lift() - 1f) * k;
        float dx = cell.width() * g / 2f, dy = cell.height() * g / 2f;
        out.set(cell.left - dx, cell.top - dy, cell.right + dx, cell.bottom + dy);
        return out;
    }

    /** The room round the logo in a cell (screen px). */
    static float pad(RectF cell) {
        return PAD * Math.min(cell.width(), cell.height());
    }

    /** Whether a cell is laid out across (its marks in a column at its right) rather than up (in a row at its top). */
    private static boolean across(RectF cell) {
        return cell.width() >= cell.height() * 1.3f;
    }

    /**
     * Where the logo goes in a cell (screen px): the cell less its room on every side; with reserve, less the marks'
     * column at both sides (or their row at the top and the foot of an upright cell), so the logo stays centred and
     * clear of the marks.
     */
    static RectF logoBox(RectF cell, boolean reserve, RectF out) {
        float p = pad(cell);
        out.set(cell.left + p, cell.top + p, cell.right - p, cell.bottom - p);
        if (reserve) {
            float m = Ui.f(MARKS_W + MARK_GAP);
            if (across(cell)) out.inset(m, 0f);
            else out.inset(0f, Ui.f(MARK + MARK_GAP));
        }
        return out;
    }

    /**
     * The channel's cell, the logo alone, lifted by up (0 resting, 1 where the remote is; a Lift07's value between), its
     * marks in its right-hand corner.
     */
    static void cell(Canvas c, RectF cell, float radius, Channel ch, float up, int marks, String quality, boolean reserve, Runnable redraw) {
        // Settings › Appearance › TV guide › Channel tiles: Tinted, the reference's.
        if (com.gathin.homefieldtv.prefs.Look.channelTiles == com.gathin.homefieldtv.prefs.Look.TILES_TINTED) {
            tinted(c, cell, radius, ch, up, marks, quality, redraw);
            return;
        }
        if (radius != preparedFor) {
            // The shadows and the glow at the sizes a cell lifts through, made once (never while a cell lifts).
            preparedFor = radius;
            float design = radius / Ui.s;
            Shadows.prepare(Look07.SH_CHANNEL, design);
            Shadows.prepare(Look07.SH_CHANNEL_UP, design);
            Shadows.prepare(Look07.GLOW_CHANNEL, design);
        }
        float k = Math.max(0f, Math.min(1f, up));
        RectF r = lifted(cell, up, O);
        float rad = radius * (r.height() / Math.max(1f, cell.height()));
        int behind = Logos.behind();
        float sw = Math.max(1f, Ui.f(1f));
        if (behind == Logos.COLOUR || Logos.fixed()) {
            Logos.Tint t = tint(ch);
            boolean slate = t.neutral;
            // Under it: its soft shadow, deep and with a white glow as it lifts. The tile is drawn whole and opaque over
            // them: their middles, hidden under it, are left out (only the soft edges that show are filled).
            Shadows.underSolid(c, r, rad, Look07.SH_CHANNEL, (slate ? 0.8f : 1f) * (1f - k));
            if (k > 0f) {
                Shadows.underSolid(c, r, rad, Look07.SH_CHANNEL_UP, k);
                Shadows.glowUnder(c, r, rad, Look07.GLOW_CHANNEL, k);
            }
            if (Motion.light()) {
                // Light: the logo's colour flat (one fill: no lit top, no fall, no edge).
                FILL.setShader(null);
                FILL.setColor(t.rowTop | 0xFF000000);
                c.drawRoundRect(r, rad, rad, FILL);
            } else {
                // The line of light along its top (CSS: inset 0 1px 0): the cell in that light, then its fall a pixel lower.
                float h = Math.max(1f, r.height() - sw);
                FILL.setShader(null);
                FILL.setColor(Theme.mix(t.rowTop, 0xFFFFFFFF, ((slate ? Look07.SLATE_TOP_LIGHT : Look07.CHANNEL_TOP_LIGHT) >>> 24) / 255f) | 0xFF000000);
                // (Only its top shows past the fall, the line and the corners' curve: filled there alone.)
                c.save();
                c.clipRect(r.left, r.top, r.right, Math.min(r.bottom, r.top + sw + rad + 1f));
                c.drawRoundRect(r, rad, rad, FILL);
                c.restore();
                // Its fall, stretched from a unit box (its corners kept round), opaque.
                FILL.setShader(t.rowFall);
                FILL.setColor(0xFF000000);
                c.save();
                c.translate(r.left, r.top + sw);
                c.scale(1f, h);
                c.drawRoundRect(0, 0, r.width(), 1f, rad, rad / h, FILL);
                c.restore();
                FILL.setShader(null);
                edge(c, r, rad, sw, slate ? Look07.SLATE_EDGE : Look07.CHANNEL_EDGE);
            }
        } else if (behind == Logos.BLACK) {
            // (The tile opaque over them, as above.)
            Shadows.underSolid(c, r, rad, Look07.SH_CHANNEL, 1f - k);
            if (k > 0f) {
                Shadows.underSolid(c, r, rad, Look07.SH_CHANNEL_UP, k);
                Shadows.glowUnder(c, r, rad, Look07.GLOW_CHANNEL, k);
            }
            FILL.setShader(null);
            FILL.setColor(LogoTile.GROUND);
            c.drawRoundRect(r, rad, rad, FILL);
            if (!Motion.light()) edge(c, r, rad, sw, Look07.SLATE_EDGE);
        } else if (k > 0f) {
            // None: the plain row; where the remote is, a soft glass under the ring (no white pill: the logo stays seen).
            Shadows.glow(c, r, rad, Look07.GLOW_CHANNEL, k);
            FILL.setShader(null);
            FILL.setColor(Palette.alpha(0x1FFFFFFF, Math.round(0x1F * k)));
            c.drawRoundRect(r, rad, rad, FILL);
        }
        if (k > 0f) {
            // 07's focus on any colour: a 3 px white ring just outside.
            float rw = Ui.f(Look07.CHANNEL_RING), out = rw / 2f;
            R.set(r.left - out, r.top - out, r.right + out, r.bottom + out);
            RING.setStrokeWidth(rw);
            RING.setColor(Palette.alpha(Look07.L1, Math.round(255 * k)));
            c.drawRoundRect(R, rad + out, rad + out, RING);
        }
        // The logo and the marks, lifted with the cell.
        float s = 1f + (lift() - 1f) * k;
        boolean scaled = s > 1.0005f;
        if (scaled) {
            c.save();
            c.scale(s, s, cell.centerX(), cell.centerY());
        }
        logoBox(cell, reserve, B);
        String url = ch == null ? "" : LogoPack.url(ch);
        if (!Logos.drawCell(c, url, B, redraw) && ch != null && (url.isEmpty() || Pics.failed(url))) standIn(c, ch, B);
        if (marks != 0 || quality != null && !quality.isEmpty()) marks(c, cell, marks, quality);
        if (scaled) c.restore();
    }

    // ---- Tinted (Settings › Appearance › TV guide › Channel tiles) -------------------------------------------------

    /**
     * The tint's strength over the near-black ground at the tile's left and right, resting and where the remote is (the
     * reference: deep and dark, fading a little to the right; brighter on focus).
     */
    static final float TINT_LEFT = 0.32f, TINT_RIGHT = 0.22f, TINT_ON_LEFT = 0.55f, TINT_ON_RIGHT = 0.42f;
    /** The ground the tint is over (07's near-black), and the focus edge's light. */
    static final int TINT_GROUND = 0xFF0E0F14, TINT_EDGE = 0xCCFFFFFF;
    /** The logo's height in the tile, and the quality pill's (design px): its height, its words' size, its room. */
    static final float TINT_LOGO = 0.70f, PILL_H = 16f, PILL_TEXT = 10f, PILL_PAD = 5f, PILL_IN = 6f;
    private static TextPaint pillP, tintNameP;
    private static TextFit tintNames;
    private static final Paint PILL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF P = new RectF();

    /** A tint's falls, made once for it (its colour: the logo's main one; the slate's for one with none). */
    /**
     * The logo's own colour at its brightest (its tile's hue and colourfulness, full value: the shared rule keeps the
     * tile itself deep); a logo with no real colour, its slate as it is.
     */
    static int tintColour(Logos.Tint t) {
        if (t.neutral) return t.tile;
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(t.tile, hsv);
        hsv[2] = 1f;
        return android.graphics.Color.HSVToColor(hsv);
    }

    static void tintFalls(Logos.Tint t) {
        if (t.tintCalm != null) return;
        int colour = tintColour(t);
        t.tintCalm = new android.graphics.LinearGradient(0, 0, 1, 0, Theme.mix(TINT_GROUND, colour, TINT_LEFT) | 0xFF000000,
                Theme.mix(TINT_GROUND, colour, TINT_RIGHT) | 0xFF000000, android.graphics.Shader.TileMode.CLAMP);
        t.tintOn = new android.graphics.LinearGradient(0, 0, 1, 0, Theme.mix(TINT_GROUND, colour, TINT_ON_LEFT) | 0xFF000000,
                Theme.mix(TINT_GROUND, colour, TINT_ON_RIGHT) | 0xFF000000, android.graphics.Shader.TileMode.CLAMP);
        t.tintEdge = TINT_EDGE;
    }

    /** Pure: the quality pill's words: HD or 4K UHD with Quality labels' names, 1080p or 2160p with its lines. */
    static String pillWords(String quality, boolean names) {
        if (quality == null || quality.isEmpty()) return "";
        boolean uhd = quality.equals("4K") || quality.equals("UHD") || quality.equals("4K UHD");
        if (names) return uhd ? "4K UHD" : "HD";
        return uhd ? "2160p" : "1080p";
    }

    /**
     * The Tinted tile (the reference the family chose): a dark rounded panel tinted by the logo's own colour (its main
     * one, as read with the logo: Logos.tint), deep at the left and fading a little to the right over the near-black
     * ground; the logo bare (no box) and large, centred, filling TINT_LOGO of its height; a small translucent pill at its
     * top right with its quality (Quality labels: HD or 4K UHD, 1080p or 2160p), the catch-up mark (and the ▶ and ★)
     * beside it; no logo, the name in bold, centred. Where the remote is: brighter, a thin light edge, lifted as the
     * Classic one. Its falls made once a colour (tintFalls), nothing made a frame.
     */
    private static void tinted(Canvas c, RectF cell, float radius, Channel ch, float up, int marks, String quality, Runnable redraw) {
        if (pillP == null) {
            pillP = Type.paint(PILL_TEXT, Type.BOLD, 0xE6FFFFFF);
            pillP.setLetterSpacing(0.04f);
            tintNameP = Type.paint(22f, Type.BOLD, Look07.L1);
            tintNames = new TextFit(tintNameP, 64);
        }
        float k = Math.max(0f, Math.min(1f, up));
        RectF r = lifted(cell, up, O);
        float rad = radius * (r.height() / Math.max(1f, cell.height()));
        String url = ch == null ? "" : LogoPack.url(ch);
        Logos.Tint t = url.isEmpty() ? null : Logos.tint(url);
        if (t == null) t = Logos.Tint.WAITING;
        tintFalls(t);
        // The panel: the calm tint, the brighter one over it as the remote comes (its opacity, nothing made).
        FILL.setColor(0xFF000000);
        c.save();
        c.translate(r.left, r.top);
        c.scale(r.width(), 1f);
        FILL.setShader(t.tintCalm);
        FILL.setAlpha(255);
        c.drawRoundRect(0, 0, 1f, r.height(), rad / r.width(), rad, FILL);
        if (k > 0f) {
            FILL.setShader(t.tintOn);
            FILL.setAlpha(Math.round(255 * k));
            c.drawRoundRect(0, 0, 1f, r.height(), rad / r.width(), rad, FILL);
        }
        c.restore();
        FILL.setShader(null);
        FILL.setAlpha(255);
        float sw = Math.max(1f, Ui.f(1.5f));
        if (k > 0f) edge(c, r, rad, sw, Palette.alpha(t.tintEdge, Math.round((t.tintEdge >>> 24) * k)));
        else edge(c, r, rad, Math.max(1f, Ui.f(1f)), 0x14FFFFFF);
        // The logo and the pill, lifted with the tile.
        float s = 1f + (lift() - 1f) * k;
        boolean scaled = s > 1.0005f;
        if (scaled) {
            c.save();
            c.scale(s, s, cell.centerX(), cell.centerY());
        }
        // The pill's room kept at both sides, so the logo stays centred and clear of it.
        float pillRoom = Ui.f(MARKS_W + MARK_GAP + 14f), lh = cell.height() * TINT_LOGO;
        B.set(cell.left + pillRoom, cell.centerY() - lh / 2f, cell.right - pillRoom, cell.centerY() + lh / 2f);
        int drew = url.isEmpty() ? NO_LOGO : tintedLogo(c, B, url, redraw);
        if (drew == NO_LOGO && ch != null) {
            String name = ChannelEdits.name(ch);
            float w = Math.min(tintNames.width(name), B.width());
            tintNames.line(c, name, B.centerX() - w / 2f, Type.centred(tintNameP, B.centerY()), B.width());
        }
        tintMarks(c, cell, marks, pillWords(quality, com.gathin.homefieldtv.prefs.Look.qualityNames));
        if (scaled) c.restore();
    }

    /** The logo bare in box (Pics.LOGO: its box taken away, its colours as they are), centred; NO_LOGO for none. */
    private static int tintedLogo(Canvas c, RectF box, String url, Runnable redraw) {
        int w = Math.round(box.width()), h = Math.round(box.height());
        if (w < 2 || h < 2) return COMING;
        android.graphics.Bitmap b = Pics.get(url, w, h, Pics.LOGO, redraw);
        if (b == null) return Pics.failed(url) ? NO_LOGO : COMING;
        c.drawBitmap(b, Math.round(box.centerX() - b.getWidth() / 2f), Math.round(box.centerY() - b.getHeight() / 2f), BARE);
        return DREW;
    }

    /** The pill (its words) at the tile's top right, and the catch-up mark, ★ and ▶ small to its left. */
    private static void tintMarks(Canvas c, RectF cell, int marks, String words) {
        float in = Ui.f(PILL_IN), h = Ui.f(PILL_H), cy = cell.top + in + h / 2f, x = cell.right - in;
        if (!words.isEmpty()) {
            float w = pillP.measureText(words) + Ui.f(PILL_PAD) * 2f;
            P.set(x - w, cy - h / 2f, x, cy + h / 2f);
            PILL.setColor(0x4DFFFFFF);
            c.drawRoundRect(P, Ui.f(4f), Ui.f(4f), PILL);
            OkKey.text(c, words, P.centerX() - (w - Ui.f(PILL_PAD) * 2f) / 2f, Type.centred(pillP, cy), pillP);
            x = P.left - Ui.f(MARK_STEP);
        }
        float size = Ui.f(MARK);
        if ((marks & ARCHIVE) != 0) {
            Icons07.draw(c, Icons07.CATCHUP, x - size / 2f, cy, size, QUIET);
            x -= size + Ui.f(MARK_STEP);
        }
        if ((marks & FAVOURITE) != 0) {
            Icons07.draw(c, Icons07.STAR, x - size / 2f, cy, size, Palette.alpha(Look07.AMBER, STRONG_ALPHA));
            x -= size + Ui.f(MARK_STEP);
        }
        if ((marks & PLAYING) != 0) Icons07.draw(c, Icons07.PLAY, x - size / 2f, cy, size * 0.9f, Palette.alpha(Look07.RED, STRONG_ALPHA));
    }

    // ---- bare: the logo alone (the information panel's) -----------------------------------------------------------

    /** A logo this dark (its visible pixels' mean luminance, 0 to 1) gets a soft light shadow on the card's dark ground. */
    static final float DARK_LOGO = 0.22f;
    /** The bare logo's soft shadow: its blur (design px) and colour (light: a dark shadow would not help on dark). */
    static final float BARE_SHADOW = 10f;
    static final int BARE_SHADOW_COLOUR = 0x8CFFFFFF;
    private static final Paint BARE = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), BARE_SH = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static TextPaint initialsP;
    /** Per logo picture: its shadow (made once), or NO_SHADOW for one light enough to need none. */
    private static final java.util.Map<android.graphics.Bitmap, android.graphics.Bitmap> SHADOWS = new java.util.WeakHashMap<>();
    private static final java.util.Map<android.graphics.Bitmap, int[]> SHADOW_AT = new java.util.WeakHashMap<>();
    private static final android.graphics.Bitmap NO_SHADOW = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ALPHA_8);

    /**
     * The channel's logo alone in box (the information panel, the family: "make the channel logos transparent and not in
     * a box"): the picture as it comes, its transparency kept, fitted to the box at its own shape and centred; no tile,
     * fill, border or shadow, except a soft light one under a logo too dark to read on the card's dark ground (judged
     * once per picture). No logo: the channel's initials in white, also with nothing behind.
     */
    static void bare(Canvas c, RectF box, Channel ch, Runnable redraw) {
        if (bareLogo(c, box, ch, redraw) == NO_LOGO && ch != null) bareInitials(c, box, ch);
    }

    /** What bareLogo did: drew the logo, the logo is still to come (nothing drawn), or the channel has none. */
    static final int DREW = 1, COMING = 0, NO_LOGO = -1;

    /**
     * The channel's logo alone in box, as bare() draws it (read at the box's size, its own shape kept, the soft light
     * shadow only under a dark one), but nothing in its place: the caller says what a channel with none shows.
     */
    static int bareLogo(Canvas c, RectF box, Channel ch, Runnable redraw) {
        if (ch == null || box.width() < 2 || box.height() < 2) return COMING;
        String url = LogoPack.url(ch);
        android.graphics.Bitmap b = url.isEmpty() ? null : Pics.get(url, Math.round(box.width()), Math.round(box.height()), Pics.FIT, redraw);
        if (b == null) return url.isEmpty() || Pics.failed(url) ? NO_LOGO : COMING;
        float x = Math.round(box.centerX() - b.getWidth() / 2f), y = Math.round(box.centerY() - b.getHeight() / 2f);
        android.graphics.Bitmap sh = shadowFor(b);
        if (sh != NO_SHADOW) {
            int[] at = SHADOW_AT.get(b);
            BARE_SH.setColor(BARE_SHADOW_COLOUR);
            c.drawBitmap(sh, x + (at == null ? 0 : at[0]), y + (at == null ? 0 : at[1]), BARE_SH);
        }
        c.drawBitmap(b, x, y, BARE);
        return DREW;
    }

    /** The shadow a logo picture gets (NO_SHADOW: none), worked out and made once for it. */
    static android.graphics.Bitmap shadowFor(android.graphics.Bitmap b) {
        android.graphics.Bitmap s = SHADOWS.get(b);
        if (s != null) return s;
        if (luminance(b) >= DARK_LOGO) {
            s = NO_SHADOW;
        } else {
            Paint blur = new Paint();
            blur.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(1f, Ui.f(BARE_SHADOW)), android.graphics.BlurMaskFilter.Blur.NORMAL));
            int[] at = new int[2];
            s = b.extractAlpha(blur, at);
            SHADOW_AT.put(b, at);
        }
        SHADOWS.put(b, s);
        return s;
    }

    /** Pure enough: the mean luminance (0 to 1) of a picture's visible pixels, weighted by their opacity (sampled). */
    static float luminance(android.graphics.Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        if (w <= 0 || h <= 0) return 1f;
        int step = Math.max(1, Math.max(w, h) / 48);
        double sum = 0, weight = 0;
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                int p = b.getPixel(x, y), a = p >>> 24;
                if (a < 16) continue;
                double l = (0.2126 * ((p >> 16) & 0xFF) + 0.7152 * ((p >> 8) & 0xFF) + 0.0722 * (p & 0xFF)) / 255.0;
                sum += l * a;
                weight += a;
            }
        }
        return weight <= 0 ? 1f : (float) (sum / weight);
    }

    /** No logo: the channel's initials (else its name's first letters) in white, centred, nothing behind them. */
    private static void bareInitials(Canvas c, RectF box, Channel ch) {
        if (initialsP == null) initialsP = Type.paint(44f, Type.BOLD, 0xFFFFFFFF);
        String name = ChannelEdits.name(ch), t = Dark.initials(name);
        if (t.isEmpty()) t = name.length() > 2 ? name.substring(0, 2) : name;
        if (t.isEmpty()) return;
        float w = initialsP.measureText(t);
        OkKey.text(c, t, box.centerX() - w / 2f, Type.centred(initialsP, box.centerY()), initialsP);
    }

    private static void edge(Canvas c, RectF r, float rad, float sw, int colour) {
        EDGE.setStrokeWidth(sw);
        EDGE.setColor(colour);
        R.set(r.left + sw / 2f, r.top + sw / 2f, r.right - sw / 2f, r.bottom - sw / 2f);
        c.drawRoundRect(R, rad, rad, EDGE);
    }

    private static void paints() {
        if (nameP != null) return;
        nameP = Type.paint(22f, Type.BOLD, Look07.L1);
        chipP = Type.paint(10f, Type.BOLD, QUIET);
        chipP.setLetterSpacing(0.06f);
        names = new TextFit(nameP, 64);
    }

    /** A channel with no logo at all: its name in the logo's place, so the cell still says which channel it is. */
    private static void standIn(Canvas c, Channel ch, RectF box) {
        paints();
        String name = ChannelEdits.name(ch);
        float w = Math.min(names.width(name), box.width());
        names.line(c, name, box.centerX() - w / 2f, Type.centred(nameP, box.centerY()), box.width());
    }

    /**
     * The marks, small and quiet, in the cell's right-hand corner: down a column at its right (a cell laid out across),
     * else along its top from the right: ▶ playing (red), ★ favourite (amber), the catch-up mark and the HD (white,
     * quiet), as many as there is room for.
     */
    private static void marks(Canvas c, RectF cell, int marks, String quality) {
        paints();
        boolean across = across(cell), hd = quality != null && !quality.isEmpty();
        int n = ((marks & PLAYING) != 0 ? 1 : 0) + ((marks & FAVOURITE) != 0 ? 1 : 0) + ((marks & ARCHIVE) != 0 ? 1 : 0) + (hd ? 1 : 0);
        float p = pad(cell), step = Ui.f(MARK_STEP), room = across ? cell.height() - 2 * p : cell.width() - 2 * p;
        // As large as MARK, smaller where they would not all fit in the corner's room.
        float size = Math.min(Ui.f(MARK), (room - (n - 1) * step) / Math.max(1, n));
        float x = across ? cell.right - p - Ui.f(MARKS_W) / 2f : cell.right - p - size / 2f, y = cell.top + p + size / 2f;
        for (int i = 0; i < 4; i++) {
            float used = across ? y - cell.top - p + size / 2f : cell.right - p - x + size / 2f;
            if (used > room + 0.5f) break;
            boolean drew = true;
            if (i == 0 && (marks & PLAYING) != 0) Icons07.draw(c, Icons07.PLAY, x, y, size * 0.9f, Palette.alpha(Look07.RED, STRONG_ALPHA));
            else if (i == 1 && (marks & FAVOURITE) != 0) Icons07.draw(c, Icons07.STAR, x, y, size, Palette.alpha(Look07.AMBER, STRONG_ALPHA));
            else if (i == 2 && (marks & ARCHIVE) != 0) Icons07.draw(c, Icons07.CATCHUP, x, y, size, QUIET);
            else if (i == 3 && quality != null && !quality.isEmpty()) {
                float tw = chipP.measureText(quality);
                OkKey.text(c, quality, x - tw / 2f, Type.centred(chipP, y), chipP);
            } else drew = false;
            if (!drew) continue;
            if (across) y += size + step;
            else x -= size + step;
        }
    }
}
