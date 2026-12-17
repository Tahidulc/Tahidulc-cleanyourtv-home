package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The kit boards: Tiles' data in three more shapes, drawn by CompBug like every other look (so the goal's band, VAR's
 * scan, half time's face, the shootout, the pop-outs and full time come with them). Each side wears the kit it wears in
 * the game, with its colours and its pattern, exactly as Tiles has it (TilesBoard.choose, CompBug.kitOf: one rule for
 * every look; each board only shapes the block it lays the kit on), the competition's colour and its icon (never its name) stand where the board
 * keeps them, the clock and the scores are in tabular figures.
 * <ul>
 * <li>Tiles V2: one bar slanted to the right, the home and away wings in their kits with the crests, the score on the
 * competition's colour between them with its icon faint behind, the clock in a small slanted pill under it.</li>
 * <li>Stacked card: a corner card, the competition and the clock on a header, a row a club (its kit's strip, crest, code
 * and score in a recessed cell).</li>
 * <li>Broadcast Bar: one flat row of seven segments: the competition, home's kit strip, home, a seam, away (mirrored),
 * away's kit strip, the clock; the minutes added in a small tab under the clock.</li>
 * <li>Team Capsule: one round-ended capsule in three flush sections, the centre's sides bulging out into the wings: home's
 * wing in its kit (Tiles' colours and pattern) with its crest, the score on the competition's colour with its
 * icon crisp in white between the two figures (no dash), away's wing mirrored; the clock in a small pill of the competition's colour deepened, standing over
 * the capsule's foot, the minutes added in a red tag joined to it. No clubs' codes: crests, score and clock only.</li>
 * <li>Sky Stack and Sky Ribbon: the Stacked card and the Broadcast Bar in a light palette of their own (the same shapes,
 * the same sums): the header and endcaps a fixed royal-to-electric blue (never the competition's colour) with a faint tonal
 * chevron over it, the competition's icon in white and larger, the clubs on flat white, their codes and figures obsidian
 * in light grey recessed wells, light hairlines, a soft ambient shadow. No broadcaster's name or mark: the icon only.</li>
 * </ul>
 * Where Stacked card, Sky Stack, Broadcast Bar or Sky Ribbon has more room for a club's name than its code needs (the menu's
 * width, the card's header), the club's full name is shown, else its short name, else its code (TeamNames: never set smaller
 * nor cut short to fit; the bars both sides alike).
 * Flat and matte (no blur, gloss or glass): their paths are made again only when their size changes, their gradients kept
 * (CompBug.lgradient), and their widths come from the clock's widest sample, so a clock's tick never changes their width.
 */
public final class KitBoards {
    /** How many rows high each is drawn (its box): V2 the bar and its clock pill; the card; the bar and its added-time tab. */
    public static final float V2_TALL = 1.5f, STACK_TALL = 2.4f, BAR_TALL = 1.3f;
    /**
     * Team Capsule: the capsule is CAP_ROWS rows high (about 0.27 of its width, so its crests and score are large at the
     * size the other boards are), the box CAPSULE_TALL with the clock's pill over its foot and their soft shadows.
     */
    public static final float CAP_ROWS = 1.6f, CAPSULE_TALL = 2.0f;
    /**
     * Team Capsule's proportions in capsule heights: each wing, the centre at its narrowest (one figure a side and the
     * competition's emblem between them fit it at their full size, the clock's pill with its "+10" too, and a long score
     * is set smaller to fit, so a clock, a goal or the minutes added never change its width), how far the centre's sides
     * bulge into the wings, the clock pill's top and foot.
     */
    static final float CAP_WING = 1.08f, CAP_CENTRE = 1.66f, CAP_BULGE = 0.1f, CAP_EDGE = 0.05f, CAP_PILL_TOP = 0.85f,
            CAP_PILL_FOOT = 1.2f;
    /** V2's slant: how far across it leans for each row up (about 13 degrees). */
    public static final float V2_SLANT = 0.23f;
    /** The Premier League's purple: the competition's colour where the game's is the PL's or not known. */
    public static final int PL_PURPLE = 0xFF38003C;
    /** The matte charcoal of the club rows (top, foot), the recessed score cell, the seam, a divider. */
    public static final int CHARCOAL_TOP = 0xFF1E1F22, CHARCOAL_FOOT = 0xFF17181B, CELL = 0xFF111214, SEAM = 0xFF0C0D0F,
            DIVIDER = 0x14FFFFFF;
    private static final int WHITE = 0xFFFFFFFF, RED = AddedTime.RED;
    /**
     * Sky Stack's and Sky Ribbon's own palette: the header's and endcaps' royal and electric blue (their fixed colour, not the
     * competition's), the clubs' white panels, the obsidian of their codes and figures, the recessed wells' light grey (top,
     * foot), the light hairlines, and the pop-outs' quieter ink.
     */
    public static final int SKY_ROYAL = 0xFF0033A0, SKY_ELECTRIC = 0xFF0052CC, SKY_PANEL = 0xFFFFFFFF, OBSIDIAN = 0xFF121316,
            SKY_WELL_TOP = 0xFFEAECEF, SKY_WELL_FOOT = 0xFFE2E4E9, SKY_HAIRLINE = 0xFFD9DCE2, SKY_DIM = 0xFF5B606B;
    /** How much larger the Sky boards' competition icon is than the Stacked card's and the Broadcast Bar's. */
    static final float SKY_ICON = 1.4f;
    /** Sky Ribbon's icon in its endcap (about 75 % of the bar's height) and Sky Stack's crests (70 % of a row's). */
    static final float SKY_RIBBON_ICON = 0.75f, SKY_CREST = 0.7f;

    /** Pure: one of the kit boards (not Tiles itself). */
    public static boolean is(CompBug.Kind k) {
        return k == CompBug.Kind.TILES_V2 || k == CompBug.Kind.STACK_CARD || k == CompBug.Kind.BROADCAST_BAR
                || k == CompBug.Kind.TEAM_CAPSULE || sky(k) || stacked(k);
    }

    /**
     * Pure: one of the stacked boards (StackedBoard's layout: Holographic Cyber Glass), drawn by their own class, not here;
     * kit boards all the same (the kits as worn, the competition's colour, the minutes added and the time before kick-off
     * drawn by the board itself).
     */
    public static boolean stacked(CompBug.Kind k) {
        return k == CompBug.Kind.CYBER_GLASS || k == CompBug.Kind.SWISS
                || k == CompBug.Kind.SKY_STUDIO
                || k == CompBug.Kind.TNT_PRIME
                || k == CompBug.Kind.LIQUID_GLASS
                || k == CompBug.Kind.BROADCAST_SATIN;
    }

    /**
     * Pure: the corners of a kit board's pop-outs, a share of their height: the kit boards' 0.14, a stacked board's own
     * (StackedLooks.Pop's radius at a 1080p pop-out's height: Swiss Minimalist's few pixels).
     */
    public static float stripRound(CompBug.Kind board) {
        if (!stacked(board)) return 0.14f;
        return Math.min(0.14f, StackedLooks.pop(board).radius / 86f);
    }

    /** Pure: one of the kit boards with a club's name beside its crest (Stacked card, Sky Stack, Broadcast Bar, Sky Ribbon). */
    public static boolean named(CompBug.Kind k) {
        return k == CompBug.Kind.STACK_CARD || k == CompBug.Kind.SKY_STACK || k == CompBug.Kind.BROADCAST_BAR || k == CompBug.Kind.SKY_RIBBON;
    }

    /**
     * Pure: a named board's blocks (segs) drawn extra wider than its own width: the extra all to the clubs' names (the card's
     * name column; half to each of the bar's clubs' sections), its crests, wells, header and endcaps as they are.
     */
    public static void widen(CompBug.Kind k, float[] s, float extra) {
        if (extra <= 0f) return;
        if (k == CompBug.Kind.STACK_CARD || k == CompBug.Kind.SKY_STACK) {
            s[2] += extra;
        } else if (k == CompBug.Kind.BROADCAST_BAR || k == CompBug.Kind.SKY_RIBBON) {
            s[2] += extra / 2f;
            s[4] += extra / 2f;
        }
    }

    /** Pure: one of the light kit boards (Sky Stack, Sky Ribbon): their own blue and white, never the competition's colour. */
    public static boolean sky(CompBug.Kind k) {
        return k == CompBug.Kind.SKY_STACK || k == CompBug.Kind.SKY_RIBBON;
    }

    /** Pure: Team Capsule's clock pill: the competition's colour deepened (the PL's purple to #220026). */
    public static int pillColour(int comp) {
        return BoardColours.mix(comp | 0xFF000000, 0xFF000000, 0.38f);
    }

    /** Pure: the competition's colour on these boards: its own (TilesBoard's), the PL's purple for the PL's and for none. */
    public static int compColour(CompBug.Kind watched, String name) {
        // My team playing: its colour in place of the competition's (MyTeam)
        int mine = MyTeam.colour();
        if (mine != 0) return mine;
        CompBug.Kind k = TilesBoard.compOf(watched, name);
        if (k == null || k == CompBug.Kind.PL || k == CompBug.Kind.PL_US || k == CompBug.Kind.R2016) return PL_PURPLE;
        return 0xFF000000 | TilesBoard.compColour(k);
    }

    /**
     * Pure: the pop-outs' colours on these boards (cards, subs, added time, the stats): the competition's colour as the board
     * has it, its ink by the contrast rule, as TilesBoard.strip does for Tiles. {ground, ink, dim, block}, all opaque.
     */
    public static int[] strip(CompBug.Kind watched, String watchedName) {
        return strip(null, watched, watchedName);
    }

    /**
     * Pure: the pop-outs' colours for a board's own look: the light boards' white with obsidian ink and a royal-blue chip
     * (their own palette, whatever the competition); any other kit board's as strip(watched, watchedName).
     */
    public static int[] strip(CompBug.Kind board, CompBug.Kind watched, String watchedName) {
        if (sky(board)) return new int[]{SKY_PANEL, OBSIDIAN, SKY_DIM, MyTeam.colour() != 0 ? MyTeam.colour() : SKY_ROYAL};
        if (board == CompBug.Kind.CYBER_GLASS) {
            // Cyber Glass: its dark glass, tinted by the competition's header colour, white words, a chip in that colour
            int head = skyColour(watched, null, watchedName);
            int ground = BoardColours.mix(head, CyberGlass.BASE_FOOT, 0.78f);
            return new int[]{ground, WHITE, BoardColours.legible(0xFFB8C6DA, ground, TextInk.MIN), head};
        }
        if (stacked(board)) {
            // the other stacked boards: their own dark ground, white words, a chip in the header's colour
            StackedLooks.Pop p = StackedLooks.pop(board);
            int head = StackedLooks.head(watched, null, watchedName);
            int ground = BoardColours.mix(head, p.foot, 0.88f);
            return new int[]{ground, WHITE, BoardColours.legible(p.dim, ground, TextInk.MIN), head};
        }
        int panel = compColour(watched, watchedName);
        TextInk.Pick p = TextInk.pick(panel);
        int ground = TextInk.under(panel, p.scrim), ink = p.ink;
        int dim = BoardColours.legible(BoardColours.mix(ink, ground, 0.28f), ground, TextInk.MIN);
        int block = ink == TextInk.WHITE ? BoardColours.mix(ground, 0xFF000000, 0.4f) : BoardColours.mix(ground, 0xFFFFFFFF, 0.55f);
        return new int[]{ground, ink, dim, block};
    }

    /** Pure: a shootout's kicks scored in a score that carries them ("1–1 (4–3)", "1-1 4-3 pens"), {home, away}; else null. */
    public static String[] pens(String score) {
        if (score == null) return null;
        Matcher m = DIGITS.matcher(score);
        String[] n = new String[4];
        int i = 0;
        while (i < 4 && m.find()) n[i++] = m.group();
        return i == 4 && score.indexOf(':') < 0 ? new String[]{n[2], n[3]} : null;
    }

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    /** Pure: what the clock shows: PEN and the kicks during a shootout, else the clock (or before kick-off, its time). */
    public static String clockText(CompBug.Data d) {
        String[] p = pens(d.score);
        if (p != null) return "PEN " + p[0] + "–" + p[1];
        return CompBug.splitClock(d, false);
    }

    /** Pure: the clock's widest sample for its width (a clock of five letters or fewer is as wide as 88:88). */
    public static String sample(String clock) {
        return clock == null || clock.length() <= 5 ? "88:88" : clock;
    }

    /**
     * The clock's widest sample for a board's widths: before kick-off (PreKick) "KICK-OFF", the longest the countdown's box
     * ever shows, so the board keeps one width from the countdown to the kick-off.
     */
    static String sampleOf(CompBug.Data d) {
        return d.preOn ? PreKick.KICK : sample(clockText(d));
    }

    /** Before kick-off: the room for Homefield's mark and the longest of its words (KICK-OFF IN) at size. */
    private float preW(float size) {
        return preW(PreKick.IN, size);
    }

    private float preW(String words, float size) {
        float tw = words == null || words.isEmpty() ? 0f : c.lwm(words, size, 0.08f);
        return size * 1.3f + (tw > 0f ? size * 0.4f + tw : 0f);
    }

    /**
     * Before kick-off: Homefield's mark and its small words in caps (KICK-OFF IN; none: the mark alone) at cy, starting at x
     * (align -1), centred on it (0) or ending at it (1); its width.
     */
    private float preWords(Canvas cv, String words, float x, float cy, float size, int colour, int align) {
        float w = preW(words, size), l = align < 0 ? x : align == 0 ? x - w / 2f : x - w, s = size * 1.3f;
        fill.setShader(null);
        PreStrip.mark(cv, fill, kitPath, l, cy - s / 2f, s, 1f);
        if (words != null && !words.isEmpty()) {
            c.lwords(cv, words, l + s + size * 0.4f, cy, size, w, colour, CompBug.outfit(), -1, CompBug.W800, 0.08f);
        }
        return w;
    }

    private final CompBug c;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            img = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final PorterDuffColorFilter crestShade = new PorterDuffColorFilter(0x66000000, PorterDuff.Mode.SRC_IN);
    private final RectF r = new RectF();
    /** The shapes, made again only when the board's size or blocks change (key). */
    private final Path outer = new Path(), pill = new Path(), home = new Path(), mid = new Path(), away = new Path(), tab = new Path(),
            kitPath = new Path();
    private final float[] key = new float[10], pts = new float[8];
    private CompBug.Kind keyKind;
    /**
     * The clubs' names on the boards with a name's room (Stacked card, Sky Stack, Broadcast Bar, Sky Ribbon): the longest
     * form that fits at the board's own size (TeamNames), chosen again only when the board, its size, its width or the
     * names change; measured at nameSize.
     */
    private final TeamNames.Fit names = new TeamNames.Fit();
    private float nameSize;
    private final TeamNames.Measure nameW;

    KitBoards(CompBug c) {
        this.c = c;
        nameW = s -> c.lwm(s, nameSize, 0.04f);
        line.setStyle(Paint.Style.STROKE);
    }

    // ---- widths -----------------------------------------------------------------------------------------------------

    /** The blocks along a board for a row u high (CompBug.segs): the same sums for its width and its drawing. */
    float[] segs(CompBug.Kind k, CompBug.Data d, float u) {
        switch (k) {
            case TILES_V2: {
                float sl = u * V2_SLANT, e = u * 0.06f, wing = u * 1.62f;
                return new float[]{e + sl * 0.5f + wing, v2Centre(d, u), wing + sl * 0.5f + e};
            }
            case STACK_CARD: case SKY_STACK: {
                boolean sky = k == CompBug.Kind.SKY_STACK;
                float h = u * STACK_TALL, rowH = h * 0.35f, e = u * 0.06f;
                float code = codesW(d, rowH * 0.42f) + u * 0.3f;
                float cell = sky ? skyWell(rowH * 0.8f, rowH * 0.58f, rowH * 0.38f) : Math.max(rowH * 0.8f, c.numWm(d, rowH * 0.58f) + rowH * 0.38f);
                float[] s = {e + u * 0.28f + u * 0.2f, rowH * (sky ? SKY_CREST : 0.64f) + u * 0.22f, code, cell, u * 0.16f + e};
                // the header's room: the icon (the Sky board's larger), the clock and the minutes added
                float hh = h * 0.3f, need = e * 2f + u * 0.44f + hh * 0.7f * (sky ? SKY_ICON : 1f) + u * 0.3f
                        + c.lwm(sampleOf(d), hh * 0.46f, 0.02f)
                        + (d.preOn ? preW(hh * 0.3f) + u * 0.14f : c.lwm("+10", hh * 0.36f, 0.02f)) + u * 0.35f, sum = 0;
                for (float v : s) sum += v;
                if (need > sum) s[2] += need - sum;
                return s;
            }
            case TEAM_CAPSULE: {
                float hh = u * CAP_ROWS, e = hh * CAP_EDGE, wing = hh * CAP_WING;
                return new float[]{e + wing, capCentre(d, hh), wing + e};
            }
            case BROADCAST_BAR: case SKY_RIBBON: default: {
                float e = u * 0.05f, code = codesW(d, u * 0.42f);
                float cell = barCell(k, d, u);
                float section = u * 0.2f + u * 0.72f + u * 0.18f + code + u * 0.22f + cell + u * 0.14f;
                float clock = Math.max(u * 1.45f, c.lwm(sampleOf(d), u * 0.42f, 0.02f) + u * 0.6f) + e;
                return new float[]{u * 1.2f + e, u * 0.28f, section, u * 0.14f, section, u * 0.28f, clock};
            }
        }
    }

    /** V2's middle panel: the score with room either side, and the clock's pill under it, never narrower than 2.1 rows. */
    private float v2Centre(CompBug.Data d, float u) {
        float size = u * 0.56f, num = c.numWm(d, size), dash = c.lwm("–", size, 0f);
        float score = num * 2f + dash + size * 1.3f;
        float clock = v2PillW(d, u);
        return Math.max(u * 2.1f, Math.max(score + u * 0.7f, clock + u * V2_SLANT + u * 0.5f));
    }

    /** V2's clock pill: its clock's widest sample; before kick-off with Homefield's mark and its words beside it. */
    private float v2PillW(CompBug.Data d, float u) {
        return c.lwm(sampleOf(d), u * 0.27f, 0.02f) + (d.preOn ? preW(u * 0.19f) + u * 0.12f : 0f) + u * 0.6f;
    }

    /** Team Capsule's words in capsule heights: the score's size, the clock's size and the minutes' tag's. */
    private static final float CAP_SCORE = 0.66f, CAP_CLOCK = 0.2f, CAP_ADDED = 0.17f, CAP_PRE = 0.13f;
    /**
     * Team Capsule's emblem between the figures, in the figures' size: its box's width and height (about 80 % of the
     * figures' height: the icon fitted in it, never wider) and the clear room either side of it (wider than half time's
     * block round a figure).
     */
    static final float CAP_EMBLEM_W = 0.74f, CAP_EMBLEM_H = 0.8f, CAP_EMBLEM_GAP = 0.15f;

    /**
     * Pure: Team Capsule's centre colour for a competition (its slug, else its name): its own (the Premier League's purple,
     * the Champions League's midnight navy, the Europa League's dark charcoal, the FA Cup's crimson, the EFL Cup's green,
     * the Club World Cup's royal blue), else the competition's colour as the other kit boards have it. Team Capsule's only.
     */
    public static int capColour(CompBug.Kind watched, String slug, String name) {
        if (MyTeam.colour() != 0) return MyTeam.colour();
        switch (CompIcons.slugOf(slug, name)) {
            case "eng.1": return 0xFF37003C;
            case "uefa.europa": return 0xFF1F2024;
            default: break;
        }
        int own = ownColour(slug, name);
        return own != 0 ? own : compColour(watched, name);
    }

    /**
     * Pure: the one source of a competition's own colour where it has one past the boards' palette (TilesBoard.compColour),
     * by its slug, else its name: the Champions League's midnight navy, the Europa League's orange and the Conference
     * League's green (the boards' own), the FA Cup's crimson, the EFL Cup's (Carabao Cup, League Cup) green, the Club World
     * Cup's royal blue; 0 for any other. The Sky boards, Team Capsule, the broadcast pop-ups (BroadcastPop.compColour), the
     * match card, the fixture poster's column and the break's stings all read it, so they agree.
     */
    public static int ownColour(String slug, String name) {
        switch (CompIcons.slugOf(slug, name)) {
            case "uefa.champions": return 0xFF0A1A4F;
            case "uefa.europa": return 0xFF000000 | TilesBoard.compColour(CompBug.Kind.UEL);
            case "uefa.europa.conf": return 0xFF000000 | TilesBoard.compColour(CompBug.Kind.UECL);
            case "eng.fa": return 0xFF8C1027;
            case "eng.league_cup": return 0xFF0B7A3E;
            case "fifa.cwc": return 0xFF1E44B0;
            default: return 0;
        }
    }

    /**
     * Pure: Team Capsule's score about its emblem, {figures' size, from the middle to each figure's middle, the emblem box's
     * width, its height}, for figures num wide at size (the widest of the two) in a centre room wide: at their own size where
     * they fit, else all of it set smaller together (never under half) so the figures, the room and the emblem fit the
     * centre as it is: a goal never changes its width and a figure never touches the emblem.
     */
    public static float[] capScore(float size, float num, float room) {
        float fixed = CAP_EMBLEM_W + CAP_EMBLEM_GAP * 2f, total = num * 2f + size * fixed;
        if (total > room && total > 0f) {
            float k = Math.max(0.5f, room / total);
            size *= k;
            num *= k;
        }
        return new float[]{size, size * (CAP_EMBLEM_W / 2f + CAP_EMBLEM_GAP) + num / 2f, size * CAP_EMBLEM_W, size * CAP_EMBLEM_H};
    }

    /**
     * Team Capsule's centre for a capsule hh high: never narrower than CAP_CENTRE (the score is set smaller to fit it, never
     * wider), wider only for a clock longer than 88:88 with its tag's room.
     */
    private float capCentre(CompBug.Data d, float hh) {
        // a game clock's pill with the room for the minutes' tag beside it; any longer clock's pill (a shootout's) alone
        float game = Math.max(hh * 0.8f, c.lwm("88:88", hh * CAP_CLOCK, 0.02f) + hh * 0.34f) + capTagW("+10", hh);
        return Math.max(hh * CAP_CENTRE, Math.max(game, capPillW(d, hh)) + hh * 0.1f);
    }

    /** Team Capsule's clock pill: as wide as its clock's widest sample (88:88 for any clock of five letters or fewer). */
    private float capPillW(CompBug.Data d, float hh) {
        if (d.preOn) return Math.max(hh * 0.8f, preW(hh * CAP_PRE) + hh * 0.34f);
        float et = CompBug.extraTime(d) ? c.lwm(d.et, hh * CAP_PRE, 0.1f) + hh * 0.08f : 0f;
        return Math.max(hh * 0.8f, c.lwm(sample(clockText(d)), hh * CAP_CLOCK, 0.02f) + et + hh * 0.34f);
    }

    /** The minutes' tag's width out from under the pill. */
    private float capTagW(String added, float hh) {
        return c.lwm(added, hh * CAP_ADDED, 0.02f) + hh * 0.22f;
    }

    /** The Broadcast Bar's score cell (as wide as its figures, at least 0.86 of a row); Sky Ribbon's as wide whatever they are. */
    private float barCell(CompBug.Kind k, CompBug.Data d, float u) {
        return k == CompBug.Kind.SKY_RIBBON ? skyWell(u * 0.86f, u * 0.6f, u * 0.34f) : Math.max(u * 0.86f, c.numWm(d, u * 0.6f) + u * 0.34f);
    }

    /**
     * A Sky board's score well: at least min wide, else as wide as a nought at size with its room (pad), whatever the score
     * (a two-figure score is set smaller in it, skyScore): a goal never changes the board's width.
     */
    private float skyWell(float min, float size, float pad) {
        return Math.max(min, c.lwm("0", size, 0f) + pad);
    }

    /** The size a Sky board's figures are set at to fit their well (room wide): their own, smaller for two figures a side. */
    private float skyScore(CompBug.Data d, float size, float room) {
        float num = c.numWm(d, size);
        return num > room && num > 0f ? size * Math.max(0.5f, room / num) : size;
    }

    /** The wider of the clubs' codes, never narrower than three wide letters (so the board keeps its width game to game). */
    private float codesW(CompBug.Data d, float size) {
        return Math.max(c.lwm("WWW", size, 0.04f), Math.max(c.lwm(d.home, size, 0.04f), c.lwm(d.away, size, 0.04f)));
    }

    /**
     * The clubs' names for a board k whose names are set size high in room (rows: a row a club): their full names, short
     * names or codes, as TeamNames picks them for this room; measured only when one of these changes.
     */
    private void names(CompBug.Kind k, CompBug.Data d, float size, float room, boolean rows) {
        nameSize = size;
        names.choose(k, size, room, room, rows, d.homeFull, d.homeName, d.homeShort, d.home, d.awayFull, d.awayName, d.awayShort,
                d.away, nameW);
    }

    /** The names a board drew last ({home, away}): its codes, short or full names (tests and previews). */
    String[] namesShown() {
        return new String[]{names.home, names.away};
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    void draw(Canvas cv, CompBug.Kind k, CompBug.Data d, float[] x, float u, float h, String[] sc) {
        c.weight(CompBug.W800);
        try {
            switch (k) {
                case TILES_V2: v2(cv, d, x, u, sc); break;
                case STACK_CARD: case SKY_STACK: stack(cv, k, d, x, u, h, sc); break;
                case TEAM_CAPSULE: capsule(cv, d, x, u * CAP_ROWS, sc); break;
                default: bar(cv, k, d, x, u, sc); break;
            }
        } finally {
            c.weight(CompBug.W760);
        }
    }

    /** Whether the shapes are as last made for this board (and remembers these for next time). */
    private boolean same(CompBug.Kind k, float a, float b, float cc, float dd, float e, float f, float g, float hh, float i, float j) {
        boolean same = keyKind == k && key[0] == a && key[1] == b && key[2] == cc && key[3] == dd && key[4] == e && key[5] == f
                && key[6] == g && key[7] == hh && key[8] == i && key[9] == j;
        keyKind = k;
        key[0] = a; key[1] = b; key[2] = cc; key[3] = dd; key[4] = e; key[5] = f; key[6] = g; key[7] = hh; key[8] = i; key[9] = j;
        return same;
    }

    /** Tiles V2: the slanted bar (wings in the kits, the score on the competition's colour), the clock's pill under it. */
    private void v2(Canvas cv, CompBug.Data d, float[] x, float u, String[] sc) {
        float sl = u * V2_SLANT, k = V2_SLANT, e = u * 0.06f, left = x[0] + e, right = x[3] - e, x1 = x[1], x2 = x[2];
        float cx = (x1 + x2) / 2f;
        int comp = compColour(d.compKind, d.comp);
        String clk = clockText(d);
        float pw = Math.max(u * 1.25f, v2PillW(d, u)), pTop = u * 0.9f, pBot = u * 1.42f;
        if (!same(CompBug.Kind.TILES_V2, left, right, x1, x2, u, pw, 0, 0, 0, 0)) {
            quad(outer, left + sl, 0, right, 0, right - sl, u, left, u, u * 0.16f);
            float t = cx - (pTop - u / 2f) * k, b = cx - (pBot - u / 2f) * k;
            quad(pill, t - pw / 2f, pTop, t + pw / 2f, pTop, b + pw / 2f, pBot, b - pw / 2f, pBot, u * 0.12f);
            quad(home, left + sl, 0, x1 + sl / 2f, 0, x1 - sl / 2f, u, left, u, 0);
            quad(mid, x1 + sl / 2f, 0, x2 + sl / 2f, 0, x2 - sl / 2f, u, x1 - sl / 2f, u, 0);
            quad(away, x2 + sl / 2f, 0, right, 0, right - sl, u, x2 - sl / 2f, u, 0);
        }
        // soft drop shadows (two flat steps, no blur), the pill's under the bar's
        shadow(cv, pill, u);
        shadow(cv, outer, u);
        // the clock's pill: the competition's colour (red in added time), a fine light edge, the clock in white
        boolean et = CompBug.extraTime(d);
        fillPath(cv, pill, d.stoppage ? RED : et ? TwoLegs.AMBER : comp);
        edge(cv, pill, 0x33FFFFFF, u);
        float pc = cx - ((pTop + pBot) / 2f - u / 2f) * k, pcy = (u + pBot) / 2f;
        if (d.preOn) {
            // before kick-off: Homefield's mark and its words, then the countdown, the pair centred in the pill
            float ps = u * 0.19f, cw = c.lwm(clk, u * 0.27f, 0.02f), lw = preW(d.pre, ps), gap = lw > 0f ? u * 0.12f : 0f;
            float l = pc - (lw + gap + cw) / 2f;
            preWords(cv, d.pre, l, pcy, ps, WHITE, -1);
            c.lwords(cv, clk, l + lw + gap, pcy, u * 0.27f, cw + 1f, CompBug.faded(WHITE, d.prePulse), CompBug.outfit(), -1,
                    CompBug.W800, 0.02f);
        } else {
            c.lwords(cv, clk, pc, pcy, u * 0.27f, pw - u * 0.3f, et ? TwoLegs.AMBER_INK : WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
        // the minutes added: a small red pill joined to the clock's right
        if (d.added != null && !d.added.isEmpty()) {
            float aw = c.lwm(d.added, u * 0.24f, 0.02f) + u * 0.34f, al = pc + pw / 2f - u * 0.08f - (u * 0.04f) * k;
            float at = pcy - u * 0.17f, ab = pcy + u * 0.17f;
            r.set(al, at, al + aw, ab);
            fill.setShader(null);
            fill.setColor(RED);
            cv.drawRoundRect(r, u * 0.09f, u * 0.09f, fill);
            c.lwords(cv, d.added, al + aw / 2f, pcy, u * 0.24f, aw, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
        // the bar: the kits' wings and the competition's panel, clipped to its rounded outline
        int saved = cv.save();
        cv.clipPath(outer);
        kitIn(cv, home, kit(d, true), left, x1 + sl / 2f, u);
        kitIn(cv, away, kit(d, false), x2 - sl / 2f, right, u);
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, 0, 0, u, CompBug.lighter(comp, 0.05f), CompBug.darker(comp, 0.06f)));
        cv.drawPath(mid, fill);
        fill.setShader(null);
        mark(cv, d, cx, u / 2f, u * 0.78f, (x2 - x1) * 0.5f, 0.12f);
        // the seams between the wings and the panel: a fine dark line along each slant
        line.setColor(0x40000000);
        line.setStrokeWidth(Math.max(1f, u * 0.025f));
        cv.drawLine(x1 + sl / 2f, 0, x1 - sl / 2f, u, line);
        cv.drawLine(x2 + sl / 2f, 0, x2 - sl / 2f, u, line);
        cv.restoreToCount(saved);
        edge(cv, outer, 0x1FFFFFFF, u);
        // the crests in the middle of their wings
        float hw = (left + sl / 2f + x1) / 2f, aw2 = (x2 + right - sl / 2f) / 2f, cs = u * 0.74f;
        // a side's red cards between its crest and the panel, the crest giving way for them (RedCards)
        reddened(cv, d, 1, left + sl * 0.7f, x1 - sl * 0.7f, hw, u / 2f, cs, u, false);
        reddened(cv, d, 2, x2 + sl * 0.7f, right - sl * 0.7f, aw2, u / 2f, cs, u, false);
        if (d.figuresAway) return;
        float size = u * 0.56f;
        if (sc != null) {
            float num = c.numWm(d, size), dash = c.lwm("–", size, 0f), half = dash / 2f + size * 0.42f + num / 2f;
            c.lwords(cv, "–", cx, u / 2f, size * 0.9f, 0, WHITE, CompBug.outfit(), 0, CompBug.W800, 0f);
            c.scoreOne(cv, d, sc[0], 1, cx - half, u / 2f, size, WHITE, CompBug.outfit());
            c.scoreOne(cv, d, sc[1], 2, cx + half, u / 2f, size, WHITE, CompBug.outfit());
        } else if (d.score != null && !d.score.isEmpty()) {
            c.lwords(cv, d.score, cx, u / 2f, size * 0.7f, x2 - x1 - u * 0.6f, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
    }

    /**
     * Stacked card: the header (the competition's icon, the clock), then a row a club; clipped to its rounded card. Sky Stack
     * the same card in its light palette: the header in its blue with the chevron over it and the icon larger, the rows white.
     */
    private void stack(Canvas cv, CompBug.Kind k, CompBug.Data d, float[] x, float u, float h, String[] sc) {
        boolean sky = k == CompBug.Kind.SKY_STACK;
        float e = u * 0.06f, left = x[0] + e, right = x[5] - e, foot = h - u * 0.08f, ch = foot, rad = ch * 0.14f;
        float hh = ch * 0.3f, rowH = (ch - hh) / 2f, strip = u * 0.28f;
        int comp = compColour(d.compKind, d.comp);
        if (!same(k, left, right, foot, u, 0, 0, 0, 0, 0, 0)) {
            outer.reset();
            r.set(left, 0, right, foot);
            outer.addRoundRect(r, rad, rad, Path.Direction.CW);
            if (sky) chevrons(left, 0, right, hh);
        }
        if (sky) ambient(cv, left, 0, right, foot, rad, u);
        else shadow(cv, outer, u);
        int saved = cv.save();
        cv.clipPath(outer);
        boolean et = CompBug.extraTime(d);
        if (et) {
            // extra time: the header amber, a faint fall from top to foot (TwoLegs), the icon as ever
            fill.setColor(0xFF000000);
            fill.setShader(c.lgradient(0, 0, 0, hh, CompBug.lighter(TwoLegs.AMBER, 0.1f), CompBug.darker(TwoLegs.AMBER, 0.06f)));
            cv.drawRect(left, 0, right, hh, fill);
            fill.setShader(null);
            if (sky) emblem(cv, d, left + u * 0.22f + hh * 0.35f * SKY_ICON, hh / 2f, hh * 0.62f * SKY_ICON, hh * 1.1f * SKY_ICON, 1f);
            else mark(cv, d, left + u * 0.22f + hh * 0.35f, hh / 2f, hh * 0.62f, hh * 1.1f, 1f);
        } else if (sky) {
            // the header in the Sky boards' own blue with its chevron, the icon larger
            skyGround(cv, left, 0, right, hh, skyColour(d));
            emblem(cv, d, left + u * 0.22f + hh * 0.35f * SKY_ICON, hh / 2f, hh * 0.62f * SKY_ICON, hh * 1.1f * SKY_ICON, 1f);
        } else {
            // the header in the competition's colour, a faint fall from top to foot, a dark hairline under it
            fill.setColor(0xFF000000);
            fill.setShader(c.lgradient(0, 0, 0, hh, CompBug.lighter(comp, 0.07f), CompBug.darker(comp, 0.08f)));
            cv.drawRect(left, 0, right, hh, fill);
            fill.setShader(null);
            mark(cv, d, left + u * 0.22f + hh * 0.35f, hh / 2f, hh * 0.62f, hh * 1.1f, 1f);
        }
        String clk = clockText(d);
        float clockRight = right - u * 0.22f, cs = hh * 0.46f, cw = c.lwm(clk, cs, 0.02f);
        if (d.stoppage) {
            r.set(clockRight - cw - u * 0.14f, hh * 0.2f, clockRight + u * 0.1f, hh * 0.8f);
            fill.setColor(RED);
            cv.drawRoundRect(r, u * 0.1f, u * 0.1f, fill);
        }
        c.lwords(cv, clk, clockRight, hh / 2f, cs, right - left - hh * 1.4f, d.preOn ? CompBug.faded(WHITE, d.prePulse)
                : et ? TwoLegs.AMBER_INK : WHITE, CompBug.outfit(), 1, CompBug.W800, 0.02f);
        // extra time: which half in small caps just before the clock, where the header has the room
        if (et) {
            // clear of the icon (its right edge, then a small gap), and only when the words fit there whole
            float icon = sky ? SKY_ICON : 1f, from = left + u * 0.22f + hh * 0.35f * icon + hh * 0.55f * icon + u * 0.12f;
            float to = clockRight - cw - u * 0.14f, ew = c.lwm(d.et, hh * 0.28f, 0.1f);
            if (to - from >= ew) c.lwords(cv, d.et, to, hh / 2f, hh * 0.28f, to - from, TwoLegs.AMBER_INK, CompBug.outfit(), 1,
                    CompBug.W800, 0.1f);
        }
        // before kick-off: Homefield's mark and its words in small caps just before the countdown
        if (d.preOn) preWords(cv, d.pre, clockRight - cw - u * 0.14f, hh / 2f, hh * 0.3f, WHITE, 1);
        if (d.added != null && !d.added.isEmpty()) {
            float as = hh * 0.36f, aw = c.lwm(d.added, as, 0.02f) + u * 0.24f, ar = clockRight - cw - u * (d.stoppage ? 0.24f : 0.14f);
            r.set(ar - aw, hh * 0.24f, ar, hh * 0.76f);
            fill.setColor(RED);
            cv.drawRoundRect(r, u * 0.08f, u * 0.08f, fill);
            c.lwords(cv, d.added, ar - aw / 2f, hh / 2f, as, aw, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
        fill.setColor(sky ? 0x2E000000 : 0x73000000);
        cv.drawRect(left, hh - Math.max(1f, u * 0.025f), right, hh, fill);
        // the clubs' rows, matte charcoal (Sky Stack's flat white), a fine divider between them
        int ink = sky ? OBSIDIAN : WHITE;
        float size = rowH * 0.58f;
        if (sky) size = skyScore(d, size, x[4] - x[3] - rowH * 0.24f);
        // each row's name: its full name where the card has the room, else its short name, else its code
        float nameRoom = x[3] - x[2] - u * 0.2f;
        // the room the red cards take beside a name (RedCards) taken from it first, so a shorter name is chosen for them
        float redCap = c.capOf(rowH * 0.42f, CompBug.outfit());
        names(k, d, rowH * 0.42f, nameRoom - redRoom(d, redCap), true);
        for (int side = 1; side <= 2; side++) {
            float t = hh + rowH * (side - 1), b = t + rowH, cy = (t + b) / 2f;
            if (sky) {
                fill.setShader(null);
                fill.setColor(SKY_PANEL);
            } else {
                fill.setColor(0xFF000000);
                fill.setShader(c.lgradient(0, t, 0, b, CHARCOAL_TOP, CHARCOAL_FOOT));
            }
            cv.drawRect(left, t, right, b, fill);
            fill.setShader(null);
            boolean homeSide = side == 1;
            kitStrip(cv, kit(d, homeSide), left, t, left + strip, b);
            float box = rowH * (sky ? SKY_CREST : 0.64f);
            crestIn(cv, homeSide ? d.homeCrest : d.awayCrest, x[1], cy - box / 2f, box);
            c.lname(cv, d, side, 1, homeSide ? names.home : names.away, x[2], cy, rowH * 0.42f, nameRoom, ink, CompBug.outfit(), -1,
                    CompBug.W800, 0.04f);
            if (sky) skyWell(cv, x[3], t + rowH * 0.14f, x[4], b - rowH * 0.14f, u);
            else cell(cv, x[3], t + rowH * 0.14f, x[4], b - rowH * 0.14f, u);
            if (sc != null && !d.figuresAway) {
                c.scoreOne(cv, d, sc[side - 1], side, (x[3] + x[4]) / 2f, cy, size, ink, CompBug.outfit());
            }
        }
        fill.setColor(sky ? SKY_HAIRLINE : DIVIDER);
        cv.drawRect(left + strip, hh + rowH - Math.max(1f, u * 0.02f) / 2f, right, hh + rowH + Math.max(1f, u * 0.02f) / 2f, fill);
        cv.restoreToCount(saved);
        edge(cv, outer, sky ? 0x1F000000 : 0x1FFFFFFF, u);
        topLight(cv, left + rad, right - rad, u);
    }

    /**
     * Broadcast Bar: one flat row of seven segments, symmetrical about its seam; the minutes added under the clock. Sky Ribbon
     * the same bar in its light palette: its blue endcaps with the chevron over them (the icon larger), the clubs on white, a
     * light hairline for the seam.
     */
    private void bar(Canvas cv, CompBug.Kind k, CompBug.Data d, float[] x, float u, String[] sc) {
        boolean sky = k == CompBug.Kind.SKY_RIBBON;
        float e = u * 0.05f, left = x[0] + e, right = x[7] - e, rad = u * 0.3f;
        int comp = compColour(d.compKind, d.comp);
        float capL = x[6], capW = right - capL, tw = capW * 0.7f, tl = capL + (capW - tw) / 2f;
        if (!same(k, left, right, capL, u, 0, 0, 0, 0, 0, 0)) {
            if (sky) chevrons(left, 0, right, u);
            outer.reset();
            r.set(left, 0, right, u);
            outer.addRoundRect(r, rad, rad, Path.Direction.CW);
            tab.reset();
            r.set(tl, u * 0.5f, tl + tw, u * 1.26f);
            tab.addRoundRect(r, u * 0.12f, u * 0.12f, Path.Direction.CW);
        }
        boolean added = d.added != null && !d.added.isEmpty();
        // the minutes added: a small red tab under the clock's endcap (the bar covers its top): the bar's width never changes
        if (added) {
            shadow(cv, tab, u);
            fillPath(cv, tab, RED);
            c.lwords(cv, d.added, tl + tw / 2f, u * 1.08f, u * 0.24f, tw - u * 0.1f, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        } else if (d.preOn) {
            // before kick-off the same tab in the endcap's colour holds Homefield's mark and its words (KICK-OFF IN)
            shadow(cv, tab, u);
            fillPath(cv, tab, sky ? ribbonColour(d.compKind, d.compSlug, d.comp) : CompBug.darker(comp, 0.12f));
            float ps = Math.min(u * 0.15f, (tw - u * 0.16f) / Math.max(1f, preW(d.pre, 1f)));
            preWords(cv, d.pre, tl + tw / 2f, u * 1.08f, ps, WHITE, 0);
        }
        if (sky) ambient(cv, left, 0, right, u, rad, u);
        else shadow(cv, outer, u);
        int saved = cv.save();
        cv.clipPath(outer);
        if (sky) {
            // Sky Ribbon's endcaps in its own blue with the chevron over them (the clock's red in added time); in the
            // Champions League the Broadcast Bar's colour for it, shaded as the Broadcast Bar shades it
            int ribbon = ribbonColour(d.compKind, d.compSlug, d.comp);
            skyGround(cv, left, 0, x[1], u, ribbon, ribbonShades(ribbon, d.compKind, d.compSlug, d.comp));
            if (d.stoppage || CompBug.extraTime(d)) {
                int capG = d.stoppage ? RED : TwoLegs.AMBER;
                fill.setColor(0xFF000000);
                fill.setShader(c.lgradient(0, 0, 0, u, CompBug.lighter(capG, 0.07f), CompBug.darker(capG, 0.08f)));
                cv.drawRect(x[6], 0, right, u, fill);
            } else {
                skyGround(cv, x[6], 0, right, u, ribbon, ribbonShades(ribbon, d.compKind, d.compSlug, d.comp));
            }
            // the clubs' sections and the seam between their wells flat white
            fill.setShader(null);
            fill.setColor(SKY_PANEL);
            cv.drawRect(x[2], 0, x[5], u, fill);
        } else {
            // the competition's endcap: its colour, a faint fall, its icon alone in white
            fill.setColor(0xFF000000);
            fill.setShader(c.lgradient(0, 0, 0, u, CompBug.lighter(comp, 0.07f), CompBug.darker(comp, 0.08f)));
            cv.drawRect(left, 0, x[1], u, fill);
            // the clock's endcap: the same (red in added time)
            int clockGround = d.stoppage ? RED : CompBug.extraTime(d) ? TwoLegs.AMBER : comp;
            fill.setColor(0xFF000000);
            fill.setShader(c.lgradient(0, 0, 0, u, CompBug.lighter(clockGround, 0.07f), CompBug.darker(clockGround, 0.08f)));
            cv.drawRect(x[6], 0, right, u, fill);
            // the clubs' sections in matte charcoal
            fill.setColor(0xFF000000);
            fill.setShader(c.lgradient(0, 0, 0, u, CHARCOAL_TOP, CHARCOAL_FOOT));
            cv.drawRect(x[2], 0, x[3], u, fill);
            cv.drawRect(x[4], 0, x[5], u, fill);
            fill.setShader(null);
        }
        kitStrip(cv, kit(d, true), x[1], 0, x[2], u);
        kitStrip(cv, kit(d, false), x[5], 0, x[6], u);
        float px = Math.max(1f, u * 0.02f);
        if (sky) {
            // the seam: one light hairline between the wells
            fill.setColor(SKY_HAIRLINE);
            float sx = (x[3] + x[4]) / 2f;
            cv.drawRect(sx - px / 2f, u * 0.13f, sx + px / 2f, u * 0.87f, fill);
            emblem(cv, d, (left + x[1]) / 2f, u / 2f, u * SKY_RIBBON_ICON, x[1] - left - u * 0.12f, 1f);
        } else {
            // the seam: a dark groove with a faint light edge either side
            fill.setColor(SEAM);
            cv.drawRect(x[3], 0, x[4], u, fill);
            fill.setColor(DIVIDER);
            cv.drawRect(x[3], 0, x[3] + px, u, fill);
            cv.drawRect(x[4] - px, 0, x[4], u, fill);
            mark(cv, d, (left + x[1]) / 2f, u / 2f, u * 0.62f, x[1] - left - u * 0.2f, 1f);
        }
        String clk = clockText(d);
        c.lwords(cv, clk, (x[6] + right) / 2f, u / 2f, u * 0.42f, right - x[6] - u * 0.2f,
                d.preOn ? CompBug.faded(WHITE, d.prePulse) : CompBug.extraTime(d) ? TwoLegs.AMBER_INK : WHITE, CompBug.outfit(), 0,
                CompBug.W800, 0.02f);
        // home: crest, code, score cell; away the mirror of it about the seam
        int ink = sky ? OBSIDIAN : WHITE;
        float box = u * 0.72f, cellW = barCell(k, d, u), cy = u / 2f;
        crestIn(cv, d.homeCrest, x[2] + u * 0.2f, cy - box / 2f, box);
        crestIn(cv, d.awayCrest, x[5] - u * 0.2f - box, cy - box / 2f, box);
        float codeW = x[3] - x[2] - u * (0.2f + 0.72f + 0.18f + 0.22f + 0.14f) - cellW;
        // both clubs' full names where the bar has the room, else both short names, else both codes
        names(k, d, u * 0.42f, codeW - redRoom(d, c.capOf(u * 0.42f, CompBug.outfit())), false);
        // each name's red cards on its side towards its score cell (RedCards)
        c.lname(cv, d, 1, 1, names.home, x[2] + u * 1.1f, cy, u * 0.42f, codeW, ink, CompBug.outfit(), -1, CompBug.W800, 0.04f);
        c.lname(cv, d, 2, -1, names.away, x[5] - u * 1.1f, cy, u * 0.42f, codeW, ink, CompBug.outfit(), 1, CompBug.W800, 0.04f);
        float hl = x[3] - u * 0.14f - cellW, ar = x[4] + u * 0.14f;
        if (sky) {
            skyWell(cv, hl, u * 0.13f, hl + cellW, u * 0.87f, u);
            skyWell(cv, ar, u * 0.13f, ar + cellW, u * 0.87f, u);
        } else {
            cell(cv, hl, u * 0.13f, hl + cellW, u * 0.87f, u);
            cell(cv, ar, u * 0.13f, ar + cellW, u * 0.87f, u);
        }
        if (sc != null && !d.figuresAway) {
            float size = sky ? skyScore(d, u * 0.6f, cellW - u * 0.2f) : u * 0.6f;
            c.scoreOne(cv, d, sc[0], 1, hl + cellW / 2f, cy, size, ink, CompBug.outfit());
            c.scoreOne(cv, d, sc[1], 2, ar + cellW / 2f, cy, size, ink, CompBug.outfit());
        }
        cv.restoreToCount(saved);
        edge(cv, outer, sky ? 0x1F000000 : 0x1FFFFFFF, u);
        topLight(cv, left + rad, right - rad, u);
    }

    /**
     * Team Capsule: the capsule (home's wing, the centre with its curved sides over the wings, away's wing), shaded from top
     * to foot with a soft bevel inside its edge, the crests and the score; the clock's pill over its foot. u: the capsule's
     * height (CAP_ROWS rows).
     */
    private void capsule(Canvas cv, CompBug.Data d, float[] x, float u, String[] sc) {
        float e = u * CAP_EDGE, left = x[0] + e, right = x[3] - e, x1 = x[1], x2 = x[2], cx = (x1 + x2) / 2f, b = u * CAP_BULGE;
        float rad = u / 2f, px = Math.max(1f, u * 0.018f);
        int comp = capColour(d.compKind, d.compSlug, d.comp);
        if (!same(CompBug.Kind.TEAM_CAPSULE, left, right, x1, x2, u, 0, 0, 0, 0, 0)) {
            outer.reset();
            r.set(left, 0, right, u);
            outer.addRoundRect(r, rad, rad, Path.Direction.CW);
            // the centre: straight along the top and foot, its sides bulging b out into the wings
            mid.reset();
            mid.moveTo(x1, 0);
            mid.lineTo(x2, 0);
            mid.quadTo(x2 + b * 2f, u / 2f, x2, u);
            mid.lineTo(x1, u);
            mid.quadTo(x1 - b * 2f, u / 2f, x1, 0);
            mid.close();
        }
        // its soft shadow on the pitch: a few faint steps growing out under it (no blur)
        ambient(cv, left, 0, right, u, rad, u);
        int saved = cv.save();
        cv.clipPath(outer);
        TilesBoard.Kit hk = kit(d, true), ak = kit(d, false);
        wing(cv, hk, left, x1 + b, u);
        wing(cv, ak, x2 - b, right, u);
        // the centre lies over the wings: a faint shade along each curved side, then the centre in the competition's colour
        fill.setShader(null);
        fill.setColor(0x33000000);
        cv.save();
        cv.translate(-u * 0.04f, 0);
        cv.drawPath(mid, fill);
        cv.translate(u * 0.08f, 0);
        cv.drawPath(mid, fill);
        cv.restore();
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, 0, 0, u, CompBug.lighter(comp, 0.06f), CompBug.darker(comp, 0.12f)));
        cv.drawPath(mid, fill);
        fill.setShader(null);
        // before kick-off (no score yet) the competition's icon faint behind the time; with a score, crisp between the figures
        if (sc == null) mark(cv, d, cx, u * 0.45f, u * 0.86f, (x2 - x1) * 0.8f, 0.22f);
        // the whole capsule a touch lighter at its top and deeper at its foot
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, 0, 0, u * 0.5f, 0x1AFFFFFF, 0x00FFFFFF));
        cv.drawRect(left, 0, right, u * 0.5f, fill);
        fill.setShader(c.lgradient(0, u * 0.5f, 0, u, 0x00000000, 0x2E000000));
        cv.drawRect(left, u * 0.5f, right, u, fill);
        fill.setShader(null);
        cv.restoreToCount(saved);
        // a soft bevel: a light line just inside its edge, brightest at the top and gone by the middle; a fine dark rim
        float in = px * 1.1f;
        line.setStrokeWidth(px * 1.2f);
        line.setColor(0xFF000000);
        line.setShader(c.lgradient(0, 0, 0, u * 0.6f, 0x4DFFFFFF, 0x00FFFFFF));
        r.set(left + in, in, right - in, u - in);
        cv.drawRoundRect(r, rad - in, rad - in, line);
        line.setShader(null);
        line.setStrokeWidth(px);
        line.setColor(0x38000000);
        cv.drawPath(outer, line);
        // the crests in the middle of what shows of their wings
        // large: about 68 % of the capsule's height, centred in what shows of the wing
        float cs = u * 0.68f;
        // a side's red cards between its crest and the centre, the crest giving way for them (RedCards)
        reddened(cv, d, 1, left + u * 0.16f, x1 - b - u * 0.04f, (left + u * 0.1f + x1 - b) / 2f, u / 2f, cs, u, true);
        reddened(cv, d, 2, x2 + b + u * 0.04f, right - u * 0.16f, (x2 + b + right - u * 0.1f) / 2f, u / 2f, cs, u, true);
        // the score: two tabular figures with the competition's emblem between them (no dash), crisp and opaque in white,
        // as high as the figures; a touch above the middle (the pill stands under it)
        float sy = u * 0.44f;
        if (sc != null) {
            // all of it set smaller together where two long figures a side would not fit the centre (its width never changes)
            float size = u * CAP_SCORE;
            float[] at = capScore(size, c.numWm(d, size), x2 - x1 - u * 0.2f);
            emblem(cv, d, cx, sy, at[3], at[2], 1f);
            if (!d.figuresAway) {
                c.scoreOne(cv, d, sc[0], 1, cx - at[1], sy, at[0], WHITE, CompBug.outfit());
                c.scoreOne(cv, d, sc[1], 2, cx + at[1], sy, at[0], WHITE, CompBug.outfit());
            }
        } else if (d.preOn) {
            // before kick-off: the countdown large in the centre (its hours' "h" small after it), KICK-OFF pulsing at 0
            String clk = clockText(d), big = clk, small = "";
            if (clk.endsWith(" h")) {
                big = clk.substring(0, clk.length() - 2);
                small = "h";
            }
            boolean digits = clk.length() <= 6;
            float size = u * CAP_SCORE * (digits ? 0.86f : 0.5f), room = x2 - x1 - u * 0.36f;
            float sw = small.isEmpty() ? 0f : c.lwm(small, size * 0.4f, 0f) + size * 0.06f;
            float bw = Math.min(c.lwm(big, size, 0.01f), room - sw), l = cx - (bw + sw) / 2f;
            int ink = CompBug.faded(WHITE, d.prePulse);
            c.lwords(cv, big, l, digits ? sy : u / 2f, size, bw + 1f, ink, CompBug.outfit(), -1, CompBug.W800, 0.01f);
            if (!small.isEmpty()) {
                c.lwords(cv, small, l + bw + size * 0.06f, sy + size * 0.22f, size * 0.4f, sw, ink, CompBug.outfit(), -1,
                        CompBug.W800, 0f);
            }
            // the pill under it holds Homefield's mark and its words; none at the kick-off itself
            if (d.pre == null || d.pre.isEmpty()) return;
            float pw = capPillW(d, u), pt = u * CAP_PILL_TOP, pb = u * CAP_PILL_FOOT, ph = pb - pt, pcy = (pt + pb) / 2f;
            float pl = cx - pw / 2f, pr = pl + pw;
            ambient(cv, pl, pt, pr, pb, ph / 2f, u * 0.45f);
            int deep = pillColour(comp);
            r.set(pl, pt, pr, pb);
            fill.setColor(0xFF000000);
            fill.setShader(c.lgradient(0, pt, 0, pb, CompBug.lighter(deep, 0.05f), CompBug.darker(deep, 0.1f)));
            cv.drawRoundRect(r, ph / 2f, ph / 2f, fill);
            fill.setShader(null);
            line.setColor(0x26FFFFFF);
            line.setStrokeWidth(px);
            r.inset(px / 2f, px / 2f);
            cv.drawRoundRect(r, ph / 2f, ph / 2f, line);
            preWords(cv, d.pre, cx, pcy, u * CAP_PRE, WHITE, 0);
            return;
        } else if (!d.figuresAway) {
            float size = u * CAP_SCORE;
            if (d.score != null && !d.score.isEmpty()) {
                c.lwords(cv, d.score, cx, sy, size * 0.62f, x2 - x1 - u * 0.4f, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
            }
        }
        // the clock's pill over the capsule's foot, the minutes added in a red tag joined to its right (the pair centred)
        String clk = clockText(d);
        // before kick-off the centre has its time: no pill under it saying the same
        if (clk.isEmpty() || sc == null && clk.equals(d.score)) return;
        boolean added = d.added != null && !d.added.isEmpty();
        float pw = capPillW(d, u), pt = u * CAP_PILL_TOP, pb = u * CAP_PILL_FOOT, ph = pb - pt, pcy = (pt + pb) / 2f;
        // the tag slides out from under the pill as the minutes are put up (and back as they end), the pair kept centred
        float slide = added ? Math.max(0f, Math.min(1f, d.addedSlide)) : 0f;
        float as = u * CAP_ADDED, tw = added ? capTagW(d.added, u) : 0f, vis = tw * slide;
        float pl = cx - (pw + vis) / 2f, pr = pl + pw;
        ambient(cv, pl, pt, pr + vis, pb, ph / 2f, u * 0.45f);
        if (vis > 0.5f) {
            float th = ph * 0.8f;
            r.set(pr - ph * 0.5f, pcy - th / 2f, pr + vis, pcy + th / 2f);
            fill.setShader(null);
            fill.setColor(RED);
            cv.drawRoundRect(r, th / 2f, th / 2f, fill);
            c.lwords(cv, d.added, pr + vis - tw / 2f - u * 0.015f, pcy, as, tw, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
        boolean et = CompBug.extraTime(d);
        int deep = et ? TwoLegs.AMBER : pillColour(comp);
        r.set(pl, pt, pr, pb);
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, pt, 0, pb, CompBug.lighter(deep, 0.05f), CompBug.darker(deep, 0.1f)));
        cv.drawRoundRect(r, ph / 2f, ph / 2f, fill);
        fill.setShader(null);
        line.setColor(0x26FFFFFF);
        line.setStrokeWidth(px);
        r.inset(px / 2f, px / 2f);
        cv.drawRoundRect(r, ph / 2f, ph / 2f, line);
        if (et) {
            // extra time: which half in small caps, then the clock, the pair centred in the amber pill
            float es = u * CAP_PRE, ew = c.lwm(d.et, es, 0.1f), cw = c.lwm(clk, u * CAP_CLOCK, 0.02f), gap = u * 0.08f;
            float l0 = (pl + pr) / 2f - (ew + gap + cw) / 2f;
            c.lwords(cv, d.et, l0, pcy, es, ew + 1f, TwoLegs.AMBER_INK, CompBug.outfit(), -1, CompBug.W800, 0.1f);
            c.lwords(cv, clk, l0 + ew + gap, pcy, u * CAP_CLOCK, cw + 1f, TwoLegs.AMBER_INK, CompBug.outfit(), -1, CompBug.W800, 0.02f);
        } else {
            c.lwords(cv, clk, (pl + pr) / 2f, pcy, u * CAP_CLOCK, pw - u * 0.18f, WHITE, CompBug.outfit(), 0, CompBug.W800, 0.02f);
        }
    }

    /** A capsule's wing in its kit as Tiles draws it: its body, its pattern across the wing (BoardPaint.kit). */
    private void wing(Canvas cv, TilesBoard.Kit kit, float l, float rr, float u) {
        BoardPaint.kit(cv, fill, kitPath, kit, l, 0, rr, u);
    }

    /** A capsule's crest in full colour with a soft shade under it; with none yet, a faint ring where it goes (never a code). */
    private void capCrest(Canvas cv, Bitmap b, TilesBoard.Kit kit, float cx, float cy, float size, float u) {
        if (fit(b, cx - size / 2f, cy - size / 2f, size)) {
            r.offset(u * 0.015f, u * 0.03f);
            img.setColorFilter(crestShade);
            img.setAlpha(255);
            cv.drawBitmap(b, null, r, img);
            r.offset(-u * 0.015f, -u * 0.03f);
            img.setColorFilter(null);
            cv.drawBitmap(b, null, r, img);
            return;
        }
        line.setColor(CompBug.faded(TilesBoard.codeInk(kit).ink, 0.4f));
        line.setStrokeWidth(Math.max(1f, u * 0.035f));
        cv.drawCircle(cx, cy, size * 0.36f, line);
    }

    /** A soft ambient shadow under a rounded shape: four faint steps, each a little larger and lower (no blur). */
    private void ambient(Canvas cv, float l, float t, float rr, float b, float rad, float u) {
        fill.setShader(null);
        for (int i = 0; i < 4; i++) {
            float g = u * (0.012f + 0.02f * i);
            r.set(l - g * 0.6f, t + u * 0.03f - g * 0.2f, rr + g * 0.6f, b + u * 0.04f + g);
            fill.setColor((0x1A - i * 4) << 24);
            cv.drawRoundRect(r, rad + g, rad + g, fill);
        }
    }

    // ---- parts ------------------------------------------------------------------------------------------------------

    /** The Sky boards' faint sweep (soft diagonal light bands), made again only when the board's size changes. */
    private final Path chevron = new Path();
    /** The sweep's light over the blue at its top, fading to nothing by SKY_SWEEP_FADE of the height. */
    static final int SKY_SWEEP = 0x26FFFFFF;
    static final float SKY_SWEEP_FADE = 0.85f;
    /** The Sky blue from top to foot, as the broadcast's header: a bright royal deepening down. */
    static final int SKY_TOP = 0xFF1E4BCC, SKY_FOOT = 0xFF0A22A0;
    /** The bands' widths and the gaps after them, in heights, repeated across; and how far a band leans (its foot right). */
    private static final float[] SWEEP = {0.62f, 0.34f, 0.9f, 0.24f, 0.44f, 0.7f, 0.76f, 0.4f};
    private static final float SWEEP_LEAN = 0.5f;

    /** Pure geometry: the sweep's bands across (l, t) to (r, b), each a soft parallelogram leaning right toward its foot. */
    private void chevrons(float l, float t, float rr, float b) {
        chevron.reset();
        float hgt = b - t, lean = hgt * SWEEP_LEAN, x0 = l - lean + hgt * 0.5f;
        for (int i = 0; x0 < rr; i = (i + 2) % SWEEP.length) {
            float w = SWEEP[i] * hgt;
            chevron.moveTo(x0, t);
            chevron.lineTo(x0 + w, t);
            chevron.lineTo(x0 + w + lean, b);
            chevron.lineTo(x0 + lean, b);
            chevron.close();
            x0 += w + SWEEP[i + 1] * hgt;
        }
    }

    /**
     * A Sky board's ground over (l, t) to (r, b) in the competition's colour: a touch brighter at the top, deepening to its
     * foot, the sweep's soft light bands over it fading out toward the foot, kept to the rectangle. Its gradients are kept
     * (CompBug.lgradient), its bands made on size change.
     */
    private void skyGround(Canvas cv, float l, float t, float rr, float b, int comp) {
        skyGround(cv, l, t, rr, b, comp, skyShades(comp));
    }

    /** The same over shades of its own, {top, foot} (Sky Ribbon's in the Champions League: the Broadcast Bar's). */
    private void skyGround(Canvas cv, float l, float t, float rr, float b, int comp, int[] shade) {
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, t, 0, b, shade[0], shade[1]));
        cv.drawRect(l, t, rr, b, fill);
        fill.setShader(c.lgradient(0, t, 0, t + (b - t) * SKY_SWEEP_FADE, SKY_SWEEP, 0x00FFFFFF));
        cv.save();
        cv.clipRect(l, t, rr, b);
        cv.drawPath(chevron, fill);
        cv.restore();
        fill.setShader(null);
    }

    /**
     * A Sky board's competition colour (skyColour below); the Premier League keeps the broadcast's own Sky blue
     * (SKY_PREMIER, which skyShades draws as SKY_TOP to SKY_FOOT).
     */
    private static int skyColour(CompBug.Data d) {
        return skyColour(d.compKind, d.compSlug, d.comp);
    }

    /**
     * Pure: a Sky board's competition colour by its slug, else its name: the Europa League's orange and the Conference
     * League's green (the boards' own competition colours), the Premier League's Sky blue, any other as Team Capsule has it.
     */
    static int skyColour(CompBug.Kind watched, String slug, String name) {
        if (MyTeam.colour() != 0) return MyTeam.colour();
        int own = ownColour(slug, name);
        if (own != 0) return own;
        int c = capColour(watched, slug, name);
        return c == 0xFF37003C || c == PL_PURPLE ? SKY_PREMIER : c;
    }

    /**
     * Pure: Sky Ribbon's endcaps' colour: in the Champions League the Broadcast Bar's colour for it (compColour, which is
     * TilesBoard.compColour(UCL), never Team Capsule's navy), any other competition's its Sky colour (skyColour). Sky Stack
     * keeps skyColour for the Champions League too.
     */
    public static int ribbonColour(CompBug.Kind watched, String slug, String name) {
        if (MyTeam.colour() != 0) return MyTeam.colour();
        if (champions(watched, slug, name)) return compColour(CompBug.Kind.UCL, name);
        return skyColour(watched, slug, name);
    }

    /** Pure: Sky Ribbon's endcaps' {top, foot}: the Broadcast Bar's fall in the Champions League, else skyShades. */
    static int[] ribbonShades(int ribbon, CompBug.Kind watched, String slug, String name) {
        if (champions(watched, slug, name)) return new int[]{CompBug.lighter(ribbon, 0.07f), CompBug.darker(ribbon, 0.08f)};
        return skyShades(ribbon);
    }

    /** Pure: a Champions League game (its slug, else the competition it is known as, else its name). */
    static boolean champions(CompBug.Kind watched, String slug, String name) {
        if ("uefa.champions".equals(CompIcons.slugOf(slug, name))) return true;
        return TilesBoard.compOf(watched, name) == CompBug.Kind.UCL;
    }

    /** The Premier League's Sky ground, a marker colour for skyShades (its top shade). */
    static final int SKY_PREMIER = SKY_TOP;

    /**
     * Pure: a Sky board's ground from the competition's colour, {top, foot}: the Sky blue as the broadcast has it for the
     * Premier League, any other lifted a little at the top and deepened at the foot.
     */
    static int[] skyShades(int comp) {
        if (comp == SKY_PREMIER) return new int[]{SKY_TOP, SKY_FOOT};
        int base = CompBug.solid(comp);
        return new int[]{BoardColours.mix(base, 0xFFFFFFFF, 0.1f), BoardColours.mix(base, 0xFF000000, 0.3f)};
    }

    /**
     * A Sky board's recessed score well: light grey falling a touch deeper (#EAECEF to #E2E4E9), rounded, a soft shade inside
     * its top and a light line along its foot (its bevel), a faint hairline round it.
     */
    private void skyWell(Canvas cv, float l, float t, float rr, float b, float u) {
        float rad = u * 0.2f, w = Math.max(1f, u * 0.02f);
        r.set(l, t, rr, b);
        fill.setColor(0xFF000000);
        fill.setShader(c.lgradient(0, t, 0, b, SKY_WELL_TOP, SKY_WELL_FOOT));
        cv.drawRoundRect(r, rad, rad, fill);
        fill.setShader(null);
        fill.setColor(0x24000000);
        cv.drawRect(l + rad * 0.6f, t + w * 0.5f, rr - rad * 0.6f, t + w * 1.5f, fill);
        fill.setColor(0xB3FFFFFF);
        cv.drawRect(l + rad * 0.6f, b - w * 1.5f, rr - rad * 0.6f, b - w * 0.5f, fill);
        line.setColor(0x14000000);
        line.setStrokeWidth(w);
        r.inset(w / 2f, w / 2f);
        cv.drawRoundRect(r, rad, rad, line);
    }

    /** A four-cornered shape through its corners (clockwise from top-left), each corner rounded by rad (0: sharp). */
    private void quad(Path p, float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, float rad) {
        pts[0] = ax; pts[1] = ay; pts[2] = bx; pts[3] = by; pts[4] = cx; pts[5] = cy; pts[6] = dx; pts[7] = dy;
        p.reset();
        if (rad <= 0f) {
            p.moveTo(ax, ay);
            p.lineTo(bx, by);
            p.lineTo(cx, cy);
            p.lineTo(dx, dy);
            p.close();
            return;
        }
        for (int i = 0; i < 4; i++) {
            float px = pts[i * 2], py = pts[i * 2 + 1];
            int pv = (i + 3) % 4, nx = (i + 1) % 4;
            float vx = pts[pv * 2] - px, vy = pts[pv * 2 + 1] - py, wx = pts[nx * 2] - px, wy = pts[nx * 2 + 1] - py;
            float lv = (float) Math.hypot(vx, vy), lw = (float) Math.hypot(wx, wy);
            float kv = Math.min(0.5f, rad / Math.max(1e-3f, lv)), kw = Math.min(0.5f, rad / Math.max(1e-3f, lw));
            float sx = px + vx * kv, sy = py + vy * kv;
            if (i == 0) p.moveTo(sx, sy);
            else p.lineTo(sx, sy);
            p.quadTo(px, py, px + wx * kw, py + wy * kw);
        }
        p.close();
    }

    /** A soft drop shadow under a shape: two flat, faint steps below it (no blur). */
    private void shadow(Canvas cv, Path p, float u) {
        fill.setShader(null);
        fill.setColor(0x24000000);
        cv.save();
        cv.translate(0, u * 0.05f);
        cv.drawPath(p, fill);
        cv.translate(0, -u * 0.025f);
        fill.setColor(0x2E000000);
        cv.drawPath(p, fill);
        fill.setColor(0xFF000000);
        cv.restore();
    }

    private void fillPath(Canvas cv, Path p, int colour) {
        fill.setShader(null);
        fill.setColor(colour);
        cv.drawPath(p, fill);
    }

    /** A fine light edge round a shape (its 1dp highlight). */
    private void edge(Canvas cv, Path p, int colour, float u) {
        line.setColor(colour);
        line.setStrokeWidth(Math.max(1f, u * 0.025f));
        cv.drawPath(p, line);
    }

    /** A brighter fine line along the top edge, between the corners. */
    private void topLight(Canvas cv, float l, float rr, float u) {
        float w = Math.max(1f, u * 0.025f);
        fill.setShader(null);
        fill.setColor(0x2EFFFFFF);
        cv.drawRect(l, w * 0.5f, rr, w * 1.5f, fill);
    }

    /** The kit a side wears: Tiles' own (CompBug.kitOf: TilesBoard.choose's, else a plain one in its club's colour). */
    private TilesBoard.Kit kit(CompBug.Data d, boolean homeSide) {
        return c.kitOf(d, homeSide);
    }

    /** A wing in its kit: the body, then the kit's pattern (Tiles' own) scaled to the wing's box, inside its shape. */
    private void kitIn(Canvas cv, Path shape, TilesBoard.Kit kit, float l, float rr, float u) {
        cv.save();
        cv.clipPath(shape);
        BoardPaint.kit(cv, fill, kitPath, kit, l, 0, rr, u);
        cv.restore();
    }

    /** A narrow kit strip, full height: the kit's body with its pattern scaled to the strip, as Tiles draws it on a tile. */
    private void kitStrip(Canvas cv, TilesBoard.Kit kit, float l, float t, float rr, float b) {
        BoardPaint.kit(cv, fill, kitPath, kit, l, t, rr, b);
    }

    /** A recessed score cell: near black, rounded, a faint edge and a dark line inside its top. */
    private void cell(Canvas cv, float l, float t, float rr, float b, float u) {
        float rad = u * 0.2f;
        r.set(l, t, rr, b);
        fill.setShader(null);
        fill.setColor(CELL);
        cv.drawRoundRect(r, rad, rad, fill);
        float w = Math.max(1f, u * 0.02f);
        fill.setColor(0x66000000);
        cv.drawRect(l + rad * 0.6f, t + w * 0.5f, rr - rad * 0.6f, t + w * 1.5f, fill);
        line.setColor(0x12FFFFFF);
        line.setStrokeWidth(w);
        r.inset(w / 2f, w / 2f);
        cv.drawRoundRect(r, rad, rad, line);
    }

    /** The room either side's red cards take beside its name (the more of the two; 0 with none), capitals cap high. */
    static float redRoom(CompBug.Data d, float cap) {
        int n = Math.max(d.homeReds, d.awayReds);
        return n <= 0 ? 0f : RedCards.cardW(cap) * 0.5f + RedCards.groupW(n, cap);
    }

    /**
     * A side's crest (V2's, else the capsule's) at cx with its red cards between it and the score: the crest made room
     * for in l..rr (moved out, smaller where it must), the cards from a row's lettering's size (u: V2's row, or the
     * capsule's height, CAP_ROWS rows), their middles on cy.
     */
    private void reddened(Canvas cv, CompBug.Data d, int side, float l, float rr, float cx, float cy, float size, float u, boolean capsule) {
        boolean home = side == 1;
        Bitmap b = home ? d.homeCrest : d.awayCrest;
        TilesBoard.Kit kt = kit(d, home);
        float unit = capsule ? u / CAP_ROWS : u;
        float cap = CompBug.redsOf(d, side) > 0 ? c.capOf(unit * 0.36f, CompBug.outfit()) : 0f;
        float[] room = CompBug.crestRoom(d, side, home ? 1 : -1, l, rr, cap);
        if (room != null) {
            cx = (room[0] + room[1]) / 2f;
            size = Math.min(size, room[1] - room[0]);
        }
        if (capsule) capCrest(cv, b, kt, cx, cy, size, u);
        else if (room != null && (b == null || b.isRecycled())) {
            // no crest: the club's code in the room the cards leave it
            c.lwords(cv, home ? d.home : d.away, cx, cy, u * 0.36f, room[1] - room[0], TilesBoard.codeInk(kt).ink, CompBug.outfit(), 0,
                    CompBug.W800, 0.04f);
        } else crest(cv, b, home ? d.home : d.away, kt, cx, cy, size, u);
        if (room != null) c.redCards(cv, d, side, room[2], cy, cap * room[3], TilesBoard.codeInk(kt).ink);
    }

    /** A crest fitted in a square box (nothing where there is none: the code stands beside it). */
    private void crestIn(Canvas cv, Bitmap b, float l, float t, float size) {
        if (!fit(b, l, t, size)) return;
        img.setColorFilter(null);
        img.setAlpha(255);
        cv.drawBitmap(b, null, r, img);
    }

    /** V2's crest in the middle of its wing with a subtle shadow under it; with none, the club's code in the kit's ink. */
    private void crest(Canvas cv, Bitmap b, String code, TilesBoard.Kit kit, float cx, float cy, float size, float u) {
        if (fit(b, cx - size / 2f, cy - size / 2f, size)) {
            r.offset(u * 0.02f, u * 0.035f);
            img.setColorFilter(crestShade);
            cv.drawBitmap(b, null, r, img);
            r.offset(-u * 0.02f, -u * 0.035f);
            img.setColorFilter(null);
            cv.drawBitmap(b, null, r, img);
            return;
        }
        TextInk.Pick ink = TilesBoard.codeInk(kit);
        c.lwords(cv, code, cx, cy, u * 0.36f, size * 1.4f, ink.ink, CompBug.outfit(), 0, CompBug.W800, 0.04f);
    }

    private boolean fit(Bitmap b, float l, float t, float size) {
        if (b == null || b.isRecycled() || b.getWidth() < 1 || b.getHeight() < 1) return false;
        float k = Math.min(size / b.getWidth(), size / b.getHeight()), w = b.getWidth() * k, hh = b.getHeight() * k;
        r.set(l + (size - w) / 2f, t + (size - hh) / 2f, l + (size + w) / 2f, t + (size + hh) / 2f);
        return true;
    }

    /**
     * The competition's icon alone (CompIcons: never its name), in white at a strength, about (cx, cy); its monogram while
     * there is no picture yet (CompBug.compMark).
     */
    private void mark(Canvas cv, CompBug.Data d, float cx, float cy, float hh, float maxW, float alpha) {
        c.compMark(cv, d, cx, cy, hh, maxW, alpha);
    }

    /**
     * Pure: the competitions whose emblem on Team Capsule and the Sky boards is their whole logo in its own colours, fitted:
     * the EFL Cup (its only cut, the EFL's small dotted ball, stands for the league, not the cup) and the Club World Cup
     * (its emblem only an open outline in white).
     */
    public static boolean wholeLogo(String slug, String name) {
        String s = CompIcons.slugOf(slug, name);
        return "eng.league_cup".equals(s) || "fifa.cwc".equals(s);
    }

    /**
     * Team Capsule's and the Sky boards' emblem, crisp at full strength: the competition's icon in white (mark), or for a
     * competition with no clean icon (wholeLogo) its whole logo in its own colours, fitted in the same box.
     */
    private void emblem(Canvas cv, CompBug.Data d, float cx, float cy, float hh, float maxW, float alpha) {
        Bitmap logo = d.logo != null ? d.logo : d.logoLight;
        if (logo != null && !logo.isRecycled() && logo.getWidth() > 0 && logo.getHeight() > 0 && wholeLogo(d.compSlug, d.comp)) {
            float k = Math.min(hh / logo.getHeight(), maxW / logo.getWidth()), w = logo.getWidth() * k, h = logo.getHeight() * k;
            r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
            img.setColorFilter(null);
            img.setAlpha(Math.round(255 * alpha));
            cv.drawBitmap(logo, null, r, img);
            img.setAlpha(255);
            return;
        }
        mark(cv, d, cx, cy, hh, maxW, alpha);
    }
}
