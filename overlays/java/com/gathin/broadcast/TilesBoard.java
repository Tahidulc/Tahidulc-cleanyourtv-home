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
        // Try scoreboards' invented clubs (TrySamples), one of each pattern: no real club has these names
        d(" northgate rovers ", Pattern.STRIPES, WHITE, 0xFFC8102E, 7, true);
        d(" eastmere athletic ", Pattern.HOOPS, WHITE, 0xFF0B7A3E, 7, true);
        d(" kingsford united ", Pattern.HALVES, 0xFF1D4F9C, WHITE, 0, false);
        d(" fernhill ", Pattern.SASH, WHITE, 0xFF6A2C91, 0, false);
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

    /**
     * Pure: the kit every board draws for a side: the one chosen for the game (choose), else, for a board told no kits, a
     * plain one in the club's colour (0: the tiles' own navy). The one rule for Tiles and every other look.
     */
    public static Kit orPlain(Kit chosen, int clubColour, boolean homeSide) {
        if (chosen != null) return chosen;
        int c = clubColour == 0 ? 0xFF2A3350 : 0xFF000000 | clubColour;
        return new Kit(homeSide ? "home" : "away", c, c, Pattern.PLAIN, 0, false);
    }

    /**
     * Pure: a kit's pattern laid over a block from l to rr across and t to b down (a tile, a wing, a strip), as the tiles
     * draw it: its pieces in the kit's second colour, each a four-cornered shape {x0, y0, x1, y1, x2, y2, x3, y3}
     * (clockwise from top-left). Stripes and hoops are the kit's bands across the block (stripes across its width, hoops
     * down its height), never thinner than the tile's own band for the block's other side would be, unless three of them
     * would not show then; halves its right half; the sash the tile's, stretched to the block. On a square block it is
     * the tile's pattern exactly. None for a plain kit, or one whose second colour is its body's.
     */
    public static float[][] pieces(Kit k, float l, float t, float rr, float b) {
        float w = rr - l, h = b - t;
        if (k == null || k.pattern == Pattern.PLAIN || k.second == k.body || w <= 0f || h <= 0f) return new float[0][];
        List<float[]> out = new ArrayList<>();
        int n = Math.max(1, k.bands);
        switch (k.pattern) {
            case STRIPES: case HOOPS: {
                boolean across = k.pattern == Pattern.STRIPES;
                float ext = across ? w : h, other = across ? h : w;
                float p = Math.max(ext / n, Math.min(other / n, ext / 3f));
                int count = (int) Math.ceil(ext / p - 1e-3f);
                for (int i = 0; i < count; i++) {
                    if ((i % 2 == 0) != k.edgeSecond) continue;
                    float a = i * p, z = Math.min(ext, (i + 1) * p);
                    out.add(across ? quad(l + a, t, l + z, b) : quad(l, t + a, rr, t + z));
                }
                break;
            }
            case HALVES:
                out.add(quad(l + w / 2f, t, rr, b));
                break;
            case SASH:
                out.add(new float[]{l + w * 0.58f, t, l + w * 1.05f, t, l + w * 0.42f, b, l - w * 0.05f, b});
                break;
            default:
                break;
        }
        return out.toArray(new float[0][]);
    }

    private static float[] quad(float l, float t, float rr, float b) {
        return new float[]{l, t, rr, t, rr, b, l, b};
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

    /**
     * The logo mark behind the score: about this share of the panel's height, at a third of its strength (a quarter on a
     * light panel); an icon is as wide as high or not much wider (under ICON_ASPECT: wider is a wordmark, which is never shown).
     */
    public static final float MARK_HEIGHT = 0.88f, ICON_ASPECT = 1.7f;

    /** Pure: the logo mark's strength behind the score (0 to 1 of its opacity): about 33 %, 25 % on a light panel. */
    public static float watermark(int panel) {
        return light(panel) ? 0.25f : 0.33f;
    }

    // ---- text that reads on any ground ---------------------------------------------------------------------------------

    /**
     * Pure: the ink (and a shade behind it where the panel is a mid-tone) for the score on a panel in a colour: it stands on
     * the panel with the gloss and the faint logo laid over it, a little lighter than the panel.
     */
    public static TextInk.Pick scoreInk(int panel) {
        return TextInk.pick(BoardColours.mix(0xFF000000 | panel, 0xFFFFFFFF, 0.36f), BoardColours.mix(0xFF000000 | panel, 0xFF000000, 0.27f), panel);
    }

    /** Pure: the same for the clock under it, where the panel is a little darker, with the logo still faintly behind. */
    public static TextInk.Pick clockInk(int panel) {
        return TextInk.pick(BoardColours.mix(0xFF000000 | panel, 0xFFFFFFFF, 0.33f), BoardColours.mix(0xFF000000 | panel, 0xFF000000, 0.27f), panel);
    }

    /** Pure: the ink for a club's code on its tile (when its crest is not there): it reads on the body and on the pattern. */
    public static TextInk.Pick codeInk(Kit k) {
        return k.pattern == Pattern.PLAIN ? TextInk.pick(k.body) : TextInk.pick(k.body, k.second);
    }

    /** The glow's colours: light round a crest on a dark kit, dark round one on a light kit. */
    public static final int GLOW_LIGHT = 0xFFFFFFFF, GLOW_DARK = 0xFF141A28;

    /**
     * Pure: the soft glow a crest of this average colour (0: not known) needs round its own shape on a kit, when it would not
     * stand out from it (under 2 to 1 against the kit's body, or its pattern's second colour): GLOW_LIGHT on a dark kit,
     * GLOW_DARK on a light one; 0 when it reads as it is. Never a disc.
     */
    public static int crestGlow(Kit k, int crestTone) {
        if (crestTone == 0) return 0;
        int c = 0xFF000000 | crestTone;
        double worst = BoardColours.contrast(c, 0xFF000000 | k.body);
        if (k.pattern != Pattern.PLAIN) worst = Math.min(worst, BoardColours.contrast(c, 0xFF000000 | k.second));
        if (worst >= 2.0) return 0;
        double mean = k.pattern == Pattern.PLAIN ? BoardColours.luminance(0xFF000000 | k.body)
                : (BoardColours.luminance(0xFF000000 | k.body) + BoardColours.luminance(0xFF000000 | k.second)) / 2;
        return mean > 0.3 ? GLOW_DARK : GLOW_LIGHT;
    }

    // ---- the board's measures, and the pop-out joined to it ----------------------------------------------------------

    /**
     * The Tiles board's measures, in rows (u: one tile's height): the room either side for its shadow, the middle panel's top
     * and foot, the corner radius of the tiles, the height of the whole board in rows.
     */
    public static final float PAD = 0.06f, PANEL_TOP = 0.07f, PANEL_FOOT = 0.97f, RADIUS = 0.22f, TALL = 1.40f, TAB_H = 0.40f;

    /**
     * The Card look's width for a board h high at its default (its crests, 1.29 h each, and its middle, 1.35 h): Tiles' board is as
     * wide, its panel taking what its square tiles leave. Tiles' tiles stand as high as Card's board too (its box adds the tab's room).
     */
    public static final float CARD_WIDTH = 3.93f;

    /** The added-time tab's slide in and out (ms). */
    public static final long TAB_MS = 380;

    /** Pure: how wide the tab is: the board's whole width, from the left tile's outer edge to the right tile's (boardW apart). */
    public static float tabWidth(float boardW) {
        return boardW;
    }

    /** Pure: the tab's slide, 0 (tucked under the panel) to 1 (out), t ms after it was asked for, easing out (in: coming down; else going up). */
    public static float tabSlide(long t, boolean in) {
        float p = Math.max(0f, Math.min(1f, t / (float) TAB_MS)), e = 1f - (1f - p) * (1f - p) * (1f - p);
        return in ? e : 1f - e;
    }

    /** What the tab is doing: the text it shows, whether it is out, and since when (kept by the board that draws it). */
    public static final class TabState {
        public String text = "";
        public boolean on;
        public long at = -TAB_MS * 2;
        private boolean known;

        /** Tell it the minutes added now (empty: none), at time now (ms); true while it is still moving. */
        public boolean set(String added, long now) {
            if (added != null && !added.isEmpty()) {
                if (!on) at = known ? now : -TAB_MS * 2;
                on = true;
                text = added;
            } else if (on) {
                on = false;
                at = now;
            }
            known = true;
            return now - at < TAB_MS;
        }

        public float slide(long now) {
            return tabSlide(now - at, on);
        }
    }


    /** Where a pop-out sits against a Tiles board a row u high (px, from the board's drawing area). */
    public static final class Join {
        /** The pop-out's top (the panel's), its height (the panel's) and its outer corners' radius (the tiles'). */
        public final float top, height, radius;
        /** How far the tile's edge is in from the board's drawing edge (the shadow's room): the pop-out's visible edge is there. */
        public final float tileInset;
        /** How far the pop-out's near end runs on under the tile (hidden by it), so the tile's rounded corners show no gap. */
        public final float plug;

        Join(float u) {
            top = PANEL_TOP * u;
            height = (PANEL_FOOT - PANEL_TOP) * u;
            radius = RADIUS * u;
            tileInset = PAD * u;
            plug = 0.2f * u;
        }

        /** The pop-out's corner radius as a share of its own height (StripLook.round). */
        public float round() {
            return radius / height;
        }
    }

    /**
     * Pure: how far a player's cut-out stands up above a Tiles pop-out's top edge (px), for a strip stripH high with room px
     * of picture above it: over half the strip's height, never more than the room (0: none).
     */
    public static int standUp(float stripH, float room) {
        return Math.max(0, Math.round(Math.min(stripH * 0.55f, room)));
    }

    /** Pure: how a pop-out joins a Tiles board a row u high. */
    public static Join join(float u) {
        return new Join(u);
    }

    /** Pure: the tile's right edge for a board whose drawing area ends at boardRight (the pop-out's visible left edge: flush, no gap). */
    public static float stripLeft(float boardRight, float u) {
        return boardRight - PAD * u;
    }

    /** Pure: the tab for the minutes added: the competition's colour, deeper, so it reads as hanging from the panel. */
    public static int addedTabColour(int panel) {
        return BoardColours.mix(0xFF000000 | panel, 0xFF000000, 0.22f);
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
     * The phases, as shares of the way in (0 to 1). Coming in: the two tiles appear together side by side at the middle with
     * a quick pop (0 to POP_END, scaling in), then expand apart to their places as the gap opens and the middle panel is
     * revealed (SLIDE_FROM to SLIDE_TO); only when the gap is full do the score (SCORE_FROM, which is SLIDE_TO) and then the
     * clock fade in. Going out, the same backwards in the same order: the clock and the score fade out, the tiles slide
     * together and close over the panel, and once they meet the whole board fades to nothing (no scaling or shrinking).
     * The same order on Lite, in less time (no overshoot in its pop).
     */
    public static final float POP_END = 0.30f, SLIDE_FROM = 0.27f, SLIDE_TO = 0.62f, SCORE_FROM = 0.62f, SCORE_TO = 0.84f,
            CLOCK_FROM = 0.72f, CLOCK_TO = 0.96f;

    /** What is drawn at a point of the coming in or going out. */
    public static final class Phase {
        /** The tiles' scale as they pop in (a small spring over 1, none on Lite); 1 from then on, and always 1 going out. */
        public float tiles;
        /** How far apart the tiles have slid, 0 (side by side at the middle) to 1 (in their places); the panel grows with it. */
        public float slide;
        /** The score's and the clock's own opacity (0 to 1): faded in, never moved. */
        public float score, clock;
        /** The whole board's opacity (1 until the tiles have met going out, then to 0) and its scale (always 1). */
        public float alpha = 1f, scale = 1f;
    }

    /**
     * Pure: when the going out's swish starts, in ms into it: just before the tiles meet and the board begins to fade, so its
     * swell is under that.
     */
    public static long outSwishAt(boolean lite) {
        return Math.max(0L, Math.round((1f - SLIDE_FROM) * duration(false, lite)) - 100L);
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
     * Pure: what is drawn at f of the way in (0 gone, 1 all there); closing is going out (f falling), the same moves backwards:
     * score and clock fade out (SCORE_TO down to SCORE_FROM), the tiles slide together (SLIDE_TO down to SLIDE_FROM), then,
     * the gap shut, the whole board fades (SLIDE_FROM down to 0); its scale stays 1. Lite: the same, without the pop's spring.
     */
    public static Phase phase(float f, boolean closing, boolean lite) {
        f = clamp(f);
        Phase p = new Phase();
        float t = span(f, 0f, POP_END);
        p.tiles = closing ? 1f : lite ? easeOut(t) : spring(t);
        p.slide = easeOut(span(f, SLIDE_FROM, SLIDE_TO));
        float a = span(f, SCORE_FROM, SCORE_TO), c = span(f, CLOCK_FROM, CLOCK_TO);
        p.score = a * a * (3f - 2f * a);
        p.clock = c * c * (3f - 2f * c);
        if (closing) {
            float g = span(f, 0f, SLIDE_FROM);
            p.alpha = g * g * (3f - 2f * g);
        }
        return p;
    }
}
