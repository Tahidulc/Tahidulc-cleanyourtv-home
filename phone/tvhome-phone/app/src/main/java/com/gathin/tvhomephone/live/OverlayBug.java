package com.gathin.tvhomephone.live;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import com.gathin.tvhomephone.R;

import com.gathin.broadcast.CompBug;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The scoreboard over the picture, drawn to fill whatever box it is given: on its own, a broadcast strip 30 dp high;
 * over the channel's own scoreboard, that box's size exactly. Wide boxes take one row (the competition, each club's
 * colour, crest and three letters, the score, the clock in minutes and seconds); boxes nearer square take two (the
 * clubs and score over the clock). F1: F1's red block, the session, the lap or the time left, and the first three with
 * their teams' colours. A goal is shown as broadcasters show one (or as the family chose: GoalLooks, each club's own
 * among them, drawn by GoalReveal): a white hit, the scorers' colour sweeping across it
 * from their side with their crest and GOAL, then on out the far side, the new score popping up and settling.
 * What folds out under it (the stats, the alerts) takes its look (StripLook). Card sets it as the clubs' own results
 * cards are: each crest on white with the club's colour down the board's end, the score over the clock on red between,
 * lighter slants drifting across the red and a shine sweeping over it now and then. In added time every look's score
 * comes alive the same way (Minimal, with no block, has the shine across it all), and the minutes added stand in a red
 * tab of their own beside the board, sliding out from behind it; back beside the clock when the board is kept too narrow.
 */
final class OverlayBug extends View implements BurnGuard.Dims {
    /** What it shows. */
    static final class Look {
        boolean f1, live;
        /** In added time: the clock past its period's end, as the board's controller (ScoreBoard) decides it; its clock beats red then. */
        boolean stoppage;
        /** In extra time, which half ("ET 1ST HALF": TwoLegs.etWords; "" otherwise): the kit boards' clock amber with it. */
        String et = "";
        String home = "", away = "", score = "", clock = "", added = "", tag = "";
        int homeColour = 0xFFFFFFFF, awayColour = 0xFFFFFFFF;
        /** Each side's kit as it is (body, second colour; 0 when not known): Tiles' background, not the toned colour above. */
        int homeBody, homeAlt, awayBody, awayAlt;
        /** F1: the session, the corner ({"LAP", "23"}, {"Q2", "08:31"}), the first drivers' codes and colours. */
        String label = "", cornerA = "", cornerB = "";
        final List<String> codes = new ArrayList<>();
        final List<Integer> colours = new ArrayList<>();
        /**
         * Before kick-off (PreKick): the clock the countdown, KICK-OFF or SOON; the words beside Homefield's mark, which
         * the kit boards draw in their own places ("" the mark alone); when KICK-OFF's pulse began (0 none).
         */
        boolean preOn;
        String pre = "";
        long preFrom;
        /** Each side's players sent off so far as the picture has shown them (RedCards): a red card beside its name each. */
        int homeReds, awayReds;

        @Override public boolean equals(Object o) {
            if (!(o instanceof Look)) return false;
            Look l = (Look) o;
            return preOn == l.preOn && pre.equals(l.pre) && preFrom == l.preFrom && et.equals(l.et) && f1 == l.f1 && live == l.live && stoppage == l.stoppage && home.equals(l.home) && away.equals(l.away)
                    && score.equals(l.score)
                    && clock.equals(l.clock) && added.equals(l.added) && tag.equals(l.tag) && homeColour == l.homeColour
                    && awayColour == l.awayColour && label.equals(l.label) && cornerA.equals(l.cornerA)
                    && cornerB.equals(l.cornerB) && codes.equals(l.codes) && colours.equals(l.colours)
                    && homeBody == l.homeBody && homeAlt == l.homeAlt && awayBody == l.awayBody && awayAlt == l.awayAlt
                    && homeReds == l.homeReds && awayReds == l.awayReds;
        }

        @Override public int hashCode() {
            return Objects.hash(f1, home, away, score, clock, label, cornerB);
        }
    }

    private static final int NAVY = 0xFF0B1640, NAVY_DEEP = 0xFF070C26, CLOCK = 0xFF050816, ADDED = com.gathin.broadcast.AddedTime.RED,
            AMBER = 0xFFFFB547, F1_RED = 0xFFE10600, DIM = 0xFFB9C1E6;
    /**
     * Card's white (a soft one, shaded to a light grey at its foot: it stays up all game), its red middle (darker at its
     * foot), the kick-off's time on the red before kick-off, and Half-Time on it.
     */
    static final int CARD_TOP = 0xFFF1F3F7, CARD_FOOT = 0xFFD3D8E1, CARD_RED = com.gathin.broadcast.AddedTime.RED,
            CARD_SOFT = 0xFFF6D3D8, CARD_HT = 0xFFFFE7A3;
    /** Card's own blue in the middle (as the clubs' results cards have it); red only in added time. */
    static final int CARD_BLUE = 0xFF2A3DC9, CARD_BLUE_FOOT = 0xFF0F1B7E, CARD_BLUE_SOFT = 0xFFC3CBF4;
    /** The 3D kits look's navy, its competition's and kits' cells (top, foot), the letters' white, its clock and its gold. */
    static final int KIT_NAVY = 0xFF10185A, KIT_COMP0 = 0xFF1B2A8F, KIT_COMP1 = 0xFF0A1250, KIT_CELL0 = 0xFF24359E,
            KIT_CELL1 = 0xFF0D1660, KIT_CODE = 0xFFF4F5FB, KIT_INK = 0xFF0E1550, KIT_CLOCK = 0xFF070B2C, KIT_GOLD = 0xFFF5C518;
    /**
     * Card's red, and every look's score in added time, alive: its slants drift a slant's period every DRIFT_MS; a shine
     * sweeps it over SHINE_MS every SHINE_EVERY_MS (in added time the first as it begins).
     */
    static final long DRIFT_MS = 6_000L, SHINE_MS = 1_200L, SHINE_EVERY_MS = 9_000L;
    /**
     * The added time's tab beside the board, in added time's one red (AddedTime.RED: the same as Card's middle, every
     * look's clock and the ADDED TIME pop-out): out over TAB_IN_MS, lit white at first over TAB_FLASH_MS.
     */
    static final int TAB_RED = com.gathin.broadcast.AddedTime.RED;
    static final long TAB_IN_MS = 400L, TAB_FLASH_MS = 600L;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG),
            image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private final Path clip = new Path();
    private final int blueTop, blueBottom;
    private final float dp;
    private Look look = new Look();
    private Style style = Style.CLASSIC;
    private Palette p;
    Bitmap homeCrest, awayCrest, comp;
    /**
     * A goal's moment (goal()), in ms from its start: the white hit to HIT_MS; the scorers' band sweeping in from BAND_IN
     * over BAND_MS, held, then out from BAND_OUT; then the new score's glow over GLOW_MS, GOAL_MS in all.
     */
    static final long HIT_MS = 360, BAND_IN = 250, BAND_MS = 700, BAND_OUT = 4620, GLOW_MS = 1400,
            GOAL_MS = BAND_OUT + BAND_MS + GLOW_MS;
    /** When the goal's moment began (0: none), or, for previews, how far into it to draw it (-1: as the time goes). */
    private long goalAt, goalFrozen = -1;
    /** The side that scored, 1 (home) or 2 (away); the glow after the band, 1 to 0; the score drawn this much bigger. */
    private int flashSide;
    private float flash, scoreZoom = 1f;
    /** The shine across the band: a soft white streak, moved across it by its matrix. */
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LinearGradient shineShader = new LinearGradient(0, 0, 1, 0,
            new int[]{0x00FFFFFF, 0x5CFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
    private final Matrix shineAt = new Matrix();

    OverlayBug(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        blueTop = c.getColor(R.color.bug_blue_top);
        blueBottom = c.getColor(R.color.bug_blue_bottom);
        text.setTypeface(plainFace);
        text.setFontFeatureSettings("tnum");
        setLayerType(LAYER_TYPE_HARDWARE, null);
        p = paletteNow();
        shine.setShader(shineShader);
    }

    /** How it looks: the choices in Settings and the player's options. */
    enum Style {
        CLASSIC("Classic"), GLASS("Glass"), LIGHT("Light"), CLUB("Club colours"), MINIMAL("Minimal"),
        CRESTS("Crests and time"), STACKED("Stacked", 1.7f), CARD("Card", 1.6f), FROSTED("Frosted glass"),
        /** Each side's kit in 3D in a cell of its own (KitSheets' frames), turning in and swaying; GOAL on gold. */
        KITS("3D kits", 1.25f),
        /**
         * The Scoreboard Lab's own boards (CompBug draws them, as on the TV): Floodlight (crisp white, the clock tucked
         * under), Split kit (each half in its club's colour, cut on an angle), Ticker (one slim line), Duo pills (two
         * pills, the clock between) and Stadium LED (amber dots, as a ground's own screen).
         */
        FLOODLIGHT(CompBug.Kind.FLOODLIGHT), SPLITKIT(CompBug.Kind.SPLITKIT), TICKER(CompBug.Kind.TICKER), DUO(CompBug.Kind.DUO),
        LED(CompBug.Kind.LED),
        /** Two kit-coloured crest tiles round a panel in the competition's colour; they pop in together and slide apart. */
        TILES(CompBug.Kind.TILES),
        /** Tiles' kits, crests and competition colour in three more shapes (KitBoards): a slanted bar, a corner card, a flat bar. */
        TILES_V2(CompBug.Kind.TILES_V2), STACK_CARD(CompBug.Kind.STACK_CARD), BROADCAST_BAR(CompBug.Kind.BROADCAST_BAR),
        /** And one round-ended capsule (KitBoards): the kits' wings with the crests, the score between, the clock in a pill under it. */
        TEAM_CAPSULE(CompBug.Kind.TEAM_CAPSULE),
        /** The Stacked card and the Broadcast Bar in a light palette of their own (KitBoards): a fixed blue, white panels. */
        SKY_STACK(CompBug.Kind.SKY_STACK), SKY_RIBBON(CompBug.Kind.SKY_RIBBON),
        /** The competition's header, a row a club in glass tinted by its kit, the clock in a tab under it (CyberGlass). */
        CYBER_GLASS(CompBug.Kind.CYBER_GLASS),
        /** Swiss Minimalist: the stacked layout flat and matte, in a tight grotesque (SwissBoard). */
        SWISS(CompBug.Kind.SWISS),
        /** Sky Sports Studio: satin white rows, the codes in their kits' colours, navy figures (SkyStudioBoard). */
        SKY_STUDIO(CompBug.Kind.SKY_STUDIO),
        /** TNT Sports Primetime: matte obsidian, each kit falling into graphite behind its code (TntBoard). */
        TNT_PRIME(CompBug.Kind.TNT_PRIME),
        /** Apple tvOS Liquid Glass: frosted rounded panels a little apart, rims of light (LiquidGlassBoard). */
        LIQUID_GLASS(CompBug.Kind.LIQUID_GLASS),
        /** Official Broadcast Satin: the kits' own colours in satin, a silver-white frame (SatinBoard). */
        BROADCAST_SATIN(CompBug.Kind.BROADCAST_SATIN),
        /** Each game in its own competition's look, with its logo (CompBug); Classic for one with no look of its own. */
        COMPETITION("By competition"),
        PL_WORLD(CompBug.Kind.PL), PL_US(CompBug.Kind.PL_US), FA_CUP(CompBug.Kind.FACUP), EFL(CompBug.Kind.EFL),
        UCL(CompBug.Kind.UCL), UEL(CompBug.Kind.UEL), UECL(CompBug.Kind.UECL), SPFL(CompBug.Kind.SPFL),
        LALIGA(CompBug.Kind.LALIGA), SERIE_A(CompBug.Kind.SERIEA), BUNDESLIGA(CompBug.Kind.BUNDESLIGA), LIGUE_1(CompBug.Kind.LIGUE1),
        EREDIVISIE(CompBug.Kind.EREDIVISIE), LIGA_PORTUGAL(CompBug.Kind.LIGAPORTUGAL), MLS(CompBug.Kind.MLS), LIGA_MX(CompBug.Kind.LIGAMX),
        RETRO_2004(CompBug.Kind.R2004), RETRO_2008(CompBug.Kind.R2008), RETRO_2012(CompBug.Kind.R2012), RETRO_2016(CompBug.Kind.R2016);

        final String label;
        /** How much taller than the others it is drawn in its own corner (Stacked: the clubs one above the other; Card: big crests). */
        final float tall;
        /** A competition's own look (CompBug), or null. */
        final CompBug.Kind kind;

        Style(String label) {
            this(label, 1f);
        }

        Style(String label, float tall) {
            this.label = label;
            this.tall = tall;
            this.kind = null;
        }

        Style(CompBug.Kind k) {
            this.label = k.label;
            this.tall = k.tall;
            this.kind = k;
        }

        static Style of(String name) {
            for (Style s : values()) if (s.name().equals(name)) return s;
            return CLASSIC;
        }
    }

    /** One look's colours. */
    private static final class Palette {
        int ground, comp, score0, score1, clock, ink, scoreInk, clockInk, dim;
        boolean strips = true, clubFill;
        /** Its ground falling to this colour at its foot (0: one colour); a sheen across its top and a fine light edge (Frosted glass). */
        int groundFoot;
        boolean sheen, edgeLine;
        /** The corners' radius as a share of the height (0.5: a pill). */
        float round = 0.2f;
        /** Added time's red (the clock's, Card's middle) and the added time's tab: AddedTime.RED but on a custom board. */
        int stoppage = ADDED, added = TAB_RED;
    }

    /**
     * A custom board's palette (BoardSpec): its base look's, with the spec's colours, corners, finish and strips; the
     * base draws it, so every moment over the board comes with it.
     */
    private static Palette palette(com.gathin.broadcast.BoardSpec s, int blueTop, int blueBottom) {
        Palette p = palette(Style.of(s.base.name()), blueTop, blueBottom);
        p.ground = s.panel;
        p.groundFoot = s.groundFoot();
        p.comp = s.comp;
        p.score0 = s.score;
        p.score1 = s.scoreFoot;
        p.clock = s.base == com.gathin.broadcast.BoardSpec.Base.MINIMAL ? 0 : s.clock;
        p.ink = s.text;
        p.scoreInk = s.scoreText;
        p.clockInk = s.clockText;
        p.dim = s.dim;
        p.round = s.radius;
        p.sheen = s.sheen();
        p.edgeLine = false;
        p.strips = s.strips && s.base != com.gathin.broadcast.BoardSpec.Base.CLUB;
        p.stoppage = s.stoppage;
        p.added = s.added;
        if (s.base == com.gathin.broadcast.BoardSpec.Base.MINIMAL) p.score0 = p.score1 = 0;
        return p;
    }

    private static Palette palette(Style s, int blueTop, int blueBottom) {
        Palette p = new Palette();
        p.ink = p.scoreInk = p.clockInk = 0xFFFFFFFF;
        p.dim = DIM;
        switch (s) {
            case GLASS:
                // See-through smoked glass, a pill, the picture showing faintly behind.
                p.ground = 0xB80B0F24;
                p.comp = 0;
                p.score0 = 0x40FFFFFF;
                p.score1 = 0x24FFFFFF;
                p.clock = 0x38000000;
                p.dim = 0xCCDDE3FF;
                p.round = 0.5f;
                break;
            case LIGHT:
                // The competition's block stays navy: its logo is drawn for dark grounds.
                p.ground = 0xFFF5F6FA;
                p.comp = NAVY;
                p.score0 = p.score1 = NAVY;
                p.clock = 0xFFE4E7F0;
                p.ink = p.clockInk = NAVY;
                p.dim = 0xFF5A6280;
                break;
            case CLUB:
                // Each side in its club's own colour, on black.
                p.ground = 0xFF0E0E10;
                p.comp = 0xFF000000;
                p.score0 = 0xFF1A1A1C;
                p.score1 = 0xFF000000;
                p.clock = 0xFF000000;
                p.dim = 0xFFB0B0B8;
                p.strips = false;
                p.clubFill = true;
                break;
            case MINIMAL:
                p.ground = 0xD9000000;
                p.comp = 0;
                p.score0 = p.score1 = 0;
                p.clock = 0;
                p.clockInk = 0xFFDDE3FF;
                p.round = 0.5f;
                break;
            case CRESTS:
                // The two crests either side of the score on deep navy, the clock in its own dark box.
                p.ground = 0xFF0A1238;
                p.comp = NAVY_DEEP;
                p.score0 = 0xFF1F3AA8;
                p.score1 = 0xFF12246E;
                p.clock = CLOCK;
                p.round = 0.3f;
                break;
            case FROSTED:
                // Frosted glass in look: solid (the channel's own scoreboard under it never shows), a silvery frost
                // falling darker to its foot, a sheen across its top, a fine light edge; the crests, the score in
                // lighter frost, the clock: no names.
                p.ground = 0xFF9AA5BA;
                p.groundFoot = 0xFF5D677D;
                p.comp = 0;
                p.score0 = 0x3DFFFFFF;
                p.score1 = 0x1FFFFFFF;
                p.clock = 0x24000000;
                p.dim = 0xFFE3E8F2;
                p.round = 0.3f;
                p.sheen = true;
                p.edgeLine = true;
                break;
            case KITS:
                // Navy, the competition's block and the kits' cells in a deeper blue, the letters on white, the clock darker.
                p.ground = KIT_NAVY;
                p.comp = 0;
                p.score0 = p.score1 = KIT_NAVY;
                p.clock = KIT_CLOCK;
                p.round = 0.08f;
                break;
            case CARD:
                // Each crest on white, the score over the clock on red between them, each club's colour at its end.
                p.ground = CARD_TOP;
                p.comp = 0;
                p.score0 = CARD_BLUE;
                p.score1 = CARD_BLUE_FOOT;
                p.clock = 0;
                p.ink = NAVY;
                p.dim = 0xFF4E5778;
                p.round = 0.08f;
                break;
            case STACKED:
                // The clubs one above the other, each with its goals in a box of its own.
                p.ground = 0xFF0E1330;
                p.comp = NAVY_DEEP;
                p.score0 = p.score1 = 0xFF1E2A66;
                p.clock = CLOCK;
                p.round = 0.16f;
                break;
            default:
                p.ground = NAVY;
                p.comp = NAVY_DEEP;
                p.score0 = blueTop;
                p.score1 = blueBottom;
                p.clock = CLOCK;
        }
        return p;
    }

    /** Its look changed (Settings, Options). */
    void style(Style s) {
        if (s == style) return;
        style = s;
        p = paletteNow();
        requestLayout();
        invalidate();
    }

    /** One of the family's own boards (My scoreboards), drawn in its base look; null for the chosen look as it is. */
    private com.gathin.broadcast.BoardSpec custom;
    private final Typeface plainFace = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);

    /** A custom board over the look (its base takes the look's place), or null to go back to the look itself. */
    void custom(com.gathin.broadcast.BoardSpec s) {
        if (s == null && custom == null) return;
        // The same board, already in its base look (a look chosen since takes it back).
        if (s != null && custom != null && style == Style.of(s.base.name()) && s.toJson().equals(custom.toJson())) return;
        custom = s == null ? null : s.copy();
        if (custom != null) style = Style.of(custom.base.name());
        text.setTypeface(custom == null ? plainFace : com.gathin.broadcast.BoardPaint.typeface(getContext(), custom.font));
        p = paletteNow();
        requestLayout();
        invalidate();
    }

    com.gathin.broadcast.BoardSpec custom() {
        return custom;
    }

    // ---- the competitions' own looks (CompBug) -----------------------------------------------------------------------

    /** The game's competition's look (By competition draws it), its name, the clubs' names, its logo in its own colours. */
    private CompBug.Kind gameKind;
    private String compName = "", homeName = "", awayName = "";
    private Bitmap compLight;
    private CompBug compBug;
    private final CompBug.Data compData = new CompBug.Data();
    private final com.gathin.broadcast.TilesBoard.TabState tilesTab = new com.gathin.broadcast.TilesBoard.TabState();

    /** The game's competition's ESPN slug ("": not known): which icon its logo is cut to. */
    private String compSlug = "";

    /** The game's competition (ESPN's slug and its name): By competition takes its look, and its logo with it. */
    void competition(String slug, String name) {
        CompBug.Kind k = CompBug.forGame(slug, name);
        compName = name == null ? "" : name;
        compSlug = slug == null ? "" : slug;
        if (k == gameKind) return;
        gameKind = k;
        if (style == Style.COMPETITION) {
            p = paletteNow();
            requestLayout();
        }
        invalidate();
    }

    /** The clubs' names (the retro looks name them), from the game. */
    void names(String home, String away) {
        String h = home == null ? "" : home, a = away == null ? "" : away;
        if (h.equals(homeName) && a.equals(awayName)) return;
        homeName = h;
        awayName = a;
        if (kind() != null) {
            requestLayout();
            invalidate();
        }
    }

    /** The clubs' full names and the short ones the scores give ("" when not known): the boards with room spell them out. */
    private String homeFull = "", homeShort = "", awayFull = "", awayShort = "";

    /**
     * The clubs' full names ("Manchester United") and short ones ("Man Utd"), from the game: where a board has more room
     * for a club's name than its code needs, the longest that fits is shown (TeamNames). Its width stays as it was.
     */
    void clubNames(String homeFull, String homeShort, String awayFull, String awayShort) {
        String hf = homeFull == null ? "" : homeFull, hs = homeShort == null ? "" : homeShort;
        String af = awayFull == null ? "" : awayFull, as = awayShort == null ? "" : awayShort;
        if (hf.equals(this.homeFull) && hs.equals(this.homeShort) && af.equals(this.awayFull) && as.equals(this.awayShort)) return;
        this.homeFull = hf;
        this.homeShort = hs;
        this.awayFull = af;
        this.awayShort = as;
        invalidate();
    }

    /**
     * The clubs' names on its own looks with a name's room (Classic's row, Stacked): the longest form that fits at the look's
     * own size, chosen again only when the look, its size, its width or the names change (TeamNames).
     */
    private final com.gathin.broadcast.TeamNames.Fit ownNames = new com.gathin.broadcast.TeamNames.Fit();
    private float nameSize;
    private final com.gathin.broadcast.TeamNames.Measure nameW = s -> measure(s, nameSize);

    /**
     * The names to draw for its own look's clubs, set size high in room (rows: a row a club); the codes when the look is
     * squeezed (k under 1: its words already smaller than their own size) and for F1 (its drivers' codes).
     */
    private void ownNames(float size, float room, boolean rows, float k) {
        nameSize = size;
        float at = k < 0.999f || look.f1 ? 0f : room;
        ownNames.choose(style, size, at, at, rows, look.f1 ? "" : homeFull, look.f1 ? "" : homeName, look.f1 ? "" : homeShort,
                look.home, look.f1 ? "" : awayFull, look.f1 ? "" : awayName, look.f1 ? "" : awayShort, look.away, nameW);
    }

    /** The names its own look drew last ({home, away}): the codes, or full or short names where they fit (tests). */
    String[] ownNamesDrawn() {
        return new String[]{ownNames.home, ownNames.away};
    }

    /** The names the competitions' kit board drew last ({home, away}) (tests). */
    String[] kitNamesDrawn() {
        return comp().namesDrawn();
    }

    /** The competition's logo in its own colours, for the looks that set it on white. */
    void competitionLight(Bitmap b) {
        compLight = b;
        invalidate();
    }

    /** The competition look drawn now (its own, or By competition's for the game's), or null (the board's own looks; F1). */
    CompBug.Kind kind() {
        if (look.f1) return null;
        return style.kind != null ? style.kind : style == Style.COMPETITION ? gameKind : null;
    }

    /** How much taller than a row it is drawn now (By competition: its competition's look's). */
    float tall() {
        CompBug.Kind k = kind();
        return k != null ? k.tall : style.tall;
    }

    private CompBug comp() {
        if (compBug == null) compBug = new CompBug(getContext());
        return compBug;
    }

    private CompBug.Data compData() {
        CompBug.Data d = compData;
        d.home = look.home;
        d.away = look.away;
        d.homeName = homeName;
        d.awayName = awayName;
        d.homeFull = homeFull;
        d.awayFull = awayFull;
        d.homeShort = homeShort;
        d.awayShort = awayShort;
        d.score = score();
        d.clock = look.clock;
        d.comp = compName;
        d.compSlug = compSlug;
        d.homeColour = look.homeColour;
        d.awayColour = look.awayColour;
        d.homeCrest = homeCrest;
        d.awayCrest = awayCrest;
        d.logo = comp;
        d.logoLight = compLight;
        d.stoppage = pulses(look);
        d.et = look.et == null ? "" : look.et;
        d.preOn = look.preOn;
        d.pre = look.pre;
        d.prePulse = look.preFrom > 0 ? com.gathin.broadcast.PreKick.pulse(System.currentTimeMillis() - look.preFrom) : 1f;
        // The band's new score glows and pops; the Lab's sets and a rolling board move the figure in instead.
        d.glow = goalSet == com.gathin.broadcast.BoardFx.GOAL_BAND && !rollsNow() ? flash : 0f;
        d.glowSide = flashSide;
        d.homeReds = look.f1 ? 0 : look.homeReds;
        d.awayReds = look.f1 ? 0 : look.awayReds;
        d.homeRedIn = redIn(true);
        d.awayRedIn = redIn(false);
        d.move = moveKind;
        d.moveAt = moveAt;
        d.before = CompBug.scores(scoreFrom);
        d.htFace = htFaceNow();
        d.figuresAway = figuresAway;
        // every look wears the kits as Tiles has them (TilesBoard.choose: the kit named for the game, else the clash rule)
        d.homeKit = tileKits()[0];
        d.awayKit = tileKits()[1];
        // Tiles and the kit boards: the competition and the minutes added (the kit boards draw them by their clocks)
        if (kind() != null && kind().kitted()) {
            // the minutes added: a tab sliding down from under the panel when announced, back up when they end
            long tabNow = android.os.SystemClock.uptimeMillis();
            boolean tabMoving = tilesTab.set(look.added, tabNow);
            d.added = tilesTab.text;
            d.addedSlide = animFrozen >= 0 ? (tilesTab.on ? 1f : 0f) : tilesTab.slide(tabNow);
            if (tabMoving && animFrozen < 0) postInvalidateOnAnimation();
            d.compKind = gameKind;
            d.pop = shown;
            d.popClosing = closing;
        }
        return d;
    }

    private com.gathin.broadcast.TilesBoard.Kit[] tileKits;
    private String tileKey = "";

    /** Tiles: the kit each side wears in this game (the kit named for it, else the clash rule), made again only when it changes. */
    private com.gathin.broadcast.TilesBoard.Kit[] tileKits() {
        String key = gameId + "|" + look.homeBody + "|" + look.homeAlt + "|" + look.awayBody + "|" + look.awayAlt + "|" + homeName + "|" + awayName;
        if (tileKits == null || !key.equals(tileKey)) {
            tileKey = key;
            tileKits = com.gathin.broadcast.TilesBoard.choose(com.gathin.broadcast.Worn.typesOf(gameId), look.homeBody != 0 ? look.homeBody : look.homeColour,
                    look.homeAlt, look.awayBody != 0 ? look.awayBody : look.awayColour, look.awayAlt, homeName, awayName);
        }
        return tileKits;
    }

    /** The kit a side wears on every look, the board's own and the competitions' alike: Tiles' (tileKits). */
    private com.gathin.broadcast.TilesBoard.Kit kitOf(boolean home) {
        return tileKits()[home ? 0 : 1];
    }

    /**
     * The pre-match line-ups' bar in this board's look (LineupsBar.theme): its style, the competition it shows (a
     * competition's own look its own, the kit boards and Sky's the game's).
     */
    com.gathin.broadcast.LineupsBar.Theme lineupsTheme() {
        CompBug.Kind k = kind();
        CompBug.Kind watched = k != null && !k.kitted() && !k.lab() ? k : gameKind;
        return com.gathin.broadcast.LineupsBar.theme(style.name(), watched, compSlug, compName);
    }

    /**
     * The on-screen notifications' lower third in this board's look (LowerThird.skin): its style, the competition it
     * shows, as the line-ups' bar has them.
     */
    com.gathin.broadcast.LowerThird.Skin lowerThirdSkin() {
        CompBug.Kind k = kind();
        CompBug.Kind watched = k != null && !k.kitted() && !k.lab() ? k : gameKind;
        return com.gathin.broadcast.LowerThird.skin(style.name(), watched, compSlug, compName);
    }

    /**
     * The line-ups card's colours (LineupsCard.Look.of) in this board's chosen style: its pop-outs' ground, words and
     * block (stripLook), for every style, the competitions' looks and the family's own boards.
     */
    com.gathin.broadcast.LineupsCard.Look lineupsLook() {
        StripLook s = stripLook();
        return com.gathin.broadcast.LineupsCard.Look.of(s.ground, s.ink, s.dim, s.block, s.light, s.round);
    }

    /** The kit a side wears for the line-ups' bar: the board's own (Tiles'). */
    com.gathin.broadcast.TilesBoard.Kit lineupsKit(boolean home) {
        return kitOf(home);
    }

    private final Path kitPath = new Path();

    /** A block in a side's kit as Tiles draws its tiles: its body, its pattern scaled to the block (BoardPaint.kit). */
    private void kitBlock(Canvas cv, com.gathin.broadcast.TilesBoard.Kit kit, float l, float t, float rr, float b) {
        com.gathin.broadcast.BoardPaint.kit(cv, fill, kitPath, kit, l, t, rr, b);
    }

    /** Its colours now: a competition look's own (it draws its grounds itself), else its look's. */
    private Palette paletteNow() {
        CompBug.Kind k = kind();
        if (k == null && team != 0) return tinted(custom != null ? palette(custom, blueTop, blueBottom) : palette(style, blueTop, blueBottom), team);
        if (k == null && custom != null) return palette(custom, blueTop, blueBottom);
        if (k == null) return palette(style, blueTop, blueBottom);
        Palette c = palette(Style.CLASSIC, blueTop, blueBottom);
        int[] st = CompBug.strip(k);
        c.ground = 0;
        c.groundFoot = 0;
        c.comp = 0;
        c.score0 = c.score1 = st[3];
        c.clock = st[0];
        c.ink = c.scoreInk = c.clockInk = st[1];
        c.dim = st[2];
        c.round = 0f;
        c.sheen = false;
        c.edgeLine = false;
        return c;
    }

    Style style() {
        return style;
    }

    /** My team's colour on the board while it plays (MyTeam; 0: the look's own), its pop-outs and strip with it. */
    private int team;

    void teamColour(int c) {
        if (c == team) return;
        team = c;
        p = paletteNow();
        strip = null;
        invalidate();
    }

    int teamColour() {
        return team;
    }

    /**
     * Pure: a look's colours in my team's colour (MyTeam): its ground deepened from it, the score in it, the words kept
     * readable on each (BoardColours.legible); a light look keeps its light ground, the score and chips in the colour.
     */
    private static Palette tinted(Palette p, int team) {
        int t = 0xFF000000 | team;
        boolean lightGround = (p.ground >>> 24) == 0xFF && com.gathin.broadcast.BoardColours.luminance(p.ground) > 0.5;
        if (!lightGround) {
            p.ground = com.gathin.broadcast.MyTeam.deeper(t, 0.45f);
            p.groundFoot = p.groundFoot == 0 ? 0 : com.gathin.broadcast.MyTeam.deeper(t, 0.6f);
            if (p.comp != 0) p.comp = com.gathin.broadcast.MyTeam.deeper(t, 0.6f);
            if (p.clock != 0 && (p.clock >>> 24) == 0xFF) p.clock = com.gathin.broadcast.MyTeam.deeper(t, 0.7f);
            p.ink = com.gathin.broadcast.BoardColours.legible(p.ink, p.ground, 4.5);
            p.clockInk = com.gathin.broadcast.BoardColours.legible(p.clockInk, p.clock != 0 && (p.clock >>> 24) == 0xFF ? p.clock : p.ground, 4.5);
            p.dim = com.gathin.broadcast.BoardColours.legible(p.dim, p.ground, 3.0);
        }
        if (p.score0 != 0 && (p.score0 >>> 24) == 0xFF) {
            p.score0 = t;
            p.score1 = com.gathin.broadcast.MyTeam.deeper(t, 0.3f);
            p.scoreInk = com.gathin.broadcast.BoardColours.legible(p.scoreInk, t, com.gathin.broadcast.MyTeam.LEAST);
        }
        return p;
    }

    Look look() {
        return look;
    }

    /** What to show; drawn again only when it changed. */
    void set(Look l) {
        if (l.equals(look)) return;
        android.view.ViewGroup.LayoutParams lp = getLayoutParams();
        int h = lp != null && lp.height > 0 ? lp.height : getHeight() > 0 ? getHeight() : Math.round(30 * dp);
        int before = natural(h);
        long now = android.os.SystemClock.uptimeMillis();
        if (look.added.isEmpty() && !l.added.isEmpty()) tabAt = now;
        if (!look.stoppage && l.stoppage) stoppageAt = now;
        // Half time and full time as they come: the board turns over, FULL TIME is stamped on it.
        long wall = System.currentTimeMillis();
        if ("HT".equals(l.clock) && !"HT".equals(look.clock) && !look.clock.isEmpty()) htAt = wall;
        if ("FT".equals(l.clock) && !"FT".equals(look.clock) && !look.clock.isEmpty()) ftAt = wall;
        // A red card more for a side: its newest card drops in beside the name (RedCards.IN_MS).
        if (l.homeReds > look.homeReds) homeRedAt = wall;
        if (l.awayReds > look.awayReds) awayRedAt = wall;
        look = l;
        // A board of a width set (over the channel's own, or as the family sized it): grown by the tab beside it while
        // there is one, its own part as it was.
        if (lp != null && lp.width > 0) {
            int w = withTab(Math.max(1, lp.width - lpTab), h);
            if (w != lp.width) {
                lp.width = w;
                setLayoutParams(lp);
            }
        }
        boolean size = natural(h) != before;
        setContentDescription(l.f1 ? "F1 " + l.label + " " + l.cornerA + " " + l.cornerB
                : l.home + " " + l.score + " " + l.away + (l.clock.isEmpty() ? "" : ", " + l.clock + " " + l.added));
        if (size) requestLayout();
        invalidate();
    }

    /** Dimmed against burn-in (BurnGuard): solid, a little darker. */
    @Override public void dim(boolean on) {
        BurnGuard.dimLayer(this, on);
    }

    /**
     * A goal for side 1 (home) or 2 (away) in its set (setFor): every game now the sequence, the GOAL band across the
     * whole board, then the scorers' crest bursting as the score rolls up, then the net (the 3D kits their own gold GOAL);
     * the family's swish on its new score, the Lab's quiet sounds each at its moment.
     */
    void goal(int side) {
        flashSide = side;
        goalAt = System.currentTimeMillis();
        goalFrozen = -1;
        // The score as it was: the new figure moves in from it (the new score comes on the board just after this).
        scoreFrom = look.score;
        goalSet = setFor(style, gameId, goalLook);
        revealClub = revealFor(goalLook, side, homeId, awayId, homeName, awayName, look);
        removeCallbacks(scoreSwish);
        for (Runnable r0 : labSounds) removeCallbacks(r0);
        boolean rolls = rollsNow();
        switch (goalSet) {
            case com.gathin.broadcast.BoardFx.GOAL_FLIP:
                postDelayed(rolls ? rollSound : flipSound, com.gathin.broadcast.BoardFx.FLIP_FROM);
                postDelayed(netSound, com.gathin.broadcast.BoardFx.MESH_AFTER_FLIP);
                break;
            case com.gathin.broadcast.BoardFx.GOAL_BURST:
                post(burstSound);
                postDelayed(rollSound, com.gathin.broadcast.BoardFx.ROLL_FROM);
                postDelayed(netSound, com.gathin.broadcast.BoardFx.MESH_AFTER_BURST);
                break;
            case com.gathin.broadcast.BoardFx.GOAL_SEQUENCE:
                // The GOAL band (the family's swoosh is the goal's own), the crest's burst as it goes, the family's swish
                // as the new score lands rolling up, then the net.
                postDelayed(burstSound, com.gathin.broadcast.BoardFx.SEQ_BURST_AT);
                postDelayed(scoreSwish, com.gathin.broadcast.BoardFx.seqSwishAt());
                postDelayed(netSound, com.gathin.broadcast.BoardFx.seqMeshAt());
                break;
            case com.gathin.broadcast.BoardFx.GOAL_REVEAL:
                // The new animations (GoalReveal): the crest's burst sound quietly on GOAL!'s burst, the family's swish as
                // the last sweep uncovers the new score; no net.
                postDelayed(burstSound, com.gathin.broadcast.GoalReveal.BURST_FROM);
                postDelayed(scoreSwish, com.gathin.broadcast.GoalReveal.swishAt());
                break;
            default:
                // Today's band: the family's swish on the new score, then the net.
                postDelayed(scoreSwish, scoreSwishAt());
                postDelayed(netSound, RIPPLE_AT);
        }
        postInvalidateOnAnimation();
    }

    // ---- the Scoreboard Lab's moments (BoardFx): the same game's the same on the TV and here ---------------------------

    /**
     * Where each side's crest (0 home, 1 away) and its part of the board were drawn this frame (empty: not drawn): a
     * burst comes out of the scorers' own crest, or over their part on a look without one.
     */
    private final RectF[] crestSeen = {new RectF(), new RectF()}, partSeen = {new RectF(), new RectF()};
    private final RectF burstAt = new RectF();

    /** The moments' drawing (its paints kept); the game on the board; the set its goals come in (BoardFx.goalSet). */
    private final com.gathin.broadcast.BoardFx fx = new com.gathin.broadcast.BoardFx();
    private String gameId;
    private int goalSet = com.gathin.broadcast.BoardFx.GOAL_BAND;
    /** The score before the goal on now (its new figure moves in from it), and how it moves now (CompBug.MOVE_*, how far). */
    private String scoreFrom = "";
    private int moveKind;
    private float moveAt = 1f;
    /** The ground's weather over the board: its sky and since when (0: none), or for previews how far in (-1: as time goes). */
    private com.gathin.broadcast.BoardFx.Sky weatherSky;
    private long weatherAt, weatherFrozen = -1;
    /** A shootout's kicks in the clock's place (null: the clock), each side's in order: true scored. */
    private List<Boolean> pensHome, pensAway;
    /** Half time's face: dark figures on a light block (white on a dark board). */
    private static final int FACE_GROUND = 0xF2F6F7FA, FACE_INK = 0xFF0B0E16;
    /** On a rolling board (Floodlight, Stadium LED) the band's new score rolls up as the band goes, over this. */
    static final long ROLL_BAND_FROM = BAND_OUT + 210, ROLL_BAND_TO = BAND_OUT + 1330;

    /**
     * The new goal animations (GoalLooks' Club animations and Generic, GoalReveal): the choice in use, the clubs' ESPN
     * ids, the animation of the goal on now and its drawing; the score drawn this frame (the one before the goal while
     * the animation covers it; null: the look's).
     */
    private String goalLook = com.gathin.broadcast.GoalLooks.DEFAULT, homeId = "", awayId = "", drawnScore;
    private com.gathin.broadcast.ClubGoals.Club revealClub;
    private final com.gathin.broadcast.GoalReveal reveal = new com.gathin.broadcast.GoalReveal();
    /** The strip's area {left, right} for a goal: the whole board, from the scorers' edge. */
    private float[] stripArea(int side, int w, int mh) {
        return new float[]{0f, w};
    }
    private final RectF revealArea = new RectF();
    /** A competition's look leaving out its score figures standing out of its row this frame (figuresAway). */
    private boolean figuresAway;

    /**
     * Pure: whether a competition's look leaves out its own score figures that stand out of its row t ms into a goal of a
     * set: while the new animations cover the row's middle (GoalReveal.middleCovered), so nothing of the score shows round
     * them and the new score comes as the last sweep passes.
     */
    static boolean figuresAway(int set, long t) {
        return set == com.gathin.broadcast.BoardFx.GOAL_REVEAL && com.gathin.broadcast.GoalReveal.middleCovered(t);
    }

    /** The family's choice of goal animation (GoalLooks' values), for the goals to come. */
    void goalLook(String key) {
        goalLook = com.gathin.broadcast.GoalLooks.of(key);
    }

    String goalLook() {
        return goalLook;
    }

    /** The clubs' ESPN ids, for their own goal animations (ClubGoals). */
    void teams(String home, String away) {
        homeId = home == null ? "" : home;
        awayId = away == null ? "" : away;
    }

    /**
     * Pure: the new animation a goal for side (1 home, 2 away) plays under a choice: the club's own (ESPN's id, else its
     * names), else the generic in its colour on the board; null when the choice is one of the boards' own.
     */
    static com.gathin.broadcast.ClubGoals.Club revealFor(String choice, int side, String homeId, String awayId, String homeName,
            String awayName, Look look) {
        boolean away = side == 2;
        return com.gathin.broadcast.GoalLooks.clubFor(choice, away ? awayId : homeId, away ? look.awayColour : look.homeColour,
                away ? awayName : homeName, away ? look.away : look.home);
    }

    /** Pure: the score a board draws t ms into a goal of a set (-1: none on): the one before under the new animations. */
    static String scoreDrawn(int set, long t, String before, String now) {
        boolean under = set == com.gathin.broadcast.BoardFx.GOAL_REVEAL && t >= 0 && t < com.gathin.broadcast.GoalReveal.TOTAL_MS
                && !com.gathin.broadcast.GoalReveal.newScore(t);
        return under && before != null && !before.isEmpty() ? before : now;
    }

    /** The score drawn now: the one before the goal while the new animations cover it, else the look's. */
    private String score() {
        return drawnScore != null ? drawnScore : look.score;
    }

    /**
     * Pure: whether the new animations play over the whole board for a look: a competition's look (its own shapes, its
     * row), a look that drew no part for the scorers, or a part too short for the crest, the motif and GOAL!.
     */
    static boolean revealWhole(CompBug.Kind kind, boolean partDrawn, float partW, float partH) {
        return kind != null || !partDrawn || partH <= 0 || partW < partH * 3.2f;
    }

    /**
     * Pure: whether the new animations over a competition's look are laid only where the look has drawn, or over its
     * whole row: the Premier League's world feed (its score stands through a gap in its row) and Ligue 1's (a corner
     * empty beside its clock), as on the TV.
     */
    static boolean revealOnShape(CompBug.Kind kind) {
        return kind != CompBug.Kind.PL && kind != CompBug.Kind.LIGUE1 && kind != CompBug.Kind.FACUP && kind != CompBug.Kind.R2004;
    }

    /**
     * The new animations t ms in (GoalReveal): over the scorers' name, the score and on to the other's end (both clubs'
     * parts as the look drew them, on one row), their own row where the clubs are one above the other, else the whole
     * board (or a competition's row); their letters from the scorers' end.
     */
    private void revealMoment(Canvas cv, int w, int h, long t, CompBug.Kind kind) {
        int side = flashSide == 2 ? 2 : 1;
        RectF own = partSeen[side - 1], other = partSeen[2 - side];
        boolean right = side == 2;
        boolean drawn = kind == null && !own.isEmpty();
        if (drawn && !other.isEmpty() && Math.abs(own.top - other.top) < 1f && Math.abs(own.bottom - other.bottom) < 1f) {
            revealArea.set(own);
            revealArea.union(other);
        } else if (drawn) {
            revealArea.set(own);
            right = false;
        }
        boolean whole = revealWhole(kind, drawn, revealArea.width(), revealArea.height());
        if (whole) {
            revealArea.set(0, 0, w, h);
            right = side == 2;
        }
        reveal.prepare(revealClub, side == 2 ? look.away : look.home, side == 2 ? awayCrest : homeCrest, right, revealArea.width(),
                revealArea.height(), text.getTypeface());
        reveal.draw(cv, revealArea.left, revealArea.top, t);
    }

    /** The game on the board (ESPN's id): its goals' set, half time's face and the shootout's place are its own, every time. */
    void game(String id) {
        gameId = id;
    }

    String game() {
        return gameId;
    }

    /**
     * Pure: the set a look shows a game's goals in: the 3D kits keep their own (the band's); every other look the game's,
     * the sequence (BoardFx.goalSet), a game known or not.
     */
    static int setFor(Style s, String gameId) {
        return setFor(s, gameId, com.gathin.broadcast.GoalLooks.DEFAULT);
    }

    /**
     * Pure: the set a look shows a game's goals in under the family's choice (GoalLooks): as today the game's own (the 3D
     * kits their band); the GOAL band, the flip or the burst on every look but the 3D kits; the new animations on every look.
     */
    static int setFor(Style s, String gameId, String choice) {
        int set = com.gathin.broadcast.GoalLooks.set(choice, com.gathin.broadcast.BoardFx.goalSet(gameId));
        if (s == Style.KITS && set != com.gathin.broadcast.BoardFx.GOAL_REVEAL) return com.gathin.broadcast.BoardFx.GOAL_BAND;
        return set;
    }

    /** Whether the look's new score rolls up into place whatever the set (Floodlight, Stadium LED). */
    private boolean rollsNow() {
        CompBug.Kind k = kind();
        return k != null && k.rolls();
    }

    /** How long the goal's moment is in its set: the band's GOAL_MS, the flip's and the burst's own, the sequence's whole. */
    private long goalLen() {
        return goalLen(goalSet);
    }

    /** Pure: how long a goal's moment is in a set. */
    static long goalLen(int set) {
        switch (set) {
            case com.gathin.broadcast.BoardFx.GOAL_FLIP: return com.gathin.broadcast.BoardFx.FLIP_MS;
            case com.gathin.broadcast.BoardFx.GOAL_BURST: return com.gathin.broadcast.BoardFx.BURST_MS;
            case com.gathin.broadcast.BoardFx.GOAL_SEQUENCE: return com.gathin.broadcast.BoardFx.seqMs();
            case com.gathin.broadcast.BoardFx.GOAL_REVEAL: return com.gathin.broadcast.GoalReveal.TOTAL_MS;
            default: return GOAL_MS;
        }
    }

    /** When the net shivers in the goal's set, in ms from the goal: after the band goes, or the Lab's own moment. */
    private long meshAt() {
        return meshAt(goalSet);
    }

    /** Pure: when the net shivers in a set: after today's band, in the flip's or the burst's own time, after the sequence's burst. */
    static long meshAt(int set) {
        switch (set) {
            case com.gathin.broadcast.BoardFx.GOAL_FLIP: return com.gathin.broadcast.BoardFx.MESH_AFTER_FLIP;
            case com.gathin.broadcast.BoardFx.GOAL_BURST: return com.gathin.broadcast.BoardFx.MESH_AFTER_BURST;
            case com.gathin.broadcast.BoardFx.GOAL_SEQUENCE: return com.gathin.broadcast.BoardFx.seqMeshAt();
            case com.gathin.broadcast.BoardFx.GOAL_REVEAL: return NO_MESH;
            default: return RIPPLE_AT;
        }
    }

    /** A set with no net's shiver (the new animations): its net "comes" long after the goal is over. */
    static final long NO_MESH = 3_600_000L;

    /** Pure: whether the GOAL band is across the board t ms into a goal of a set (its own, or the sequence's first part). */
    static boolean bandOn(int set, long t) {
        boolean has = set == com.gathin.broadcast.BoardFx.GOAL_BAND || set == com.gathin.broadcast.BoardFx.GOAL_SEQUENCE;
        return has && t >= 0 && t < BAND_OUT + BAND_MS;
    }

    /** Pure: how far into the Lab's flip or burst a goal of a set is, t ms in (the sequence's burst once the band has gone); -1: none. */
    static long labAt(int set, long t) {
        if (t < 0 || set == com.gathin.broadcast.BoardFx.GOAL_BAND || set == com.gathin.broadcast.BoardFx.GOAL_REVEAL) return -1;
        long lt = set == com.gathin.broadcast.BoardFx.GOAL_SEQUENCE ? com.gathin.broadcast.BoardFx.seqBurst(t) : t;
        long len = set == com.gathin.broadcast.BoardFx.GOAL_FLIP ? com.gathin.broadcast.BoardFx.FLIP_MS : com.gathin.broadcast.BoardFx.BURST_MS;
        return lt >= 0 && lt < len ? lt : -1;
    }

    /** Pure: how far t is from a to b, 0 to 1. */
    static float along(long t, long a, long b) {
        return t <= a ? 0f : t >= b ? 1f : (t - a) / (float) (b - a);
    }

    /** How the score's figure moves t ms into the goal (sets moveKind and moveAt): flipping, rolling, or not at all. */
    private void moveNow(long gt, boolean goalOn) {
        moveKind = 0;
        moveAt = 1f;
        if (!goalOn || look.f1 || scoreFrom == null || scoreFrom.isEmpty() || scoreFrom.equals(look.score)) return;
        // the new animations show the new score themselves
        if (goalSet == com.gathin.broadcast.BoardFx.GOAL_REVEAL) return;
        boolean rolls = rollsNow();
        if (goalSet == com.gathin.broadcast.BoardFx.GOAL_FLIP) {
            moveKind = rolls ? CompBug.MOVE_ROLL : CompBug.MOVE_FLIP;
            moveAt = com.gathin.broadcast.BoardFx.flipMove(gt);
        } else if (goalSet == com.gathin.broadcast.BoardFx.GOAL_BURST) {
            moveKind = CompBug.MOVE_ROLL;
            moveAt = com.gathin.broadcast.BoardFx.rollMove(gt);
        } else if (goalSet == com.gathin.broadcast.BoardFx.GOAL_SEQUENCE) {
            // the score as it was under the band and as the burst begins, rolling up in it
            moveKind = CompBug.MOVE_ROLL;
            moveAt = com.gathin.broadcast.BoardFx.rollMove(com.gathin.broadcast.BoardFx.seqBurst(gt));
        } else if (rolls) {
            moveKind = CompBug.MOVE_ROLL;
            moveAt = along(gt, ROLL_BAND_FROM, ROLL_BAND_TO);
        }
    }

    /** Whether the score shows half time's face now: the game picks it, from the board's turn's middle on, while HT. */
    private boolean htFaceNow() {
        if (look.f1 || gameId == null || !"HT".equals(look.clock) || !com.gathin.broadcast.BoardFx.htFace(gameId)) return false;
        // Card keeps its own Half-Time, Minimal has no block, the 3D kits their own.
        if (kind() == null && (style == Style.CARD || style == Style.MINIMAL || style == Style.KITS)) return false;
        long ht = htAt > 0 ? System.currentTimeMillis() - htAt : -1;
        return ht < 0 || ht >= HT_MS / 2;
    }

    /** The ground's weather lightly over the board for BoardFx.WEATHER_MS, its sky as it is now. */
    void weather(com.gathin.broadcast.BoardFx.Sky sky) {
        if (sky == null) return;
        weatherSky = sky;
        weatherAt = System.currentTimeMillis();
        weatherFrozen = -1;
        postInvalidateOnAnimation();
    }

    /** Previews: the weather this far in (sky null: none). */
    void weatherNow(com.gathin.broadcast.BoardFx.Sky sky, long t) {
        weatherSky = sky;
        weatherFrozen = sky == null ? -1 : t;
        weatherAt = sky == null ? 0 : System.currentTimeMillis() - Math.max(0, t);
        invalidate();
    }

    /**
     * A shootout's kicks so far beside the clock, in a tab of their own as the added time's (the games that have it,
     * pensInClock): each side's in order, true scored; null for none (the clock alone again). The board grows by the
     * tab, its own part kept, as it does for the added time.
     */
    void pens(List<Boolean> home, List<Boolean> away) {
        boolean was = pensHome != null, now = home != null && away != null;
        int before = was ? com.gathin.broadcast.BoardFx.pensCols(pensHome.size(), pensAway.size()) : 0;
        int after = now ? com.gathin.broadcast.BoardFx.pensCols(home.size(), away.size()) : 0;
        if (!was && !now) return;
        if (was && now && before == after && pensHome.equals(home) && pensAway.equals(away)) return;
        android.view.ViewGroup.LayoutParams lp = getLayoutParams();
        int h = lp != null && lp.height > 0 ? lp.height : getHeight() > 0 ? getHeight() : Math.round(30 * dp);
        int wide = natural(h);
        pensHome = now ? new ArrayList<>(home) : null;
        pensAway = now ? new ArrayList<>(away) : null;
        if (was != now || before != after) {
            if (lp != null && lp.width > 0) {
                int w = withTab(Math.max(1, lp.width - lpTab), h);
                if (w != lp.width) {
                    lp.width = w;
                    setLayoutParams(lp);
                }
            }
            if (natural(h) != wide) requestLayout();
        }
        invalidate();
    }

    /** Whether the game on the board has its shootout beside the clock (BoardFx.pensInClock), not under the board. */
    boolean pensInClock() {
        return !look.f1 && gameId != null && !gameId.isEmpty() && com.gathin.broadcast.BoardFx.pensInClock(gameId);
    }

    /** Whether a shootout's kicks are beside the clock now. */
    boolean pensShown() {
        return pensHome != null;
    }

    /** One of the Lab's quiet sounds as its moment comes (Sfx.QUIET, panned to the board); only while it is up, behind the swish's switch. */
    private void labSound(String name) {
        if (!isAttachedToWindow() || !isShown() || getAlpha() < 0.05f || !PlayerIntro.swishOn(getContext())) return;
        int[] at = new int[2];
        getLocationOnScreen(at);
        int sw = getResources().getDisplayMetrics().widthPixels;
        float pan = sw > 0 ? Math.max(-0.6f, Math.min(0.6f, ((at[0] + getWidth() / 2f) / sw * 2f - 1f) * 0.6f)) : 0f;
        com.gathin.broadcast.Sfx.play(getContext(), name, pan, com.gathin.broadcast.Sfx.QUIET);
    }

    private final Runnable netSound = () -> labSound(com.gathin.broadcast.Sfx.NET), flipSound = () -> labSound(com.gathin.broadcast.Sfx.FLIP),
            burstSound = () -> labSound(com.gathin.broadcast.Sfx.BURST), rollSound = () -> labSound(com.gathin.broadcast.Sfx.ROLL);
    private final Runnable[] labSounds = {netSound, flipSound, burstSound, rollSound};

    /** Pure: when the family's swish starts, in ms into the goal: its loudest moment on the new score's pop (the band gone). */
    static long scoreSwishAt() {
        return Math.max(0, BAND_OUT + BAND_MS - com.gathin.broadcast.Sfx.SCORE_PEAK_MS);
    }

    /** The family's swish as the new score comes out from under the band, panned to the board; only while it is up. */
    private final Runnable scoreSwish = () -> {
        if (!isAttachedToWindow() || !isShown() || getAlpha() < 0.05f || !PlayerIntro.scoreSwishOn(getContext())) return;
        int[] at = new int[2];
        getLocationOnScreen(at);
        int sw = getResources().getDisplayMetrics().widthPixels;
        float pan = sw > 0 ? Math.max(-0.6f, Math.min(0.6f, ((at[0] + getWidth() / 2f) / sw * 2f - 1f) * 0.6f)) : 0f;
        com.gathin.broadcast.Sfx.play(getContext(), com.gathin.broadcast.Sfx.SCORE, pan, 0.85f);
    };

    /** The net's shiver after the band (from RIPPLE_AT: the Lab's net, BoardFx.netMesh); half time turning over; FULL TIME stamped. */
    static final long RIPPLE_AT = BAND_OUT + BAND_MS - 150, HT_MS = 700, FT_MS = 2600;
    private long htAt, ftAt, varUntil;

    /** VAR is checking: a white line scans back and forth across the board for ms. */
    void varCheck(long ms) {
        varUntil = System.currentTimeMillis() + Math.max(0, ms);
        postInvalidateOnAnimation();
    }

    /** Previews: half time this far into its turn, FULL TIME this far into its stamp, VAR scanning (-1: none). */
    void momentsNow(long ht, long ft, boolean var) {
        long now = System.currentTimeMillis();
        htAt = ht < 0 ? 0 : now - ht;
        ftAt = ft < 0 ? 0 : now - ft;
        varUntil = var ? now + 60_000L : 0;
        invalidate();
    }

    /** Pure: whether the clock beats red: only in a half's added time, while the game is live (on every look; never F1). */
    static boolean pulses(Look l) {
        return l != null && !l.f1 && l.live && l.stoppage;
    }

    /** The clock's box beating red in added time (pulses): a red wash over (x, y, w, h), strongest on each beat. */
    private void pulse(Canvas cv, float x, float y, float w, float h, int red, int least, int most) {
        pulse(cv, x, y, w, h, red, least, most, 0f);
    }

    /** The same with round corners (Minimal's clock, which has no box of its own: a red pill behind it). */
    private void pulse(Canvas cv, float x, float y, float w, float h, int red, int least, int most, float round) {
        if (!pulses(look)) return;
        // Red and staying red: no beat, nothing flashing (least is kept for the looks' call sites, unused).
        fill.setShader(null);
        fill.setColor(red);
        fill.setAlpha(most);
        if (round > 0f) {
            r.set(x, y, x + w, y + h);
            cv.drawRoundRect(r, round, round, fill);
        } else {
            cv.drawRect(x, y, x + w, y + h, fill);
        }
        fill.setAlpha(255);
    }

    /** Pure: a heartbeat's strength at a moment, 0 to 1: two quick beats a second, as a pulse is. */
    static float heartbeat(long t) {
        float x = (t % 1000L) / 1000f;
        float a = (float) Math.exp(-Math.pow((x - 0.12f) / 0.06f, 2)), b = 0.7f * (float) Math.exp(-Math.pow((x - 0.34f) / 0.07f, 2));
        return Math.min(1f, a + b);
    }

    /** VAR checking: a bright white line sweeping back and forth across the board, a soft glow either side. */
    private void varScan(Canvas cv, int w, int h, long now) {
        float x = (float) ((now % 1600L) / 1600.0), along = x < 0.5f ? x * 2f : 2f - x * 2f;
        float lx = along * w, lw = Math.max(2f, h * 0.06f);
        fill.setShader(new LinearGradient(lx - h * 0.6f, 0, lx + h * 0.6f, 0, new int[]{0x00FFFFFF, 0x55FFFFFF, 0x00FFFFFF}, null,
                Shader.TileMode.CLAMP));
        cv.drawRect(lx - h * 0.6f, 0, lx + h * 0.6f, h, fill);
        fill.setShader(null);
        fill.setColor(0xFFFFFFFF);
        cv.drawRect(lx - lw / 2f, 0, lx + lw / 2f, h, fill);
    }

    /** FULL TIME stamped on the board, t ms in: it lands big and settles, holds, then lifts to show the final score. */
    private void fullTimeStamp(Canvas cv, int w, int h, long t) {
        float in = Math.min(1f, t / 260f), out = t > FT_MS - 400 ? (FT_MS - t) / 400f : 1f;
        float scale = 1f + 1.2f * (1f - in) * (1f - in), a = in * Math.max(0f, out);
        fill.setShader(null);
        fill.setColor(0xFF000000);
        fill.setAlpha(Math.round(170 * a));
        cv.drawRect(0, 0, w, h, fill);
        fill.setAlpha(255);
        cv.save();
        cv.scale(scale, scale, w / 2f, h / 2f);
        text.setLetterSpacing(0.18f);
        String s = "FULL TIME";
        float size = Math.min(h * 0.5f, w * 0.8f / Math.max(1f, measure(s, 1f) * 1.2f));
        float sw = measure(s, size), pad = h * 0.18f;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1.5f, h * 0.05f));
        edge.setColor(0xFFFFFFFF);
        edge.setAlpha(Math.round(255 * a));
        r.set(w / 2f - sw / 2f - pad, h * 0.16f, w / 2f + sw / 2f + pad, h * 0.84f);
        cv.drawRoundRect(r, h * 0.1f, h * 0.1f, edge);
        edge.setAlpha(255);
        edge.setStyle(Paint.Style.FILL);
        words(cv, s, w / 2f, 0, h, size, (Math.round(255 * a) << 24) | 0xFFFFFF);
        text.setLetterSpacing(0f);
        cv.restore();
    }

    /** Frosted glass's sheen: light across its top, gone by its foot. */
    private void sheen(Canvas cv, int w, int h) {
        if (sheenShade == null || sheenH != h) {
            sheenShade = new LinearGradient(0, 0, 0, h, new int[]{0x2EFFFFFF, 0x0AFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
            sheenH = h;
        }
        fill.setShader(sheenShade);
        cv.drawRect(0, 0, w, h, fill);
        fill.setShader(null);
    }

    private LinearGradient sheenShade;
    private int sheenH;

    /** Previews and tests: drawn t ms into a goal for this side (-1: no goal). */
    void goalNow(int side, long t) {
        goalNow(side, t, null);
    }

    /**
     * Previews and tests: drawn t ms into a goal for this side (-1: no goal) in the game's set (game()), its new figure
     * moving in from the score before (from; null: none to move from).
     */
    void goalNow(int side, long t, String from) {
        flashSide = side;
        goalFrozen = t;
        goalAt = t < 0 ? 0 : System.currentTimeMillis() - t;
        goalSet = setFor(style, gameId, goalLook);
        revealClub = revealFor(goalLook, side, homeId, awayId, homeName, awayName, look);
        scoreFrom = from == null ? "" : from;
        invalidate();
    }

    /** How long until the goal's band has gone (an alert waits for it), in ms; 0 when there is none. */
    long bandLeft(long now) {
        if (goalAt <= 0 || goalFrozen >= 0) return 0;
        long end = goalSet == com.gathin.broadcast.BoardFx.GOAL_BAND ? BAND_OUT + BAND_MS : goalLen();
        return Math.max(0, goalAt + end - now);
    }

    /**
     * Pure: where the goal's band is t ms into the goal, {left, right} as shares of the board's width: in from the
     * scorers' side (home's the left) as a share of the strip's area, held across it all, then sliding back into it (the way it came); {0, 0} before and after.
     */
    static float[] goalBand(long t, boolean home) {
        if (t < BAND_IN || t >= BAND_OUT + BAND_MS) return new float[]{0f, 0f};
        float in = ease((t - BAND_IN) / (float) BAND_MS), out = t < BAND_OUT ? 0f : ease((t - BAND_OUT) / (float) BAND_MS);
        // going: the whole strip slides back into the scorers' side (a home goal's to the left, an away goal's to the right)
        if (out > 0f) return home ? new float[]{0f, 1f - out} : new float[]{out, 1f};
        return home ? new float[]{0f, in} : new float[]{1f - in, 1f};
    }

    /** Pure: the new score's glow t ms into the goal, from the band's going: 1 down to 0 over GLOW_MS; 0 otherwise. */
    static float glow(long t) {
        long from = BAND_OUT + BAND_MS;
        return t < from || t >= from + GLOW_MS ? 0f : 1f - (t - from) / (float) GLOW_MS;
    }

    // ---- what folds out under it ------------------------------------------------------------------------------------

    /** What folds out under it (the stats, the alerts), in its look. */
    static final class StripLook {
        /** Its ground (the board's, made solid enough for words), its words, its quieter words, a chip's block. */
        int ground = 0xF20B1033, ink = 0xFFFFFFFF, dim = DIM, block = 0xFF1F3AA8;
        /** A light ground (Light): dark words, the clubs' colours as they are. */
        boolean light;
        /** Under a pill (Glass, Minimal): it stands a little apart, round all round, as a pill of its own. */
        boolean apart;
        /** Its corners' radius as a share of its height (the board's own), never more than 8 dp. */
        float round = 0.2f;
        /** Tiles: the watched competition's logo, faint behind its pop-outs (null: none), and how strong. */
        android.graphics.Bitmap mark;
        float markAlpha;
        /** Tiles: joined to the board with no gap, no club colour bar at its far end, its corners the tiles' (round below). */
        boolean flush;
        /** A pop-up on a light ground: the competition's icon in this colour, where it has only a white one (0: as it is). */
        int markTint;

        /** The same look in another (a pop-up's: PopUps). */
        void copyTo(StripLook o) {
            o.ground = ground;
            o.ink = ink;
            o.dim = dim;
            o.block = block;
            o.light = light;
            o.apart = apart;
            o.round = round;
            o.mark = mark;
            o.markAlpha = markAlpha;
            o.flush = flush;
            o.markTint = markTint;
        }
    }

    /** The pop-ups' look (made again for each pop-up, never while drawing). */
    private final StripLook pop = new StripLook();

    /**
     * A pop-up on screen's look (PopUps): its strips' own (the board's colours, corners and lettering), with the watched
     * competition's icon at its far end in every look (CompIcons: its icon alone, never a broadcaster's name or logo), as
     * clear as the look's own mark or clearer.
     */
    StripLook popLook() {
        stripLook().copyTo(pop);
        pop.mark = stripMark(pop.light);
        pop.markAlpha = pop.mark == null ? 0f : Math.max(0.85f, pop.markAlpha);
        // A light ground (Light, Sky): the icon in the look's own colour where it has no version of its own for light, so
        // a white one is not lost on white.
        pop.markTint = pop.mark != null && pop.light && compLight == null ? pop.block : 0;
        return pop;
    }

    /** The facts' strip before kick-off in the board's look (PreStrip.Look.of): its pop-outs', Team Capsule its pill's. */
    com.gathin.broadcast.PreStrip.Look preStripLook() {
        StripLook s = stripLook();
        CompBug.Kind k = kind();
        int pill = k == CompBug.Kind.TEAM_CAPSULE
                ? com.gathin.broadcast.KitBoards.pillColour(com.gathin.broadcast.KitBoards.capColour(gameKind, compSlug, compName)) : 0;
        return com.gathin.broadcast.PreStrip.Look.of(k, s.ground, s.ink, s.dim, pill);
    }

    /** Whether the board draws the words beside Homefield's mark itself before kick-off (the kit boards). */
    boolean drawsPre() {
        return com.gathin.broadcast.KitBoards.is(kind());
    }

    /** Its strips' look, made again only when its own look changes. */
    StripLook stripLook() {
        CompBug.Kind k = kind();
        boolean kitted = k != null && k.kitted();
        String tiles = (kitted ? gameKind + "|" + compName : "") + "|" + com.gathin.broadcast.MyTeam.colour();
        if (strip == null || stripFor != style || stripKind != k || stripCustom != custom || !tiles.equals(stripTiles)) {
            strip = k == CompBug.Kind.TILES ? tilesStrip() : kitted ? kitStrip() : k != null ? compStrip(k) : strip(style, p);
            stripTiles = tiles;
            if (k == null && custom != null) {
                // A custom board's pop-outs in its own panel, words and score cell.
                strip.ground = custom.panel;
                strip.light = custom.light();
                strip.block = (custom.score >>> 24) == 0xFF ? custom.score : strip.block;
            }
            stripFor = style;
            stripKind = k;
            stripCustom = custom;
        }
        if (kitted) {
            // the watched competition's logo faint behind them, the one for the ground they are on
            strip.mark = stripMark(strip.light);
            strip.markAlpha = com.gathin.broadcast.TilesBoard.watermark(strip.ground);
        }
        return strip;
    }

    /** The kit boards' pop-outs: their competition's colour (KitBoards.strip; the Sky boards' own white), apart from the board, rounded. */
    private StripLook kitStrip() {
        int[] c = com.gathin.broadcast.KitBoards.strip(kind(), gameKind, compName);
        StripLook s = new StripLook();
        s.ground = c[0];
        s.ink = c[1];
        s.dim = c[2];
        s.block = c[3];
        s.light = c[1] == com.gathin.broadcast.TextInk.NEAR_BLACK || c[1] == com.gathin.broadcast.KitBoards.OBSIDIAN;
        s.round = com.gathin.broadcast.KitBoards.stripRound(kind());
        return s;
    }

    private String stripTiles = "";

    /** Tiles' pop-outs: the colour of the competition being watched (TilesBoard.strip), its ink by the contrast rule. */
    private StripLook tilesStrip() {
        int[] c = com.gathin.broadcast.TilesBoard.strip(gameKind, compName);
        StripLook s = new StripLook();
        s.ground = c[0];
        s.ink = c[1];
        s.dim = c[2];
        s.block = c[3];
        s.light = c[1] == com.gathin.broadcast.TextInk.NEAR_BLACK;
        s.round = com.gathin.broadcast.TilesBoard.join(1f).round();
        s.flush = true;
        return s;
    }

    /** A competition look's strips: its own dark ground and its accent, square cornered. */
    private static StripLook compStrip(CompBug.Kind k) {
        int[] c = CompBug.strip(k);
        StripLook s = new StripLook();
        s.ground = c[0];
        s.ink = c[1];
        s.dim = c[2];
        s.block = c[3];
        s.round = 0.06f;
        return s;
    }

    private CompBug.Kind stripKind;
    private com.gathin.broadcast.BoardSpec stripCustom;
    private StripLook strip;
    private Style stripFor;

    private static StripLook strip(Style style, Palette p) {
        StripLook s = new StripLook();
        s.ground = style == Style.GLASS ? 0xEB0B0F24 : style == Style.MINIMAL ? 0xF0000000 : 0xFF000000 | p.ground;
        s.ink = p.ink;
        s.dim = p.dim;
        s.light = style == Style.LIGHT || style == Style.CARD;
        s.apart = p.round >= 0.5f;
        s.round = p.round;
        s.block = style == Style.CLUB ? 0xFFFFFFFF : style == Style.LIGHT ? NAVY : style == Style.CARD ? CARD_BLUE
                : p.score0 != 0 && (p.score0 >>> 24) == 0xFF ? p.score0 : 0x40FFFFFF;
        return s;
    }

    void crests(Bitmap home, Bitmap away, Bitmap competition) {
        int h = getHeight() > 0 ? getHeight() : Math.round(30 * dp);
        int before = natural(h);
        homeCrest = home;
        awayCrest = away;
        comp = competition;
        if (natural(h) != before) requestLayout();
        invalidate();
    }

    // ---- size ------------------------------------------------------------------------------------------------------

    /** Its width on its own at height h: its own part, and the added time's tab beside it while there is one. */
    int natural(int h) {
        boolean in = addedIn;
        addedIn = false;
        try {
            return ownNatural(h) + tabRoom(h);
        } finally {
            addedIn = in;
        }
    }

    /** Its own part's width at height h, the minutes added inside beside the clock only when addedIn. */
    private int ownNatural(int h) {
        text.setTextSize(h * 0.46f);
        CompBug.Kind kind = kind();
        if (kind != null) return Math.round(comp().natural(kind, compData(), h));
        if (style == Style.MINIMAL) return Math.round(minimalWidth(h));
        if (look.f1) {
            float w = h * 1.3f + label(h) + corner(h) + h * 0.3f;
            for (String c : look.codes) w += h * 0.16f + measure(c, h * 0.44f) + h * 0.5f;
            return Math.round(w);
        }
        if (style == Style.CRESTS || style == Style.FROSTED) return Math.round(crestsWidth(h));
        if (style == Style.STACKED) return Math.round(stackedWidth(h));
        if (style == Style.CARD) return Math.round(cardWidth(h));
        if (style == Style.KITS) return Math.round(kitsWidth(h));
        return Math.round(h + 2 * (h * 0.1f + crestW(h) + code(h)) + scoreW(h) + clockW(h));
    }

    @Override protected void onMeasure(int ws, int hs) {
        int h = MeasureSpec.getMode(hs) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(hs) : Math.round(30 * dp);
        int w = MeasureSpec.getMode(ws) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(ws) : natural(h);
        if (MeasureSpec.getMode(ws) == MeasureSpec.AT_MOST) w = Math.min(w, MeasureSpec.getSize(ws));
        setMeasuredDimension(w, h);
    }

    private float measure(String s, float size) {
        text.setTextSize(size);
        return text.measureText(s == null ? "" : s);
    }

    /** Room for the crests: none until they have loaded. */
    private float crestW(float h) {
        return homeCrest != null || awayCrest != null ? h * 0.86f : 0;
    }

    private float code(int h) {
        return Math.max(measure(look.home, h * 0.46f), measure(look.away, h * 0.46f)) + h * 0.5f;
    }

    private float scoreW(int h) {
        return Math.max(h * 1.4f, measure(look.score, h * 0.56f) + h * 0.6f);
    }

    private float clockW(int h) {
        if (look.clock.isEmpty()) return 0;
        return measure("88:88".length() >= look.clock.length() ? "88:88" : look.clock, h * 0.44f) + h * 0.6f
                + (addedInside() ? measure(look.added, h * 0.34f) + h * 0.45f : 0);
    }

    /** The minutes added drawn inside beside the clock: only when the board is too narrow for their tab beside it. */
    private boolean addedIn;

    private boolean addedInside() {
        return addedIn && !look.added.isEmpty();
    }

    private float label(int h) {
        return look.label.isEmpty() ? 0 : measure(look.label, h * 0.36f) + h * 0.6f;
    }

    private float corner(int h) {
        return measure(look.cornerA, h * 0.32f) + measure(look.cornerB, h * 0.46f) + h * 0.9f;
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------

    // ---- coming and going, as a broadcaster's ---------------------------------------------------------------------

    /** How far it is shown: 0 gone, 1 all there. Up to OPEN_AT its first block opens out of a line; then the rest wipes out of it. */
    private float shown = 1f;
    private static final float OPEN_AT = 0.3f;
    private ValueAnimator showing;
    private boolean closing;
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** In as the broadcasters' come in: its first block opens out of a thin line, then the rest wipes out to the right. */
    void open() {
        closing = false;
        kitsAt = System.currentTimeMillis();
        boolean tiles = kind() == CompBug.Kind.TILES;
        to(1f, tiles ? com.gathin.broadcast.TilesBoard.duration(true, false) : 720, null);
        if (tiles) tilesSwishSafely(true);
    }

    /** Out the same way, backwards: the rest wipes back into the first block, which closes to a line; after() once gone. */
    void close(Runnable after) {
        if (closing) return;
        closing = true;
        boolean tiles = kind() == CompBug.Kind.TILES;
        // the swish as the board goes off (the tiles side by side), after the gap has closed
        if (tiles) postDelayed(() -> tilesSwishSafely(false), com.gathin.broadcast.TilesBoard.outSwishAt(false));
        to(0f, tiles ? com.gathin.broadcast.TilesBoard.duration(false, false) : 460, after);
    }

    boolean closing() {
        return closing;
    }

    private void tilesSwishSafely(boolean in) {
        try {
            tilesSwish(in);
        } catch (RuntimeException ignored) {
            // no sound this time; the board is what matters
        }
    }

    /** Tiles' swish as it pops in or out, softly, panned to the board; none with the swish switched off. */
    private void tilesSwish(boolean in) {
        if (!PlayerIntro.swishOn(getContext()) || !in && (!isAttachedToWindow() || getAlpha() < 0.05f)) return;
        int[] at = new int[2];
        getLocationOnScreen(at);
        int sw = getResources().getDisplayMetrics().widthPixels;
        float pan = sw > 0 ? Math.max(-0.6f, Math.min(0.6f, ((at[0] + getWidth() / 2f) / sw * 2f - 1f) * 0.6f)) : 0f;
        com.gathin.broadcast.Sfx.play(getContext(), in ? com.gathin.broadcast.Sfx.TILES_IN : com.gathin.broadcast.Sfx.TILES_OUT, pan, 0.7f);
    }

    /** Previews and tests: shown this far at once. */
    void shownAt(float f) {
        if (showing != null) showing.cancel();
        shown = Math.max(0f, Math.min(1f, f));
        invalidate();
    }

    private void to(float target, long ms, Runnable after) {
        if (showing != null) showing.cancel();
        float from = shown;
        if (from == target) {
            if (target <= 0f) closing = false;
            if (after != null) after.run();
            return;
        }
        showTarget = target;
        showAfter = after;
        ValueAnimator va = ValueAnimator.ofFloat(from, target);
        va.setDuration(Math.max(1, Math.round(ms * Math.abs(target - from))));
        va.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            invalidate();
        });
        va.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator a) {
                if (cancelled) return;
                showAfter = null;
                if (target <= 0f) closing = false;
                if (after != null) after.run();
            }
        });
        showing = va;
        va.start();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        land();
    }

    /** What it was going to when the animation was cut short, and what is to run once it is there. */
    private float showTarget = 1f;
    private Runnable showAfter;

    /** An animation cut short by the view leaving the window lands where it was going, in a consistent state (never half way). */
    private void land() {
        ValueAnimator va = showing;
        if (va == null || !va.isRunning()) return;
        Runnable after = showAfter;
        showAfter = null;
        va.cancel();
        showing = null;
        shown = showTarget;
        if (showTarget <= 0f) closing = false;
        invalidate();
        if (after != null) after.run();
    }

    /** Up but not all there and nothing bringing it in: left half way by something cut short; the next show opens it. */
    boolean stuck() {
        return shown < 1f && !closing && (showing == null || !showing.isRunning());
    }

    /** Pure: the part shown at f of the way in, {left, top, right, bottom}, for a board w by h whose first block is cap wide. */
    static float[] shownPart(float f, float w, float h, float cap) {
        if (f >= 1f) return new float[]{0, 0, w, h};
        if (f <= 0f) return new float[]{0, 0, 0, 0};
        if (f < OPEN_AT) {
            float e = ease(f / OPEN_AT), half = h / 2f * e;
            return new float[]{0, h / 2f - half, cap, h / 2f + half};
        }
        float e = ease((f - OPEN_AT) / (1f - OPEN_AT));
        return new float[]{0, 0, cap + (w - cap) * e, h};
    }

    /** Fast out, settling in: a cubic. */
    private static float ease(float t) {
        float u = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - u * u * u;
    }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || shown <= 0f) return;
        // Tiles come in on their own (its tiles pop and slide, the panel grows): never wiped out of a first block.
        boolean part = shown < 1f && kind() != CompBug.Kind.TILES;
        float[] in = null;
        if (part) {
            // Its first block (the competition's square, Crests' home crest, F1's red), never more than a third of it.
            CompBug.Kind fk = kind();
            float first = fk != null ? comp().first(fk, compData(), h) : look.f1 ? h * 1.3f : style == Style.CRESTS || style == Style.FROSTED ? h * 1.25f : style == Style.STACKED ? h * 0.9f
                    : style == Style.CARD ? h * 1.29f
                    : style == Style.MINIMAL ? h * 1.2f : h;
            in = shownPart(shown, w, h, Math.min(first, w / 3f));
            cv.save();
            cv.clipRect(in[0], in[1], in[2], in[3]);
        }
        long now = System.currentTimeMillis();
        long gt = goalFrozen >= 0 ? goalFrozen : goalAt > 0 ? now - goalAt : -1;
        boolean goalOn = gt >= 0 && gt < goalLen();
        boolean band = goalSet == com.gathin.broadcast.BoardFx.GOAL_BAND;
        // The new animations (GoalReveal) over the scorers' part each look marks as it draws, the score before the goal
        // drawn under them until their last sweep covers it.
        boolean revealing = goalOn && goalSet == com.gathin.broadcast.BoardFx.GOAL_REVEAL && revealClub != null && !look.f1;
        drawnScore = scoreDrawn(revealing ? goalSet : -1, gt, scoreFrom, look.score);
        figuresAway = revealing && figuresAway(goalSet, gt);
        // The GOAL band across the board (its own set, or the sequence's first part); the Lab's flip or burst, how far in.
        boolean banding = goalOn && bandOn(goalSet, gt);
        long lab = goalOn ? labAt(goalSet, gt) : -1;
        // The scorers' side lit: the band's glow once it goes, the flip's wash, the burst's glow (the sequence's in its burst).
        flash = !goalOn ? 0f : band ? glow(gt) : lab < 0 ? 0f : goalSet == com.gathin.broadcast.BoardFx.GOAL_FLIP
                ? com.gathin.broadcast.BoardFx.washAlpha(lab) / 0.75f * 0.9f : com.gathin.broadcast.BoardFx.glowAlpha(lab) / 0.6f * 0.75f;
        // The band's new score pops up big as the band goes, and settles; in the Lab's sets (and on a rolling board) the
        // new figure moves in instead.
        scoreZoom = band && !rollsNow() ? 1f + 0.38f * flash * flash : 1f;
        moveNow(gt, goalOn);
        clip.reset();
        float rad = p.round >= 0.5f ? h / 2f : Math.min(h * p.round, 8 * dp);
        // The added time stands beside it in a tab of its own: the board's ground, its corners and a goal's band are
        // its own part's alone, the gap between see-through. Too narrow for it: the minutes back beside the clock.
        int full = w, tab = tabIn(w, h);
        addedIn = tab == 0 && tabRoom(h) > 0;
        w -= tab;
        r.set(0, 0, w, h);
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        // The net shivering after a goal, the ground's weather: when each is on.
        long mesh = gt - meshAt();
        boolean rippling = !look.f1 && gt >= 0 && mesh >= 0 && mesh < com.gathin.broadcast.BoardFx.MESH_MS;
        long wt = weatherSky == null ? -1 : weatherFrozen >= 0 ? weatherFrozen : now - weatherAt;
        boolean weathering = !look.f1 && wt >= 0 && wt < com.gathin.broadcast.BoardFx.WEATHER_MS;
        // The Lab's moments over a competition's look are kept to its own shapes (Duo's pills, Floodlight's tab under its
        // row), never the gaps between: the look drawn on a layer of its own while one is on, each moment laid only where
        // the look has drawn.
        boolean layered = kind() != null && (lab >= 0 || rippling || weathering || revealing || banding && kind() == CompBug.Kind.TILES);
        int base = layered ? cv.saveLayer(0, 0, w, h, null) : -1;
        fill.setShader(null);
        fill.setColor(p.ground);
        if (p.groundFoot != 0) fill.setShader(new LinearGradient(0, 0, 0, h, p.ground, p.groundFoot, Shader.TileMode.CLAMP));
        cv.drawRect(r, fill);
        fill.setShader(null);
        if (p.sheen) sheen(cv, w, h);
        // Half time comes in as the board turns over, a card shown its other face (HT_MS).
        long ht = htAt > 0 ? now - htAt : -1;
        boolean turning = ht >= 0 && ht < HT_MS && !look.f1;
        cv.save();
        if (turning) {
            float f = Math.abs((float) Math.cos(Math.PI * ht / HT_MS));
            cv.scale(1f, Math.max(0.04f, f), 0, h / 2f);
        }
        for (int i = 0; i < 2; i++) {
            crestSeen[i].setEmpty();
            partSeen[i].setEmpty();
        }
        CompBug.Kind ck = kind();
        if (ck != null) {
            comp().draw(cv, ck, compData(), w, h);
            // KICK-OFF pulsing in a kit board's clock: drawn again for it while it pulses
            if (look.preFrom > 0 && com.gathin.broadcast.KitBoards.is(ck) && animFrozen < 0) postInvalidateDelayed(66);
        } else if (style == Style.MINIMAL) {
            minimal(cv, w, h);
        } else if (look.f1) {
            if (w / (float) h >= 3.6f) f1Row(cv, 0, 0, w, h); else f1Two(cv, w, h);
        } else if (style == Style.CRESTS || style == Style.FROSTED) {
            if (w / (float) h >= 3.2f) crestsRow(cv, w, h); else crestsTwo(cv, w, h);
        } else if (style == Style.STACKED) {
            stacked(cv, w, h);
        } else if (style == Style.CARD) {
            card(cv, w, h);
        } else if (style == Style.KITS) {
            kitsRow(cv, w, h, now, goalOn && !revealing ? gt : -1);
        } else if (w / (float) h >= 3.6f) {
            oneRow(cv, 0, 0, w, h, true);
        } else {
            twoRows(cv, w, h);
        }
        cv.restore();
        // A competition look with a tab over or under its row: the goal's band and the rest run along its row.
        float[] row = ck != null ? CompBug.bar(ck, h) : null;
        int mh = h;
        if (row != null && (row[0] > 0.5f || row[1] < h - 0.5f)) {
            cv.save();
            cv.translate(0, row[0]);
            cv.clipRect(0, 0, w, row[1] - row[0]);
            mh = Math.max(1, Math.round(row[1] - row[0]));
        } else {
            row = null;
        }
        if (goalOn && !look.f1 && style != Style.KITS) {
            // the sequence: the GOAL band first, the burst once it has gone, the net after (below)
            if (banding) {
                int a = atop(cv, layered && kind() == CompBug.Kind.TILES, w, mh);
                goalMoment(cv, w, mh, gt);
                if (a >= 0) cv.restoreToCount(a);
            }
            if (lab >= 0) {
                int a = atop(cv, layered, w, mh);
                labGoal(cv, w, mh, lab, ck != null);
                if (a >= 0) cv.restoreToCount(a);
            }
        }
        if (revealing) {
            // kept to the look's own shapes (a competition's look on its layer), its row where it has one
            int a = atop(cv, layered && revealOnShape(ck), w, mh);
            revealMoment(cv, w, mh, gt, ck);
            if (a >= 0) cv.restoreToCount(a);
        }
        // The net shivering across the board after every goal (the Lab's net); VAR checking; FULL TIME stamped.
        if (rippling) {
            int a = atop(cv, layered, w, mh);
            fx.netMesh(cv, w, mh, mesh);
            if (a >= 0) cv.restoreToCount(a);
        }
        boolean scanning = varUntil > now && !look.f1;
        if (scanning) varScan(cv, w, mh, now);
        long ft = ftAt > 0 && !look.f1 ? now - ftAt : -1;
        boolean stamping = ft >= 0 && ft < FT_MS;
        if (stamping) fullTimeStamp(cv, w, mh, ft);
        if (row != null) cv.restore();
        // The ground's weather lightly over the board, two or three times a game.
        if (weathering) {
            int a = atop(cv, layered, w, h);
            fx.weather(cv, w, h, weatherSky, wt);
            if (a >= 0) cv.restoreToCount(a);
        }
        if (base >= 0) cv.restoreToCount(base);
        if (p.edgeLine) {
            float e = Math.max(1f, h * 0.025f);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(e);
            edge.setColor(0x8CFFFFFF);
            r.set(e / 2, e / 2, w - e / 2, h - e / 2);
            cv.drawRoundRect(r, rad, rad, edge);
            edge.setStyle(Paint.Style.FILL);
        }
        if (custom != null && ck == null) {
            com.gathin.broadcast.BoardPaint.accentLine(cv, fill, custom, w, h);
            com.gathin.broadcast.BoardPaint.border(cv, edge, custom, w, h, rad, r);
        }
        cv.restore();
        if (tab > 0 && !look.added.isEmpty()) addedTab(cv, w, full, h);
        else if (tab > 0) pensTab(cv, w, full, h);
        if (part) {
            cv.restore();
            // The wipe's leading edge, a bright line fading as it lands.
            if (shown > OPEN_AT && in[2] < full - 1) {
                float lw = Math.max(2f, 2 * dp), a = 1f - (shown - OPEN_AT) / (1f - OPEN_AT);
                edge.setColor(0xFFFFFFFF);
                edge.setAlpha(Math.round(230 * Math.max(0.25f, a)));
                cv.drawRect(in[2] - lw, 0, in[2], h, edge);
            }
        }
        if ((goalOn && goalFrozen < 0) || (weathering && weatherFrozen < 0 && !part) || ((turning || rippling || scanning || stamping) && !part)) {
            postInvalidateOnAnimation();
        }
        // A red card dropping in beside a name.
        if (!part && animFrozen < 0 && (redIn(true) < 1f || redIn(false) < 1f)) postInvalidateOnAnimation();
        // The 3D kits: every frame while they turn in, else when the sway next shows another frame.
        if (style == Style.KITS && !look.f1 && !part && animFrozen < 0) kitsNext(now);
        // Added time is red and still now: nothing on it moves, so nothing more to draw for it.
    }

    /** The next frame while alive: one at a time, however often it is drawn in between. */
    private final Runnable tick = this::invalidate;

    /** Whether its score is alive now: every look in added time (Card's middle red then); never F1. */
    private boolean aliveNow() {
        return !look.f1 && look.stoppage;
    }

    /** When to draw it again while alive: about 30 times a second; Minimal (its shine alone) not till the next shine. */
    private long nextFrame() {
        if (style != Style.MINIMAL || pulses(look)) return 33;
        long st = shineTime(animTime()), in = ((st % SHINE_EVERY_MS) + SHINE_EVERY_MS) % SHINE_EVERY_MS;
        return in < SHINE_MS ? 33 : Math.max(33, SHINE_EVERY_MS - in);
    }

    /**
     * The Lab's goal over the board, t ms in: the flip's shine sweeping it, or the burst's crest popping with rings in the
     * scorers' colour; on a competition's look (which lights no side of its own) the scorers' end washed in their colour.
     */
    private void labGoal(Canvas cv, int w, int h, long t, boolean compLook) {
        boolean home = flashSide != 2;
        int colour = home ? look.homeColour : look.awayColour;
        if (goalSet == com.gathin.broadcast.BoardFx.GOAL_FLIP) {
            if (compLook) wash(cv, w, h, home, colour, com.gathin.broadcast.BoardFx.washAlpha(t));
            fx.shineSweep(cv, w, h, t);
        } else {
            if (compLook) wash(cv, w, h, home, colour, com.gathin.broadcast.BoardFx.glowAlpha(t));
            // Out of the scorers' own crest on the board, settling back into it; on a look without one (or before it has
            // come), over their part, fading once it has popped so their letters show again.
            RectF crest = crestSeen[home ? 0 : 1], part = partSeen[home ? 0 : 1];
            boolean own = !crest.isEmpty();
            if (own) burstAt.set(crest);
            else if (!part.isEmpty()) burstAt.set(part);
            else sideOf(w, h, home, burstAt);
            float rad = own ? crest.width() / 2f : Math.min(burstAt.height(), h) * 0.36f, a = own ? 1f : burstFade(t);
            if (a <= 0f) return;
            if (a < 1f) cv.saveLayerAlpha(0, 0, w, h, Math.round(255 * a));
            fx.crestBurst(cv, burstAt.centerX(), burstAt.centerY(), rad, home ? homeCrest : awayCrest, colour, t);
            if (a < 1f) cv.restore();
        }
    }

    /** Pure: a burst's strength t ms in on a look with no crest of the scorers' own: whole until it has popped, then fading. */
    static float burstFade(long t) {
        long from = com.gathin.broadcast.BoardFx.POP_MS + 100, to = from + 800;
        return t <= from ? 1f : t >= to ? 0f : 1f - (t - from) / (float) (to - from);
    }

    /**
     * The scorers' part of the board, as the TV's: their end of a long board, their row of one nearer square (where the
     * board has not said where it drew them).
     */
    private static void sideOf(int w, int h, boolean home, RectF out) {
        if (w / (float) h < 2.2f) out.set(0, home ? 0 : h / 2f, w * 0.62f, home ? h / 2f : h);
        else if (home) out.set(0, 0, w * 0.36f, h);
        else out.set(w * 0.64f, 0, w, h);
    }

    /** Laying a moment only where the board has drawn (its look's own shapes, on their layer). */
    private final Paint atop = new Paint();

    {
        atop.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP));
    }

    /** A layer for a moment laid only where the look has drawn (on: the look is on its own layer); -1 for none. */
    private int atop(Canvas cv, boolean on, float w, float h) {
        return on ? cv.saveLayer(0, 0, w, h, atop) : -1;
    }

    /** A side's crest in its own place on the board, that place kept for the burst. */
    private void drawCrest(Canvas cv, boolean home, Bitmap crest, float x, float y, float size) {
        crestSeen[home ? 0 : 1].set(x, y, x + size, y + size);
        if (custom != null) com.gathin.broadcast.BoardPaint.crestBack(cv, fill, custom, x, y, size);
        drawImage(cv, crest, x, y, size);
    }

    /** The scorers' end of a competition's look washed lightly in their colour, clear of the score in the middle. */
    private void wash(Canvas cv, int w, int h, boolean home, int colour, float alpha) {
        fx.sideWash(cv, home ? 0 : w * 0.64f, 0, home ? w * 0.36f : w, h, colour, alpha * 0.5f);
    }

    /** The goal's hit and band over the board, t ms in: the scorers' colour, their crest and GOAL, a shine across it. */
    private void goalMoment(Canvas cv, int w, int h, long t) {
        boolean home = flashSide != 2;
        float[] b = goalBand(t, home);
        float[] ar = stripArea(home ? 1 : 2, w, h);
        float aW = ar[1] - ar[0], left = ar[0] + b[0] * aW, right = ar[0] + b[1] * aW;
        if (right - left >= 0.5f) {
            int colour = home ? look.homeColour : look.awayColour;
            cv.save();
            cv.clipRect(left, 0, right, h);
            fill.setShader(null);
            fill.setColor(colour);
            cv.drawRect(0, 0, w, h, fill);
            // Lit from above and darker at its foot, as a broadcaster's band is.
            if (bandShade == null || bandShadeH != h) {
                bandShade = new LinearGradient(0, 0, 0, h, new int[]{0x2EFFFFFF, 0x00FFFFFF, 0x00000000, 0x38000000},
                        new float[]{0f, 0.42f, 0.58f, 1f}, Shader.TileMode.CLAMP);
                bandShadeH = h;
            }
            fill.setShader(bandShade);
            cv.drawRect(0, 0, w, h, fill);
            fill.setShader(null);
            // The crest and GOAL in the middle, drifting in with the band and on out with it.
            float in = ease((t - BAND_IN) / (float) BAND_MS), out = t < BAND_OUT ? 0f : ease((t - BAND_OUT) / (float) BAND_MS);
            float slide = home ? right - ar[1] : left - ar[0];
            Bitmap crest = home ? homeCrest : awayCrest;
            text.setLetterSpacing(0.16f);
            float size = Math.min(h * 0.5f, 28 * dp), word = measure("GOAL", size), cs = crest != null ? h * 0.72f : 0f, gap = cs > 0 ? h * 0.24f : 0f;
            float need = cs + gap + word, k = Math.min(1f, aW * 0.84f / Math.max(1f, need));
            float x = ar[0] + (aW - need * k) / 2f + slide;
            if (crest != null) drawImage(cv, crest, x, (h - cs * k) / 2f, cs * k);
            wordsFrom(cv, "GOAL", x + (cs + gap) * k, 0, h, size * k, ink(colour));
            text.setLetterSpacing(0f);
            // A shine across it now and then while it is held.
            long held = t - BAND_IN - BAND_MS;
            if (held >= 0 && t < BAND_OUT) {
                float sw = Math.max(h * 1.4f, w * 0.2f), s = (held % 1300L) / 1300f;
                shineAt.setScale(sw, 1f);
                shineAt.postSkew(-0.5f, 0f);
                shineAt.postTranslate(-sw + (w + sw + h) * s, 0f);
                shineShader.setLocalMatrix(shineAt);
                cv.drawRect(left, 0, right, h, shine);
            }
            cv.restore();
        }
        if (t < HIT_MS) {
            // The hit: the whole board white for an instant.
            fill.setShader(null);
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha(Math.round(170 * (float) Math.sin(Math.PI * t / HIT_MS)));
            cv.drawRect(0, 0, w, h, fill);
            fill.setAlpha(255);
        }
    }

    /** The clubs, the score and the clock along one row in (x, y, w, h). */
    private void oneRow(Canvas cv, float x, float y, float w, float h, boolean withClock) {
        int hi = Math.round(h);
        boolean crests = true, compBlock = true;
        float codeW = code(hi), strip = h * 0.1f, crestW = crestW(h), score = scoreW(hi), clock = withClock ? clockW(hi) : 0;
        // A pixel's grace: its own width is the sum rounded.
        float room = w + 1.5f;
        float need = h + 2 * (strip + crestW + codeW) + score + clock;
        if (p.round >= 0.5f) need += h * 0.36f;
        if (need > room && crestW > 0) {
            crests = false;
            need -= 2 * crestW;
        }
        if (need > room) {
            compBlock = false;
            need -= h;
        }
        float k = need > room ? Math.max(0.05f, w / need) : 1f;
        float extra = Math.max(0, w - need * k);
        codeW = codeW * k + extra / 2;
        strip *= k;
        score *= k;
        clock *= k;
        float cx = x;
        if (p.round >= 0.5f) cx += h * 0.18f;
        if (compBlock) {
            if (p.comp != 0) {
                fill.setColor(p.comp);
                cv.drawRect(cx, y, cx + h, y + h, fill);
            }
            if (comp != null) drawComp(cv, cx + h * 0.16f, y + h * 0.16f, h * 0.68f);
            else words(cv, look.tag, cx + h / 2, y, h, h * 0.3f, p.dim);
            cx += h;
        }
        // the clubs' full names where the row has the room for them, else their short names, else their codes
        ownNames(h * 0.46f, codeW - h * 0.5f - redRoom(h * 0.46f * k), false, k);
        cx = side(cv, cx, y, h, strip, crests ? crestW : 0, codeW, k, true);
        // The score on its own block.
        scoreBlock(cv, cx, y, score, h);
        score(cv, score(), scoreFrom, cx + score / 2, y, h, h * 0.56f * k * scoreZoom, p.scoreInk);
        cx += score;
        cx = side(cv, cx, y, h, strip, crests ? crestW : 0, codeW, k, false);
        if (withClock && clock > 0) clock(cv, cx, y, x + w - cx, h, k);
    }

    /** The score's block in the look's colours (none in Minimal's), alive in added time (Card's always). */
    private void scoreBlock(Canvas cv, float x, float y, float w, float h) {
        if (htFaceNow()) {
            // Half time's face: the block turned over, light, its figures dark.
            fill.setShader(null);
            fill.setColor(FACE_GROUND);
            cv.drawRect(x, y, x + w, y + h, fill);
            return;
        }
        if (p.score0 == 0 && p.score1 == 0) return;
        // Card: its blue, turning red in added time: added time's one red, flat, as the tab and the ADDED TIME pop-out.
        boolean red = style == Style.CARD && look.stoppage;
        int a = red ? p.stoppage : p.score0, b = red ? p.stoppage : p.score1;
        if (scoreShade == null || shadeY != y || shadeH != h || shadeA != a || shadeB != b) {
            scoreShade = new LinearGradient(0, y, 0, y + h, a, b, Shader.TileMode.CLAMP);
            shadeY = y;
            shadeH = h;
            shadeA = a;
            shadeB = b;
        }
        fill.setShader(scoreShade);
        cv.drawRect(x, y, x + w, y + h, fill);
        fill.setShader(null);
        alive(cv, x, y, w, h);
    }

    private LinearGradient scoreShade, bandShade;
    private float shadeY, shadeH;
    private int shadeA, shadeB, bandShadeH;

    /** The words' colour on a club's side as it glows in its colour after a goal: dark on a light glow, else as ever. */
    private int litInk(int colour, boolean lit) {
        if (!lit || flash <= 0f) return p.ink;
        float a = 200 * flash / 255f;
        int g = p.ground;
        int r = Math.round(((g >> 16) & 0xFF) * (1 - a) + ((colour >> 16) & 0xFF) * a);
        int gr = Math.round(((g >> 8) & 0xFF) * (1 - a) + ((colour >> 8) & 0xFF) * a);
        int b = Math.round((g & 0xFF) * (1 - a) + (colour & 0xFF) * a);
        return ink(0xFF000000 | r << 16 | gr << 8 | b);
    }

    /** One club's part: (home) strip, crest, code; (away) code, crest, strip. Returns where it ends. */
    private float side(Canvas cv, float cx, float y, float h, float strip, float crestW, float codeW, float k, boolean home) {
        // the kit it wears, as Tiles has it (TilesBoard.choose): its body for its colour, its pattern on its strip
        com.gathin.broadcast.TilesBoard.Kit kit = kitOf(home);
        int colour = 0xFF000000 | kit.body;
        float width = strip + crestW + codeW;
        partSeen[home ? 0 : 1].set(cx, y, cx + width, y + h);
        if (flash > 0 && flashSide == (home ? 1 : 2)) {
            fill.setColor(colour);
            fill.setAlpha(Math.round(200 * flash));
            cv.drawRect(cx, y, cx + width, y + h, fill);
            fill.setAlpha(255);
        }
        Bitmap crest = home ? homeCrest : awayCrest;
        String code = home ? ownNames.home : ownNames.away;
        int ink = litInk(colour, flashSide == (home ? 1 : 2));
        if (p.clubFill) {
            // The whole side in its kit (Tiles' colours and pattern), its letters in the kit's ink, on the soft shade a
            // tile puts behind its code where the kit's colours are mid-tones.
            kitBlock(cv, kit, cx, y, cx + width, y + h);
            com.gathin.broadcast.TextInk.Pick ci = com.gathin.broadcast.TilesBoard.codeInk(kit);
            ink = ci.ink;
            if (ci.scrim != 0 && code != null && !code.isEmpty()) {
                float size = h * 0.46f * k, sw = measure(code, size) + size * 0.59f, sh = size * 1.3f;
                float mx = home ? cx + strip + crestW + codeW / 2 : cx + codeW / 2, my = y + h / 2;
                // where the name stands beside its red cards
                float[] pl = namePlace(code, mx, size, codeW - h * 0.25f * k, home);
                if (pl != null) {
                    sw = pl[1] + size * 0.59f;
                    mx = pl[0] + pl[1] / 2f;
                }
                fill.setColor(ci.scrim);
                r.set(mx - sw / 2, my - sh / 2, mx + sw / 2, my + sh / 2);
                cv.drawRoundRect(r, sh * 0.3f, sh * 0.3f, fill);
            }
        }
        if (home) {
            if (p.strips) kitBlock(cv, kit, cx, y, cx + strip, y + h);
            if (crestW > 0 && crest != null) drawCrest(cv, home, crest, cx + strip + crestW * 0.14f, y + (h - crestW * 0.72f) / 2, crestW * 0.72f);
            teamWords(cv, code, cx + strip + crestW + codeW / 2, y, h, h * 0.46f * k, ink, codeW - h * 0.25f * k, true);
        } else {
            teamWords(cv, code, cx + codeW / 2, y, h, h * 0.46f * k, ink, codeW - h * 0.25f * k, false);
            if (crestW > 0 && crest != null) drawCrest(cv, home, crest, cx + codeW + crestW * 0.14f, y + (h - crestW * 0.72f) / 2, crestW * 0.72f);
            if (p.strips) kitBlock(cv, kit, cx + codeW + crestW, y, cx + width, y + h);
        }
        return cx + width;
    }

    /** The clock's box: minutes and seconds, the minutes added on red; HT in amber. */
    private void clock(Canvas cv, float x, float y, float w, float h, float k) {
        if (p.clock != 0) {
            fill.setColor(p.clock);
            cv.drawRect(x, y, x + w, y + h, fill);
        }
        // In added time: the clock's box beats red, about once a second.
        pulse(cv, x, y, w, h, p.stoppage, 60, 255);
        int colour = "HT".equals(look.clock) ? AMBER : look.live ? p.clockInk : p.dim;
        if (!addedInside()) {
            words(cv, look.clock, x + w / 2, y, h, h * 0.44f * k, colour);
            return;
        }
        float cw = measure(look.clock, h * 0.44f * k), aw = measure(look.added, h * 0.34f * k) + h * 0.3f;
        float start = x + (w - cw - aw - h * 0.15f) / 2;
        words(cv, look.clock, start + cw / 2, y, h, h * 0.44f * k, colour);
        float ax = start + cw + h * 0.15f;
        fill.setColor(p.stoppage);
        r.set(ax, y + h * 0.24f, ax + aw, y + h * 0.76f);
        cv.drawRoundRect(r, h * 0.08f, h * 0.08f, fill);
        words(cv, look.added, ax + aw / 2, y, h, h * 0.34f * k, 0xFFFFFFFF);
    }

    /** Nearer square: the clubs and the score above, the competition and the clock below. */
    private void twoRows(Canvas cv, int w, int h) {
        float top = h * 0.58f;
        clubsRow(cv, w, top);
        float y = top, bh = h - top;
        fill.setColor(p.clock != 0 ? p.clock : p.ground);
        cv.drawRect(0, y, w, h, fill);
        if (comp != null) drawComp(cv, bh * 0.18f, y + bh * 0.12f, bh * 0.76f);
        else if (!look.tag.isEmpty()) words(cv, look.tag, bh * 1.1f, y, bh, bh * 0.42f, p.dim);
        clock(cv, w * 0.3f, y, w * 0.7f, bh, 1.25f);
    }

    private void clubsRow(Canvas cv, int w, float h) {
        // Without the competition's block (it moves below): the clubs and the score across the width.
        float codeW = code(Math.round(h)), strip = h * 0.1f, crestW = crestW(h), score = scoreW(Math.round(h));
        float need = 2 * (strip + crestW + codeW) + score;
        boolean crests = need <= w + 1.5f;
        if (!crests) need -= 2 * crestW;
        float k = need > w + 1.5f ? Math.max(0.05f, w / need) : 1f;
        float extra = Math.max(0, w - need * k);
        ownNames(h * 0.46f, codeW * k + extra / 2 - h * 0.5f - redRoom(h * 0.46f * k), false, k);
        float cx = side(cv, 0, 0, h, strip * k, crests ? crestW : 0, codeW * k + extra / 2, k, true);
        scoreBlock(cv, cx, 0, score * k, h);
        score(cv, score(), scoreFrom, cx + score * k / 2, 0, h, h * 0.56f * k * scoreZoom, p.scoreInk);
        side(cv, cx + score * k, 0, h, strip * k, crests ? crestW : 0, codeW * k + extra / 2, k, false);
    }

    /** F1 along one row: the red block, the session, the corner, the first three. */
    private void f1Row(Canvas cv, float x, float y, float w, float h) {
        float cx = x;
        fill.setColor(F1_RED);
        cv.drawRect(cx, y, cx + h * 1.3f, y + h, fill);
        text.setTextSkewX(-0.2f);
        words(cv, "F1", cx + h * 0.65f, y, h, h * 0.5f, 0xFFFFFFFF);
        text.setTextSkewX(0);
        cx += h * 1.3f;
        float lw = label(Math.round(h));
        if (lw > 0) {
            words(cv, look.label, cx + lw / 2, y, h, h * 0.36f, p.ink);
            cx += lw;
        }
        float cw = corner(Math.round(h));
        if (p.clock != 0) {
            fill.setColor(p.clock);
            cv.drawRect(cx, y, cx + cw, y + h, fill);
        }
        float aw = measure(look.cornerA, h * 0.32f);
        words(cv, look.cornerA, cx + h * 0.35f + aw / 2, y, h, h * 0.32f, p.dim);
        words(cv, look.cornerB, cx + h * 0.55f + aw + measure(look.cornerB, h * 0.46f) / 2, y, h, h * 0.46f, p.clockInk);
        cx += cw + h * 0.15f;
        drivers(cv, cx, y, x + w - cx, h);
    }

    private void f1Two(Canvas cv, int w, int h) {
        float top = h * 0.5f;
        f1Row(cv, 0, 0, w, top);
        fill.setColor(p.comp != 0 ? p.comp : p.ground);
        cv.drawRect(0, top, w, h, fill);
        drivers(cv, h * 0.15f, top, w - h * 0.15f, h - top);
    }

    private void drivers(Canvas cv, float x, float y, float w, float h) {
        float cx = x;
        for (int i = 0; i < look.codes.size(); i++) {
            float cw = h * 0.16f + measure(look.codes.get(i), h * 0.44f) + h * 0.5f;
            if (cx + cw > x + w + 1) break;
            words(cv, String.valueOf(i + 1), cx + h * 0.12f, y, h, h * 0.3f, p.dim);
            fill.setColor(i < look.colours.size() ? look.colours.get(i) : F1_RED);
            cv.drawRect(cx + h * 0.26f, y + h * 0.24f, cx + h * 0.26f + h * 0.08f, y + h * 0.76f, fill);
            words(cv, look.codes.get(i), cx + h * 0.42f + measure(look.codes.get(i), h * 0.44f) / 2, y, h, h * 0.44f, p.ink);
            cx += cw;
        }
    }

    /** Minimal: one line on a dark pill, "LIV 2–1 MUN   67:23" (F1: "F1  LAP 23   NOR VER LEC"). */
    private String[] minimalParts() {
        if (look.f1) {
            StringBuilder d = new StringBuilder();
            for (String c : look.codes) d.append(d.length() == 0 ? "" : " ").append(c);
            return new String[]{"F1", (look.cornerA + " " + look.cornerB).trim(), d.toString()};
        }
        return new String[]{look.home + "  " + score() + "  " + look.away, look.clock, addedInside() ? look.added : ""};
    }

    private float minimalWidth(int h) {
        String[] m = minimalParts();
        float w = h * 0.9f + measure(m[0], h * 0.48f) + measure(m[1], h * 0.44f) + h * 0.7f;
        if (!m[2].isEmpty()) w += measure(m[2], h * 0.38f) + h * 0.5f;
        return w;
    }

    private void minimal(Canvas cv, int w, int h) {
        String[] m = minimalParts();
        // No block of its own: in added time its clock's pill is red (steady), nothing sweeping across it.
        if (w / (float) h < 3.6f) {
            // A squarer place: the clubs and score over the clock.
            float top = h * 0.55f;
            float k1 = Math.min(1f, w * 0.9f / Math.max(1f, measure(m[0], top * 0.62f)));
            minimalLine(cv, m[0], w / 2f, h * 0.04f, top, top * 0.62f * k1, look.f1 ? F1_RED : p.ink);
            String under = (m[1] + (m[2].isEmpty() ? "" : "  " + m[2])).trim();
            float bh = h - top;
            float k2 = Math.min(1f, w * 0.9f / Math.max(1f, measure(under, bh * 0.62f)));
            // In added time a red pill beats behind its clock.
            float uw = measure(under, bh * 0.62f * k2), pad = bh * 0.22f;
            pulse(cv, w / 2f - uw / 2f - pad, top - h * 0.04f + bh * 0.12f, uw + 2 * pad, bh * 0.76f, p.stoppage, 70, 255, bh * 0.38f);
            int ink = "HT".equals(look.clock) ? AMBER : p.clockInk;
            words(cv, under, w / 2f, top - h * 0.04f, bh, bh * 0.62f * k2, ink);
            return;
        }
        float natural = minimalWidth(h), k = natural > w + 1.5f ? Math.max(0.05f, w / natural) : 1f;
        float x = (w - natural * k) / 2 + h * 0.45f * k;
        float a = measure(m[0], h * 0.48f * k);
        minimalLine(cv, m[0], x + a / 2, 0, h, h * 0.48f * k, look.f1 ? F1_RED : p.ink);
        x += a + h * 0.7f * k;
        float b = measure(m[1], h * 0.44f * k);
        // In added time a red pill beats behind its clock.
        pulse(cv, x - h * 0.2f * k, h * 0.2f, b + h * 0.4f * k, h * 0.6f, p.stoppage, 70, 255, h * 0.3f);
        int clockInk = "HT".equals(look.clock) ? AMBER : flash > 0 ? (flashSide == 1 ? look.homeColour : look.awayColour) : p.clockInk;
        words(cv, m[1], x + b / 2, 0, h, h * 0.44f * k, clockInk);
        x += b + h * 0.5f * k;
        if (!m[2].isEmpty()) {
            float c = measure(m[2], h * 0.38f * k);
            words(cv, m[2], x + c / 2, 0, h, h * 0.38f * k, look.f1 ? p.dim : p.stoppage);
        }
    }

    // ---- Crests and time --------------------------------------------------------------------------------------------

    /** One club's cell: its crest, or its three letters while the crest has not come. */
    private float crestCell(float h, boolean home) {
        if ((home ? homeCrest : awayCrest) != null) return h * 1.05f;
        return Math.max(h * 1.05f, measure(home ? look.home : look.away, h * 0.42f) + h * 0.4f);
    }

    private float crestsWidth(int h) {
        return h * 0.2f + crestCell(h, true) + scoreW(h) + crestCell(h, false) + h * 0.2f + clockW(h);
    }

    /** Crests and time along one row: each club's crest either side of the score, its colour at the crest's foot, the clock after. */
    private void crestsRow(Canvas cv, int w, int h) {
        float pad = h * 0.2f, hc = crestCell(h, true), ac = crestCell(h, false), score = scoreW(h), clock = clockW(h);
        float need = pad + hc + score + ac + pad + clock;
        float k = need > w + 1.5f ? Math.max(0.05f, w / need) : 1f;
        float extra = Math.max(0, w - need * k);
        pad *= k;
        hc *= k;
        ac *= k;
        clock *= k;
        // Any room over goes to the score.
        score = score * k + extra;
        float cx = pad;
        crestSide(cv, cx, 0, hc, h, true);
        cx += hc;
        scoreBlock(cv, cx, 0, score, h);
        score(cv, score(), scoreFrom, cx + score / 2, 0, h, h * 0.56f * k * scoreZoom, p.scoreInk);
        cx += score;
        crestSide(cv, cx, 0, ac, h, false);
        cx += ac + pad;
        if (clock > 0) clock(cv, cx, 0, w - cx, h, k);
    }

    /** Nearer square: the crests and the score above, the clock across the foot. */
    private void crestsTwo(Canvas cv, int w, int h) {
        float top = h * 0.62f, hc = crestCell(top, true), ac = crestCell(top, false), score = scoreW(Math.round(top));
        float need = hc + score + ac, k = need > w + 1.5f ? Math.max(0.05f, w / need) : 1f;
        float cx = Math.max(0, w - need * k) / 2;
        crestSide(cv, cx, 0, hc * k, top, true);
        cx += hc * k;
        scoreBlock(cv, cx, 0, score * k, top);
        score(cv, score(), scoreFrom, cx + score * k / 2, 0, top, top * 0.56f * k * scoreZoom, p.scoreInk);
        cx += score * k;
        crestSide(cv, cx, 0, ac * k, top, false);
        fill.setColor(p.clock != 0 ? p.clock : p.ground);
        cv.drawRect(0, top, w, h, fill);
        if (!look.clock.isEmpty()) clock(cv, 0, top, w, h - top, 1.25f);
    }

    /** One club's crest (its letters until the crest comes) with its colour as a line at the foot; lit as it scores. */
    private void crestSide(Canvas cv, float x, float y, float w, float h, boolean home) {
        com.gathin.broadcast.TilesBoard.Kit kit = kitOf(home);
        int colour = 0xFF000000 | kit.body;
        partSeen[home ? 0 : 1].set(x, y, x + w, y + h);
        if (flash > 0 && flashSide == (home ? 1 : 2)) {
            fill.setColor(colour);
            fill.setAlpha(Math.round(200 * flash));
            cv.drawRect(x, y, x + w, y + h, fill);
            fill.setAlpha(255);
        }
        Bitmap crest = home ? homeCrest : awayCrest;
        float size = Math.min(w, h) * 0.7f;
        int ink = litInk(colour, flashSide == (home ? 1 : 2));
        // its red cards beside the crest on the score's side, the crest giving way for them (RedCards)
        float cap = capOf(h * 0.42f);
        float[] room = crest != null ? crestRoom(home, x + w * 0.06f, x + w * 0.94f, cap) : null;
        if (crest != null && room != null) {
            float s2 = Math.min(size, room[1] - room[0]);
            drawCrest(cv, home, crest, (room[0] + room[1] - s2) / 2f, y + h * 0.1f + (size - s2) / 2f, s2);
            com.gathin.broadcast.RedCards.draw(cv, room[2], y + h * 0.1f + size / 2f, cap * room[3], home ? look.homeReds : look.awayReds,
                    redIn(home), ink);
        } else if (crest != null) drawCrest(cv, home, crest, x + (w - size) / 2, y + h * 0.1f, size);
        else teamWords(cv, home ? look.home : look.away, x + w / 2, y - h * 0.04f, h, h * 0.42f, ink, w - h * 0.1f, home);
        kitBlock(cv, kit, x + w * 0.2f, y + h * 0.86f, x + w * 0.8f, y + h * 0.93f);
    }

    // ---- Stacked ---------------------------------------------------------------------------------------------------

    /** The clock's column beside the two clubs: minutes and seconds over the minutes added. */
    private float stackedClockW(int h) {
        if (look.clock.isEmpty()) return 0;
        float c = measure("88:88".length() >= look.clock.length() ? "88:88" : look.clock, h * 0.3f);
        float a = addedInside() ? measure(look.added, h * 0.22f) + h * 0.3f : 0;
        return Math.max(c, a) + h * 0.5f;
    }

    private float stackedRowsW(float r) {
        return r * 0.12f + (crestW(r) > 0 ? r * 0.95f : 0) + code(Math.round(r)) + r * 1.15f;
    }

    private float stackedWidth(int h) {
        return h * 0.9f + stackedRowsW(h / 2f) + stackedClockW(h);
    }

    /** "2–1" as {"2", "1"}; none when it is not a score (before kick-off). */
    private String[] goals() {
        return goals(score());
    }

    /** Pure: each side's figure in a score ("2–1": {"2", "1"}); {"", ""} when it has not two. */
    static String[] goals(String score) {
        String[] g = (score == null ? "" : score).split("\\s*[–-]\\s*");
        return g.length == 2 ? g : new String[]{"", ""};
    }

    /** Stacked: the competition, the two clubs one above the other (colour, crest, letters, goals), the clock beside. */
    private void stacked(Canvas cv, int w, int h) {
        float r = h / 2f, comp = h * 0.9f, strip = r * 0.12f, crest = crestW(r) > 0 ? r * 0.95f : 0, codeW = code(Math.round(r));
        float goalsW = r * 1.15f, clock = stackedClockW(h);
        float need = comp + strip + crest + codeW + goalsW + clock;
        boolean compBlock = true;
        if (need > w + 1.5f) {
            compBlock = false;
            need -= comp;
        }
        float k = need > w + 1.5f ? Math.max(0.05f, w / need) : 1f;
        float extra = Math.max(0, w - need * k);
        strip *= k;
        crest *= k;
        goalsW *= k;
        clock *= k;
        codeW = codeW * k + extra;
        float cx = 0;
        if (compBlock) {
            float cw = comp * k;
            fill.setColor(p.comp != 0 ? p.comp : p.ground);
            cv.drawRect(0, 0, cw, h, fill);
            if (this.comp != null) drawComp(cv, cw * 0.14f, (h - cw * 0.72f) / 2, cw * 0.72f);
            else words(cv, look.tag, cw / 2, 0, h, h * 0.22f, p.dim);
            cx = cw;
        }
        float rw = strip + crest + codeW + goalsW;
        String[] g = goals();
        // each row's name: its full name where the rows have the room, else its short name, else its code
        ownNames(r * 0.5f, codeW - r * 0.44f - redRoom(r * 0.5f * k), true, k);
        stackedRow(cv, cx, 0, rw, r, strip, crest, goalsW, true, g[0], k);
        stackedRow(cv, cx, r, rw, h - r, strip, crest, goalsW, false, g[1], k);
        fill.setColor(0x26FFFFFF);
        cv.drawRect(cx + strip, r - Math.max(1f, h * 0.008f), cx + rw, r + Math.max(1f, h * 0.008f), fill);
        cx += rw;
        if (clock > 0) stackedClock(cv, cx, w - cx, h, k);
    }

    private void stackedRow(Canvas cv, float x, float y, float w, float r, float strip, float crestW, float goalsW,
            boolean home, String goals, float k) {
        com.gathin.broadcast.TilesBoard.Kit kit = kitOf(home);
        int colour = 0xFF000000 | kit.body;
        partSeen[home ? 0 : 1].set(x, y, x + w, y + r);
        boolean scored = flash > 0 && flashSide == (home ? 1 : 2);
        if (scored) {
            fill.setColor(colour);
            fill.setAlpha(Math.round(200 * flash));
            cv.drawRect(x, y, x + w, y + r, fill);
            fill.setAlpha(255);
        }
        kitBlock(cv, kit, x, y, x + strip, y + r);
        Bitmap crest = home ? homeCrest : awayCrest;
        if (crestW > 0 && crest != null) drawCrest(cv, home, crest, x + strip + crestW * 0.12f, y + (r - crestW * 0.76f) / 2, crestW * 0.76f);
        float gx = x + w - goalsW, nx = x + strip + crestW + r * 0.22f;
        // its red cards after the name, before the goals (RedCards)
        teamWordsFrom(cv, home ? ownNames.home : ownNames.away, nx, y, r, r * 0.5f * k, litInk(colour, scored), gx - nx - r * 0.12f, home);
        boolean face = htFaceNow();
        fill.setColor(face ? FACE_GROUND : p.score0 != 0 ? p.score0 : p.ground);
        cv.drawRect(gx, y, x + w, y + r, fill);
        if (!face) alive(cv, gx, y, goalsW, r);
        score(cv, goals, goals(scoreFrom)[home ? 0 : 1], gx + goalsW / 2, y, r, r * 0.62f * k * (scored ? scoreZoom : 1f), p.scoreInk);
    }

    /** The clock's column: minutes and seconds, the minutes added on red under them. */
    private void stackedClock(Canvas cv, float x, float w, float h, float k) {
        fill.setColor(p.clock != 0 ? p.clock : p.ground);
        cv.drawRect(x, 0, x + w, h, fill);
        pulse(cv, x, 0, w, h, p.stoppage, 60, 255);
        int colour = "HT".equals(look.clock) ? AMBER : look.live ? p.clockInk : p.dim;
        if (!addedInside()) {
            words(cv, look.clock, x + w / 2, 0, h, h * 0.3f * k, colour);
            return;
        }
        words(cv, look.clock, x + w / 2, h * 0.08f, h * 0.5f, h * 0.3f * k, colour);
        float aw = measure(look.added, h * 0.22f * k) + h * 0.3f;
        fill.setColor(p.stoppage);
        r.set(x + (w - aw) / 2, h * 0.6f, x + (w + aw) / 2, h * 0.86f);
        cv.drawRoundRect(r, h * 0.05f, h * 0.05f, fill);
        words(cv, look.added, x + w / 2, h * 0.6f, h * 0.26f, h * 0.22f * k, 0xFFFFFFFF);
    }

    // ---- Card ------------------------------------------------------------------------------------------------------

    private LinearGradient cardShade;
    private float cardShadeH = -1;
    private final Path slant = new Path();

    /** "2 - 1", spaced as the results cards set it ("v" before kick-off). */
    private String cardScore() {
        return cardScore(score());
    }

    /** Pure: a score as Card sets it ("2–1": "2 - 1"); as it is when it has not two figures. */
    static String cardScore(String score) {
        String[] g = goals(score);
        return g[0].isEmpty() ? score == null ? "" : score : g[0] + " - " + g[1];
    }

    /** The clock under the score: minutes and seconds, Half-Time and Full-Time in words, the kick-off's time before it. */
    private String cardClock() {
        if ("HT".equals(look.clock)) return "Half-Time";
        if ("FT".equals(look.clock)) return "Full-Time";
        return look.clock;
    }

    /** The clock's size: words a little smaller than figures. */
    private float cardClockSize(int h) {
        return cardClock().length() > 6 ? h * 0.27f : h * 0.36f;
    }

    private float cardClockW(int h) {
        String c = cardClock();
        if (c.isEmpty()) return 0;
        float w = measure(c, cardClockSize(h));
        if (addedInside()) w += h * 0.1f + measure(look.added, h * 0.24f) + h * 0.22f;
        return w;
    }

    /** The middle: as wide as the score or the clock needs, never narrower than a crest's panel. */
    private float cardMid(int h) {
        return Math.max(h * 1.35f, Math.max(measure(cardScore(), h * 0.46f), cardClockW(h)) + h * 0.42f);
    }

    private float cardWidth(int h) {
        return 2 * (h * 0.09f + h * 1.2f) + cardMid(h);
    }

    // ---- added time: its tab beside the board, the score alive ----------------------------------------------------

    /** The room the added time's tab takes beside the board at height h: the gap and the tab (0 when there is none, or F1). */
    int tabRoom(int h) {
        if (h <= 0 || look.f1) return 0;
        if (!look.added.isEmpty() && !com.gathin.broadcast.AddedTime.drawsOwn(kind())) return Math.round(h * 0.06f + tabW(h));
        return pensHome != null && pensAway != null ? Math.round(h * 0.06f + pensTabW(h)) : 0;
    }

    /** The shootout's tab's width at height h: two rows of five dots (more in sudden death), with room round them. */
    private float pensTabW(int h) {
        if (pensHome == null || pensAway == null) return 0f;
        float th = pensTabH(h);
        return th * 0.5f + com.gathin.broadcast.BoardFx.pensCols(pensHome.size(), pensAway.size()) * th * 0.46f;
    }

    /** The shootout's tab's height at board height h: the added time's (AddedTime.band, along a competition look's main row). */
    private float pensTabH(int h) {
        return tabH(h);
    }

    /**
     * The shootout's kicks in their tab beside the board (bodyW: where its own part ends, full: the view's width), as
     * high and placed as the added time's: the home side's row over the away side's, on the clock's ground (the board's
     * where the clock has none of its own), solid over the picture.
     */
    private void pensTab(Canvas cv, int bodyW, int full, int h) {
        float gap = h * 0.06f, th = pensTabH(h), tw = Math.min(pensTabW(h), full - bodyW - gap);
        if (tw <= 0 || th <= 0) return;
        float x = bodyW + gap, y = tabBand(h)[0];
        boolean own = (p.clock >>> 24) >= 0xC0;
        int ground = 0xFF000000 | ((own ? p.clock : p.ground) & 0xFFFFFF), ink = own ? p.clockInk : p.ink;
        fill.setShader(null);
        fill.setColor(ground);
        r.set(x, y, x + tw, y + th);
        float rad = style == Style.GLASS ? th / 2f : th * 0.12f;
        cv.drawRoundRect(r, rad, rad, fill);
        fx.pensDots(cv, x + th * 0.25f, y + th * 0.08f, x + tw - th * 0.25f, y + th * 0.92f, pensHome, pensAway, ink);
    }

    /**
     * The tab's room beside a board w wide in all, h high (AddedTime.outside, as every look and the TV's): none when its own
     * part would be narrower than twice its height, unless the look cannot write the minutes inside (CompBug's).
     */
    int tabIn(int w, int h) {
        int room = tabRoom(h);
        return tabOutside(w - room, room, h) ? room : 0;
    }

    /** The tab's room beside a board whose own part is own wide: none when that is too narrow for it (as tabIn). */
    int tabFor(int own, int h) {
        int room = tabRoom(h);
        return tabOutside(own, room, h) ? room : 0;
    }

    private boolean tabOutside(int own, int room, int h) {
        return com.gathin.broadcast.AddedTime.outside(com.gathin.broadcast.AddedTime.drawsInside(kind()), own, room, h,
                style == Style.CARD ? com.gathin.broadcast.AddedTime.LEAST_CARD : com.gathin.broadcast.AddedTime.LEAST);
    }

    /** Pure: the minutes added go beside the board (not inside, by the clock) when its own part is at least twice its height. */
    static boolean outside(int own, int room, int h) {
        return com.gathin.broadcast.AddedTime.outside(true, own, room, h, com.gathin.broadcast.AddedTime.LEAST);
    }

    /**
     * A board of a width set to own (over the channel's own, or as the family sized it), as wide again as the tab beside
     * it needs; that width remembered, so the board keeps its own part as the tab comes and goes.
     */
    int withTab(int own, int h) {
        lpTab = own > 0 ? tabFor(own, h) : 0;
        return own > 0 ? own + lpTab : own;
    }

    /** What withTab added to the width set. */
    private int lpTab;

    /** Its own part's width as drawn now, the added time's tab beside it aside. */
    int ownWidth() {
        return getWidth() - tabIn(getWidth(), getHeight());
    }

    /**
     * The tab's band, {top, height} (AddedTime.band, as every look and the TV's): a competition look's beside its main row,
     * a tall look's (Stacked, Card, the 3D kits) half its height on its foot, else 0.8 of it in its middle.
     */
    float[] tabBand(int h) {
        return com.gathin.broadcast.AddedTime.band(kind(), com.gathin.broadcast.AddedTime.tall(tall()), h);
    }

    private float tabH(int h) {
        return tabBand(h)[1];
    }

    private float tabW(int h) {
        float th = tabH(h);
        return tabWidth(th, measure(look.added, th * 0.6f));
    }

    /** Pure: the tab's width for its height th and its words' width: wide enough for "+10" with room round it. */
    static float tabWidth(float th, float textW) {
        return Math.max(th * 1.15f, textW + th * 0.5f);
    }

    /**
     * When the added time's tab came (it slides out from behind the board), when added time began (its first shine), and
     * for previews the animation's time and the tab's frozen (-1: as the time goes).
     */
    private long tabAt, stoppageAt, animFrozen = -1, tabFrozen = -1;

    /** Previews and tests: the score's life drawn t ms into its animation (in added time t ms after it began), the tab all there. */
    void animAt(long t) {
        animFrozen = t;
        invalidate();
    }

    /** Previews: the tab drawn t ms after it came (sliding out, lit white at first). */
    void tabNow(long t) {
        tabFrozen = t;
        invalidate();
    }

    private long animTime() {
        return animFrozen >= 0 ? animFrozen : android.os.SystemClock.uptimeMillis();
    }

    /** The shine's time: in added time from when it began, so the first sweeps across as it does; Card's from any time. */
    private long shineTime(long t) {
        return animFrozen < 0 && look.stoppage && stoppageAt > 0 ? t - stoppageAt : t;
    }

    /** A score block (x, y, w, h) in added time: its lighter slants standing still across the red, nothing flashing. */
    private void alive(Canvas cv, float x, float y, float w, float h) {
        if (!aliveNow() || w < 1f || h < 1f) return;
        slants(cv, x, y, w, h, 0L);
    }

    /**
     * Card: each club's crest on a white panel with its colour down the board's end, and between them a red block with
     * the score over the clock (lighter slants drifting across it, a shine sweeping over it now and then), as the clubs'
     * own results cards are set.
     */
    private void card(Canvas cv, int w, int h) {
        float strip = h * 0.09f, panel = h * 1.2f, mid = cardMid(h);
        float need = 2 * (strip + panel) + mid;
        float k = need > w + 1.5f ? Math.max(0.05f, w / need) : 1f;
        float extra = Math.max(0, w - need * k);
        strip *= k;
        panel = panel * k + extra / 4f;
        mid = mid * k + extra / 2f;
        if (cardShade == null || cardShadeH != h) {
            cardShade = new LinearGradient(0, 0, 0, h, CARD_TOP, CARD_FOOT, Shader.TileMode.CLAMP);
            cardShadeH = h;
        }
        fill.setShader(cardShade);
        cv.drawRect(0, 0, w, h, fill);
        fill.setShader(null);
        cardSide(cv, 0, strip, panel, h, true);
        cardSide(cv, w - strip - panel, strip, panel, h, false);
        float mx = strip + panel;
        // The red, alive (scoreBlock): its slants drifting, a shine now and then.
        scoreBlock(cv, mx, 0, mid, h);
        // The score, popping up big after a goal but never past its block.
        String sc = cardScore();
        float ss = h * 0.46f * k * scoreZoom, sw = measure(sc, ss);
        if (sw > mid * 0.94f) ss *= mid * 0.94f / sw;
        score(cv, sc, cardScore(scoreFrom), mx + mid / 2f, h * 0.04f, h * 0.5f, ss, p.scoreInk);
        cardClockLine(cv, mx, mid, h, k);
    }

    /** One club's end (x: where its part starts): its colour down the board's edge, its crest on the white (its letters until the crest comes); lit as it scores. */
    private void cardSide(Canvas cv, float x, float strip, float panel, int h, boolean home) {
        com.gathin.broadcast.TilesBoard.Kit kit = kitOf(home);
        int colour = 0xFF000000 | kit.body;
        float px = home ? x + strip : x, sx = home ? x : x + panel;
        partSeen[home ? 0 : 1].set(px, 0, px + panel, h);
        boolean lit = flash > 0 && flashSide == (home ? 1 : 2);
        if (lit) {
            fill.setColor(colour);
            fill.setAlpha(Math.round(200 * flash));
            cv.drawRect(px, 0, px + panel, h, fill);
            fill.setAlpha(255);
        }
        kitBlock(cv, kit, sx, 0, sx + strip, h);
        Bitmap crest = home ? homeCrest : awayCrest;
        float size = Math.min(panel * 0.8f, h * 0.76f);
        int ink = lit ? ink(blend(CARD_TOP, colour, 200 * flash / 255f)) : NAVY;
        // its red cards beside the crest towards the score, the crest giving way for them (RedCards)
        float cap = capOf(Math.min(h * 0.42f, panel * 0.3f) * 1.15f);
        float[] room = crest != null ? crestRoom(home, px + panel * 0.05f, px + panel * 0.95f, cap) : null;
        if (crest != null && room != null) {
            float s2 = Math.min(size, room[1] - room[0]);
            drawCrest(cv, home, crest, (room[0] + room[1] - s2) / 2f, (h - s2) / 2f, s2);
            com.gathin.broadcast.RedCards.draw(cv, room[2], h / 2f, cap * room[3], home ? look.homeReds : look.awayReds, redIn(home), ink);
        } else if (crest != null) drawCrest(cv, home, crest, px + (panel - size) / 2f, (h - size) / 2f, size);
        else teamWords(cv, home ? look.home : look.away, px + panel / 2f, 0, h, Math.min(h * 0.42f, panel * 0.3f), ink, panel * 0.9f, home);
    }

    /** Pure: how far the slants have drifted along their period t ms in, 0 to 1 (a period every DRIFT_MS, round again). */
    static float drift(long t) {
        return (((t % DRIFT_MS) + DRIFT_MS) % DRIFT_MS) / (float) DRIFT_MS;
    }

    /** Pure: where the shine is across a score t ms in, 0 to 1 while it sweeps (SHINE_MS every SHINE_EVERY_MS); -1 between. */
    static float shineAt(long t) {
        long in = ((t % SHINE_EVERY_MS) + SHINE_EVERY_MS) % SHINE_EVERY_MS;
        return in < SHINE_MS ? in / (float) SHINE_MS : -1f;
    }

    /** Lighter slants across a score block (x, y, w, h), drifting slowly to the right, a period (its width) every DRIFT_MS, seamless. */
    private void slants(Canvas cv, float x, float y, float w, float h, long t) {
        cv.save();
        cv.clipRect(x, y, x + w, y + h);
        fill.setShader(null);
        fill.setColor(0x22FFFFFF);
        float o = drift(t) * w, lean = h * 0.7f;
        // Enough copies a period apart to cover it however far they lean across it.
        int last = (int) Math.ceil(lean / w + 0.5f);
        slant.reset();
        for (int i = -2; i <= last; i++) {
            float bx = x + o + i * w;
            slant.moveTo(bx + w * 0.5f, y);
            slant.lineTo(bx + w * 0.78f, y);
            slant.lineTo(bx + w * 0.78f - lean, y + h);
            slant.lineTo(bx + w * 0.5f - lean, y + h);
            slant.close();
            slant.moveTo(bx + w * 0.9f, y);
            slant.lineTo(bx + w * 1.1f, y);
            slant.lineTo(bx + w * 1.1f - lean, y + h);
            slant.lineTo(bx + w * 0.9f - lean, y + h);
            slant.close();
        }
        cv.drawPath(slant, fill);
        cv.restore();
    }

    private final Paint alivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LinearGradient aliveShader = new LinearGradient(0, 0, 1, 0,
            new int[]{0x00FFFFFF, 0x4CFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
    private final Matrix aliveMatrix = new Matrix();

    /** A soft white shine sweeping across (x, y, w, h) from left to right, now and then (t: the shine's time). */
    private void aliveShine(Canvas cv, float x, float y, float w, float h, long t) {
        float s = shineAt(t);
        if (s < 0f) return;
        // Leaning as the slants do: from wholly before its left edge to wholly past its right.
        float sw = h * 0.6f, from = x - sw - h * 0.5f, to = x + w + h * 0.5f;
        cv.save();
        cv.clipRect(x, y, x + w, y + h);
        aliveMatrix.setScale(sw, 1f);
        aliveMatrix.postSkew(-0.5f, 0f, 0f, y);
        aliveMatrix.postTranslate(from + (to - from) * s, 0f);
        aliveShader.setLocalMatrix(aliveMatrix);
        alivePaint.setShader(aliveShader);
        cv.drawRect(x, y, x + w, y + h, alivePaint);
        cv.restore();
    }

    /**
     * The clock under the score: white while the game runs (Half-Time and Full-Time too); its added time in the tab
     * beside the board, or, the board too narrow for that, on white beside the clock.
     */
    private void cardClockLine(Canvas cv, float x, float w, int h, float k) {
        String c = cardClock();
        if (c.isEmpty()) return;
        float y = h * 0.5f, lh = h * 0.44f, size = cardClockSize(h) * k;
        // In added time the middle is red already (added time's one red): nothing more over its clock's line.
        int colour = "HT".equals(look.clock) ? CARD_HT : look.live || "FT".equals(look.clock) ? p.clockInk : look.stoppage ? CARD_SOFT : CARD_BLUE_SOFT;
        if (!addedInside()) {
            float s = Math.min(1f, w * 0.9f / Math.max(1f, measure(c, size)));
            words(cv, c, x + w / 2f, y, lh, size * s, colour);
            return;
        }
        float as = h * 0.24f * k, cw = measure(c, size), aw = measure(look.added, as) + h * 0.22f * k, gap = h * 0.1f * k;
        float s = Math.min(1f, w * 0.92f / Math.max(1f, cw + gap + aw));
        cw *= s;
        aw *= s;
        gap *= s;
        float start = x + (w - cw - gap - aw) / 2f;
        words(cv, c, start + cw / 2f, y, lh, size * s, colour);
        float ax = start + cw + gap;
        fill.setShader(null);
        fill.setColor(0xFFFFFFFF);
        r.set(ax, y + lh * 0.2f, ax + aw, y + lh * 0.8f);
        cv.drawRoundRect(r, h * 0.05f, h * 0.05f, fill);
        words(cv, look.added, ax + aw / 2f, y, lh, as * s, p.stoppage);
    }

    /**
     * The minutes added in a red tab of their own beside the board (bodyW: where its own part ends, full: the view's
     * width): 0.8 of its height in its middle (Stacked and Card: half of it, on its foot), a pill beside Glass; sliding
     * out from behind its right edge when they first come, lit white and fading to red.
     */
    private void addedTab(Canvas cv, int bodyW, int full, int h) {
        float gap = h * 0.06f, th = tabH(h), tw = Math.min(tabW(h), full - bodyW - gap);
        if (tw <= 0 || th <= 0) return;
        long since = tabFrozen >= 0 ? tabFrozen : animFrozen >= 0 || tabAt == 0 ? Long.MAX_VALUE / 2
                : android.os.SystemClock.uptimeMillis() - tabAt;
        // Out from behind the board, then still: no white flash as it lands.
        float f = Math.min(1f, since / (float) TAB_IN_MS), lit = 0f;
        float x = bodyW + gap - (1f - ease(f)) * (tw + gap), y = tabBand(h)[0];
        cv.save();
        // Behind the board until it has slid out.
        cv.clipRect(bodyW, 0, full, h);
        int red = p.added;
        fill.setShader(null);
        fill.setColor(red);
        r.set(x, y, x + tw, y + th);
        float rad = style == Style.GLASS ? th / 2f : th * 0.12f;
        cv.drawRoundRect(r, rad, rad, fill);
        float white = 0.92f * lit * lit;
        if (white > 0f) {
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha(Math.round(255 * white));
            cv.drawRoundRect(r, rad, rad, fill);
            fill.setAlpha(255);
        }
        // The minutes added running: a thin white line along its foot filling as they go (empty at the half's end, full
        // once they are up), on a faint track; steady, moving only as the clock does.
        float run = addedRun(look.clock, look.added), textY = y;
        if (run >= 0f) {
            float lh = Math.max(2f, th * 0.08f), lx = x + th * 0.2f, lw = tw - th * 0.4f, ly = y + th - lh - th * 0.12f;
            fill.setColor(0x4DFFFFFF);
            cv.drawRect(lx, ly, lx + lw, ly + lh, fill);
            fill.setColor(0xF2FFFFFF);
            cv.drawRect(lx, ly, lx + lw * run, ly + lh, fill);
            textY = y - th * 0.05f;
        }
        // Its words white on the red.
        float most = th * 0.6f, ts = Math.min(most, (tw - th * 0.3f) * most / Math.max(1f, measure(look.added, most)));
        words(cv, look.added, x + tw / 2f, textY, th, ts, blend(0xFFFFFFFF, red, white));
        cv.restore();
        if (tabFrozen < 0 && (f < 1f || lit > 0f)) postInvalidateOnAnimation();
    }

    /**
     * Pure: how far through its minutes added a clock is, 0 at the half's end to 1 once they are up; -1 when it cannot
     * tell (no minutes, no clock). The half's end is the last of 45, 90, 105 and 120 the clock has reached (or is a
     * minute short of).
     */
    static float addedRun(String clock, String added) {
        int n;
        try {
            n = Integer.parseInt(added == null ? "" : added.replace("+", "").trim());
        } catch (NumberFormatException e) {
            return -1f;
        }
        int colon = clock == null ? -1 : clock.indexOf(':');
        if (n <= 0 || colon <= 0) return -1f;
        int m, s;
        try {
            m = Integer.parseInt(clock.substring(0, colon).trim());
            s = Integer.parseInt(clock.substring(colon + 1).replaceAll("[^0-9].*$", "").trim());
        } catch (NumberFormatException e) {
            return -1f;
        }
        int end = -1;
        for (int e : new int[]{45, 90, 105, 120}) if (m >= e - 1) end = e;
        if (end < 0) return -1f;
        float run = (m * 60 + s - end * 60) / (n * 60f);
        return Math.max(0f, Math.min(1f, run));
    }

    /** Pure: b laid over a at this share. */
    static int blend(int a, int b, float share) {
        float s = Math.max(0f, Math.min(1f, share));
        int r = Math.round(((a >> 16) & 0xFF) * (1 - s) + ((b >> 16) & 0xFF) * s);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - s) + ((b >> 8) & 0xFF) * s);
        int bl = Math.round((a & 0xFF) * (1 - s) + (b & 0xFF) * s);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------

    /** Words from x along, in the middle of (y, h). */
    private void wordsFrom(Canvas cv, String s, float x, float y, float h, float size, int colour) {
        if (s == null || s.isEmpty()) return;
        text.setTextSize(size);
        text.setColor(colour);
        text.setTextAlign(Paint.Align.LEFT);
        Paint.FontMetrics fm = text.getFontMetrics();
        cv.drawText(s, x, y + h / 2 - (fm.ascent + fm.descent) / 2, text);
    }

    /**
     * A score's words as words() sets them, with a goal's new figure moving in from was (flipping down or rolling up,
     * BoardFx.scoreMove) while the move goes on; dark on half time's light face.
     */
    private void score(Canvas cv, String now, String was, float cx, float y, float h, float size, int colour) {
        if (htFaceNow()) colour = FACE_INK;
        if (moveKind == 0 || moveAt >= 1f || was == null || was.isEmpty() || was.equals(now)) {
            words(cv, now, cx, y, h, size, colour);
            return;
        }
        text.setTextSize(size);
        text.setColor(colour);
        text.setTextAlign(Paint.Align.LEFT);
        Paint.FontMetrics fm = text.getFontMetrics();
        float base = y + h / 2 - (fm.ascent + fm.descent) / 2;
        text.getTextBounds("H8", 0, 2, capBox);
        // scoreMove sets its line on its capitals' middle: that middle where words() would set the line.
        fx.scoreMove(cv, text, was, now, cx, base + capBox.top / 2f, moveKind, moveAt);
        text.setTextAlign(Paint.Align.CENTER);
    }

    private final android.graphics.Rect capBox = new android.graphics.Rect();

    // ---- the red cards beside a club's name (RedCards) ------------------------------------------------------------------

    /** When each side's newest red card came on the board (0: none yet): it drops in over RedCards.IN_MS. */
    private long homeRedAt, awayRedAt;

    /** How far a side's newest red card has come in (1 there; previews always there). */
    private float redIn(boolean home) {
        if (animFrozen >= 0) return 1f;
        return com.gathin.broadcast.RedCards.in(home ? homeRedAt : awayRedAt, System.currentTimeMillis());
    }

    /** The capitals' height at size, as words() draws them. */
    private float capOf(float size) {
        text.setTextSize(size);
        text.getTextBounds("H", 0, 1, capBox);
        return -capBox.top;
    }

    /** The room the red cards take beside a name at size (the side with more; 0 with none): the names chosen to fit the rest. */
    private float redRoom(float size) {
        int n = look.f1 ? 0 : Math.max(look.homeReds, look.awayReds);
        if (n <= 0) return 0f;
        float cap = capOf(size);
        return com.gathin.broadcast.RedCards.cardW(cap) * 0.5f + com.gathin.broadcast.RedCards.groupW(n, cap);
    }

    /**
     * Where a side's name centred on cx in room stands with its red cards beside it towards the score (home's to the
     * right, away's to the left): {its left, its width, the cards' left, their scale}; null when the side has none.
     */
    private float[] namePlace(String s, float cx, float size, float room, boolean home) {
        int n = look.f1 ? 0 : home ? look.homeReds : look.awayReds;
        if (n <= 0 || s == null || s.isEmpty()) return null;
        return com.gathin.broadcast.RedCards.place(measure(s, size), cx, room, 0, home ? 1 : -1, n, capOf(size));
    }

    /**
     * A crest's box (l..rr) with room in it for a side's red cards towards the score: {the crest's left, its right, the
     * cards' left, their scale}; null when the side has none.
     */
    private float[] crestRoom(boolean home, float l, float rr, float cap) {
        int n = look.f1 ? 0 : home ? look.homeReds : look.awayReds;
        if (n <= 0 || rr <= l) return null;
        int toward = home ? 1 : -1;
        float[] pl = com.gathin.broadcast.RedCards.place(rr - l, home ? l : rr, rr - l, home ? -1 : 1, toward, n, cap);
        return new float[]{pl[0], pl[0] + pl[1], pl[2], pl[3]};
    }

    /** The capitals' middle of words drawn in the middle of (y, h) at size. */
    private float capMiddle(float y, float h, float size) {
        text.setTextSize(size);
        Paint.FontMetrics fm = text.getFontMetrics();
        return y + h / 2 - (fm.ascent + fm.descent) / 2 - capOf(size) / 2f;
    }

    /** A club's name centred on cx in room, as words() draws it, its red cards beside it towards the score (the name gives way). */
    private void teamWords(Canvas cv, String s, float cx, float y, float h, float size, int colour, float room, boolean home) {
        float[] pl = namePlace(s, cx, size, room, home);
        if (pl == null) {
            words(cv, s, cx, y, h, size, colour);
            return;
        }
        float tw = measure(s, size), cap = capOf(size);
        wordsFrom(cv, s, pl[0], y, h, pl[1] < tw ? size * pl[1] / tw : size, colour);
        com.gathin.broadcast.RedCards.draw(cv, pl[2], capMiddle(y, h, size), cap * pl[3], home ? look.homeReds : look.awayReds, redIn(home), colour);
    }

    /** A club's name from x in room, as wordsFrom() draws it, its red cards after it (the name gives way). */
    private void teamWordsFrom(Canvas cv, String s, float x, float y, float h, float size, int colour, float room, boolean home) {
        int n = look.f1 ? 0 : home ? look.homeReds : look.awayReds;
        if (n <= 0 || s == null || s.isEmpty()) {
            wordsFrom(cv, s, x, y, h, size, colour);
            return;
        }
        float tw = measure(s, size), cap = capOf(size);
        float[] pl = com.gathin.broadcast.RedCards.place(tw, x, room, -1, 1, n, cap);
        wordsFrom(cv, s, pl[0], y, h, pl[1] < tw ? size * pl[1] / tw : size, colour);
        com.gathin.broadcast.RedCards.draw(cv, pl[2], capMiddle(y, h, size), cap * pl[3], n, redIn(home), colour);
    }

    /**
     * Minimal's line ("ARS  2–1  CHE") about cx, its red cards between each name and the score; the words set a little
     * smaller so the line is as wide as it was (the board's width never changes for them).
     */
    private void minimalLine(Canvas cv, String line, float cx, float y, float h, float size, int colour) {
        int hn = look.f1 ? 0 : look.homeReds, an = look.f1 ? 0 : look.awayReds;
        if (hn <= 0 && an <= 0) {
            words(cv, line, cx, y, h, size, colour);
            return;
        }
        float cap = capOf(size), cw = com.gathin.broadcast.RedCards.cardW(cap);
        float hr = hn > 0 ? cw * 0.5f + com.gathin.broadcast.RedCards.groupW(hn, cap) : 0f;
        float ar = an > 0 ? cw * 0.5f + com.gathin.broadcast.RedCards.groupW(an, cap) : 0f;
        float full = measure(line, size), k = Math.max(0.3f, Math.min(1f, (full - hr - ar) / Math.max(1f, full))), ts = size * k;
        String sc = score(), gap = "  ";
        float hw = measure(look.home, ts), gw = measure(gap, ts), sw = measure(sc, ts), aw = measure(look.away, ts);
        float x = cx - (hw + hr + gw + sw + gw + ar + aw) / 2f, mid = capMiddle(y, h, size);
        wordsFrom(cv, look.home, x, y, h, ts, colour);
        x += hw;
        if (hn > 0) com.gathin.broadcast.RedCards.draw(cv, x + cw * 0.5f, mid, cap, hn, redIn(true), colour);
        x += hr + gw;
        wordsFrom(cv, sc, x, y, h, ts, colour);
        x += sw + gw;
        if (an > 0) com.gathin.broadcast.RedCards.draw(cv, x, mid, cap, an, redIn(false), colour);
        x += ar;
        wordsFrom(cv, look.away, x, y, h, ts, colour);
    }

    /** Words centred on cx, in the middle of (y, h). */
    private void words(Canvas cv, String s, float cx, float y, float h, float size, int colour) {
        if (s == null || s.isEmpty()) return;
        text.setTextSize(size);
        text.setColor(colour);
        text.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = text.getFontMetrics();
        cv.drawText(s, cx, y + h / 2 - (fm.ascent + fm.descent) / 2, text);
    }

    /** White, for the competition's icon in its slot. */
    private final android.graphics.PorterDuffColorFilter compWhite =
            new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN);

    /** The pop-outs' faint mark (cut once a picture), and the logo for light grounds it was cut from. */
    private Bitmap lightMark, lightMarkFrom;

    /**
     * The watched competition's mark faint behind the pop-outs: its icon alone (CompIcons: never its name), from its logo
     * for dark grounds; on a light ground the top of its logo for light grounds (its emblem over its name), cut once.
     */
    private Bitmap stripMark(boolean light) {
        if (light && compLight != null) {
            if (lightMarkFrom != compLight) {
                lightMarkFrom = compLight;
                Bitmap cut = com.gathin.broadcast.CompBug.cut(compLight, com.gathin.broadcast.CompBug.E_MARK);
                lightMark = cut != null ? cut : compLight;
            }
            return lightMark;
        }
        com.gathin.broadcast.CompIcons.Icon ic = com.gathin.broadcast.CompIcons.icon(comp, compLight, compSlug, compName);
        return ic == null ? null : ic.white ? ic.solidWhite() : ic.bitmap;
    }

    /**
     * The competition's logo in its slot (size square at x, y): its icon alone, in white (CompIcons: never its name, so the
     * Premier League's is its lion alone), its whole logo where it has no icon, its monogram where nothing of it may show.
     */
    private void drawComp(Canvas cv, float x, float y, float size) {
        com.gathin.broadcast.CompIcons.Icon ic = com.gathin.broadcast.CompIcons.icon(comp, compLight, compSlug, compName);
        if (ic == null || ic.bitmap.isRecycled() || ic.bitmap.getWidth() < 1 || ic.bitmap.getHeight() < 1) {
            com.gathin.broadcast.CompIcons.drawMonogram(cv, com.gathin.broadcast.CompIcons.monogram(compSlug, compName), x + size / 2f,
                    y + size / 2f, size, 0xFFFFFFFF, 1f, 0);
            return;
        }
        image.setColorFilter(ic.white ? compWhite : null);
        drawImage(cv, ic.bitmap, x, y, size);
        image.setColorFilter(null);
    }

    private void drawImage(Canvas cv, Bitmap b, float x, float y, float size) {
        float s = size / Math.max(b.getWidth(), b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        r.set(x + (size - bw) / 2, y + (size - bh) / 2, x + (size + bw) / 2, y + (size + bh) / 2);
        cv.drawBitmap(b, null, r, image);
    }

    // ---- 3D kits: each side's shirt in a cell of its own ---------------------------------------------------------------

    /** Each side's frames (KitSheets.boardAngles), null until made: a flat shirt in its colours meanwhile. */
    private com.gathin.broadcast.KitSheets.Sheet kitHome, kitAway;
    private int homeBody = 0xC8102E, homeTrim = 0xFFFFFF, awayBody = 0x1B458F, awayTrim = 0xFFFFFF;
    /** When the shirts last turned in (the board opening); until when each side's is out of its cell (a goal's turn). */
    private long kitsAt;
    private final long[] shirtOut = new long[3];
    /** Where each side's shirt was last drawn: its middle and its size, in this view's pixels (home 1, away 2). */
    private final float[] kitX = new float[3], kitY = new float[3], kitSize = new float[3];
    private LinearGradient compShade, cellShade;
    private float kitShadeH = -1;
    private final Paint kitPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    /** Each side's frames (either may be null: its flat shirt then). */
    void kits(com.gathin.broadcast.KitSheets.Sheet home, com.gathin.broadcast.KitSheets.Sheet away) {
        kitHome = home;
        kitAway = away;
        invalidate();
    }

    /** Each side's kit colours, for its flat shirt until its frames come. */
    void kitColours(int hb, int ht, int ab, int at) {
        if (hb == homeBody && ht == homeTrim && ab == awayBody && at == awayTrim) return;   // every refresh: no redraw for nothing
        homeBody = hb;
        homeTrim = ht;
        awayBody = ab;
        awayTrim = at;
        invalidate();
    }

    /** The shirts turning in again (a preview, a try). */
    void kitsIn() {
        kitsAt = System.currentTimeMillis();
        invalidate();
    }

    /** Side 1 (home) or 2's shirt out of its cell for ms (it is turning for a goal, drawn over the picture meanwhile). */
    void shirtOut(int side, long ms) {
        if (side < 1 || side > 2) return;
        shirtOut[side] = System.currentTimeMillis() + ms;
        invalidate();
        postInvalidateDelayed(ms + 20);
    }

    /** {x, y, size} of side 1 or 2's shirt as last drawn, in this view's pixels; null when this look has none. */
    float[] kitCell(int side) {
        if (style != Style.KITS || look.f1 || side < 1 || side > 2 || kitSize[side] <= 0) return null;
        return new float[]{kitX[side], kitY[side], kitSize[side]};
    }

    /** Pure: a side's shirt at rest: turned a little towards the middle (the home side one way, the away side the other). */
    static float kitRest(boolean home) {
        return home ? 0.35f : -0.35f;
    }

    private float kitCode(int h) {
        return Math.max(h * 1.5f, Math.max(measure(look.home, h * 0.5f), measure(look.away, h * 0.5f)) + h * 0.5f);
    }

    private float kitClock(int h) {
        return look.clock.isEmpty() ? h * 1.2f : Math.max(h * 1.75f, measure("88:88", h * 0.48f) + h * 0.6f);
    }

    private float kitsWidth(int h) {
        return h + 2 * h * 1.45f + 2 * kitCode(h) + h * 2.0f + kitClock(h);
    }

    private static float kprog(long t, long a, long b) {
        return Math.max(0f, Math.min(1f, (t - a) / (float) (b - a)));
    }

    private static float eBack(float k) {
        float c1 = 1.70158f, c3 = c1 + 1;
        return 1 + c3 * (float) Math.pow(k - 1, 3) + c1 * (float) Math.pow(k - 1, 2);
    }

    /** The competition, a shirt, the letters, the score (GOAL on gold as it goes in), the letters, a shirt, the clock. */
    private void kitsRow(Canvas cv, int w, int h, long now, long gt) {
        float need = kitsWidth(h), k = need > w + 1 ? w / need : 1f;
        float compW = h * k, kit = h * 1.45f * k, code = kitCode(h) * k, score = h * 2.0f * k;
        float clock = Math.max(0, w - (compW + 2 * kit + 2 * code + score));
        if (compShade == null || kitShadeH != h) {
            compShade = new LinearGradient(0, 0, 0, h, KIT_COMP0, KIT_COMP1, Shader.TileMode.CLAMP);
            cellShade = new LinearGradient(0, 0, 0, h, KIT_CELL0, KIT_CELL1, Shader.TileMode.CLAMP);
            kitShadeH = h;
        }
        float x = 0;
        fill.setShader(compShade);
        cv.drawRect(x, 0, x + compW, h, fill);
        fill.setShader(null);
        if (comp != null) drawComp(cv, x + compW * 0.14f, h * 0.14f, Math.min(compW, h) * 0.72f);
        else words(cv, look.tag, x + compW / 2, 0, h, h * 0.3f, p.dim);
        x += compW;
        float homeAt = x;
        fill.setShader(cellShade);
        cv.drawRect(x, 0, x + kit, h, fill);
        fill.setShader(null);
        x += kit;
        boolean litHome = flash > 0 && flashSide == 1, litAway = flash > 0 && flashSide == 2;
        fill.setColor(KIT_CODE);
        cv.drawRect(x, 0, x + code, h, fill);
        if (litHome) { fill.setColor(look.homeColour); fill.setAlpha(Math.round(110 * flash)); cv.drawRect(x, 0, x + code, h, fill); fill.setAlpha(255); }
        teamWords(cv, look.home, x + code / 2, 0, h, h * 0.5f * k, KIT_INK, code - h * 0.2f * k, true);
        x += code;
        // the score: GOAL on gold while it goes in, then the new score popping up as the others' does
        boolean gold = gt >= HIT_MS && gt < BAND_OUT + BAND_MS;
        fill.setColor(gold ? KIT_GOLD : KIT_NAVY);
        cv.drawRect(x, 0, x + score, h, fill);
        if (!gold) alive(cv, x, 0, score, h);
        if (gold) {
            float pk = Math.max(0.05f, eBack(kprog(gt, HIT_MS, HIT_MS + 300)));
            words(cv, "GOAL", x + score / 2, 0, h, h * 0.56f * k * pk, KIT_INK);
        } else {
            score(cv, score(), scoreFrom, x + score / 2, 0, h, h * 0.56f * k * scoreZoom, p.scoreInk);
        }
        x += score;
        fill.setColor(KIT_CODE);
        cv.drawRect(x, 0, x + code, h, fill);
        if (litAway) { fill.setColor(look.awayColour); fill.setAlpha(Math.round(110 * flash)); cv.drawRect(x, 0, x + code, h, fill); fill.setAlpha(255); }
        teamWords(cv, look.away, x + code / 2, 0, h, h * 0.5f * k, KIT_INK, code - h * 0.2f * k, false);
        x += code;
        float awayAt = x;
        fill.setShader(cellShade);
        cv.drawRect(x, 0, x + kit, h, fill);
        fill.setShader(null);
        x += kit;
        if (clock > 0) clock(cv, x, 0, clock, h, k);
        // the shirts, standing in their cells: in with a whole turn as the board opens, then swaying
        kitShirt(cv, true, homeAt + kit / 2, h / 2f, h, now);
        kitShirt(cv, false, awayAt + kit / 2, h / 2f, h, now);
    }

    private void kitShirt(Canvas cv, boolean home, float cx, float cy, int h, long now) {
        int side = home ? 1 : 2;
        float size = h * 1.22f;
        kitX[side] = cx;
        kitY[side] = cy;
        kitSize[side] = size;
        if (now < shirtOut[side]) return;
        long it = animFrozen >= 0 ? 100_000L : kitsAt > 0 ? now - kitsAt : 100_000L;
        float drop = eBack(kprog(it, 550, 1200));
        if (drop <= 0.01f) return;
        float spin = (1 - (1 - (float) Math.pow(1 - kprog(it, 550, 1600), 4))) * (float) Math.PI * 2;
        float sway = (float) Math.sin(now / 1000.0 * 1.1 + (home ? 0 : 1.7)) * 0.28f;
        float rest = kitRest(home), s = size * drop;
        com.gathin.broadcast.KitSheets.Sheet sh = home ? kitHome : kitAway;
        if (sh != null && !sh.bitmap.isRecycled()) {
            int i = spin > 0.02f ? sh.nearest(rest + spin, 0, com.gathin.broadcast.KitSheets.TURN_N)
                    : sh.nearest(rest + sway, com.gathin.broadcast.KitSheets.SWAY_AT, com.gathin.broadcast.KitSheets.SWAY_AT + com.gathin.broadcast.KitSheets.SWAY_N);
            r.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
            sh.draw(cv, i, r, kitPaint);
        } else {
            com.gathin.broadcast.KitSheets.flatShirt(cv, cx, cy, s * 0.8f, home ? homeBody : awayBody, home ? homeTrim : awayTrim, rest + spin, kitPaint);
        }
    }

    /** Drawn again every frame while the shirts turn in, else when either's sway next shows another frame. */
    private void kitsNext(long now) {
        long it = kitsAt > 0 ? now - kitsAt : 100_000L;
        if (it < 1700) { postInvalidateOnAnimation(); return; }
        if (kitHome == null && kitAway == null) return;
        int[] was = {swayFrame(true, now), swayFrame(false, now)};
        for (long dt = 40; dt <= 1000; dt += 40) {
            if (swayFrame(true, now + dt) != was[0] || swayFrame(false, now + dt) != was[1]) {
                postInvalidateDelayed(dt);
                return;
            }
        }
        postInvalidateDelayed(1000);
    }

    private int swayFrame(boolean home, long t) {
        com.gathin.broadcast.KitSheets.Sheet sh = home ? kitHome : kitAway;
        if (sh == null) return -1;
        float sway = (float) Math.sin(t / 1000.0 * 1.1 + (home ? 0 : 1.7)) * 0.28f;
        return sh.nearest(kitRest(home) + sway, com.gathin.broadcast.KitSheets.SWAY_AT, com.gathin.broadcast.KitSheets.SWAY_AT + com.gathin.broadcast.KitSheets.SWAY_N);
    }

    /** Dark words on a light colour, white on a dark one. */
    static int ink(int colour) {
        int rr = (colour >> 16) & 0xFF, g = (colour >> 8) & 0xFF, b = colour & 0xFF;
        return (rr * 299 + g * 587 + b * 114) / 1000 > 150 ? 0xFF0A0D33 : 0xFFFFFFFF;
    }

    /** A club's colour from ESPN's hex ("ffff00"); white when none, its other colour when too dark to see on navy. */
    static int colour(String hex, String alt) {
        int c = parse(hex);
        if (c == 0 || dark(c)) {
            int a = parse(alt);
            if (a != 0 && !dark(a)) return a;
        }
        return c == 0 ? 0xFFFFFFFF : dark(c) ? 0xFFDDE3FF : c;
    }

    private static boolean dark(int c) {
        int rr = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return (rr * 299 + g * 587 + b * 114) / 1000 < 50;
    }

    private static int parse(String hex) {
        try {
            return hex == null || hex.length() != 6 ? 0 : 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
