package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Locale;
import java.util.Random;

/**
 * The fixture poster, the card reveal the family chose from the mock-up (tools/fixture.py in the poster mock-ups): four
 * tall player strips, two a side (home left, away right), round a centre column in the competition's colour, over a
 * night-graded picture of the ground the game is at. Each strip is a gradient in the kit its team wears for the game,
 * zig-zag arrow bands drifting up the whole time, and a player cut like the poster, placed by his eyes as FaceDetector
 * found them (place): his eyes EYE_GAP of a strip apart, their middle EYE_LINE down the strip and on the strip's edge
 * nearest the column, so the edge cuts his face through the nose; a little extra contrast, a side light and a light
 * grain, the foot fading into the ground. Only a perfect photo is drawn (passes: a see-through cut-out at least
 * MIN_WIDTH across, exactly one face found with MIN_CONFIDENCE, blown up no more than MAX_UPSCALE): without four of
 * them there is no poster (prepare gives null) and the classic card plays; never a silhouette or a stand-in face.
 * The column holds both crests in white with a faint glow, VS, and
 * the competition's logo in its own colours (at half and full time the column says HALF TIME or FULL TIME with the score
 * as the picture shows it, in VS's place). The ground's name bottom left, HOME V AWAY bottom right. 3.5 s (the owner's
 * change, not the mock-up's 6), everything there by 1.5 s: the ground fades in and moves (0 to 0.5 s), the column wipes
 * down (0.1 to 0.6), the strips slide in (0.25 to 0.8; the inner ones from below, the outer from above, a little
 * overshoot), the crests pop (over half a second each, from 0.6 and 0.7 s, a gentle overshoot), VS or the score (0.8 to
 * 1.25), the logo fades up (0.95 to 1.4), the words slide in (1.05 to 1.5), then from 2.9 s it all goes the other way and
 * the picture is back by 3.5 s (no light sweep: the owner's change); the match stats follow straight after (DURATION_MS).
 *
 * <p>Kind to playback: everything is made once, off the main thread (prepare: each strip's arrow tile and its player,
 * the column, the white crests, the words, the graded ground), so a frame only translates, alpha-blends and scrolls
 * what is made (draw). Its bitmaps are its own and let go with recycle. Its pure rules (the layout, the timeline, the
 * colours, the crest's white, the crop) are tested without drawing.
 */
public final class FixturePoster {

    // ---- the data ---------------------------------------------------------------------------------------------------

    /** One player on a strip: his name (for the record, never drawn), his cut-out and his eyes in it. */
    public static final class Player {
        public String name = "";
        public Bitmap photo;
        /** His eyes in the photo (its pixels), as FixturePosters.eyesOf found them: {middle x, middle y, apart, confidence, faces}. */
        public float[] eyes;
        /** The kit the photo shows him in ("home" for the sources' usual photo). */
        public String kit = "home";
    }

    /** One side: its name in words, the kit it wears ({body, trim}, its type), its crest, its two players. */
    public static final class Side {
        public String name = "";
        public int body = 0xFF8A8F99, trim;
        public String kit = "home";
        public Bitmap crest;
        public final Player[] players = {new Player(), new Player()};
    }

    /** What the poster shows: both sides, the ground (its name and picture: null for the night sky), the competition. */
    public static final class Model {
        public String gameId = "";
        public final Side home = new Side(), away = new Side();
        public String venue = "";
        public Bitmap stadium;
        public Bitmap compLogo;
        /** The column's {top, foot} colours (compShades). */
        public int[] comp = {KitBoards.SKY_TOP, KitBoards.SKY_FOOT};
        /** Whether the players are from the confirmed line-ups (else the clubs' top scorers). */
        public boolean confirmed;
        /**
         * A matchday look's poster in the fixture poster's place (the card reveal's other looks: MatchdayPoster): when
         * set, prepare makes that look instead, and the players above are not used.
         */
        public MatchdayPoster.Data matchday;

        /** Its own pictures let go (the poster made from it keeps copies of what it needs). */
        public void recycle() {
            for (Side s : new Side[]{home, away}) {
                free(s.crest);
                s.crest = null;
                for (Player p : s.players) {
                    free(p.photo);
                    p.photo = null;
                }
            }
            free(stadium);
            stadium = null;
            free(compLogo);
            compLogo = null;
            if (matchday != null) matchday.recycle();
            matchday = null;
        }
    }

    // ---- the timeline (the mock-up's, in seconds) ------------------------------------------------------------------

    /** The whole reveal; the match stats come straight after. */
    public static final long DURATION_MS = 3_500L;
    /** When it starts going (the strips slide away, the column wipes up). */
    public static final long OUT_MS = 2_900L;
    /**
     * Its sound (broadcast/sfx/poster-rush.ogg, the owner's pick): one rush the poster's length, loudest about 0.8 s in as
     * the crests pop, played once as it starts in place of the swishes in and out (the classic card keeps its swish).
     */
    public static final String SOUND = "poster-rush";
    /** When the sound starts, ms from the poster's start. */
    public static final long SOUND_AT_MS = 0L;
    /** The middle of the eyes this far down a strip (the owner's rule: placed by the eyes, never the top of the hair). */
    public static final float EYE_LINE = 0.26f;
    /** The eyes this share of a strip apart. */
    public static final float EYE_GAP = 0.5f;
    /** A photo passes (passes) when it is a see-through cut-out this wide or more, with exactly one face found with this
     * confidence or more, blown up no more than this to place it. */
    public static final int MIN_WIDTH = 400;
    public static final float MIN_CONFIDENCE = 0.4f, MAX_UPSCALE = 2.2f;
    /** A cut-out is see-through with this share of its pixels (all but) clear. */
    static final float CLEAR_SHARE = 0.08f;

    /** The timeline in seconds: everything is going from OUT, gone by END. */
    static final float OUT = OUT_MS / 1000f, END = DURATION_MS / 1000f;

    /** Pure: when the stats follow a poster that started at start (ms). */
    public static long statsAt(long start) {
        return start + DURATION_MS;
    }

    static float clamp(float x) {
        return x < 0f ? 0f : x > 1f ? 1f : x;
    }

    static float easeOut(float x) {
        x = clamp(x);
        return 1f - (1f - x) * (1f - x) * (1f - x);
    }

    static float easeIn(float x) {
        x = clamp(x);
        return x * x * x;
    }

    /** The mock-up's overshoot. */
    static float back(float x) {
        x = clamp(x);
        float c = 1.7f, y = x - 1f;
        return 1f + (c + 1f) * y * y * y + c * y * y;
    }

    /** Where t (s) is between a and b (unclamped). */
    static float ph(float a, float b, float t) {
        return (t - a) / (b - a);
    }

    /** The strips' order in: {strip, direction (-1 from above, 1 from below), start (s)}; the outer ones from above. */
    static final float[][] ORDER = {{0, -1, 0.32f}, {1, 1, 0.25f}, {2, 1, 0.25f}, {3, -1, 0.32f}};
    /** How long a strip takes to slide in (the outer ones in by 0.8 s). */
    static final float STRIP_IN = 0.48f;

    /** Pure: a strip's vertical offset at t (s), in reference pixels times the slide (stripH + 100). */
    static float stripOffset(int i, float t) {
        float dir = ORDER[i][1], st = ORDER[i][2];
        float kin = back(ph(st, st + STRIP_IN, t));
        float kout = easeIn(ph(OUT + (i == 0 || i == 3 ? 0.05f : 0f), OUT + 0.5f, t));
        return dir * (1f - kin) - dir * kout;
    }

    /** Pure: a strip's alpha at t (0 before it starts). */
    static float stripAlpha(int i, float t) {
        float st = ORDER[i][2];
        if (back(ph(st, st + STRIP_IN, t)) <= 0f) return 0f;
        float kout = easeIn(ph(OUT + (i == 0 || i == 3 ? 0.05f : 0f), OUT + 0.5f, t));
        return Math.min(1f, clamp(ph(st, st + 0.12f, t))) * (1f - kout * 0.6f);
    }

    /** Pure: how much of the column is down at t (0 to 1). */
    static float columnDown(float t) {
        return easeOut(ph(0.1f, 0.6f, t)) * (1f - easeIn(ph(OUT + 0.05f, OUT + 0.55f, t)));
    }

    /** Pure: the backdrop's alpha (sky and ground): in over the picture, out to it at the end (the mock-up went to black). */
    static float backdrop(float t) {
        return easeOut(ph(0f, 0.3f, t)) * (1f - easeIn(ph(END - 0.4f, END, t)));
    }

    /** Pure: everything's going, from OUT_MS. */
    static float outK(float t) {
        return easeIn(ph(OUT, OUT + 0.6f, t));
    }

    /** Pure: the ground's zoom at t (the mock-up's: 1.08 easing to 1). */
    static float zoom(float t) {
        return 1.08f - 0.08f * easeOut(ph(0f, END, t));
    }

    /** The pops' gentle overshoot (the strips keep the mock-up's). */
    static float gentle(float x) {
        x = clamp(x);
        float c = 1.1f, y = x - 1f;
        return 1f + (c + 1f) * y * y * y + c * y * y;
    }

    /** Pure: the home crest's, the away crest's and the middle's (VS or the score) pop at t; the logo's fade. */
    static float crestPop(boolean home, float t) {
        return home ? gentle(ph(0.6f, 1.1f, t)) : gentle(ph(0.7f, 1.2f, t));
    }

    static float middlePop(float t) {
        return gentle(ph(0.8f, 1.25f, t));
    }

    static float logoIn(float t) {
        return easeOut(ph(0.95f, 1.4f, t));
    }

    static float wordsIn(float t) {
        return easeOut(ph(1.05f, 1.5f, t));
    }

    /** The arrows' drift up, reference pixels a second (the owner's: slower than the mock-up's 150). */
    static final float DRIFT = 70f;
    /** The arrows' light and dark bands' alpha (the owner's: 55% and 60% of the mock-up's 70 and 56). */
    static final int ARROW_LIGHT = 38, ARROW_DARK = 34;

    // ---- the layout ----------------------------------------------------------------------------------------------------

    /** Where everything is for a screen w by h (the mock-up's 1920 x 1080 scaled by its height). */
    public static final class Layout {
        public final int w, h;
        public final float k;
        /** The column's width and left, each strip's width, the strips' lefts. */
        public final int cw, cx, sw;
        public final int[] xs = new int[4];
        /** The strips' and the column's heights, the arrows' period (a tile's height). */
        public final int stripH, colH, step;

        Layout(int w, int h) {
            this.w = Math.max(1, w);
            this.h = Math.max(1, h);
            k = this.h / 1080f;
            int c0 = Math.round(300 * k);
            sw = Math.max(1, (this.w - c0) / 4);
            cw = this.w - 4 * sw;
            cx = 2 * sw;
            xs[0] = 0;
            xs[1] = sw;
            xs[2] = 2 * sw + cw;
            xs[3] = 3 * sw + cw;
            stripH = Math.round(940 * k);
            colH = Math.round(980 * k);
            step = Math.max(8, Math.round(420 * k));
        }

        /** Reference pixels to these. */
        public float px(float ref) {
            return ref * k;
        }
    }

    public static Layout layout(int w, int h) {
        return new Layout(w, h);
    }

    // ---- the colours ---------------------------------------------------------------------------------------------------

    /**
     * Pure: a strip's gradient {top, middle, foot} from the kit's colour, as the mock-up's: its own colour at the top,
     * turning toward the Premier League's purple (a red, a blue) or a green (a yellow, an orange), whichever is nearer
     * round the colour wheel, and darker at the foot (a dark kit more so).
     */
    public static int[] stripShades(int body) {
        float[] hsv = hsv(body);
        float hue = hsv[0], s = hsv[1], v = hsv[2];
        float toPurple = signedTurn(hue, 270f), toGreen = signedTurn(hue, 110f);
        boolean purple = Math.abs(toPurple) <= Math.abs(toGreen);
        float turn = purple ? toPurple : toGreen;
        float midK = purple ? 0.32f : 0.27f, footK = purple ? 0.85f : 0.55f;
        // a grey or white kit has no hue to turn
        float sat = s < 0.08f ? 0f : 1f;
        int mid = rgb(hue + turn * midK * sat, s + (0.9f - s) * 0.4f * sat, v * 0.93f);
        float light = v * (1f - s / 2f);
        int foot = rgb(hue + turn * footK * sat, s + (0.75f - s) * 0.9f * sat, v * (0.2f + 0.85f * light));
        return new int[]{0xFF000000 | body, mid, foot};
    }

    /** Pure: the shortest turn from a hue to another (-180 to 180). */
    static float signedTurn(float from, float to) {
        float d = (to - from) % 360f;
        if (d > 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    static float[] hsv(int c) {
        float r = ((c >> 16) & 0xFF) / 255f, g = ((c >> 8) & 0xFF) / 255f, b = (c & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        float h;
        if (d == 0f) h = 0f;
        else if (max == r) h = 60f * (((g - b) / d) % 6f);
        else if (max == g) h = 60f * ((b - r) / d + 2f);
        else h = 60f * ((r - g) / d + 4f);
        if (h < 0f) h += 360f;
        return new float[]{h, max == 0f ? 0f : d / max, max};
    }

    static int rgb(float h, float s, float v) {
        h = ((h % 360f) + 360f) % 360f;
        s = clamp(s);
        v = clamp(v);
        float c = v * s, x = c * (1f - Math.abs((h / 60f) % 2f - 1f)), m = v - c;
        float r, g, b;
        if (h < 60) { r = c; g = x; b = 0; } else if (h < 120) { r = x; g = c; b = 0; } else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; } else if (h < 300) { r = x; g = 0; b = c; } else { r = c; g = 0; b = x; }
        return 0xFF000000 | Math.round((r + m) * 255) << 16 | Math.round((g + m) * 255) << 8 | Math.round((b + m) * 255);
    }

    static int mix(int a, int b, float k) {
        k = clamp(k);
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | Math.round(ar + (br - ar) * k) << 16 | Math.round(ag + (bg - ag) * k) << 8 | Math.round(ab + (bb - ab) * k);
    }

    /**
     * Pure: the column's {top, middle, foot} from the competition's {top, foot} (compShades): deep at the top, the
     * competition's own colour, lifted toward white at its foot (the Premier League's Sky blue gives the mock-up's).
     */
    static int[] columnShades(int[] comp) {
        int top = comp == null || comp.length < 2 ? KitBoards.SKY_TOP : comp[0], foot = comp == null || comp.length < 2 ? KitBoards.SKY_FOOT : comp[1];
        return new int[]{mix(foot, 0xFF000000, 0.45f), 0xFF000000 | top, mix(top, 0xFFFFFFFF, 0.5f)};
    }

    /**
     * The column's colours for a competition (its slug, else its name), as the scoreboards have them: the Premier League
     * keeps the Sky blue (KitBoards.SKY_TOP to SKY_FOOT); the Europa and Conference Leagues their boards' orange and green;
     * any other its scoreboard colour (Team Capsule's, else TilesBoard's), lifted and deepened as the Sky boards do. My
     * team's colour is never used here: the column is the competition's.
     */
    public static int[] compShades(CompBug.Kind kind, String slug, String name) {
        String s = CompIcons.slugOf(slug, name);
        CompBug.Kind k = TilesBoard.compOf(kind, name);
        if ("eng.1".equals(s) || k == CompBug.Kind.PL || k == CompBug.Kind.PL_US) return new int[]{KitBoards.SKY_TOP, KitBoards.SKY_FOOT};
        // the competition's own colour (KitBoards.ownColour, the one source the pop-ups and boards read), else the boards'
        int c = KitBoards.ownColour(slug, name);
        if (c == 0 && (k == null || k == CompBug.Kind.R2016)) return new int[]{KitBoards.SKY_TOP, KitBoards.SKY_FOOT};
        if (c == 0) c = TilesBoard.compColour(k);
        return KitBoards.skyShades(0xFF000000 | c);
    }

    // ---- the crests' white ---------------------------------------------------------------------------------------------

    /** Pure: a pixel's lightness as the mock-up's (ITU-R 601). */
    static int luma(int c) {
        return (((c >> 16) & 0xFF) * 299 + ((c >> 8) & 0xFF) * 587 + (c & 0xFF) * 114) / 1000;
    }

    /** Pure: the share of a crest's solid pixels that are light (over 150); below MARK it is a one-colour mark. */
    public static float lightShare(int[] argb) {
        int solid = 0, light = 0;
        for (int c : argb) {
            if ((c >>> 24) <= 128) continue;
            solid++;
            if (luma(c) > 150) light++;
        }
        return solid == 0 ? 0f : light / (float) solid;
    }

    /** A crest with fewer light pixels than this is a one-colour mark: drawn solid white. */
    public static final float MARK = 0.05f;

    /**
     * Pure: a crest drawn white, as the poster's: a one-colour mark (under MARK light: the liver bird) solid white where
     * it is; a crest with its own light lines (Arsenal's) keeps those lines white over a see-through fill (its alpha by
     * its lightness). Every pixel white, its alpha the crest's times that.
     */
    public static int[] whiten(int[] argb) {
        int[] out = new int[argb.length];
        boolean mark = lightShare(argb) < MARK;
        for (int i = 0; i < argb.length; i++) {
            int a = argb[i] >>> 24;
            int keep = mark ? 255 : Math.min(255, Math.round(25 + Math.max(0, luma(argb[i]) - 70) * 1.6f));
            out[i] = (a * keep / 255) << 24 | 0xFFFFFF;
        }
        return out;
    }

    // ---- the crop ------------------------------------------------------------------------------------------------------

    /**
     * Pure: where a cut-out goes on its strip, {scale, left, top} (strip pixels), from his eyes in it ({middle x, middle y,
     * apart}, photo pixels): the eyes EYE_GAP of the strip apart, their middle EYE_LINE down the strip and on its edge
     * nearest the column (home: its right edge, away: its left), so the edge cuts his face through the nose. The same eye
     * line and gap whatever the photo's size.
     */
    public static float[] place(float[] eyes, int sw, int stripH, boolean home) {
        float s = scaleFor(eyes[2], sw);
        return new float[]{s, (home ? sw : 0) - eyes[0] * s, stripH * EYE_LINE - eyes[1] * s};
    }

    /** Pure: how much a photo is blown up on a strip sw wide when his eyes are apart pixels apart in it. */
    public static float scaleFor(float apart, int sw) {
        return apart <= 0f ? Float.POSITIVE_INFINITY : sw * EYE_GAP / apart;
    }

    /** Pure: whether a cut-out's pixels (argb) are see-through round him: CLEAR_SHARE of them or more (all but) clear. */
    public static boolean seeThrough(int[] argb) {
        if (argb == null || argb.length == 0) return false;
        int clear = 0;
        for (int c : argb) if ((c >>> 24) < 16) clear++;
        return clear >= argb.length * CLEAR_SHARE;
    }

    /**
     * Pure: the owner's gate for a photo on a strip sw wide: a see-through cut-out at least MIN_WIDTH across, exactly one
     * face found (eyes: {middle x, middle y, apart, confidence, faces}) with MIN_CONFIDENCE or more, blown up no more than
     * MAX_UPSCALE. Anything less is not drawn: the next player is tried, else the classic card.
     */
    public static boolean passes(boolean seeThrough, int width, float[] eyes, int sw) {
        return seeThrough && width >= MIN_WIDTH && eyes != null && eyes.length >= 5 && Math.round(eyes[4]) == 1
                && eyes[3] >= MIN_CONFIDENCE && eyes[2] > 0f && scaleFor(eyes[2], sw) <= MAX_UPSCALE;
    }

    /** Pure: whether a model has its four players, each with his photo and his eyes in it (else no poster: the classic card). */
    public static boolean complete(Model m) {
        if (m == null) return false;
        // a matchday look's model: whether its look has its full-art plate or its photos
        if (m.matchday != null) return MatchdayPoster.ready(m.matchday);
        for (Side s : new Side[]{m.home, m.away}) {
            for (Player p : s.players) if (p.photo == null || p.photo.isRecycled() || p.eyes == null || p.eyes.length < 3) return false;
        }
        return true;
    }

    /** Pure: whether every photo of a complete model is blown up no more than MAX_UPSCALE on strips sw wide. */
    public static boolean sharpAt(Model m, int sw) {
        if (!complete(m)) return false;
        if (m.matchday != null) return true;
        for (Side s : new Side[]{m.home, m.away}) for (Player p : s.players) if (scaleFor(p.eyes[2], sw) > MAX_UPSCALE) return false;
        return true;
    }

    /** Pure: the ground's name as the poster says it: in capitals, STADIUM after a one-word ground (ANFIELD STADIUM). */
    public static String venueWords(String venue) {
        String v = venue == null ? "" : venue.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        if (v.isEmpty()) return "";
        if (v.indexOf(' ') < 0 && !v.contains("STADIUM") && !v.contains("PARK") && !v.contains("ARENA") && !v.contains("GROUND")) {
            v = v + " STADIUM";
        }
        return v;
    }

    /** Pure: the fixture as the poster says it: HOME V AWAY. */
    public static String fixtureWords(String home, String away) {
        String h = home == null ? "" : home.trim().toUpperCase(Locale.ROOT), a = away == null ? "" : away.trim().toUpperCase(Locale.ROOT);
        if (h.isEmpty() || a.isEmpty()) return h + a;
        return h + " V " + a;
    }

    /** The column's middle before kick-off, at half time and at full time (FixturePosters.PRE, HT, FT). */
    static final String PRE = "pre", HT = "ht", FT = "ft";

    /**
     * Pure: what the column says between the crests at a moment, {label, score}: before kick-off {null, null} (VS); at
     * half or full time "HALF TIME" or "FULL TIME" and the score as the picture shows it, home first ("1 \u2013 0"), or
     * the label alone when that score is not known (never a score the picture has not shown).
     */
    public static String[] middle(String moment, int home, int away) {
        String label = HT.equals(moment) ? "HALF TIME" : FT.equals(moment) ? "FULL TIME" : null;
        if (label == null) return new String[]{null, null};
        return new String[]{label, home >= 0 && away >= 0 ? scoreWords(home, away) : null};
    }

    /** Pure: a score as the column says it: home first, an en dash between. */
    public static String scoreWords(int home, int away) {
        return home + " \u2013 " + away;
    }

    /** Pure: the side light on a strip's photo, brighter on the left (true) or the right, as the mock-up's. */
    static boolean litLeft(int strip) {
        int idx = strip % 2;
        boolean away = strip >= 2;
        return (idx + (away ? 1 : 0)) % 2 == 0;
    }

    // ---- made once -----------------------------------------------------------------------------------------------------

    private final Layout l;
    /** Each strip's player (fade at its foot baked in), its arrows' tile, the grain tile. */
    private final Bitmap[] people = new Bitmap[4];
    private final Bitmap[] arrows = new Bitmap[4];
    private Bitmap grain, column, homeCrest, awayCrest, vs, logo, left, right, ground;
    /** HALF TIME and FULL TIME (made with the rest), the score (made at the moment: setMoment). */
    private Bitmap htLabel, ftLabel, score;
    /** Sports' still of a game being played (setLive): its own label over the score, in HALF TIME's place; null otherwise. */
    private Bitmap liveLabel;
    private String moment = PRE;

    private final Paint[] bgPaint = new Paint[4], arrowPaint = new Paint[4], grainPaint = new Paint[4];
    private final BitmapShader[] arrowShader = new BitmapShader[4];
    private final Matrix[] arrowMatrix = new Matrix[4];
    private final Paint pic = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), sky = new Paint();
    private final Matrix m = new Matrix();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final int[] skyShade = {0xFF0A0E28, 0xFF283C78};
    private boolean recycled;
    /** A matchday look's poster played in this one's place (prepare with Model.matchday): it draws, sizes and lets go. */
    private MatchdayPoster.Reveal look;

    private FixturePoster(Layout l) {
        this.l = l;
    }

    /** Whether it is a matchday look's poster (the card reveal's other looks), not the fixture poster's strips. */
    public boolean matchday() {
        return look != null;
    }

    /** The look it was made in, as the card reveal saves it: a matchday look's name, else the fixture poster's. */
    public String lookName() {
        return look == null ? FixturePosters.POSTER : PosterLooks.name(look.theme());
    }

    /** The layout it was made for. */
    public Layout layout() {
        return l;
    }

    /** Whether it was made for a screen this size. */
    public boolean fits(int w, int h) {
        return l.w == w && l.h == h;
    }

    /** Its bitmaps' bytes, for the memory log. */
    public long bytes() {
        long n = look == null ? 0 : look.bytes();
        for (Bitmap b : new Bitmap[]{grain, column, homeCrest, awayCrest, vs, logo, left, right, ground, htLabel, ftLabel, score}) n += size(b);
        for (int i = 0; i < 4; i++) n += size(people[i]) + size(arrows[i]);
        return n;
    }

    private static long size(Bitmap b) {
        return b == null || b.isRecycled() ? 0 : b.getByteCount();
    }

    /** Every bitmap let go (main thread, once it is off the screen). */
    public void recycle() {
        recycled = true;
        if (look != null) look.recycle();
        for (int i = 0; i < 4; i++) {
            free(people[i]);
            free(arrows[i]);
            people[i] = null;
            arrows[i] = null;
        }
        for (Bitmap b : new Bitmap[]{grain, column, homeCrest, awayCrest, vs, logo, left, right, ground, htLabel, ftLabel, score, liveLabel}) free(b);
        grain = column = homeCrest = awayCrest = vs = logo = left = right = ground = htLabel = ftLabel = score = liveLabel = null;
    }

    public boolean recycled() {
        return recycled;
    }

    static void free(Bitmap b) {
        if (b != null && !b.isRecycled()) b.recycle();
    }

    /**
     * Everything made for a screen w by h from what it shows (off the main thread: a few hundred milliseconds of
     * drawing). The model's pictures are read, not kept.
     */
    public static FixturePoster prepare(Context c, Model md, int w, int h) {
        // a matchday look chosen for the card reveal: that look's poster, played in this one's place
        if (md != null && md.matchday != null) {
            MatchdayPoster.Reveal r = MatchdayPoster.reveal(c, md.matchday, w, h);
            if (r == null) return null;
            FixturePoster p = new FixturePoster(new Layout(w, h));
            p.look = r;
            return p;
        }
        Layout lay = new Layout(w, h);
        // four perfect photos, sharp at this size, or no poster at all: the classic card
        if (!sharpAt(md, lay.sw)) return null;
        FixturePoster p = new FixturePoster(lay);
        try {
            p.make(c, md);
        } catch (RuntimeException | OutOfMemoryError e) {
            p.recycle();
            throw e;
        }
        return p;
    }

    private void make(Context c, Model md) {
        Side[] sides = {md.home, md.home, md.away, md.away};
        grain = grainTile(Math.max(32, Math.round(l.px(128))));
        for (int i = 0; i < 4; i++) {
            Side s = sides[i];
            int[] shade = stripShades(s.body);
            bgPaint[i] = new Paint();
            bgPaint[i].setShader(stripGradient(shade));
            arrows[i] = arrowTile(i);
            arrowShader[i] = new BitmapShader(arrows[i], Shader.TileMode.CLAMP, Shader.TileMode.REPEAT);
            arrowMatrix[i] = new Matrix();
            arrowPaint[i] = new Paint(Paint.FILTER_BITMAP_FLAG);
            arrowPaint[i].setShader(new ComposeShader(arrowShader[i], footFade(), PorterDuff.Mode.DST_IN));
            grainPaint[i] = new Paint();
            grainPaint[i].setShader(new ComposeShader(new BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT),
                    footFade(), PorterDuff.Mode.DST_IN));
            people[i] = person(s, s.players[i % 2], i);
        }
        column = column(md.comp);
        float crestPx = l.px(230);
        homeCrest = crest(md.home.crest, crestPx);
        awayCrest = crest(md.away.crest, crestPx);
        vs = words(c, "VS", Lexend.BOLD, l.px(46), 0xFFFFFFFF, Float.MAX_VALUE, 0f);
        float midRoom = l.cw - l.px(40);
        htLabel = words(c, "HALF TIME", Lexend.SEMIBOLD, l.px(24), LABEL, midRoom, 0.14f);
        ftLabel = words(c, "FULL TIME", Lexend.SEMIBOLD, l.px(24), LABEL, midRoom, 0.14f);
        logo = compLogo(md.compLogo);
        float room = l.w / 2f - l.px(90) - l.px(40);
        String place = venueWords(md.venue);
        left = place.isEmpty() ? null : words(c, place, Lexend.SEMIBOLD, l.px(34), 0xF0FFFFFF, room, 0f);
        right = words(c, fixtureWords(md.home.name, md.away.name), Lexend.SEMIBOLD, l.px(34), 0xF0FFFFFF, room, 0f);
        ground = md.stadium == null || md.stadium.isRecycled() ? null : ground(md.stadium);
        sky.setShader(new LinearGradient(0, 0, 0, l.h, skyShade[0], skyShade[1], Shader.TileMode.CLAMP));
    }

    /** HALF TIME and FULL TIME: white, a little see-through. */
    static final int LABEL = 0xC8FFFFFF;
    /** The score's size, before it is shrunk to fit the column. */
    static final float SCORE_PX = 92f;

    /**
     * The moment it plays at (main thread, before play): before kick-off VS; at half or full time the label and the
     * score as the picture shows it (home, away: the board's own, -1 unknown). Only the score is made here, a small
     * picture, shrunk to fit the column.
     */
    public void setMoment(Context c, String slot, int home, int away) {
        if (recycled) return;
        free(liveLabel);
        liveLabel = null;
        if (look != null) {
            look.setMoment(c, slot, home, away);
            moment = HT.equals(slot) || FT.equals(slot) ? slot : PRE;
            return;
        }
        String[] mid = middle(slot, home, away);
        free(score);
        score = null;
        moment = mid[0] == null ? PRE : slot;
        if (mid[1] != null) score = words(c, mid[1], Lexend.BOLD, l.px(SCORE_PX), 0xFFFFFFFF, l.cw - l.px(40), 0f);
    }

    /**
     * A game being played, for Sports' stills (FixtureStills; the scoreboard's card never shows one): label ("LIVE 67'")
     * where HALF TIME goes, over the score as it stands (home, away; -1 unknown: the label alone). Only the label and the
     * score are made here, two small pictures.
     */
    public void setLive(Context c, String label, int home, int away) {
        if (recycled) return;
        String words = label == null || label.trim().isEmpty() ? "LIVE" : label.trim();
        if (look != null) {
            look.setMoment(c, MatchdayPoster.LIVE + words, home, away);
            moment = PRE;
            return;
        }
        free(score);
        free(liveLabel);
        score = null;
        moment = HT;
        liveLabel = words(c, words, Lexend.SEMIBOLD, l.px(24), LABEL, l.cw - l.px(40), 0.14f);
        if (home >= 0 && away >= 0) score = words(c, scoreWords(home, away), Lexend.BOLD, l.px(SCORE_PX), 0xFFFFFFFF, l.cw - l.px(40), 0f);
    }

    /** The moment it is set for (PRE, HT or FT). */
    public String moment() {
        return moment;
    }

    /** Checks only: the score's picture's width, 0 without one. */
    int scoreWidth() {
        return score == null ? 0 : score.getWidth();
    }

    /** A strip's gradient (top, the middle at 55%, the foot), fading out over its last 170 pixels into the ground. */
    private Shader stripGradient(int[] shade) {
        float hgt = l.stripH, fadeFrom = (hgt - l.px(170)) / hgt;
        int steps = 6;
        int[] cols = new int[3 + steps];
        float[] at = new float[3 + steps];
        cols[0] = shade[0];
        at[0] = 0f;
        cols[1] = shade[1];
        at[1] = 0.55f;
        // the foot's colour on the way to the fade's start, then fading as (1 - x)^1.6
        for (int j = 0; j <= steps; j++) {
            float x = j / (float) steps, y = fadeFrom + (1f - fadeFrom) * x;
            float k = (y - 0.55f) / 0.45f;
            int col = mix(shade[1], shade[2], k);
            int a = Math.round(255 * (float) Math.pow(1f - x, 1.6f));
            cols[2 + j] = (a << 24) | (col & 0xFFFFFF);
            at[2 + j] = y;
        }
        return new LinearGradient(0, 0, 0, hgt, cols, at, Shader.TileMode.CLAMP);
    }

    /** The strips' foot fading as (1 - x)^1.6 over their last 170 pixels (an alpha mask). */
    private Shader footFade() {
        float hgt = l.stripH, from = hgt - l.px(170);
        int steps = 6;
        int[] cols = new int[steps + 2];
        float[] at = new float[steps + 2];
        cols[0] = 0xFFFFFFFF;
        at[0] = 0f;
        for (int j = 0; j <= steps; j++) {
            float x = j / (float) steps;
            cols[1 + j] = Math.round(255 * (float) Math.pow(1f - x, 1.6f)) << 24 | 0xFFFFFF;
            at[1 + j] = (from + (hgt - from) * x) / hgt;
        }
        return new LinearGradient(0, 0, 0, hgt, cols, at, Shader.TileMode.CLAMP);
    }

    /**
     * A strip's arrows, one period high (they repeat up the strip): the mock-up's zig-zag bands pointing up, softer (white
     * at ARROW_LIGHT and a darker set beside them at ARROW_DARK), laid by the strip's place across the screen so they run on from strip to strip.
     */
    private Bitmap arrowTile(int i) {
        int w = l.sw, h = l.step;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setMaskFilter(new BlurMaskFilter(Math.max(0.5f, l.px(2)), BlurMaskFilter.Blur.NORMAL));
        int idx = i % 2;
        p.setColor(ARROW_LIGHT << 24 | 0xFFFFFF);
        bands(cv, p, l.xs[i], idx, w, h);
        p.setColor(ARROW_DARK << 24);
        bands(cv, p, l.xs[i] + Math.round(l.px(210)), idx + 3, w, h);
        return b;
    }

    private void bands(Canvas cv, Paint p, int x0, int seed, int w, int h) {
        int amp = Math.max(2, Math.round(l.px(210)));
        float thick = l.px(150);
        int phase = Math.floorMod(Math.round(seed * 57 * l.k), h);
        Path path = new Path();
        for (int i = -2; i <= 2; i++) {
            float y = i * h + phase;
            path.reset();
            boolean first = true;
            int n = 0;
            for (int xx = -amp * 2; xx < w + amp * 2; xx += amp) n++;
            float[] xsP = new float[n], ysP = new float[n];
            int j = 0;
            for (int xx = -amp * 2; xx < w + amp * 2; xx += amp) {
                int gx = xx + x0;
                xsP[j] = xx;
                ysP[j] = y + (Math.floorMod(Math.floorDiv(gx, amp), 2) == 1 ? amp * 0.9f : 0f);
                j++;
            }
            for (j = 0; j < n; j++) {
                if (first) path.moveTo(xsP[j], ysP[j]);
                else path.lineTo(xsP[j], ysP[j]);
                first = false;
            }
            for (j = n - 1; j >= 0; j--) path.lineTo(xsP[j], ysP[j] + thick);
            path.close();
            cv.drawPath(path, p);
        }
    }

    /** The light grain: grey noise round the middle, faint (the mock-up's 22 deep at 26 of 255). */
    private static Bitmap grainTile(int n) {
        int[] px = new int[n * n];
        Random r = new Random(7);
        for (int i = 0; i < px.length; i++) {
            int v = Math.max(0, Math.min(255, 128 + (int) Math.round(r.nextGaussian() * 22)));
            px[i] = 26 << 24 | v << 16 | v << 8 | v;
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }

    /**
     * A strip's player, the strip's size: his cut-out placed by his eyes (place), a little more contrast and a touch less
     * colour, a side light, its foot faded into the ground. Only called with a complete model (prepare).
     */
    private Bitmap person(Side s, Player who, int i) {
        boolean home = i < 2;
        Bitmap photo = who.photo;
        int pw = photo.getWidth(), ph = photo.getHeight();
        int[] px = new int[pw * ph];
        photo.getPixels(px, 0, pw, 0, 0, pw, ph);
        float[] cr = place(who.eyes, l.sw, l.stripH, home);
        Bitmap out = Bitmap.createBitmap(l.sw, l.stripH, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(look(meanLuma(px))));
        m.reset();
        m.postScale(cr[0], cr[0]);
        m.postTranslate(cr[1], cr[2]);
        cv.drawBitmap(photo, m, p);
        // the side light: one side as it is, the other in shade (down to 0.78 of its light), on the photo only
        float l0 = cr[1], l1 = cr[1] + pw * cr[0];
        boolean lit = litLeft(i);
        Paint shade = new Paint();
        shade.setShader(new LinearGradient(l0, 0, l1, 0, lit ? 0x00000000 : 0x37000000, lit ? 0x37000000 : 0x00000000, Shader.TileMode.CLAMP));
        shade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        cv.drawRect(0, 0, l.sw, l.stripH, shade);
        // its foot into the ground
        Paint fade = new Paint();
        fade.setShader(footFade());
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        cv.drawRect(0, 0, l.sw, l.stripH, fade);
        return out;
    }

    /** The photo's average lightness (its solid pixels): the contrast turns round it, as the mock-up's. */
    static int meanLuma(int[] px) {
        long sum = 0;
        int n = 0;
        for (int c : px) {
            if ((c >>> 24) < 128) continue;
            sum += luma(c);
            n++;
        }
        return n == 0 ? 128 : (int) (sum / n);
    }

    /** Pure: the photo's look: colour at 0.88, contrast 1.18 round its mean (as the mock-up's Pillow enhancers). */
    static float[] lookMatrix(int mean) {
        float s = 0.88f, c = 1.18f;
        float lr = 0.299f, lg = 0.587f, lb = 0.114f;
        float[] sat = {
                lr * (1 - s) + s, lg * (1 - s), lb * (1 - s),
                lr * (1 - s), lg * (1 - s) + s, lb * (1 - s),
                lr * (1 - s), lg * (1 - s), lb * (1 - s) + s};
        float off = mean * (1 - c);
        return new float[]{
                sat[0] * c, sat[1] * c, sat[2] * c, 0, off,
                sat[3] * c, sat[4] * c, sat[5] * c, 0, off,
                sat[6] * c, sat[7] * c, sat[8] * c, 0, off,
                0, 0, 0, 1, 0};
    }

    private static ColorMatrix look(int mean) {
        return new ColorMatrix(lookMatrix(mean));
    }

    /**
     * Pure: the ground's night grade as the mock-up's: darker (0.38), less colour (0.7), the reds down, the blues up (blue
     * shadows).
     */
    static float[] nightMatrix() {
        float b = 0.38f, s = 0.7f;
        float lr = 0.299f, lg = 0.587f, lb = 0.114f;
        float[][] sat = {
                {lr * (1 - s) + s, lg * (1 - s), lb * (1 - s)},
                {lr * (1 - s), lg * (1 - s) + s, lb * (1 - s)},
                {lr * (1 - s), lg * (1 - s), lb * (1 - s) + s}};
        float[] gain = {0.8f, 0.92f, 1.35f}, add = {0f, 4f, 22f};
        float[] out = new float[20];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) out[r * 5 + c] = sat[r][c] * b * gain[r];
            out[r * 5 + 4] = add[r];
        }
        out[18] = 1f;
        return out;
    }

    /** The centre column: the competition's colour deepening up to its top, a thin line at its top, its foot fading out. */
    private Bitmap column(int[] comp) {
        int w = l.cw, h = l.colH;
        int[] sh = columnShades(comp);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, 0, h, sh, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setColor(0xA0C8D7FF);
        p.setStrokeWidth(Math.max(1f, l.px(2)));
        cv.drawLine(w / 2f, l.px(40), w / 2f, l.px(130), p);
        Paint fade = new Paint();
        int steps = 6;
        int[] cols = new int[steps + 2];
        float[] at = new float[steps + 2];
        float from = h - l.px(200);
        cols[0] = 0xFFFFFFFF;
        at[0] = 0f;
        for (int j = 0; j <= steps; j++) {
            float x = j / (float) steps;
            cols[1 + j] = Math.round(255 * (float) Math.pow(1f - x, 1.3f)) << 24 | 0xFFFFFF;
            at[1 + j] = (from + (h - from) * x) / h;
        }
        fade.setShader(new LinearGradient(0, 0, 0, h, cols, at, Shader.TileMode.CLAMP));
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        cv.drawRect(0, 0, w, h, fade);
        return b;
    }

    /** A crest in white (whiten), size across its longer side, with a faint white glow round it; null without one. */
    private Bitmap crest(Bitmap given, float size) {
        if (given == null || given.isRecycled()) return null;
        Bitmap cut = trimmed(given);
        if (cut == null) return null;
        float s = size / Math.max(cut.getWidth(), cut.getHeight());
        int cw = Math.max(1, Math.round(cut.getWidth() * s)), ch = Math.max(1, Math.round(cut.getHeight() * s));
        Bitmap scaled = Bitmap.createScaledBitmap(cut, cw, ch, true);
        if (cut != given && cut != scaled) cut.recycle();
        int[] px = new int[cw * ch];
        scaled.getPixels(px, 0, cw, 0, 0, cw, ch);
        if (scaled != given) scaled.recycle();
        Bitmap white = Bitmap.createBitmap(whiten(px), cw, ch, Bitmap.Config.ARGB_8888);
        int pad = Math.round(l.px(40));
        Bitmap out = Bitmap.createBitmap(cw + pad * 2, ch + pad * 2, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setMaskFilter(new BlurMaskFilter(Math.max(1f, l.px(14)), BlurMaskFilter.Blur.NORMAL));
        glow.setColor(0xFFFFFFFF);
        glow.setAlpha(Math.round(255 * 0.28f));
        Bitmap alpha = white.extractAlpha();
        cv.drawBitmap(alpha, pad, pad, glow);
        alpha.recycle();
        cv.drawBitmap(white, pad, pad, new Paint(Paint.FILTER_BITMAP_FLAG));
        white.recycle();
        return out;
    }

    /** A picture cut to what is in it (its see-through edges off); the picture itself when there is nothing to cut. */
    private static Bitmap trimmed(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        if (w <= 0 || h <= 0) return null;
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        int x1 = w, y1 = h, x2 = -1, y2 = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((px[y * w + x] >>> 24) > 0) {
                    if (x < x1) x1 = x;
                    if (x > x2) x2 = x;
                    if (y < y1) y1 = y;
                    if (y > y2) y2 = y;
                }
            }
        }
        if (x2 < 0) return null;
        if (x1 == 0 && y1 == 0 && x2 == w - 1 && y2 == h - 1) return b;
        return Bitmap.createBitmap(b, x1, y1, x2 - x1 + 1, y2 - y1 + 1);
    }

    /** The competition's logo in its own colours, fitted to the column's foot (150 high, the column less 60 across). */
    private Bitmap compLogo(Bitmap given) {
        if (given == null || given.isRecycled()) return null;
        Bitmap cut = trimmed(given);
        if (cut == null) return null;
        float k = Math.min(l.px(150) / cut.getHeight(), (l.cw - l.px(60)) / cut.getWidth());
        Bitmap out = Bitmap.createScaledBitmap(cut, Math.max(1, Math.round(cut.getWidth() * k)), Math.max(1, Math.round(cut.getHeight() * k)), true);
        if (cut != given && cut != out) cut.recycle();
        if (out == given) out = given.copy(Bitmap.Config.ARGB_8888, false);
        return out;
    }

    /** Words in Lexend at a weight and size, fitted to room across (smaller when they do not fit), as a picture. */
    private static Bitmap words(Context c, String text, int weight, float size, int colour, float room, float spacing) {
        if (text == null || text.isEmpty()) return null;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        Typeface face = Lexend.at(c, weight);
        p.setTypeface(face);
        p.setTextSize(size);
        if (spacing != 0f) p.setLetterSpacing(spacing);
        p.setColor(colour);
        float tw = p.measureText(text);
        if (tw > room && room > 0) {
            p.setTextSize(size * room / tw);
            tw = p.measureText(text);
        }
        Paint.FontMetrics fm = p.getFontMetrics();
        int w = Math.max(1, (int) Math.ceil(tw) + 2), h = Math.max(1, (int) Math.ceil(fm.descent - fm.ascent) + 2);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawText(text, 1, 1 - fm.ascent, p);
        return b;
    }

    /**
     * The ground graded for the night (nightMatrix), as wide as the screen and as high as shows under the strips (from 600
     * down), its top fading in over 330 pixels as (y/330)^1.3.
     */
    private Bitmap ground(Bitmap stadium) {
        float top = l.px(600);
        float s = l.w / (float) stadium.getWidth();
        int fullH = Math.round(stadium.getHeight() * s);
        int h = Math.max(1, Math.min(fullH, Math.round(l.h - top) + 4));
        Bitmap b = Bitmap.createBitmap(l.w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(nightMatrix())));
        Matrix mm = new Matrix();
        mm.postScale(s, s);
        cv.drawBitmap(stadium, mm, p);
        float fadeH = l.px(330);
        int steps = 6;
        int[] cols = new int[steps + 2];
        float[] at = new float[steps + 2];
        for (int j = 0; j <= steps; j++) {
            float x = j / (float) steps;
            cols[j] = Math.round(255 * (float) Math.pow(x, 1.3f)) << 24 | 0xFFFFFF;
            at[j] = Math.min(1f, fadeH * x / h);
        }
        cols[steps + 1] = 0xFFFFFFFF;
        at[steps + 1] = 1f;
        Paint fade = new Paint();
        fade.setShader(new LinearGradient(0, 0, 0, h, cols, at, Shader.TileMode.CLAMP));
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        cv.drawRect(0, 0, l.w, h, fade);
        return b;
    }

    // ---- each frame ----------------------------------------------------------------------------------------------------

    /** The poster at ms into it, over whatever the canvas has (the picture): only what is made, moved and blended. */
    public void draw(Canvas cv, long ms) {
        if (recycled) return;
        if (look != null) {
            look.draw(cv, ms);
            return;
        }
        float t = ms / 1000f;
        float out = outK(t);
        // the night sky and the ground
        float bd = backdrop(t);
        if (bd > 0f) {
            sky.setAlpha(Math.round(255 * bd));
            cv.drawRect(0, 0, l.w, l.h, sky);
            if (ground != null) {
                float a = easeOut(ph(0f, 0.5f, t)) * (1f - out) * bd;
                if (a > 0f) {
                    float z = zoom(t), top = l.px(600);
                    m.reset();
                    m.postScale(z, z, l.w / 2f, 0f);
                    m.postTranslate(0f, top);
                    pic.setAlpha(Math.round(255 * a));
                    cv.drawBitmap(ground, m, pic);
                }
            }
        }
        // the column wiping down (and up)
        float cd = columnDown(t);
        int ch = Math.round(column.getHeight() * cd);
        if (ch > 0) {
            src.set(0, 0, column.getWidth(), ch);
            dst.set(l.cx, 0, l.cx + column.getWidth(), ch);
            pic.setAlpha(255);
            cv.drawBitmap(column, src, dst, pic);
        }
        // the strips sliding in, their arrows drifting up all the while
        float slide = l.stripH + l.px(100), scroll = t * l.px(DRIFT);
        for (int i = 0; i < 4; i++) {
            float a = stripAlpha(i, t);
            if (a <= 0f) continue;
            float off = stripOffset(i, t) * slide;
            if (Math.abs(off) >= l.h + slide) continue;
            int al = Math.round(255 * a);
            cv.save();
            cv.translate(l.xs[i], off);
            cv.clipRect(0, 0, l.sw, l.stripH);
            bgPaint[i].setAlpha(al);
            cv.drawRect(0, 0, l.sw, l.stripH, bgPaint[i]);
            arrowMatrix[i].setTranslate(0f, -(scroll % l.step));
            arrowShader[i].setLocalMatrix(arrowMatrix[i]);
            arrowPaint[i].setAlpha(al);
            cv.drawRect(0, 0, l.sw, l.stripH, arrowPaint[i]);
            pic.setAlpha(al);
            cv.drawBitmap(people[i], 0, 0, pic);
            grainPaint[i].setAlpha(al);
            cv.drawRect(0, 0, l.sw, l.stripH, grainPaint[i]);
            cv.restore();
        }
        // the crests, VS, the competition's logo
        float mid = l.cx + l.cw / 2f;
        pop(cv, homeCrest, mid, l.px(270), crestPop(true, t) * (1f - out));
        pop(cv, awayCrest, mid, l.px(640), crestPop(false, t) * (1f - out));
        // VS, or HALF TIME / FULL TIME and the score, popping in where VS is
        float mk = middlePop(t) * (1f - out);
        Bitmap label = liveLabel != null ? liveLabel : HT.equals(moment) ? htLabel : FT.equals(moment) ? ftLabel : null;
        if (label == null) {
            pop(cv, vs, mid, l.px(462), mk);
        } else {
            float cy = l.px(462);
            popAt(cv, label, mid, cy, mid, l.px(score == null ? 462 : 416), mk);
            popAt(cv, score, mid, cy, mid, l.px(480), mk);
        }
        float pa = logoIn(t) * (1f - out);
        if (pa > 0f && logo != null) {
            pic.setAlpha(Math.round(255 * pa));
            cv.drawBitmap(logo, mid - logo.getWidth() / 2f, l.px(770) + (1f - pa) * l.px(20), pic);
        }
        // the ground's name and the fixture
        float ba = wordsIn(t) * (1f - out);
        if (ba > 0f) {
            float dx = (1f - ba) * l.px(60), base = l.h - l.px(90);
            pic.setAlpha(Math.round(255 * ba));
            if (left != null) cv.drawBitmap(left, l.px(90) - dx, base - left.getHeight() * 0.78f, pic);
            if (right != null) cv.drawBitmap(right, l.w - l.px(90) + dx - right.getWidth(), base - right.getHeight() * 0.78f, pic);
        }
        pic.setAlpha(255);
    }

    /** A picture popping in about its middle at scale k (nothing under 0.01). */
    private void pop(Canvas cv, Bitmap b, float cx, float cy, float k) {
        popAt(cv, b, cx, cy, cx, cy, k);
    }

    /** A picture with its middle at (bx, by) popping in about (cx, cy) at scale k, so a block of them pops as one. */
    private void popAt(Canvas cv, Bitmap b, float cx, float cy, float bx, float by, float k) {
        if (b == null || k <= 0.01f) return;
        m.reset();
        m.postTranslate(bx - cx - b.getWidth() / 2f, by - cy - b.getHeight() / 2f);
        m.postScale(k, k);
        m.postTranslate(cx, cy);
        pic.setAlpha(255);
        cv.drawBitmap(b, m, pic);
    }
}
