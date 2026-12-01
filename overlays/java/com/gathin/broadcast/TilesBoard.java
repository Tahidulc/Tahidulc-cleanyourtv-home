package com.gathin.broadcast;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Tiles scoreboard's rules, the same on the TV and the phone and tested without drawing: which kit each crest tile
 * wears (the kit named for the game, else the clash rule, with the pattern that kit has), the competition's colour behind
 * the score, and how the board pops in and out in time (CompBug draws it). Pure Java. No crest or logo is kept here: only
 * colours, and each club's pattern by its name.
 */
public final class TilesBoard {
    private TilesBoard() { }

    // ---- the kits the tiles wear --------------------------------------------------------------------------------------

    /** What a kit's body carries: nothing, vertical stripes, hoops, two halves or a sash across. */
    public enum Pattern { PLAIN, STRIPES, HOOPS, HALVES, SASH }

    /** One side's kit in this game: which ("home", "away", "third", "fourth"), its colours and its pattern. */
    public static final class Kit {
        public final String type;
        /** The body's colour, and the pattern's (the stripes', hoops', second half's or sash's; the trim's for a plain kit). */
        public final int body, second;
        public final Pattern pattern;
        /** Stripes or hoops: how many bands across the tile (odd: the same at both edges); whether the edges are the second colour. */
        public final int bands;
        public final boolean edgeSecond;

        public Kit(String type, int body, int second, Pattern pattern, int bands, boolean edgeSecond) {
            this.type = type == null ? "" : type;
            this.body = body;
            this.second = second;
            this.pattern = pattern == null ? Pattern.PLAIN : pattern;
            this.bands = bands;
            this.edgeSecond = edgeSecond;
        }
    }

    private static final class Design {
        final java.util.regex.Pattern name;
        final Pattern pattern;
        final int body, second, bands;
        final boolean edgeSecond;

        Design(String regex, Pattern p, int body, int second, int bands, boolean edgeSecond) {
            this.name = java.util.regex.Pattern.compile(regex);
            this.pattern = p;
            this.body = body;
            this.second = second;
            this.bands = bands;
            this.edgeSecond = edgeSecond;
        }
    }

    private static final int WHITE = 0xFFF4F5FA, BLACK = 0xFF151515;
    /**
     * The clubs known for a pattern on their home shirt (by name, accents and FC/AFC/CF left out), in the colours of the
     * home shirt: the Premier League's striped and hooped sides, then the big clubs abroad (the 3D shirt's designs, the
     * same patterns). Every other club's home shirt is plain in its colour.
     */
    private static final List<Design> DESIGNS = new ArrayList<>();

    private static void d(String regex, Pattern p, int body, int second, int bands, boolean edgeSecond) {
        DESIGNS.add(new Design(regex, p, body, second, bands, edgeSecond));
    }

    static {
        // England
        d(" bournemouth ", Pattern.STRIPES, 0xFFD6202A, BLACK, 7, true);
        d(" brentford ", Pattern.STRIPES, WHITE, 0xFFD8232A, 7, true);
        d(" brighton ", Pattern.STRIPES, WHITE, 0xFF0F5FD3, 7, true);
        d(" newcastle ", Pattern.STRIPES, WHITE, 0xFF1C1C20, 7, true);
        d(" sunderland ", Pattern.STRIPES, WHITE, 0xFFD6202C, 7, true);
        d(" southampton ", Pattern.STRIPES, WHITE, 0xFFD71920, 7, true);
        d(" coventry ", Pattern.STRIPES, WHITE, 0xFF5AAEE5, 7, true);
        d(" west brom", Pattern.STRIPES, WHITE, 0xFF122F67, 7, true);
        d(" sheffield united ", Pattern.STRIPES, WHITE, 0xFFEE2737, 7, true);
        d(" sheffield wednesday ", Pattern.STRIPES, WHITE, 0xFF1B4AA0, 7, true);
        d(" stoke ", Pattern.STRIPES, WHITE, 0xFFE03A3E, 7, true);
        d(" hull ", Pattern.STRIPES, 0xFFF3A21C, BLACK, 5, true);
        d(" crystal palace ", Pattern.SASH, WHITE, 0xFFC4122E, 0, false);
        d(" blackburn ", Pattern.HALVES, WHITE, 0xFF009EE0, 0, false);
        d(" queens park rangers | qpr ", Pattern.HOOPS, WHITE, 0xFF1D5BA4, 7, true);
        d(" reading ", Pattern.HOOPS, WHITE, 0xFF004494, 7, true);
        d(" leeds ", Pattern.HOOPS, WHITE, 0xFF2A56B0, 15, false);
        // Scotland and Portugal: hoops
        d(" celtic ", Pattern.HOOPS, WHITE, 0xFF018749, 7, true);
        d(" sporting cp | sporting lisbon | sporting clube ", Pattern.HOOPS, WHITE, 0xFF00805A, 7, true);
        // Spain
        d(" barcelona ", Pattern.STRIPES, 0xFFA50044, 0xFF1B3F8F, 7, false);
        d(" atletico madrid | atletico de madrid ", Pattern.STRIPES, WHITE, 0xFFCB3524, 7, true);
        d(" athletic club | athletic bilbao ", Pattern.STRIPES, WHITE, 0xFFE30613, 7, true);
        d(" real betis | betis ", Pattern.STRIPES, WHITE, 0xFF0BB363, 7, true);
        d(" rayo vallecano ", Pattern.SASH, WHITE, 0xFFE53027, 0, false);
        d(" deportivo alaves | alaves ", Pattern.STRIPES, WHITE, 0xFF1D4F9C, 7, true);
        d(" espanyol ", Pattern.STRIPES, WHITE, 0xFF1F6FC2, 7, true);
        // Italy
        d(" juventus ", Pattern.STRIPES, WHITE, BLACK, 7, true);
        d(" milan ", Pattern.STRIPES, 0xFFD6202A, BLACK, 7, true);
        d(" inter | internazionale ", Pattern.STRIPES, 0xFF1E5BD8, 0xFF111111, 7, true);
        d(" atalanta ", Pattern.STRIPES, 0xFF1A1A1A, 0xFF1F5AA6, 7, true);
        d(" udinese ", Pattern.STRIPES, WHITE, BLACK, 7, true);
        d(" bologna ", Pattern.STRIPES, 0xFFB1202E, 0xFF14305F, 7, true);
        d(" cagliari ", Pattern.STRIPES, 0xFFB01C2E, 0xFF14305F, 7, true);
        d(" lecce ", Pattern.STRIPES, 0xFFF2C300, 0xFFC8102E, 7, true);
        d(" sassuolo ", Pattern.STRIPES, 0xFF00A650, BLACK, 7, true);
        d(" cremonese ", Pattern.STRIPES, 0xFF9AA0A6, 0xFFC8102E, 7, true);
        d(" genoa ", Pattern.HALVES, 0xFFB01C2E, 0xFF14305F, 0, false);
        // Germany and France
        d(" augsburg ", Pattern.STRIPES, 0xFFBA3733, 0xFF1B8A3C, 7, true);
        d(" heidenheim ", Pattern.STRIPES, 0xFFE2001A, 0xFF1B3E8F, 7, true);
        d(" nice ", Pattern.STRIPES, 0xFFD6202A, BLACK, 7, true);
        d(" lens ", Pattern.STRIPES, 0xFFE2001A, 0xFFF7C600, 7, true);
        d(" monaco ", Pattern.HALVES, 0xFFD6202A, 0xFFFFFFFF, 0, false);
        // The Netherlands and Portugal
        d(" ajax ", Pattern.STRIPES, WHITE, 0xFFD2122E, 1, true);
        d(" psv ", Pattern.STRIPES, WHITE, 0xFFE21B23, 7, true);
        d(" porto ", Pattern.STRIPES, WHITE, 0xFF1C4EA8, 7, true);
    }

    /** Pure: a club's name as the designs are matched on: accents and punctuation gone, lower case, a space either end. */
    static String plain(String name) {
        if (name == null) return "";
        String n = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").trim();
        n = n.replaceAll("^(afc|fc|cf|ac|ssc|as|sc|us|ud|rcd) ", "").replaceAll(" (fc|afc|cf)$", "");
        return " " + n + " ";
    }

    private static Design design(String name) {
        String n = plain(name);
        if (n.trim().isEmpty()) return null;
        for (Design d : DESIGNS) if (d.name.matcher(n).find()) return d;
        return null;
    }

    /** Pure: whether a club's home shirt carries a pattern (a stripe, a hoop, halves, a sash). */
    public static boolean patterned(String clubName) {
        Design d = design(clubName);
        return d != null && d.pattern != Pattern.PLAIN;
    }

    /**
     * Pure: the kit each side wears in this game, {home, away}. The types are the game's (Worn.types: the kit ESPN names for
     * the game, else home, the away side's "away" when its colour clashed with the home side's), the colours are the kit's
     * (body, second) as the board was given them, the club's design where none is known (0 is none). A pattern is drawn
     * only when the kit is the club's home shirt and the club's home shirt has one; a pattern's second colour is the shirt's
     * own, or the club's trim where that is too near the body to be seen.
     */
    public static Kit[] choose(String[] types, int homeBody, int homeSecond, int awayBody, int awaySecond, String homeName, String awayName) {
        String ht = types == null || types.length < 2 || types[0] == null || types[0].isEmpty() ? "home" : types[0];
        String at = types == null || types.length < 2 || types[1] == null || types[1].isEmpty() ? "home" : types[1];
        return new Kit[]{one(ht, homeBody, homeSecond, homeName), one(at, awayBody, awaySecond, awayName)};
    }

    private static Kit one(String type, int body, int trim, String name) {
        Design d = "home".equals(type) ? design(name) : null;
        int b = body != 0 ? body : d != null ? d.body : 0xFF2A3350;
        if (d == null || d.pattern == Pattern.PLAIN) return new Kit(type, b, trim != 0 ? trim : b, Pattern.PLAIN, 0, false);
        int s = d.second;
        // The pattern must show on the body: otherwise the shirt's own trim, the club's base colour, or a plain contrast.
        if (Worn.distance(b, s) < Worn.CLASH) {
            if (trim != 0 && Worn.distance(b, trim) >= Worn.CLASH) s = trim;
            else if (Worn.distance(b, d.body) >= Worn.CLASH) s = d.body;
            else s = light(b) ? 0xFF111111 : WHITE;
        }
        return new Kit(type, b, s, d.pattern, d.bands, d.edgeSecond);
    }

    /** Pure: a colour is light (a white or yellow shirt: dark ink on it). */
    public static boolean light(int c) {
        return 0.299 * ((c >> 16) & 0xFF) + 0.587 * ((c >> 8) & 0xFF) + 0.114 * (c & 0xFF) > 150;
    }

    // ---- the competition's colour --------------------------------------------------------------------------------------

    /** The middle panel's colour for a game of no competition of its own, or one the board has no colour for: a neutral dark. */
    public static final int NEUTRAL = 0xFF20242F;

    /**
     * Pure: the middle panel's colour for a competition (CompBug.forGame's look): the Premier League's purple, La Liga's
     * red-coral, Serie A's navy, the Bundesliga's red, the others their own; a neutral dark for none.
     */
    public static int compColour(CompBug.Kind k) {
        if (k == null) return NEUTRAL;
        switch (k) {
            case PL: case PL_US: case R2016: return 0xFF42125F;
            case LALIGA: return 0xFFF0483E;
            case SERIEA: return 0xFF17346F;
            case BUNDESLIGA: return 0xFFD41D1D;
            case UCL: return 0xFF132A86;
            case UEL: return 0xFFE8650F;
            case UECL: return 0xFF16A34A;
            case FACUP: return 0xFFC8102E;
            case EFL: return 0xFF1D2A6B;
            case SPFL: return 0xFF0F3552;
            case LIGUE1: return 0xFF1F3A8A;
            case EREDIVISIE: return 0xFFD84B1F;
            case LIGAPORTUGAL: return 0xFF0F2A6B;
            case MLS: return 0xFF1F2A44;
            case LIGAMX: return 0xFF1E7E4A;
            case R2004: case R2008: case R2012: return 0xFF14305F;
            default: return NEUTRAL;
        }
    }

    /**
     * Pure: the competition for a game, from the look the board has been told (CompBug.forGame's) or else from its name; a
     * Lab look is never a competition's own (null: the neutral dark).
     */
    public static CompBug.Kind compOf(CompBug.Kind given, String name) {
        if (given != null && !given.lab()) return given;
        CompBug.Kind k = CompBug.forGame(null, name);
        return k != null && !k.lab() ? k : null;
    }

    /** Pure: the competition's logo in its own colours sits behind the score on a light panel, else the one for a dark ground. */
    public static boolean logoOnLight(int panel) {
        return light(panel);
    }

    /** Pure: the watermark's strength behind the score (0 to 1 of the logo's opacity): faint, fainter on a light panel. */
    public static float watermark(int panel) {
        return light(panel) ? 0.10f : 0.17f;
    }

    // ---- text that reads on any ground ---------------------------------------------------------------------------------

    /**
     * Pure: the ink (and a shade behind it where the panel is a mid-tone) for the score on a panel in a colour: it stands on
     * the panel with the gloss and the faint logo laid over it, a little lighter than the panel.
     */
    public static TextInk.Pick scoreInk(int panel) {
        return TextInk.pick(BoardColours.mix(0xFF000000 | panel, 0xFFFFFFFF, 0.20f), panel);
    }

    /** Pure: the same for the clock under it, where the panel is a little darker, with the logo still faintly behind. */
    public static TextInk.Pick clockInk(int panel) {
        return TextInk.pick(BoardColours.mix(0xFF000000 | panel, 0xFFFFFFFF, 0.17f), BoardColours.mix(0xFF000000 | panel, 0xFF000000, 0.13f));
    }

    /** Pure: the ink for a club's code on its tile (when its crest is not there): it reads on the body and on the pattern. */
    public static TextInk.Pick codeInk(Kit k) {
        return k.pattern == Pattern.PLAIN ? TextInk.pick(k.body) : TextInk.pick(k.body, k.second);
    }

    /**
     * Pure: the soft disc behind a crest over a busy kit (stripes, hoops, halves, a sash), ARGB with its own alpha, 0 for a
     * plain kit: light over dark kits, dark over light ones, so the crest's edge never sinks into the pattern.
     */
    public static int crestDisc(Kit k) {
        if (k.pattern == Pattern.PLAIN) return 0;
        double mean = (BoardColours.luminance(0xFF000000 | k.body) + BoardColours.luminance(0xFF000000 | k.second)) / 2;
        return mean > 0.3 ? 0x80141A28 : 0x8CFFFFFF;
    }

    // ---- what pops out of the board --------------------------------------------------------------------------------------

    /**
     * Pure: the ground, ink, quieter ink and chip block of what pops out of a Tiles board (other games' goals and alerts, the
     * stats, the strap under it): the colour of the competition being WATCHED (the same as the middle panel's), whichever
     * competition the alert itself is about. The ink is TextInk's for that ground; on a mid-tone the shade it asks for is
     * laid over the whole pop-out (the pop-out is ours: its ground is the panel colour, shaded). {ground, ink, dim, block},
     * all opaque.
     */
    public static int[] strip(CompBug.Kind watched, String watchedName) {
        int panel = watchedColour(watched, watchedName);
        TextInk.Pick p = TextInk.pick(panel);
        int ground = TextInk.under(panel, p.scrim), ink = p.ink;
        int dim = BoardColours.legible(BoardColours.mix(ink, ground, 0.28f), ground, TextInk.MIN);
        int block = ink == TextInk.WHITE ? BoardColours.mix(ground, 0xFF000000, 0.4f) : BoardColours.mix(ground, 0xFFFFFFFF, 0.55f);
        return new int[]{ground, ink, dim, block};
    }

    /** Pure: the panel colour of the competition being watched (what a pop-out's ground is, bar a mid-tone's shade). */
    public static int watchedColour(CompBug.Kind watched, String watchedName) {
        return 0xFF000000 | compColour(compOf(watched, watchedName));
    }

    // ---- coming and going ---------------------------------------------------------------------------------------------

    /** How long it takes to come in and to go out, on the full tier and on Lite (a plain fade and scale). */
    public static final long IN_MS = 900, OUT_MS = 600, LITE_IN_MS = 360, LITE_OUT_MS = 320;

    /** Pure: how long a coming in (or going out) takes, from nothing to all there (or back). */
    public static long duration(boolean in, boolean lite) {
        return lite ? in ? LITE_IN_MS : LITE_OUT_MS : in ? IN_MS : OUT_MS;
    }

    /**
     * The phases of coming in, as shares of the way in (0 to 1): the two tiles pop together at the middle (scaling in with a
     * small spring), slide apart as the gap opens and the middle panel grows into it, then the score and the clock fade and
     * rise into it, the clock a beat behind. Going out is the same backwards, in the same order: the clock and the score fade
     * as the tiles slide together over the panel and squeeze it away (the gap shrinks to nothing), and only then, the two
     * tiles side by side, the whole board goes off (shrinks away; on Lite, fades and scales).
     */
    public static final float POP_END = 0.30f, SLIDE_FROM = 0.27f, SLIDE_TO = 0.62f, SCORE_FROM = 0.60f, SCORE_TO = 0.82f,
            CLOCK_FROM = 0.70f, CLOCK_TO = 0.92f;

    /** What is drawn at a point of the coming in or going out. */
    public static final class Phase {
        /** The tiles' scale (a spring over 1 as they come in; shrinking away as they go), 0 to about 1.1. */
        public float tiles;
        /** How far apart the tiles have slid, 0 (side by side at the middle) to 1 (in their places); the panel grows with it. */
        public float slide;
        /** The score's and the clock's own opacity (0 to 1), and how far each still has to rise (1 to 0, in rises). */
        public float score, clock, scoreRise, clockRise;
        /** Lite: the whole board's opacity and scale, in place of the rest (tiles, slide, score and clock are then all there). */
        public float alpha = 1f, scale = 1f;
    }

    /** Lite going out: where the tiles have closed and the board begins to fade (a share of the way). */
    public static final float LITE_SPLIT = 0.4f;

    /**
     * Pure: when the going out's swish starts, in ms into it: as the tiles have met and the board begins to go off, a little
     * ahead so its swell is under that (the gap closes first, in silence but for the tiles' own sound).
     */
    public static long outSwishAt(boolean lite) {
        float met = lite ? 1f - LITE_SPLIT : 1f - SLIDE_FROM;
        return Math.max(0L, Math.round(met * duration(false, lite)) - 100L);
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    private static float span(float f, float from, float to) {
        return clamp((f - from) / (to - from));
    }

    /** Fast out, settling in: a cubic. */
    static float easeOut(float t) {
        float u = 1f - clamp(t);
        return 1f - u * u * u;
    }

    /** A small spring: overshoots a little (about 8 %) and settles at 1. */
    static float spring(float t) {
        t = clamp(t);
        float c1 = 1.2f, c3 = c1 + 1f, u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }

    /**
     * Pure: what is drawn at f of the way in (0 gone, 1 all there); closing is going out (f falling): the moves of coming in
     * backwards, in order: score and clock fade while the tiles slide together (SLIDE_TO down to SLIDE_FROM), and only from
     * the moment the gap has closed do the tiles, side by side, shrink away (no spring). Lite coming in: the whole board fades
     * and scales; Lite going out keeps the order (the tiles close first, then the board fades and scales away), in less time.
     */
    public static Phase phase(float f, boolean closing, boolean lite) {
        f = clamp(f);
        Phase p = new Phase();
        if (lite && closing) {
            p.tiles = 1f;
            p.slide = easeOut(span(f, LITE_SPLIT, 1f));
            float a = span(f, 0.7f, 1f);
            p.score = p.clock = a * a * (3f - 2f * a);
            float e = easeOut(span(f, 0f, LITE_SPLIT));
            p.alpha = e;
            p.scale = 0.9f + 0.1f * e;
            return p;
        }
        if (lite) {
            float e = easeOut(f);
            p.tiles = p.slide = p.score = p.clock = 1f;
            p.alpha = e;
            p.scale = 0.9f + 0.1f * e;
            return p;
        }
        float t = span(f, 0f, closing ? SLIDE_FROM : POP_END);
        p.tiles = closing ? t * t * (3f - 2f * t) : spring(t);
        p.slide = easeOut(span(f, SLIDE_FROM, SLIDE_TO));
        float a = span(f, SCORE_FROM, SCORE_TO), c = span(f, CLOCK_FROM, CLOCK_TO);
        if (closing) {
            // fading as the tiles close over them: the clock (the last in) first, the score a little after
            c = span(f, 0.44f, 0.64f);
            a = span(f, 0.36f, 0.58f);
        }
        p.score = a * a * (3f - 2f * a);
        p.clock = c * c * (3f - 2f * c);
        p.scoreRise = 1f - easeOut(a);
        p.clockRise = 1f - easeOut(c);
        return p;
    }
}
