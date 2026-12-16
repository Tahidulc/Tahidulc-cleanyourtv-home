package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The broadcast look of the scoreboard's notifications popped up on the screen (PopUps.SCREEN with the Pop-up look
 * Broadcast, PopUps.LOOK_BROADCAST, the default), the same on Homefield TV and the phone: a panel in its competition's
 * colours (shades: the Premier League's own royal blue, the Europa League's orange, the Conference League's green, the
 * others as the boards have them), a horizontal fall from its dark to its light shade under soft diagonal zig-zag light
 * streaks and a faint highlight along its top, corners of about 10 px at 1080 lines, its words in Lexend white (the
 * second line a light blue-white); white end tabs holding the crests or a player's photo (on his kit's colour), a thin
 * edge in the club's colour (or a light blue) at the left of some.
 *
 * <p>The kinds (Spec): the score strap (crest tabs at both ends, the clubs, the score big in the middle; a goal of another
 * game, kick-off, the second half, half time and full time), a goal ("Saka Goal  23 mins" with its club's edge), a card
 * or another player's moment (his photo's tab on his kit's colour, "7 Bukayo Saka", "Yellow Card" and the card), a
 * substitution (a row a player, ▼ OFF and ▲ ON, the crest's tab), VAR and the rest in two lines, the stats panel (a
 * header with both crests on white discs, then rows of left value, label, right value) and who is on top (the pitch in
 * thirds, both crests on white discs and a share under each third).
 *
 * <p>Drawn ready before it moves (render: the body with its words, the tabs, the shadow and the streak patterns as
 * bitmaps and shaders), so its motion only moves, scales, clips and fades them (draw), nothing made per frame: a frosted
 * glass box fades in and tightens to a small white tile; the tile stretches into a white bar with pale blue streaks; the
 * coloured body wipes in from the left behind a slanted edge; the tabs slide out from behind its ends. Going, the same in
 * reverse and quicker (OUT_MS).
 */
public final class BroadcastPop {
    private BroadcastPop() {}

    // ---- timing ---------------------------------------------------------------------------------------------------------

    /** Coming in, going (the same steps reversed, quicker), held: a notification, a stats panel. */
    public static final long IN_MS = 1000L, OUT_MS = 550L, HOLD_MS = 6000L, PANEL_HOLD_MS = 9000L;

    // ---- colours --------------------------------------------------------------------------------------------------------

    public static final int WHITE = 0xFFFFFFFF, NAVY = 0xFF132257, SECOND = 0xFFD7E4FF, LIGHT_BLUE = 0xFF338CFF,
            RED = 0xFFDB0007, YELLOW = 0xFFFFD600, SKY_TOP = KitBoards.SKY_TOP, SKY_FOOT = KitBoards.SKY_FOOT;
    /** The white bar's ground and its streaks, the glass's. */
    static final int PALE = 0xFFF0F4FC, PALE_STREAK = 0x7896AAE6, GLASS = 0xFFEBEEF6;

    /**
     * Pure: a competition's colour (its slug, else its name), the one the broadcast panels and the match card are drawn
     * in: its own where it has one (KitBoards.ownColour, as the Sky boards and Team Capsule have it: the Champions
     * League's midnight navy, the Europa League's orange, the Conference League's green, the FA Cup's crimson, the EFL
     * Cup's green), the others' as the boards have them (TilesBoard.compColour), and the royal blue (SKY_TOP) for the
     * Premier League and for one not known.
     */
    public static int compColour(String slug, String name) {
        if ("eng.1".equals(CompIcons.slugOf(slug, name))) return SKY_TOP;
        // the competition's own (the EFL Cup's green, the FA Cup's crimson...): the one source the boards read too
        int own = KitBoards.ownColour(slug, name);
        if (own != 0) return own;
        CompBug.Kind k = TilesBoard.compOf(CompBug.forGame(slug, name), name);
        if (k == null || k == CompBug.Kind.PL || k == CompBug.Kind.PL_US || k == CompBug.Kind.R2016) return SKY_TOP;
        return 0xFF000000 | TilesBoard.compColour(k);
    }

    /** Pure: a competition's two shades {light, dark}: the Premier League's SKY_TOP and SKY_FOOT, any other its own lifted and deepened. */
    public static int[] shades(String slug, String name) {
        return shadesOf(compColour(slug, name));
    }

    /** Pure: the two shades {light, dark} of a competition's colour. */
    public static int[] shadesOf(int comp) {
        if ((comp | 0xFF000000) == SKY_TOP) return new int[]{SKY_TOP, SKY_FOOT};
        int base = comp | 0xFF000000;
        return new int[]{BoardColours.mix(base, 0xFFFFFFFF, 0.1f), BoardColours.mix(base, 0xFF000000, 0.3f)};
    }

    /** Pure: the darker strip ("door") the match card's tile opens behind: the dark shade deepened. */
    public static int door(int[] shades) {
        return BoardColours.mix(shades[1], 0xFF000000, 0.28f);
    }

    /** Pure: the words on a colour: white on a dark one, navy on a light one (whichever reads better by their luminance). */
    public static int inkOn(int colour) {
        int c = colour | 0xFF000000;
        return BoardColours.contrast(WHITE, c) >= BoardColours.contrast(NAVY, c) ? WHITE : NAVY;
    }

    // ---- what one says ----------------------------------------------------------------------------------------------------

    /** The kinds: the score strap, a goal's line, a player's card, a substitution, two lines, the stats panel, who is on top. */
    public static final int STRAP = 0, GOAL = 1, CARD = 2, SUBS = 3, LINES = 4, PANEL = 5, AREAS = 6;

    /** One pop-up as it is drawn: its kind, words, pictures and colours. */
    public static final class Spec {
        public int type = LINES;
        /** The main words, the second line, the words at the right end, the score in the middle (the strap). */
        public String title = "", sub = "", right = "", centre = "";
        /** The strap's: the away side's name and its second line. */
        public String title2 = "", sub2 = "";
        /** The thin edge at its left (0: none). */
        public int accent;
        /** The end tabs' pictures (null: none) and grounds; the left one a photo filling its tab (else fitted). */
        public Bitmap left, right2;
        public int leftGround = WHITE, rightGround = WHITE;
        public boolean leftPhoto;
        /** A card's colour beside the words (0: none), and a second one behind it (a second yellow). */
        public int card, cardBehind;
        /** Rows: the panel's {left, label, right} (a fact: {"", words, ""}); a substitution's {name, "OFF" or "ON"}. */
        public final List<String[]> rows = new ArrayList<>();
        /** A substitution's rows' players' photos, one per row (null: his club's crest in its disc). */
        public final List<Bitmap> rowPics = new ArrayList<>();
        /** A substitution's line under its rows (the quick facts after it; "" for none). */
        public String foot = "";
        /** The panel's crests on white discs. */
        public Bitmap crestA, crestB;
        /** Who is on top: the shares in each third, home's end first ({home, middle, away}). */
        public int[] areas;
        /** The competition (its colours). */
        public String slug = "", comp = "";
        /** How long it is held once in, ms. */
        public long hold = HOLD_MS;

        public boolean panel() {
            return type == PANEL || type == AREAS;
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    /** Pure: a kit's body colour, opaque (fallback when none). */
    static int kitColour(TilesBoard.Kit k, int fallback) {
        return k == null ? fallback : 0xFF000000 | k.body;
    }

    /** Pure: a club's edge beside the panel: its kit's colour, its trim where the body is near white, a light blue where both are. */
    static int edgeColour(TilesBoard.Kit k, int fallback) {
        if (k == null) return fallback | 0xFF000000;
        int body = 0xFF000000 | k.body;
        if (BoardColours.luminance(body) < 0.75) return body;
        int trim = 0xFF000000 | k.second;
        return BoardColours.luminance(trim) < 0.75 ? trim : LIGHT_BLUE;
    }

    /** Pure: "7 Bukayo Saka" (his number where known, his whole name). */
    static String numbered(LowerThird.Person p) {
        if (p == null) return "";
        String n = nz(p.number), name = nz(p.full());
        return n.isEmpty() ? name : name.isEmpty() ? n : n + " " + name;
    }

    /** Pure: "Saka" (his last name, else his whole one). */
    static String surname(LowerThird.Person p) {
        if (p == null) return "";
        String l = nz(p.last);
        return l.isEmpty() ? nz(p.full()) : l;
    }

    /** Pure: a minute as the pop-ups say it: "23 mins", "45+2 mins" ("" for none; one with words of its own as it is). */
    public static String mins(String minute) {
        String m = nz(minute).replace("'", "").replace("’", "").replace(" ", "");
        if (m.isEmpty()) return "";
        if (!m.matches("\\d{1,3}(\\+\\d{1,2})?")) return nz(minute);
        return m + (m.equals("1") ? " min" : " mins");
    }

    /** Pure: a kind's words on a player's card ("Yellow Card"). */
    static String kindWords(String kind) {
        switch (kind) {
            case LowerThird.YELLOW: return "Yellow Card";
            case LowerThird.SECOND_YELLOW: return "Second Yellow";
            case LowerThird.RED: return "Red Card";
            case LowerThird.INJURY: return "Injury";
            case LowerThird.POTM: return "Player of the Match";
            case LowerThird.PEN_AWARDED: return "Penalty Awarded";
            case LowerThird.PEN_MISSED: return "Penalty Missed";
            case LowerThird.PEN_SAVED: return "Penalty Saved";
            case LowerThird.OWN_GOAL: return "Own Goal";
            default: return "";
        }
    }

    /** Pure: "Arsenal v Tottenham" ("" when neither is known). */
    static String fixture(LowerThird.Match m) {
        String a = nz(m.homeName), b = nz(m.awayName);
        if (a.isEmpty() && b.isEmpty()) return "";
        return a + " v " + b;
    }

    /**
     * Pure (but for its pictures): a notification as the broadcast look draws it, from what the lower third reads from an
     * alert (LowerThird.note): each kind to the nearest of the mock-ups' (STRAP, GOAL, CARD, SUBS, LINES, PANEL).
     */
    public static Spec of(LowerThird.Note n) {
        Spec s = new Spec();
        if (n == null) return s;
        LowerThird.Match m = n.match == null ? new LowerThird.Match() : n.match;
        s.slug = nz(n.compSlug);
        s.comp = nz(n.compName);
        LowerThird.Page p = n.page(0);
        String kind = n.kind == null ? LowerThird.OTHER : n.kind;
        int side = n.side == 1 || n.side == 2 ? n.side : 0;
        Bitmap crest = side == 0 ? null : side == 2 ? (n.crestB != null ? n.crestB : m.awayCrest) : (n.crestA != null ? n.crestA : m.homeCrest);
        int kit = side == 0 ? 0 : kitColour(side == 2 ? m.awayKit : m.homeKit, side == 2 ? 0xFF1B3F8F : 0xFFC8102E);
        switch (kind) {
            case LowerThird.GOAL:
            case LowerThird.OWN_GOAL: {
                if (!n.own) return strap(s, n, m, p);
                s.type = GOAL;
                String who = surname(p.who);
                s.title = who.isEmpty() ? "Goal" : who + (LowerThird.OWN_GOAL.equals(kind) ? " Own Goal" : " Goal");
                s.right = mins(n.minute);
                // the side the goal counts for
                int to = n.changed == 1 || n.changed == 2 ? n.changed : side;
                s.accent = to == 0 ? LIGHT_BLUE : edgeColour(to == 2 ? m.awayKit : m.homeKit, to == 2 ? 0xFF1B3F8F : RED);
                if (!nz(p.note).isEmpty()) s.sub = p.note;
                if (p.second != null && !nz(p.secondWord).isEmpty()) s.sub = (s.sub.isEmpty() ? "" : s.sub + "  ·  ") + p.secondWord + " " + surname(p.second);
                // the scorer's photo on his own kit; else the crest of the side it counted for; else that side's edge
                Bitmap toCrest = to == 0 ? null : to == 2 ? (n.crestB != null ? n.crestB : m.awayCrest) : (n.crestA != null ? n.crestA : m.homeCrest);
                if (p.who != null && p.who.photo != null) {
                    s.left = p.who.photo;
                    s.leftPhoto = true;
                    // his own club's kit: an own goal's scorer plays for the side it did not count for
                    int his = LowerThird.OWN_GOAL.equals(kind) ? (to == 1 ? 2 : to == 2 ? 1 : 0) : to != 0 ? to : side;
                    s.leftGround = his == 0 ? LIGHT_BLUE : kitColour(his == 2 ? m.awayKit : m.homeKit, LIGHT_BLUE);
                    s.accent = 0;
                } else if (toCrest != null) {
                    s.left = toCrest;
                    s.accent = 0;
                }
                return s;
            }
            case LowerThird.YELLOW:
            case LowerThird.SECOND_YELLOW:
            case LowerThird.RED:
            case LowerThird.INJURY:
            case LowerThird.POTM:
            case LowerThird.PEN_AWARDED:
            case LowerThird.PEN_MISSED:
            case LowerThird.PEN_SAVED: {
                if (p.who == null) return lines(s, n, m, p, crest);
                s.type = CARD;
                s.title = numbered(p.who);
                String words = kindWords(kind), min = mins(n.minute);
                s.sub = min.isEmpty() ? words : words + "  ·  " + min;
                // another game's: which game it is
                if (n.other && !fixture(m).isEmpty()) s.sub = s.sub + "  ·  " + fixture(m);
                if (LowerThird.YELLOW.equals(kind)) s.card = YELLOW;
                else if (LowerThird.RED.equals(kind)) s.card = RED;
                else if (LowerThird.SECOND_YELLOW.equals(kind)) {
                    s.card = RED;
                    s.cardBehind = YELLOW;
                }
                if (p.who.photo != null) {
                    s.left = p.who.photo;
                    s.leftPhoto = true;
                    s.leftGround = kit != 0 ? kit : LIGHT_BLUE;
                } else if (crest != null) {
                    s.left = crest;
                } else {
                    s.accent = kit != 0 ? kit : LIGHT_BLUE;
                }
                return s;
            }
            case LowerThird.SUB: {
                s.type = SUBS;
                for (LowerThird.Page q : n.pages) {
                    LowerThird.Person off = q.second, on = q.who;
                    if (off != null) {
                        s.rows.add(new String[]{shortName(off), "OFF"});
                        s.rowPics.add(off.photo);
                    }
                    if (on != null) {
                        s.rows.add(new String[]{shortName(on), "ON"});
                        s.rowPics.add(on.photo);
                    }
                    if (s.rows.size() >= 8) break;
                }
                // a disc per row: his photo, else his club's crest (none at all: no discs)
                boolean anyPic = false;
                for (Bitmap b : s.rowPics) anyPic |= b != null;
                if (!anyPic) s.rowPics.clear();
                else s.crestA = crest;
                if (crest != null) s.left = crest;
                else s.accent = kit != 0 ? kit : LIGHT_BLUE;
                s.hold = HOLD_MS + Math.max(0, s.rows.size() - 2) * 1000L;
                return s;
            }
            case LowerThird.KICK_OFF:
            case LowerThird.SECOND_HALF:
            case LowerThird.HALF_TIME:
            case LowerThird.FULL_TIME:
                return strap(s, n, m, p);
            default:
                return lines(s, n, m, p, crest);
        }
    }

    /**
     * Pure: the quick facts after a card or a substitution ("Shots 7 – 3", BoardStatsRun's quick line) carried inside its
     * own pop-up, never a "Match stats" panel of their own: after a card's or a moment's second line, under a
     * substitution's rows; nothing for none, or for a kind that has no room for it.
     */
    public static void note(Spec s, String note) {
        String w = nz(note);
        if (s == null || w.isEmpty()) return;
        switch (s.type) {
            case CARD:
            case GOAL:
            case LINES:
                if (!s.rows.isEmpty()) return; // VAR's explanation is under it already
                s.sub = s.sub.isEmpty() ? w : s.sub + "  ·  " + w;
                break;
            case SUBS:
                s.foot = w;
                break;
            default:
                break;
        }
    }

    /** Pure: "7 Saka" (his number where known, his last name). */
    static String shortName(LowerThird.Person p) {
        String n = nz(p.number), l = surname(p);
        return n.isEmpty() ? l : n + " " + l;
    }

    /** The score strap: both crests' tabs, both clubs, the score between; a goal's scorer, or the moment, under its club. */
    private static Spec strap(Spec s, LowerThird.Note n, LowerThird.Match m, LowerThird.Page p) {
        s.type = STRAP;
        s.title = nz(m.homeName).isEmpty() ? m.code(1) : nz(m.homeName);
        s.title2 = nz(m.awayName).isEmpty() ? m.code(2) : nz(m.awayName);
        int h = n.scoreHome >= 0 ? n.scoreHome : m.home, a = n.scoreAway >= 0 ? n.scoreAway : m.away;
        s.centre = h >= 0 && a >= 0 ? h + "-" + a : "v";
        String kind = n.kind == null ? "" : n.kind;
        switch (kind) {
            case LowerThird.KICK_OFF: s.sub = "Kick-off"; break;
            case LowerThird.SECOND_HALF: s.sub = "Second half"; break;
            case LowerThird.HALF_TIME: s.sub = "Half time"; break;
            case LowerThird.FULL_TIME: s.sub = "Full time"; break;
            default: {
                // another game's goal: its scorer and minute under the club it counted for
                String who = nz(p.big);
                if (p.who != null) who = surname(p.who);
                String min = nz(n.minute).replace(" ", "");
                String line = (who + (min.isEmpty() ? "" : " " + (min.endsWith("'") ? min : min + "'"))).trim();
                if (n.changed == 2 || n.side == 2) s.sub2 = line; else s.sub = line;
                break;
            }
        }
        s.left = n.crestA != null ? n.crestA : m.homeCrest;
        s.right2 = n.crestB != null ? n.crestB : m.awayCrest;
        return s;
    }

    /** Two lines (VAR, the minutes added, another game's or the app's other alerts): its words, a picture's tab or an edge. */
    private static Spec lines(Spec s, LowerThird.Note n, LowerThird.Match m, LowerThird.Page p, Bitmap crest) {
        s.type = LINES;
        String kind = n.kind == null ? "" : n.kind;
        switch (kind) {
            case LowerThird.VAR_CHECK:
            case LowerThird.VAR_DECISION: {
                boolean check = LowerThird.VAR_CHECK.equals(kind);
                String head = p.who != null ? numbered(p.who) : nz(p.big);
                s.title = check ? "VAR Check" : "VAR Decision";
                s.right = mins(n.minute);
                String what = nz(p.decision).isEmpty() ? head : nz(p.decision) + (head.isEmpty() ? "" : "  ·  " + head);
                s.sub = what.isEmpty() ? nz(p.note) : what + (nz(p.note).isEmpty() ? "" : "  ·  " + nz(p.note));
                if (!nz(n.why).isEmpty()) s.rows.add(new String[]{"", nz(n.why), ""});
                s.accent = LIGHT_BLUE;
                if (p.who != null && p.who.photo != null) {
                    s.left = p.who.photo;
                    s.leftPhoto = true;
                    s.leftGround = kitColour(n.side == 2 ? m.awayKit : m.homeKit, LIGHT_BLUE);
                    s.accent = 0;
                }
                s.hold = HOLD_MS + (s.rows.isEmpty() ? 0 : PopUps.reading(n.why));
                return s;
            }
            case LowerThird.ADDED:
                s.title = "Added time";
                s.right = nz(p.big).startsWith("+") ? nz(p.big).replace(" minutes", " mins").replace(" minute", " min") : nz(p.big);
                s.accent = LIGHT_BLUE;
                return s;
            default:
                break;
        }
        if (n.pages.size() > 1) {
            // several pages (the ratings' best, the weather...): a panel with a row each
            s.type = PANEL;
            s.title = nz(p.small).isEmpty() ? cap(n.label) : cap(p.small);
            s.sub = n.other ? fixture(m) : n.own ? fixture(m) : "";
            boolean anyPic = false;
            for (LowerThird.Page q : n.pages) {
                s.rows.add(new String[]{"", (nz(q.big) + (nz(q.note).isEmpty() ? "" : "  ·  " + nz(q.note))).trim(), ""});
                Bitmap ph = q.who == null ? null : q.who.photo;
                s.rowPics.add(ph);
                anyPic |= ph != null;
            }
            // the standouts' players: each one's photo beside his row
            if (!anyPic) s.rowPics.clear();
            if (n.own || n.other) {
                s.crestA = m.homeCrest;
                s.crestB = m.awayCrest;
            }
            s.hold = PANEL_HOLD_MS;
            return s;
        }
        String big = p.who != null && nz(p.big).isEmpty() ? numbered(p.who) : nz(p.big);
        s.title = big.isEmpty() ? cap(n.label) : big;
        s.sub = nz(p.note).isEmpty() ? nz(p.small) : nz(p.note);
        if (s.sub.equals(s.title)) s.sub = "";
        s.right = mins(n.minute);
        if (p.who != null && p.who.photo != null) {
            s.left = p.who.photo;
            s.leftPhoto = true;
            s.leftGround = kitColour(n.side == 2 ? m.awayKit : m.homeKit, LIGHT_BLUE);
        } else if (n.other && n.crestA != null) {
            s.left = n.crestA;
            s.right2 = n.crestB;
        } else if (crest != null) {
            s.left = crest;
        } else {
            s.accent = LIGHT_BLUE;
        }
        return s;
    }

    /** Pure: "HALF TIME" as "Half time" (a label in capitals in sentence case; one of mixed case as it is). */
    static String cap(String s) {
        String t = nz(s);
        if (t.isEmpty() || !t.equals(t.toUpperCase(Locale.ROOT))) return t;
        String l = t.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(l.charAt(0)) + l.substring(1);
    }

    /**
     * Pure: the stats panel's rows from a game's figures ({name, home, away}): the two-sided ones short enough for a row,
     * at most max, in their order; a stat with no figure on either side left out.
     */
    public static List<String[]> statRows(List<String[]> stats, int max) {
        List<String[]> out = new ArrayList<>();
        if (stats == null) return out;
        for (String[] st : stats) {
            if (out.size() >= max) break;
            if (st == null || st.length < 3) continue;
            String name = nz(st[0]), a = nz(st[1]), b = nz(st[2]);
            if (name.isEmpty() || a.isEmpty() || b.isEmpty() || a.length() > 7 || b.length() > 7) continue;
            if (name.length() > 22) continue;
            boolean dup = false;
            for (String[] o : out) dup |= o[1].equalsIgnoreCase(said(name));
            if (!dup) out.add(new String[]{a, said(name), b});
        }
        return out;
    }

    /** Pure: a figure's name as a panel row says it in full ("On target" beside "Shots" reads as "Shots on target"). */
    static String said(String name) {
        return "On target".equalsIgnoreCase(nz(name)) ? "Shots on target" : nz(name);
    }

    /** A stats panel: its title (the score in it at half and full time), the fixture under it, both crests, its rows. */
    public static Spec panel(String title, String sub, List<String[]> rows, Bitmap crestA, Bitmap crestB, String slug, String comp) {
        Spec s = new Spec();
        s.type = PANEL;
        s.title = nz(title);
        s.sub = nz(sub);
        if (rows != null) for (String[] r : rows) if (r != null && r.length >= 3 && s.rows.size() < 7) s.rows.add(r);
        s.crestA = crestA;
        s.crestB = crestB;
        s.slug = nz(slug);
        s.comp = nz(comp);
        s.accent = LIGHT_BLUE;
        s.hold = PANEL_HOLD_MS;
        return s;
    }

    /** Who is on top: the pitch in thirds, each side's crest at its own end, the shares ({home, middle, away}) under them. */
    public static Spec areas(String title, String sub, int[] shares, Bitmap crestA, Bitmap crestB, String slug, String comp) {
        Spec s = panel(title, sub, null, crestA, crestB, slug, comp);
        s.type = AREAS;
        s.areas = shares == null || shares.length != 3 ? new int[]{33, 34, 33} : shares.clone();
        return s;
    }

    /**
     * Pure: who is on top as shares of the pitch's thirds, from FotMob's momentum ({minute, -100 to 100}, home above): the
     * minutes each side was on top (its value past SideStats' line that way) and those even, as percentages adding to 100,
     * {home, even, away}; null with fewer than four values.
     */
    public static int[] onTopShares(List<int[]> momentum) {
        if (momentum == null) return null;
        int h = 0, a = 0, e = 0;
        for (int[] v : momentum) {
            if (v == null || v.length < 2) continue;
            if (v[1] > SideStats.TOP) h++;
            else if (v[1] < -SideStats.TOP) a++;
            else e++;
        }
        int n = h + a + e;
        if (n < 4) return null;
        int ph = Math.round(h * 100f / n), pa = Math.round(a * 100f / n);
        return new int[]{ph, Math.max(0, 100 - ph - pa), pa};
    }

    /**
     * Pure: the stats picked for beside the board (SideStats' {name, home, away, kind, ...}) as broadcast panels: the
     * figures together in one panel (bars and two figures as rows, a one-liner, a form line, a player and the shot map's
     * words as a row of their own), and who is on top as its pitch in thirds. Each {kind "panel" or "areas", the stats}.
     */
    public static List<Object[]> fromStats(List<String[]> pick) {
        List<Object[]> out = new ArrayList<>();
        if (pick == null) return out;
        List<String[]> rows = new ArrayList<>();
        for (String[] st : pick) {
            if (st == null || st.length < 2) continue;
            String kind = SideStats.kind(st), name = nz(st[0]);
            switch (kind) {
                case "wave": {
                    int[] sh = onTopShares(SideStats.waveValues(st[1]));
                    if (sh != null) out.add(new Object[]{"areas", name, st.length > 2 ? nz(st[2]) : "", sh});
                    break;
                }
                case "one":
                    rows.add(new String[]{"", nz(st[1]).isEmpty() ? name : (name.isEmpty() ? "" : name + ": ") + nz(st[1]), ""});
                    break;
                case "player":
                    rows.add(new String[]{"", name + ": " + nz(st[1]) + (st.length > 2 ? " " + nz(st[2]) : ""), ""});
                    break;
                case "map":
                    rows.add(new String[]{"", name + (st.length > 2 && !nz(st[2]).isEmpty() ? ": " + nz(st[2]) : ""), ""});
                    break;
                default:
                    rows.add(new String[]{nz(st[1]), said(name), st.length > 2 ? nz(st[2]) : ""});
                    break;
            }
        }
        if (!rows.isEmpty()) out.add(0, new Object[]{"panel", rows});
        return out;
    }

    // ---- design pixels at 1080 lines --------------------------------------------------------------------------------------

    /** The lower thirds' share of the mock-ups' sizes, and the panels'; the room round it for its shadow. */
    static final float STRIP = 0.84f, PANEL_K = 0.92f, PAD_X = 26f, PAD_TOP = 14f, PAD_FOOT = 32f, TAB_GAP = 8f, RAD = 10f;

    /** Pure: how much bigger than its design it is drawn for the family's Pop-up size (PopUps.SIZES). */
    public static float sizeFactor(String kept) {
        switch (PopUps.size(kept)) {
            case PopUps.SIZE_BOARD: return 0.82f;
            case PopUps.SIZE_TWICE: return 1.3f;
            default: return 1f;
        }
    }

    // ---- drawn ready ------------------------------------------------------------------------------------------------------

    /** One pop-up drawn ready: its bitmaps and shaders, where each part goes in its own box (width x height), its paints. */
    public static final class Frames {
        public int width, height;
        public Spec spec;
        /** How long it is held once in, ms. */
        public long hold;
        /** The body's box, the tabs' widths (0: none), the gap beside the left tab, the right tab's x. */
        float bx, by, bw, bh, ltw, rtw, gap, rx, k;
        Bitmap body, left, right, shadow;
        BitmapShader bodyShader, whiteShader;
        final Matrix m = new Matrix();
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG),
                streak = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final RectF r = new RectF();
        final Rect src = new Rect();
        final RectF dst = new RectF(), d2 = new RectF();

        /** Its bitmaps let go (once it has gone). */
        public void recycle() {
            for (Bitmap b : new Bitmap[]{body, left, right, shadow}) if (b != null && !b.isRecycled()) b.recycle();
            body = left = right = shadow = null;
            bodyShader = whiteShader = null;
        }

        /** Whether it can still be drawn. */
        public boolean usable() {
            return body != null && !body.isRecycled();
        }
    }

    /** Pure: the scale for a picture frameW x frameH (1 at 1080 lines), times the Pop-up size's factor. */
    public static float scale(int frameW, int frameH, float factor) {
        float k = Math.min(frameH / 1080f, frameW / 1920f * 1.15f);
        return Math.max(0.3f, k) * (factor <= 0 ? 1f : factor);
    }

    /** The lettering, made once. */
    private static final class Type {
        final Typeface semi, regular, bold;

        Type(Context c) {
            semi = Lexend.at(c, Lexend.SEMIBOLD);
            regular = Lexend.at(c, Lexend.REGULAR);
            bold = Lexend.at(c, Lexend.BOLD);
        }
    }

    /** s drawn ready for a picture frameW x frameH at the Pop-up size's factor (sizeFactor): everything it draws is made now. */
    public static Frames render(Context c, Spec s, int frameW, int frameH, float factor) {
        Type t = new Type(c);
        float k = scale(frameW, frameH, factor) * (s.panel() ? PANEL_K : STRIP);
        Frames f = new Frames();
        f.spec = s;
        f.k = k;
        f.hold = s.hold;
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        float maxW = frameW * 0.9f;
        float w, h;
        // sizes as the mock-ups', grown for their words (never past most of the picture)
        switch (s.type) {
            case STRAP: {
                h = 96 * k;
                float side = Math.max(width(tp, t.semi, 34 * k, s.title), width(tp, t.semi, 34 * k, s.title2));
                w = Math.max(760 * k, 2 * side + width(tp, t.bold, 52 * k, s.centre) + 2 * 40 * k + 2 * 56 * k);
                break;
            }
            case GOAL:
                h = 72 * k;
                w = Math.max(560 * k, 34 * k + width(tp, t.semi, 36 * k, s.title) + 48 * k + width(tp, t.regular, 30 * k, s.right) + 34 * k);
                if (!s.sub.isEmpty()) {
                    h = 92 * k;
                    w = Math.max(w, 68 * k + width(tp, t.regular, 24 * k, s.sub));
                }
                break;
            case CARD: {
                h = 92 * k;
                float words = Math.max(width(tp, t.semi, 30 * k, s.title), width(tp, t.regular, 26 * k, s.sub));
                w = Math.max(520 * k, 30 * k + words + 40 * k + (s.card != 0 ? 62 * k : 0));
                break;
            }
            case SUBS: {
                int rows = Math.max(1, s.rows.size());
                h = Math.max(124f, 38 + rows * 52f - 52 + 48) * k;
                float most = 0;
                for (String[] r : s.rows) most = Math.max(most, width(tp, t.semi, 36 * k, r[0]));
                float discs = s.rowPics.isEmpty() ? 0 : 56 * k;
                w = Math.max(470 * k, 34 * k + discs + most + 40 * k + 150 * k);
                if (!s.foot.isEmpty()) {
                    h += 40 * k;
                    w = Math.max(w, Math.min(maxW * 0.7f, 68 * k + width(tp, t.regular, 24 * k, s.foot)));
                }
                break;
            }
            case PANEL: {
                int rows = s.rows.size();
                w = 600 * k;
                float wide = 0;
                for (String[] r : s.rows) {
                    if (nz(r[0]).isEmpty() && nz(r[2]).isEmpty()) wide = Math.max(wide, width(tp, t.regular, 26 * k, r[1]) + 80 * k + (s.rowPics.isEmpty() ? 0 : 2 * 52 * k));
                    else wide = Math.max(wide, width(tp, t.regular, 28 * k, r[1]) + 2 * (46 * k + width(tp, t.semi, 32 * k, r[0] + "00")));
                }
                w = Math.max(w, Math.min(maxW, Math.max(wide, width(tp, t.semi, 38 * k, s.title) + 2 * 130 * k)));
                h = (rows == 0 ? 116 : 132 + (rows - 1) * 48 + 52) * k;
                break;
            }
            case AREAS:
                w = 520 * k;
                h = 340 * k;
                w = Math.max(w, Math.min(maxW, width(tp, t.semi, 38 * k, s.title) + 64 * k));
                w = Math.max(w, Math.min(maxW, width(tp, t.regular, 24 * k, s.sub) + 64 * k));
                break;
            default: {
                h = (s.sub.isEmpty() ? 72 : 92) * k;
                float words = Math.max(width(tp, t.semi, s.sub.isEmpty() ? 34 * k : 30 * k, s.title), width(tp, t.regular, 24 * k, s.sub));
                w = Math.max(520 * k, 34 * k + words + 40 * k + (s.right.isEmpty() ? 0 : width(tp, t.regular, 26 * k, s.right) + 34 * k));
                break;
            }
        }
        // VAR's reason: its whole explanation wrapped under the two lines
        List<String> why = null;
        if (s.type == LINES && !s.rows.isEmpty()) {
            w = Math.max(w, Math.min(maxW, 640 * k));
            why = wrap(tp, t.regular, 22 * k, s.rows.get(0)[1], w - 68 * k);
            h += (why.size() * 30 + 14) * k;
        }
        // the end tabs: as high as the body, a crest's square, a photo's wider; an edge's thin
        float ltw = 0, rtw = 0;
        if (s.left != null) ltw = s.leftPhoto ? h * 1.2f : Math.min(h, 110 * k);
        else if (s.accent != 0) ltw = (s.panel() ? 14 : 16) * k;
        if (s.right2 != null) rtw = Math.min(h, 110 * k);
        w = Math.min(w, maxW - ltw - rtw - 2 * TAB_GAP * k);
        f.ltw = ltw;
        f.rtw = rtw;
        f.gap = s.left != null ? TAB_GAP * k : 0f;
        float padX = PAD_X * k, padTop = PAD_TOP * k, padFoot = PAD_FOOT * k;
        f.bx = padX + ltw + f.gap;
        f.by = padTop;
        f.bw = Math.round(w);
        f.bh = Math.round(h);
        f.rx = f.bx + f.bw + (rtw > 0 ? TAB_GAP * k : 0);
        f.width = Math.round(f.rx + rtw + padX);
        f.height = Math.round(padTop + f.bh + padFoot);
        f.body = body(c, t, tp, s, (int) f.bw, (int) f.bh, k, why);
        f.bodyShader = new BitmapShader(f.body, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        f.whiteShader = new BitmapShader(streaks(Math.max(40f * k, f.bh / 2f), f.bh, PALE_STREAK), Shader.TileMode.REPEAT, Shader.TileMode.CLAMP);
        float rad = RAD * k;
        if (ltw > 0) f.left = s.left != null ? tab(s.left, (int) ltw, (int) f.bh, rad, s.leftPhoto ? s.leftGround : s.leftGround, s.leftPhoto)
                : tab(null, (int) ltw, (int) f.bh, 6 * k, s.accent, false);
        if (rtw > 0) f.right = tab(s.right2, (int) rtw, (int) f.bh, rad, s.rightGround, false);
        f.shadow = shadow(k);
        f.streak.setShader(f.whiteShader);
        return f;
    }

    private static float width(Paint p, Typeface t, float size, String s) {
        if (s == null || s.isEmpty()) return 0f;
        p.setTypeface(t);
        p.setTextSize(size);
        return p.measureText(s);
    }

    /** Pure but for measuring: words wrapped to lines at most w wide. */
    private static List<String> wrap(Paint p, Typeface t, float size, String words, float w) {
        List<String> out = new ArrayList<>();
        p.setTypeface(t);
        p.setTextSize(size);
        StringBuilder line = new StringBuilder();
        for (String word : nz(words).split("\\s+")) {
            if (word.isEmpty()) continue;
            String next = line.length() == 0 ? word : line + " " + word;
            if (p.measureText(next) > w && line.length() > 0) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** A tile of the soft diagonal zig-zag streaks h high, two periods of step wide (repeating across), each band blurred a little. */
    static Bitmap streaks(float step, float h, int colour) {
        int tw = Math.max(2, Math.round(step * 2)), th = Math.max(2, Math.round(h));
        Bitmap b = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setMaskFilter(new BlurMaskFilter(Math.max(1f, h / 48f), BlurMaskFilter.Blur.NORMAL));
        Path path = new Path();
        float jag = step * 0.35f;
        int a = colour >>> 24;
        // every band that reaches into the tile (each leans left by its height); two steps wide, so it repeats seamlessly
        for (int kk = -1; kk <= (int) ((tw + h) / step) + 2; kk++) {
            {
                float x = kk * step;
                path.reset();
                path.moveTo(x, 0);
                path.lineTo(x + step * 0.45f, 0);
                path.lineTo(x + step * 0.45f - h * 0.55f, h * 0.55f);
                path.lineTo(x + step * 0.45f - h * 0.55f + jag, h * 0.55f);
                path.lineTo(x + step * 0.45f - h + jag, h);
                path.lineTo(x - h + jag, h);
                path.lineTo(x - h * 0.55f + jag, h * 0.55f);
                path.lineTo(x - h * 0.55f, h * 0.55f);
                path.close();
                int alpha = Math.floorMod(kk, 2) == 1 ? a : Math.round(a * 0.6f);
                p.setColor((alpha << 24) | (colour & 0xFFFFFF));
                cv.drawPath(path, p);
            }
        }
        return b;
    }

    /** A tab w x h, rounded by rad, in ground: its picture fitted (74 %), or a photo filling it from the top. */
    static Bitmap tab(Bitmap img, int w, int h, float rad, int ground, boolean photo) {
        w = Math.max(1, w);
        h = Math.max(1, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColor(ground | 0xFF000000);
        RectF r = new RectF(0, 0, w, h);
        cv.drawRoundRect(r, rad, rad, p);
        if (img != null && !img.isRecycled() && img.getWidth() > 0 && img.getHeight() > 0) {
            int save = cv.saveLayer(0, 0, w, h, null);
            // the layer's ground is the tab itself (its colour), so the picture lands only inside its rounded corners
            Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
            mask.setColor(ground | 0xFF000000);
            cv.drawRoundRect(r, rad, rad, mask);
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
            RectF d;
            if (photo) {
                float s = Math.max(w / (float) img.getWidth(), h * 1.25f / img.getHeight());
                float iw = img.getWidth() * s, ih = img.getHeight() * s;
                d = new RectF((w - iw) / 2f, h * 0.04f, (w + iw) / 2f, h * 0.04f + ih);
            } else {
                float s = Math.min(w * 0.74f / img.getWidth(), h * 0.74f / img.getHeight());
                float iw = img.getWidth() * s, ih = img.getHeight() * s;
                d = new RectF((w - iw) / 2f, (h - ih) / 2f, (w + iw) / 2f, (h + ih) / 2f);
            }
            cv.drawBitmap(img, null, d, p);
            cv.restoreToCount(save);
        }
        return b;
    }

    /** The soft shadow of a rounded box, drawn once small and laid under each part in nine slices (shadow9: never smeared). */
    static Bitmap shadow(float k) {
        return softBox(Math.max(4, Math.round(14 * k)), 0x6E000000, 12 * k);
    }

    /** A blurred rounded box: blur px of fall-off round a small core, rad its corners. */
    static Bitmap softBox(int blur, int colour, float rad) {
        int core = Math.max(4, Math.round(rad * 2)), size = 4 * blur + core;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        p.setMaskFilter(new BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL));
        float r = Math.min(rad, core / 2f);
        cv.drawRoundRect(new RectF(2 * blur, 2 * blur, size - 2 * blur, size - 2 * blur), r, r, p);
        return b;
    }

    /**
     * A soft box (softBox) laid over dst in nine slices: its corners as they are (smaller only for a box smaller than
     * them), its edges stretched along, its middle filled; the rects given are reused.
     */
    static void nine(Canvas cv, Bitmap b, RectF dst, Paint p, Rect src, RectF d) {
        int s = b.getWidth(), c = s / 2 - 1;
        float cx = Math.min(c, dst.width() / 2f), cy = Math.min(c, dst.height() / 2f);
        int[] sx = {0, c, s - c, s};
        int[] sy = {0, c, s - c, s};
        float[] dx = {dst.left, dst.left + cx, dst.right - cx, dst.right};
        float[] dy = {dst.top, dst.top + cy, dst.bottom - cy, dst.bottom};
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (dx[i + 1] <= dx[i] || dy[j + 1] <= dy[j]) continue;
                src.set(sx[i], sy[j], sx[i + 1], sy[j + 1]);
                d.set(dx[i], dy[j], dx[i + 1], dy[j + 1]);
                cv.drawBitmap(b, src, d, p);
            }
        }
    }

    /** The coloured body w x h with its words: the competition's fall from dark to light, the streaks, the highlight, rounded. */
    private static Bitmap body(Context c, Type t, Paint tp, Spec s, int w, int h, float k, List<String> why) {
        w = Math.max(2, w);
        h = Math.max(2, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        int[] sh = shades(s.slug, s.comp);
        int dark = sh[1], light = sh[0];
        float rad = (s.panel() ? 14 : RAD) * k;
        RectF all = new RectF(0, 0, w, h);
        int save = cv.saveLayer(0, 0, w, h, null);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        cv.drawRoundRect(all, rad, rad, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        p.setShader(new LinearGradient(0, 0, w, 0, BoardColours.mix(dark, light, 0.35f), light, Shader.TileMode.CLAMP));
        cv.drawRect(all, p);
        p.setShader(new BitmapShader(streaks(Math.max(40f * k, h / 2f), h, 0x12FFFFFF), Shader.TileMode.REPEAT, Shader.TileMode.CLAMP));
        cv.drawRect(all, p);
        p.setShader(new LinearGradient(0, 0, 0, h * 0.75f, 0x16FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawRect(all, p);
        p.setShader(null);
        cv.restoreToCount(save);
        Paint txt = tp;
        txt.setShadowLayer(4 * k, 2 * k, 3 * k, 0x6E00001E);
        switch (s.type) {
            case STRAP: {
                float mid = h / 2f;
                say(cv, txt, t.semi, 34 * k, s.title, 40 * k, s.sub.isEmpty() ? mid + 12 * k : 38 * k + 12 * k, WHITE, Paint.Align.LEFT, w * 0.4f);
                if (!s.sub.isEmpty()) say(cv, txt, t.regular, 21 * k, s.sub, 40 * k, 72 * k + 7 * k, SECOND, Paint.Align.LEFT, w * 0.36f);
                say(cv, txt, t.semi, 34 * k, s.title2, w - 40 * k, s.sub2.isEmpty() ? mid + 12 * k : 38 * k + 12 * k, WHITE, Paint.Align.RIGHT, w * 0.4f);
                if (!s.sub2.isEmpty()) say(cv, txt, t.regular, 21 * k, s.sub2, w - 40 * k, 72 * k + 7 * k, SECOND, Paint.Align.RIGHT, w * 0.36f);
                say(cv, txt, t.bold, 52 * k, s.centre, w / 2f, mid + 2 * k + 19 * k, WHITE, Paint.Align.CENTER, w * 0.2f);
                break;
            }
            case GOAL: {
                boolean two = !s.sub.isEmpty();
                float y = two ? 36 * k : h / 2f + 1 * k;
                say(cv, txt, t.semi, 36 * k, s.title, 34 * k, y + 13 * k, WHITE, Paint.Align.LEFT, w * 0.62f);
                say(cv, txt, t.regular, 30 * k, s.right, w - 34 * k, y + 12 * k, WHITE, Paint.Align.RIGHT, w * 0.3f);
                if (two) say(cv, txt, t.regular, 24 * k, s.sub, 34 * k, 70 * k + 8 * k, SECOND, Paint.Align.LEFT, w - 68 * k);
                break;
            }
            case CARD: {
                float room = w - 60 * k - (s.card != 0 ? 62 * k : 0);
                say(cv, txt, t.semi, 30 * k, s.title, 30 * k, 32 * k + 11 * k, WHITE, Paint.Align.LEFT, room);
                say(cv, txt, t.regular, 26 * k, s.sub, 30 * k, 66 * k + 9 * k, SECOND, Paint.Align.LEFT, room);
                if (s.card != 0) {
                    txt.clearShadowLayer();
                    Paint cp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    float cw = 26 * k, x = w - 36 * k - cw, top = 22 * k, foot = h - 22 * k;
                    if (s.cardBehind != 0) {
                        cp.setColor(s.cardBehind);
                        cv.drawRoundRect(new RectF(x - 10 * k, top - 4 * k, x - 10 * k + cw, foot - 4 * k), 4 * k, 4 * k, cp);
                    }
                    cp.setColor(s.card);
                    cv.drawRoundRect(new RectF(x, top, x + cw, foot), 4 * k, 4 * k, cp);
                    txt.setShadowLayer(4 * k, 2 * k, 3 * k, 0x6E00001E);
                }
                break;
            }
            case SUBS: {
                Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG);
                ap.setColor(WHITE);
                Path tri = new Path();
                float nameX = s.rowPics.isEmpty() ? 34 * k : 34 * k + 66 * k;
                for (int i = 0; i < s.rows.size(); i++) {
                    String[] r = s.rows.get(i);
                    float y = (38 + i * 52) * k;
                    if (!s.rowPics.isEmpty()) {
                        Bitmap pic = i < s.rowPics.size() ? s.rowPics.get(i) : null;
                        txt.clearShadowLayer();
                        // as tall as the row (52): his face as big as his name beside it
                        if (pic != null) photoDisc(cv, pic, 34 * k + 26 * k, y, 26 * k);
                        else disc(cv, s.crestA, 34 * k + 26 * k, y, 26 * k);
                        txt.setShadowLayer(4 * k, 2 * k, 3 * k, 0x6E00001E);
                    }
                    say(cv, txt, t.semi, 36 * k, r[0], nameX, y + 13 * k, WHITE, Paint.Align.LEFT, w - nameX - 170 * k);
                    boolean on = "ON".equals(r[1]);
                    float ax = w - 150 * k;
                    tri.reset();
                    if (on) {
                        tri.moveTo(ax, y + 8 * k);
                        tri.lineTo(ax + 20 * k, y + 8 * k);
                        tri.lineTo(ax + 10 * k, y - 6 * k);
                    } else {
                        tri.moveTo(ax, y - 8 * k);
                        tri.lineTo(ax + 20 * k, y - 8 * k);
                        tri.lineTo(ax + 10 * k, y + 6 * k);
                    }
                    tri.close();
                    cv.drawPath(tri, ap);
                    say(cv, txt, t.semi, 36 * k, r[1], w - 116 * k, y + 13 * k, WHITE, Paint.Align.LEFT, 100 * k);
                }
                if (!s.foot.isEmpty()) say(cv, txt, t.regular, 24 * k, s.foot, 34 * k, h - 24 * k, SECOND, Paint.Align.LEFT, w - 68 * k);
                break;
            }
            case PANEL: {
                boolean discs = s.crestA != null || s.crestB != null;
                if (discs) {
                    disc(cv, s.crestA, 70 * k, 66 * k, 40 * k);
                    disc(cv, s.crestB, w - 70 * k, 66 * k, 40 * k);
                }
                float titleRoom = discs ? w - 2 * 125 * k : w - 60 * k;
                say(cv, txt, t.semi, 38 * k, s.title, w / 2f, 48 * k + 13 * k, WHITE, Paint.Align.CENTER, titleRoom);
                say(cv, txt, t.regular, 24 * k, s.sub, w / 2f, 86 * k + 8 * k, SECOND, Paint.Align.CENTER, titleRoom);
                Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
                line.setColor(0x32FFFFFF);
                line.setStrokeWidth(Math.max(1f, 2 * k));
                for (int i = 0; i < s.rows.size(); i++) {
                    String[] r = s.rows.get(i);
                    float y = (132 + i * 48) * k;
                    cv.drawLine(30 * k, y - 22 * k, w - 30 * k, y - 22 * k, line);
                    if (nz(r[0]).isEmpty() && nz(r[2]).isEmpty()) {
                        Bitmap pic = i < s.rowPics.size() ? s.rowPics.get(i) : null;
                        if (pic != null) {
                            txt.clearShadowLayer();
                            photoDisc(cv, pic, 30 * k + 20 * k, y, 19 * k);
                            txt.setShadowLayer(4 * k, 2 * k, 3 * k, 0x6E00001E);
                        }
                        say(cv, txt, t.regular, 26 * k, r[1], w / 2f, y + 2 * k + 9 * k, WHITE, Paint.Align.CENTER,
                                w - 60 * k - (s.rowPics.isEmpty() ? 0 : 2 * 52 * k));
                    } else {
                        float side = width(txt, t.semi, 32 * k, r[0] + "0");
                        side = Math.max(side, width(txt, t.semi, 32 * k, r[2] + "0"));
                        say(cv, txt, t.semi, 32 * k, r[0], 46 * k, y + 2 * k + 11 * k, WHITE, Paint.Align.LEFT, w * 0.3f);
                        say(cv, txt, t.regular, 28 * k, r[1], w / 2f, y + 2 * k + 10 * k, WHITE, Paint.Align.CENTER, w - 2 * (46 * k + side));
                        say(cv, txt, t.semi, 32 * k, r[2], w - 46 * k, y + 2 * k + 11 * k, WHITE, Paint.Align.RIGHT, w * 0.3f);
                    }
                }
                break;
            }
            case AREAS: {
                say(cv, txt, t.semi, 38 * k, s.title, 32 * k, 44 * k + 13 * k, WHITE, Paint.Align.LEFT, w - 64 * k);
                say(cv, txt, t.regular, 24 * k, s.sub, 32 * k, 82 * k + 8 * k, SECOND, Paint.Align.LEFT, w - 64 * k);
                float px0 = 36 * k, py0 = 112 * k, px1 = w - 36 * k, py1 = 262 * k;
                float t1 = px0 + (px1 - px0) / 3f, t2 = px0 + 2 * (px1 - px0) / 3f;
                Paint mid = new Paint(Paint.ANTI_ALIAS_FLAG);
                mid.setColor(0x4678AAFF);
                cv.drawRect(t1, py0, t2, py1, mid);
                Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
                line.setStyle(Paint.Style.STROKE);
                line.setStrokeWidth(Math.max(1f, 2 * k));
                line.setColor(0x8CFFFFFF);
                cv.drawRect(px0, py0, px1, py1, line);
                line.setColor(0xA0FFFFFF);
                for (float x : new float[]{t1, t2}) for (float y = py0; y < py1; y += 14 * k) cv.drawLine(x, y, x, Math.min(py1, y + 7 * k), line);
                line.setColor(0x78FFFFFF);
                cv.drawCircle((px0 + px1) / 2f, (py0 + py1) / 2f, 26 * k, line);
                disc(cv, s.crestA, (px0 + t1) / 2f, (py0 + py1) / 2f, 40 * k);
                disc(cv, s.crestB, (t2 + px1) / 2f, (py0 + py1) / 2f, 40 * k);
                int[] a = s.areas == null ? new int[]{33, 34, 33} : s.areas;
                float[] xs = {(px0 + t1) / 2f, (t1 + t2) / 2f, (t2 + px1) / 2f};
                for (int i = 0; i < 3; i++) say(cv, txt, t.semi, 40 * k, a[i] + "%", xs[i], 302 * k + 14 * k, WHITE, Paint.Align.CENTER, (px1 - px0) / 3f);
                break;
            }
            default: {
                boolean two = !s.sub.isEmpty();
                float rightW = s.right.isEmpty() ? 0 : width(txt, t.regular, 26 * k, s.right) + 24 * k;
                float room = w - 68 * k - rightW;
                float top = two ? 32 * k : (why == null ? h : 72 * k) / 2f;
                say(cv, txt, t.semi, two ? 30 * k : 34 * k, s.title, 34 * k, top + (two ? 11 : 12) * k, WHITE, Paint.Align.LEFT, room);
                if (!s.right.isEmpty()) say(cv, txt, t.regular, 26 * k, s.right, w - 34 * k, top + 10 * k, WHITE, Paint.Align.RIGHT, rightW);
                if (two) say(cv, txt, t.regular, 24 * k, s.sub, 34 * k, 66 * k + 8 * k, SECOND, Paint.Align.LEFT, w - 68 * k);
                if (why != null) {
                    float y = (two ? 92 : 72) * k + 22 * k;
                    for (String l : why) {
                        say(cv, txt, t.regular, 22 * k, l, 34 * k, y, SECOND, Paint.Align.LEFT, w - 68 * k);
                        y += 30 * k;
                    }
                }
                break;
            }
        }
        txt.clearShadowLayer();
        return b;
    }

    /** A crest on a white disc (its thin pale ring), centred at (cx, cy); none drawn without a crest. */
    /** A player's photo in a white-rimmed circle at (cx, cy), r round: his face filling it from the top. */
    private static void photoDisc(Canvas cv, Bitmap img, float cx, float cy, float r) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColor(0xFFDDE6F7);
        cv.drawCircle(cx, cy, r, p);
        if (img != null && !img.isRecycled() && img.getWidth() > 0 && img.getHeight() > 0) {
            int save = cv.save();
            Path clip = new Path();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            cv.clipPath(clip);
            float s = Math.max(2 * r / img.getWidth(), 2 * r * 1.2f / img.getHeight());
            float iw = img.getWidth() * s, ih = img.getHeight() * s;
            cv.drawBitmap(img, null, new RectF(cx - iw / 2f, cy - r, cx + iw / 2f, cy - r + ih), p);
            cv.restoreToCount(save);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, r * 0.1f));
        p.setColor(WHITE);
        cv.drawCircle(cx, cy, r, p);
    }

    private static void disc(Canvas cv, Bitmap img, float cx, float cy, float r) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColor(WHITE);
        cv.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, r * 0.075f));
        p.setColor(0xFFC8D7FF);
        cv.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.FILL);
        if (img == null || img.isRecycled() || img.getWidth() <= 0 || img.getHeight() <= 0) return;
        float s = Math.min(r * 1.45f / img.getWidth(), r * 1.45f / img.getHeight());
        float iw = img.getWidth() * s, ih = img.getHeight() * s;
        cv.drawBitmap(img, null, new RectF(cx - iw / 2f, cy - ih / 2f, cx + iw / 2f, cy + ih / 2f), p);
    }

    /** Words at (x, baseline y), shrunk to fit max then cut with an ellipsis; nothing for none. */
    private static void say(Canvas cv, Paint p, Typeface t, float size, String s, float x, float y, int colour, Paint.Align align, float max) {
        if (s == null || s.isEmpty() || max <= 0) return;
        p.setTypeface(t);
        p.setTextSize(size);
        p.setTextAlign(align);
        p.setColor(colour);
        float wd = p.measureText(s);
        if (wd > max) {
            float least = size * 0.72f;
            p.setTextSize(Math.max(least, size * max / wd));
            wd = p.measureText(s);
        }
        String out = s;
        if (wd > max) {
            int n = p.breakText(s, true, max - p.measureText("…"), null);
            out = s.substring(0, Math.max(0, n)).trim() + "…";
        }
        cv.drawText(out, x, y, p);
        p.setTextAlign(Paint.Align.LEFT);
    }

    // ---- its motion -------------------------------------------------------------------------------------------------------

    /** Pure: ease out (a cubic), 0 to 1 clamped. */
    public static float ease(float t) {
        float u = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - u * u * u;
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** The steps of its coming in, shares of IN_MS: the glass tightening, turning white, stretching, the body wiping in, the tabs. */
    public static final float GLASS_END = 0.16f, WHITE_END = 0.34f, BAR_END = 0.56f, WIPE_END = 0.80f;

    /** Pure: the phase of the coming-in timeline (0 to 1) at ms since it began coming in; going, the same run back at OUT_MS. */
    public static float phase(long ms, boolean coming) {
        if (coming) return Math.max(0f, Math.min(1f, ms / (float) IN_MS));
        return Math.max(0f, Math.min(1f, 1f - ms / (float) OUT_MS));
    }

    /**
     * f at phase t (0 nothing, 1 all in; going, the same run back), its box at (0, 0): only moving, scaling, clipping and
     * fading what render made.
     */
    public static void draw(Canvas cv, Frames f, float t) {
        if (f == null || !f.usable() || t <= 0f) return;
        Paint fill = f.fill;
        float w = f.bw, h = f.bh, bx = f.bx, by = f.by, k = f.k;
        float ccx = bx + w / 2f, ccy = by + h / 2f, tw0 = Math.max(120f * k, w * 0.22f), th0 = Math.max(40f * k, h * 0.5f);
        if (f.spec != null && f.spec.panel()) th0 = Math.min(th0, Math.max(40f * k, 96f * k));
        if (t < GLASS_END) {
            float a = ease(t / 0.12f), s = lerp(1.7f, 1f, ease(t / GLASS_END));
            glass(cv, f, ccx, ccy, tw0 * s, th0 * s, a, 0f);
            return;
        }
        if (t < WHITE_END) {
            glass(cv, f, ccx, ccy, tw0, th0, 1f, ease((t - GLASS_END) / (WHITE_END - GLASS_END)));
            return;
        }
        if (t < BAR_END) {
            float q = ease((t - WHITE_END) / (BAR_END - WHITE_END));
            float ww = lerp(tw0, w, q), hh = lerp(th0, h, q);
            shadow(cv, f, ccx - ww / 2f, ccy - hh / 2f, ww, hh, q);
            white(cv, f, ccx - ww / 2f, ccy - hh / 2f, ww, hh);
            return;
        }
        shadow(cv, f, bx, by, w, h, 1f);
        white(cv, f, bx, by, w, h);
        float q = ease((t - BAR_END) / (WIPE_END - BAR_END));
        float edge = w * q;
        if (edge > 0f) {
            f.path.reset();
            f.path.moveTo(bx, by);
            f.path.lineTo(bx + edge + h * 0.35f, by);
            f.path.lineTo(bx + edge, by + h);
            f.path.lineTo(bx, by + h);
            f.path.close();
            f.m.setTranslate(bx, by);
            f.bodyShader.setLocalMatrix(f.m);
            fill.setShader(f.bodyShader);
            fill.setColor(0xFF000000);
            fill.setAlpha(255);
            cv.save();
            cv.clipRect(bx, by, bx + w, by + h);
            cv.drawPath(f.path, fill);
            cv.restore();
            fill.setShader(null);
        }
        // the tabs sliding out from behind the body's ends
        float kt = ease((t - WIPE_END) / (1f - WIPE_END));
        if (kt > 0f) {
            if (f.left != null && f.ltw > 0) {
                float vis = f.ltw * kt;
                float x = bx - f.gap - vis;
                shadow(cv, f, x, by, vis, h, kt);
                f.src.set(Math.round(f.ltw - vis), 0, Math.round(f.ltw), f.left.getHeight());
                f.dst.set(x, by, x + Math.round(vis), by + h);
                cv.drawBitmap(f.left, f.src, f.dst, f.pic);
            }
            if (f.right != null && f.rtw > 0) {
                float vis = f.rtw * kt;
                shadow(cv, f, f.rx, by, vis, h, kt);
                f.src.set(0, 0, Math.round(vis), f.right.getHeight());
                f.dst.set(f.rx, by, f.rx + Math.round(vis), by + h);
                cv.drawBitmap(f.right, f.src, f.dst, f.pic);
            }
        }
    }

    /** The frosted glass box (a pale see-through tile) at its whiteness 0 to 1: the white tile with its streaks at 1. */
    private static void glass(Canvas cv, Frames f, float cx, float cy, float w, float h, float alpha, float whiteness) {
        float rad = 8f * f.k;
        f.r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        Paint fill = f.fill;
        fill.setShader(null);
        fill.setColor(GLASS);
        fill.setAlpha(Math.round(lerp(90f, 255f, whiteness) * alpha));
        cv.drawRoundRect(f.r, rad, rad, fill);
        if (whiteness > 0f) {
            f.m.setTranslate(f.r.left, f.r.top);
            f.whiteShader.setLocalMatrix(f.m);
            f.streak.setAlpha(Math.round(235 * whiteness * alpha));
            cv.drawRoundRect(f.r, rad, rad, f.streak);
        }
    }

    /** The white bar with its pale blue streaks over (x, y) w x h. */
    private static void white(Canvas cv, Frames f, float x, float y, float w, float h) {
        float rad = RAD * f.k;
        f.r.set(x, y, x + w, y + h);
        f.fill.setShader(null);
        f.fill.setColor(PALE);
        cv.drawRoundRect(f.r, rad, rad, f.fill);
        f.m.setTranslate(x, y);
        f.whiteShader.setLocalMatrix(f.m);
        f.streak.setAlpha(255);
        cv.drawRoundRect(f.r, rad, rad, f.streak);
    }

    /** The soft shadow under a box (x, y) w x h, a little below and right of it, at strength a. */
    private static void shadow(Canvas cv, Frames f, float x, float y, float w, float h, float a) {
        if (f.shadow == null || a <= 0f || w <= 0f || h <= 0f) return;
        float blur = Math.max(4, Math.round(14 * f.k));
        f.dst.set(x + 4 * f.k - 2 * blur, y + 10 * f.k - 2 * blur, x + w + 4 * f.k + 2 * blur, y + h + 10 * f.k + 2 * blur);
        f.pic.setAlpha(Math.round(255 * Math.min(1f, a)));
        nine(cv, f.shadow, f.dst, f.pic, f.src, f.d2);
        f.pic.setAlpha(255);
    }
}
