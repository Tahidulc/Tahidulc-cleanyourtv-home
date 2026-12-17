package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The scoreboard drawn as each competition's broadcasts lay theirs out, measured against the family's pictures of them:
 * the same blocks in the same places and colours, with free typefaces close to the broadcasters' own lettering, the
 * competition's logo from the scores' feed (its emblem cut from its wordmark where the picture shows only the emblem)
 * and the clubs' colours and crests. No broadcaster's or sponsor's mark is drawn. The same on the TV's board (BoardBug)
 * and the phone's (OverlayBug), which draw everything else over it (the goal's band, VAR's scan, half time's turn, full
 * time's stamp, the minutes added in their tab). One look a competition; By competition picks the look of the game's own
 * competition, and with it its logo; any look picked by hand shows the logo of the competition that is on.
 *
 * Every look is laid out from its height: inline ones are one row; the stacked ones (LaLiga, Liga Portugal, Bundesliga,
 * Ligue 1) two; some have a tab or an emblem standing above or below the row (the competition's name, the clock, the
 * trophy, the lion). tall() is how much taller than its row a look is drawn; bar() is where the row is.
 */
public final class CompBug {
    /** The looks, in the order the pickers show them. */
    public enum Kind {
        PL("Premier League (world feed)", 2.25f), PL_US("Premier League (US)", 1.55f), FACUP("FA Cup", 3.1f), EFL("EFL", 1f),
        UCL("Champions League", 1f), UEL("Europa League", 1f), UECL("Conference League", 1f), SPFL("Scottish Premiership", 1f),
        LALIGA("LaLiga", 2f), SERIEA("Serie A", 1.63f), BUNDESLIGA("Bundesliga", 2f), LIGUE1("Ligue 1", 2f),
        EREDIVISIE("Eredivisie", 1f), LIGAPORTUGAL("Liga Portugal", 2f), MLS("MLS", 1f), LIGAMX("Liga MX", 1.95f),
        /** The Premier League's own boards of years gone by, with the logo of whatever competition is on. */
        R2004("Retro 2004", 1.9f), R2008("Retro 2008", 1.95f), R2012("Retro 2012", 1.95f), R2016("Retro 2016", 3.25f),
        /**
         * The Scoreboard Lab's own looks, for any game (By competition never picks one): Floodlight (crisp white, the clock
         * tucked under), Split kit (each half in its club's colour), Ticker (one slim line), Duo pills (each side a pill of
         * its own, the clock between) and Stadium LED (amber dot matrix, as a ground's big screen).
         */
        FLOODLIGHT("Floodlight", 1.6f), SPLITKIT("Split kit", 1f), TICKER("Ticker", 1f), DUO("Duo pills", 1f), LED("Stadium LED", 1f),
        /**
         * Tiles: the home crest on a rounded tile in the kit its club wears in this game (its stripes, hoops, halves or sash),
         * the score over the clock on a panel in the competition's colour with its logo faint behind, the away crest on its
         * kit's tile; it pops in as two tiles that slide apart to open the panel (TilesBoard).
         */
        TILES("Tiles", 1.60f * TilesBoard.TALL),   // its tiles stand as high as the Card look (1.6 rows); the box adds the tab's room under them
        /**
         * The kit boards (KitBoards): Tiles' data (the kits as worn, the competition's colour and icon) in three other shapes:
         * Tiles V2 (one slanted bar, the clock in a pill under it), Stacked card (a corner card, a row a club) and Broadcast
         * Bar (one flat row of seven segments); and Team Capsule (one round-ended capsule: the kits' wings and the score on
         * the competition's colour between them, the clock in a pill under it). Sky Stack and Sky Ribbon: the Stacked card and
         * the Broadcast Bar in a light palette of their own (a fixed royal blue, white panels, obsidian figures).
         */
        TILES_V2("Tiles V2", KitBoards.V2_TALL), STACK_CARD("Stacked card", KitBoards.STACK_TALL),
        BROADCAST_BAR("Broadcast Bar", KitBoards.BAR_TALL), TEAM_CAPSULE("Team Capsule", KitBoards.CAPSULE_TALL),
        SKY_STACK("Sky Stack", KitBoards.STACK_TALL), SKY_RIBBON("Sky Ribbon", KitBoards.BAR_TALL),
        /**
         * Holographic Cyber Glass (CyberGlass): the competition's header, a row a club in glass tinted by its kit (a large
         * crest, its code, a glowing rule, the score), the clock in a tab under it at the bottom left; on an opaque ground,
         * the glass's layers drawn once for its size and colours. Laid out from its own width and height (StackedBoard).
         */
        CYBER_GLASS("Holographic Cyber Glass", StackedBoard.TALL),
        /**
         * Swiss Minimalist (SwissBoard): the stacked layout in flat matte fills, one-pixel hairlines and a tight grotesque,
         * words white or near-black by the contrast rule; no gradient, glow, shadow or bevel.
         */
        SWISS("Swiss Minimalist", StackedBoard.TALL),
        /**
         * Sky Sports Studio (SkyStudioBoard): the stacked layout on satin white rows, a block in each kit behind its crest, the
         * codes in their kit's colour (darkened to read), the score in deep navy, the clock's tab navy.
         */
        SKY_STUDIO("Sky Sports Studio", StackedBoard.TALL),
        /**
         * TNT Sports Primetime (TntBoard): the stacked layout in matte obsidian, each kit's colour behind its crest falling
         * into graphite, razor-sharp white words, the clock's tab obsidian.
         */
        TNT_PRIME("TNT Sports Primetime", StackedBoard.TALL),
        /**
         * Apple tvOS Liquid Glass (LiquidGlassBoard): the stacked layout in faked frosted glass on an opaque ground, its rows
         * rounded panels apart in their kits' colours, rims and lines of light, the clock in a dark frosted tab.
         */
        LIQUID_GLASS("Apple tvOS Liquid Glass", StackedBoard.TALL),
        /**
         * Official Broadcast Satin (SatinBoard): the stacked layout in the kits' own colours with a faint satin sheen, a
         * metallic silver-white frame, a white rule before the score, the clock's tab matte black.
         */
        BROADCAST_SATIN("Official Broadcast Satin", StackedBoard.TALL);

        public final String label;
        /** How much taller than one row it is drawn. */
        public final float tall;

        Kind(String label, float tall) {
            this.label = label;
            this.tall = tall;
        }

        /** Whether a goal's new score rolls up into place, as a ground's own board turns its figures (Floodlight, Stadium LED). */
        public boolean rolls() {
            return this == FLOODLIGHT || this == LED;
        }

        /** Tiles and the kit boards: each side in the kit it wears, the competition's colour, pop-outs in that colour. */
        public boolean kitted() {
            return this == TILES || KitBoards.is(this);
        }

        /** One of the Scoreboard Lab's looks, not a competition's own. */
        public boolean lab() {
            return ordinal() >= FLOODLIGHT.ordinal();
        }
    }

    /** What a board shows, as both boards give it. */
    public static final class Data {
        public String home = "", away = "", score = "", clock = "", comp = "";
        /** The clubs' names (the retro boards name them: "MAN UTD", "NEWCASTLE"); empty: their codes. */
        public String homeName = "", awayName = "";
        /**
         * The clubs' full names ("Manchester United") and the short ones the scores give ("Man Utd"), "" when not known: the
         * boards with room for more than a code spell out the longest that fits (TeamNames).
         */
        public String homeFull = "", awayFull = "", homeShort = "", awayShort = "";
        /** Each club's colour (ARGB; their own, as on a dark ground). */
        public int homeColour = 0xFFFFFFFF, awayColour = 0xFFFFFFFF;
        public Bitmap homeCrest, awayCrest;
        /** The competition's logo for a dark ground, and in its own colours for a light one (null: as for dark). */
        public Bitmap logo, logoLight;
        /** In a half's added time: the clock red and staying red. */
        public boolean stoppage;
        /**
         * In extra time, which half ("ET 1ST HALF", "ET 2ND HALF": TwoLegs.etWords; "" otherwise): the clock amber with dark
         * ink on the boards that have a clock's ground, its words beside the clock where there is room.
         */
        public String et = "";
        /** The new score's glow after a goal (1 down to 0) and the side that scored (1 home, 2 away). */
        public float glow;
        public int glowSide;
        /**
         * A goal's new score coming in (MOVE_FLIP: turning down into place from above; MOVE_ROLL: rolling up from below as
         * the old one rolls away; 0: none), how far it is (0 to 1, 1 done) and the scores before it ({home, away}): only
         * the side whose figure changed moves.
         */
        public int move;
        public float moveAt = 1f;
        public String[] before;
        /** Half time's face: each score turned over in its own small block (white with dark figures on a dark board). */
        public boolean htFace;
        /**
         * The look's own score figures (and its mark) that stand out of its row left out: a goal animation covers the row
         * (GoalReveal.middleCovered), and nothing of the score may show round it until it uncovers the new one.
         */
        public boolean figuresAway;
        /**
         * Tiles: the kit each side wears in the game (TilesBoard.choose; null: a plain tile in the club's colour above), the
         * look the game's competition has (its colour and logo behind the score), and how far it has come in (1 all there),
         * whether it is going out, and whether it is the Lite tier (a plain fade and scale).
         */
        public TilesBoard.Kit homeKit, awayKit;
        public Kind compKind;
        /** The competition's ESPN slug ("eng.1"; "" when not known: its name then): which icon its logo is cut to (CompIcons). */
        public String compSlug = "";
        public float pop = 1f;
        public boolean popClosing, popLite;
        /** The minutes added ("+4"), in Tiles a small tab under its panel; empty for none. */
        public String added = "";
        /** How far the added-time tab is out from under Tiles' panel (0 tucked away, 1 out). */
        public float addedSlide = 1f;
        /**
         * Before kick-off (PreKick): the board dressed for it (the clock the countdown, "KICK-OFF" or "SOON"), the small
         * words beside Homefield's mark ("KICK-OFF IN", "KICK-OFF"; "" the mark alone) and how bright the clock is as
         * KICK-OFF pulses (1 steady). The kit boards draw them in their own places; the rest draw the clock as ever.
         */
        public boolean preOn;
        public String pre = "";
        public float prePulse = 1f;
        /**
         * Each side's players sent off so far as the picture has shown them (RedCards: a card beside its name or crest, one
         * a red card), and how far each side's newest card has come in (0 to 1, 1 there).
         */
        public int homeReds, awayReds;
        public float homeRedIn = 1f, awayRedIn = 1f;
    }

    /** How a goal's new score comes in (Data.move). */
    public static final int MOVE_FLIP = 1, MOVE_ROLL = 2;

    /**
     * Pure: the look of a game's competition (ESPN's slug: "eng.1", "uefa.champions"...; else its name), or null for one
     * with no look of its own (international games, cups abroad: the board's own look then).
     */
    public static Kind forGame(String slug, String name) {
        String s = slug == null ? "" : slug.toLowerCase(Locale.ROOT).trim();
        switch (s) {
            case "eng.1": return Kind.PL;
            case "eng.fa": return Kind.FACUP;
            case "eng.2": case "eng.3": case "eng.4": case "eng.league_cup": case "eng.trophy": return Kind.EFL;
            case "uefa.champions": return Kind.UCL;
            case "uefa.europa": return Kind.UEL;
            case "uefa.europa.conf": return Kind.UECL;
            case "sco.1": case "sco.2": case "sco.cis": case "sco.tennents": return Kind.SPFL;
            case "esp.1": return Kind.LALIGA;
            case "ita.1": return Kind.SERIEA;
            case "ger.1": return Kind.BUNDESLIGA;
            case "fra.1": return Kind.LIGUE1;
            case "ned.1": return Kind.EREDIVISIE;
            case "por.1": return Kind.LIGAPORTUGAL;
            case "usa.1": return Kind.MLS;
            case "mex.1": return Kind.LIGAMX;
            default: break;
        }
        String n = name == null ? "" : " " + NOT_WORD.matcher(name.toLowerCase(Locale.ROOT)).replaceAll(" ") + " ";
        if (n.contains(" champions league ") && !n.contains(" afc ") && !n.contains(" caf ") && !n.contains(" concacaf ")) return Kind.UCL;
        if (n.contains(" conference league ")) return Kind.UECL;
        if (n.contains(" europa league ")) return Kind.UEL;
        if (n.contains(" premier league ") && !n.contains(" scottish ") && n.contains(" english ")) return Kind.PL;
        if (n.equals(" premier league ")) return Kind.PL;
        if (n.contains(" fa cup ")) return Kind.FACUP;
        if (n.contains(" championship ") && !n.contains(" scottish ") || n.contains(" league one ") || n.contains(" league two ")
                || n.contains(" carabao ") || n.contains(" efl ")) return Kind.EFL;
        if (n.contains(" scottish ") || n.contains(" spfl ")) return Kind.SPFL;
        if (n.contains(" laliga ") || n.contains(" la liga ")) return Kind.LALIGA;
        if (n.contains(" serie a ")) return Kind.SERIEA;
        if (n.contains(" bundesliga ") && !n.contains(" 2 ")) return Kind.BUNDESLIGA;
        if (n.contains(" ligue 1 ")) return Kind.LIGUE1;
        if (n.contains(" eredivisie ")) return Kind.EREDIVISIE;
        if (n.contains(" liga portugal ") || n.contains(" primeira liga ")) return Kind.LIGAPORTUGAL;
        if (n.contains(" mls ") || n.contains(" major league soccer ")) return Kind.MLS;
        if (n.contains(" liga mx ")) return Kind.LIGAMX;
        return null;
    }

    /** Pure: the two scores in a board's score ("2–1", "0 - 0"); null when it has not two (before kick-off: its time). */
    public static String[] scores(String score) {
        // A time (before kick-off: "19:45") is no score.
        if (score == null || score.indexOf(':') >= 0) return null;
        Matcher m = DIGITS.matcher(score);
        String a = m.find() ? m.group() : null, b = a != null && m.find() ? m.group() : null;
        return a == null || b == null ? null : new String[]{a, b};
    }

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    /**
     * Pure: what folds out of the board in each look (its alerts, the stats): {ground, ink, quieter ink, a chip's block}.
     */
    public static int[] strip(Kind k) {
        switch (k) {
            case UCL: return new int[]{0xFF0B1A5E, INK, 0xFFB7C2EE, 0xFF2E5BFF};
            case UEL: return new int[]{0xFF141517, INK, 0xFFB9BCC2, 0xFFFF6A13};
            case UECL: return new int[]{0xFF141517, INK, 0xFFB9BCC2, 0xFF00BE4C};
            case SERIEA: return new int[]{0xFF0C1F4F, INK, 0xFFB5C3E6, 0xFF1F8FFF};
            case SPFL: return new int[]{0xFF0B1B26, INK, 0xFFB0C0C8, 0xFF2E9E5B};
            case EFL: return new int[]{0xFF12163A, INK, 0xFFB4B9D6, 0xFFD8262E};
            case MLS: return new int[]{0xFF22262D, INK, 0xFFB8BEC8, 0xFF3D8BFF};
            case PL_US: return new int[]{0xFF1B1C21, INK, 0xFFB9BCC4, 0xFF4B2A7B};
            case PL: return new int[]{0xFF38003C, INK, 0xFFD9B8E0, 0xFF00C46A};
            case FACUP: return new int[]{0xFF0F1630, INK, 0xFFB3B9D2, 0xFFC8102E};
            case EREDIVISIE: return new int[]{0xFF1C1F25, INK, 0xFFB9BDC5, 0xFFE5512D};
            case LALIGA: return new int[]{0xFF111111, INK, 0xFFBDBDBD, 0xFFFF4B44};
            case LIGAPORTUGAL: return new int[]{0xFF0A1E4D, INK, 0xFFB3C0E0, 0xFFE30613};
            case LIGAMX: return new int[]{0xFF16181D, INK, 0xFFB9BCC4, 0xFF1E8C4E};
            case BUNDESLIGA: return new int[]{0xFF1A1A1A, INK, 0xFFBDBDBD, 0xFFD20515};
            case R2004: return new int[]{0xFF14244F, INK, 0xFFB8C2D6, 0xFF9AA6BC};
            case R2008: return new int[]{0xFF0B2A6F, INK, 0xFFB5C2E2, 0xFFD21F2B};
            case R2012: return new int[]{0xFF1E4FB0, INK, 0xFFC4D2F0, 0xFFD21F2B};
            case R2016: return new int[]{0xFF38003C, INK, 0xFFD9B8E0, 0xFF00C46A};
            case FLOODLIGHT: return new int[]{0xFF0B0E16, INK, 0xFFB7BDCC, 0xFF4A5470};
            case SPLITKIT: return new int[]{0xFF0B0E16, INK, 0xFFB3B9C9, VIOLET};
            case TICKER: return new int[]{0xFF080A10, INK, 0xFFCFD5E4, VIOLET};
            case DUO: return new int[]{0xFF080A10, INK, 0xFFB9BFCC, VIOLET};
            case LED: return new int[]{0xFF050505, AMBER, 0xFFC98A1A, LED_RED};
            case TILES: case TILES_V2: case STACK_CARD: case BROADCAST_BAR: case TEAM_CAPSULE: case SKY_STACK: case SKY_RIBBON:
            case CYBER_GLASS: case SWISS: case SKY_STUDIO: case TNT_PRIME: case LIQUID_GLASS: case BROADCAST_SATIN:
                return new int[]{0xFF14161F, INK, 0xFFB3B9C9, VIOLET};
            case LIGUE1: default: return new int[]{0xFF121418, INK, 0xFFB9BDC5, 0xFF2654D8};
        }
    }

    /**
     * Pure: a club's name as the retro boards set it: in capitals, short ("Manchester United" MAN UTD, "Newcastle United"
     * NEWCASTLE, "Wolverhampton Wanderers" WOLVES), its code when there is no name or it stays too long.
     */
    public static String shortName(String name, String code) {
        String c = code == null ? "" : code.toUpperCase(Locale.ROOT);
        if (name == null || name.trim().isEmpty()) return c;
        String n = CLUB_TAIL.matcher(CLUB_HEAD.matcher(name.trim()).replaceAll("")).replaceAll("");
        String low = n.toLowerCase(Locale.ROOT);
        if (low.startsWith("manchester united") || low.equals("man united") || low.equals("man utd")) return "MAN UTD";
        if (low.startsWith("manchester city") || low.equals("man city")) return "MAN CITY";
        if (low.startsWith("wolverhampton")) return "WOLVES";
        if (low.startsWith("tottenham")) return "SPURS";
        if (low.startsWith("brighton")) return "BRIGHTON";
        if (low.startsWith("nottingham forest") || low.equals("nott'm forest")) return "NOTT'M FOREST";
        if (low.startsWith("sheffield united")) return "SHEFF UTD";
        if (low.startsWith("sheffield wednesday")) return "SHEFF WED";
        if (low.startsWith("west bromwich")) return "WEST BROM";
        if (low.startsWith("queens park rangers")) return "QPR";
        if (low.startsWith("paris saint")) return "PARIS SG";
        if (low.startsWith("bayern")) return "BAYERN";
        if (low.startsWith("borussia dortmund")) return "DORTMUND";
        if (low.startsWith("atletico madrid") || low.startsWith("atlético madrid")) return "ATLÉTICO";
        String t = CLUB_WORD.matcher(n).replaceAll("");
        String u = t.toUpperCase(Locale.ROOT);
        return u.length() <= 13 ? u : (c.isEmpty() ? u.substring(0, 13).trim() : c);
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------

    private static final int INK = 0xFFF5F6FA, DARK = 0xFF111418, RED = AddedTime.RED;
    /** The Lab's colours: the family's violet to coral, Floodlight's white and ink, the LED board's amber and red-orange. */
    static final int VIOLET = 0xFF6D28F2, CORAL = 0xFFFF6B6B, FLOOD = 0xFFF6F7FA, FLOOD_INK = 0xFF0B0E16, AMBER = 0xFFFFB21E,
            LED_RED = 0xFFFF5A3C, LAB_DARK = 0xFF0B0E16, YELLOW = 0xFFFFD21E;
    /** Where the row sits in the looks with something standing over it, in rows from the top. */
    private static final float PL_TOP = 0.4f, FA_TOP = 1.6f, SA_TOP = 0.17f, MX_TOP = 0.88f, R8_TOP = 0.08f, R16_TOP = 1.5f;
    private static Typeface barlow, khand, outfit, mont5, mont6, mont7, mont8, bcond8, bsemi7, rubik6, inter5, inter6;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
            img = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF(), r2 = new RectF();
    private final Rect bounds = new Rect();
    private final Path path = new Path();
    private final PorterDuffColorFilter white = new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN),
            black = new PorterDuffColorFilter(0xFF151515, PorterDuff.Mode.SRC_IN),
            shadow = new PorterDuffColorFilter(0x59000000, PorterDuff.Mode.SRC_IN);

    public CompBug(Context c) {
        app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        synchronized (CompBug.class) {
            if (barlow == null) barlow = font(c, "broadcast/fonts/BarlowCondensed-700.ttf", Typeface.create("sans-serif-condensed", Typeface.BOLD));
            if (khand == null) khand = font(c, "broadcast/fonts/Khand-700.ttf", barlow);
            if (outfit == null) outfit = font(c, "broadcast/fonts/outfit.ttf", Typeface.DEFAULT_BOLD);
            if (mont5 == null) mont5 = font(c, "broadcast/fonts/Montserrat-500.ttf", Typeface.DEFAULT);
            if (mont6 == null) mont6 = font(c, "broadcast/fonts/Montserrat-600.ttf", Typeface.DEFAULT_BOLD);
            if (mont7 == null) mont7 = font(c, "broadcast/fonts/Montserrat-700.ttf", Typeface.DEFAULT_BOLD);
            if (mont8 == null) mont8 = font(c, "broadcast/fonts/Montserrat-800.ttf", Typeface.DEFAULT_BOLD);
            if (bcond8 == null) bcond8 = font(c, "broadcast/fonts/BarlowCondensed-800.ttf", barlow);
            if (bsemi7 == null) bsemi7 = font(c, "broadcast/fonts/BarlowSemiCondensed-700.ttf", barlow);
            if (rubik6 == null) rubik6 = font(c, "broadcast/fonts/Rubik-600.ttf", Typeface.DEFAULT_BOLD);
            if (inter5 == null) inter5 = font(c, "broadcast/fonts/Inter-500.ttf", Typeface.DEFAULT);
            if (inter6 == null) inter6 = font(c, "broadcast/fonts/Inter-600.ttf", Typeface.DEFAULT_BOLD);
            if (mono == null) mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        }
        text.setFontFeatureSettings("tnum");
    }

    /** The kit boards' own drawing (Tiles V2, Stacked card, Broadcast Bar, Team Capsule, Sky Stack, Sky Ribbon), made when one is first drawn. */
    private KitBoards kitBoards;

    private KitBoards kitBoards() {
        if (kitBoards == null) kitBoards = new KitBoards(this);
        return kitBoards;
    }

    /**
     * The clubs' names the kit board drawn last showed ({home, away}): their codes, or their full or short names where the
     * board had the room (TeamNames). For tests and previews.
     */
    public String[] namesDrawn() {
        return kitBoards().namesShown();
    }

    /** Outfit, as the boards' words are set in. */
    static Typeface outfit() {
        return outfit;
    }

    /** Inter (600), the neutral grotesque of the broadcast fonts. */
    static Typeface inter() {
        return inter6;
    }

    /** Words' width in a face at a weight (Outfit's; any other face as it is) and letter spacing (em). */
    float measure(String s, float size, Typeface tf, String weight, float em) {
        return lw(s, size, tf, weight, em);
    }

    /**
     * A soft shadow under the words drawn next (radius 0: none again). Laid on the words' own paint only, so it is set and
     * taken off around them; nothing is made for it.
     */
    void textShadow(float radius, float dx, float dy, int colour) {
        if (radius <= 0f) text.clearShadowLayer();
        else text.setShadowLayer(radius, dx, dy, colour);
    }

    /** The stacked boards' drawing (StackedPainter, one a look), each made when it is first drawn. */
    private final StackedPainter[] stacked = new StackedPainter[Kind.values().length];

    private StackedPainter stacked(Kind k) {
        StackedPainter p = stacked[k.ordinal()];
        if (p == null) stacked[k.ordinal()] = p = StackedLooks.painter(this, k);
        return p;
    }

    /** Outfit's weight for the words drawn next (W760 back after). */
    void weight(String w) {
        wght = w;
    }

    /** The Lab's clocks and the LED board: the system's bold monospace. */
    private static Typeface mono;
    /** Outfit's weight for the words now (the competitions' looks 760; the Lab's heavier), and their letter spacing (em). */
    private String wght = W760;
    private float spacing;
    static final String W760 = "'wght' 760", W800 = "'wght' 820", W900 = "'wght' 900", W600 = "'wght' 620";
    /** The LED board's dot matrix: one cell of it, made once for its size. */
    private android.graphics.Bitmap dotTile;
    private android.graphics.BitmapShader dotShader;
    private int dotCell;

    private static Typeface font(Context c, String path, Typeface or) {
        try {
            return Typeface.createFromAsset(c.getAssets(), path);
        } catch (RuntimeException e) {
            return or;
        }
    }

    /** Its height in rows, for a look. */
    public static float tall(Kind k) {
        return k == null ? 1f : k.tall;
    }

    /** One row's height for a look drawn h high. */
    private static float row(Kind k, float h) {
        // Tiles stands as high as the Card look (its box); its tiles, with the tab's room under them, are TilesBoard.TALL rows
        return k == Kind.TILES ? h / TilesBoard.TALL : h / tall(k);
    }

    /** Its width for a height (h: the whole look's), as its words need. */
    public float natural(Kind k, Data d, float h) {
        float[] s = segs(k, d, row(k, h));
        float w = 0;
        for (float v : s) w += v;
        return w;
    }

    /** The width of its first block (the board opens out of it). */
    public float first(Kind k, Data d, float h) {
        float[] s = segs(k, d, row(k, h));
        return s.length == 0 ? h : s[0];
    }

    /** Its main row in a board drawn h high ({top, bottom}): the goal's band and VAR's scan run along it. */
    public static float[] bar(Kind k, float h) {
        float u = row(k, h);
        switch (k) {
            case PL: return new float[]{u * PL_TOP, u * (PL_TOP + 1f)};
            case PL_US: return new float[]{h - u, h};
            case FACUP: return new float[]{u * FA_TOP, u * (FA_TOP + 1f)};
            case SERIEA: return new float[]{u * SA_TOP, u * (SA_TOP + 1f)};
            case LIGAMX: return new float[]{u * MX_TOP, u * (MX_TOP + 1f)};
            case R2004: return new float[]{u * 0.2f, u * 1.22f};
            case R2008: case R2012: return new float[]{u * R8_TOP, u * (R8_TOP + 1f)};
            case R2016: return new float[]{u * R16_TOP, u * (R16_TOP + 1f)};
            case FLOODLIGHT: case TILES: case TILES_V2: case BROADCAST_BAR: case SKY_RIBBON: return new float[]{0, u};
            case TEAM_CAPSULE: return new float[]{0, u * KitBoards.CAP_ROWS};
            default: return new float[]{0, h};
        }
    }

    /**
     * Pure: a competition's name as the Lab's looks show it, a few capitals ("Premier League" PL, "UEFA Champions League"
     * UCL, "UEFA Nations League" UNL, "FIFA World Cup" WC, "International Friendly" FR); else the initials of its words,
     * three at most; "" for none.
     */
    public static String compShort(String comp) {
        if (comp == null || comp.trim().isEmpty()) return "";
        String plain = MARKS.matcher(java.text.Normalizer.normalize(comp, java.text.Normalizer.Form.NFD)).replaceAll("");
        String n = " " + NOT_WORD.matcher(plain.toLowerCase(Locale.ROOT)).replaceAll(" ") + " ";
        // The internationals and the cups first (a European Championship is no EFL Championship).
        if (n.contains(" nations league ")) return "UNL";
        if (n.contains(" club world cup ")) return "CWC";
        if (n.contains(" world cup ")) return n.contains(" qualif") ? "WCQ" : "WC";
        if (n.contains(" euro ") || n.contains(" european championship")) return n.contains(" qualif") ? "EQ" : "EURO";
        if (n.contains(" friendl")) return "FR";
        if (n.contains(" copa america ")) return "CA";
        if (n.contains(" community shield ")) return "CS";
        if (n.contains(" super cup ")) return "SC";
        if (n.contains(" women") && n.contains(" super league ")) return "WSL";
        Kind k = forGame(null, comp);
        if (k != null) {
            switch (k) {
                case PL: return "PL";
                case FACUP: return "FAC";
                case EFL: return "EFL";
                case UCL: return "UCL";
                case UEL: return "UEL";
                case UECL: return "UECL";
                case SPFL: return "SPFL";
                case LALIGA: return "LL";
                case SERIEA: return "SA";
                case BUNDESLIGA: return "BL";
                case LIGUE1: return "L1";
                case EREDIVISIE: return "ERE";
                case LIGAPORTUGAL: return "LP";
                case MLS: return "MLS";
                case LIGAMX: return "LMX";
                default: break;
            }
        }
        StringBuilder out = new StringBuilder();
        for (String w : n.trim().split(" ")) {
            if (w.length() < 2 || SKIP_WORDS.contains(w)) continue;
            out.append(Character.toUpperCase(w.charAt(0)));
            if (out.length() == 3) break;
        }
        return out.toString();
    }

    private static final java.util.Set<String> SKIP_WORDS = new java.util.HashSet<>(java.util.Arrays.asList("the", "of", "de", "del",
            "la", "le", "der", "das", "and", "english", "spanish", "italian", "german", "french", "dutch", "portuguese", "mexican",
            "scottish", "american", "uefa", "fifa", "conmebol", "concacaf", "afc", "caf"));

    /** Pure: a clock as the Lab's slim looks show it, the minute alone ("74:05" 74', "45+2" 45+2'); HT and FT as they are. */
    public static String minuteMark(String clock) {
        if (clock == null) return "";
        String c = clock.trim();
        Matcher m = MINUTE.matcher(c);
        if (m.matches()) return m.group(1) + "'";
        if (ADDED.matcher(c).matches()) return SPACES.matcher(c).replaceAll("") + "'";
        return c;
    }

    private static final Pattern MINUTE = Pattern.compile("(\\d+):\\d\\d");
    /**
     * The names' patterns, compiled once: the board is drawn again each second for its clock, and its names and its
     * competition's are worked out as it is (String.replaceAll compiled each of them again every time).
     */
    private static final Pattern NOT_WORD = Pattern.compile("[^a-z0-9]+"), MARKS = Pattern.compile("\\p{M}+"),
            CLUB_HEAD = Pattern.compile("(?i)^(afc|fc|cf|ac|ssc|as|sc)\\s+"), CLUB_TAIL = Pattern.compile("(?i)\\s+(fc|afc|cf)$"),
            CLUB_WORD = Pattern.compile("(?i)\\s+(united|city|town|rovers|albion|wanderers|hotspur|athletic|county)$"),
            ADDED = Pattern.compile("\\d+\\s*\\+\\s*\\d+"), SPACES = Pattern.compile("\\s+"),
            NATION = Pattern.compile("(?i)^(english|spanish|italian|german|french|dutch|portuguese|mexican|scottish|american|"
                    + "brazilian|argentine|belgian|turkish|saudi|uefa|fifa)\\s+");

    /** Pure: how far a rolling figure is on its way up (0 to 1, a touch past 1 as it lands), from its move's progress. */
    public static float rollEase(float at) {
        // The Lab's roll: away slowly, quick, a little past before it settles (cubic-bezier(.5, 0, .2, 1.2)).
        return bezier(0.5f, 0f, 0.2f, 1.2f, at);
    }

    /** Pure: a flipping figure's height as a share of its own (edge on at 0, flat at 1), from its move's progress. */
    public static float flipScale(float at) {
        return (float) Math.cos(Math.toRadians(80.0 * (1f - flipEase(at))));
    }

    /** Pure: how far above its place a flipping figure is, in its own heights (1.1 at the start, 0 in place). */
    public static float flipLift(float at) {
        return 1.1f * (1f - flipEase(at));
    }

    /** The Lab's flip: quick, landing a touch past its place and back (cubic-bezier(.3, 1.4, .5, 1)). */
    private static float flipEase(float at) {
        return bezier(0.3f, 1.4f, 0.5f, 1f, at);
    }

    /** Pure: CSS's cubic-bezier(x1, y1, x2, y2) at t (0 to 1): the curve's height where it is t across. */
    public static float bezier(float x1, float y1, float x2, float y2, float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        float lo = 0f, hi = 1f, s = t;
        for (int i = 0; i < 24; i++) {
            float x = cubic(x1, x2, s);
            if (Math.abs(x - t) < 1e-5f) break;
            if (x < t) lo = s;
            else hi = s;
            s = (lo + hi) / 2f;
        }
        return cubic(y1, y2, s);
    }

    private static float cubic(float a, float b, float s) {
        float u = 1f - s;
        return 3f * u * u * s * a + 3f * u * s * s * b + s * s * s;
    }

    /**
     * Pure: a competition's name as a board's tab or title shows it, in capitals, without the country in front of it
     * ("English Premier League" PREMIER LEAGUE, "Mexican Liga BBVA MX" LIGA MX); or as given when it is none of the
     * looks' own.
     */
    public static String title(String name) {
        if (name == null || name.trim().isEmpty()) return "";
        String low = " " + name.toLowerCase(Locale.ROOT) + " ";
        if (low.contains(" liga ") && low.contains(" mx ")) return "LIGA MX";
        Kind k = forGame(null, name);
        if (k != null) {
            switch (k) {
                case PL: return "PREMIER LEAGUE";
                case UCL: return "CHAMPIONS LEAGUE";
                case UEL: return "EUROPA LEAGUE";
                case UECL: return "CONFERENCE LEAGUE";
                case FACUP: return "FA CUP";
                case LALIGA: return "LALIGA";
                case SERIEA: return "SERIE A";
                case BUNDESLIGA: return "BUNDESLIGA";
                case LIGUE1: return "LIGUE 1";
                case EREDIVISIE: return "EREDIVISIE";
                case LIGAPORTUGAL: return "LIGA PORTUGAL";
                case MLS: return "MLS";
                case LIGAMX: return "LIGA MX";
                default: break;
            }
        }
        String t = NATION.matcher(name.trim()).replaceAll("");
        return t.toUpperCase(Locale.ROOT);
    }

    /** Liga MX's title: its year and half ("2026 LIGA MX APERTURA") when it is Liga MX that is on, else the competition's. */
    private static String mxTitle(Data d) {
        String t = title(d, "LIGA MX");
        if (!"LIGA MX".equals(t)) return t;
        java.util.Calendar now = java.util.Calendar.getInstance();
        return mxSeason(now.get(java.util.Calendar.YEAR), now.get(java.util.Calendar.MONTH) + 1);
    }

    /** Pure: Liga MX's season in a month: Apertura from July, Clausura to June. */
    static String mxSeason(int year, int month) {
        return year + " LIGA MX " + (month >= 7 ? "APERTURA" : "CLAUSURA");
    }

    private static String title(Data d, String or) {
        String t = title(d.comp);
        return t.isEmpty() ? or : t;
    }

    /** The clock's width is kept as the longest it shows (so the board does not jump as it ticks). */
    static String clockSample(Data d) {
        if (d.preOn) return PreKick.KICK;
        return d.clock == null || d.clock.length() <= 5 ? "88:88" : d.clock;
    }

    /** The blocks along a look, in pixels, for a row u high: the same sums for its width and its drawing. */
    private float[] segs(Kind k, Data d, float u) {
        drawing = k;
        String c = clockSample(d);
        boolean crests = d.homeCrest != null || d.awayCrest != null;
        switch (k) {
            case UCL: {
                float code = codes(d, u * 0.661f, mont5) + u * 1.0f;
                return new float[]{u, Math.max(u * 2.6f, tw(c, u * 0.661f, mont5) + u * 1.35f), u * 0.16f, u * 0.26f, code, u * 1.15f,
                        u * 1.15f, code, u * 0.06f, u * 0.26f};
            }
            case UEL: case UECL: {
                float code = codes(d, u * 0.672f, mont7) + u * 1.1f;
                return new float[]{u * 1.05f, u * 0.14f, Math.max(u * 2.6f, tw(c, u * 0.672f, mont7) + u * 1.2f), code, u * 1.45f, u * 0.07f,
                        u * 1.45f, code};
            }
            case SERIEA: {
                float code = codes(d, u * 0.642f, mont6) + u * 1.0f;
                return new float[]{u * 1.35f, Math.max(u * 2.4f, tw(c, u * 0.642f, mont6) + u * 0.85f), code,
                        Math.max(u * 1.7f, tw(scoreSample(d), u * 0.642f, mont6) + u * 0.8f), code, u * 0.34f};
            }
            case SPFL: {
                float code = Math.max(u * 2.3f, codes(d, u * 0.763f, inter6) + u * 1.0f);
                return new float[]{u * 1.65f, code, u * 2.3f, code, Math.max(u * 2.6f, tw(c, u * 0.713f, inter6) + u * 0.8f)};
            }
            case EFL: {
                float code = Math.max(u * 3f, codes(d, u * 0.732f, rubik6) + u * 1.6f);
                return new float[]{code, Math.max(u * 3f, tw(scoreSample(d), u * 0.756f, rubik6) + u * 1.6f), code,
                        Math.max(u * 3f, tw(c, u * 0.683f, rubik6) + u * 1.4f)};
            }
            case MLS: {
                float code = codes(d, u * 0.725f, inter5) + u * 1.2f;
                return new float[]{Math.max(u * 2.6f, tw(c, u * 0.7f, inter5) + u * 1.0f), u * 1.05f, code, u * 0.95f, u * 0.95f, code, u};
            }
            case PL_US: {
                float code = Math.max(u * 3f, (crests ? u : 0f) + codes(d, u * 0.775f, mont6) + u * 1.0f);
                return new float[]{code, u * 3f, code, Math.max(u * 2.9f, tw(c, u * 0.725f, mont5) + u * 1.3f)};
            }
            case PL: {
                float code = Math.max(u * 3f, codes(d, u * 0.88f, mont8) + u * 1.3f);
                return new float[]{code, u * 0.45f, u * 1.05f, u * 1.3f, u * 1.05f, u * 0.45f, code};
            }
            case FACUP: {
                float code = Math.max(u * 2f, codes(d, u * 0.744f, mont7) + u * 0.9f);
                return new float[]{u * 0.16f, code, u * 1.05f, Math.max(u * 3.1f, tw(c, u * 0.72f, mont7) + u * 1.3f), u * 1.05f, code, u * 0.16f};
            }
            case EREDIVISIE: {
                float code = codes(d, u * 0.762f, inter6);
                return new float[]{Math.max(u * 3.2f, code + u * 1.9f), u * 1.35f, u * 1.3f, u * 0.32f, Math.max(u * 2.7f, code + u * 1.6f),
                        u * 0.32f, Math.max(u * 2.9f, tw(c, u * 0.762f, inter6) + u * 1.2f)};
            }
            case LIGAMX: {
                float block = Math.max(u * 4.6f, (crests ? u * 0.95f : 0f) + codes(d, u * 0.717f, mont5) + u * 2.2f);
                return new float[]{u * 0.15f, logoSlot(emblem(darkLogo(d), E_MARK_LEFT), u), block, u * 0.12f, block, Math.max(u * 2.3f, tw(c, u * 0.768f, mont7) + u * 0.9f),
                        u * 0.15f};
            }
            case LALIGA: return new float[]{Math.max(u * 1.5f, tw(c, u * 0.577f, bcond8) + u * 0.5f),
                    Math.max(u, codes(d, u * 0.521f, bcond8) + u * 0.45f), u * 0.13f, u * 1.1f};
            case LIGAPORTUGAL: return new float[]{u * 1.55f, Math.max(u * 1.55f, codes(d, u * 0.34f, mont8) + u * 0.6f), u * 0.8f, u * 0.16f};
            case BUNDESLIGA: {
                float col = Math.max(u * 1.6f, codes(d, u * 0.42f, bsemi7) + u * 0.5f);
                return new float[]{Math.max(u * 1.65f, tw(c, u * 0.42f, bsemi7) + u * 0.5f), col, col};
            }
            case R2004: return new float[]{u * 1.28f, Math.max(u * 2f, names(d, u * 0.45f, bsemi7) + u * 0.55f), u * 0.62f};
            case R2008: case R2012: {
                float name = names(d, u * 0.775f, bsemi7);
                return new float[]{u * 2.75f, name + u * 0.6f, u * 0.7f, Math.max(u * 1.9f, tw(scoreSample(d), u * 0.868f, bsemi7) + u),
                        u * 0.55f, name + u * 0.6f, u * 0.45f};
            }
            case R2016: {
                float code = Math.max(u * 2.3f, codes(d, u * 0.78f, rubik6) + u * 1.2f);
                return new float[]{u * 0.14f, code, u * 2.35f, code, u * 0.14f};
            }
            case FLOODLIGHT: {
                // The row's three cells, and past them whatever the tab under it needs more than the row (rarely any).
                float code = Math.max(u * 1.1f, labCodes(d, u * 0.44f, W800, 0.04f) + u * 0.76f);
                float score = Math.max(u * 1.5f, lw(scoreText(d), u * 0.44f, outfit, W800, 0.04f) + u * 0.76f);
                return new float[]{code, score, code, Math.max(0f, floodTab(d, u) - code * 2f - score)};
            }
            case SPLITKIT: {
                float code = labCodes(d, u * 0.42f, W800, 0.04f), num = numW(d, u * 0.55f);
                // The away half starts under the home half's cut (0.35 of a row), so it adds that much less.
                return new float[]{u * 0.5f + code + u * 0.2f + num + u * 0.7f, u * 0.4f + num + u * 0.2f + code + u * 0.5f,
                        Math.max(u * 1.6f, lw(splitClock(d, true), u * 0.36f, mono, W760, 0f) + u * 0.7f)};
            }
            case TICKER: {
                String cp = compShort(d.comp);
                float pad = u * 0.9f;
                float comp = cp.isEmpty() ? u * 1.05f : lw(cp, u * 0.5f, outfit, W800, 0.06f) + pad;
                float code = labCodes(d, u * 0.5f, W760, 0.06f) + pad;
                float score = Math.max(u * 1.4f, lw(scoreText(d), u * 0.5f, outfit, W800, 0.06f) + pad);
                float clk = Math.max(lw("88'", u * 0.46f, mono, W760, 0f), lw(minuteMark(d.clock), u * 0.46f, mono, W760, 0f)) + pad;
                return new float[]{comp, code, score, code, clk};
            }
            case DUO: {
                float code = labCodes(d, u * 0.4f, W760, 0.04f), pill = u * 0.35f + code + u * 0.2f + u * 0.78f + u * 0.11f;
                return new float[]{pill, u * 0.15f, Math.max(u * 1.5f, lw(duoClock(d, true), u * 0.36f, mono, W760, 0f) + u * 0.6f),
                        u * 0.15f, pill};
            }
            case TILES: return new float[]{u * TILES_PAD, u, tilesPanel(d, u), u, u * TILES_PAD};
            case TILES_V2: case STACK_CARD: case BROADCAST_BAR: case TEAM_CAPSULE: case SKY_STACK: case SKY_RIBBON: return kitBoards().segs(k, d, u);
            case CYBER_GLASS: case SWISS: case SKY_STUDIO: case TNT_PRIME: case LIQUID_GLASS: case BROADCAST_SATIN: return stacked(k).segs(d, u * tall(k));
            case LED: {
                float pad = u * 0.26f, gap = u * 0.3f;
                float code = Math.max(lw(d.home, u * 0.44f, mono, W760, 0.12f), lw(d.away, u * 0.44f, mono, W760, 0.12f));
                float score = lw(ledScore(d), u * 0.62f, mono, W760, 0.12f);
                float clk = Math.max(lw("88'", u * 0.44f, mono, W760, 0.12f), lw(minuteMark(d.clock), u * 0.44f, mono, W760, 0.12f));
                return new float[]{pad + code + gap / 2f, gap + score, gap + code, gap / 2f + clk + pad};
            }
            case LIGUE1: default: return new float[]{Math.max(u * 1.4f, tw(c, u * 0.42f, mont7) + u * 0.45f),
                    Math.max(u * 2.2f, codes(d, u * 0.46f, mont7) + u * 1.3f), u * 0.05f, u * 0.1f};
        }
    }

    private static String scoreSample(Data d) {
        String[] sc = scores(d.score);
        return sc == null ? "0-0" : sc[0] + "-" + sc[1];
    }

    /** The wider of the two clubs' codes. */
    private float codes(Data d, float size, Typeface tf) {
        return Math.max(tw(d.home, size, tf), tw(d.away, size, tf));
    }

    /** The wider of the two clubs' short names (the retro boards). */
    private float names(Data d, float size, Typeface tf) {
        return Math.max(tw(shortName(d.homeName, d.home), size, tf), tw(shortName(d.awayName, d.away), size, tf));
    }

    /** Room for the competition's logo in a row u high, as wide as its shape needs (Liga MX's slot). */
    private static float logoSlot(Bitmap b, float u) {
        if (b == null || b.isRecycled() || b.getHeight() == 0) return u * 0.9f;
        float aspect = b.getWidth() / (float) b.getHeight();
        return Math.max(u * 0.9f, Math.min(u * 2.2f, u * 0.62f * aspect + u * 0.3f));
    }

    private float tw(String s, float size, Typeface tf) {
        text.setTypeface(face(tf));
        text.setTextSize(size);
        text.setLetterSpacing(spacing);
        return text.measureText(s == null ? "" : s);
    }

    /** The app's context, for Outfit's weights (Outfit.varied). */
    private final Context app;

    /** A typeface as drawn: Outfit at the weight now (made once for each weight: Outfit.varied), any other as it is. */
    private Typeface face(Typeface tf) {
        return tf == outfit ? Outfit.varied(app, outfit, wght) : tf;
    }

    /** A Lab look's words measured at their own weight and letter spacing (em). */
    private float lw(String s, float size, Typeface tf, String weight, float em) {
        wght = weight;
        spacing = em;
        float w = tw(s, size, tf);
        wght = W760;
        spacing = 0f;
        return w;
    }

    /** A Lab look's words drawn at their own weight and letter spacing (em), as words() lays them. */
    void lwords(Canvas cv, String s, float x, float cy, float size, float maxW, int colour, Typeface tf, int align, String weight, float em) {
        wght = weight;
        spacing = em;
        words(cv, s, x, cy, size, maxW, colour, tf, align);
        wght = W760;
        spacing = 0f;
    }

    /** The look drawn into w by h (its own grounds: the board draws none under it). */
    public void draw(Canvas cv, Kind k, Data d, float w, float h) {
        if (k == null || w <= 0 || h <= 0) return;
        drawing = k;
        if (KitBoards.stacked(k)) {
            // laid out from its own width and height as drawn (StackedBoard), never stretched from its natural blocks
            stacked(k).draw(cv, d, w, h, scores(d.score));
            return;
        }
        float u = row(k, h);
        float[] s = segs(k, d, u);
        float sum = 0;
        for (float v : s) sum += v;
        float kx = sum > 0 ? w / sum : 1f;
        if (k == Kind.TILES) {
            // stretched or narrowed (the menu's width): the panel takes it, the tiles stay square at their own size
            s[2] = Math.max(u * 1.2f, s[2] + (w - sum));
            kx = 1f;
        } else if (KitBoards.named(k) && w > sum) {
            // stretched (the menu's width): the clubs' names take the room (their full names where it is enough), the rest
            // as it is at its own width
            KitBoards.widen(k, s, w - sum);
            kx = 1f;
        }
        float[] x = new float[s.length + 1];
        for (int i = 0; i < s.length; i++) x[i + 1] = x[i] + s[i] * kx;
        String[] sc = scores(d.score);
        switch (k) {
            case UCL: ucl(cv, d, x, u, sc); break;
            case UEL: case UECL: uefa(cv, d, x, u, sc, k == Kind.UEL ? 0xFFF26A1B : 0xFF27B34B); break;
            case SERIEA: serieA(cv, d, x, u, h, sc); break;
            case SPFL: spfl(cv, d, x, u, sc); break;
            case EFL: efl(cv, d, x, u, sc); break;
            case MLS: mls(cv, d, x, u, sc); break;
            case PL_US: plUs(cv, d, x, w, h, u, sc); break;
            case PL: pl(cv, d, x, u, sc); break;
            case FACUP: faCup(cv, d, x, u, sc); break;
            case EREDIVISIE: eredivisie(cv, d, x, u, sc); break;
            case LIGAMX: ligaMx(cv, d, x, h, u, sc); break;
            case LALIGA: laLiga(cv, d, x, h, sc); break;
            case LIGAPORTUGAL: ligaPortugal(cv, d, x, h, sc); break;
            case BUNDESLIGA: bundesliga(cv, d, x, h, sc); break;
            case R2004: r2004(cv, d, x, u, h, sc); break;
            case R2008: r2008(cv, d, x, u, sc, false); break;
            case R2012: r2008(cv, d, x, u, sc, true); break;
            case R2016: r2016(cv, d, x, u, sc); break;
            case FLOODLIGHT: floodlight(cv, d, x, u, sc); break;
            case SPLITKIT: splitKit(cv, d, x, u, sc); break;
            case TICKER: ticker(cv, d, x, u, sc); break;
            case DUO: duo(cv, d, x, u, sc); break;
            case LED: led(cv, d, x, u, sc); break;
            case TILES: tiles(cv, d, x, u, sc); break;
            case TILES_V2: case STACK_CARD: case BROADCAST_BAR: case TEAM_CAPSULE: case SKY_STACK: case SKY_RIBBON:
                kitBoards().draw(cv, k, d, x, u, h, sc);
                break;
            case LIGUE1: default: ligue1(cv, d, x, h, sc); break;
        }
    }

    // ---- the looks ------------------------------------------------------------------------------------------------

    /** Champions League: the starball on bright blue, the clock on white, the clubs and score on the deep blue bar. */
    private void ucl(Canvas cv, Data d, float[] x, float u, String[] sc) {
        vgrad(cv, x[0], 0, x[1], u, 0xFF3448EC, 0xFF2133CF);
        logoIn(cv, emblem(darkLogo(d), E_MARK), x[0], 0, x[1], u, u * 0.17f, white);
        vgrad(cv, x[1], 0, x[2], u, 0xFFFFFFFF, 0xFFE7EAF3);
        clock(cv, d, x[1], 0, x[2], u, 0, 0xFF0D1854, u * 0.661f, mont5);
        kitRect(cv, kitOf(d, true), x[3], 0, x[4], u);
        fill.setShader(new LinearGradient(x[4], 0, x[8], 0, new int[]{0xFF141B8C, 0xFF2A31C0, 0xFF141B8C}, null, Shader.TileMode.CLAMP));
        cv.drawRect(x[4], 0, x[8], u, fill);
        fill.setShader(null);
        name(cv, d, 1, 1, (x[4] + x[5]) / 2f, u / 2f, u * 0.661f, x[5] - x[4] - u * 0.3f, INK, mont5, 0);
        chevron(cv, x[5], u, 1, 0x40FFFFFF);
        chevron(cv, x[7], u, -1, 0x40FFFFFF);
        if (sc != null) {
            scoreOne(cv, d, sc[0], 1, (x[5] + x[6]) / 2f, u / 2f, u * 0.661f, INK, mont5);
            scoreOne(cv, d, sc[1], 2, (x[6] + x[7]) / 2f, u / 2f, u * 0.661f, INK, mont5);
        } else {
            words(cv, d.score, (x[5] + x[7]) / 2f, u / 2f, u * 0.566f, x[7] - x[5], INK, mont5, 0);
        }
        name(cv, d, 2, -1, (x[7] + x[8]) / 2f, u / 2f, u * 0.661f, x[8] - x[7] - u * 0.3f, INK, mont5, 0);
        kitRect(cv, kitOf(d, false), x[9], 0, x[10], u);
    }

    /**
     * Europa and Conference League: the trophy in its ring standing free, the clock on black over the competition's line,
     * the clubs on dark grey, the scores in white boxes edged in the clubs' colours.
     */
    private void uefa(Canvas cv, Data d, float[] x, float u, String[] sc, int accent) {
        logoIn(cv, emblem(darkLogo(d), E_MARK), x[0], 0, x[1], u, u * 0.03f, null);
        float right = x[x.length - 1], rad = u * 0.07f;
        block(cv, x[2], 0, x[3], u, 0xF20B0B0B, rad, true, false);
        block(cv, x[3], 0, x[4], u, 0xF2262626, rad, false, false);
        block(cv, x[5], 0, x[6], u, 0xF21A1A1A, rad, false, false);
        block(cv, x[7], 0, right, u, 0xF2262626, rad, false, true);
        rect(cv, x[2] + rad * 0.3f, u * 0.925f, x[3], u, d.stoppage ? RED : accent);
        clock(cv, d, x[2], 0, x[3], u * 0.93f, 0, INK, u * 0.672f, mont7);
        name(cv, d, 1, 1, (x[3] + x[4]) / 2f, u / 2f, u * 0.672f, x[4] - x[3] - u * 0.3f, INK, mont7, 0);
        name(cv, d, 2, -1, (x[7] + right) / 2f, u / 2f, u * 0.672f, right - x[7] - u * 0.3f, INK, mont7, 0);
        float edge = u * 0.12f;
        vgrad(cv, x[4], 0, x[5], u, 0xFFF7F7F7, 0xFFE4E4E4);
        vgrad(cv, x[6], 0, x[7], u, 0xFFF7F7F7, 0xFFE4E4E4);
        kitRect(cv, kitOf(d, true), x[4], 0, x[4] + edge, u);
        kitRect(cv, kitOf(d, false), x[7] - edge, 0, x[7], u);
        if (sc != null) {
            scoreOne(cv, d, sc[0], 1, (x[4] + edge + x[5]) / 2f, u / 2f, u * 0.72f, DARK, mont7);
            scoreOne(cv, d, sc[1], 2, (x[6] + x[7] - edge) / 2f, u / 2f, u * 0.72f, DARK, mont7);
        } else {
            words(cv, d.score, (x[4] + x[7]) / 2f, u / 2f, u * 0.528f, x[7] - x[4], DARK, mont7, 0);
        }
    }

    /**
     * Serie A: the logo large, edged in white, standing over the row's start; the clock on white, then the clubs on navy
     * and the score on white, each a slanted block.
     */
    private void serieA(Canvas cv, Data d, float[] x, float u, float h, String[] sc) {
        float bt = u * SA_TOP, bb = bt + u, cy = (bt + bb) / 2f, s = u * 0.3f;
        vgrad(cv, x[0] + u * 0.6f, bt, x[4] + s, bb, 0xFFFFFFFF, 0xFFE4E9F1);
        para(cv, x[2], bt, x[3], bb, s, 0xFF15348A, 0xFF0A1E59);
        para(cv, x[4], bt, x[5], bb, s, 0xFF15348A, 0xFF0A1E59);
        clock(cv, d, x[1], bt, x[2] + s * 0.5f, bb, 0, 0xFF0B2A6C, u * 0.642f, mont6);
        name(cv, d, 1, 1, (x[2] + x[3] + s) / 2f, cy, u * 0.642f, x[3] - x[2] - u * 0.3f, INK, mont6, 0);
        float mid = (x[3] + x[4] + s) / 2f;
        if (sc != null) {
            float half = tw(sc[0] + "-", u * 0.642f, mont6) * 0.5f + u * 0.06f;
            scoreOne(cv, d, sc[0], 1, mid - half, cy, u * 0.642f, 0xFF0B2A6C, mont6);
            words(cv, "-", mid, cy, u * 0.642f, 0, 0xFF0B2A6C, mont6, 0);
            scoreOne(cv, d, sc[1], 2, mid + half, cy, u * 0.642f, 0xFF0B2A6C, mont6);
        } else {
            words(cv, d.score, mid, cy, u * 0.535f, x[4] - x[3], 0xFF0B2A6C, mont6, 0);
        }
        name(cv, d, 2, -1, (x[4] + x[5] + s) / 2f, cy, u * 0.642f, x[5] - x[4] - u * 0.3f, INK, mont6, 0);
        Bitmap mark = emblem(onLight(d, 0xFF15348A), E_COLOUR_MARK);
        outlined(cv, mark, x[0], 0, x[1] + u * 0.05f, h, u * 0.04f, u * 0.055f);
    }

    /** Scottish Premiership: the logo on a pale block, the clubs on their colours, the score and clock on dark. */
    private void spfl(Canvas cv, Data d, float[] x, float u, String[] sc) {
        rect(cv, x[0], 0, x[1], u, 0xF2ECEDEE);
        logoIn(cv, onLight(d, 0xFF1A1F1C), x[0], 0, x[1], u, u * 0.1f, null);
        team(cv, d, 1, x[1], 0, x[2], u, kitOf(d, true), u * 0.62f, inter6);
        rect(cv, x[2], 0, x[3], u, 0xEB1A1F1C);
        score(cv, d, sc, x[2], x[3], 0, u, u * 0.62f, INK, inter6);
        team(cv, d, 2, x[3], 0, x[4], u, kitOf(d, false), u * 0.62f, inter6);
        rect(cv, x[4], 0, x[5], u, 0xEB151917);
        clock(cv, d, x[4], 0, x[5], u, 0, INK, u * 0.713f, inter6);
    }

    /** EFL: four even blocks, no logo: the home club on its colour, the score on white, the away club, the clock on white. */
    private void efl(Canvas cv, Data d, float[] x, float u, String[] sc) {
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = solid(hk.body), ac = solid(ak.body);
        kitRect(cv, hk, x[0], 0, x[1], u);
        nameShade(cv, hk, d, 1, 1, (x[0] + x[1]) / 2f, u / 2f, u * 0.732f, x[1] - x[0] - u * 0.4f, rubik6, 0);
        name(cv, d, 1, 1, (x[0] + x[1]) / 2f, u / 2f, u * 0.732f, x[1] - x[0] - u * 0.4f, kitInk(hk), rubik6, 0);
        rect(cv, x[1], 0, x[2], u, 0xFFFFFFFF);
        float mid = (x[1] + x[2]) / 2f;
        if (sc != null) {
            float half = tw(sc[0], u * 0.756f, rubik6) * 0.5f + u * 0.42f;
            scoreOne(cv, d, sc[0], 1, mid - half, u / 2f, u * 0.756f, 0xFF141B5E, rubik6);
            words(cv, "-", mid, u / 2f, u * 0.756f, 0, 0xFF141B5E, rubik6, 0);
            scoreOne(cv, d, sc[1], 2, mid + half, u / 2f, u * 0.756f, 0xFF141B5E, rubik6);
        } else {
            words(cv, d.score, mid, u / 2f, u * 0.61f, x[2] - x[1], 0xFF141B5E, rubik6, 0);
        }
        kitRect(cv, ak, x[2], 0, x[3], u);
        nameShade(cv, ak, d, 2, -1, (x[2] + x[3]) / 2f, u / 2f, u * 0.732f, x[3] - x[2] - u * 0.4f, rubik6, 0);
        name(cv, d, 2, -1, (x[2] + x[3]) / 2f, u / 2f, u * 0.732f, x[3] - x[2] - u * 0.4f, kitInk(ak), rubik6, 0);
        rect(cv, x[3], 0, x[4], u, 0xFFFFFFFF);
        clock(cv, d, x[3], 0, x[4], u, 0, 0xFF161616, u * 0.683f, rubik6);
    }

    /**
     * MLS: the clock on charcoal, then one pale bar between the clubs' colours: each club's code with its score beside
     * the line between them. No logo.
     */
    private void mls(Canvas cv, Data d, float[] x, float u, String[] sc) {
        rect(cv, x[0], 0, x[1], u, 0xF22B2D31);
        clock(cv, d, x[0], 0, x[1], u, 0, INK, u * 0.7f, inter5);
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = solid(hk.body), ac = solid(ak.body);
        vgrad(cv, x[1], 0, x[2], u, hc, darker(hc, 0.1f));
        kitOver(cv, hk, x[1], 0, x[2], u, 0.05f);
        vgrad(cv, x[2], 0, x[6], u, 0xFFF8F8F8, 0xFFD9DADC);
        vgrad(cv, x[6], 0, x[7], u, ac, darker(ac, 0.1f));
        kitOver(cv, ak, x[6], 0, x[7], u, 0.05f);
        name(cv, d, 1, 1, (x[2] + x[3]) / 2f, u / 2f, u * 0.725f, x[3] - x[2] - u * 0.3f, 0xFF141414, inter5, 0);
        if (sc != null) {
            scoreOne(cv, d, sc[0], 1, (x[3] + x[4]) / 2f, u / 2f, u * 0.75f, 0xFF141414, inter5);
            scoreOne(cv, d, sc[1], 2, (x[4] + x[5]) / 2f, u / 2f, u * 0.75f, 0xFF141414, inter5);
        } else {
            words(cv, d.score, x[4], u / 2f, u * 0.6f, x[5] - x[3], 0xFF141414, inter5, 0);
        }
        rect(cv, x[4] - u * 0.012f, u * 0.1f, x[4] + u * 0.012f, u * 0.9f, 0xFFA2A4A8);
        name(cv, d, 2, -1, (x[5] + x[6]) / 2f, u / 2f, u * 0.725f, x[6] - x[5] - u * 0.3f, 0xFF141414, inter5, 0);
    }

    /**
     * Premier League, US style: the competition's name in a black tab over the row; each club's crest and code on its
     * colour, the score on both clubs' colours darkened, the clock on light grey.
     */
    private void plUs(Canvas cv, Data d, float[] x, float w, float h, float u, String[] sc) {
        float top = h - u, tab = u * 0.47f, cy = top + u / 2f;
        String name = title(d, "PREMIER LEAGUE");
        float ts = u * 0.38f, tabW = Math.min(w, tw(name, ts, mont6) + u * 0.5f);
        rect(cv, 0, 0, tabW, tab, 0xF0121212);
        words(cv, name, u * 0.25f, tab / 2f, ts, tabW - u * 0.4f, INK, mont6, -1);
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = solid(hk.body), ac = solid(ak.body);
        boolean crests = d.homeCrest != null || d.awayCrest != null;
        vgrad(cv, x[0], top, x[1], h, hc, darker(hc, 0.12f));
        kitOver(cv, hk, x[0], top, x[1], h, 0.06f);
        float hx = x[0];
        if (crests) {
            crest(cv, d.homeCrest, x[0] + u * 0.06f, top + u * 0.06f, u * 0.88f);
            hx += u;
        }
        nameShade(cv, hk, d, 1, 1, (hx + x[1]) / 2f, cy, u * 0.775f, x[1] - hx - u * 0.2f, mont6, 0);
        name(cv, d, 1, 1, (hx + x[1]) / 2f, cy, u * 0.775f, x[1] - hx - u * 0.2f, kitInk(hk), mont6, 0);
        float mid = (x[1] + x[2]) / 2f;
        vgrad(cv, x[1], top, mid, h, darker(hc, 0.2f), darker(hc, 0.3f));
        vgrad(cv, mid, top, x[2], h, darker(ac, 0.32f), darker(ac, 0.42f));
        if (sc != null) {
            scoreOne(cv, d, sc[0], 1, (x[1] + mid) / 2f, cy, u * 0.8f, INK, mont6);
            words(cv, "-", mid, cy, u * 0.8f, 0, INK, mont6, 0);
            scoreOne(cv, d, sc[1], 2, (mid + x[2]) / 2f, cy, u * 0.8f, INK, mont6);
        } else {
            words(cv, d.score, mid, cy, u * 0.625f, x[2] - x[1], INK, mont6, 0);
        }
        vgrad(cv, x[2], top, x[3], h, ac, darker(ac, 0.12f));
        kitOver(cv, ak, x[2], top, x[3], h, 0.06f);
        float ae = x[3];
        if (crests) {
            crest(cv, d.awayCrest, x[3] - u * 0.94f, top + u * 0.06f, u * 0.88f);
            ae -= u;
        }
        nameShade(cv, ak, d, 2, -1, (x[2] + ae) / 2f, cy, u * 0.775f, ae - x[2] - u * 0.2f, mont6, 0);
        name(cv, d, 2, -1, (x[2] + ae) / 2f, cy, u * 0.775f, ae - x[2] - u * 0.2f, kitInk(ak), mont6, 0);
        vgrad(cv, x[3], top, x[4], h, 0xFFF3F3F3, 0xFFDCDCDC);
        clock(cv, d, x[3], top, x[4], h, 0, 0xFF1E1E1E, u * 0.725f, mont5);
    }

    /**
     * Premier League world feed: each club's code on its colour darkened, pointing in to the score; the two scores large,
     * standing over the row either side of the lion; the clock in purple under the middle.
     */
    private void pl(Canvas cv, Data d, float[] x, float u, String[] sc) {
        float bt = u * PL_TOP, bb = bt + u, cy = (bt + bb) / 2f, tip = u * 0.3f, right = x[x.length - 1];
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = darker(solid(hk.body), 0.35f), ac = darker(solid(ak.body), 0.35f);
        path.reset();
        path.moveTo(x[0], bt);
        path.lineTo(x[1], bt);
        path.lineTo(x[1] + tip, cy);
        path.lineTo(x[1], bb);
        path.lineTo(x[0], bb);
        path.close();
        fillPath(cv, hc, bt, bb);
        kitOverPath(cv, hk, 0.35f);
        path.reset();
        path.moveTo(right, bt);
        path.lineTo(x[6], bt);
        path.lineTo(x[6] - tip, cy);
        path.lineTo(x[6], bb);
        path.lineTo(right, bb);
        path.close();
        fillPath(cv, ac, bt, bb);
        kitOverPath(cv, ak, 0.35f);
        chevronBand(cv, x[1] + u * 0.1f, bt, bb, tip, u * 0.13f, 1, 0xFFF6F8FA, 0xFFAFB9C6);
        chevronBand(cv, x[1] + u * 0.27f, bt, bb, tip, u * 0.08f, 1, 0xB3DCE5EF, 0x80AFC0D4);
        chevronBand(cv, x[6] - u * 0.1f, bt, bb, tip, u * 0.13f, -1, 0xFFF6F8FA, 0xFFAFB9C6);
        chevronBand(cv, x[6] - u * 0.27f, bt, bb, tip, u * 0.08f, -1, 0xB3DCE5EF, 0x80AFC0D4);
        name(cv, d, 1, 1, (x[0] + x[1]) / 2f, cy, u * 0.88f, x[1] - x[0] - u * 0.35f, INK, mont8, 0);
        name(cv, d, 2, -1, (x[6] + right) / 2f, cy, u * 0.88f, right - x[6] - u * 0.35f, INK, mont8, 0);
        // The clock's tab under the middle.
        r.set(x[2] - u * 0.1f, bb - u * 0.02f, x[5] + u * 0.1f, bb + u * 0.82f);
        fill.setColor(d.stoppage ? RED : 0xFF37003C);
        cv.drawRect(r, fill);
        words(cv, d.clock, (x[2] + x[5]) / 2f, bb + u * 0.4f, u * 0.66f, x[5] - x[2] - u * 0.3f, INK, mont7, 0);
        // The scores large, then the lion between them (both standing out of the row: left out while a goal animation
        // covers it, Data.figuresAway).
        if (d.figuresAway) return;
        if (sc != null) {
            bigDigit(cv, d, sc[0], 1, (x[2] + x[3]) / 2f, cy - u * 0.06f, u * 1.85f);
            bigDigit(cv, d, sc[1], 2, (x[4] + x[5]) / 2f, cy - u * 0.06f, u * 1.85f);
        } else {
            words(cv, d.score, (x[2] + x[5]) / 2f, cy, u * 0.5f, x[5] - x[2], INK, mont8, 0);
        }
        logoIn(cv, emblem(lightOr(d), E_MARK), x[3] - u * 0.22f, 0, x[4] + u * 0.22f, bb + u * 0.12f, 0f, null);
    }

    /**
     * FA Cup: each club's code on light grey with its colour at the end, its score on charcoal; the trophy standing over
     * the middle, the clock under it in red.
     */
    private void faCup(Canvas cv, Data d, float[] x, float u, String[] sc) {
        float bt = u * FA_TOP, bb = bt + u, cy = (bt + bb) / 2f, mid = (x[3] + x[4]) / 2f;
        kitRect(cv, kitOf(d, true), x[0], bt, x[1], bb);
        vgrad(cv, x[1], bt, x[2], bb, 0xFFF0F0F0, 0xFFD8D8D8);
        name(cv, d, 1, 1, (x[1] + x[2]) / 2f, cy, u * 0.744f, x[2] - x[1] - u * 0.3f, 0xFF3A3D41, mont7, 0);
        vgrad(cv, x[2], bt, x[3], bb, 0xFF383B3E, 0xFF25282A);
        vgrad(cv, x[4], bt, x[5], bb, 0xFF383B3E, 0xFF25282A);
        vgrad(cv, x[5], bt, x[6], bb, 0xFFF0F0F0, 0xFFD8D8D8);
        name(cv, d, 2, -1, (x[5] + x[6]) / 2f, cy, u * 0.744f, x[6] - x[5] - u * 0.3f, 0xFF3A3D41, mont7, 0);
        kitRect(cv, kitOf(d, false), x[6], bt, x[7], bb);
        if (sc != null) {
            scoreOne(cv, d, sc[0], 1, (x[2] + x[3]) / 2f, cy, u * 0.768f, INK, mont7);
            scoreOne(cv, d, sc[1], 2, (x[4] + x[5]) / 2f, cy, u * 0.768f, INK, mont7);
        }
        // The trophy (the competition's logo: its white trophy cut out, else the logo), standing on the clock's tab (left
        // out while a goal animation covers the row: it stands into it, Data.figuresAway).
        float tt = bt + u * 0.55f;
        Bitmap dl = darkLogo(d), trophy = emblem(dl, E_WHITE_MARK);
        // the trophy and the clock's tab under it stand into the row: both away while a goal animation covers it
        if (d.figuresAway) return;
        if (trophy != null && (trophy != dl || isIcon(dl))) {
            fit(trophy, mid - u * 0.9f, 0, mid + u * 0.9f, tt + u * 0.02f, 0f, 1f);
            r2.set(r);
            r.offset(u * 0.03f, u * 0.03f);
            img.setColorFilter(shadow);
            cv.drawBitmap(trophy, null, r, img);
            img.setColorFilter(null);
            cv.drawBitmap(trophy, null, r2, img);
        } else {
            logoIn(cv, dl, mid - u * 0.9f, 0, mid + u * 0.9f, tt, 0f, null);
        }
        r.set(x[3] - u * 0.05f, tt, x[4] + u * 0.05f, bb + u * 0.5f);
        fill.setColor(d.stoppage ? RED : 0xFFC8102E);
        cv.drawRoundRect(r, u * 0.05f, u * 0.05f, fill);
        String c = d.clock == null || d.clock.isEmpty() || sc != null ? d.clock : d.score;
        words(cv, c, mid, (tt + bb + u * 0.5f) / 2f, u * 0.744f, x[4] - x[3], INK, mont7, 0);
    }

    /**
     * Eredivisie: each club's code on its colour fading out from the score, the scores on two greys, the clock apart on
     * white. No logo.
     */
    private void eredivisie(Canvas cv, Data d, float[] x, float u, String[] sc) {
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = solid(hk.body), ac = solid(ak.body);
        hgrad(cv, x[0], 0, x[1], u, (darker(hc, 0.55f) & 0xFFFFFF) | 0x8C000000, hc);
        kitRect(cv, hk, x[1] - u * 0.28f, 0, x[1], u);
        name(cv, d, 1, 1, (x[0] + x[1] - u * 0.28f) / 2f, u / 2f, u * 0.762f, x[1] - x[0] - u * 0.8f, INK, inter6, 0);
        vgrad(cv, x[1], 0, x[2], u, 0xFFE3E3E3, 0xFFC9C9C9);
        vgrad(cv, x[2], 0, x[3], u, 0xFFD4D4D4, 0xFFBBBBBB);
        if (sc != null) {
            scoreOne(cv, d, sc[0], 1, (x[1] + x[2]) / 2f, u / 2f, u * 0.813f, 0xFF121212, inter6);
            scoreOne(cv, d, sc[1], 2, (x[2] + x[3]) / 2f, u / 2f, u * 0.813f, 0xFF121212, inter6);
        } else {
            words(cv, d.score, x[2], u / 2f, u * 0.61f, x[3] - x[1], 0xFF121212, inter6, 0);
        }
        kitRect(cv, ak, x[3], 0, x[4], u);
        hgrad(cv, x[4], 0, x[5], u, ac, (darker(ac, 0.55f) & 0xFFFFFF) | 0x8C000000);
        name(cv, d, 2, -1, (x[4] + x[5]) / 2f, u / 2f, u * 0.762f, x[5] - x[4] - u * 0.6f, INK, inter6, 0);
        vgrad(cv, x[6], 0, x[7], u, 0xFFF7F7F7, 0xFFDEDEDE);
        clock(cv, d, x[6], 0, x[7], u, 0, 0xFF121212, u * 0.762f, inter6);
    }

    /**
     * Liga MX: one dark panel, the competition's title along its top under a light line; the logo, then each club's crest,
     * code and score on its colour, then the clock.
     */
    private void ligaMx(Canvas cv, Data d, float[] x, float h, float u, String[] sc) {
        float bt = u * MX_TOP, bb = bt + u, cy = (bt + bb) / 2f, right = x[x.length - 1], in = u * 0.07f;
        r.set(0, 0, right, h);
        fill.setColor(0xF0232427);
        cv.drawRoundRect(r, u * 0.12f, u * 0.12f, fill);
        rect(cv, u * 0.12f, u * 0.03f, right - u * 0.12f, u * 0.075f, 0xFF8E9196);
        words(cv, mxTitle(d), right / 2f, u * 0.47f, u * 0.538f, right - u * 0.6f, 0xFFE3E4E7, mont6, 0);
        logoIn(cv, emblem(darkLogo(d), E_MARK_LEFT), x[1], bt + u * 0.1f, x[2], bb - u * 0.1f, 0f, null);
        boolean crests = d.homeCrest != null || d.awayCrest != null;
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = solid(hk.body), ac = solid(ak.body);
        for (int side = 0; side < 2; side++) {
            float l = side == 0 ? x[2] : x[4], rr = side == 0 ? x[3] : x[5];
            int colour = side == 0 ? hc : ac;
            TilesBoard.Kit kit = side == 0 ? hk : ak;
            kitRect(cv, kit, l, bt + in, rr, bb - in);
            float tx = l + u * 0.25f;
            if (crests) {
                crest(cv, side == 0 ? d.homeCrest : d.awayCrest, l + u * 0.08f, bt + in + u * 0.04f, u - 2 * in - u * 0.08f);
                tx = l + u * 0.98f;
            }
            int ink = kit.pattern == TilesBoard.Pattern.PLAIN ? inkHi(colour) : kitInk(kit);
            if (kit.pattern != TilesBoard.Pattern.PLAIN) nameShade(cv, kit, d, side + 1, 1, tx, cy, u * 0.717f, rr - tx - u * 1.1f, mont5, -1);
            name(cv, d, side + 1, 1, tx, cy, u * 0.717f, rr - tx - u * 1.1f, ink, mont5, -1);
            if (sc != null) scoreOne(cv, d, sc[side], side + 1, rr - u * 0.5f, cy, u * 0.768f, ink, mont6);
        }
        if (sc == null) words(cv, d.score, x[4], cy, u * 0.563f, u * 1.5f, INK, mont6, 0);
        clock(cv, d, x[5], bt + in, x[6], bb - in, 0, INK, u * 0.768f, mont7);
    }

    /** LaLiga: the logo on coral over the clock on white; the clubs on near black, each edged in its colour; the scores on white. */
    private void laLiga(Canvas cv, Data d, float[] x, float h, String[] sc) {
        float u = h / 2f;
        rect(cv, x[0], 0, x[1], u, 0xFFEE4B3B);
        logoIn(cv, emblem(darkLogo(d), E_MARK), x[0], 0, x[1], u, u * 0.17f, white);
        rect(cv, x[0], u, x[1], h, 0xFFF4F4F4);
        clock(cv, d, x[0], u, x[1], h, 0, 0xFF111111, u * 0.577f, bcond8);
        rect(cv, x[1], 0, x[2], h, 0xFF0E0F1F);
        name(cv, d, 1, 1, (x[1] + x[2]) / 2f, u / 2f, u * 0.521f, x[2] - x[1] - u * 0.15f, INK, bcond8, 0);
        name(cv, d, 2, 1, (x[1] + x[2]) / 2f, u * 1.5f, u * 0.521f, x[2] - x[1] - u * 0.15f, INK, bcond8, 0);
        kitRect(cv, kitOf(d, true), x[2], 0, x[3], u);
        kitRect(cv, kitOf(d, false), x[2], u, x[3], h);
        rect(cv, x[3], 0, x[4], h, 0xFFEFEFEF);
        rect(cv, x[3] + u * 0.14f, u - u * 0.012f, x[4] - u * 0.14f, u + u * 0.012f, 0xFF3C3C3C);
        stackScores(cv, d, sc, (x[3] + x[4]) / 2f, u, u * 0.67f, 0xFF111111, bcond8);
    }

    /**
     * Liga Portugal: the logo on white down its start, the clubs on navy and the scores on white beside it, each row's end
     * in its club's colour; under them the competition's name on red and the clock on white.
     */
    private void ligaPortugal(Canvas cv, Data d, float[] x, float h, String[] sc) {
        float u = h / 2f, rh = u * 0.8f, low = rh * 2f;
        rect(cv, x[0], 0, x[1], low, 0xFFFFFFFF);
        logoIn(cv, emblem(onLight(d, 0xFF0D2E73), E_MARK), x[0], 0, x[1], low, u * 0.14f, null);
        rect(cv, x[0], low, x[1], h, 0xFFE30613);
        words(cv, title(d, "LIGA PORTUGAL"), (x[0] + x[1]) / 2f, (low + h) / 2f, (h - low) * 0.5f, x[1] - x[0] - u * 0.14f, INK, mont8, 0);
        vgrad(cv, x[1], 0, x[2], low, 0xFF0D2E73, 0xFF08225A);
        rect(cv, x[1] + u * 0.12f, rh - u * 0.01f, x[2] - u * 0.12f, rh + u * 0.01f, 0xFF3F5DA6);
        name(cv, d, 1, 1, (x[1] + x[2]) / 2f, rh / 2f, u * 0.34f, x[2] - x[1] - u * 0.2f, INK, mont8, 0);
        name(cv, d, 2, 1, (x[1] + x[2]) / 2f, rh * 1.5f, u * 0.34f, x[2] - x[1] - u * 0.2f, INK, mont8, 0);
        rect(cv, x[1], low, x[2], h, 0xFFFFFFFF);
        clock(cv, d, x[1], low, x[2], h, 0, 0xFF0D2E73, (h - low) * 0.72f, mont8);
        rect(cv, x[2], 0, x[3], low, 0xFFFFFFFF);
        rect(cv, x[2] + u * 0.1f, rh - u * 0.01f, x[3] - u * 0.1f, rh + u * 0.01f, 0xFFB9C3D6);
        if (sc != null) {
            scoreOne(cv, d, sc[0], 1, (x[2] + x[3]) / 2f, rh / 2f, u * 0.5f, 0xFF0D2E73, mont7);
            scoreOne(cv, d, sc[1], 2, (x[2] + x[3]) / 2f, rh * 1.5f, u * 0.5f, 0xFF0D2E73, mont7);
        } else {
            words(cv, d.score, (x[2] + x[3]) / 2f, rh, u * 0.3f, x[3] - x[2], 0xFF0D2E73, mont7, 0);
        }
        kitRect(cv, kitOf(d, true), x[3], 0, x[4], rh);
        kitRect(cv, kitOf(d, false), x[3], rh, x[4], low);
    }

    /** Bundesliga: the clock over the league's player (in black on grey); each club's column in its colour, its code over its score. */
    private void bundesliga(Canvas cv, Data d, float[] x, float h, String[] sc) {
        float u = h / 2f, split = u * 0.62f;
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = solid(hk.body), ac = solid(ak.body);
        rect(cv, x[0], 0, x[1], split, 0xEB2C2C2C);
        clock(cv, d, x[0], 0, x[1], split, 0, INK, split * 0.68f, bsemi7);
        rect(cv, x[0], split, x[1], h, 0xFFE3E3E3);
        Bitmap dl = darkLogo(d), player = emblem(dl, E_MARK_WHITE);
        logoIn(cv, player, x[0], split, x[1], h, u * 0.14f, player != dl || isIcon(dl) ? black : null);
        kitRect(cv, hk, x[1], 0, x[2], h);
        kitRect(cv, ak, x[2], 0, x[3], h);
        rect(cv, x[1], h - u * 0.06f, x[2], h, darker(hc, 0.3f));
        rect(cv, x[2], h - u * 0.06f, x[3], h, darker(ac, 0.25f));
        nameShade(cv, hk, d, 1, 1, (x[1] + x[2]) / 2f, split / 2f, split * 0.66f, x[2] - x[1] - u * 0.2f, bsemi7, 0);
        nameShade(cv, ak, d, 2, -1, (x[2] + x[3]) / 2f, split / 2f, split * 0.66f, x[3] - x[2] - u * 0.2f, bsemi7, 0);
        name(cv, d, 1, 1, (x[1] + x[2]) / 2f, split / 2f, split * 0.66f, x[2] - x[1] - u * 0.2f, (kitInk(hk) & 0xFFFFFF) | 0xE6000000, bsemi7, 0);
        name(cv, d, 2, -1, (x[2] + x[3]) / 2f, split / 2f, split * 0.66f, x[3] - x[2] - u * 0.2f, (kitInk(ak) & 0xFFFFFF) | 0xE6000000, bsemi7, 0);
        float cy = split + (h - split) / 2f - u * 0.03f, size = (h - split) * 0.95f;
        if (sc != null) {
            kitShade(cv, hk, sc[0], (x[1] + x[2]) / 2f, cy, size, x[2] - x[1], bsemi7, 0);
            kitShade(cv, ak, sc[1], (x[2] + x[3]) / 2f, cy, size, x[3] - x[2], bsemi7, 0);
            scoreOne(cv, d, sc[0], 1, (x[1] + x[2]) / 2f, cy, size, kitInk(hk), bsemi7);
            scoreOne(cv, d, sc[1], 2, (x[2] + x[3]) / 2f, cy, size, kitInk(ak), bsemi7);
        } else {
            words(cv, d.score, (x[1] + x[3]) / 2f, cy, size * 0.45f, x[3] - x[1], kitInk(hk), bsemi7, 0);
        }
    }

    /** Ligue 1: the logo on a blue square over the clock on white; the clubs and scores on dark, each row's end in its colour. */
    private void ligue1(Canvas cv, Data d, float[] x, float h, String[] sc) {
        float u = h / 2f, rh = u * 0.7f, low = rh * 2f;
        vgrad(cv, x[0], 0, x[1], low, 0xFF2766FF, 0xFF1A50DD);
        logoIn(cv, emblem(darkLogo(d), E_MARK), x[0], 0, x[1], low, u * 0.24f, white);
        rect(cv, x[0], low, x[1], h, 0xFFF4F4F4);
        clock(cv, d, x[0], low, x[1], h, 0, 0xFF111111, (h - low) * 0.72f, mont7);
        rect(cv, x[1], 0, x[2], low, 0xF2222428);
        rect(cv, x[1] + u * 0.15f, rh - u * 0.008f, x[2] - u * 0.1f, rh + u * 0.008f, 0xFF3D4046);
        name(cv, d, 1, 1, x[1] + u * 0.22f, rh / 2f, u * 0.46f, x[2] - x[1] - u, INK, mont7, -1);
        name(cv, d, 2, 1, x[1] + u * 0.22f, rh * 1.5f, u * 0.46f, x[2] - x[1] - u, INK, mont7, -1);
        float sx = x[2] - u * 0.38f;
        if (sc != null) {
            scoreOne(cv, d, sc[0], 1, sx, rh / 2f, u * 0.48f, INK, mont7);
            scoreOne(cv, d, sc[1], 2, sx, rh * 1.5f, u * 0.48f, INK, mont7);
        } else {
            words(cv, d.score, sx, rh, u * 0.3f, u * 0.7f, INK, mont7, 0);
        }
        kitRect(cv, kitOf(d, true), x[3], 0, x[4], rh);
        kitRect(cv, kitOf(d, false), x[3], rh, x[4], low);
    }

    // ---- the retro boards --------------------------------------------------------------------------------------------

    /**
     * 2004: the silver and gold arrow with its navy inner arrow down its start, the clubs' names one above the other on
     * dark grey (in small capitals) with their scores in white boxes, the clock in a pale tab under them.
     */
    private void r2004(Canvas cv, Data d, float[] x, float u, float h, String[] sc) {
        float[] rows = {u * 0.2f, u * 0.68f, u * 0.74f, u * 1.22f};
        float nl = x[0] + u * 0.9f;
        for (int i = 0; i < 2; i++) {
            float t = rows[i * 2], b = rows[i * 2 + 1], cy = (t + b) / 2f;
            vgrad(cv, nl, t, x[2], b, 0xFF5E636A, 0xFF2B2E33);
            rect(cv, nl, t, x[2], t + u * 0.02f, 0x59FFFFFF);
            String name = i == 0 ? shortName(d.homeName, d.home) : shortName(d.awayName, d.away);
            // the side's red cards after its name, before its score (the name gives way for them)
            int n = redsOf(d, i + 1);
            float room = x[2] - x[1] - u * 0.2f, cap = capOf(u * 0.45f, bsemi7);
            float give = n > 0 ? Math.min(room * 0.7f, RedCards.cardW(cap) * 0.5f + RedCards.groupW(n, cap)) : 0f;
            float end = smallCaps(cv, name, x[1] + u * 0.1f, cy, u * 0.45f, room - give, INK, bsemi7);
            if (n > 0) redCards(cv, d, i + 1, end + RedCards.cardW(cap) * 0.5f, cy, cap, INK);
            rect(cv, x[2] + u * 0.04f, t, x[3], b, 0xFF2B2E33);
            vgrad(cv, x[2] + u * 0.07f, t + u * 0.03f, x[3] - u * 0.03f, b - u * 0.03f, 0xFFFFFFFF, 0xFFE2E4E8);
            if (sc != null) scoreOne(cv, d, sc[i], i + 1, (x[2] + x[3]) / 2f + u * 0.02f, cy, u * 0.475f, 0xFF111111, bsemi7);
        }
        if (sc == null) words(cv, d.score, (x[2] + x[3]) / 2f, (rows[0] + rows[3]) / 2f, u * 0.3f, x[3] - x[2], INK, bsemi7, 0);
        float cw = Math.max(u * 1.34f, tw(d.clock, u * 0.475f, bsemi7) + u * 0.5f), cl = x[0] + u * 0.85f, ct = u * 1.3f, cb = u * 1.84f;
        vgrad(cv, cl, ct, cl + cw, cb, d.stoppage ? RED : 0xFFF4F5F7, d.stoppage ? RED : 0xFFC8CCD2);
        words(cv, d.clock, cl + cw / 2f, (ct + cb) / 2f, u * 0.475f, cw - u * 0.2f, d.stoppage ? INK : 0xFF1E1E1E, bsemi7, 0);
        // The arrows over the names' start: silver and gold outside, navy inside.
        arrow(cv, x[0], h, 0f, u * 0.4f, u * 1.02f, u * 0.62f);
        fill.setShader(new LinearGradient(x[0], 0, x[0] + u * 1.02f, 0, new int[]{0xFFFFFFFF, 0xFFEAD9A6, 0xFFA3ABB7}, null, Shader.TileMode.CLAMP));
        cv.drawPath(path, fill);
        fill.setShader(null);
        arrow(cv, x[0], h, u * 0.42f, u * 0.66f, u * 1.28f, u * 1.04f);
        fill.setShader(lgradient(x[0] + u * 0.42f, 0, x[0] + u * 1.28f, 0, 0xFF1D2A69, 0xFF2F45A3));
        cv.drawPath(path, fill);
        fill.setShader(null);
    }

    /** An arrow pointing right down the board's height: its back's corners at a and b, its point at tip, its inner corner at in. */
    private void arrow(Canvas cv, float x0, float h, float a, float b, float tip, float in) {
        float t = h * 0.03f, bt = h * 0.97f, cy = h / 2f;
        path.reset();
        path.moveTo(x0 + a, t);
        path.lineTo(x0 + b, t);
        path.lineTo(x0 + tip, cy);
        path.lineTo(x0 + b, bt);
        path.lineTo(x0 + a, bt);
        path.lineTo(x0 + in, cy);
        path.close();
    }

    /**
     * 2008 (and 2012, light): the logo in its ball on a navy blade at its start; the clubs' names either side of the score,
     * set off by slanted stripes in their colours (2008: white names on navy, the end cut; 2012: navy names on silver, the
     * score in a red pill, swoops at both ends); the clock in its navy tab under the home name.
     */
    private void r2008(Canvas cv, Data d, float[] x, float u, String[] sc, boolean y2012) {
        float bt = u * R8_TOP, bb = bt + u, cy = (bt + bb) / 2f, right = x[x.length - 1];
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = solid(hk.body), ac = solid(ak.body);
        path.reset();
        path.moveTo(x[0] + u * 1.7f, bt);
        path.lineTo(right, bt);
        path.lineTo(right - u * 0.4f, bb);
        path.lineTo(x[0] + u * 1.7f, bb);
        path.close();
        if (y2012) {
            fill.setShader(new LinearGradient(0, bt, 0, bb, new int[]{0xFFFCFDFE, 0xFFE9ECF1, 0xFFC9CFD9}, null, Shader.TileMode.CLAMP));
        } else {
            fill.setShader(lgradient(0, bt, 0, bb, 0xFF28377A, 0xFF101A48));
        }
        cv.drawPath(path, fill);
        fill.setShader(null);
        int ink = y2012 ? 0xFF16245C : INK;
        // with its red cards, 2012's home name keeps clear of the swoop at its start
        float swoop = y2012 && d.homeReds > 0 ? u * 0.3f : 0f;
        reds(d, 1, 1);
        words(cv, shortName(d.homeName, d.home), (x[1] + x[2] + swoop) / 2f, cy, u * 0.775f, x[2] - x[1] - u * 0.3f - swoop, ink, bsemi7, 0);
        reds(d, 2, -1);
        words(cv, shortName(d.awayName, d.away), (x[5] + x[6]) / 2f, cy, u * 0.775f, x[6] - x[5] - u * 0.3f, ink, bsemi7, 0);
        slashes(cv, x[2] + u * 0.08f, bt, bb, hk, y2012);
        slashes(cv, x[4] + u * 0.04f, bt, bb, ak, y2012);
        r.set(x[3], bt + u * 0.1f, x[4], bb - u * 0.1f);
        fill.setShader(lgradient(0, r.top, 0, r.bottom, 0xFFD42A38, 0xFF931521));
        float rad = y2012 ? u * 0.16f : u * 0.03f;
        cv.drawRoundRect(r, rad, rad, fill);
        fill.setShader(null);
        float mid = (x[3] + x[4]) / 2f;
        if (sc != null) {
            float half = tw(sc[0] + "-", u * 0.868f, bsemi7) * 0.5f + u * 0.05f;
            scoreOne(cv, d, sc[0], 1, mid - half, cy, u * 0.868f, INK, bsemi7);
            words(cv, "-", mid, cy, u * 0.868f, 0, INK, bsemi7, 0);
            scoreOne(cv, d, sc[1], 2, mid + half, cy, u * 0.868f, INK, bsemi7);
        } else {
            words(cv, d.score, mid, cy, u * 0.62f, x[4] - x[3], INK, bsemi7, 0);
        }
        if (y2012) {
            // The red swoop at the names' start and the blue one at the end.
            swoop(cv, x[1] - u * 0.05f, bt, bb, 0xFFD42A38, 1);
            swoop(cv, right - u * 0.28f, bt, bb, 0xFF2E5FC9, -1);
        }
        // The blade and the ball with the logo (standing out of the row below it: left out while a goal animation covers
        // the row, Data.figuresAway).
        if (!d.figuresAway) blade(cv, d, x, u, bt, bb);
        else rect(cv, x[0], bt, x[0] + u * 1.95f, bb, 0xFF2D3E8F);   // its part of the row alone, under the animation
        // The clock's tab under the home name.
        float cw = Math.max(u * 1.9f, tw(d.clock, u * 0.775f, bsemi7) + u * 0.7f), cl = x[1] - u * 0.05f;
        r.set(cl, bb - u * 0.08f, cl + cw, bb + u * 0.78f);
        fill.setColor(d.stoppage ? RED : 0xFF16224F);
        cv.drawRoundRect(r, u * 0.3f, u * 0.3f, fill);
        rect(cv, cl, bb - u * 0.08f, cl + cw, bb + u * 0.2f, d.stoppage ? RED : 0xFF16224F);
        words(cv, d.clock, cl + cw / 2f, bb + u * 0.36f, u * 0.775f, cw - u * 0.3f, INK, bsemi7, 0);
    }

    /** The 2008 and 2012 boards' navy blade and the ball with the logo in it, at their start. */
    private void blade(Canvas cv, Data d, float[] x, float u, float bt, float bb) {
        path.reset();
        path.moveTo(x[0], bt);
        path.lineTo(x[0] + u * 1.95f, bt);
        path.lineTo(x[0] + u * 1.95f, bb + u * 0.6f);
        path.lineTo(x[0] + u * 0.95f, bb + u * 0.6f);
        path.close();
        fill.setShader(lgradient(x[0], 0, x[0] + u * 1.95f, 0, 0xFF2D3E8F, 0xFF121C4E));
        cv.drawPath(path, fill);
        fill.setShader(null);
        float bx = x[0] + u * 1.78f, by = (bt + bb + u * 0.6f) / 2f, br = u * 0.84f;
        fill.setShader(new android.graphics.RadialGradient(bx - br * 0.3f, by - br * 0.3f, br * 1.4f, new int[]{0xFFFFFFFF, 0xFFE3EDF8, 0xFF9DB8DF},
                null, Shader.TileMode.CLAMP));
        cv.drawCircle(bx, by, br, fill);
        fill.setShader(null);
        retroMark(cv, d, bx - br * 0.68f, by - br * 0.68f, bx + br * 0.68f, by + br * 0.68f, retroNavy);
    }

    /** Two slanted stripes (a club's kit, then white), leaning back as the 2008 board's did. */
    private void slashes(Canvas cv, float l, float t, float b, TilesBoard.Kit kit, boolean light) {
        float sl = (b - t) * 0.35f, sw = (b - t) * 0.12f, gap = (b - t) * 0.07f;
        for (int i = 0; i < 2; i++) {
            float a = l + i * (sw + gap);
            path.reset();
            path.moveTo(a, t);
            path.lineTo(a + sw, t);
            path.lineTo(a + sw + sl, b);
            path.lineTo(a + sl, b);
            path.close();
            fill.setColor(i == 0 ? solid(kit.body) : light ? 0xFF9AA6BC : 0xFFFFFFFF);
            cv.drawPath(path, fill);
            if (i == 0) kitOverPath(cv, kit, 0f);
        }
    }

    /** A curved swoop across the row's height (dir 1: bowing left, as at the 2012 board's start; -1: at its end). */
    private void swoop(Canvas cv, float x0, float t, float b, int colour, int dir) {
        float hgt = b - t, wdt = hgt * 0.28f;
        path.reset();
        path.moveTo(x0 + wdt * (dir > 0 ? 1.2f : 0f), t);
        path.quadTo(x0 - wdt * dir * 0.6f, (t + b) / 2f, x0 + wdt * (dir > 0 ? 1.2f : 0f), b);
        path.lineTo(x0 + wdt * (dir > 0 ? 1.7f : 0.5f), b);
        path.quadTo(x0 + wdt * dir * -0.05f, (t + b) / 2f, x0 + wdt * (dir > 0 ? 1.7f : 0.5f), t);
        path.close();
        fill.setColor(colour);
        cv.drawPath(path, fill);
    }

    /** 2016: the clubs' codes on purple either side of the score on green, the lion standing over it, the clock in white under it. */
    private void r2016(Canvas cv, Data d, float[] x, float u, String[] sc) {
        float bt = u * R16_TOP, bb = bt + u, cy = (bt + bb) / 2f, right = x[x.length - 1], edge = u * 0.06f;
        kitRect(cv, kitOf(d, true), x[0], bt, x[0] + edge, bb);
        rect(cv, x[0] + edge, bt, x[1], bb, 0xFFFFFFFF);
        rect(cv, x[1], bt, x[2], bb, 0xFF38003C);
        name(cv, d, 1, 1, (x[1] + x[2]) / 2f, cy, u * 0.78f, x[2] - x[1] - u * 0.3f, INK, rubik6, 0);
        rect(cv, x[2], bt, x[3], bb, 0xFF00FF85);
        float mid = (x[2] + x[3]) / 2f;
        if (sc != null) {
            float half = tw(sc[0] + "-", u * 0.84f, rubik6) * 0.5f + u * 0.04f;
            scoreOne(cv, d, sc[0], 1, mid - half, cy, u * 0.84f, 0xFF136B36, rubik6);
            words(cv, "-", mid, cy, u * 0.84f, 0, 0xFF136B36, rubik6, 0);
            scoreOne(cv, d, sc[1], 2, mid + half, cy, u * 0.84f, 0xFF136B36, rubik6);
        } else {
            words(cv, d.score, mid, cy, u * 0.63f, x[3] - x[2], 0xFF136B36, rubik6, 0);
        }
        rect(cv, x[3], bt, x[4], bb, 0xFF38003C);
        name(cv, d, 2, -1, (x[3] + x[4]) / 2f, cy, u * 0.78f, x[4] - x[3] - u * 0.3f, INK, rubik6, 0);
        rect(cv, x[4], bt, right - edge, bb, 0xFFFFFFFF);
        kitRect(cv, kitOf(d, false), right - edge, bt, right, bb);
        retroMark(cv, d, x[2], 0, x[3], bt + u * 0.04f, retroPurple);
        rect(cv, x[2], bb, x[3], bb + u * 0.6f, d.stoppage ? RED : 0xFFFFFFFF);
        words(cv, d.clock, mid, bb + u * 0.3f, u * 0.66f, x[3] - x[2] - u * 0.3f, d.stoppage ? INK : 0xFF1A1A1A, rubik6, 0);
    }

    // ---- the Scoreboard Lab's looks ---------------------------------------------------------------------------------

    /**
     * Floodlight: a crisp white row, each club's code underlined in its colour, the score in white on near black between
     * them; the clock and the competition (in yellow) in a slim dark tab tucked under the row's start.
     */
    private void floodlight(Canvas cv, Data d, float[] x, float u, String[] sc) {
        float rowR = x[3], rad = u * 0.11f;
        softShadow(cv, x[0], u, rowR, u * 0.22f);
        r.set(x[0], 0, rowR, u);
        fill.setShader(null);
        fill.setColor(FLOOD);
        cv.drawRoundRect(r, rad, rad, fill);
        rect(cv, x[1], 0, x[2], u, LAB_DARK);
        for (int side = 0; side < 2; side++) {
            float l = side == 0 ? x[0] : x[2], rr = side == 0 ? x[1] : x[3], cw = rr - l;
            lname(cv, d, side + 1, side == 0 ? 1 : -1, (l + rr) / 2f, u * 0.48f, u * 0.44f, cw - u * 0.3f, FLOOD_INK, outfit, 0, W800, 0.04f);
            kitRect(cv, kitOf(d, side == 0), l + cw * 0.18f, u - u * 0.085f, rr - cw * 0.18f, u);
        }
        digits(cv, d, sc, x[1], x[2], u / 2f, u * 0.44f, INK, outfit, W800, 0.04f, "–", 0.7f);
        // The tab under the row's start: the clock, then the competition in yellow.
        String cp = compShort(d.comp), clock = d.clock == null ? "" : d.clock;
        float tt = u * 1.08f, tb = u * 1.6f, pad = u * 0.28f;
        float cw = clock.isEmpty() ? 0f : lw(clockSample(d), u * 0.36f, mono, W760, 0f);
        float pw = cp.isEmpty() ? 0f : lw(cp, u * 0.3f, outfit, W600, 0.1f);
        if (cw <= 0f && pw <= 0f) return;
        float tabW = pad * 2f + cw + (cw > 0f && pw > 0f ? u * 0.22f : 0f) + pw;
        r.set(x[0], tt, Math.min(x[x.length - 1], x[0] + tabW), tb);
        fill.setColor(d.stoppage ? RED : 0xD1080A10);
        cv.drawRoundRect(r, rad, rad, fill);
        float cy = (tt + tb) / 2f, at = x[0] + pad;
        if (cw > 0f) {
            lwords(cv, clock, at, cy, u * 0.36f, cw * 1.05f, INK, mono, -1, W760, 0f);
            at += cw + u * 0.22f;
        }
        if (pw > 0f) lwords(cv, cp, at, cy, u * 0.3f, 0, d.stoppage ? INK : YELLOW, outfit, -1, W600, 0.1f);
    }

    /** Floodlight's tab under the row, as wide as its clock and competition need. */
    private float floodTab(Data d, float u) {
        String cp = compShort(d.comp);
        boolean clock = d.clock != null && !d.clock.isEmpty();
        float cw = clock ? lw(clockSample(d), u * 0.36f, mono, W760, 0f) : 0f, pw = cp.isEmpty() ? 0f : lw(cp, u * 0.3f, outfit, W600, 0.1f);
        return cw <= 0f && pw <= 0f ? 0f : u * 0.56f + cw + (cw > 0f && pw > 0f ? u * 0.22f : 0f) + pw;
    }

    /**
     * Split kit: the board in two halves of the clubs' colours, cut on an angle where they meet, each club's code with its
     * score beside the cut; the clock on near black at the end.
     */
    private void splitKit(Canvas cv, Data d, float[] x, float u, String[] sc) {
        float cut = u * 0.35f, rad = u * 0.15f, cy = u / 2f, num = numW(d, u * 0.55f);
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = solid(hk.body), ac = solid(ak.body);
        path.reset();
        path.moveTo(x[0] + rad, 0);
        path.lineTo(x[1], 0);
        path.lineTo(x[1] - cut, u);
        path.lineTo(x[0] + rad, u);
        path.quadTo(x[0], u, x[0], u - rad);
        path.lineTo(x[0], rad);
        path.quadTo(x[0], 0, x[0] + rad, 0);
        path.close();
        fillPath(cv, hc, 0, u);
        kitOverPath(cv, hk, 0f);
        path.reset();
        path.moveTo(x[1], 0);
        path.lineTo(x[2], 0);
        path.lineTo(x[2], u);
        path.lineTo(x[1] - cut, u);
        path.close();
        fillPath(cv, ac, 0, u);
        kitOverPath(cv, ak, 0f);
        block(cv, x[2], 0, x[3], u, d.stoppage ? RED : LAB_DARK, rad, false, true);
        int hi = kitInk(hk), ai = kitInk(ak);
        float hn = x[1] - u * 0.7f - num / 2f, an = x[1] + u * 0.4f + num / 2f;
        nameShade(cv, hk, d, 1, 1, x[0] + u * 0.5f, cy, u * 0.42f, hn - num / 2f - x[0] - u * 0.7f, outfit, -1);
        nameShade(cv, ak, d, 2, -1, x[2] - u * 0.5f, cy, u * 0.42f, x[2] - u * 0.7f - (an + num / 2f), outfit, 1);
        if (sc != null) {
            kitShade(cv, hk, sc[0], hn, cy, u * 0.55f, num * 2f, outfit, 0);
            kitShade(cv, ak, sc[1], an, cy, u * 0.55f, num * 2f, outfit, 0);
        }
        lname(cv, d, 1, 1, x[0] + u * 0.5f, cy, u * 0.42f, hn - num / 2f - x[0] - u * 0.7f, hi, outfit, -1, W800, 0.04f);
        lname(cv, d, 2, -1, x[2] - u * 0.5f, cy, u * 0.42f, x[2] - u * 0.7f - (an + num / 2f), ai, outfit, 1, W800, 0.04f);
        if (sc != null) {
            wght = W800;
            scoreOne(cv, d, sc[0], 1, hn, cy, u * 0.55f, hi, outfit);
            scoreOne(cv, d, sc[1], 2, an, cy, u * 0.55f, ai, outfit);
            wght = W760;
        }
        lwords(cv, splitClock(d, false), (x[2] + x[3]) / 2f, cy, u * 0.36f, x[3] - x[2] - u * 0.3f, INK, mono, 0, W760, 0f);
    }

    /** Split kit's and Duo's clock: the game's clock, or before kick-off its time (the score's place has it). */
    static String splitClock(Data d, boolean sample) {
        String c = d.clock == null ? "" : d.clock;
        if (c.isEmpty() && scores(d.score) == null && d.score != null) c = d.score;
        if (sample && d.preOn) return PreKick.KICK;
        return sample && c.length() <= 5 ? "88:88" : c;
    }

    private static String duoClock(Data d, boolean sample) {
        return splitClock(d, sample);
    }

    /** Ticker: one slim line, the competition first on the family's violet to coral, the score on white, the minute last. */
    private void ticker(Canvas cv, Data d, float[] x, float u, String[] sc) {
        float right = x[5], rad = u * 0.1f, cy = u / 2f;
        r.set(x[0], 0, right, u);
        fill.setShader(null);
        fill.setColor(0xDB080A10);
        cv.drawRoundRect(r, rad, rad, fill);
        fill.setShader(lgradient(x[0], 0, x[1], 0, VIOLET, CORAL));
        r.set(x[0], 0, x[1], u);
        cv.drawRoundRect(r, rad, rad, fill);
        cv.drawRect(Math.max(x[0], x[1] - rad), 0, x[1], u, fill);
        fill.setShader(null);
        String cp = compShort(d.comp);
        if (!cp.isEmpty()) {
            lwords(cv, cp, (x[0] + x[1]) / 2f, cy, u * 0.5f, x[1] - x[0] - u * 0.3f, INK, outfit, 0, W800, 0.06f);
        } else {
            float s = u * 0.56f;
            mark(cv, (x[0] + x[1]) / 2f - s / 2f, cy - s / 2f, s, INK, 0xFF8C3FB0);
        }
        lname(cv, d, 1, 1, (x[1] + x[2]) / 2f, cy, u * 0.5f, x[2] - x[1] - u * 0.3f, INK, outfit, 0, W760, 0.06f);
        rect(cv, x[2], 0, x[3], u, 0xFFFFFFFF);
        digits(cv, d, sc, x[2], x[3], cy, u * 0.5f, LAB_DARK, outfit, W800, 0.06f, "–", 1f);
        lname(cv, d, 2, -1, (x[3] + x[4]) / 2f, cy, u * 0.5f, x[4] - x[3] - u * 0.3f, INK, outfit, 0, W760, 0.06f);
        if (d.stoppage) block(cv, x[4], 0, right, u, RED, rad, false, true);
        lwords(cv, minuteMark(d.clock), (x[4] + right) / 2f, cy, u * 0.46f, right - x[4] - u * 0.3f, d.stoppage ? INK : 0xFFCFD5E4,
                mono, 0, W760, 0f);
    }

    /** Duo pills: each side a dark pill of its own, its score on a disc in its colour; the clock on a white pill between them. */
    private void duo(Canvas cv, Data d, float[] x, float u, String[] sc) {
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        int hc = solid(hk.body), ac = solid(ak.body);
        float disc = u * 0.78f, cy = u / 2f;
        for (int side = 0; side < 2; side++) {
            float l = side == 0 ? x[0] : x[4], rr = side == 0 ? x[1] : x[5];
            r.set(l, 0, rr, u);
            fill.setShader(null);
            fill.setColor(0xD1080A10);
            cv.drawRoundRect(r, u / 2f, u / 2f, fill);
            // At half time the discs turn over: white, the figures dark (in place of the small blocks other looks have).
            boolean face = d.htFace;
            int colour = face ? FLOOD : side == 0 ? hc : ac;
            float dcx = side == 0 ? rr - u * 0.11f - disc / 2f : l + u * 0.11f + disc / 2f;
            fill.setColor(colour);
            cv.drawCircle(dcx, cy, disc / 2f, fill);
            TilesBoard.Kit kit = side == 0 ? hk : ak;
            if (!face) {
                path.reset();
                path.addCircle(dcx, cy, disc / 2f, Path.Direction.CW);
                kitOverPath(cv, kit, 0f);
            }
            if (side == 0) {
                lname(cv, d, 1, 1, l + u * 0.35f, cy, u * 0.4f, dcx - disc / 2f - l - u * 0.5f, INK, outfit, -1, W760, 0.04f);
            } else {
                lname(cv, d, 2, -1, rr - u * 0.35f, cy, u * 0.4f, rr - u * 0.5f - (dcx + disc / 2f), INK, outfit, 1, W760, 0.04f);
            }
            if (sc != null) {
                wght = W800;
                d.htFace = false;
                if (!face) kitShade(cv, kit, sc[side], dcx, cy, u * 0.44f, disc, outfit, 0);
                scoreOne(cv, d, sc[side], side + 1, dcx, cy, u * 0.44f, face ? LAB_DARK : kitInk(kit), outfit);
                d.htFace = face;
                wght = W760;
            }
        }
        float ch = u * 0.76f, ct = (u - ch) / 2f;
        r.set(x[2], ct, x[3], ct + ch);
        fill.setColor(d.stoppage ? RED : 0xFFFFFFFF);
        cv.drawRoundRect(r, ch / 2f, ch / 2f, fill);
        lwords(cv, duoClock(d, false), (x[2] + x[3]) / 2f, cy, u * 0.36f, x[3] - x[2] - u * 0.3f, d.stoppage ? INK : LAB_DARK, mono, 0, W760, 0f);
    }

    /** Stadium LED: amber figures glowing on black under a fine dot matrix, the score bigger, the minute in red-orange. */
    private void led(Canvas cv, Data d, float[] x, float u, String[] sc) {
        float right = x[4], rad = u * 0.13f, edge = Math.max(1f, u * 0.045f), cy = u / 2f, gap = u * 0.3f, pad = u * 0.26f;
        r.set(x[0], 0, right, u);
        fill.setShader(null);
        fill.setColor(0xFF1A1A1A);
        cv.drawRoundRect(r, rad, rad, fill);
        r.set(x[0] + edge, edge, right - edge, u - edge);
        fill.setColor(0xFF050505);
        cv.drawRoundRect(r, rad - edge, rad - edge, fill);
        if (d.stoppage) rect(cv, x[3] + gap / 4f, edge * 2f, right - edge * 2f, u - edge * 2f, 0xFF3A0B06);
        text.setShadowLayer(u * 0.14f, 0, 0, 0xE6FFB21E);
        lname(cv, d, 1, 1, (x[0] + pad + x[1] - gap / 2f) / 2f, cy, u * 0.44f, d.homeReds > 0 ? x[1] - gap / 2f - x[0] - pad : 0, AMBER, mono, 0, W760, 0.12f);
        // Half time on a ground's screen: the figures lit amber blocks, dark in them.
        faceGround = AMBER;
        faceInk = 0xFF050505;
        digits(cv, d, sc, x[1] + gap / 2f, x[2] - gap / 2f, cy, u * 0.62f, AMBER, mono, W760, 0.12f, "-", 1f);
        faceGround = 0;
        faceInk = 0;
        lname(cv, d, 2, -1, (x[2] + gap / 2f + x[3] - gap / 2f) / 2f, cy, u * 0.44f, d.awayReds > 0 ? x[3] - x[2] - gap : 0, AMBER, mono, 0, W760, 0.12f);
        text.setShadowLayer(u * 0.14f, 0, 0, 0xE6FF5A3C);
        lwords(cv, minuteMark(d.clock), (x[3] + gap / 2f + right - pad) / 2f, cy, u * 0.44f, right - x[3] - pad, LED_RED, mono, 0, W760, 0.12f);
        text.clearShadowLayer();
        dotMatrix(cv, x[0], 0, right, u, u, rad);
    }

    // ---- Tiles ------------------------------------------------------------------------------------------------------

    /** The room either side for the tiles' shadow, in rows. */
    private static final float TILES_PAD = TilesBoard.PAD;
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);

    {
        rim.setStyle(Paint.Style.STROKE);
    }

    /**
     * Tiles' gradients are vertical and the same every frame (the tiles sit at the board's top, the panel at its own rows), so each is
     * made once and kept (a few dozen at most, cleared when a board of another size or colours fills it), never built in onDraw.
     */
    private final long[] shadeKeys = new long[64];
    private final LinearGradient[] shades = new LinearGradient[64];
    private int shadeCount;

    private LinearGradient vgradient(float y0, float y1, int c0, int c1) {
        return lgradient(0f, y0, 0f, y1, c0, c1);
    }

    /**
     * A two-colour gradient from (x0, y0) to (x1, y1), made once and kept with the others (the looks' blocks lit from their
     * top, their soft shadows, their bands): the board is drawn again each second for its clock, and every frame while a
     * goal moves, each time with the same ones.
     */
    LinearGradient lgradient(float x0, float y0, float x1, float y1, int c0, int c1) {
        long key = (((((long) Float.floatToIntBits(x0) * 31L + Float.floatToIntBits(y0)) * 31L + Float.floatToIntBits(x1)) * 31L
                + Float.floatToIntBits(y1)) * 1000003L + c0 * 7919L + c1) | 1L;
        for (int i = 0; i < shadeCount; i++) {
            if (shadeKeys[i] == key && shadeAt[i * 4] == x0 && shadeAt[i * 4 + 1] == y0 && shadeAt[i * 4 + 2] == x1 && shadeAt[i * 4 + 3] == y1
                    && shadeInk[i * 2] == c0 && shadeInk[i * 2 + 1] == c1) return shades[i];
        }
        if (shadeCount == shadeKeys.length) shadeCount = 0;
        LinearGradient g = new LinearGradient(x0, y0, x1, y1, c0, c1, Shader.TileMode.CLAMP);
        shadeKeys[shadeCount] = key;
        shadeAt[shadeCount * 4] = x0;
        shadeAt[shadeCount * 4 + 1] = y0;
        shadeAt[shadeCount * 4 + 2] = x1;
        shadeAt[shadeCount * 4 + 3] = y1;
        shadeInk[shadeCount * 2] = c0;
        shadeInk[shadeCount * 2 + 1] = c1;
        shades[shadeCount++] = g;
        return g;
    }

    /** Each kept gradient's ends and colours (lgradient): a key alike is never taken for another. */
    private final float[] shadeAt = new float[64 * 4];
    private final int[] shadeInk = new int[64 * 2];

    private static final float[] PANEL_STOPS = {0f, 0.45f, 1f};
    private LinearGradient panelShade;
    private android.graphics.RadialGradient discShade;
    private int panelShadeColour, discShadeColour;
    private float panelShadeTop = -1, panelShadeFoot = -1, discShadeR = -1;

    /** The panel's three-stop gradient for a colour, kept while the colour and rows are the same. */
    private LinearGradient panelGradient(int colour, float top, float foot) {
        if (panelShade == null || panelShadeColour != colour || panelShadeTop != top || panelShadeFoot != foot) {
            panelShade = new LinearGradient(0, top, 0, foot, new int[]{lighter(colour, 0.12f), colour, darker(colour, 0.2f)}, PANEL_STOPS, Shader.TileMode.CLAMP);
            panelShadeColour = colour;
            panelShadeTop = top;
            panelShadeFoot = foot;
        }
        return panelShade;
    }

    /** The crest's soft disc about the origin (drawn translated to the tile's middle), kept while its colour and size are the same. */
    private android.graphics.RadialGradient crestDisc(int disc, float radius) {
        if (discShade == null || discShadeColour != disc || discShadeR != radius) {
            discShade = new android.graphics.RadialGradient(0, 0, radius, new int[]{disc, disc, disc & 0xFFFFFF}, PANEL_STOPS_DISC, Shader.TileMode.CLAMP);
            discShadeColour = disc;
            discShadeR = radius;
        }
        return discShade;
    }

    private static final float[] PANEL_STOPS_DISC = {0f, 0.62f, 1f};

    /** Words' widths at Tiles' own weight, measured once each (a few words and sizes at most): no text measuring in onDraw. */
    private final String[] memoWords = new String[16];
    private final float[] memoSizes = new float[16], memoWidths = new float[16];
    private int memoCount;

    float lwm(String s, float size, float em) {
        if (s == null) return 0f;
        for (int i = 0; i < memoCount; i++) if (memoSizes[i] == size + em * 1000f && memoWords[i].equals(s)) return memoWidths[i];
        float w = lw(s, size, outfit, W800, em);
        if (memoCount == memoWords.length) memoCount = 0;
        memoWords[memoCount] = s;
        memoSizes[memoCount] = size + em * 1000f;
        memoWidths[memoCount++] = w;
        return w;
    }

    /** The widest of a score's figures at size (at least a nought's), measured once. */
    float numWm(Data d, float size) {
        String[] sc = scores(d.score);
        float w = lwm("0", size, 0f);
        if (sc != null) w = Math.max(w, Math.max(lwm(sc[0], size, 0f), lwm(sc[1], size, 0f)));
        return w;
    }

    private String panelScore, panelClock;
    private float panelU = -1, panelW;

    /** The middle panel's width in a row u high: its score and its clock with room round them (measured once for these words). */
    private float tilesPanel(Data d, float u) {
        String clk = clockSample(d);
        if (panelScore != null && panelU == u && panelScore.equals(d.score == null ? "" : d.score) && panelClock.equals(clk)) return panelW;
        panelW = tilesPanelMeasured(d, u);
        panelU = u;
        panelScore = d.score == null ? "" : d.score;
        panelClock = clk;
        return panelW;
    }

    private float tilesPanelMeasured(Data d, float u) {
        float size = u * 0.46f, num = numW(d, size), dash = lw("–", size, outfit, W800, 0f);
        float score = dash + num * 2f + size * 0.7f;
        float clock = lw(clockSample(d), u * 0.27f, outfit, W800, 0.02f);
        // never narrower than the Card look's width for the same height: the panel takes what the tiles leave
        float cardMin = (TilesBoard.CARD_WIDTH - 2f * TILES_PAD - 2f) * u;
        return Math.max(cardMin, Math.max(u * 1.9f, Math.max(score, clock) + u * 0.8f));
    }

    /**
     * Tiles: two rounded tiles, each its club's crest on the kit it wears in this game (body, and its stripes, hoops, halves
     * or sash), with a soft gloss and a drop shadow; between them a panel in the competition's colour with its logo faint
     * behind the score, the clock under it. Coming in (Data.pop): both tiles pop at the middle, slide apart, the panel
     * grows out from behind them, then the score and the clock fade and rise into it; going out is the reverse.
     */
    private void tiles(Canvas cv, Data d, float[] x, float u, String[] sc) {
        TilesBoard.Phase ph = TilesBoard.phase(d.pop, d.popClosing, d.popLite);
        float h = u * TilesBoard.TALL, cx = (x[1] + x[4]) / 2f;
        if (ph.alpha <= 0.01f || ph.tiles <= 0.01f && ph.slide <= 0f) return;
        int saved = cv.save();
        // going out, once the tiles have met the whole board fades (its scale stays 1)
        if (ph.alpha < 1f) cv.saveLayerAlpha(0, 0, x[5], h, Math.round(255 * ph.alpha));
        int panelColour = TilesBoard.compColour(TilesBoard.compOf(d.compKind, d.comp));
        float top = u * TilesBoard.PANEL_TOP, foot = u * TilesBoard.PANEL_FOOT;
        // The minutes added: a small rounded tab dropping out from under the middle panel (under it in the drawing), in the
        // competition's colour with its ink, there from when they are announced until half time or full time.
        if (d.added != null && !d.added.isEmpty() && ph.clock > 0.01f && d.addedSlide > 0.01f) addedTab(cv, d, cx, foot, u, panelColour, ph.clock, d.addedSlide, x[3] - (x[1] + u), x[3] + u - x[1]);
        float lLeft = cx - u + (x[1] - (cx - u)) * ph.slide, rLeft = cx + (x[3] - cx) * ph.slide;
        // The panel grows out from behind the tiles, to the gap between them.
        float from = lLeft + u * 0.5f, to = rLeft + u * 0.5f;
        if (to - from > 1f) {
            cv.save();
            cv.clipRect(from, 0, to, h);
            panel(cv, d, x[2] - u * 0.5f, x[3] + u * 0.5f, cx, top, foot, panelColour, u, sc, ph);
            cv.restore();
        }
        TilesBoard.Kit hk = kitOf(d, true), ak = kitOf(d, false);
        float lit = d.glowSide == 1 ? Math.max(0f, Math.min(1f, d.glow)) : 0f, lit2 = d.glowSide == 2 ? Math.max(0f, Math.min(1f, d.glow)) : 0f;
        tile(cv, lLeft, 0, u, ph.tiles * (1f + 0.05f * lit), hk, d.homeCrest, d.home, d, 1);
        tile(cv, rLeft, 0, u, ph.tiles * (1f + 0.05f * lit2), ak, d.awayCrest, d.away, d, 2);
        cv.restoreToCount(saved);
    }

    /** The panel between the tiles, l to rr across (under the tiles' edges), its score and clock about cx. */
    private void panel(Canvas cv, Data d, float l, float rr, float cx, float top, float foot, int colour, float u, String[] sc,
            TilesBoard.Phase ph) {
        // flat: the competition's colour, solid
        fill.setShader(null);
        fill.setColor(0xFF000000 | colour);
        cv.drawRect(l, top, rr, foot, fill);
        // The competition's logo mark alone (its icon, never its name in words): centred behind the score and the clock, about
        // 88 % of the panel's height, at a fifth of its strength; none where the artwork has no icon of its own to show.
        float hh = (foot - top) * TilesBoard.MARK_HEIGHT;
        compMark(cv, d, cx, (top + foot) / 2f, hh, (rr - l) * 0.5f, TilesBoard.watermark(colour));
        float span = foot - top, size = u * 0.46f;
        TextInk.Pick sInk = TilesBoard.scoreInk(colour), cInk = TilesBoard.clockInk(colour);
        // The score, then the clock under it, each fading in as it rises into place.
        if (ph.score > 0.01f && !d.figuresAway) {
            int c = faded(sInk.ink, ph.score);
            float cy = top + span * 0.37f ;
            if (sc != null) {
                wght = W800;
                float num = numWm(d, size), dash = lwm("–", size, 0f), half = dash / 2f + size * 0.3f + num / 2f;
                shade(cv, sInk.scrim, cx, cy, half * 2f + num + size * 0.5f, size * 1.08f, ph.score);
                words(cv, "–", cx, cy, size * 0.9f, 0, faded(sInk.ink, ph.score), outfit, 0);
                scoreOne(cv, d, sc[0], 1, cx - half, cy, size, c, outfit);
                scoreOne(cv, d, sc[1], 2, cx + half, cy, size, c, outfit);
                wght = W760;
            } else {
                String when = splitClock(d, false);
                shade(cv, sInk.scrim, cx, cy, lwm(when, size * 0.8f, 0.02f) + size * 0.5f, size * 0.95f, ph.score);
                lwords(cv, when, cx, cy, size * 0.8f, rr - l - u * 1.2f, c, outfit, 0, W800, 0.02f);
            }
        }
        if (ph.clock > 0.01f && sc != null) {
            String clock = splitClock(d, false);
            if (!clock.isEmpty()) {
                float cs = u * 0.27f, cy = top + span * 0.8f ;
                int c = faded(d.stoppage ? INK : cInk.ink, ph.clock);
                if (d.stoppage) {
                    float w2 = lwm(clock, cs, 0.02f) + cs * 0.9f;
                    r.set(cx - w2 / 2f, cy - cs * 0.78f, cx + w2 / 2f, cy + cs * 0.78f);
                    fill.setColor(faded(RED, ph.clock));
                    cv.drawRoundRect(r, cs * 0.3f, cs * 0.3f, fill);
                }
                else shade(cv, cInk.scrim, cx, cy, lwm(clock, cs, 0.02f) + cs * 0.9f, cs * 1.4f, ph.clock);
                lwords(cv, clock, cx, cy, cs, 0, c, outfit, 0, W800, 0.02f);
            }
        }
    }

    /**
     * The icon of a wordmark logo: its pieces (connected parts of the picture) grouped where their boxes touch, then the
     * largest group that is tall (most of the logo's height) and not wide (a ball, a shield, a trophy, a lion: never a word),
     * alone, in its place; null where there is none.
     */
    static Bitmap iconCut(Bitmap b) {
        try {
            Bitmap src = b;
            float k = Math.min(1f, 1200f / Math.max(b.getWidth(), b.getHeight()));
            if (k < 1f) src = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            if (src.getConfig() == Bitmap.Config.HARDWARE) src = src.copy(Bitmap.Config.ARGB_8888, false);
            int w = src.getWidth(), h = src.getHeight();
            int[] px = new int[w * h];
            src.getPixels(px, 0, w, 0, 0, w, h);
            if (src != b) src.recycle();
            int[] bb = iconBox(px, w, h);
            if (bb == null) return null;
            int cw = bb[2] - bb[0], ch = bb[3] - bb[1];
            int[] part = new int[cw * ch];
            for (int y = 0; y < ch; y++) System.arraycopy(px, (bb[1] + y) * w + bb[0], part, y * cw, cw);
            return Bitmap.createBitmap(part, cw, ch, Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** Pure: the box {left, top, right, bottom (past)} of a picture's icon (see iconCut), or null. */
    static int[] iconBox(int[] px, int w, int h) {
        if (px == null || w <= 0 || h <= 0 || px.length < w * h) return null;
        int[] label = new int[w * h];
        int[] stack = new int[w * h];
        java.util.ArrayList<int[]> boxes = new java.util.ArrayList<>();   // {l, t, r, b (inclusive), pixels}
        for (int i = 0; i < w * h; i++) {
            if ((px[i] >>> 24) <= 40 || label[i] != 0) continue;
            int id = boxes.size() + 1, sp = 0, n = 0, l = w, t = h, r = -1, bt = -1;
            stack[sp++] = i;
            label[i] = id;
            while (sp > 0) {
                int p = stack[--sp], x = p % w, y = p / w;
                n++;
                if (x < l) l = x;
                if (x > r) r = x;
                if (y < t) t = y;
                if (y > bt) bt = y;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                        int q = ny * w + nx;
                        if ((px[q] >>> 24) > 40 && label[q] == 0) {
                            label[q] = id;
                            stack[sp++] = q;
                        }
                    }
                }
            }
            if (n >= 3) boxes.add(new int[]{l, t, r, bt, n});
        }
        if (boxes.isEmpty()) return null;
        int top = h, foot = -1;
        for (int[] q : boxes) {
            top = Math.min(top, q[1]);
            foot = Math.max(foot, q[3]);
        }
        int total = foot - top + 1, near = Math.max(2, Math.round(total * 0.04f));
        // group the pieces whose boxes touch (a little apart counts: the dots of a ball, the parts of a trophy)
        boolean merged = true;
        while (merged) {
            merged = false;
            for (int i = 0; i < boxes.size() && !merged; i++) {
                for (int j = i + 1; j < boxes.size(); j++) {
                    int[] p = boxes.get(i), q = boxes.get(j);
                    if (p[0] - near <= q[2] && q[0] - near <= p[2] && p[1] - near <= q[3] && q[1] - near <= p[3]) {
                        p[0] = Math.min(p[0], q[0]);
                        p[1] = Math.min(p[1], q[1]);
                        p[2] = Math.max(p[2], q[2]);
                        p[3] = Math.max(p[3], q[3]);
                        p[4] += q[4];
                        boxes.remove(j);
                        merged = true;
                        break;
                    }
                }
            }
        }
        int left = w, right = -1;
        for (int[] q : boxes) {
            left = Math.min(left, q[0]);
            right = Math.max(right, q[2]);
        }
        int[] best = null;
        for (int[] q : boxes) {
            float cw = q[2] - q[0] + 1, ch = q[3] - q[1] + 1, aspect = cw / ch;
            // an icon stands at one end of its wordmark
            if (ch < total * 0.9f || aspect < 0.12f || aspect >= TilesBoard.ICON_ASPECT || q[0] != left && q[2] != right) continue;
            if (best == null || q[4] > best[4]) best = q;
        }
        if (best == null) return dominant(boxes, total);
        // it must stand out from the rest: a word's letters are all of one height, and none of them is an icon
        for (int[] q : boxes) {
            if (q != best && q[3] - q[1] + 1 > total * 0.9f) return null;
        }
        return new int[]{best[0], best[1], best[2] + 1, best[3] + 1};
    }

    /**
     * The icon of a logo that is not a wordmark with its icon at one end (a lion over its name, a ball over its words): the piece
     * holding most of the picture (at least half of it), tall enough and not wide; everything else (the name's letters) left out.
     */
    private static int[] dominant(java.util.List<int[]> boxes, int total) {
        long all = 0;
        for (int[] q : boxes) all += q[4];
        int[] best = null;
        for (int[] q : boxes) if (best == null || q[4] > best[4]) best = q;
        if (best == null || best[4] < all * 0.5f) return null;
        float cw = best[2] - best[0] + 1, ch = best[3] - best[1] + 1, aspect = cw / ch;
        if (ch < total * 0.45f || aspect < 0.3f || aspect >= TilesBoard.ICON_ASPECT) return null;
        return new int[]{best[0], best[1], best[2] + 1, best[3] + 1};
    }

    /** The look being drawn or measured (draw, segs): whether the game is that look's own competition's. */
    private Kind drawing;

    /**
     * Pure: whether a competition's own look (k) is drawn for a game of its own competition (slug, name), or of one with no
     * icon rule (its logo as ever then); on another competition's game the look shows that one's icon.
     */
    static boolean ownLook(Kind k, String slug, String name) {
        Kind g = forGame(slug, name);
        if (g == k || k == Kind.PL_US && g == Kind.PL) return true;
        return CompIcons.rule(slug, name) == null;
    }

    /** The logo for dark grounds as a competition's own look takes it: its own, else the game's competition's icon (CompIcons). */
    private Bitmap darkLogo(Data d) {
        if (d.logo == null || ownLook(drawing, d.compSlug, d.comp)) return d.logo;
        CompIcons.Icon ic = CompIcons.icon(d.logo, d.logoLight, d.compSlug, d.comp);
        if (ic == null) return null;
        Bitmap b = ic.solidWhite();
        iconMarks.put(b, Boolean.TRUE);
        return b;
    }

    /** The icons darkLogo and onLight hand the looks: drawn as they are, never cut again for the look's own logo. */
    private final java.util.WeakHashMap<Bitmap, Boolean> iconMarks = new java.util.WeakHashMap<>();

    private boolean isIcon(Bitmap b) {
        return b != null && iconMarks.containsKey(b);
    }

    /** onLight's icons in a look's ink, made once: {ink, bitmap} by the icon they were made from. */
    private final java.util.WeakHashMap<Bitmap, Object[]> inked = new java.util.WeakHashMap<>();

    /**
     * The logo on a look's light ground: on its own competition's game its logo for light grounds (else its logo) as ever;
     * on another's that one's icon alone (CompIcons: never its name), a white icon in the look's ink (made once).
     */
    private Bitmap onLight(Data d, int ink) {
        if (ownLook(drawing, d.compSlug, d.comp)) return d.logoLight != null ? d.logoLight : d.logo;
        if (d.logo == null) return null;
        CompIcons.Icon ic = CompIcons.icon(d.logo, d.logoLight, d.compSlug, d.comp);
        if (ic == null) return null;
        if (!ic.white) {
            iconMarks.put(ic.bitmap, Boolean.TRUE);
            return ic.bitmap;
        }
        Object[] got = inked.get(ic.bitmap);
        if (got == null || (Integer) got[0] != ink || ((Bitmap) got[1]).isRecycled()) {
            Bitmap b = Bitmap.createBitmap(ic.bitmap.getWidth(), ic.bitmap.getHeight(), Bitmap.Config.ARGB_8888);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            p.setColorFilter(new PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN));
            new Canvas(b).drawBitmap(ic.bitmap, 0, 0, p);
            got = new Object[]{ink, b};
            inked.put(ic.bitmap, got);
        }
        Bitmap b = (Bitmap) got[1];
        iconMarks.put(b, Boolean.TRUE);
        return b;
    }

    /** The logo for light grounds as a competition's own look takes it: none on another competition's game (its icon then). */
    private Bitmap lightLogo(Data d) {
        return ownLook(drawing, d.compSlug, d.comp) ? d.logoLight : null;
    }

    private final PorterDuffColorFilter retroNavy = new PorterDuffColorFilter(0xFF14244F, PorterDuff.Mode.SRC_IN),
            retroPurple = new PorterDuffColorFilter(0xFF38003C, PorterDuff.Mode.SRC_IN);

    /**
     * The retro boards' mark (on the ball's white, or over the row): the competition's icon alone (CompIcons: never its
     * name, so the Premier League's lion alone) in the board's own ink; a competition with no icon rule its logo as ever.
     */
    private void retroMark(Canvas cv, Data d, float l, float t, float rr, float bt, PorterDuffColorFilter ink) {
        if (d.logo != null && CompIcons.rule(d.compSlug, d.comp) != null) {
            CompIcons.Icon ic = CompIcons.icon(d.logo, d.logoLight, d.compSlug, d.comp);
            if (ic != null) logoIn(cv, ic.bitmap, l, t, rr, bt, 0f, ic.white ? ink : null);
            return;
        }
        logoIn(cv, emblem(lightOr(d), E_MARK), l, t, rr, bt, 0f, null);
    }

    /**
     * The competition's icon (CompIcons: never its name in words) cut from the board's logo for dark grounds, else from
     * its logo for light ones (no competition's rule then: that picture has its own layout); null with no picture.
     */
    CompIcons.Icon compIcon(Data d) {
        return d.logo != null || d.logoLight != null && CompIcons.wantsLight(d.compSlug, d.comp) ? CompIcons.icon(d.logo, d.logoLight, d.compSlug, d.comp)
                : CompIcons.icon(d.logoLight, null, null);
    }

    private PorterDuffColorFilter markInk;
    private int markInkColour;

    /**
     * The competition's mark as compMark draws it, in one colour (ink: the stacked boards' header words'): its icon, or its
     * monogram, in ink; the Premier League's lion in ink whatever its picture's own colours; any other whole logo as it is.
     */
    void compMark(Canvas cv, Data d, float cx, float cy, float hh, float maxW, float alpha, int ink) {
        if (maxW <= 1f || hh <= 1f || alpha <= 0.01f) return;
        CompIcons.Icon ic = compIcon(d);
        Bitmap logo = ic == null ? null : ic.bitmap;
        if (logo == null || logo.isRecycled() || logo.getHeight() <= 0) {
            CompIcons.drawMonogram(cv, CompIcons.monogram(d.compSlug, d.comp), cx, cy, Math.min(hh, maxW) * 0.9f, ink, alpha, 0);
            return;
        }
        boolean tint = ic.white || "eng.1".equals(CompIcons.slugOf(d.compSlug, d.comp));
        if (tint && (markInk == null || markInkColour != ink)) {
            markInk = new PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN);
            markInkColour = ink;
        }
        float ww = Math.min(hh * logo.getWidth() / logo.getHeight(), maxW), h2 = ww * logo.getHeight() / logo.getWidth();
        r.set(cx - ww / 2f, cy - h2 / 2f, cx + ww / 2f, cy + h2 / 2f);
        img.setColorFilter(tint ? markInk : null);
        img.setAlpha(Math.round(255 * alpha));
        cv.drawBitmap(logo, null, r, img);
        img.setAlpha(255);
        img.setColorFilter(null);
    }

    /**
     * The competition's mark about (cx, cy), hh high at most and maxW wide at most, at a strength (0 to 1): its icon in white
     * (or its whole logo in its own colours where it has no icon), else, with no picture yet, its monogram in a white ring.
     */
    void compMark(Canvas cv, Data d, float cx, float cy, float hh, float maxW, float alpha) {
        if (maxW <= 1f || hh <= 1f || alpha <= 0.01f) return;
        CompIcons.Icon ic = compIcon(d);
        Bitmap logo = ic == null ? null : ic.bitmap;
        if (logo == null || logo.isRecycled() || logo.getHeight() <= 0) {
            CompIcons.drawMonogram(cv, CompIcons.monogram(d.compSlug, d.comp), cx, cy, Math.min(hh, maxW) * 0.9f, 0xFFFFFFFF, alpha, 0);
            return;
        }
        float ww = Math.min(hh * logo.getWidth() / logo.getHeight(), maxW), h2 = ww * logo.getHeight() / logo.getWidth();
        r.set(cx - ww / 2f, cy - h2 / 2f, cx + ww / 2f, cy + h2 / 2f);
        img.setColorFilter(ic.white ? white : null);
        img.setAlpha(Math.round(255 * alpha));
        cv.drawBitmap(logo, null, r, img);
        img.setAlpha(255);
        img.setColorFilter(null);
    }

    /**
     * The logo a look sets on white or on its own ground in its own colours: the one for light grounds, else the icon cut
     * from the one for dark grounds (so the Premier League's is its lion alone, never "Premier League" beside it), else that.
     */
    private Bitmap lightOr(Data d) {
        Bitmap light = lightLogo(d);
        if (light != null) return light;
        if (d.logo == null) return null;
        CompIcons.Icon ic = CompIcons.icon(d.logo, d.logoLight, d.compSlug, d.comp);
        // no icon found: nothing for a competition with a rule (never its name), its logo for any other
        return ic != null ? ic.bitmap : CompIcons.rule(d.compSlug, d.comp) != null ? null : d.logo;
    }

    /**
     * Tiles' tab for the minutes added: hangs from the middle panel's foot, centred on it, as wide as the panel (a touch wider),
     * 40 % of its height, square where it joins the panel and round at its foot (the tiles' corner radius), in the competition's
     * colour a little deeper; "+4" bold at about the clock's size. It slides down from under the panel (slide 0 to 1).
     */
    private void addedTab(Canvas cv, Data d, float cx, float foot, float u, int panelColour, float a, float slide, float gap, float outer) {
        float th = u * TilesBoard.TAB_H, size = u * 0.29f;
        // the board's whole width, tile's outer edge to tile's outer edge (it covers whatever the channel has under the board)
        float w = TilesBoard.tabWidth(outer);
        int ground = TilesBoard.addedTabColour(panelColour);
        TextInk.Pick ink = TextInk.pick(ground);
        float rad = u * TilesBoard.RADIUS, top = foot - th * (1f - slide);
        a = a * Math.min(1f, slide * 3f);
        cv.save();
        cv.clipRect(cx - w, foot - 1f, cx + w, foot + th + u * 0.2f);
        fill.setShader(null);
        // the tab, flat (no shadow), its top running up under the panel so no seam shows
        fill.setColor(faded(ground, a));
        r.set(cx - w / 2f, top - rad, cx + w / 2f, top + th);
        cv.drawRoundRect(r, rad, rad, fill);
        shade(cv, ink.scrim, cx, top + th * 0.5f, w * 0.7f, th * 0.7f, a);
        lwords(cv, d.added, cx, top + th * 0.5f, size, w - th * 0.4f, faded(ink.ink, a), outfit, 0, W800, 0.02f);
        cv.restore();
    }

    /** A soft shade behind text on a mid-tone panel (scrim 0: none), about (cx, cy), fading in with the text. */
    private void shade(Canvas cv, int scrim, float cx, float cy, float w, float h, float a) {
        if (scrim == 0 || a <= 0.01f) return;
        r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        fill.setShader(null);
        fill.setColor(faded(scrim, a));
        cv.drawRoundRect(r, h * 0.3f, h * 0.3f, fill);
    }

    /**
     * One tile at (left, top), size across, scaled about its middle: shadow, the kit, a gloss, its crest (else its code); a
     * side's (1 home, 2 away) red cards in it on the side towards the panel, the crest giving way for them.
     */
    private void tile(Canvas cv, float left, float top, float s, float scale, TilesBoard.Kit kit, Bitmap crest, String code, Data d, int side) {
        if (scale <= 0.01f) return;
        float rad = s * TilesBoard.RADIUS, cx = left + s / 2f, cy = top + s / 2f;
        cv.save();
        cv.scale(scale, scale, cx, cy);
        // Flat: no shadow, no gloss, no shading, no rim: the kit's colour and its pattern, each one solid fill.
        fill.setShader(null);
        path.reset();
        r.set(left, top, left + s, top + s);
        path.addRoundRect(r, rad, rad, Path.Direction.CW);
        cv.save();
        cv.clipPath(path);
        fill.setColor(solid(kit.body));
        cv.drawRect(left, top, left + s, top + s, fill);
        pattern(cv, kit, left, top, s);
        cv.restore();
        float pad = s * 0.14f;
        int toward = side == 1 ? 1 : -1;
        float cap = redsOf(d, side) > 0 ? capOf(s * 0.34f, outfit) : 0f;
        float[] room = crestRoom(d, side, toward, left + pad * 0.6f, left + s - pad * 0.6f, cap);
        float cl = room == null ? left : room[0] - pad * 0.4f, cr = room == null ? left + s : room[1] + pad * 0.4f;
        if (crest != null && !crest.isRecycled() && fit(crest, cl, top, cr, top + s, pad, 0.5f)) {
            // bare: the crest alone, no disc; where it would not stand out from the kit, a soft glow round its own shape
            int glow = TilesBoard.crestGlow(kit, toneOf(crest));
            if (glow != 0) glowAround(cv, crest, r, s * 0.022f, glow == TilesBoard.GLOW_LIGHT ? glowLight : glowDark);
            cv.drawBitmap(crest, null, r, img);
            if (room != null) redCards(cv, d, side, room[2], cy, cap * room[3], TilesBoard.codeInk(kit).ink);
        } else {
            wght = W800;
            TextInk.Pick ci = TilesBoard.codeInk(kit);
            shade(cv, ci.scrim, cx, cy, Math.min(s * 0.84f, tw(code, s * 0.34f, outfit) + s * 0.2f), s * 0.44f, 1f);
            reds(d, side, toward);
            words(cv, code, cx, cy, s * 0.34f, s * 0.8f, ci.ink, outfit, 0);
            wght = W760;
        }
        cv.restore();
    }

    /** The two glow filters (light, dark), made once. */
    private final PorterDuffColorFilter glowLight = new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN),
            glowDark = new PorterDuffColorFilter(0xFF141A28, PorterDuff.Mode.SRC_IN);

    /** A soft glow round a crest's own shape: its shape tinted, a little off in four ways, faint (box is left as it was). */
    private void glowAround(Canvas cv, Bitmap crest, RectF box, float k, PorterDuffColorFilter tint) {
        r2.set(box);
        img.setColorFilter(tint);
        img.setAlpha(120);
        for (int i = 0; i < 4; i++) {
            float dx = i == 0 ? -k : i == 1 ? k : 0f, dy = i == 2 ? -k : i == 3 ? k : 0f;
            r.set(r2.left + dx, r2.top + dy, r2.right + dx, r2.bottom + dy);
            cv.drawBitmap(crest, null, r, img);
        }
        img.setAlpha(255);
        img.setColorFilter(null);
        r.set(r2);
    }

    private static final java.util.WeakHashMap<Bitmap, Integer> TONES = new java.util.WeakHashMap<>();

    /**
     * A crest's average colour (its opaque part), worked out once on a small copy and kept; 0 when it cannot be read (then no
     * glow is given).
     */
    public static int toneOf(Bitmap b) {
        if (b == null || b.isRecycled() || b.getWidth() < 1 || b.getHeight() < 1) return 0;
        Integer got = TONES.get(b);
        if (got != null) return got;
        int tone = 0;
        try {
            Bitmap src = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
            Bitmap small = Bitmap.createScaledBitmap(src, 12, 12, true);
            long rs = 0, gs = 0, bs = 0, n = 0;
            for (int y = 0; y < 12; y++) {
                for (int x = 0; x < 12; x++) {
                    int p = small.getPixel(x, y);
                    if ((p >>> 24) < 128) continue;
                    rs += (p >> 16) & 0xFF;
                    gs += (p >> 8) & 0xFF;
                    bs += p & 0xFF;
                    n++;
                }
            }
            if (n > 0) tone = 0xFF000000 | (int) (rs / n) << 16 | (int) (gs / n) << 8 | (int) (bs / n);
            if (small != src && small != b) small.recycle();
        } catch (RuntimeException e) {
            tone = 0;
        }
        TONES.put(b, tone);
        return tone;
    }

    /** A kit's pattern over its body inside the tile (the caller has clipped to the tile's shape). */
    void pattern(Canvas cv, TilesBoard.Kit kit, float l, float t, float s) {
        BoardPaint.pattern(cv, fill, kitPath, kit, l, t, l + s, t + s, 0f);
    }

    /** The pattern's own path (the looks' path may hold a shape being drawn). */
    private final Path kitPath = new Path();
    /** Each side's plain kit for a board told no kits (its club's colour), kept while the colour is the same. */
    private TilesBoard.Kit plainHome, plainAway;

    /**
     * The kit a side wears on every look, Tiles' and the others' alike: the one TilesBoard.choose gave the board (the kit
     * named for the game, else the clash rule, with its pattern), else a plain one in its club's colour (kept, not made
     * each draw).
     */
    TilesBoard.Kit kitOf(Data d, boolean homeSide) {
        TilesBoard.Kit k = homeSide ? d.homeKit : d.awayKit;
        if (k != null) return k;
        int col = solid(homeSide ? d.homeColour : d.awayColour);
        TilesBoard.Kit was = homeSide ? plainHome : plainAway;
        if (was != null && was.body == col) return was;
        TilesBoard.Kit made = TilesBoard.orPlain(null, col, homeSide);
        if (homeSide) plainHome = made;
        else plainAway = made;
        return made;
    }

    /** A block in a side's kit: its body, its pattern over it scaled to the block (BoardPaint.kit). */
    private void kitRect(Canvas cv, TilesBoard.Kit kit, float l, float t, float rr, float b) {
        BoardPaint.kit(cv, fill, kitPath, kit, l, t, rr, b);
    }

    /** The kit's pattern over a block a look has already shaded in its body (deepened as the look deepens it). */
    private void kitOver(Canvas cv, TilesBoard.Kit kit, float l, float t, float rr, float b, float deepen) {
        BoardPaint.pattern(cv, fill, kitPath, kit, l, t, rr, b, deepen);
    }

    /** The kit's pattern over the look's path (filled in its body already), over the path's box, kept inside the path. */
    private void kitOverPath(Canvas cv, TilesBoard.Kit kit, float deepen) {
        if (TilesBoard.pieces(kit, 0, 0, 1, 1).length == 0) return;
        path.computeBounds(r2, true);
        int saved = cv.save();
        cv.clipPath(path);
        BoardPaint.pattern(cv, fill, kitPath, kit, r2.left, r2.top, r2.right, r2.bottom, deepen);
        cv.restoreToCount(saved);
    }

    /**
     * The soft shade a tile puts behind its code where the kit's colours are mid-tones (TilesBoard.codeInk's scrim, none
     * where the ink reads as it is), behind words s at (x, cy) of this size and room (align -1 from x, 0 about it, 1 to it),
     * as wide as they are and a little more, as tall as the tile's.
     */
    private void kitShade(Canvas cv, TilesBoard.Kit kit, String s, float x, float cy, float size, float room, Typeface tf, int align) {
        if (s == null || s.isEmpty()) return;
        int scrim = TilesBoard.codeInk(kit).scrim;
        if (scrim == 0) return;
        float w = Math.min(tw(s, size, tf), room) + size * 0.59f, cx = align < 0 ? x + w / 2f - size * 0.3f : align > 0 ? x - w / 2f + size * 0.3f : x;
        shade(cv, scrim, cx, cy, w, size * 1.3f, 1f);
    }

    /** The words on a block in a kit: TilesBoard.codeInk's (they read on the body and on the pattern). */
    private static int kitInk(TilesBoard.Kit kit) {
        return TilesBoard.codeInk(kit).ink;
    }

    /** The LED board's score: the two figures with a plain dash ("2-1"), or the score as it is before kick-off. */
    private static String ledScore(Data d) {
        String[] sc = scores(d.score);
        return sc == null ? (d.score == null ? "" : d.score) : sc[0] + "-" + sc[1];
    }

    /** A fine dark dot matrix over l..rr, t..b (round-cornered as the panel), cut once for its cell's size. */
    private void dotMatrix(Canvas cv, float l, float t, float rr, float b, float u, float rad) {
        int cell = Math.max(3, Math.round(u / 15f));
        if (dotShader == null || dotCell != cell) {
            int[] px = new int[cell * cell];
            float c = (cell - 1) / 2f, far = (float) Math.hypot(c + 0.5f, c + 0.5f);
            for (int y = 0; y < cell; y++) {
                for (int xx = 0; xx < cell; xx++) px[y * cell + xx] = Math.hypot(xx - c, y - c) / far > 0.555f ? 0x8C000000 : 0;
            }
            Bitmap tile = Bitmap.createBitmap(px, cell, cell, Bitmap.Config.ARGB_8888);
            if (dotTile != null && !dotTile.isRecycled()) dotTile.recycle();
            dotTile = tile;
            dotShader = new android.graphics.BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            dotCell = cell;
        }
        fill.setShader(dotShader);
        r.set(l, t, rr, b);
        cv.drawRoundRect(r, rad, rad, fill);
        fill.setShader(null);
    }

    /** A soft shadow falling under a block's foot (t), depth deep. */
    private void softShadow(Canvas cv, float l, float t, float rr, float depth) {
        if (depth <= 0f) return;
        fill.setShader(lgradient(0, t, 0, t + depth, 0x47000000, 0x00000000));
        cv.drawRect(l + depth * 0.3f, t, rr - depth * 0.3f, t + depth, fill);
        fill.setShader(null);
    }

    /** The family's house-and-play mark in a size-square at (l, t): the house in ink, the play cut into it in cut. */
    private void mark(Canvas cv, float l, float t, float size, int ink, int cut) {
        LabMarks.house(path, path2, l, t, size);
        fill.setShader(null);
        fill.setColor(ink);
        cv.drawPath(path, fill);
        fill.setColor(cut);
        cv.drawPath(path2, fill);
    }

    private final Path path2 = new Path();

    /** The Lab's looks' scores: both figures with a dash between them, centred in l..rr; the score as it is before kick-off. */
    private void digits(Canvas cv, Data d, String[] sc, float l, float rr, float cy, float size, int ink, Typeface tf, String weight, float em,
            String dash, float dashAlpha) {
        float mid = (l + rr) / 2f;
        if (sc == null) {
            lwords(cv, d.score, mid, cy, size * 0.85f, rr - l - size * 0.4f, ink, tf, 0, weight, em);
            return;
        }
        float dw = lw(dash, size, tf, weight, em), a = lw(sc[0], size, tf, weight, em), b = lw(sc[1], size, tf, weight, em);
        float gap = size * 0.1f, start = mid - (a + dw + b + gap * 2f) / 2f;
        wght = weight;
        spacing = em;
        scoreOne(cv, d, sc[0], 1, start + a / 2f, cy, size, ink, tf);
        int dashInk = dashAlpha >= 1f ? ink : (Math.round((ink >>> 24) * dashAlpha) << 24) | (ink & 0xFFFFFF);
        words(cv, dash, start + a + gap + dw / 2f, cy, size, 0, dashInk, tf, 0);
        scoreOne(cv, d, sc[1], 2, start + a + gap * 2f + dw + b / 2f, cy, size, ink, tf);
        wght = W760;
        spacing = 0f;
    }

    /** The score's text in the Lab's looks ("2–1"), or the score as it is before kick-off. */
    private static String scoreText(Data d) {
        String[] sc = scores(d.score);
        return sc == null ? (d.score == null ? "" : d.score) : sc[0] + "–" + sc[1];
    }

    /** The widest of a score's figures at size (at least a nought's), for the looks that keep a cell for each. */
    private float numW(Data d, float size) {
        String[] sc = scores(d.score);
        float w = lw("0", size, outfit, W800, 0f);
        if (sc != null) w = Math.max(w, Math.max(lw(sc[0], size, outfit, W800, 0f), lw(sc[1], size, outfit, W800, 0f)));
        return w;
    }

    /** The wider of the two clubs' codes in Outfit at a weight and spacing. */
    private float labCodes(Data d, float size, String weight, float em) {
        return Math.max(lw(d.home, size, outfit, weight, em), lw(d.away, size, outfit, weight, em));
    }

    // ---- small parts ------------------------------------------------------------------------------------------------

    private void rect(Canvas cv, float l, float t, float rr, float b, int colour) {
        fill.setShader(null);
        fill.setColor(colour);
        cv.drawRect(l, t, rr, b, fill);
    }

    /** A block lit from its top: top colour to foot colour. */
    private void vgrad(Canvas cv, float l, float t, float rr, float b, int top, int foot) {
        fill.setShader(lgradient(0, t, 0, b, top, foot));
        cv.drawRect(l, t, rr, b, fill);
        fill.setShader(null);
    }

    /** A block from one colour on its left to another on its right. */
    private void hgrad(Canvas cv, float l, float t, float rr, float b, int left, int right) {
        fill.setShader(lgradient(l, 0, rr, 0, left, right));
        cv.drawRect(l, t, rr, b, fill);
        fill.setShader(null);
    }

    /** A block with its left and/or right corners rounded. */
    private void block(Canvas cv, float l, float t, float rr, float b, int colour, float rad, boolean roundLeft, boolean roundRight) {
        fill.setShader(null);
        fill.setColor(colour);
        if (!roundLeft && !roundRight) {
            cv.drawRect(l, t, rr, b, fill);
            return;
        }
        r.set(l, t, rr, b);
        cv.drawRoundRect(r, rad, rad, fill);
        if (!roundLeft) cv.drawRect(l, t, Math.min(rr, l + rad), b, fill);
        if (!roundRight) cv.drawRect(Math.max(l, rr - rad), t, rr, b, fill);
    }

    /** A block slanted at both ends (its top s further right than its foot), lit from its top. */
    private void para(Canvas cv, float l, float t, float rr, float b, float s, int top, int foot) {
        path.reset();
        path.moveTo(l + s, t);
        path.lineTo(rr + s, t);
        path.lineTo(rr, b);
        path.lineTo(l, b);
        path.close();
        fill.setShader(lgradient(0, t, 0, b, top, foot));
        cv.drawPath(path, fill);
        fill.setShader(null);
    }

    /** The path drawn in a colour lit from its top. */
    private void fillPath(Canvas cv, int colour, float t, float b) {
        fill.setShader(lgradient(0, t, 0, b, lighter(colour, 0.12f), colour));
        cv.drawPath(path, fill);
        fill.setShader(null);
    }

    /** A thin chevron about x (dir 1 pointing right, -1 left) down a row u high. */
    private void chevron(Canvas cv, float x, float u, int dir, int colour) {
        float a = u * 0.12f * dir, tip = u * 0.08f * dir, th = u * 0.07f * dir;
        path.reset();
        path.moveTo(x - a, u * 0.2f);
        path.lineTo(x + tip, u * 0.5f);
        path.lineTo(x - a, u * 0.8f);
        path.lineTo(x - a - th, u * 0.8f);
        path.lineTo(x + tip - th, u * 0.5f);
        path.lineTo(x - a - th, u * 0.2f);
        path.close();
        fill.setShader(null);
        fill.setColor(colour);
        cv.drawPath(path, fill);
    }

    /** A chevron band following a block's point (dir 1: its point right), lit from its top. */
    private void chevronBand(Canvas cv, float x, float t, float b, float tip, float thick, int dir, int top, int foot) {
        float cy = (t + b) / 2f;
        path.reset();
        path.moveTo(x, t);
        path.lineTo(x + thick * dir, t);
        path.lineTo(x + (thick + tip) * dir, cy);
        path.lineTo(x + thick * dir, b);
        path.lineTo(x, b);
        path.lineTo(x + tip * dir, cy);
        path.close();
        fill.setShader(lgradient(0, t, 0, b, top, foot));
        cv.drawPath(path, fill);
        fill.setShader(null);
    }

    /** A club's block in its kit (its body lit from its top, its pattern over it), its code on it in the kit's ink. */
    private void team(Canvas cv, Data d, int side, float l, float t, float rr, float b, TilesBoard.Kit kit, float size, Typeface tf) {
        int colour = solid(kit.body);
        vgrad(cv, l, t, rr, b, lighter(colour, 0.1f), darker(colour, 0.12f));
        kitOver(cv, kit, l, t, rr, b, 0f);
        int toward = side == 1 ? 1 : -1;
        nameShade(cv, kit, d, side, toward, (l + rr) / 2f, (t + b) / 2f, size, rr - l - (b - t) * 0.3f, tf, 0);
        name(cv, d, side, toward, (l + rr) / 2f, (t + b) / 2f, size, rr - l - (b - t) * 0.3f, kitInk(kit), tf, 0);
    }

    /** Pure: extra time on the clock (its words set, not in added time's red nor before kick-off). */
    public static boolean extraTime(Data d) {
        return d != null && d.et != null && !d.et.isEmpty() && !d.stoppage && !d.preOn;
    }

    /** The clock in its box (ground 0: none), red and staying red in added time, amber in extra time. */
    private void clock(Canvas cv, Data d, float l, float t, float rr, float b, int ground, int ink, float size, Typeface tf) {
        boolean et = extraTime(d);
        int g = d.stoppage ? RED : et && ground != 0 ? TwoLegs.AMBER : ground;
        if (g != 0) rect(cv, l, t, rr, b, g);
        words(cv, d.clock, (l + rr) / 2f, (t + b) / 2f, size, (rr - l) * 0.88f, d.stoppage ? INK : et && ground != 0 ? TwoLegs.AMBER_INK : ink, tf, 0);
    }

    /** Both scores side by side between l and rr (or the score as it is, before kick-off). */
    private void score(Canvas cv, Data d, String[] sc, float l, float rr, float t, float b, float size, int ink, Typeface tf) {
        float cy = (t + b) / 2f;
        if (sc == null) {
            words(cv, d.score, (l + rr) / 2f, cy, size * 0.8f, rr - l, ink, tf, 0);
            return;
        }
        float m = (l + rr) / 2f;
        scoreOne(cv, d, sc[0], 1, (l + m) / 2f, cy, size, ink, tf);
        scoreOne(cv, d, sc[1], 2, (m + rr) / 2f, cy, size, ink, tf);
    }

    /** The two scores one above the other, about cx, each row half high. */
    private void stackScores(Canvas cv, Data d, String[] sc, float cx, float half, float size, int ink, Typeface tf) {
        if (sc == null) {
            words(cv, d.score, cx, half, size * 0.5f, half * 1.8f, ink, tf, 0);
            return;
        }
        scoreOne(cv, d, sc[0], 1, cx, half / 2f, size, ink, tf);
        scoreOne(cv, d, sc[1], 2, cx, half * 1.5f, size, ink, tf);
    }

    /**
     * One side's score; the scorers' grows and glows as a goal's new score comes out, and moves in (rolling up, or turning
     * down into place) when the board asks for that; at half time, in its own small block turned over (Data.htFace).
     */
    void scoreOne(Canvas cv, Data d, String s, int side, float cx, float cy, float size, int ink, Typeface tf) {
        float g = d.glowSide == side ? Math.max(0f, Math.min(1f, d.glow)) : 0f;
        if (g > 0f) {
            // A soft light behind it, fading out from its middle.
            fill.setShader(new android.graphics.RadialGradient(cx, cy, size * 0.9f, new int[]{(Math.round(110 * g) << 24) | 0xFFFFFF, 0x00FFFFFF},
                    null, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, size * 0.9f, fill);
            fill.setShader(null);
        }
        float sz = size * (1f + 0.38f * g * g);
        if (d.htFace) ink = faceBlock(cv, s, cx, cy, size, ink, tf);
        String was = d.move != 0 && d.moveAt < 1f && d.before != null && d.before.length >= side ? d.before[side - 1] : null;
        if (was != null && s != null && !was.equals(s)) {
            moving(cv, d, was, s, cx, cy, sz, ink, tf);
            return;
        }
        words(cv, s, cx, cy, sz, 0, ink, tf, 0);
    }

    /** Half time's face: a small block behind a figure, white under dark figures on a dark board, dark on a light one; its ink. */
    private int faceBlock(Canvas cv, String s, float cx, float cy, float size, int ink, Typeface tf) {
        int r0 = (ink >> 16) & 0xFF, g0 = (ink >> 8) & 0xFF, b0 = ink & 0xFF;
        boolean darkInk = (r0 * 299 + g0 * 587 + b0 * 114) / 1000 < 128;
        float w = Math.max(tw(s, size, tf), tw("0", size, tf)) + size * 0.28f, hh = size * 1.0f, rad = size * 0.16f;
        r.set(cx - w / 2f, cy - hh / 2f, cx + w / 2f, cy + hh / 2f);
        fill.setShader(null);
        fill.setColor(faceGround != 0 ? faceGround : darkInk ? LAB_DARK : 0xF2F6F7FA);
        cv.drawRoundRect(r, rad, rad, fill);
        return faceGround != 0 ? faceInk : darkInk ? INK : LAB_DARK;
    }

    /** A look's own half-time face (the LED board's amber blocks), 0 for the plain one. */
    private int faceGround, faceInk;

    /**
     * A figure on its way in: rolling up as the one before it rolls away, as an odometer's wheel does, seen only in the
     * figure's own cell (never over the clock under it or above the board, however big the look's figures are); or
     * turning down into place from above.
     */
    private void moving(Canvas cv, Data d, String was, String now, float cx, float cy, float size, int ink, Typeface tf) {
        float at = Math.max(0f, d.moveAt);
        float w = Math.max(tw(was, size, tf), tw(now, size, tf)) + size * 0.4f;
        cv.save();
        if (d.move == MOVE_ROLL) {
            float[] cell = rollCell(capHeight(size, tf), size);
            cv.clipRect(cx - w / 2f, cy - cell[0], cx + w / 2f, cy + cell[0]);
            float e = rollEase(at), travel = cell[1];
            words(cv, was, cx, cy - e * travel, size, 0, faded(ink, 1f - Math.min(1f, e)), tf, 0);
            words(cv, now, cx, cy + (1f - e) * travel, size, 0, ink, tf, 0);
            cv.restore();
            return;
        }
        cv.clipRect(cx - w / 2f, cy - size * 0.66f, cx + w / 2f, cy + size * 0.66f);
        if (at <= 0f) {
            words(cv, was, cx, cy, size, 0, ink, tf, 0);
        } else {
            cv.translate(0, -flipLift(at) * size);
            cv.scale(1f, Math.max(0.04f, flipScale(at)), cx, cy);
            words(cv, now, cx, cy, size, 0, faded(ink, Math.min(1f, at * 1.6f)), tf, 0);
        }
        cv.restore();
    }

    /**
     * Pure: a rolling figure's cell, {half its height about the figure's middle, how far one figure rolls to the next},
     * from the figures' height (their capitals') at size: the figure and a little room above and below it, the next
     * figure a small gap below, so the old one is gone out of the top as the new one comes up into place.
     */
    public static float[] rollCell(float cap, float size) {
        float half = cap / 2f + size * 0.07f;
        return new float[]{half, cap + size * 0.22f};
    }

    /** The height of the figures' capitals in this face at size. */
    private float capHeight(float size, Typeface tf) {
        text.setTypeface(tf);
        text.setTextSize(size);
        text.getTextBounds("H8", 0, 2, bounds);
        return -bounds.top;
    }

    /** A colour at a share of its own see-through. */
    static int faded(int c, float a) {
        return (Math.round((c >>> 24) * Math.max(0f, Math.min(1f, a))) << 24) | (c & 0xFFFFFF);
    }

    /** The world feed's large score: white with a soft shadow under it (the shadow moving with it as a goal's figure comes in). */
    private void bigDigit(Canvas cv, Data d, String s, int side, float cx, float cy, float size) {
        String was = d.move != 0 && d.moveAt < 1f && d.before != null && d.before.length >= side ? d.before[side - 1] : null;
        float sx = cx + size * 0.02f, sy = cy + size * 0.025f;
        if (was != null && s != null && !was.equals(s) && !d.htFace) moving(cv, d, was, s, sx, sy, size, 0x66000000, mont8);
        else words(cv, s, sx, sy, size, 0, 0x66000000, mont8, 0);
        scoreOne(cv, d, s, side, cx, cy, size, INK, mont8);
    }

    /** A crest fitted in a square at (l, t). */
    private void crest(Canvas cv, Bitmap b, float l, float t, float size) {
        if (b == null || b.isRecycled()) return;
        float k = Math.min(size / b.getWidth(), size / b.getHeight()), bw = b.getWidth() * k, bh = b.getHeight() * k;
        r.set(l + (size - bw) / 2f, t + (size - bh) / 2f, l + (size + bw) / 2f, t + (size + bh) / 2f);
        img.setColorFilter(null);
        cv.drawBitmap(b, null, r, img);
    }

    /** Sets r to the picture fitted in its box (pad all round), centred across, down: 0 at the box's top to 1 its foot. */
    private boolean fit(Bitmap b, float l, float t, float rr, float bt, float pad, float down) {
        if (b == null || b.isRecycled() || b.getWidth() < 1 || b.getHeight() < 1) return false;
        float bw = rr - l - 2 * pad, bh = bt - t - 2 * pad;
        if (bw <= 1 || bh <= 1) return false;
        float k = Math.min(bw / b.getWidth(), bh / b.getHeight()), w = b.getWidth() * k, h = b.getHeight() * k;
        float x0 = l + pad + (bw - w) / 2f, y0 = t + pad + (bh - h) * down;
        r.set(x0, y0, x0 + w, y0 + h);
        return true;
    }

    /** The competition's logo (or its emblem) fitted in its box, as it is or through a colour filter (white, black). */
    private void logoIn(Canvas cv, Bitmap b, float l, float t, float rr, float bt, float pad, PorterDuffColorFilter tint) {
        if (!fit(b, l, t, rr, bt, pad, 0.5f)) return;
        img.setColorFilter(tint);
        cv.drawBitmap(b, null, r, img);
        img.setColorFilter(null);
    }

    /** An emblem edged in white all round (o thick): Serie A's way with its logo over the row. */
    private void outlined(Canvas cv, Bitmap b, float l, float t, float rr, float bt, float pad, float o) {
        if (!fit(b, l, t, rr, bt, pad + o, 0.5f)) return;
        r2.set(r);
        img.setColorFilter(white);
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            r.set(r2);
            r.offset((float) Math.cos(a) * o, (float) Math.sin(a) * o);
            cv.drawBitmap(b, null, r, img);
        }
        img.setColorFilter(null);
        cv.drawBitmap(b, null, r2, img);
    }

    /**
     * Words about (x, cy): centred (align 0), from x (-1) or up to x (1), at size or smaller to fit maxW (0: any width),
     * their capitals' middle on cy.
     */
    private void words(Canvas cv, String s, float x, float cy, float size, float maxW, int colour, Typeface tf, int align) {
        // a club's name with its red cards beside it (reds(): this call's alone)
        Data rd = redData;
        int side = redSide, toward = redToward;
        redSide = 0;
        redData = null;
        if (s == null || s.isEmpty() || size <= 1f) return;
        text.setTypeface(face(tf));
        text.setTextSize(size);
        text.setLetterSpacing(spacing);
        float tw = text.measureText(s);
        int n = redsOf(rd, side);
        if (n > 0) {
            text.getTextBounds("H8", 0, 2, bounds);
            float cap = -bounds.top;
            float[] pl = RedCards.place(tw, x, maxW, align, toward, n, cap);
            if (pl[1] < tw) text.setTextSize(size * pl[1] / tw);
            text.getTextBounds("H8", 0, 2, bounds);
            text.setColor(colour);
            cv.drawText(s, pl[0], cy + (-bounds.top) / 2f, text);
            RedCards.draw(cv, pl[2], cy, cap * pl[3], n, side == 1 ? rd.homeRedIn : rd.awayRedIn, colour);
            return;
        }
        if (maxW > 1f && tw > maxW) {
            text.setTextSize(size * maxW / tw);
            tw = maxW;
        }
        text.getTextBounds("H8", 0, 2, bounds);
        float base = cy + (-bounds.top) / 2f;
        text.setColor(colour);
        float left = align < 0 ? x : align > 0 ? x - tw : x - tw / 2f;
        cv.drawText(s, left, base, text);
    }

    // ---- the red cards beside a club's name ----------------------------------------------------------------------------

    /** The club whose name the next words() draws (1 home, 2 away; 0 none) and the way its red cards go (1 right, -1 left). */
    private Data redData;
    private int redSide, redToward;

    /** The next name words() draws is side's (1 home, 2 away), its red cards (RedCards) beside it toward 1 right or -1 left. */
    void reds(Data d, int side, int toward) {
        redData = d;
        redSide = side;
        redToward = toward;
    }

    /** A side's red cards (1 home, 2 away) as the data has them; 0 for none. */
    static int redsOf(Data d, int side) {
        return d == null ? 0 : side == 1 ? d.homeReds : side == 2 ? d.awayReds : 0;
    }

    /** A club's name (side 1 home, 2 away) as words() draws it, its red cards beside it on the toward side (1 right, -1 left). */
    private void name(Canvas cv, Data d, int side, int toward, float x, float cy, float size, float maxW, int colour, Typeface tf, int align) {
        reds(d, side, toward);
        words(cv, side == 1 ? d.home : d.away, x, cy, size, maxW, colour, tf, align);
    }

    /** A club's name as lwords() draws it (a Lab look's weight and spacing), its red cards beside it. */
    void lname(Canvas cv, Data d, int side, int toward, float x, float cy, float size, float maxW, int colour, Typeface tf, int align,
            String weight, float em) {
        lname(cv, d, side, toward, side == 1 ? d.home : d.away, x, cy, size, maxW, colour, tf, align, weight, em);
    }

    /** The same for the words s given as the side's name (its short or full name: TeamNames). */
    void lname(Canvas cv, Data d, int side, int toward, String s, float x, float cy, float size, float maxW, int colour, Typeface tf,
            int align, String weight, float em) {
        wght = weight;
        spacing = em;
        reds(d, side, toward);
        words(cv, s, x, cy, size, maxW, colour, tf, align);
        wght = W760;
        spacing = 0f;
    }

    /** kitShade() under a club's name drawn by name(): where the name stands once its red cards are beside it. */
    private void nameShade(Canvas cv, TilesBoard.Kit kit, Data d, int side, int toward, float x, float cy, float size, float room, Typeface tf,
            int align) {
        String s = side == 1 ? d.home : d.away;
        int n = redsOf(d, side);
        if (n <= 0 || s == null || s.isEmpty()) {
            kitShade(cv, kit, s, x, cy, size, room, tf, align);
            return;
        }
        float[] pl = RedCards.place(tw(s, size, tf), x, room, align, toward, n, capOf(size, tf));
        // the name alone from its own left, as wide as it is drawn
        kitShade(cv, kit, s, pl[0], cy, size * Math.min(1f, pl[1] / Math.max(1f, tw(s, size, tf))), pl[1] + 1f, tf, -1);
    }

    /** The capitals' height of tf at size, as words() measures them. */
    float capOf(float size, Typeface tf) {
        text.setTypeface(face(tf));
        text.setTextSize(size);
        text.setLetterSpacing(spacing);
        text.getTextBounds("H8", 0, 2, bounds);
        return -bounds.top;
    }

    /**
     * A crest's box (l..rr) with room made in it for a side's red cards on the toward side (1 right, -1 left), capitals
     * cap high: {the crest's left, its right, the cards' left, their scale}; the crest gives way (keeping its middle third
     * at least), never the cards. Null when the side has none.
     */
    static float[] crestRoom(Data d, int side, int toward, float l, float rr, float cap) {
        int n = redsOf(d, side);
        if (n <= 0 || rr <= l) return null;
        float[] pl = RedCards.place(rr - l, toward >= 0 ? l : rr, rr - l, toward >= 0 ? -1 : 1, toward, n, cap);
        return new float[]{pl[0], pl[0] + pl[1], pl[2], pl[3]};
    }

    /** The red cards of a side (1 home, 2 away) drawn from left, their middles on cy, capitals cap high (scaled). */
    void redCards(Canvas cv, Data d, int side, float left, float cy, float cap, int ink) {
        int n = redsOf(d, side);
        if (n > 0) RedCards.draw(cv, left, cy, cap, n, side == 1 ? d.homeRedIn : d.awayRedIn, ink);
    }

    /**
     * Words in small capitals (each word's first letter full height, the rest smaller), from x: the 2004 board's names. */
    private float smallCaps(Canvas cv, String s, float x, float cy, float size, float maxW, int colour, Typeface tf) {
        if (s == null || s.isEmpty()) return x;
        String up = s.toUpperCase(Locale.ROOT);
        float small = size * 0.8f, w = 0;
        boolean start = true;
        for (int i = 0; i < up.length(); i++) {
            char ch = up.charAt(i);
            w += tw(String.valueOf(ch), start ? size : small, tf);
            start = !Character.isLetter(ch);
        }
        float k = maxW > 1f && w > maxW ? maxW / w : 1f;
        text.setTypeface(tf);
        text.setTextSize(size * k);
        text.getTextBounds("H", 0, 1, bounds);
        float base = cy + (-bounds.top) / 2f, at = x;
        text.setColor(colour);
        start = true;
        for (int i = 0; i < up.length(); i++) {
            char ch = up.charAt(i);
            text.setTextSize((start ? size : small) * k);
            String one = String.valueOf(ch);
            cv.drawText(one, at, base, text);
            at += text.measureText(one);
            start = !Character.isLetter(ch);
        }
        return at;
    }

    // ---- the logos' emblems -----------------------------------------------------------------------------------------

    /** How a logo's emblem is cut: its top part alone; then only its white; white first, then its top; colour first, then its top. */
    public static final int E_MARK = 1, E_MARK_WHITE = 2, E_WHITE_MARK = 3, E_COLOUR_MARK = 4, E_MARK_LEFT = 5;
    /** A logo's emblems as cut (null where nothing came of it), and which were tried. */
    private static final class Cuts {
        final Bitmap[] e = new Bitmap[6];
        final boolean[] tried = new boolean[6];
    }

    private final java.util.WeakHashMap<Bitmap, Cuts> emblems = new java.util.WeakHashMap<>();

    /**
     * A logo's emblem, cut once and kept: the logo itself when nothing comes of the cutting (a logo with no wordmark under
     * it, or none of the colour asked for).
     */
    private Bitmap emblem(Bitmap b, int how) {
        if (b == null || b.isRecycled()) return null;
        if (isIcon(b)) return b;
        Cuts got = emblems.get(b);
        if (got == null) {
            got = new Cuts();
            emblems.put(b, got);
        }
        if (!got.tried[how] || (got.e[how] != null && got.e[how].isRecycled())) {
            got.tried[how] = true;
            got.e[how] = cut(b, how);
        }
        return got.e[how] != null ? got.e[how] : b;
    }

    public static Bitmap cut(Bitmap b, int how) {
        try {
            Bitmap src = b;
            float k = Math.min(1f, 320f / Math.max(b.getWidth(), b.getHeight()));
            if (k < 1f) src = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            if (src.getConfig() == Bitmap.Config.HARDWARE) src = src.copy(Bitmap.Config.ARGB_8888, false);
            if (src == null) return null;
            int w = src.getWidth(), h = src.getHeight();
            int[] px = new int[w * h];
            src.getPixels(px, 0, w, 0, 0, w, h);
            if (src != b) src.recycle();
            int[] out = emblemPixels(px, w, h, how);
            int[] bb = out == null ? null : LogoTile.bounds(out, w, h);
            if (bb == null) return null;
            int cw = bb[2] - bb[0], ch = bb[3] - bb[1];
            int[] part = new int[cw * ch];
            for (int y = 0; y < ch; y++) System.arraycopy(out, (bb[1] + y) * w + bb[0], part, y * cw, cw);
            return Bitmap.createBitmap(part, cw, ch, Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** Pure: a logo's pixels cut to its emblem (how: E_*), or null when nothing of it is left. */
    static int[] emblemPixels(int[] px, int w, int h, int how) {
        if (px == null || w <= 0 || h <= 0 || px.length < w * h) return null;
        int[] p = java.util.Arrays.copyOf(px, w * h);
        if (how == E_WHITE_MARK) whiteOnly(p);
        if (how == E_COLOUR_MARK) colourOnly(p);
        if (count(p) < w * h * 0.01f) return null;
        int[] band = topBand(p, w, h);
        if (band != null) {
            for (int y = 0; y < h; y++) {
                if (y >= band[0] && y < band[1]) continue;
                java.util.Arrays.fill(p, y * w, y * w + w, 0);
            }
        }
        if (how == E_MARK_WHITE) whiteOnly(p);
        if (how == E_MARK_LEFT) {
            // Then its left part, where a clear gap parts it from a wordmark beside it (Liga MX's ball).
            int[] cols = leftBand(p, w, h);
            if (cols != null) {
                for (int y = 0; y < h; y++) java.util.Arrays.fill(p, y * w + cols[1], y * w + w, 0);
                // and that part's top, where a wordmark runs on under it
                int[] rows = topBand(p, w, h, 1);
                if (rows != null) {
                    for (int y = 0; y < h; y++) if (y < rows[0] || y >= rows[1]) java.util.Arrays.fill(p, y * w, y * w + w, 0);
                }
            }
        }
        return count(p) < w * h * 0.004f ? null : p;
    }

    /**
     * Pure: the rows of a logo's top part ({first, past its last}) when a clear gap parts it from what is under it (a
     * wordmark), the top part being at least a third of the whole; null when nothing parts it.
     */
    static int[] topBand(int[] p, int w, int h) {
        return topBand(p, w, h, Math.max(2, Math.round(h * 0.02f)));
    }

    /** As topBand, the gap at least need rows. */
    static int[] topBand(int[] p, int w, int h, int need) {
        boolean[] full = new boolean[h];
        int first = -1, last = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((p[y * w + x] >>> 24) > 40) {
                    full[y] = true;
                    break;
                }
            }
            if (full[y]) {
                if (first < 0) first = y;
                last = y;
            }
        }
        if (first < 0) return null;
        int total = last - first + 1, run = 0;
        for (int y = first; y <= last; y++) {
            if (!full[y]) {
                run++;
                int gapStart = y - run + 1;
                if (run >= need && gapStart - first >= total / 3f) return new int[]{first, gapStart};
            } else {
                run = 0;
            }
        }
        return null;
    }

    /** Pure: the columns of a logo's left part ({first, past its last}) when a clear gap parts it from what is beside it. */
    static int[] leftBand(int[] p, int w, int h) {
        boolean[] full = new boolean[w];
        int first = -1, last = -1;
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                if ((p[y * w + x] >>> 24) > 40) {
                    full[x] = true;
                    break;
                }
            }
            if (full[x]) {
                if (first < 0) first = x;
                last = x;
            }
        }
        if (first < 0) return null;
        int total = last - first + 1, need = Math.max(2, Math.round(w * 0.02f)), run = 0;
        for (int x = first; x <= last; x++) {
            if (!full[x]) {
                run++;
                int gapStart = x - run + 1;
                if (run >= need && gapStart - first >= total * 0.12f) return new int[]{first, gapStart};
            } else {
                run = 0;
            }
        }
        return null;
    }

    /** Pure: only its white kept (light and grey), as white; the rest clear. */
    static void whiteOnly(int[] p) {
        for (int i = 0; i < p.length; i++) {
            int c = p[i], a = c >>> 24;
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            int lum = (r * 299 + g * 587 + b * 114) / 1000;
            if (a == 0 || lum < 170 || mx == 0 || (mx - mn) * 255 / mx > 70) {
                p[i] = 0;
                continue;
            }
            int keep = Math.min(255, a * Math.min(50, lum - 170) / 50);
            p[i] = keep << 24 | 0xFFFFFF;
        }
    }

    /** Pure: only its coloured parts kept (as they are); its whites, greys and blacks clear. */
    static void colourOnly(int[] p) {
        for (int i = 0; i < p.length; i++) {
            int c = p[i], a = c >>> 24;
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            if (a < 40 || mx < 40 || (mx - mn) * 255 / mx < 90) p[i] = 0;
        }
    }

    private static int count(int[] p) {
        int n = 0;
        for (int c : p) if ((c >>> 24) > 40) n++;
        return n;
    }

    // ---- colours ------------------------------------------------------------------------------------------------------

    /** A colour with no see-through. */
    static int solid(int c) {
        return 0xFF000000 | (c & 0xFFFFFF);
    }

    /** Pure: the words' colour on a ground: dark on a light one, white on a dark one. */
    static int ink(int ground) {
        int r = (ground >> 16) & 0xFF, g = (ground >> 8) & 0xFF, b = ground & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 160 ? DARK : INK;
    }

    /** As ink, white on all but the palest grounds (the looks whose words stay white on a club's bright colour). */
    static int inkHi(int ground) {
        int r = (ground >> 16) & 0xFF, g = (ground >> 8) & 0xFF, b = ground & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 205 ? DARK : INK;
    }

    /** A colour this much darker (0: as it is, 1: black). */
    static int darker(int c, float by) {
        float k = 1f - Math.max(0f, Math.min(1f, by));
        return 0xFF000000 | Math.round(((c >> 16) & 0xFF) * k) << 16 | Math.round(((c >> 8) & 0xFF) * k) << 8 | Math.round((c & 0xFF) * k);
    }

    /** A colour this much nearer white (0: as it is, 1: white). */
    static int lighter(int c, float by) {
        float k = Math.max(0f, Math.min(1f, by));
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return 0xFF000000 | Math.round(r + (255 - r) * k) << 16 | Math.round(g + (255 - g) * k) << 8 | Math.round(b + (255 - b) * k);
    }

    /** A colour as words on its own darkened block: itself if light enough, else white. */
    static int light(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 110 ? solid(c) : INK;
    }
}
