package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;

import java.util.concurrent.Executor;

/**
 * The card poster's looks as kick-off and goal pop-ups, the same on Homefield TV and the phone (the family, of the
 * menu's "Kick-off and goal pop-ups": "I want you to add the card posters styles for this"): each of the card reveal's
 * looks (the fixture poster, the eleven matchday looks, Auto) is a pop-up style too. A poster style shows the match's
 * poster as a wide card where the Classic pop-up sits (the family: "the same size as the classic", then "adjust each
 * poster accordingly where you can see everything properly but it's not too tall", "I want the actual full pictures in
 * the box" and "make the pictures wider"): the box is the picture itself, edge to edge, cut to what has to be seen in
 * its look (cut: the players, never the poster's own lettering), with a broadcast bar under it (the family: "give it a
 * Sky Sports look", "have team logos there instead of initials", the logos clear on the bar): the competition's
 * colours top to bottom with a slanted sheen, the two crests, the score on a white plate between them ("v" at
 * kick-off), and the moment on a tab over the picture's foot (a goal's with its scorer and minute).
 *
 * <p>It follows the other styles in its moments and time up; it has its own way in for each look (motion: LivePopUpView
 * plays it, and back out the same way, quicker) and the rush for its sound in and out (the family: "the sound 'rush'
 * for when they pop in and out"). It sits low in the middle, as the Classic pop-up does, unless the family chose a
 * place of the screen for pop-ups (place), inside the safe area and never over the board (at), at the Pop-up size the
 * menu has (scale).
 *
 * <p>The poster is made ahead, off the main thread, on the card posters' own thread (Run: from the same inputs and
 * with the same fallbacks as the card reveal's, FixturePosters.build), small: only the picture the card shows is
 * kept. Nothing is made at the moment itself but the card's bar under it (compose: a copy, the crests and a few
 * lines); when the picture is not ready the app plays the Classic style instead.
 */
public final class PosterPops {
    private PosterPops() {}

    // ---- the styles -----------------------------------------------------------------------------------------------------

    /** A poster style's value as the pop-up style keeps it: "poster_" and the card reveal's look. */
    public static final String PREFIX = "poster_";

    /** The looks offered, in the card reveal's order: the fixture poster, the eleven matchday looks, Auto. */
    public static String[] looks() {
        String[] out = new String[PosterLooks.NAMES.length + 2];
        out[0] = FixturePosters.POSTER;
        System.arraycopy(PosterLooks.NAMES, 0, out, 1, PosterLooks.NAMES.length);
        out[out.length - 1] = PosterLooks.AUTO;
        return out;
    }

    /** The poster styles, in the order the menus step through them (PopLooks.styles has them after the live plates). */
    public static String[] styles() {
        String[] looks = looks(), out = new String[looks.length];
        for (int i = 0; i < looks.length; i++) out[i] = PREFIX + looks[i];
        return out;
    }

    /** Pure: the card reveal's look a pop-up style stands for ("poster_editorial_chesterfield"); null for any other style. */
    public static String look(String style) {
        if (style == null || !style.startsWith(PREFIX)) return null;
        String l = style.substring(PREFIX.length());
        for (String k : looks()) if (k.equals(l)) return k;
        return null;
    }

    /** Pure: whether a pop-up style is one of the poster's. */
    public static boolean isPoster(String style) {
        return look(style) != null;
    }

    /** Pure: a poster style in the menus' words ("Studio sofa poster", "Fixture poster", "Auto poster"); null for any other style. */
    public static String words(String style) {
        String l = look(style);
        if (l == null) return null;
        if (FixturePosters.POSTER.equals(l)) return "Fixture poster";
        return FixturePosters.words(l) + " poster";
    }

    // ---- its footprint (pure) -------------------------------------------------------------------------------------------

    /**
     * The card against the screen (the TV's) or the picture (the phone's) at the middle Pop-up size: its picture is the
     * poster's cut (cut), as wide as the card; a wider cut is given less of the screen's height and a squarer one more
     * (tall: TALL_LEAST to TALL_MOST of it), never more of its width than WIDE; the bar under it is BAND of the height.
     * The phone's is a little bigger against its picture (PHONE_UP).
     */
    public static final float TALL_LEAST = 0.34f, TALL_MOST = 0.43f, WIDE = 0.40f, BAND = 0.085f, PHONE_UP = 1.2f;
    /** The shapes a cut may have (width over height): anything outside is taken as the nearest. */
    static final float NARROWEST = 0.9f, WIDEST = 2.4f;
    /** The gap kept between the card and the board, of the screen's height (PopUps' own gap is a thin strip's: far too wide for a card). */
    public static final float GAP = 0.02f;
    /** When there is no room for it at its size, it is tried a little smaller, down to this much of its size. */
    static final float SHRINK = 0.92f, SMALLEST = 0.6f;

    /** Pure: the Pop-up size (PopUps.SIZES) as the card's: Board size a little smaller, 1.5× (the default) its own, 2× a little bigger. */
    public static float scale(String size) {
        String s = PopUps.size(size);
        return PopUps.SIZE_BOARD.equals(s) ? 0.85f : PopUps.SIZE_TWICE.equals(s) ? 1.18f : 1f;
    }

    /** Pure: how much of the screen's height a cut's picture takes at the middle size, by its shape: a wide one less, a squarer one more. */
    public static float tall(float aspect) {
        return Math.max(TALL_LEAST, Math.min(TALL_MOST, 0.31f + 0.11f * (2f - aspect)));
    }

    /**
     * Pure: the card for a cut of a shape (aspect: its width over its height), {width, height, band}: the picture in its
     * top (width by height less the band), the bar under it. On a screen (or picture) sw by sh, never more than the safe
     * area.
     */
    public static int[] size(float aspect, int sw, int sh, float scale, boolean phone) {
        if (sw <= 0 || sh <= 0 || scale <= 0f) return new int[]{0, 0, 0};
        float a = Math.max(NARROWEST, Math.min(WIDEST, aspect > 0f ? aspect : 1.6f));
        float up = scale * (phone ? PHONE_UP : 1f), safe = 1f - 2f * PopUps.SAFE;
        int band = Math.max(1, Math.round(sh * BAND * up));
        int ph = Math.round(sh * Math.min(tall(a) * up, safe - BAND * up)), w = Math.round(ph * a), most = Math.round(sw * Math.min(WIDE * up, safe));
        if (w > most) {
            w = most;
            ph = Math.round(w / a);
        }
        return new int[]{Math.max(1, w), Math.max(1, ph) + band, band};
    }

    /**
     * Pure: the part of a look's poster the card shows, {top, bottom} as fractions of the poster's height (its whole
     * width always): the players, as tight as shows them whole. A full-art picture (art) of the household's own: where
     * its players are, measured on those pictures; of the poster service's (service: the sofa): the two players and the
     * whole sofa; a poster the app draws from photos: where the look's players stand (its slots). Null look: all of it.
     */
    public static float[] cut(PosterTheme t, boolean art, boolean service) {
        if (t == null) return new float[]{0f, 1f};
        if (art && !service) {
            switch (t) {
                case EDITORIAL_CHESTERFIELD: return new float[]{0.47f, 0.905f};
                case SPLIT_PANEL_CHIAROSCURO: return new float[]{0.06f, 0.453f};
                case MATCHDAY_GLOW_SPLIT: return new float[]{0.30f, 0.697f};
                case SPLIT_GRUNGE_PROFILE: return new float[]{0.14f, 0.59f};
                case MONOCHROME_FACEOFF: return new float[]{0.02f, 0.60f};
                case DIAGONAL_SIX_SLICE: return new float[]{0.03f, 0.80f};
                default: break;
            }
        }
        if (art && t == PosterTheme.EDITORIAL_CHESTERFIELD) return new float[]{0.34f, 0.93f};
        float top = 1f, bottom = 0f;
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < t.perSide; i++) {
                float[] slot = t.slot(side, i);
                if (slot == null) continue;
                top = Math.min(top, slot[1]);
                bottom = Math.max(bottom, slot[3]);
            }
        }
        if (bottom <= top) return new float[]{0f, 1f};
        float[] own = DRAWN.get(t);
        if (own != null) return own.clone();
        return new float[]{Math.max(0f, top - 0.02f), Math.min(1f, bottom + 0.01f)};
    }

    /** The cuts of the looks the app draws from photos, where the slots alone are not it (their lettering kept out, their players whole). */
    static final java.util.EnumMap<PosterTheme, float[]> DRAWN = new java.util.EnumMap<>(PosterTheme.class);

    static {
        // measured on each look as the app draws it: the players' heads to where their shirts give way to the look's lettering
        DRAWN.put(PosterTheme.EDITORIAL_CHESTERFIELD, new float[]{0.45f, 0.94f});
        DRAWN.put(PosterTheme.SPLIT_PANEL_CHIAROSCURO, new float[]{0.13f, 0.62f});
        DRAWN.put(PosterTheme.MATCHDAY_GLOW_SPLIT, new float[]{0.28f, 0.78f});
        DRAWN.put(PosterTheme.SPLIT_GRUNGE_PROFILE, new float[]{0.10f, 0.72f});
        DRAWN.put(PosterTheme.MONOCHROME_FACEOFF, new float[]{0.08f, 0.655f});
        DRAWN.put(PosterTheme.DIAGONAL_SIX_SLICE, new float[]{0.03f, 0.80f});
        DRAWN.put(PosterTheme.WPAP_POP_ART, new float[]{0.125f, 0.82f});
        DRAWN.put(PosterTheme.BROADCAST_CHEVRON, new float[]{0.10f, 0.67f});
        DRAWN.put(PosterTheme.NEON_ENERGY_BEAM, new float[]{0.14f, 0.74f});
        DRAWN.put(PosterTheme.BOKEH_TIERED_COLLAGE, new float[]{0.03f, 0.73f});
        DRAWN.put(PosterTheme.ARENA_SPOTLIGHT_DUEL, new float[]{0.13f, 0.74f});
    }

    /**
     * Pure: where the card sits: a place of the screen the family chose for pop-ups (a corner) is kept; a place by the
     * board (under it, above it, its banner, the far corner) and the lower third are the Classic pop-up's own, low in the
     * middle.
     */
    public static String place(String kept, boolean boardTop) {
        String p = PopUps.place(kept, boardTop);
        return PopUps.BOTTOM_LEFT.equals(p) || PopUps.BOTTOM_RIGHT.equals(p) || PopUps.TOP_LEFT.equals(p) || PopUps.TOP_RIGHT.equals(p) ? p : PopUps.LOWER_THIRD;
    }

    /** Pure: the gap between the card and the board on a screen sh high. */
    public static int gap(int sh) {
        return Math.max(8, Math.round(sh * GAP));
    }

    /**
     * Pure: where a card pw by ph goes, {left, top}, on a screen sw by sh with the board at (bl, bt), bw by bh (bw or bh
     * 0: no board): at its place (place: low in the middle, or the family's corner), inside the 5 % safe area, never
     * over the board nor within gap of it: moved off it down or up (away from the board's own edge of the screen), else
     * to its side. Null when it cannot be put there at this size (fit tries it smaller).
     */
    public static int[] at(String kept, int sw, int sh, int bl, int bt, int bw, int bh, int pw, int ph) {
        int mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE), g = gap(sh);
        if (pw <= 0 || ph <= 0 || pw > sw - 2 * mx || ph > sh - 2 * my) return null;
        boolean board = bw > 0 && bh > 0;
        boolean top = !board || PopUps.boardAtTop(bt, bh, sh);
        int x, y;
        switch (place(kept, top)) {
            case PopUps.BOTTOM_LEFT: x = mx; y = sh - my - ph; break;
            case PopUps.BOTTOM_RIGHT: x = sw - mx - pw; y = sh - my - ph; break;
            case PopUps.TOP_LEFT: x = mx; y = my; break;
            case PopUps.TOP_RIGHT: x = sw - mx - pw; y = my; break;
            case PopUps.LOWER_THIRD:
            default:
                x = (sw - pw) / 2;
                y = sh - my - ph;
                break;
        }
        x = Math.max(mx, Math.min(sw - mx - pw, x));
        y = Math.max(my, Math.min(sh - my - ph, y));
        if (!board || !PopUps.overlaps(x, y, pw, ph, bl - g, bt - g, bw + 2 * g, bh + 2 * g)) return new int[]{x, y};
        // off the board, away from its own edge of the screen: under a board at the top, over one at the bottom
        int clear = top ? bt + bh + g : bt - g - ph;
        if (clear >= my && clear + ph <= sh - my) return new int[]{x, clear};
        // no room that way (a tall card, a big board): beside the board, on the side it was nearer
        int right = bl + bw + g, left = bl - g - pw;
        boolean rightFits = right + pw <= sw - mx, leftFits = left >= mx;
        boolean wantRight = x + pw / 2f >= bl + bw / 2f;
        if (rightFits && (wantRight || !leftFits)) return new int[]{right, y};
        if (leftFits) return new int[]{left, y};
        return null;
    }

    /**
     * Pure: the card for a picture of a shape, placed: {left, top, width, height, band}, at the Pop-up size chosen (scale)
     * where it has room, else a little smaller each time (never under SMALLEST of it); null when it has no room at all
     * (the app plays the Classic style then).
     */
    public static int[] fit(String kept, float aspect, int sw, int sh, int bl, int bt, int bw, int bh, float scale, boolean phone) {
        for (float s = scale; s >= scale * SMALLEST; s *= SHRINK) {
            int[] size = size(aspect, sw, sh, s, phone);
            int[] at = size[0] <= 0 ? null : at(kept, sw, sh, bl, bt, bw, bh, size[0], size[1]);
            if (at != null) return new int[]{at[0], at[1], size[0], size[1], size[2]};
        }
        return null;
    }

    // ---- its words (pure) -----------------------------------------------------------------------------------------------

    /** The band's words: the moment's chip ("GOAL"), the line it leads (the scorer, else the competition), and the two sides. */
    public static final class Words {
        /** The moment, in the chip. */
        public String chip = "";
        /** The two sides by name with what stands between them ("Arsenal 2–1 Chelsea"), and by their codes for where that is too long. */
        public String main = "", brief = "";
        /** Beside the chip: a goal's scorer and minute, else the competition. */
        public String sub = "";
        /** On the bar's plate: the score ("2–1"), "v" before it is known; and each side's code, lettered where its crest cannot be had. */
        public String mid = "v", home = "", away = "";
        /** A goal's: its tab carries the scorer. */
        public boolean goal;

        /** Pure: the tab's words: the moment, a goal's with its scorer and minute after it. */
        public String tab() {
            return goal && !sub.isEmpty() ? chip + "  " + sub : chip;
        }
    }

    /**
     * Pure: a moment's words, kind as the pop-ups have it: "kickoff" the fixture ("Arsenal v Chelsea") and its
     * competition; "restart" (after a goal) the new score, the scorer, his mark and minute; "second" and "full" the score
     * and the competition. A score not known (a side under 0) leaves the fixture.
     */
    public static Words words(String kind, String homeName, String awayName, String homeCode, String awayCode, int home, int away,
            String scorer, String mark, String minute, String compName) {
        Words w = new Words();
        LivePopUpPlates.Words p = LivePopUpPlates.words(kind, "", scorer, mark, minute, compName);
        boolean kickoff = "kickoff".equals(kind) || home < 0 || away < 0;
        String between = kickoff ? " v " : " " + home + "–" + away + " ";
        String hn = clean(homeName), an = clean(awayName), hc = clean(homeCode), ac = clean(awayCode);
        w.main = (hn.isEmpty() ? hc : hn) + between + (an.isEmpty() ? ac : an);
        // a side with no code of its own: its three letters, as its kit's tag has them
        w.brief = (hc.isEmpty() ? BroadcastData.shortOf("", hn) : hc) + between + (ac.isEmpty() ? BroadcastData.shortOf("", an) : ac);
        w.home = hc.isEmpty() ? BroadcastData.shortOf("", hn) : hc;
        w.away = ac.isEmpty() ? BroadcastData.shortOf("", an) : ac;
        w.mid = kickoff ? "v" : home + " – " + away;
        w.goal = p.goal;
        w.chip = p.goal ? "GOAL" : p.headline;
        w.sub = p.goal ? LivePopUpPlates.scorerLine(scorer, mark, minute) : clean(compName);
        return w;
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    // ---- the card (off the main thread) ---------------------------------------------------------------------------------

    /** A line shrunk to its room is lettered a hair under it, so that rounding never cuts it; the least the tab's is shrunk to (then cut). */
    static final float SNUG = 0.985f, TAB_LEAST = 0.72f;
    /** The card's ground, its lettering, the plate and its digits, the line over the bar, the crests' soft edge and the sheen. */
    static final int GROUND = 0xFF0E1222, INK = 0xFFFFFFFF, PLATE = 0xFFFFFFFF, DIGITS = 0xFF081442, LINE = 0xFFE2162A, RIM = 0x33FFFFFF;
    static final int EDGE_ALPHA = 190, SHEEN_ALPHA = 16;
    /** The bar's parts against its height: the line over it, the plate's half width and half height, the crests, the tab's height and how far it stands over the picture. */
    static final float LINE_H = 0.055f, PLATE_HALF_W = 0.72f, PLATE_HALF_H = 0.326f, CREST = 0.80f, TAB_H = 0.35f, TAB_OVER = 0.33f;
    /** The bar's colours where the competition's are not handed in: the app's royal blue, light to deep. */
    static final int[] BLUE = {0xFF1038A8, 0xFF081442};

    /** The card without crests in the app's blue (the codes lettered in their places): the tests' and a try's with nothing known. */
    public static Bitmap compose(Context c, Bitmap picture, Words w, int cw, int ch, int band, int accent) {
        return compose(c, picture, w, null, null, null, cw, ch, band);
    }

    /**
     * The card as a bitmap cw by ch: the picture filling its top edge to edge (the cut made for it: nothing of it
     * stretched), the bar (its bottom `band` px) in the competition's two shades (shades: light then deep; null the
     * app's blue) with each side's crest clear on it (a soft white edge behind, so a dark crest stands off a deep bar;
     * its code lettered where the crest cannot be had), the score on the plate between them, and the moment on a tab
     * over the picture's foot; rounded. Off the main thread (a copy of the picture and a few lines: nothing fetched or
     * decoded here). Null when it cannot be made.
     */
    public static Bitmap compose(Context c, Bitmap picture, Words w, Bitmap homeCrest, Bitmap awayCrest, int[] shades, int cw, int ch, int band) {
        if (picture == null || picture.isRecycled() || w == null || cw <= 0 || ch <= band || band <= 0) return null;
        Bitmap out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
        try {
            draw(c, new Canvas(out), picture, w, homeCrest, awayCrest, shades == null || shades.length < 2 ? BLUE : shades, cw, ch, band);
            return out;
        } catch (RuntimeException e) {
            // the picture let go under it (another game, another style, at this very moment): no card
            out.recycle();
            return null;
        }
    }

    /** A side's crest for the bar, read large through the app's picture cache (off the main thread); null when it has none or it cannot be had. */
    public static Bitmap crest(Context c, String url) {
        try {
            return url == null || url.isEmpty() ? null : PlayerFaces.picture(c, url, LivePopUps.CREST_PX);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Pure: the card's corners, for a bar `band` high. */
    public static float radius(int band) {
        return band * 0.2f;
    }

    private static void draw(Context c, Canvas cv, Bitmap picture, Words w, Bitmap homeCrest, Bitmap awayCrest, int[] shades, int cw, int ch, int band) {
        float rad = radius(band);
        Path round = new Path();
        round.addRoundRect(new RectF(0, 0, cw, ch), rad, rad, Path.Direction.CW);
        cv.save();
        cv.clipPath(round);
        cv.drawColor(GROUND);
        // the picture, edge to edge: covering its room (made to this shape: a pixel or two over at most), middled
        int ph = ch - band;
        float s = Math.max(cw / (float) picture.getWidth(), ph / (float) picture.getHeight());
        float dw = picture.getWidth() * s, dh = picture.getHeight() * s;
        cv.save();
        cv.clipRect(0, 0, cw, ph);
        cv.drawBitmap(picture, null, new RectF((cw - dw) / 2f, (ph - dh) / 2f, (cw + dw) / 2f, (ph + dh) / 2f), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        cv.restore();
        // the bar: the competition's shades top to bottom, a slanted sheen across it, a line over it
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(0, ph, 0, ch, shades[0] | 0xFF000000, shades[1] | 0xFF000000, Shader.TileMode.CLAMP));
        cv.drawRect(0, ph, cw, ch, fill);
        fill.setShader(null);
        fill.setColor(INK);
        fill.setAlpha(SHEEN_ALPHA);
        cv.save();
        cv.clipRect(0, ph, cw, ch);
        Path streak = new Path();
        for (float x = -band; x < cw + band; x += band * 0.5f) {
            streak.rewind();
            streak.moveTo(x, ch);
            streak.lineTo(x + band * 0.22f, ch);
            streak.lineTo(x + band * 0.92f, ph);
            streak.lineTo(x + band * 0.7f, ph);
            streak.close();
            cv.drawPath(streak, fill);
        }
        cv.restore();
        float lineH = Math.max(2f, band * LINE_H), cy = ph + lineH + (band - lineH) / 2f, cx = cw / 2f;
        fill.setColor(LINE);
        cv.drawRect(0, ph, cw, ph + lineH, fill);
        // the score on its plate, no wider than the card leaves between two crests
        Typeface bold = Lexend.at(c, Lexend.BOLD), semi = Lexend.at(c, Lexend.SEMIBOLD);
        float crest = band * CREST, half = Math.min(band * PLATE_HALF_W, cw / 2f - crest - band * 0.2f), halfH = band * PLATE_HALF_H;
        if (half > band * 0.3f) {
            fill.setColor(PLATE);
            cv.drawRoundRect(new RectF(cx - half, cy - halfH, cx + half, cy + halfH), band * 0.09f, band * 0.09f, fill);
            TextPaint mid = text(bold, band * 0.5f, DIGITS);
            mid.setTextAlign(Paint.Align.CENTER);
            float room = 2f * half - band * 0.16f, need = mid.measureText(w.mid);
            if (need > room && need > 0f) mid.setTextSize(mid.getTextSize() * SNUG * room / need);
            cv.drawText(w.mid, cx, cy - (mid.ascent() + mid.descent()) / 2f, mid);
        }
        // each side's crest in the middle of its half of the bar, clear on it
        float lx = (cx - Math.max(half, 0f)) / 2f;
        side(c, cv, homeCrest, w.home, lx, cy, crest, bold, band);
        side(c, cv, awayCrest, w.away, cw - lx, cy, crest, bold, band);
        // the moment on its tab, over the picture's foot
        String tab = w.tab();
        if (!tab.isEmpty()) {
            TextPaint tp = text(semi, band * 0.21f, INK);
            tp.setLetterSpacing(0.04f);
            float pad = band * 0.17f, room = cw - 2f * band * 0.3f - 2f * pad, need = tp.measureText(tab);
            if (need > room && room > 0f) tp.setTextSize(tp.getTextSize() * Math.max(TAB_LEAST, SNUG * room / need));
            String say = fit(tp, tab, room);
            float tw = tp.measureText(say) + 2f * pad, top = ph - band * TAB_OVER, tr = band * 0.065f;
            fill.setColor(shades[1] | 0xFF000000);
            cv.drawRoundRect(new RectF(cx - tw / 2f, top, cx + tw / 2f, top + band * TAB_H), tr, tr, fill);
            tp.setTextAlign(Paint.Align.CENTER);
            cv.drawText(say, cx, top + band * TAB_H / 2f - (tp.ascent() + tp.descent()) / 2f, tp);
        }
        cv.restore();
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        float rw = Math.max(1.5f, ch * 0.003f);
        rim.setStrokeWidth(rw);
        rim.setColor(RIM);
        cv.drawRoundRect(new RectF(rw / 2f, rw / 2f, cw - rw / 2f, ch - rw / 2f), rad, rad, rim);
    }

    /** A side on the bar: its crest (its drawn part, not its empty margin) with a soft white edge behind it; its code where there is no crest. */
    private static void side(Context c, Canvas cv, Bitmap crest, String code, float cx, float cy, float size, Typeface bold, int band) {
        if (crest == null || crest.isRecycled() || crest.getWidth() <= 0 || crest.getHeight() <= 0) {
            if (code == null || code.isEmpty()) return;
            TextPaint tp = text(bold, band * 0.44f, INK);
            tp.setTextAlign(Paint.Align.CENTER);
            cv.drawText(code, cx, cy - (tp.ascent() + tp.descent()) / 2f, tp);
            return;
        }
        Rect src = drawn(crest);
        float k = size / Math.max(src.width(), src.height()), w = src.width() * k, h = src.height() * k;
        RectF dst = new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        try {
            Paint blur = new Paint(Paint.ANTI_ALIAS_FLAG);
            blur.setMaskFilter(new BlurMaskFilter(Math.max(1f, Math.max(crest.getWidth(), crest.getHeight()) * 0.03f), BlurMaskFilter.Blur.NORMAL));
            int[] off = new int[2];
            Bitmap edge = crest.extractAlpha(blur, off);
            if (edge != null) {
                Paint white = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                white.setColor(INK);
                white.setAlpha(EDGE_ALPHA);
                float ex = dst.left + (off[0] - src.left) * k, ey = dst.top + (off[1] - src.top) * k;
                cv.drawBitmap(edge, null, new RectF(ex, ey, ex + edge.getWidth() * k, ey + edge.getHeight() * k), white);
                edge.recycle();
            }
        } catch (RuntimeException ignored) {
            // no soft edge: the crest alone
        }
        cv.drawBitmap(crest, src, dst, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
    }

    /** The part of a crest that is drawn (its rows and columns that are not see-through), read on a coarse grid; all of it when it has no see-through margin. */
    static Rect drawn(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), step = Math.max(1, Math.max(w, h) / 96);
        if (!b.hasAlpha()) return new Rect(0, 0, w, h);
        int l = w, t = h, r = -1, bo = -1;
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                if ((b.getPixel(x, y) >>> 24) < 24) continue;
                if (x < l) l = x;
                if (x > r) r = x;
                if (y < t) t = y;
                if (y > bo) bo = y;
            }
        }
        if (r < l || bo < t) return new Rect(0, 0, w, h);
        return new Rect(Math.max(0, l - step), Math.max(0, t - step), Math.min(w, r + step + 1), Math.min(h, bo + step + 1));
    }

    private static TextPaint text(Typeface t, float size, int colour) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(t);
        p.setTextSize(size);
        p.setColor(colour);
        return p;
    }

    /** A line cut (an ellipsis at its end) to the room it has; "" for no room. */
    static String fit(TextPaint p, String s, float room) {
        String t = s == null ? "" : s;
        if (room <= 0 || t.isEmpty()) return "";
        if (p.measureText(t) <= room) return t;
        for (int n = t.length() - 1; n > 0; n--) {
            String cut = t.substring(0, n).trim() + "…";
            if (p.measureText(cut) <= room) return cut;
        }
        return "";
    }

    // ---- the picture, made ahead ----------------------------------------------------------------------------------------

    /** A game's poster as the card shows it: the picture alone (its words on it), small; the Run's to keep and recycle. */
    public static final class Still {
        public final Bitmap picture;
        public final String gameId;
        /** The look it came in (FixturePoster.lookName's values): the one chosen, or the next that could be made. */
        public final String look;

        Still(Bitmap picture, String gameId, String look) {
            this.picture = picture;
            this.gameId = gameId == null ? "" : gameId;
            this.look = look == null ? "" : look;
        }

        /** Its shape: width over height. */
        public float aspect() {
            return picture.getWidth() / (float) Math.max(1, picture.getHeight());
        }

        public void recycle() {
            if (!picture.isRecycled()) picture.recycle();
        }
    }

    /** A picture's rows from cut[0] to cut[1] of its height, its whole width, as a bitmap pw by ph (covering it: nothing stretched). */
    static Bitmap slice(Bitmap from, float[] cut, int pw, int ph) {
        if (from == null || from.isRecycled() || pw <= 0 || ph <= 0) return null;
        int fw = from.getWidth(), fh = from.getHeight();
        float top = fh * cut[0], rows = Math.max(1f, fh * (cut[1] - cut[0]));
        // the same shape out as in: a little off each side, or off the foot, never a stretch
        float want = pw / (float) ph, have = fw / rows, x0 = 0f, cols = fw;
        if (have > want) {
            cols = rows * want;
            x0 = (fw - cols) / 2f;
        } else if (have < want) {
            rows = fw / want;
        }
        Bitmap out = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(from, new Rect(Math.round(x0), Math.round(top), Math.round(x0 + cols), Math.round(top + rows)), new RectF(0, 0, pw, ph),
                new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return out;
    }

    /** Pure: how a look's card comes in (LivePopUpView's motions): the look's name as a Still has it. */
    public static int motion(String look) {
        if (FixturePosters.POSTER.equals(look)) return LivePopUpView.STRIPS;
        PosterTheme t = PosterLooks.theme(look);
        if (t == null) return LivePopUpView.RISE;
        switch (t) {
            case EDITORIAL_CHESTERFIELD: return LivePopUpView.RISE;
            case SPLIT_PANEL_CHIAROSCURO:
            case WPAP_POP_ART: return LivePopUpView.STRIPS;
            case MATCHDAY_GLOW_SPLIT:
            case BROADCAST_CHEVRON:
            case NEON_ENERGY_BEAM: return LivePopUpView.MEET;
            case SPLIT_GRUNGE_PROFILE: return LivePopUpView.SLAM;
            case DIAGONAL_SIX_SLICE: return LivePopUpView.SLICES;
            case MONOCHROME_FACEOFF:
            case BOKEH_TIERED_COLLAGE:
            case ARENA_SPOTLIGHT_DUEL: return LivePopUpView.FADE;
            default: return LivePopUpView.RISE;
        }
    }

    /** The fixture poster's strips are drawn this far into their reveal: all in, nothing going yet. */
    static final long SETTLED_MS = 2_000L;

    /**
     * A game's poster as a card's picture (off the main thread: it fetches and decodes, through the world): built as the
     * card reveal's is (the look chosen, the next that can be made, the fixture poster), then drawn once at the card's
     * own size for its shape (a full-art picture's own, a drawn look's four by five, the fixture poster's sixteen by
     * nine) and everything else let go. Null when none can be made.
     */
    public static Still make(Context c, FixturePosters.Inputs in, FixturePosters.World world, int sw, int sh, float scale, boolean phone) {
        FixturePoster.Model m = FixturePosters.build(in, world);
        if (m == null) return null;
        try {
            if (!FixturePoster.complete(m)) return null;
            MatchdayPoster.Data d = m.matchday;
            if (d != null && d.theme != null) {
                boolean art = MatchdayPoster.fullArt(d) && d.plate != null && !d.plate.isRecycled();
                float whole = art ? d.plate.getWidth() / (float) Math.max(1, d.plate.getHeight()) : d.theme.aspectW / (float) d.theme.aspectH;
                float[] cut = cut(d.theme, art, d.drawn);
                float span = Math.max(0.05f, cut[1] - cut[0]);
                int[] s = size(whole / span, sw, sh, scale, phone);
                int pw = s[0], ph = s[1] - s[2];
                Bitmap b;
                if (art) {
                    // the plate itself: the players in it, none of the poster's lettering
                    b = slice(d.plate, cut, pw, ph);
                } else {
                    int full = Math.max(ph, Math.round(ph / span));
                    Bitmap poster = MatchdayPoster.make(c, d.theme, d, FixturePosters.PRE, -1, -1, pw, full, full);
                    if (poster == null) return null;
                    try {
                        b = slice(poster, cut, pw, ph);
                    } finally {
                        poster.recycle();
                    }
                }
                return b == null ? null : new Still(b, in.gameId, PosterLooks.name(d.theme));
            }
            // the fixture poster's four strips: its own frame, drawn once all of it is in
            int[] s = size(16f / 9f, sw, sh, scale, phone);
            int pw = s[0], ph = s[1] - s[2];
            FixturePoster p = FixturePoster.prepare(c, m, pw, ph);
            if (p == null) return null;
            try {
                p.setMoment(c, FixturePosters.PRE, -1, -1);
                Bitmap b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
                p.draw(new Canvas(b), SETTLED_MS);
                return new Still(b, in.gameId, FixturePosters.POSTER);
            } finally {
                p.recycle();
            }
        } finally {
            m.recycle();
        }
    }

    /**
     * The picture made ahead for the game on the board (main thread; the making on the card posters' own thread, one at
     * a time with theirs): asked for each second while a poster style is the pop-up style, made once for a game, look,
     * screen and size (again when one of them changes, or the line-ups are confirmed), kept for every moment of the game
     * and let go with it. A making that fails is tried again RETRY_MS later.
     */
    public static final class Run {
        /** Makes the picture (make; the tests may hand in their own). */
        public interface Maker {
            Still make(FixturePosters.Inputs in, int sw, int sh, float scale);
        }

        static final long RETRY_MS = 2 * 60_000L;
        private final Maker maker;
        private final Executor work, main;
        private Still ready;
        private String key;
        private boolean making;
        private long failedAt = -1;
        private int generation;
        /** Checks only: how many were started. */
        public int makes;

        public Run(Context c, boolean phone) {
            this(maker(c, phone), FixturePosters.worker(), mainThread());
        }

        public Run(Maker maker, Executor work, Executor main) {
            this.maker = maker;
            this.work = work;
            this.main = main;
        }

        private static Maker maker(Context c, boolean phone) {
            Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
            FixturePosters.World world = FixturePosters.live(app);
            return (in, sw, sh, scale) -> PosterPops.make(app, in, world, sw, sh, scale, phone);
        }

        /** Pure: what a picture is made for, as one word: another game, look, screen or size, or the line-ups in, and it is made again. */
        static String keyOf(FixturePosters.Inputs in, int sw, int sh, float scale) {
            return in.gameId + "|" + FixturePosters.of(in.look) + "|" + sw + "x" + sh + "|" + scale + "|" + in.confirmed();
        }

        /**
         * Each second (main thread): wanted, a poster style is the pop-up style and the board is up for a football game;
         * in, what its poster is made from (null: not yet due, FixturePosters.buildDue); the screen (or picture) and the
         * Pop-up size. Never blocks.
         */
        public void tick(FixturePosters.Inputs in, boolean wanted, int sw, int sh, float scale, long now) {
            if (!wanted) {
                gone();
                return;
            }
            if (in == null || in.gameId == null || in.gameId.isEmpty() || sw <= 0 || sh <= 0) return;
            String k = keyOf(in, sw, sh, scale);
            if (!k.equals(key)) {
                gone();
                key = k;
            }
            if (ready != null || making || failedAt >= 0 && now - failedAt < RETRY_MS) return;
            making = true;
            makes++;
            int gen = generation;
            work.execute(() -> {
                Still s = null;
                try {
                    s = maker.make(in, sw, sh, scale);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // none: the classic pop-up at its moments, tried again later
                }
                Still got = s;
                main.execute(() -> {
                    if (gen != generation) {
                        if (got != null) got.recycle();
                        return;
                    }
                    making = false;
                    if (got == null) failedAt = now;
                    else ready = got;
                });
            });
        }

        /** At a moment (main thread): the picture made for this game, still the Run's (the card copies it); null when it is not ready. */
        public Still ready(String gameId) {
            return ready != null && gameId != null && gameId.equals(ready.gameId) && !ready.picture.isRecycled() ? ready : null;
        }

        /** Everything let go (another game, another style, the host gone). */
        public void gone() {
            generation++;
            if (ready != null) ready.recycle();
            ready = null;
            key = null;
            making = false;
            failedAt = -1;
        }

        private static Executor mainThread() {
            Handler h = new Handler(Looper.getMainLooper());
            return h::post;
        }
    }
}
