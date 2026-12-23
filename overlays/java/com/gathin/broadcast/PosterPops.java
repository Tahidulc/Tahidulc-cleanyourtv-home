package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;

import java.util.concurrent.Executor;

/**
 * The card poster's looks as kick-off and goal pop-ups, the same on Homefield TV and the phone (the family, of the
 * menu's "Kick-off and goal pop-ups": "I want you to add the card posters styles for this"): each of the card reveal's
 * looks (the fixture poster, the eleven matchday looks, Auto) is a pop-up style too. A poster style shows the match's
 * poster as a card of its own shape (the family: "more like a long square look": the whole picture, never cut, a
 * little taller than the other styles), with what the moment says in a band under it, lettered at the pop-up's own
 * size so it reads from the sofa (the picture's own lettering is the poster's, small at this size): the fixture at
 * kick-off; the new score, the scorer and his minute after a goal; the score at the second half and at full time.
 *
 * <p>It follows the other styles in everything else: the same moments, time up and sounds (the apps show it as they
 * show the live plates, LivePopUps.show), the place the family chose for pop-ups (PopUps' places), inside the safe
 * area and never over the board (at), and the Pop-up size the menu has (scale).
 *
 * <p>The poster is made ahead, off the main thread, on the card posters' own thread (Run: from the same inputs and
 * with the same fallbacks as the card reveal's, FixturePosters.build), small: only the picture the card shows is
 * kept. Nothing is made at the moment itself but the card's words on it (compose: a copy and a few lines); when the
 * picture is not ready the app plays the Classic style instead.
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
     * The card against the screen (the TV's) or the picture (the phone's) at the middle Pop-up size: the most of the
     * height it takes, the most of the width, and its band's height (of the screen's height). A picture narrower than
     * four by five (the sofa's own artwork) is given a little more height, so its card is not a sliver (TALLER, at most
     * MOST_TALLER times).
     */
    public static final float TV_TALL = 0.56f, TV_WIDE = 0.32f, TV_BAND = 0.105f, PHONE_TALL = 0.70f, PHONE_WIDE = 0.36f, PHONE_BAND = 0.13f;
    static final float TALLER = 0.75f, MOST_TALLER = 1.18f;
    /** The shapes a picture may have (width over height): anything outside is taken as the nearest. */
    static final float NARROWEST = 0.5f, WIDEST = 2f;
    /** The gap kept between the card and the board, of the screen's height (PopUps' own gap is a thin strip's: far too wide for a card). */
    public static final float GAP = 0.02f;
    /** When there is no room for it at its size, it is tried a little smaller, down to this much of its size. */
    static final float SHRINK = 0.92f, SMALLEST = 0.6f;

    /** Pure: the Pop-up size (PopUps.SIZES) as the card's: Board size a little smaller, 1.5× (the default) its own, 2× a little bigger. */
    public static float scale(String size) {
        String s = PopUps.size(size);
        return PopUps.SIZE_BOARD.equals(s) ? 0.85f : PopUps.SIZE_TWICE.equals(s) ? 1.18f : 1f;
    }

    /**
     * Pure: the card for a picture of a shape (aspect: its width over its height), {width, height, band}: the picture
     * whole in its top (width by height less the band), the band under it. On a screen (or picture) sw by sh, never more
     * than the safe area.
     */
    public static int[] size(float aspect, int sw, int sh, float scale, boolean phone) {
        if (sw <= 0 || sh <= 0 || scale <= 0f) return new int[]{0, 0, 0};
        float a = Math.max(NARROWEST, Math.min(WIDEST, aspect > 0f ? aspect : 0.8f));
        float safe = 1f - 2f * PopUps.SAFE;
        float taller = Math.max(1f, Math.min(MOST_TALLER, 1f + (0.8f - a) * TALLER));
        float tall = Math.min((phone ? PHONE_TALL : TV_TALL) * scale * taller, safe);
        float wide = Math.min((phone ? PHONE_WIDE : TV_WIDE) * scale, safe);
        int band = Math.round(sh * (phone ? PHONE_BAND : TV_BAND) * scale);
        int h = Math.round(sh * tall), w = Math.round((h - band) * a), most = Math.round(sw * wide);
        if (w > most) {
            w = most;
            h = Math.round(w / a) + band;
        }
        return new int[]{Math.max(1, w), Math.max(band + 1, h), band};
    }

    /** Pure: the gap between the card and the board on a screen sh high. */
    public static int gap(int sh) {
        return Math.max(8, Math.round(sh * GAP));
    }

    /**
     * Pure: where a card pw by ph goes, {left, top}, on a screen sw by sh with the board at (bl, bt), bw by bh (bw or bh
     * 0: no board): at the family's pop-up place (PopUps.place, for where the board is), inside the 5 % safe area, never
     * over the board nor within gap of it: moved off it down or up (away from the board's own edge of the screen), else
     * to its side. Null when it cannot be put there at this size (fit tries it smaller).
     */
    public static int[] at(String kept, int sw, int sh, int bl, int bt, int bw, int bh, int pw, int ph) {
        int mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE), g = gap(sh);
        if (pw <= 0 || ph <= 0 || pw > sw - 2 * mx || ph > sh - 2 * my) return null;
        boolean board = bw > 0 && bh > 0;
        boolean top = !board || PopUps.boardAtTop(bt, bh, sh), boardLeft = !board || bl + bw / 2f < sw / 2f;
        int x, y;
        switch (PopUps.place(kept, top)) {
            case PopUps.UNDER:
                x = boardLeft ? bl : bl + bw - pw;
                y = bt + bh + g;
                break;
            case PopUps.ABOVE:
                x = boardLeft ? bl : bl + bw - pw;
                y = bt - g - ph;
                break;
            case PopUps.BANNER:
                x = (sw - pw) / 2;
                y = my;
                break;
            case PopUps.CORNER:
                x = boardLeft ? sw - mx - pw : mx;
                y = top ? sh - my - ph : my;
                break;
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
        w.chip = p.goal ? "GOAL" : p.headline;
        w.sub = p.goal ? LivePopUpPlates.scorerLine(scorer, mark, minute) : clean(compName);
        return w;
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    // ---- the card (off the main thread) ---------------------------------------------------------------------------------

    /** The least the line beside the chip is shrunk to on a narrow card (then cut, an ellipsis at its end). */
    static final float SUB_LEAST = 0.74f;
    /** The names are kept while they fit at this much of their size (else the codes); the least the line is shrunk to. */
    static final float NAMES_LEAST = 0.78f, MAIN_LEAST = 0.5f;
    /** A line shrunk to its room is lettered a hair under it, so that rounding never cuts it. */
    static final float SNUG = 0.985f;
    /** The card's ground and its lettering: the app's dark glass, white, the chip in the accent handed in. */
    static final int GROUND = 0xFF0E1222, INK = 0xFFFFFFFF, SOFT = 0xE6FFFFFF, RIM = 0x59FFFFFF, CHIP_INK = 0xFF0E1222;

    /**
     * The card as a bitmap cw by ch: the picture whole in its top (scaled to the card's width, never cut), the band (its
     * bottom `band` px) with the two sides and the score lettered large, the moment's chip and its line under them;
     * rounded, a thin rim. Off the main thread (a copy of the picture and a few lines: nothing fetched or decoded). Null
     * when it cannot be made.
     */
    public static Bitmap compose(Context c, Bitmap picture, Words w, int cw, int ch, int band, int accent) {
        if (picture == null || picture.isRecycled() || w == null || cw <= 0 || ch <= band || band <= 0) return null;
        Bitmap out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
        try {
            draw(c, new Canvas(out), picture, w, cw, ch, band, accent);
            return out;
        } catch (RuntimeException e) {
            // the picture let go under it (another game, another style, at this very moment): no card
            out.recycle();
            return null;
        }
    }

    private static void draw(Context c, Canvas cv, Bitmap picture, Words w, int cw, int ch, int band, int accent) {
        float rad = Math.min(cw, ch) * 0.05f;
        RectF all = new RectF(0, 0, cw, ch);
        Path round = new Path();
        round.addRoundRect(all, rad, rad, Path.Direction.CW);
        cv.save();
        cv.clipPath(round);
        cv.drawColor(GROUND);
        // the picture whole: its own shape kept (the card was sized to it), middled if a pixel or two out
        int ph = ch - band;
        float s = Math.min(cw / (float) picture.getWidth(), ph / (float) picture.getHeight());
        float dw = picture.getWidth() * s, dh = picture.getHeight() * s;
        RectF dst = new RectF((cw - dw) / 2f, (ph - dh) / 2f, (cw + dw) / 2f, (ph + dh) / 2f);
        cv.drawBitmap(picture, null, dst, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        // the band: the two sides and the score, as large as its width takes; then the chip and its line
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x33FFFFFF);
        cv.drawRect(0, ph, cw, ph + Math.max(1f, band * 0.012f), line);
        Typeface bold = Lexend.at(c, Lexend.BOLD), semi = Lexend.at(c, Lexend.SEMIBOLD);
        float pad = band * 0.2f, room = cw - 2f * pad;
        TextPaint big = text(bold, band * 0.36f, INK);
        big.setTextAlign(Paint.Align.CENTER);
        // the names where they fit, a little smaller if that is all it takes; else the codes; either lettered smaller
        // still on a narrow card, and only then cut (the score is what the line is there for)
        float full = big.getTextSize(), wide = big.measureText(w.main);
        String main = w.main;
        if (wide > room && wide * NAMES_LEAST > room && !w.brief.isEmpty()) main = w.brief;
        float need = big.measureText(main);
        if (need > room && need > 0f) big.setTextSize(Math.max(full * MAIN_LEAST, full * SNUG * room / need));
        cv.drawText(fit(big, main, room), cw / 2f, ph + band * 0.47f, big);
        TextPaint chipP = text(bold, band * 0.17f, CHIP_INK), subP = text(semi, band * 0.2f, SOFT);
        chipP.setLetterSpacing(0.06f);
        float chipPad = band * 0.1f, chipW = w.chip.isEmpty() ? 0f : chipP.measureText(w.chip) + 2f * chipPad, between = w.chip.isEmpty() ? 0f : band * 0.1f;
        // the line beside the chip (the scorer, the competition): lettered a little smaller on a narrow card before it is cut
        float subRoom = room - chipW - between, subNeed = subP.measureText(w.sub == null ? "" : w.sub);
        if (subNeed > subRoom && subRoom > 0f) subP.setTextSize(subP.getTextSize() * Math.max(SUB_LEAST, SNUG * subRoom / subNeed));
        String sub = fit(subP, w.sub, subRoom);
        float subW = subP.measureText(sub), total = chipW + (sub.isEmpty() ? 0f : between + subW);
        float x = (cw - total) / 2f, base = ph + band * 0.8f, chipH = band * 0.27f;
        if (chipW > 0f) {
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(accent);
            // middled on the line beside it (about its small letters' height)
            float mid = base - subP.getTextSize() * 0.34f;
            RectF chip = new RectF(x, mid - chipH / 2f, x + chipW, mid + chipH / 2f);
            cv.drawRoundRect(chip, chipH / 2f, chipH / 2f, fill);
            cv.drawText(w.chip, x + chipPad, mid + chipP.getTextSize() * 0.36f, chipP);
        }
        if (!sub.isEmpty()) cv.drawText(sub, x + chipW + between, base, subP);
        cv.restore();
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        float rw = Math.max(1.5f, ch * 0.003f);
        rim.setStrokeWidth(rw);
        rim.setColor(RIM);
        cv.drawRoundRect(new RectF(rw / 2f, rw / 2f, cw - rw / 2f, ch - rw / 2f), rad, rad, rim);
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
                float a = art ? d.plate.getWidth() / (float) Math.max(1, d.plate.getHeight()) : d.theme.aspectW / (float) d.theme.aspectH;
                int[] s = size(a, sw, sh, scale, phone);
                int pw = s[0], ph = s[1] - s[2];
                Bitmap b = MatchdayPoster.make(c, d.theme, d, FixturePosters.PRE, -1, -1, pw, ph, ph);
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
