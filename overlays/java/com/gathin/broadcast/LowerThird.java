package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The scoreboard's notifications popped up on the screen (PopUps.SCREEN) as broadcast lower thirds, one look for each
 * scoreboard style, in its board's colours, shapes and lettering, drawn for Homefield TV's BoardDrop and the phone's in the
 * same way (both apps' pop-ups use this class, so they match).
 *
 * <p>Every notification has the same parts: the tab (a coloured label, "GOAL", "YELLOW CARD", with the competition's icon,
 * above the bar at its left; the card styles have it as the card's header row), the main bar (the kit panel with the
 * player's head and shoulders rising out of its top edge, the name block, the event's pictogram, the end segment with the
 * club's crest; a slim accent line in the club's main kit colour along its top), and the strip under it (the minute, the
 * score after the event, the assist, the reason, the stats at half time, the scorers at full time). About NW (600) design
 * pixels wide at 1080 lines (31 % of a 1920 picture), scaled with the picture. A player with no photo has his club's crest in its place.
 *
 * <p>Drawn once as it is asked for (render: a base bitmap of the shapes, one of each page's words and photos), so while it
 * moves only clips, alphas and translations are drawn (draw): the tab wipes in from its left, the bar opens from its
 * middle, the words and photos rise and fade up; going, the reverse. On the lighter tiers a fade alone.
 *
 * <p>Words never run out of their room: a long name is set smaller (to NAME_MIN) and then cut with an ellipsis, a note that
 * has no room is left out, the VAR decision's badge keeps its own place and the name stops before it. A VAR decision's
 * explanation is never cut: after its first step its strip opens down into a panel under the bar, the whole reason wrapped
 * in it (a second step for a very long one), and it stays up for as long as it takes to read.
 */
public final class LowerThird {
    // ---- the kinds ------------------------------------------------------------------------------------------------------

    public static final String GOAL = "goal", OWN_GOAL = "own_goal", PEN_AWARDED = "pen_awarded", PEN_MISSED = "pen_missed",
            PEN_SAVED = "pen_saved", YELLOW = "yellow", SECOND_YELLOW = "second_yellow", RED = "red", SUB = "sub",
            VAR_CHECK = "var_check", VAR_DECISION = "var_decision", INJURY = "injury", POTM = "potm", KICK_OFF = "kickoff",
            SECOND_HALF = "second_half", HALF_TIME = "half_time", FULL_TIME = "full_time", ADDED = "added", OTHER = "other";
    /** Every kind it draws. */
    public static final String[] KINDS = {GOAL, OWN_GOAL, PEN_AWARDED, PEN_MISSED, PEN_SAVED, YELLOW, SECOND_YELLOW, RED, SUB,
            VAR_CHECK, VAR_DECISION, INJURY, POTM, KICK_OFF, SECOND_HALF, HALF_TIME, FULL_TIME, ADDED, OTHER};

    /** The kinds' colours (the tab's chip), as the mock-ups have them. */
    public static final int GREEN = 0xFF19C96A, YELLOW_C = 0xFFFFCC1A, RED_C = 0xFFE5142E, CYAN = 0xFF14C6DD, GOLD = 0xFFFFD34D,
            AMBER = 0xFFFFA31A, OG_C = 0xFFFF7A45, PEN_C = 0xFFF2F4F8, MISS = 0xFFFF4D64, OBS = 0xFF12141B, WHITE = 0xFFFFFFFF;

    // ---- timing ---------------------------------------------------------------------------------------------------------

    /** In, held, out (PopUps'), each page of several, the turn between two. */
    public static final long IN_MS = PopUps.IN_MS, HOLD_MS = PopUps.HOLD_MS, OUT_MS = PopUps.OUT_MS, PAGE_MS = 4_500L, TURN_MS = 320L;
    /**
     * A VAR decision's explanation: the strip opening into its panel (and its second step crossing over), and the time it
     * adds to read it: about a second for each four words, three seconds at least and ten at most.
     */
    public static final long EXPAND_MS = 250L, READ_WORD_MS = 250L, READ_MIN_MS = 3_000L, READ_MAX_MS = 10_000L;

    // ---- design pixels at 1080 lines ------------------------------------------------------------------------------------

    public static final float NW = 600f, BAR_H = 96f, RIBBON_H = 84f, STRIP_H = 44f, FT_STRIP = 6f, TAB_H = 32f, HEAD_H = 34f,
            PW = 172f, PW_SUB = 200f, PW_RIBBON = 150f, EW = 150f, EW_RIBBON = 136f, RISE = 48f, PAD_X = 16f, PAD_B = 12f,
            NAME_PX = 40f, NAME_MIN = 18f, NOTE_ROOM = 100f;
    /** The explanation panel's words (size, extra line spacing, padding above and below) and its most lines in a step. */
    public static final float WHY_PX = 18f, WHY_LEAD = 5f, WHY_PAD = 12f;
    public static final int WHY_LINES = 4;

    // ---- what it says ---------------------------------------------------------------------------------------------------

    /** A player: his names, his shirt number and position (empty when not known), his photo (null: his club's crest), his side. */
    public static final class Person {
        public String first = "", last = "", number = "", position = "";
        public Bitmap photo;
        public int side;

        public String full() {
            return (first.isEmpty() ? last : first + " " + last).trim();
        }
    }

    /** A goal at full time: the scorer, its minute (with "OG" or "pen"), the side it counted for, his photo. */
    public static final class Scorer {
        public String name = "", minute = "";
        public int side;
        public Bitmap photo;
    }

    /** The game it is about, as the board has it: clubs, codes, the score now, kits, crests, the competition's icon. */
    public static final class Match {
        public String homeName = "", awayName = "", homeCode = "", awayCode = "";
        /** The score now (-1: not known). */
        public int home = -1, away = -1;
        public TilesBoard.Kit homeKit, awayKit;
        public Bitmap homeCrest, awayCrest, compIcon;
        /** Half time's figures ("Possession 54% – 46%  ·  Shots 7 – 5"), empty for none. */
        public String stats = "";
        public final List<Scorer> scorers = new ArrayList<>();

        TilesBoard.Kit kit(int side) {
            TilesBoard.Kit k = side == 2 ? awayKit : homeKit;
            return TilesBoard.orPlain(k, 0, side != 2);
        }

        String name(int side) {
            return side == 2 ? awayName : homeName;
        }

        String code(int side) {
            String c = side == 2 ? awayCode : homeCode;
            if (c != null && !c.isEmpty()) return c;
            String n = name(side);
            return n == null || n.isEmpty() ? "" : n.substring(0, Math.min(3, n.length())).toUpperCase(Locale.ROOT);
        }

        Bitmap crest(int side) {
            return side == 2 ? awayCrest : homeCrest;
        }
    }

    /** A page: its player (and the second one: the assist, the one going off, the keeper), its words. */
    public static final class Page {
        public Person who, second;
        /** The second player's word in the strip ("Assist", "Saved by", "To take"); a substitution's is the one going off. */
        public String secondWord = "";
        /** The strip's words after the score (the reason, the stats); the VAR decision's badge; a page with no player's big and small words. */
        public String note = "", decision = "", big = "", small = "";
        /** A VAR check under way: its scan. */
        public boolean scan;
    }

    /** One notification: its kind, label and colour, its minute, the side it is about, the score after it, its pages. */
    public static final class Note {
        public String kind = OTHER, label = "", minute = "";
        public int colour = WHITE;
        /** The side the player plays for (his kit, his crest): 1 home, 2 away, 0 neither. */
        public int side;
        /** The side whose figure changed (a goal's), 0 none. */
        public int changed;
        public int scoreHome = -1, scoreAway = -1;
        /** The board's own game (its clubs and score are this match's); another game's has its crests only. */
        public boolean own = true;
        /** Another game's crests (null: none). */
        public Bitmap crestA, crestB;
        /** Another game's, its clubs, score, kits and crests known (match is that game, not the board's). */
        public boolean other;
        /** The game's competition (its look's kind: null for one with none, or not known) and its name. */
        public CompBug.Kind comp;
        public String compSlug = "", compName = "";
        public final List<Page> pages = new ArrayList<>();
        public Match match = new Match();
        /** A VAR decision's explanation, shown whole in its panel after its pages ("": none, as before). */
        public String why = "";

        public boolean team() {
            return KICK_OFF.equals(kind) || SECOND_HALF.equals(kind) || HALF_TIME.equals(kind) || FULL_TIME.equals(kind);
        }

        public Page page(int i) {
            if (pages.isEmpty()) pages.add(new Page());
            return pages.get(Math.max(0, Math.min(pages.size() - 1, i)));
        }
    }

    /** What an app's alert carries (each app's own Drop, put in these words): read into a Note by note(). */
    public static final class Alert {
        public String chip = "", title = "", line = "", line2 = "", what = "", tag = "";
        /** What the app knows apart: the player, the minute, a goal's mark ("OG", "pen"), the assist (each "" when not known). */
        public String player = "", playerId = "", minute = "", mark = "", assist = "";
        public int side, colour;
        public boolean own, varCheck;
        public int addedMins;
        public Bitmap photo, assistPhoto, homeCrest, awayCrest;
        /** A substitution: those coming on and going off (each its whole name), their photos, the minute. */
        public String[] on, off;
        public Bitmap[] onFaces, offFaces;
        public String subsMinute = "";
        /** Pages of their own ({bold words, line}) with their photos (the ratings, the weather); null for one. */
        public String[][] pages;
        public Bitmap[] photos;
        /** Both sides' line-up rows (ESPN's, LineupsBar.P_*), for a player's number and position; null for none. */
        public List<String[]> homeRows, awayRows;
        /** Another game's: its clubs, score, kits and crests (otherGame); null for none known. */
        public Match other;
        /** The game's competition (its feed slug, its name) and its logo, where the app knows them; "" and null for none. */
        public String compSlug = "", compName = "";
        public Bitmap compIcon;
    }

    // ---- reading an alert --------------------------------------------------------------------------------------------------

    private static final Pattern MINUTE = Pattern.compile("^(.*?)[\\s,]+(\\d{1,3}'?(?:\\s*\\+\\s*\\d{1,2}'?)?)(.*)$");

    /** Pure: "J. Smith 23' (pen)" as {"J. Smith", "23'", "(pen)"}; one with no minute as {it, "", ""}. */
    public static String[] splitMinute(String s) {
        String t = s == null ? "" : s.trim();
        Matcher m = MINUTE.matcher(t);
        if (!m.matches() || m.group(1).trim().isEmpty()) return new String[]{t, "", ""};
        return new String[]{m.group(1).trim(), minute(m.group(2)), m.group(3).trim()};
    }

    /** Pure: a minute as the strip says it, with its mark ("23" and "23'" as "23'", "45+2" as "45+2'"). */
    public static String minute(String m) {
        String t = m == null ? "" : m.replace(" ", "").trim();
        if (t.isEmpty()) return "";
        t = t.replace("'", "");
        return t.isEmpty() ? "" : Character.isDigit(t.charAt(0)) ? t + "'" : t;
    }

    /** Pure: a whole name as {first, last}: "Kevin De Bruyne" {"Kevin", "De Bruyne"}, "J. Smith" {"J.", "Smith"}, "Pedri" {"", "Pedri"}. */
    public static String[] names(String full) {
        String t = full == null ? "" : full.trim().replaceAll("\\s+", " ");
        int sp = t.indexOf(' ');
        if (sp <= 0) return new String[]{"", t};
        return new String[]{t.substring(0, sp), t.substring(sp + 1)};
    }

    /** Pure: a position as the info line says it ("CD-R" Centre-back, "F" Striker); "" for none. */
    public static String positionWords(String pos) {
        String p = LineupsBar.label(pos);
        switch (p) {
            case "GK": return "Goalkeeper";
            case "CB": return "Centre-back";
            case "RB": return "Right-back";
            case "LB": return "Left-back";
            case "RWB": return "Right wing-back";
            case "LWB": return "Left wing-back";
            case "DM": return "Defensive mid";
            case "CM": case "MID": return "Midfield";
            case "RM": return "Right mid";
            case "LM": return "Left mid";
            case "AM": return "Attacking mid";
            case "RW": return "Right wing";
            case "LW": return "Left wing";
            case "ST": return "Striker";
            case "DEF": return "Defender";
            case "SS": return "Forward";
            default: return p.isEmpty() ? "" : p;
        }
    }

    /** Pure: a player by his name (and ESPN id), on a side, his number and position from the line-ups' rows where he is in them. */
    public static Person person(String name, String id, int side, List<String[]> rows) {
        Person p = new Person();
        String[] n = names(name);
        p.first = n[0];
        p.last = n[1];
        p.side = side;
        String[] row = find(rows, name, id);
        if (row != null) {
            p.number = at(row, LineupsBar.P_NUMBER);
            p.position = positionWords(at(row, LineupsBar.P_POSITION));
            // the line-ups' whole name where the alert had only an initial
            String whole = at(row, LineupsBar.P_NAME);
            if (p.first.length() <= 2 && !whole.isEmpty() && names(whole)[1].equalsIgnoreCase(p.last)) p.first = names(whole)[0];
        }
        return p;
    }

    /** Pure: a player's row in the line-ups: by his id, else his whole name, else his surname alone where only one has it. */
    static String[] find(List<String[]> rows, String name, String id) {
        if (rows == null) return null;
        if (id != null && !id.isEmpty()) for (String[] r : rows) if (id.equals(at(r, LineupsBar.P_ID))) return r;
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return null;
        for (String[] r : rows) if (n.equalsIgnoreCase(at(r, LineupsBar.P_NAME))) return r;
        String last = names(n)[1];
        String[] one = null;
        for (String[] r : rows) {
            String rl = names(at(r, LineupsBar.P_NAME))[1];
            if (!last.isEmpty() && (last.equalsIgnoreCase(rl) || last.equalsIgnoreCase(at(r, LineupsBar.P_SHORT)))) {
                if (one != null) return null;
                one = r;
            }
        }
        return one;
    }

    private static String at(String[] r, int i) {
        return r != null && r.length > i && r[i] != null ? r[i].trim() : "";
    }

    private static String up(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    private static boolean has(String s, String... any) {
        String l = s == null ? "" : s.toLowerCase(Locale.ROOT);
        for (String a : any) if (l.contains(a)) return true;
        return false;
    }

    /** Pure: the kind an alert's chip (and words) says. */
    public static String kindOf(Alert a) {
        String chip = up(a.chip), words = nz(a.title) + " " + nz(a.line) + " " + nz(a.what) + " " + nz(a.mark);
        switch (chip) {
            case "GOAL": case "LATE DRAMA":
                if (has(a.mark, "og", "own") || has(words, "own goal", "(og)")) return OWN_GOAL;
                return GOAL;
            case "OWN GOAL": return OWN_GOAL;
            case "YELLOW CARD": return YELLOW;
            case "RED CARD": case "SECOND YELLOW":
                return chip.equals("SECOND YELLOW") || has(words, "second yellow", "yellow red", "yellowred", "2nd yellow") ? SECOND_YELLOW : RED;
            case "SUBSTITUTION": return SUB;
            case "VAR": return a.varCheck ? VAR_CHECK : VAR_DECISION;
            case "VAR CHECK": return VAR_CHECK;
            case "VAR DECISION": return VAR_DECISION;
            case "PENALTY": case "PEN": case "PENALTY AWARDED":
                if (has(words, "saved")) return PEN_SAVED;
                if (has(words, "miss")) return PEN_MISSED;
                return PEN_AWARDED;
            case "PENALTY MISSED": return PEN_MISSED;
            case "PENALTY SAVED": return PEN_SAVED;
            case "INJURY": return INJURY;
            case "PLAYER OF THE MATCH": return POTM;
            case "KICK-OFF": return KICK_OFF;
            case "SECOND HALF": return SECOND_HALF;
            case "HALF TIME": return HALF_TIME;
            case "FULL TIME": return FULL_TIME;
            case "ADDED TIME": return ADDED;
            default: return OTHER;
        }
    }

    /** Pure: a kind's label on its tab, the chip's own for one of no kind of its own. */
    public static String labelOf(String kind, String chip) {
        switch (kind) {
            case GOAL: return "GOAL";
            case OWN_GOAL: return "OWN GOAL";
            case PEN_AWARDED: return "PENALTY AWARDED";
            case PEN_MISSED: return "PENALTY MISSED";
            case PEN_SAVED: return "PENALTY SAVED";
            case YELLOW: return "YELLOW CARD";
            case SECOND_YELLOW: case RED: return "RED CARD";
            case SUB: return "SUBSTITUTION";
            case VAR_CHECK: return "VAR CHECK";
            case VAR_DECISION: return "VAR DECISION";
            case INJURY: return "INJURY";
            case POTM: return "PLAYER OF THE MATCH";
            case KICK_OFF: return "KICK-OFF";
            case SECOND_HALF: return "SECOND HALF";
            case HALF_TIME: return "HALF TIME";
            case FULL_TIME: return "FULL TIME";
            case ADDED: return "ADDED TIME";
            default: return up(chip).isEmpty() ? "UPDATE" : up(chip);
        }
    }

    /** subLook's colours: the tab's chip and its words, the badge of the one coming on and its arrow, the one going off. */
    public static final int SL_CHIP = 0, SL_CHIP_INK = 1, SL_ON = 2, SL_ON_INK = 3, SL_OFF = 4;

    /**
     * Pure: a substitution's colours in its board's own look (no green or red of its own, as the boards have none): the
     * chip the tab's own ink with its words in the tab's colour, the one coming on in his side's kit as the bar's accent
     * wears it (accent(): the main colour, its trim where that clashes), the one going off in the board's muted ink.
     */
    public static int[] subLook(Skin s, Note n) {
        Skin k = skinFor(s, n);
        int tab = BoardColours.mix(k.tabTop, k.tabFoot, 0.5f), chip = inkOn(tab);
        TilesBoard.Kit kit = n == null ? null : n.match.kit(n.side == 0 ? 1 : n.side);
        int on = accent(kit, k.groundMid());
        return new int[]{chip, BoardColours.legible(CompBug.darker(tab, 0.1f), chip, 4.5), on, inkOn(on), k.muted};
    }

    /** Pure: a kind's colour (its tab's chip); one of no kind of its own keeps the alert's own (0: white). */
    public static int colourOf(String kind, int own) {
        switch (kind) {
            case GOAL: case SUB: return GREEN;
            case OWN_GOAL: return OG_C;
            case PEN_AWARDED: return PEN_C;
            case PEN_MISSED: case PEN_SAVED: return MISS;
            case YELLOW: return YELLOW_C;
            case SECOND_YELLOW: case RED: return RED_C;
            case VAR_CHECK: case VAR_DECISION: return CYAN;
            case INJURY: return AMBER;
            case POTM: return GOLD;
            case KICK_OFF: case SECOND_HALF: case HALF_TIME: case FULL_TIME: return WHITE;
            case ADDED: return own != 0 ? 0xFF000000 | own : RED_C;
            default: return own != 0 && (own >>> 24) != 0 ? 0xFF000000 | own : WHITE;
        }
    }

    /** The rows of a side. */
    private static List<String[]> rows(Alert a, int side) {
        return side == 2 ? a.awayRows : side == 1 ? a.homeRows : null;
    }

    /**
     * Pure: an alert read into a notification about match m (its clubs, score, kits and crests as the board has them): the
     * kind and label, the player (his number and position from the line-ups where he is in them), the minute, the score
     * after it, the assist, the reason, a substitution's pairs, a VAR call's decision, half time's stats, full time's scorers.
     */
    public static Note note(Alert a, Match m) {
        Note n = new Note();
        n.match = m == null ? new Match() : m;
        n.own = a.own;
        n.kind = kindOf(a);
        n.label = labelOf(n.kind, a.chip);
        n.colour = colourOf(n.kind, a.colour);
        n.side = a.side == 1 || a.side == 2 ? a.side : 0;
        n.compSlug = nz(a.compSlug);
        n.compName = nz(a.compName);
        n.comp = CompBug.forGame(n.compSlug, n.compName);
        if (!n.own && a.other != null) {
            // another game known: its clubs, crests and score (as its alert says it, else as the scores last had it)
            n.other = true;
            n.match = a.other;
            if (a.compIcon != null) n.match.compIcon = a.compIcon;
            int[] sc = scoreOf(nz(a.title));
            n.scoreHome = sc[0] >= 0 ? sc[0] : a.other.home;
            n.scoreAway = sc[0] >= 0 ? sc[1] : a.other.away;
            if (GOAL.equals(n.kind)) n.changed = n.side;
        } else if (!n.own && fromTitle(a.title) != null) {
            // another game not in the board's list: its clubs and score as its alert says them ("Eastvale 2 - 1
            // Northgate"), never the board's own game's names over its crests
            n.other = true;
            n.match = fromTitle(a.title);
            n.match.compIcon = a.compIcon;
            n.scoreHome = n.match.home;
            n.scoreAway = n.match.away;
            if (GOAL.equals(n.kind)) n.changed = n.side;
        } else if (!n.own) {
            n.match.compIcon = a.compIcon;
        }
        n.crestA = a.homeCrest != null ? a.homeCrest : n.other ? n.match.homeCrest : null;
        n.crestB = a.awayCrest != null ? a.awayCrest : n.other ? n.match.awayCrest : null;
        if (n.other) {
            n.match.homeCrest = n.crestA;
            n.match.awayCrest = n.crestB;
        }
        if (n.own) {
            n.scoreHome = n.match.home;
            n.scoreAway = n.match.away;
        }
        // a player's alert says "J. Smith 23'": his name and the minute where the app did not give them apart
        String[] said = splitMinute(nz(a.line).isEmpty() ? a.title : a.line);
        String player = nz(a.player).isEmpty() ? said[0] : a.player;
        n.minute = minute(a.minute);
        boolean aboutPlayer = !n.team() && !ADDED.equals(n.kind) && !OTHER.equals(n.kind) && n.own;
        if (n.minute.isEmpty() && (aboutPlayer || n.other && !n.team())) n.minute = said[1];
        Page p = new Page();
        switch (n.kind) {
            case GOAL: case OWN_GOAL: {
                if (!n.own) return generic(n, a);
                // an own goal counts for the other side: the player wears his own club's kit
                int scorerSide = OWN_GOAL.equals(n.kind) && n.side != 0 ? 3 - n.side : n.side;
                n.changed = n.side;
                p.who = person(player, a.playerId, scorerSide, rows(a, scorerSide));
                p.who.photo = a.photo;
                if (OWN_GOAL.equals(n.kind)) {
                    String to = n.match.name(n.side);
                    p.note = to.isEmpty() ? "Own goal" : "Goal to " + to;
                } else if (has(a.mark + " " + said[2], "pen")) {
                    p.note = "Penalty";
                }
                if (!nz(a.assist).isEmpty()) {
                    p.second = person(a.assist, "", n.side, rows(a, n.side));
                    p.second.photo = a.assistPhoto;
                    p.secondWord = "Assist";
                }
                n.side = scorerSide;
                break;
            }
            case YELLOW: case RED: case SECOND_YELLOW: case INJURY: case POTM: {
                if (player.isEmpty()) return generic(n, a);
                p.who = person(player, a.playerId, n.side, rows(a, n.side));
                p.who.photo = a.photo;
                if (SECOND_YELLOW.equals(n.kind)) p.note = "Second yellow";
                else if (!nz(a.tag).isEmpty()) p.note = a.tag;
                else if (!said[2].isEmpty()) p.note = said[2];
                break;
            }
            case SUB: {
                String[] on = a.on == null ? new String[0] : a.on, off = a.off == null ? new String[0] : a.off;
                if (!nz(a.subsMinute).isEmpty()) n.minute = minute(a.subsMinute);
                int pairs = Math.max(on.length, off.length);
                for (int i = 0; i < pairs && i < 4; i++) {
                    Page q = new Page();
                    if (i < on.length) {
                        q.who = person(on[i], "", n.side, rows(a, n.side));
                        q.who.photo = a.onFaces != null && i < a.onFaces.length ? a.onFaces[i] : null;
                    }
                    if (i < off.length) {
                        q.second = person(off[i], "", n.side, rows(a, n.side));
                        q.second.photo = a.offFaces != null && i < a.offFaces.length ? a.offFaces[i] : null;
                    }
                    if (q.who == null) {
                        q.who = q.second;
                        q.second = null;
                    }
                    String club = n.match.name(n.side);
                    q.note = pairs > 1 ? (i + 1) + " of " + pairs + (club.isEmpty() ? "" : "  ·  " + club) : club.isEmpty() ? "" : club + "'s change";
                    n.pages.add(q);
                }
                if (n.pages.isEmpty()) return generic(n, a);
                return n;
            }
            case VAR_CHECK: case VAR_DECISION: {
                boolean check = VAR_CHECK.equals(n.kind);
                p.scan = check;
                String head = nz(a.title), line = nz(a.line);
                if (!nz(a.player).isEmpty()) {
                    p.who = person(a.player, a.playerId, n.side, rows(a, n.side));
                    p.who.photo = a.photo;
                    if (!check) p.decision = up(head);
                    p.note = line;
                } else {
                    p.big = head.isEmpty() ? (check ? "Checking" : "Decision") : head;
                    p.small = check ? "VAR  ·  checking" : "VAR  ·  decision";
                    p.note = line;
                }
                // the decision's why: whole, in the panel its strip opens into after this step (never cut in the strip)
                if (!check && a.pages != null && a.pages.length > 1 && a.pages[1] != null && a.pages[1].length > 1) {
                    n.why = nz(a.pages[1][1]).replaceAll("\\s+", " ");
                }
                break;
            }
            case PEN_AWARDED: case PEN_MISSED: case PEN_SAVED: {
                // the taker by name, or as the alert says him ("M. Okafor 88'") where it gives a minute
                boolean named = !nz(a.player).isEmpty(), said0 = !said[1].isEmpty() && !said[0].isEmpty();
                if (!named && !said0) {
                    Note g = generic(n, a);
                    if (a.photo != null) g.page(0).who = null;
                    return g;
                }
                p.who = person(named ? a.player : said[0], a.playerId, n.side, rows(a, n.side));
                p.who.photo = a.photo;
                p.note = !nz(a.tag).isEmpty() ? a.tag : named ? nz(a.line) : said[2];
                break;
            }
            case KICK_OFF: case SECOND_HALF: case HALF_TIME: case FULL_TIME: {
                n.side = 0;
                if (n.minute.isEmpty()) n.minute = KICK_OFF.equals(n.kind) ? "0'" : HALF_TIME.equals(n.kind) ? "HT" : FULL_TIME.equals(n.kind) ? "FT" : "";
                if (HALF_TIME.equals(n.kind)) p.note = nz(n.match.stats);
                else if (!FULL_TIME.equals(n.kind)) p.note = KICK_OFF.equals(n.kind) ? nz(a.line) : "";
                break;
            }
            case ADDED: {
                int mins = Math.max(0, a.addedMins);
                p.big = mins > 0 ? "+" + mins + (mins == 1 ? " minute" : " minutes") : nz(a.title);
                p.small = "Minutes added";
                break;
            }
            default:
                return generic(n, a);
        }
        n.pages.add(p);
        return n;
    }

    /** An alert of no kind of its own (another game's, the ratings, the weather, the referee): its words in the bar, page by page. */
    private static Note generic(Note n, Alert a) {
        n.pages.clear();
        if (a.pages != null && a.pages.length > 0) {
            for (int i = 0; i < a.pages.length && i < BoardAlert.PAGES_MAX; i++) {
                String[] w = a.pages[i] == null ? new String[0] : a.pages[i];
                Page q = new Page();
                q.big = w.length > 0 ? nz(w[0]) : "";
                q.small = up(a.title);
                q.note = w.length > 1 ? nz(w[1]) : "";
                Bitmap ph = a.photos != null && i < a.photos.length ? a.photos[i] : null;
                // one page about one player (the spotlight): his photo
                if (ph == null && a.pages.length == 1) ph = a.photo;
                if (ph != null) {
                    q.who = new Person();
                    q.who.last = q.big;
                    q.who.photo = ph;
                    q.who.side = n.side;
                }
                n.pages.add(q);
            }
            return n;
        }
        Page q = new Page();
        String title = nz(a.title), line = nz(a.line);
        q.big = title.isEmpty() ? line : title;
        q.note = title.isEmpty() ? nz(a.line2) : line;
        if (!nz(a.tag).isEmpty()) q.note = q.note.isEmpty() ? a.tag : q.note + "  ·  " + a.tag;
        q.small = n.own ? n.match.name(n.side) : "";
        if (n.other) {
            // another game known: its clubs over what happened, the score in the strip with both crests
            q.small = n.match.name(1) + " v " + n.match.name(2);
            String[] who = splitMinute(line);
            q.big = line.isEmpty() || title.isEmpty() ? q.big : who[0].isEmpty() ? line : who[0];
            q.note = nz(a.tag);
        }
        if (a.photo != null) {
            q.who = new Person();
            q.who.last = q.big;
            q.who.photo = a.photo;
            q.who.side = n.side;
        }
        n.pages.add(q);
        return n;
    }

    /** An app's pictures by their addresses: the one in memory (null while it is not, its loading started). */
    public interface Pictures {
        Bitmap get(String url);
    }

    /**
     * Another game as its notification shows it: its clubs (names, codes), the score the scores last had, their colours as
     * plain kits, and both crests asked for at once (pics: in memory now, or loading for the next time it is asked).
     */
    public static Match otherGame(String homeName, String awayName, String homeCode, String awayCode, int home, int away,
                                  String homeLogo, String awayLogo, int homeColour, int awayColour, Pictures pics) {
        Match m = new Match();
        m.homeName = nz(homeName);
        m.awayName = nz(awayName);
        m.homeCode = nz(homeCode);
        m.awayCode = nz(awayCode);
        m.home = home;
        m.away = away;
        if (homeColour != 0) m.homeKit = new TilesBoard.Kit("home", 0xFF000000 | homeColour, 0xFFFFFFFF, TilesBoard.Pattern.PLAIN, 0, false);
        if (awayColour != 0) m.awayKit = new TilesBoard.Kit("away", 0xFF000000 | awayColour, 0xFFFFFFFF, TilesBoard.Pattern.PLAIN, 0, false);
        if (pics != null) {
            if (homeLogo != null && !homeLogo.isEmpty()) m.homeCrest = pics.get(homeLogo);
            if (awayLogo != null && !awayLogo.isEmpty()) m.awayCrest = pics.get(awayLogo);
        }
        return m;
    }

    /** Pure: a competition's name as the tab says it, short ("UEFA Champions League" Champions League). */
    public static String compWords(String name) {
        String t = nz(name);
        for (String pre : new String[]{"UEFA ", "FIFA ", "English ", "Spanish ", "Italian ", "German ", "French ", "Scottish "}) {
            if (t.regionMatches(true, 0, pre, 0, pre.length()) && t.length() > pre.length() + 3) return t.substring(pre.length()).trim();
        }
        return t;
    }

    // ---- the board's data, read the same way by both apps ------------------------------------------------------------

    /** Pure: half time's figures as the strip says them, the first three two-sided ones there are ({name, home, away}). */
    public static String statsLine(List<String[]> stats) {
        if (stats == null) return "";
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (String[] st : stats) {
            // two sides' short figures only (not a player's name, a form line, a table)
            if (st == null || st.length < 3 || nz(st[0]).isEmpty() || n >= 3 || nz(st[1]).isEmpty() || nz(st[2]).isEmpty()
                    || st[1].length() > 6 || st[2].length() > 6) continue;
            if (b.length() > 0) b.append("  ·  ");
            b.append(nz(st[0])).append(' ').append(nz(st[1])).append(" – ").append(nz(st[2]));
            n++;
        }
        return b.toString();
    }

    /**
     * Pure: full time's scorers from the scores' goals ({key, player, minute, side "home"/"away", "og"/"pen"/"", id}), in
     * order, each with his photo where faces has it (by his name; null for none yet).
     */
    public static List<Scorer> scorersOf(List<String[]> goals, Map<String, Bitmap> faces) {
        List<Scorer> out = new ArrayList<>();
        if (goals == null) return out;
        for (String[] g : goals) {
            if (g == null || g.length < 4 || nz(g[1]).isEmpty()) continue;
            Scorer sc = new Scorer();
            sc.name = names(g[1])[1].isEmpty() ? nz(g[1]) : names(g[1])[1];
            String kind = g.length > 4 ? nz(g[4]).toLowerCase(Locale.ROOT) : "";
            sc.minute = minute(g[2]) + ("og".equals(kind) ? " OG" : "pen".equals(kind) ? " pen" : "");
            sc.side = "away".equals(g[3]) ? 2 : 1;
            sc.photo = faces == null ? null : faces.get(nz(g[1]));
            out.add(sc);
        }
        return out;
    }

    /** Pure: a score as the board says it ("2–1", "2-1"): {home, away}; {-1, -1} when it says none. */
    public static int[] scoreOf(String s) {
        int[] o = {-1, -1};
        if (s == null) return o;
        Matcher m = SCORE.matcher(s);
        if (m.find()) {
            o[0] = Integer.parseInt(m.group(1));
            o[1] = Integer.parseInt(m.group(2));
        }
        return o;
    }

    private static final Pattern SCORE = Pattern.compile("(\\d{1,2})\\s*[–\\-:]\\s*(\\d{1,2})");
    private static final Pattern FIXTURE = Pattern.compile("^\\s*(\\D*?\\S)\\s+(\\d{1,2})\\s*[–—\\-:]\\s*(\\d{1,2})\\s+(\\S.*?)\\s*$");

    /** Pure: another game as its alert's title says it ("Eastvale 2 - 1 Northgate": its clubs and score); null when it does not. */
    public static Match fromTitle(String title) {
        Matcher f = FIXTURE.matcher(title == null ? "" : title);
        if (!f.matches()) return null;
        Match m = new Match();
        m.homeName = f.group(1).trim();
        m.awayName = f.group(4).trim();
        m.home = Integer.parseInt(f.group(2));
        m.away = Integer.parseInt(f.group(3));
        return m;
    }

    /**
     * Pure: who made a goal, from the summary's events ({minute, what, player, side, key, second player, id, second id}):
     * {name, id} of the second player on the scorer's goal; null when it gives none.
     */
    public static String[] assistOf(List<String[]> events, String scorer) {
        if (events == null || nz(scorer).isEmpty()) return null;
        String last = names(scorer)[1];
        String[] found = null;
        for (String[] e : events) {
            if (e == null || e.length < 6) continue;
            String what = nz(e[1]).toLowerCase(Locale.ROOT);
            if (!what.contains("goal") || what.contains("own goal")) continue;
            String who = nz(e[2]);
            if (!who.equalsIgnoreCase(scorer) && !names(who)[1].equalsIgnoreCase(last)) continue;
            String second = nz(e[5]);
            found = second.isEmpty() ? null : new String[]{second, e.length > 7 ? nz(e[7]) : ""};
        }
        return found;
    }

    // ---- the accent ------------------------------------------------------------------------------------------------------

    /** Pure: whether a colour clashes with a ground: too near it to be seen (Worn's kit rule, as the line-ups and the boards). */
    public static boolean clashes(int colour, int ground) {
        return Worn.distance(0xFF000000 | colour, 0xFF000000 | ground) < Worn.CLASH;
    }

    /**
     * Pure: the accent line's colour for a side's kit (TilesBoard's, as the Tiles board wears it) on a bar's ground: the kit's
     * main colour, its trim only where the main colour clashes with the ground, and where both do the main colour moved
     * until it reads (BoardColours.legible).
     */
    public static int accent(TilesBoard.Kit kit, int ground) {
        if (kit == null) return WHITE;
        int body = 0xFF000000 | kit.body, trim = 0xFF000000 | kit.second;
        if (!clashes(body, ground)) return body;
        if (!clashes(trim, ground)) return trim;
        return BoardColours.legible(body, ground, 3.0);
    }

    // ---- the looks ---------------------------------------------------------------------------------------------------------

    public static final int RECT = 0, SLANT = 1, ROUND = 2, TILES = 3, RIBBON = 4;
    public static final int HANG = 0, PILL = 1, SLANT_STRIP = 2, TAB = 3, ROW = 4;

    /** A style's look: its family (a tab above, or a card with its header row), shape, grounds, inks and details. */
    public static final class Skin {
        public String key = "classic", name = "Classic";
        /** The card family (Stacked card, Stacked, Sky Stack): the label in a header row inside the card. */
        public boolean card;
        public int shape = RECT, stripShape = HANG;
        public float radius = 6f, slant, barH = BAR_H;
        public int groundTop, groundFoot, ink = WHITE, muted = 0xFFAAB0BF;
        public boolean light;
        public int tabTop, tabFoot;
        /** The end segment's colours; endKit: it wears the club's kit instead (the kit boards). */
        public int endTop, endFoot;
        public boolean endKit;
        public int stripTop, stripFoot, stripInk = WHITE, stripMuted = 0xFF9AA1B2;
        public int well = 0xFF0B0C0E;
        public boolean upper, chevrons, seam, cells;
        /** Holographic Cyber Glass: fine scanlines over the bar and an iridescent silver-cyan bevel round it. */
        public boolean holo;
        public float italic, gloss = 0.1f, kitbar;
        public int shadow = 120;
        /** What it was made for: the board's style, its competition's look (kind), slug and name. */
        public String style = "", slug = "", compName = "";
        public CompBug.Kind watched;

        public int groundMid() {
            return BoardColours.mix(groundTop, groundFoot, 0.5f);
        }

        int stripMid() {
            return BoardColours.mix(stripTop, stripFoot, 0.5f);
        }
    }

    private static final int CHAR_TOP = KitBoards.CHARCOAL_TOP, CHAR_FOOT = KitBoards.CHARCOAL_FOOT, CELL = KitBoards.CELL;

    private static void fall(int[] out, int c, float up, float down) {
        out[0] = CompBug.lighter(c, up);
        out[1] = CompBug.darker(c, down);
    }

    /**
     * Pure: the look for a board style (its name as the apps' Style enums have it) showing a game in a competition (watched:
     * its look's kind or null; its slug and name): the kit boards in their competition's colour, Sky's in Sky's own colours
     * for the competition, the rest by their family; a style with no mock-up of its own takes its nearest family's (Club
     * colours, Minimal, Crests and time and 3D kits Classic's, Frosted glass Glass's, Floodlight Light's, the competitions'
     * own looks and the Lab's a dark bar in the competition's colour).
     */
    public static Skin skin(String style, CompBug.Kind watched, String slug, String name) {
        Skin s = look(style, watched, slug, name);
        s.style = style == null ? "" : style;
        s.watched = watched;
        s.slug = slug == null ? "" : slug;
        s.compName = name == null ? "" : name;
        return s;
    }

    /**
     * Pure: the look a note is drawn in: the board's own, but another game's in another competition in that competition's
     * colours, in the board style's shapes: the style's own colours for it where the style has them (the kit boards,
     * the competitions' own), else its ground, tab, strip and end in the competition's colour, the words by the contrast rule.
     * A competition with no colours of its own (or not known), or the board's own competition: the board's colours.
     */
    public static Skin skinFor(Skin s, Note n) {
        if (s == null || n == null || n.own || n.comp == null) return s;
        CompBug.Kind k = TilesBoard.compOf(n.comp, n.compName), board = TilesBoard.compOf(s.watched, s.compName);
        if (k == null || k == board) return s;
        Skin base = skin(s.style, s.watched, s.slug, s.compName), alt = skin(s.style, k, n.compSlug, n.compName);
        int c = KitBoards.compColour(k, n.compName);
        boolean follows = alt.groundTop != base.groundTop || alt.tabTop != base.tabTop || alt.stripTop != base.stripTop || alt.endTop != base.endTop;
        if (follows && (near(alt.groundMid(), c) || near(BoardColours.mix(alt.tabTop, alt.tabFoot, 0.5f), c) || near(alt.stripMid(), c))) return alt;
        int[] f = new int[2];
        fall(f, c, 0.05f, 0.08f);
        alt.groundTop = f[0];
        alt.groundFoot = f[1];
        alt.tabTop = CompBug.lighter(c, 0.12f);
        alt.tabFoot = c;
        alt.stripTop = alt.stripFoot = BoardColours.mix(c, 0xFF000000, 0.3f);
        alt.endTop = BoardColours.mix(c, 0xFF000000, 0.25f);
        alt.endFoot = BoardColours.mix(c, 0xFF000000, 0.45f);
        alt.well = BoardColours.mix(c, 0xFF000000, 0.5f);
        alt.light = false;
        alt.chevrons = false;
        alt.ink = inkOn(alt.groundMid());
        alt.muted = BoardColours.legible(BoardColours.mix(alt.ink, alt.groundMid(), 0.3f), alt.groundMid(), 3.0);
        alt.stripInk = inkOn(alt.stripMid());
        alt.stripMuted = BoardColours.legible(BoardColours.mix(alt.stripInk, alt.stripMid(), 0.3f), alt.stripMid(), 3.0);
        return alt;
    }

    /** Pure: whether two colours are near enough to be one (a look's own shade of a competition's colour). */
    static boolean near(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF), dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return dr * dr + dg * dg + db * db <= 70 * 70;
    }

    private static Skin look(String style, CompBug.Kind watched, String slug, String name) {
        Skin s = new Skin();
        String st = style == null ? "" : style.toUpperCase(Locale.ROOT);
        int comp = KitBoards.compColour(watched, name);
        int[] f = new int[2];
        CompBug.Kind stacked = StackedLooks.of(st);
        if (stacked != null && stacked != CompBug.Kind.CYBER_GLASS) {
            stacked(s, f, StackedLooks.pop(stacked), StackedLooks.head(watched, slug, name));
            return s;
        }
        switch (st) {
            case "TILES": {
                CompBug.Kind k = TilesBoard.compOf(watched, name);
                int tc = k == null || k == CompBug.Kind.PL ? 0xFF42125F : 0xFF000000 | TilesBoard.compColour(k);
                s.key = "tiles";
                s.name = "Tiles";
                s.shape = TILES;
                s.radius = 21f;
                fall(f, tc, 0.05f, 0.06f);
                s.groundTop = f[0];
                s.groundFoot = f[1];
                s.tabTop = s.tabFoot = tc;
                s.stripTop = s.stripFoot = BoardColours.mix(tc, 0xFF000000, 0.22f);
                s.stripShape = TAB;
                s.well = BoardColours.mix(tc, 0xFF000000, 0.45f);
                s.muted = 0xFFC9B8D8;
                s.stripMuted = 0xFFC4B3D3;
                s.gloss = 0.14f;
                s.endKit = true;
                break;
            }
            case "TILES_V2":
                s.key = "tiles_v2";
                s.name = "Tiles V2";
                s.shape = SLANT;
                s.slant = 22f;
                fall(f, comp, 0.05f, 0.06f);
                s.groundTop = f[0];
                s.groundFoot = f[1];
                s.tabTop = s.tabFoot = comp;
                fall(f, comp, 0.07f, 0.08f);
                s.stripTop = f[0];
                s.stripFoot = f[1];
                s.stripShape = SLANT_STRIP;
                s.upper = true;
                s.italic = 0.12f;
                s.well = BoardColours.mix(comp, 0xFF000000, 0.45f);
                s.muted = 0xFFC9B8D8;
                s.stripMuted = 0xFFC4B3D3;
                s.gloss = 0.12f;
                s.endKit = true;
                break;
            case "TEAM_CAPSULE": {
                int cap = KitBoards.capColour(watched, slug, name), pill = KitBoards.pillColour(cap);
                s.key = "team_capsule";
                s.name = "Team Capsule";
                s.shape = ROUND;
                fall(f, cap, 0.06f, 0.12f);
                s.groundTop = f[0];
                s.groundFoot = f[1];
                s.tabTop = s.tabFoot = pill;
                fall(f, pill, 0.05f, 0.1f);
                s.stripTop = f[0];
                s.stripFoot = f[1];
                s.stripShape = PILL;
                s.well = BoardColours.mix(cap, 0xFF000000, 0.5f);
                s.muted = 0xFFD0BCD6;
                s.stripMuted = 0xFFC8B5CE;
                s.gloss = 0.16f;
                s.endKit = true;
                break;
            }
            case "STACK_CARD":
                s.key = "stack_card";
                s.name = "Stacked card";
                s.card = true;
                s.radius = 14f;
                s.groundTop = CHAR_TOP;
                s.groundFoot = CHAR_FOOT;
                fall(f, comp, 0.07f, 0.08f);
                s.tabTop = f[0];
                s.tabFoot = f[1];
                s.stripTop = s.stripFoot = CELL;
                s.stripShape = ROW;
                s.endTop = CHAR_TOP;
                s.endFoot = CHAR_FOOT;
                s.kitbar = 10f;
                s.well = CELL;
                break;
            case "BROADCAST_BAR":
                s.key = "broadcast_bar";
                s.name = "Broadcast Bar";
                s.radius = 29f;
                s.groundTop = CHAR_TOP;
                s.groundFoot = CHAR_FOOT;
                fall(f, comp, 0.07f, 0.08f);
                s.tabTop = s.endTop = f[0];
                s.tabFoot = s.endFoot = f[1];
                fall(f, BoardColours.mix(comp, 0xFF000000, 0.3f), 0.07f, 0.08f);
                s.stripTop = f[0];
                s.stripFoot = f[1];
                s.upper = true;
                s.kitbar = 12f;
                s.seam = true;
                s.well = CELL;
                break;
            case "CARD":
                s.key = "card";
                s.name = "Card";
                s.radius = 4f;
                s.groundTop = 0xFFEFF1F5;
                s.groundFoot = 0xFFD4D9E2;
                s.ink = OBS;
                s.muted = 0xFF5B6272;
                s.light = true;
                s.tabTop = s.endTop = 0xFF283BC4;
                s.tabFoot = s.endFoot = 0xFF101C82;
                s.stripTop = 0xFF1A2AA6;
                s.stripFoot = 0xFF0F1A6E;
                s.stripMuted = 0xFFB9C3F2;
                s.kitbar = 6f;
                s.well = 0xFFC9D0DC;
                s.gloss = 0.25f;
                s.shadow = 90;
                break;
            case "STACKED":
                s.key = "stacked";
                s.name = "Stacked";
                s.card = true;
                s.radius = 4f;
                s.groundTop = s.groundFoot = 0xFF0E1330;
                s.tabTop = s.tabFoot = 0xFF1E2A66;
                s.endTop = s.endFoot = 0xFF050816;
                s.stripTop = s.stripFoot = 0xFF050816;
                s.stripShape = ROW;
                s.stripMuted = 0xFF9AA6CC;
                s.upper = true;
                s.kitbar = 8f;
                s.well = 0xFF050816;
                s.muted = 0xFFA9B4D8;
                break;
            case "GLASS": case "FROSTED":
                s.key = "glass";
                s.name = "Glass";
                s.shape = ROUND;
                s.groundTop = 0xFF343950;
                s.groundFoot = 0xFF161C37;
                s.tabTop = 0xFF343950;
                s.tabFoot = 0xFF1B2140;
                s.endTop = 0xFF636678;
                s.endFoot = 0xFF333850;
                s.stripTop = 0xFF26293A;
                s.stripFoot = 0xFF101428;
                s.stripShape = PILL;
                s.upper = true;
                s.kitbar = 6f;
                s.cells = true;
                s.gloss = 0.26f;
                s.well = 0x22FFFFFF;
                s.muted = 0xFFB4B9CC;
                break;
            case "LIGHT": case "FLOODLIGHT":
                s.key = "light";
                s.name = "Light";
                s.radius = 4f;
                s.groundTop = s.groundFoot = 0xFFE3E7EE;
                s.ink = 0xFF0B1640;
                s.muted = 0xFF56607A;
                s.light = true;
                s.tabTop = s.tabFoot = 0xFF0B1640;
                s.endTop = s.endFoot = 0xFFD0D6E2;
                s.stripTop = s.stripFoot = 0xFF0B1640;
                s.stripMuted = 0xFFA9B4D8;
                s.upper = true;
                s.kitbar = 6f;
                s.well = 0xFFCFD5E0;
                s.gloss = 0.2f;
                s.shadow = 90;
                break;
            case "SKY_STACK": case "SKY_RIBBON": {
                boolean stack = "SKY_STACK".equals(st);
                int sky = stack ? KitBoards.skyColour(watched, slug, name) : KitBoards.ribbonColour(watched, slug, name);
                s.key = stack ? "sky_stack" : "sky_ribbon";
                s.name = stack ? "Sky Stack" : "Sky Ribbon";
                s.card = stack;
                s.shape = stack ? RECT : RIBBON;
                s.barH = stack ? BAR_H : RIBBON_H;
                s.radius = stack ? 12f : 25f;
                s.groundTop = s.groundFoot = KitBoards.SKY_PANEL;
                s.ink = KitBoards.OBSIDIAN;
                s.muted = KitBoards.SKY_DIM;
                s.light = true;
                s.tabTop = CompBug.lighter(sky, 0.12f);
                s.tabFoot = CompBug.darker(sky, 0.2f);
                if (stack) s.endTop = s.endFoot = KitBoards.SKY_PANEL;
                else {
                    s.endTop = s.tabTop;
                    s.endFoot = s.tabFoot;
                }
                s.stripTop = KitBoards.SKY_WELL_TOP;
                s.stripFoot = KitBoards.SKY_WELL_FOOT;
                s.stripInk = KitBoards.OBSIDIAN;
                s.stripMuted = KitBoards.SKY_DIM;
                s.stripShape = stack ? ROW : HANG;
                s.chevrons = true;
                s.kitbar = stack ? 10f : 12f;
                s.well = KitBoards.SKY_WELL_TOP;
                s.gloss = 0f;
                s.shadow = 80;
                break;
            }
            case "CYBER_GLASS": {
                // Holographic Cyber Glass: its dark opaque glass, the header's colour (Sky's blue for the Premier League)
                // on the tab, the kits at the end, scanlines and an iridescent bevel (holo)
                int head = KitBoards.skyColour(watched, slug, name);
                s.key = "cyber_glass";
                s.name = "Holographic Cyber Glass";
                s.radius = 12f;
                s.groundTop = BoardColours.mix(CyberGlass.BASE_TOP, head, 0.12f);
                s.groundFoot = CyberGlass.BASE_FOOT;
                fall(f, head, 0.1f, 0.2f);
                s.tabTop = f[0];
                s.tabFoot = f[1];
                s.stripTop = BoardColours.mix(CyberGlass.BASE_TOP, head, 0.22f);
                s.stripFoot = CyberGlass.BASE_FOOT;
                s.stripMuted = 0xFFB8C6DA;
                s.muted = 0xFFB8C6DA;
                s.upper = true;
                s.kitbar = 8f;
                s.well = CyberGlass.BASE_FOOT;
                s.gloss = 0.24f;
                s.endKit = true;
                s.holo = true;
                break;
            }
            case "CLASSIC": case "CLUB": case "MINIMAL": case "CRESTS": case "KITS":
                classic(s);
                break;
            default:
                // a competition's own look, the Lab's: a dark bar in the competition's colour
                s.key = "comp";
                s.name = "Competition";
                s.radius = 6f;
                s.groundTop = 0xFF1C1F2A;
                s.groundFoot = 0xFF0E1018;
                fall(f, comp, 0.07f, 0.08f);
                s.tabTop = s.endTop = f[0];
                s.tabFoot = s.endFoot = f[1];
                fall(f, BoardColours.mix(comp, 0xFF000000, 0.3f), 0.07f, 0.08f);
                s.stripTop = f[0];
                s.stripFoot = f[1];
                s.upper = true;
                s.kitbar = 8f;
                s.well = CELL;
                break;
        }
        return s;
    }

    private static void classic(Skin s) {
        s.key = "classic";
        s.name = "Classic";
        s.radius = 4f;
        s.groundTop = s.groundFoot = 0xFF0B1640;
        s.tabTop = 0xFF213FAC;
        s.tabFoot = 0xFF152C7E;
        s.endTop = s.endFoot = 0xFF050816;
        s.stripTop = s.stripFoot = 0xFF070C26;
        s.stripMuted = 0xFF9AA6CC;
        s.upper = true;
        s.kitbar = 6f;
        s.well = 0xFF050816;
        s.muted = 0xFFA9B4D8;
    }

    // ---- geometry (pure) -------------------------------------------------------------------------------------------------

    /** Where its parts go, in design pixels (1080 lines), the canvas's top left at 0, 0. */
    public static final class Geo {
        public float x0, x1, y0, y1, top, hy0, hy1, sy0, sy1, p1, e0, e1, s, c0, c1, mid, sx0, sx1, h, w, height, pcx;
    }

    /** Pure: the strip's height for a kind (full time's a little taller for its scorers' photos). */
    static float stripH(Note n) {
        return STRIP_H + (n != null && FULL_TIME.equals(n.kind) ? FT_STRIP : 0f);
    }

    /** Pure: how far the strip lies under the bar's foot (its pill, its slant). */
    static float lap(Skin s) {
        switch (s.stripShape) {
            case PILL: return 12f;
            case SLANT_STRIP: return 4f;
            default: return 0f;
        }
    }

    /** Pure: the parts' places for a note in a look. */
    public static Geo geo(Skin s, Note n) {
        Geo g = new Geo();
        g.w = NW + 2 * PAD_X;
        g.x0 = PAD_X;
        g.x1 = PAD_X + NW;
        g.h = s.barH;
        float sh = stripH(n);
        g.top = RISE;
        if (s.card) {
            g.hy0 = RISE;
            g.hy1 = g.hy0 + HEAD_H;
            g.y0 = g.hy1;
            g.y1 = g.y0 + g.h;
            g.sy0 = g.y1;
            g.sy1 = g.sy0 + sh;
        } else {
            g.y0 = RISE;
            g.y1 = g.y0 + g.h;
            g.sy0 = g.y1 - lap(s);
            g.sy1 = g.sy0 + sh;
            g.hy0 = g.hy1 = g.y0;
        }
        g.height = g.sy1 + PAD_B;
        boolean sub = n != null && SUB.equals(n.kind);
        float pw = sub ? PW_SUB : s.shape == RIBBON ? PW_RIBBON : PW, ew = s.shape == RIBBON ? EW_RIBBON : EW;
        g.s = s.shape == SLANT ? s.slant : 0f;
        g.p1 = g.x0 + pw;
        g.e0 = g.x1 - ew - g.s;
        g.e1 = g.x1 - g.s;
        g.mid = (g.y0 + g.y1) / 2f;
        g.c0 = g.p1 + g.s / 2f + 26f;
        g.c1 = g.e0 + g.s / 2f - s.kitbar - (s.seam ? 8f : 0f) - 22f;
        g.pcx = (g.x0 + g.p1) / 2f + g.s * 0.3f + (s.shape == ROUND ? 8f : 0f);
        switch (s.stripShape) {
            case PILL:
                g.sx0 = g.p1 + 4f;
                g.sx1 = g.e0 - 4f;
                break;
            case SLANT_STRIP: case TAB:
                g.sx0 = g.p1 - 6f;
                g.sx1 = g.e0 + 6f;
                break;
            case ROW:
                g.sx0 = g.x0;
                g.sx1 = g.x1;
                break;
            default:
                g.sx0 = g.p1;
                g.sx1 = g.x1 - (s.radius > 10f ? s.radius * 0.8f : 0f);
        }
        return g;
    }

    /** Pure: its scale on a picture frameW by frameH: 1080 lines' design, never wider than the safe area allows. */
    public static float scale(int frameW, int frameH) {
        float k = Math.max(1, frameH) / 1080f;
        float most = Math.max(1, frameW) * (1f - 2 * PopUps.SAFE) / (NW + 2 * PAD_X);
        return Math.max(0.05f, Math.min(k, most));
    }

    /** Pure: its size {w, h} in pixels on a picture frameW by frameH, for a note in a look. */
    public static int[] size(Skin s, Note n, int frameW, int frameH) {
        float k = scale(frameW, frameH);
        Geo g = geo(skinFor(s, n), n);
        return new int[]{Math.round(g.w * k), Math.round(g.height * k)};
    }

    /** Pure: how long it is up: in, each page (held HOLD_MS at least), the turns between, out. */
    public static long showFor(int pages) {
        int n = Math.max(1, pages);
        return IN_MS + Math.max(HOLD_MS, n * PAGE_MS + (n - 1) * TURN_MS) + OUT_MS;
    }

    /** Pure: how long these frames are up: as showFor(pages), and a VAR decision's explanation its reading time more. */
    public static long showFor(Frames f) {
        if (f == null) return showFor(1);
        return showFor(f.explainAt > 0 ? f.explainAt : f.pageCount()) + f.readMs;
    }

    /** Pure: how long page i is held once it has turned in (a lone page HOLD_MS, pages PAGE_MS, an explanation's step its share). */
    public static long pageMs(Frames f, int i) {
        return f == null || f.holds == null || i < 0 || i >= f.holds.length ? PAGE_MS : f.holds[i];
    }

    /** Pure: how long page i takes to turn in (TURN_MS; into the explanation and between its steps EXPAND_MS). */
    public static long turnMs(Frames f, int i) {
        return f == null || f.turns == null || i < 0 || i >= f.turns.length ? TURN_MS : f.turns[i];
    }

    /** Pure: the words in s. */
    public static int words(String s) {
        String t = s == null ? "" : s.trim();
        return t.isEmpty() ? 0 : t.split("\\s+").length;
    }

    /** Pure: the time an explanation adds to read it: about 1 s for each 4 words, READ_MIN_MS at least, READ_MAX_MS at most (0: none). */
    public static long readMs(String why) {
        int w = words(why);
        return w == 0 ? 0L : Math.max(READ_MIN_MS, Math.min(READ_MAX_MS, w * READ_WORD_MS));
    }

    // ---- motion (pure) -----------------------------------------------------------------------------------------------------

    public static float span(float t, float a, float b) {
        return Math.max(0f, Math.min(1f, (t - a) / (b - a)));
    }

    public static float easeOut(float x) {
        float y = 1f - Math.max(0f, Math.min(1f, x));
        return 1f - y * y * y;
    }

    /** Smoothly from 0 to 1 (eased at both ends). */
    public static float smooth(float x) {
        float y = Math.max(0f, Math.min(1f, x));
        return y * y * (3f - 2f * y);
    }

    public static float easeIn(float x) {
        float y = Math.max(0f, Math.min(1f, x));
        return y * y * y;
    }

    /** The parts' state: the tab's wipe, the bar's opening, the words' and photos' alpha, their rise (design px). */
    public static final int S_TAB = 0, S_BAR = 1, S_WORDS = 2, S_RISE = 3;

    /**
     * Pure: where its parts are, coming in (in: 0 to 1 over IN_MS; going -1) or going out (out: 0 to 1 over OUT_MS; -1
     * coming): the tab first wiping in (0-110 ms), the bar opening from its middle (60-220 ms), the photo and words rising
     * as they fade up (150-300 ms); going, the words and photos first (0-120 ms), the bar closing (60-200 ms), the tab last
     * (150-250 ms). Plain (the lighter tiers): all there, the view's own fade alone.
     */
    public static float[] stage(float in, float out, boolean plain, float[] o) {
        if (plain) {
            o[S_TAB] = o[S_BAR] = o[S_WORDS] = 1f;
            o[S_RISE] = 0f;
            return o;
        }
        if (out >= 0f) {
            float u = out * OUT_MS;
            o[S_WORDS] = 1f - easeIn(span(u, 0, 120));
            o[S_BAR] = 1f - easeIn(span(u, 60, 200));
            o[S_TAB] = 1f - easeIn(span(u, 150, 250));
            o[S_RISE] = 12f * (1f - o[S_WORDS]);
            return o;
        }
        float t = Math.max(0f, Math.min(1f, in)) * IN_MS;
        o[S_TAB] = easeOut(span(t, 0, 110));
        o[S_BAR] = easeOut(span(t, 60, 220));
        o[S_WORDS] = easeOut(span(t, 150, 300));
        o[S_RISE] = 26f * (1f - o[S_WORDS]);
        return o;
    }

    // ---- the drawing ---------------------------------------------------------------------------------------------------------

    /** Its pictures, drawn once: the shapes, each page's words and photos; where the tab and the bar are (pixels). */
    public static final class Frames {
        public Bitmap base;
        public Bitmap[] pages = new Bitmap[0];
        public final RectF tab = new RectF(), bar = new RectF(), scan = new RectF();
        /** The scan's light where it is now (kept, so a frame makes nothing new). */
        final RectF light = new RectF();
        public float k = 1f;
        public int width, height;
        public boolean scanning;
        public Note note;
        /**
         * A VAR decision's explanation: the first page that is it (-1: none), its panel drawn whole, the bar's foot, the
         * panel's foot and how far it grows past the strip's (pixels), its lines on each step, and the time it adds.
         */
        public int explainAt = -1;
        public Bitmap panel;
        public float foot, panelFoot, grow;
        public String[][] why = new String[0][];
        public long readMs;
        /** Each page's hold once in, and its turn in (pageMs(), turnMs()). */
        long[] holds, turns;

        public int pageCount() {
            return Math.max(1, pages.length);
        }
    }

    /** Where its words went, design pixels (tests: nothing outside its room, nothing over anything else). */
    public static final class Lay {
        public final RectF name = new RectF(), info = new RectF(), badge = new RectF(), pictogram = new RectF(), note = new RectF(),
                detail = new RectF(), score = new RectF(), minute = new RectF(), tab = new RectF(), end = new RectF(), room = new RectF(),
                strip = new RectF(), second = new RectF();
        public final List<RectF> scorers = new ArrayList<>();
        public boolean noteShown;
        public float nameSize;
        public String nameSaid = "", noteSaid = "", compSaid = "";
    }

    private final Typeface w900, w800, w700, w600, w500;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
            image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), path2 = new Path();
    private final RectF r = new RectF();
    private final Paint.FontMetrics fm = new Paint.FontMetrics();

    public LowerThird(Context c) {
        w900 = Outfit.at(c, 900);
        w800 = Outfit.at(c, 800);
        w700 = Outfit.at(c, 700);
        w600 = Outfit.at(c, 600);
        w500 = Outfit.at(c, 500);
        line.setStyle(Paint.Style.STROKE);
    }

    private Typeface face(int w) {
        return w >= 900 ? w900 : w >= 800 ? w800 : w >= 700 ? w700 : w >= 600 ? w600 : w500;
    }

    private void font(int weight, float size, float track, float skew) {
        text.setTypeface(face(weight));
        text.setTextSize(size);
        text.setLetterSpacing(track);
        text.setTextSkewX(-skew);
        text.setShader(null);
    }

    /** A string's width at a weight and size, with its tracking. */
    public float width(String s, int weight, float size, float track) {
        if (s == null || s.isEmpty()) return 0f;
        font(weight, size, track, 0f);
        return text.measureText(s);
    }

    /** s cut with an ellipsis to fit maxw (all of it when it fits; "" when not even the ellipsis does). */
    public String fit(String s, int weight, float size, float track, float maxw) {
        if (s == null || s.isEmpty()) return "";
        if (width(s, weight, size, track) <= maxw) return s;
        String e = "…";
        for (int n = s.length() - 1; n > 0; n--) {
            String t = s.substring(0, n).trim() + e;
            if (width(t, weight, size, track) <= maxw) return t;
        }
        return width(e, weight, size, track) <= maxw ? e : "";
    }

    /** The size s fits maxw at, from size down to least (least when even that is too wide). */
    public float shrink(String s, int weight, float size, float least, float track, float maxw) {
        float z = size;
        while (z > least && width(s, weight, z, track) > maxw) z -= 0.5f;
        return Math.max(least, z);
    }

    /** Words at (x, y: their middle), anchored left (0), centre (1) or right (2); their width. cv null: measured only. */
    private float say(Canvas cv, float x, float y, String s, int weight, float size, int colour, int anchor, float track, float skew) {
        if (s == null || s.isEmpty()) return 0f;
        font(weight, size, track, skew);
        float w = text.measureText(s);
        if (cv == null) return w;
        text.getFontMetrics(fm);
        float base = y - (fm.ascent + fm.descent) / 2f;
        float left = anchor == 1 ? x - w / 2f : anchor == 2 ? x - w : x;
        text.setColor(colour);
        cv.drawText(s, left, base, text);
        return w;
    }

    private String T(Skin s, String w) {
        return s.upper ? up(w) : nz(w);
    }

    /** Pure: the words' ink on a colour: white, or the obsidian where white would not read. */
    static int inkOn(int c) {
        return BoardColours.contrast(WHITE, c) >= BoardColours.contrast(OBS, c) ? WHITE : OBS;
    }

    // ---- render -----------------------------------------------------------------------------------------------------------------

    /** The notification drawn for a picture frameW by frameH, in this look: its base and each page, ready to move. */
    public Frames render(Note n, Skin board, int frameW, int frameH) {
        Skin s = skinFor(board, n);
        Frames f = new Frames();
        f.note = n;
        float k = scale(frameW, frameH);
        Geo g = geo(s, n);
        // a VAR decision's explanation, wrapped whole once now (never per frame): the room it needs under the bar
        Why ex = n.why == null || n.why.trim().isEmpty() ? null : why(n.why.trim(), s, g);
        float tall = ex == null ? g.height : Math.max(g.height, ex.foot + PAD_B);
        int w = Math.max(1, Math.round(g.w * k)), h = Math.max(1, Math.round(tall * k));
        f.k = k;
        f.width = w;
        f.height = h;
        Lay l = new Lay();
        f.base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(f.base);
        cv.scale(k, k);
        base(cv, n, s, g, l);
        f.tab.set(l.tab.left * k, l.tab.top * k, l.tab.right * k, l.tab.bottom * k);
        f.bar.set(g.x0 * k, (s.card ? g.hy0 : g.y0) * k, g.x1 * k, g.sy1 * k);
        int pages = Math.max(1, n.pages.size()), steps = ex == null ? 0 : ex.steps;
        f.pages = new Bitmap[pages + steps];
        f.holds = new long[pages + steps];
        f.turns = new long[pages + steps];
        for (int i = 0; i < pages; i++) {
            f.holds[i] = pages == 1 ? HOLD_MS : PAGE_MS;
            f.turns[i] = i == 0 ? 0L : TURN_MS;
        }
        if (ex != null) explained(f, ex, s, g, k, pages);
        for (int i = 0; i < pages; i++) {
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.scale(k, k);
            Lay pl = new Lay();
            content(c, n, s, g, i, pl);
            if (i == 0 && n.page(0).scan) {
                f.scanning = true;
                f.scan.set(pl.detail.left * k, pl.detail.top * k, pl.detail.right * k, pl.detail.bottom * k);
            }
            f.pages[i] = b;
        }
        return f;
    }

    /** A VAR decision's explanation laid out: its words wrapped, its panel's sides and foot, its steps. */
    static final class Why {
        StaticLayout text;
        float x0, x1, tx0, top, foot, chipW;
        int steps, per;
    }

    /** The panel's sides for a look: the bar's width (inside a capsule's round ends). */
    private static float[] whySides(Skin s, Geo g) {
        float in = !s.card && s.shape == ROUND ? 26f : 0f;
        return new float[]{g.x0 + in, g.x1 - in - (!s.card && s.shape == SLANT ? g.s : 0f)};
    }

    /** The explanation wrapped (no ellipsis, every word) to the panel's width, a step of at most WHY_LINES lines, two if longer. */
    private Why why(String words, Skin s, Geo g) {
        Why y = new Why();
        float[] sides = whySides(s, g);
        y.x0 = sides[0];
        y.x1 = sides[1];
        y.tx0 = y.x0 + 22f;
        y.chipW = width("WHY", 800, 12.5f, 0.12f) + 14f;
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        tp.setTypeface(face(600));
        tp.setTextSize(WHY_PX);
        tp.setTextSkewX(-s.italic);
        tp.setColor(s.stripInk);
        int tw = Math.max(40, (int) Math.floor(y.x1 - 22f - y.tx0));
        y.text = StaticLayout.Builder.obtain(words, 0, words.length(), tp, tw)
                .setIncludePad(false)
                .setLineSpacing(WHY_LEAD, 1f)
                .setIndents(new int[]{Math.round(y.chipW + 10f), 0}, null)
                .build();
        int lines = Math.max(1, y.text.getLineCount());
        y.steps = lines <= WHY_LINES ? 1 : 2;
        y.per = (lines + y.steps - 1) / y.steps;
        float most = 0f;
        for (int j = 0; j < y.steps; j++) {
            int a = j * y.per, e = Math.min(lines, a + y.per);
            if (e > a) most = Math.max(most, y.text.getLineBottom(e - 1) - y.text.getLineTop(a));
        }
        y.top = g.y1 + WHY_PAD + (s.card ? 2f : 0f);
        y.foot = Math.max(g.sy1 + 4f, y.top + most + WHY_PAD);
        return y;
    }

    /** Its explanation drawn once: the panel (the strip's look, grown) and each step's lines; each step's time to read. */
    private void explained(Frames f, Why y, Skin s, Geo g, float k, int at) {
        f.explainAt = at;
        f.foot = g.y1 * k;
        f.panelFoot = y.foot * k;
        f.grow = Math.max(0f, (y.foot - g.sy1) * k);
        f.readMs = readMs(y.text.getText().toString());
        // -- the panel: the strip's colours and corners, the bar's width, its top tucked under the bar's foot
        f.panel = Bitmap.createBitmap(f.width, f.height, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(f.panel);
        cv.scale(k, k);
        float rad = s.card ? s.radius : s.stripShape == PILL ? 20f : s.stripShape == TAB ? 12f : Math.min(s.radius, 12f);
        Path pp = rrectEnds(new Path(), y.x0, s.card ? g.y1 : g.y1 - 14f, y.x1, y.foot, rad, false);
        shadow(cv, pp, 5, 10, s.shadow, s.light);
        vgrad(cv, pp, g.y1, y.foot, s.stripTop, s.stripFoot);
        if (s.chevrons && !s.light) chevrons(cv, pp, y.x0, g.y1, y.x1, y.foot);
        if (s.light && s.stripTop == KitBoards.SKY_WELL_TOP) {
            line.setColor(KitBoards.SKY_HAIRLINE);
            line.setStrokeWidth(1f);
            cv.drawPath(pp, line);
        }
        if (s.card) {
            fill.setShader(null);
            fill.setColor(s.light ? KitBoards.SKY_HAIRLINE : 0x5A000000);
            cv.drawRect(y.x0, g.y1, y.x1, g.y1 + 1.2f, fill);
        }
        // -- each step's lines (the first after a small "WHY" chip), and its share of the time to read
        StaticLayout t = y.text;
        int lines = Math.max(1, t.getLineCount()), all = Math.max(1, words(t.getText().toString()));
        f.why = new String[y.steps][];
        // the steps and their turns add up to the reading time exactly: each its words' share, the last what is left
        long avail = f.readMs - y.steps * EXPAND_MS, used = 0L;
        for (int j = 0; j < y.steps; j++) {
            int a = j * y.per, e = Math.min(lines, a + y.per);
            String[] said = new String[Math.max(0, e - a)];
            int ws = 0;
            for (int i = a; i < e; i++) {
                said[i - a] = t.getText().subSequence(t.getLineStart(i), t.getLineEnd(i)).toString().trim();
                ws += words(said[i - a]);
            }
            f.why[j] = said;
            Bitmap b = Bitmap.createBitmap(f.width, f.height, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.scale(k, k);
            if (e > a) {
                float top0 = t.getLineTop(a);
                c.save();
                c.translate(y.tx0, y.top - top0);
                c.clipRect(-4f, top0, t.getWidth() + 8f, t.getLineBottom(e - 1));
                t.draw(c);
                c.restore();
            }
            if (j == 0) {
                float base = y.top + t.getLineBaseline(0) - t.getLineTop(0), cy = base - WHY_PX * 0.36f;
                solid(c, rrect(path, y.tx0, cy - 10f, y.tx0 + y.chipW, cy + 10f, s.stripShape == PILL ? 10f : 4f), CYAN);
                say(c, y.tx0 + y.chipW / 2f, cy, "WHY", 800, 12.5f, OBS, 1, 0.12f, 0f);
            }
            f.pages[at + j] = b;
            f.turns[at + j] = EXPAND_MS;
            long hold = j == y.steps - 1 ? avail - used : Math.max(1_000L, Math.round((double) avail * ws / all));
            f.holds[at + j] = hold;
            used += hold;
        }
    }

    /** Where its words go for page i (design pixels), as drawn: for the tests. */
    public Lay lay(Note n, Skin board, int i) {
        Skin s = skinFor(board, n);
        Geo g = geo(s, n);
        Lay l = new Lay();
        base(null, n, s, g, l);
        Lay c = new Lay();
        content(null, n, s, g, i, c);
        c.tab.set(l.tab);
        c.compSaid = l.compSaid;
        c.room.set(g.x0, s.card ? g.hy0 : g.y0, g.x1, g.sy1);
        return c;
    }

    /**
     * Its moment: the base and page (prev's, under its turn) drawn at these parts' states (stage()), slid dy pixels; the
     * VAR scan's light at now. Only clips, alphas and translations.
     */
    public static void draw(Canvas cv, Frames f, Frames prev, int page, float turn, float[] st, float dy, Paint p, long now) {
        if (f == null || f.base == null || f.base.isRecycled()) return;
        int saved = cv.save();
        cv.translate(0, dy);
        float cx = f.width / 2f, half = f.width / 2f + 4f;
        float bar = st[S_BAR], tab = st[S_TAB], words = st[S_WORDS];
        p.setAlpha(255);
        if (bar > 0f) {
            cv.save();
            cv.clipRect(cx - half * bar, 0, cx + half * bar, f.height);
            cv.drawBitmap(f.base, 0, 0, p);
            cv.restore();
        }
        if (tab > 0f && bar < 1f && !f.tab.isEmpty()) {
            // the tab wiping in on its own, the bar not yet open under it
            cv.save();
            cv.clipRect(f.tab.left - 8 * f.k, 0, f.tab.left - 8 * f.k + (f.tab.width() + 16 * f.k) * tab, f.tab.bottom - 6 * f.k);
            if (bar > 0f) cv.clipOutRect(cx - half * bar, 0, cx + half * bar, f.height);
            cv.drawBitmap(f.base, 0, 0, p);
            cv.restore();
        }
        // a VAR decision's explanation: its strip opening down into the panel (EXPAND_MS), then held open until it goes
        boolean ex = f.explainAt > 0 && page >= f.explainAt && f.panel != null && !f.panel.isRecycled() && page < f.pages.length;
        float open = !ex ? 0f : page == f.explainAt && turn < 1f ? smooth(turn) : 1f;
        if (ex && bar > 0f) {
            cv.save();
            cv.clipRect(cx - half * bar, f.foot, cx + half * bar, f.height);
            cv.translate(0, -(1f - open) * f.grow);
            p.setAlpha(Math.round(255 * Math.min(1f, open * 2f)));
            cv.drawBitmap(f.panel, 0, 0, p);
            cv.restore();
            p.setAlpha(255);
        }
        if (words > 0f && bar > 0f && ex) {
            // the bar's words stay as they are; under it the strip's words cross over to the explanation, inside the panel
            cv.save();
            cv.translate(0, st[S_RISE] * f.k);
            Bitmap head = f.pages[f.explainAt - 1], now0 = f.pages[page], was = turn < 1f ? f.pages[page - 1] : null;
            if (head != null && !head.isRecycled()) {
                cv.save();
                cv.clipRect(0, 0, f.width, f.foot);
                p.setAlpha(Math.round(255 * words));
                cv.drawBitmap(head, 0, 0, p);
                cv.restore();
            }
            cv.clipRect(0, f.foot, f.width, f.panelFoot - (1f - open) * f.grow);
            if (was != null && !was.isRecycled()) {
                p.setAlpha(Math.round(255 * words * (1f - turn)));
                cv.drawBitmap(was, 0, 0, p);
            }
            if (now0 != null && !now0.isRecycled()) {
                p.setAlpha(Math.round(255 * words * (was != null ? turn : 1f)));
                cv.drawBitmap(now0, 0, 0, p);
            }
            cv.restore();
            p.setAlpha(255);
        } else if (words > 0f && bar > 0f) {
            cv.save();
            cv.translate(0, st[S_RISE] * f.k);
            Bitmap now0 = f.pages.length == 0 ? null : f.pages[Math.max(0, Math.min(f.pages.length - 1, page))];
            Bitmap was = null;
            if (turn < 1f) {
                if (prev != null && prev.pages.length > 0) was = prev.pages[0];
                else if (page > 0 && page - 1 < f.pages.length) was = f.pages[page - 1];
            }
            if (was != null && !was.isRecycled()) {
                p.setAlpha(Math.round(255 * words * (1f - turn)));
                cv.drawBitmap(was, 0, 0, p);
            }
            if (now0 != null && !now0.isRecycled()) {
                p.setAlpha(Math.round(255 * words * (was != null ? turn : 1f)));
                cv.drawBitmap(now0, 0, 0, p);
            }
            cv.restore();
            p.setAlpha(255);
            // the VAR check's scan: a light along its track while it checks
            if (f.scanning && page == 0 && !f.scan.isEmpty() && turn >= 1f) {
                float at = (now % 1600L) / 1600f, lw = f.scan.width() * 0.3f;
                float x = f.scan.left - lw + (f.scan.width() + lw) * at;
                cv.save();
                cv.clipRect(f.scan);
                p.setColorFilter(null);
                int was0 = p.getColor();
                p.setColor(CYAN);
                p.setAlpha(Math.round(220 * words));
                f.light.set(x, f.scan.top, x + lw, f.scan.bottom);
                cv.drawRoundRect(f.light, f.scan.height() / 2f, f.scan.height() / 2f, p);
                p.setColor(was0);
                p.setAlpha(255);
                cv.restore();
            }
        }
        cv.restoreToCount(saved);
    }

    // ---- the shapes ---------------------------------------------------------------------------------------------------------

    private void vgrad(Canvas cv, Path p, float t, float b, int top, int foot) {
        if (top == foot) {
            fill.setShader(null);
            fill.setColor(top);
        } else {
            fill.setColor(0xFF000000);
            fill.setShader(new LinearGradient(0, t, 0, b, top, foot, Shader.TileMode.CLAMP));
        }
        cv.drawPath(p, fill);
        fill.setShader(null);
    }

    private void solid(Canvas cv, Path p, int c) {
        fill.setShader(null);
        fill.setColor(c);
        cv.drawPath(p, fill);
    }

    private Path rect(Path p, float l, float t, float rr, float b) {
        p.reset();
        p.addRect(l, t, rr, b, Path.Direction.CW);
        return p;
    }

    private Path rrect(Path p, float l, float t, float rr, float b, float rad) {
        p.reset();
        r.set(l, t, rr, b);
        p.addRoundRect(r, rad, rad, Path.Direction.CW);
        return p;
    }

    /** A box with only its top (or only its bottom) corners round. */
    private Path rrectEnds(Path p, float l, float t, float rr, float b, float rad, boolean top) {
        p.reset();
        r.set(l, t, rr, b);
        float[] c = top ? new float[]{rad, rad, rad, rad, 0, 0, 0, 0} : new float[]{0, 0, 0, 0, rad, rad, rad, rad};
        p.addRoundRect(r, c, Path.Direction.CW);
        return p;
    }

    /** A band of the bar from a to b (its foot's x), y0 to y1: leaning for a slanted bar. */
    private Path band(Path p, Geo g, float a, float b, float y0, float y1) {
        p.reset();
        if (g.s != 0f) {
            float k = g.s / (g.y1 - g.y0);
            p.moveTo(a + (g.y1 - y0) * k, y0);
            p.lineTo(b + (g.y1 - y0) * k, y0);
            p.lineTo(b + (g.y1 - y1) * k, y1);
            p.lineTo(a + (g.y1 - y1) * k, y1);
            p.close();
        } else {
            p.addRect(a, y0, b, y1, Path.Direction.CW);
        }
        return p;
    }

    private Path outer(Path p, Skin s, Geo g) {
        if (s.card) return rrect(p, g.x0, g.hy0, g.x1, g.sy1, s.radius);
        switch (s.shape) {
            case SLANT: return band(p, g, g.x0, g.x1 - g.s, g.y0, g.y1);
            case ROUND: return rrect(p, g.x0, g.y0, g.x1, g.y1, g.h / 2f);
            case TILES: return rect(p, g.p1 - 30, g.y0 + 0.07f * g.h, g.e0 + 30, g.y1 - 0.03f * g.h);
            default: return rrect(p, g.x0, g.y0, g.x1, g.y1, s.radius);
        }
    }

    private void shadow(Canvas cv, Path p, float dy, float blur, int a, boolean light) {
        fill.setShader(null);
        fill.setColor(light ? 0xFF080E24 : 0xFF000000);
        fill.setAlpha(Math.max(0, Math.min(255, a)));
        fill.setMaskFilter(new BlurMaskFilter(Math.max(1f, blur), BlurMaskFilter.Blur.NORMAL));
        cv.save();
        cv.translate(0, dy);
        cv.drawPath(p, fill);
        cv.restore();
        fill.setMaskFilter(null);
        fill.setAlpha(255);
    }

    private void gloss(Canvas cv, Path p, float top, float bottom, float a) {
        if (a <= 0f) return;
        cv.save();
        cv.clipPath(p);
        fill.setColor(0xFF000000);
        fill.setShader(new LinearGradient(0, top, 0, top + (bottom - top) * 0.5f, BoardColours.withAlpha(WHITE, Math.round(255 * a)),
                0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawRect(-1000, top, 4000, bottom, fill);
        fill.setShader(null);
        fill.setColor(BoardColours.withAlpha(WHITE, Math.round(255 * Math.min(1f, a * 2.2f))));
        cv.drawRect(-1000, top, 4000, top + 1.2f, fill);
        cv.restore();
    }

    /**
     * The stacked boards' look (StackedLooks.Pop) for the lower third: their dark opaque ground, the header's colour on the
     * tab (the Premier League's Sky blue), the kits at the end, their corners and their gloss.
     */
    private static void stacked(Skin s, int[] f, StackedLooks.Pop p, int head) {
        s.key = p.key;
        s.name = p.name;
        s.radius = p.radius;
        s.groundTop = BoardColours.mix(p.top, head, 0.08f);
        s.groundFoot = p.foot;
        fall(f, head, p.gloss > 0f ? 0.08f : 0f, p.gloss > 0f ? 0.14f : 0f);
        s.tabTop = f[0];
        s.tabFoot = f[1];
        s.stripTop = BoardColours.mix(p.top, head, 0.16f);
        s.stripFoot = p.foot;
        s.stripMuted = p.dim;
        s.muted = p.dim;
        s.upper = true;
        s.kitbar = 8f;
        s.well = p.foot;
        s.gloss = p.gloss;
        s.endKit = true;
    }

    /**
     * Holographic Cyber Glass's finish over a shape: fine dark scanlines (about 7 %), a prismatic sheen inside its rim, a soft
     * cyan glow and a crisp iridescent silver-cyan bevel on its edge.
     */
    private void holo(Canvas cv, Path p, float x0, float y0, float x1, float y1) {
        cv.save();
        cv.clipPath(p);
        fill.setShader(null);
        fill.setColor(0x12000000);
        for (float y = y0; y < y1; y += 3f) cv.drawRect(x0 - 40, y, x1 + 40, y + 1.2f, fill);
        line.setColor(0xFFFFFFFF);
        line.setShader(new LinearGradient(x0, y0, x1, y1, new int[]{0x5532E6FF, 0x55A46BFF, 0x55E9EEF6, 0x5532E6FF}, null, Shader.TileMode.CLAMP));
        line.setStrokeWidth(5f);
        cv.drawPath(p, line);
        cv.restore();
        line.setShader(null);
        line.setColor(0x2E66E8FF);
        line.setStrokeWidth(4.5f);
        cv.drawPath(p, line);
        line.setColor(0xFFFFFFFF);
        line.setShader(new LinearGradient(x0, y0, x1, y1, new int[]{0xF0DDF8FF, 0xF07FE7FF, 0xF0CDBEFF, 0xF0F1F4FA, 0xF0A9F0FF}, null,
                Shader.TileMode.CLAMP));
        line.setStrokeWidth(1.4f);
        cv.drawPath(p, line);
        line.setShader(null);
    }

    /** The Sky boards' faint sweep of '>' chevrons over their blue. */
    private void chevrons(Canvas cv, Path shape, float x0, float y0, float x1, float y1) {
        cv.save();
        cv.clipPath(shape);
        float h = y1 - y0, x = x0 - h * 0.3f;
        float[] widths = {0.62f, 0.34f, 0.9f, 0.24f, 0.44f, 0.7f, 0.76f, 0.4f};
        int i = 0;
        fill.setShader(null);
        fill.setColor(0x1EFFFFFF);
        while (x < x1) {
            float u = Math.max(h, 60f), w = widths[i % 8] * u * 0.5f;
            path2.reset();
            path2.moveTo(x, y0);
            path2.lineTo(x + w, y0);
            path2.lineTo(x + w + h * 0.45f, y0 + h / 2);
            path2.lineTo(x + w, y1);
            path2.lineTo(x, y1);
            path2.lineTo(x + h * 0.45f, y0 + h / 2);
            path2.close();
            cv.drawPath(path2, fill);
            x += w + widths[(i + 1) % 8] * u * 1.3f;
            i += 2;
        }
        cv.restore();
    }

    /** The kit and crest the end segment wears: the player's side's; a team notification's the away side's. */
    private static int endSide(Note n) {
        return n.team() ? 2 : n.side == 0 ? 1 : n.side;
    }

    /** The side whose kit the panel and the accent wear: the player's; the home side's for a team notification. */
    private static int panelSide(Note n) {
        return n.team() || n.side == 0 ? 1 : n.side;
    }

    /** The base: the strip, the bar and its panels, the accent line, the tab or header (with the label and minute). */
    private void base(Canvas cv, Note n, Skin s, Geo g, Lay l) {
        Match m = n.match;
        TilesBoard.Kit kit = m.kit(panelSide(n)), endKit = m.kit(endSide(n));
        int acc = accent(kit, s.groundMid());
        Path ot = outer(new Path(), s, g);
        // -- the strip, under the bar
        Path st = null;
        if (!s.card) {
            float sh = g.sy1 - g.sy0;
            switch (s.stripShape) {
                case PILL:
                    st = rrect(new Path(), g.sx0, g.sy0, g.sx1, g.sy1, sh / 2f);
                    break;
                case SLANT_STRIP: {
                    float k = g.s / g.h;
                    st = new Path();
                    st.moveTo(g.sx0 + sh * k, g.sy0 - 6);
                    st.lineTo(g.sx1 + sh * k, g.sy0 - 6);
                    st.lineTo(g.sx1, g.sy1);
                    st.lineTo(g.sx0, g.sy1);
                    st.close();
                    break;
                }
                case TAB:
                    st = rrectEnds(new Path(), g.sx0, g.sy0 - 14, g.sx1, g.sy1, 12, false);
                    break;
                default:
                    st = rrectEnds(new Path(), g.sx0, g.sy0 - 14, g.sx1, g.sy1, Math.min(s.radius, 12f), false);
            }
            l.strip.set(g.sx0, g.sy0, g.sx1, g.sy1);
            if (cv != null) {
                shadow(cv, st, 5, 10, s.shadow, s.light);
                vgrad(cv, st, g.sy0, g.sy1, s.stripTop, s.stripFoot);
                if (s.chevrons && !s.light) chevrons(cv, st, g.sx0, g.sy0, g.sx1, g.sy1);
                if (s.light && s.stripTop == KitBoards.SKY_WELL_TOP) {
                    line.setColor(KitBoards.SKY_HAIRLINE);
                    line.setStrokeWidth(1f);
                    cv.drawPath(st, line);
                }
            }
        } else {
            l.strip.set(g.x0, g.sy0, g.x1, g.sy1);
        }
        // -- the bar
        if (cv != null) {
            shadow(cv, ot, 7, 14, s.shadow, s.light);
            if (s.shape == TILES) {
                Path panel = ot;
                vgrad(cv, panel, g.y0, g.y1, s.groundTop, s.groundFoot);
                fill.setColor(acc);
                cv.save();
                cv.clipPath(panel);
                RectF b = new RectF();
                panel.computeBounds(b, true);
                cv.drawRect(g.p1, b.top, g.e0, b.top + 4, fill);
                cv.restore();
                gloss(cv, panel, b.top, b.bottom, s.gloss);
                Path t1 = rrect(new Path(), g.x0, g.y0, g.p1, g.y1, s.radius), t2 = rrect(new Path(), g.e0, g.y0, g.x1, g.y1, s.radius);
                for (Object[] tt : new Object[][]{{t1, kit}, {t2, endKit}}) {
                    Path t = (Path) tt[0];
                    TilesBoard.Kit kk = (TilesBoard.Kit) tt[1];
                    shadow(cv, t, 5, 9, 120, false);
                    vgrad(cv, t, g.y0, g.y1, CompBug.lighter(0xFF000000 | kk.body, 0.1f), CompBug.darker(0xFF000000 | kk.body, 0.3f));
                    gloss(cv, t, g.y0, g.y1, 0.16f);
                }
            } else {
                cv.save();
                cv.clipPath(ot);
                segments(cv, n, s, g, kit, endKit, acc);
                cv.restore();
                if (s.shape == ROUND && !s.cells) {
                    // Team Capsule: the centre over the wings, its sides bulging into them
                    float b = g.h * 0.1f;
                    Path cen = new Path();
                    cen.moveTo(g.p1, g.y0);
                    cen.lineTo(g.e0, g.y0);
                    cen.quadTo(g.e0 + 2 * b, g.mid, g.e0, g.y1);
                    cen.lineTo(g.p1, g.y1);
                    cen.quadTo(g.p1 - 2 * b, g.mid, g.p1, g.y0);
                    cen.close();
                    fill.setShader(null);
                    fill.setColor(0x32000000);
                    cv.save();
                    cv.translate(-3, 0);
                    cv.drawPath(cen, fill);
                    cv.translate(6, 0);
                    cv.drawPath(cen, fill);
                    cv.restore();
                    vgrad(cv, cen, g.y0, g.y1, s.groundTop, s.groundFoot);
                    cv.save();
                    cv.clipPath(cen);
                    fill.setColor(acc);
                    cv.drawRect(g.p1 - 20, g.y0, g.e0 + 20, g.y0 + 4, fill);
                    cv.restore();
                }
                gloss(cv, ot, s.card ? g.hy0 : g.y0, g.y1, s.gloss);
                line.setStrokeWidth(1f);
                line.setColor(s.light ? 0x280A1432 : 0x1AFFFFFF);
                cv.drawPath(ot, line);
                if (s.holo) holo(cv, ot, g.x0, s.card ? g.hy0 : g.y0, g.x1, g.y1);
            }
        }
        // -- the tab or the header: the competition's icon, the label, (the header) the minute and the score
        String lab = n.label;
        float chipF = 15.5f, chipW = width(lab, 800, chipF, 0.1f) + 22f;
        // its chip in the kind's colour; a substitution's in the board's own (the board has no green of its own)
        int[] sl = SUB.equals(n.kind) ? subLook(s, n) : null;
        int chipC = sl != null ? sl[SL_CHIP] : n.colour, chipInk = sl != null ? sl[SL_CHIP_INK] : inkOn(n.colour);
        if (s.card) {
            float ty = (g.hy0 + g.hy1) / 2f, ix = g.p1 + 26f;
            l.tab.set(g.x0, g.hy0, g.x1, g.hy1);
            if (cv != null) compIcon(cv, n, ix, ty, 11f, WHITE);
            float cx = ix + 22f;
            if (cv != null) {
                solid(cv, rrect(path, cx, ty - 11.5f, cx + chipW, ty + 11.5f, 5f), chipC);
                say(cv, cx + 11f, ty, lab, 800, chipF, chipInk, 0, 0.1f, 0f);
            }
            float mw = say(cv, g.x1 - 22f, ty, n.minute, 800, 19f, WHITE, 2, 0f, 0f);
            float end = g.x1 - 22f - mw - (mw > 0 ? 16f : 0f);
            if (!n.team() && n.scoreHome >= 0 && n.scoreAway >= 0) {
                String sc = up(m.code(1)) + "  " + n.scoreHome + " – " + n.scoreAway + "  " + up(m.code(2));
                float room = g.x1 - 22f - mw - 16f - (cx + chipW + 16f);
                float sw = width(sc, 700, 15f, 0.04f);
                if (sw <= room) {
                    say(cv, end, ty, sc, 700, 15f, 0xC8FFFFFF, 2, 0.04f, 0f);
                    end -= sw + 16f;
                }
            }
            // another game's competition, by name, after the label
            String cw = n.own ? "" : fit(compWords(n.compName), 700, 14f, 0.04f, end - (cx + chipW + 12f));
            say(cv, cx + chipW + 12f, ty, cw, 700, 14f, 0xDCFFFFFF, 0, 0.04f, 0f);
            l.compSaid = cw;
        } else {
            float tx0 = s.shape == ROUND ? g.p1 + 4f : g.p1 + (g.s != 0f ? g.s * (TAB_H + 4f) / g.h : 0f) + 6f;
            // another game's competition, by name, after the label: the tab no further than the end segment
            String cw = n.own ? "" : compWords(n.compName);
            float most = g.e0 - 8f - (tx0 + 26f + 24f + chipW + 18f + 10f);
            cw = fit(cw, 700, 14f, 0.04f, Math.max(0f, most));
            float cwW = width(cw, 700, 14f, 0.04f);
            l.compSaid = cw;
            float twid = 26f + 24f + chipW + 18f + (cwW > 0f ? cwW + 10f : 0f), ty0 = g.y0 - TAB_H, ty1 = g.y0 + 6f;
            Path tab;
            if (g.s != 0f) {
                float k = g.s / g.h;
                tab = new Path();
                tab.moveTo(tx0 + (ty1 - ty0) * k, ty0);
                tab.lineTo(tx0 + twid + (ty1 - ty0) * k, ty0);
                tab.lineTo(tx0 + twid, ty1);
                tab.lineTo(tx0, ty1);
                tab.close();
            } else {
                tab = rrectEnds(new Path(), tx0, ty0, tx0 + twid, ty1, s.shape == ROUND ? 14f : Math.min(8f, Math.max(3f, s.radius)), true);
            }
            l.tab.set(tx0, ty0, tx0 + twid + (g.s != 0f ? g.s * (TAB_H + 6f) / g.h : 0f), ty1);
            float ty = ty0 + (TAB_H - 2f) / 2f + 1f, ix = tx0 + (g.s != 0f ? g.s * 0.55f : 0f) + 22f, cx = ix + 20f;
            if (cv != null) {
                // drawn under the bar's top edge: the bar painted after would cover it, so the tab goes over the bar here
                shadow(cv, tab, 2, 6, 90, false);
                vgrad(cv, tab, ty0, ty1, s.tabTop, s.tabFoot);
                if (s.chevrons) chevrons(cv, tab, tx0, ty0, tx0 + twid + 20, ty1);
                gloss(cv, tab, ty0, ty1, 0.1f);
                int tabInk = inkOn(BoardColours.mix(s.tabTop, s.tabFoot, 0.5f));
                compIcon(cv, n, ix, ty, 10.5f, tabInk);
                Path chip;
                if (g.s != 0f) {
                    float k = g.s / g.h;
                    chip = new Path();
                    chip.moveTo(cx + 22 * k, ty - 11);
                    chip.lineTo(cx + chipW + 22 * k, ty - 11);
                    chip.lineTo(cx + chipW, ty + 11);
                    chip.lineTo(cx, ty + 11);
                    chip.close();
                } else {
                    chip = rrect(new Path(), cx, ty - 11, cx + chipW, ty + 11, s.shape == ROUND ? 11f : 4f);
                }
                solid(cv, chip, chipC);
                say(cv, cx + 11f + (g.s != 0f ? 4f : 0f), ty, lab, 800, chipF, chipInk, 0, 0.1f, 0f);
                say(cv, cx + chipW + 10f + (g.s != 0f ? 4f : 0f), ty, cw, 700, 14f, BoardColours.withAlpha(tabInk, 225), 0, 0.04f, 0f);
            }
        }
    }

    /** The bar's inside: its ground, the card's header and footer rows, the kit panel, the end, the kit bar, the accent line. */
    private void segments(Canvas cv, Note n, Skin s, Geo g, TilesBoard.Kit kit, TilesBoard.Kit endKit, int acc) {
        vgrad(cv, rect(path, g.x0 - 40, g.top - 2, g.x1 + 40, g.sy1 + 2), g.top, g.sy1, s.groundTop, s.groundFoot);
        if (s.card) {
            Path hd = rect(new Path(), g.x0, g.hy0, g.x1, g.hy1);
            vgrad(cv, hd, g.hy0, g.hy1, s.tabTop, s.tabFoot);
            if (s.chevrons) chevrons(cv, hd, g.x0, g.hy0, g.x1, g.hy1);
            fill.setShader(null);
            fill.setColor(s.light ? 0x28000000 : 0x46000000);
            cv.drawRect(g.x0, g.hy1 - 1.2f, g.x1, g.hy1, fill);
            Path fr = rect(new Path(), g.x0, g.sy0, g.x1, g.sy1);
            vgrad(cv, fr, g.sy0, g.sy1, s.stripTop, s.stripFoot);
            fill.setColor(s.light ? KitBoards.SKY_HAIRLINE : 0x5A000000);
            cv.drawRect(g.x0, g.sy0, g.x1, g.sy0 + 1.2f, fill);
        }
        // the photo panel in the kit, its light from the upper left
        float py0 = s.card ? g.hy0 : g.y0;
        Path pan = band(new Path(), g, g.x0 - 40, g.p1, py0, g.y1);
        int body = 0xFF000000 | kit.body;
        vgrad(cv, pan, py0, g.y1, CompBug.darker(body, 0.05f), CompBug.darker(body, 0.5f));
        fill.setColor(0xFF000000);
        fill.setShader(new LinearGradient(g.x0, 0, g.p1, 0, new int[]{0x1E000000, 0x00FFFFFF, 0x3C000000}, null, Shader.TileMode.CLAMP));
        cv.drawPath(pan, fill);
        fill.setShader(null);
        // the end segment: the look's own colour, or the kit
        Path es = band(new Path(), g, g.e0, g.x1 + 40, g.y0, g.y1);
        int eb = 0xFF000000 | endKit.body;
        boolean kitEnd = s.endKit || n.team() && (s.shape == ROUND || s.shape == SLANT);
        if (kitEnd) vgrad(cv, es, g.y0, g.y1, CompBug.lighter(eb, 0.1f), CompBug.darker(eb, 0.3f));
        else vgrad(cv, es, g.y0, g.y1, s.endTop, s.endFoot);
        if (s.chevrons && !s.card) chevrons(cv, es, g.e0, g.y0, g.x1, g.y1);
        if (s.cells) {
            fill.setShader(null);
            fill.setColor(0x32FFFFFF);
            cv.drawRect(g.e0, g.y0, g.e0 + 1.2f, g.y1, fill);
        }
        fill.setShader(null);
        if (s.seam) {
            fill.setColor(KitBoards.SEAM);
            cv.drawRect(g.e0 - s.kitbar - 6, g.y0, g.e0 - s.kitbar, g.y1, fill);
            fill.setColor(0x14FFFFFF);
            cv.drawRect(g.e0 - s.kitbar - 6, g.y0, g.e0 - s.kitbar - 5, g.y1, fill);
        }
        if (s.kitbar > 0f) {
            fill.setColor(eb);
            cv.drawPath(band(path, g, g.e0 - s.kitbar, g.e0, s.card ? g.hy1 : g.y0, g.y1), fill);
        }
        if (s.light && !s.chevrons) {
            fill.setColor(0x1E0A1432);
            cv.drawRect(g.p1, g.y1 - 1, g.e0, g.y1, fill);
        }
        // the accent line along the bar's top, in the kit's main colour
        fill.setColor(acc);
        if (s.card) cv.drawRect(g.p1, g.y0, g.e0 - s.kitbar, g.y0 + 3, fill);
        else cv.drawPath(band(path, g, g.p1, g.e0 - s.kitbar, g.y0, g.y0 + 4), fill);
    }

    // ---- a page's words and photos ------------------------------------------------------------------------------------------

    private void content(Canvas cv, Note n, Skin s, Geo g, int i, Lay l) {
        Match m = n.match;
        Page p = n.page(i);
        // another game's: the side it is about (else the away side) at the end, the other side's crest in the panel
        int es = n.other ? (n.side != 0 ? n.side : 2) : endSide(n);
        // -- the photo panel: the player (both for a substitution), his crest with no photo; the home crest for a team's
        float pyb = g.y1;
        Path clip = new Path();
        if (s.shape == ROUND || s.shape == RIBBON) {
            Path a = rrect(new Path(), g.x0, g.top, g.p1 + 40, pyb, s.shape == ROUND ? g.h / 2f : s.radius);
            a.op(rect(new Path(), g.x0, g.top, g.p1, pyb), Path.Op.INTERSECT);
            clip.set(a);
        } else if (s.shape == TILES) {
            rrect(clip, g.x0, g.y0, g.p1, g.y1, s.radius);
        } else if (s.card) {
            Path a = rrect(new Path(), g.x0, g.hy0, g.p1 + 30, g.sy1, s.radius);
            a.op(rect(new Path(), g.x0, g.hy0, g.p1, g.y1), Path.Op.INTERSECT);
            clip.set(a);
        } else {
            band(clip, g, g.x0 - 40, g.p1, g.top, pyb);
            Path inBar = outer(new Path(), s, g);
            clip.op(inBar, Path.Op.INTERSECT);
        }
        clip.op(rect(new Path(), g.x0 + 6, 0, g.p1 - 2 + (g.s != 0f ? g.s : 0f), g.top + 2), Path.Op.UNION);
        float photoTop = 4f, foot = pyb;
        if (cv != null) {
            if (n.team()) {
                club(cv, n, m.homeCrest, 1, g.pcx, (g.top + pyb) / 2f, Math.min(74f, (pyb - g.top) * 0.72f));
            } else if (p.who != null && SUB.equals(n.kind) && p.second != null) {
                cv.save();
                cv.clipPath(clip);
                photo(cv, p.second, n, g.pcx + 52, foot, (foot - photoTop) * 0.86f, true);
                photo(cv, p.who, n, g.pcx - 34, foot, foot - photoTop, false);
                cv.restore();
            } else if (p.who != null && p.who.photo != null) {
                cv.save();
                cv.clipPath(clip);
                photo(cv, p.who, n, g.pcx, foot, foot - photoTop, false);
                cv.restore();
            } else if (!n.own && n.crestA != null && n.side == 0) {
                crest(cv, n.crestA, m.kit(1), g.pcx, (g.top + pyb) / 2f + 2, Math.min(76f, (pyb - g.top) * 0.72f));
            } else {
                int side = p.who != null ? (p.who.side == 0 ? panelSide(n) : p.who.side) : n.other ? 3 - es : panelSide(n);
                Bitmap c = n.own ? m.crest(side) : side == 2 ? n.crestB : n.crestA;
                club(cv, n, c, side, g.pcx, (g.top + pyb) / 2f + 2, Math.min(76f, (pyb - g.top) * 0.72f));
            }
        }
        // -- the end segment: the club's crest (the away crest for a team notification), its name under it
        float ecx = (g.e0 + g.x1 - g.s) / 2f + g.s / 2f + (s.shape == ROUND ? -8f : 0f) + (s.radius > 20f ? -4f : 0f);
        l.end.set(g.e0, g.y0, g.x1, g.y1);
        Bitmap endCrest = n.own || n.other ? m.crest(es) : n.side == 1 ? n.crestA : n.crestB != null ? n.crestB : n.crestA;
        if (cv != null) club(cv, n, endCrest, es, ecx, g.mid - (n.team() ? 0f : 9f), n.team() ? 56f : 48f);
        if (!n.team()) {
            boolean darkEnd = s.endKit || !s.light || s.chevrons || s.endTop == 0xFF283BC4;
            int eink = darkEnd ? 0xDCFFFFFF : BoardColours.withAlpha(s.ink, 220);
            String club = n.own || n.other ? m.name(es) : "";
            say(cv, ecx, g.y1 - 15f, fit(up(club), 700, 13f, 0.1f, g.x1 - g.e0 - 14f), 700, 13f, eink, 1, 0.1f, 0f);
        }
        // -- the words
        if (n.team()) teamWords(cv, n, s, g, l);
        else if (SUB.equals(n.kind) && p.who != null) subWords(cv, n, p, s, g, l);
        else if (p.who != null && !p.who.last.isEmpty() && p.big.isEmpty()) playerWords(cv, n, p, s, g, l);
        else bigWords(cv, n, p, s, g, l);
        stripWords(cv, n, p, s, g, l);
    }

    /** A player's photo standing in the panel, its foot on the bar's foot, about tall high (narrow enough to keep to the panel). */
    private void photo(Canvas cv, Person who, Note n, float cx, float foot, float tall, boolean dim) {
        if (who == null) return;
        Bitmap b = who.photo;
        if (b == null || b.isRecycled() || b.getWidth() <= 0 || b.getHeight() <= 0) {
            crest(cv, n.match.crest(who.side == 0 ? panelSide(n) : who.side), n.match.kit(who.side == 0 ? panelSide(n) : who.side), cx, foot - tall * 0.42f, tall * 0.52f);
            return;
        }
        float h = tall, w = h * b.getWidth() / b.getHeight();
        float most = PW * 1.25f;
        if (w > most) {
            w = most;
            h = w * b.getHeight() / b.getWidth();
        }
        r.set(cx - w / 2f, foot - h, cx + w / 2f, foot);
        image.setColorFilter(dim ? new LightingColorFilter(0xFFB4B4B4, 0) : null);
        image.setAlpha(255);
        cv.drawBitmap(b, null, r, image);
        image.setColorFilter(null);
    }

    /**
     * A side's crest in a note at cx, cy, size high: another game's with no crest (not in yet, or none) a roundel in its
     * colour with its code; the board's own a stand-in shield (crest).
     */
    private void club(Canvas cv, Note n, Bitmap b, int side, float cx, float cy, float size) {
        TilesBoard.Kit kit = n.match.kit(side);
        String code = n.other ? n.match.code(side) : "";
        if (b != null || code.isEmpty()) {
            crest(cv, b, kit, cx, cy, size);
            return;
        }
        int body = 0xFF000000 | kit.body;
        float rad = size * 0.46f;
        fill.setShader(null);
        fill.setColor(body);
        cv.drawCircle(cx, cy, rad, fill);
        line.setColor(0x66FFFFFF);
        line.setStrokeWidth(Math.max(1f, size * 0.04f));
        cv.drawCircle(cx, cy, rad, line);
        String letters = code.length() > 3 ? code.substring(0, 3) : code;
        say(cv, cx, cy, up(letters), 800, rad * (letters.length() <= 2 ? 0.9f : 0.66f), inkOn(body), 1, 0f, 0f);
    }

    /** The competition's icon in the tab: its logo, or with none another game's competition's letters in a ring. */
    private void compIcon(Canvas cv, Note n, float cx, float cy, float size, int ink) {
        Bitmap b = n.match.compIcon;
        if (b != null || n.own || n.compName.isEmpty() && n.compSlug.isEmpty()) {
            icon(cv, b, cx, cy, size);
            return;
        }
        CompIcons.drawMonogram(cv, CompIcons.monogram(n.compSlug, n.compName), cx, cy, size * 2f, ink, 1f, 0);
    }

    /** A crest (a stand-in shield in the kit's colours where there is none) centred at cx, cy, size high. */
    private void crest(Canvas cv, Bitmap b, TilesBoard.Kit kit, float cx, float cy, float size) {
        if (cv == null) return;
        if (b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0) {
            float w = size, h = size;
            if (b.getWidth() > b.getHeight()) h = size * b.getHeight() / b.getWidth();
            else w = size * b.getWidth() / b.getHeight();
            r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
            image.setColorFilter(null);
            image.setAlpha(255);
            cv.drawBitmap(b, null, r, image);
            return;
        }
        int body = 0xFF000000 | (kit == null ? 0x2A3350 : kit.body), second = 0xFF000000 | (kit == null ? 0xFFFFFF : kit.second);
        if (second == body) second = TilesBoard.light(body) ? 0xFF151515 : 0xFFF4F5FA;
        float w = size * 0.8f, t = cy - size / 2f, l = cx - w / 2f, rr = cx + w / 2f, bt = cy + size / 2f;
        path2.reset();
        path2.moveTo(l, t);
        path2.lineTo(rr, t);
        path2.lineTo(rr, t + size * 0.48f);
        path2.quadTo(rr, t + size * 0.82f, cx, bt);
        path2.quadTo(l, t + size * 0.82f, l, t + size * 0.48f);
        path2.close();
        solid(cv, path2, second);
        cv.save();
        cv.clipPath(path2);
        fill.setColor(body);
        float sw = w / 5f;
        for (int i = 0; i < 5; i += 2) cv.drawRect(l + i * sw + sw * 0.15f, t, l + (i + 1) * sw - sw * 0.15f, bt, fill);
        cv.restore();
        line.setColor(0x66000000);
        line.setStrokeWidth(1.2f);
        cv.drawPath(path2, line);
    }

    /** The competition's icon in a box size*2 wide at cx, cy (none: nothing). */
    private void icon(Canvas cv, Bitmap b, float cx, float cy, float size) {
        if (cv == null || b == null || b.isRecycled() || b.getWidth() <= 0 || b.getHeight() <= 0) return;
        float w = size * 2f, h = size * 2f;
        if (b.getWidth() > b.getHeight()) h = w * b.getHeight() / b.getWidth();
        else w = h * b.getWidth() / b.getHeight();
        r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        image.setColorFilter(null);
        cv.drawBitmap(b, null, r, image);
    }

    /** A small round photo (his crest without one), r round, a white ring. */
    private void roundel(Canvas cv, Person who, Note n, float cx, float cy, float rad) {
        if (cv == null || who == null) return;
        int side = who.side == 0 ? panelSide(n) : who.side;
        TilesBoard.Kit kit = n.match.kit(side);
        fill.setShader(null);
        fill.setColor(0xFF000000 | kit.body);
        cv.drawCircle(cx, cy, rad, fill);
        Bitmap b = who.photo;
        cv.save();
        path2.reset();
        path2.addCircle(cx, cy, rad, Path.Direction.CW);
        cv.clipPath(path2);
        if (b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0) {
            // the head: its top, filling the circle across
            float w = rad * 2.6f, h = w * b.getHeight() / b.getWidth();
            r.set(cx - w / 2f, cy - rad * 1.05f, cx + w / 2f, cy - rad * 1.05f + h);
            image.setColorFilter(null);
            cv.drawBitmap(b, null, r, image);
        } else {
            crest(cv, n.match.crest(side), kit, cx, cy, rad * 1.5f);
        }
        cv.restore();
        line.setColor(WHITE);
        line.setStrokeWidth(1.6f);
        cv.drawCircle(cx, cy, rad, line);
    }

    private float numberChip(Canvas cv, Skin s, float x, float y, String num, TilesBoard.Kit kit, float h) {
        float w = width(num, 800, h * 0.72f, 0f) + 14f;
        if (cv != null) {
            solid(cv, rrect(path, x, y - h / 2f, x + w, y + h / 2f, 5f), 0xFF000000 | kit.body);
            line.setColor(s.light ? 0xE6FFFFFF : 0x96FFFFFF);
            line.setStrokeWidth(1.2f);
            cv.drawPath(path, line);
            say(cv, x + w / 2f, y, num, 800, h * 0.72f, inkOn(0xFF000000 | kit.body), 1, 0f, 0f);
        }
        return w;
    }

    /** The name: his first name light, his last bold, set smaller to fit maxw (at least least), cut with an ellipsis after. */
    private float nameLine(Canvas cv, Skin s, float x, float y, Person p, float size, int colour, float maxw, Lay l, float least) {
        String first = p.first.isEmpty() ? "" : T(s, p.first) + " ", last = T(s, p.last);
        float z = size;
        while (z > least && width(first, 500, z, 0f) + width(last, 900, z, 0f) > maxw) z -= 1f;
        z = Math.max(least, z);
        if (width(first, 500, z, 0f) + width(last, 900, z, 0f) > maxw) {
            // still too long at its least: the first name to an initial, then the last cut
            if (!first.isEmpty()) first = first.substring(0, 1) + ". ";
            if (width(first, 500, z, 0f) + width(last, 900, z, 0f) > maxw) {
                first = "";
                last = fit(last, 900, z, 0f, maxw);
            }
        }
        float w1 = say(cv, x, y, first, 500, z, BoardColours.withAlpha(colour, 230), 0, 0f, s.italic);
        float w2 = say(cv, x + w1, y, last, 900, z, colour, 0, 0f, s.italic);
        if (l != null) {
            l.nameSize = z;
            l.nameSaid = first + last;
            l.name.set(x, y - z * 0.5f, x + w1 + w2 + z * s.italic * 0.3f, y + z * 0.5f);
        }
        return w1 + w2;
    }

    /** The number chip and the position, small capitals, cut to end at right (the club is the end segment's). */
    private void infoLine(Canvas cv, Note n, Skin s, float x, float y, Person p, float right, Lay l) {
        float w = 0f;
        TilesBoard.Kit kit = n.match.kit(p.side == 0 ? panelSide(n) : p.side);
        if (!p.number.isEmpty()) w = numberChip(cv, s, x, y, p.number, kit, 22f) + 10f;
        String words = fit(up(p.position), 700, 15f, 0.09f, Math.max(0f, right - x - w));
        float tw = say(cv, x + w, y, words, 700, 15f, s.muted, 0, 0.09f, s.italic);
        l.info.set(x, y - 11f, x + w + tw, y + 11f);
    }

    /** The VAR check's row: "CHECKING" and its scan's track after it, to right. */
    private void checking(Canvas cv, Skin s, float x, float y, float right, Lay l) {
        float cw = say(cv, x, y, "CHECKING", 800, 13f, BoardColours.legible(CYAN, s.groundMid(), 3.0), 0, 0.12f, s.italic);
        l.info.set(x, y - 10f, x + cw, y + 10f);
        float x0 = x + cw + 12f, x1 = Math.max(x0 + 24f, right);
        l.detail.set(x0, y - 4f, x1, y + 4f);
        if (cv != null) solid(cv, rrect(path, x0, y - 4f, x1, y + 4f, 4f), s.light ? 0x1E0A1432 : 0x22FFFFFF);
    }

    private void playerWords(Canvas cv, Note n, Page p, Skin s, Geo g, Lay l) {
        float right = g.c1 - 70f, top = g.y0 + 30f, infoRight = right;
        boolean badge = !p.decision.isEmpty();
        // the VAR decision's badge: the info row's right end, in the pictogram's place, the name the whole row under it
        if (badge) {
            float most = g.c1 - g.c0 - 94f;
            float bz = shrink(p.decision, 900, 16f, 12f, 0.06f, most);
            String d = fit(p.decision, 900, bz, 0.06f, most);
            float dw = width(d, 900, bz, 0.06f) + 24f;
            l.badge.set(g.c1 - dw, top - 13f, g.c1, top + 13f);
            if (cv != null) {
                solid(cv, rrect(path, l.badge.left, l.badge.top, l.badge.right, l.badge.bottom, s.shape == ROUND ? 13f : 5f), CYAN);
                say(cv, l.badge.left + 12f, top, d, 900, bz, OBS, 0, 0.06f, s.italic);
            }
            infoRight = l.badge.left - 10f;
            right = g.c1;
        }
        if (p.scan) checking(cv, s, g.c0, top, right, l);
        else infoLine(cv, n, s, g.c0, top, p.who, infoRight, l);
        nameLine(cv, s, g.c0, g.y0 + 66f, p.who, NAME_PX, s.ink, right - g.c0, l, NAME_MIN);
        if (badge) return;
        boolean var = VAR_CHECK.equals(n.kind) || VAR_DECISION.equals(n.kind);
        l.pictogram.set(g.c1 - 26f - 28f, g.mid - 28f, g.c1 - 26f + 28f, g.mid + 28f);
        if (cv != null) pictogram(cv, var ? VAR_CHECK : n.kind, g.c1 - 26f, g.mid, 46f, s);
    }

    /** A substitution: the one coming on over the one going off, each by his arrow, his number after his name. */
    private void subWords(Canvas cv, Note n, Page p, Skin s, Geo g, Lay l) {
        float x = g.c0, room = g.c1 - g.c0 - 30f;
        Person on = p.who, off = p.second;
        float y1 = g.y0 + 34f, y2 = g.y0 + 70f;
        TilesBoard.Kit kit = n.match.kit(n.side == 0 ? 1 : n.side);
        // the one coming on in his kit (as the board wears it), the one going off a ring in the board's own muted ink
        int[] sl = subLook(s, n);
        if (cv != null) {
            fill.setShader(null);
            fill.setColor(sl[SL_ON]);
            cv.drawCircle(x + 11f, y1, 11f, fill);
            arrow(cv, x + 11f, y1, 13f, sl[SL_ON_INK], true);
        }
        float chip = on.number.isEmpty() ? 0f : numberChip(null, s, 0f, 0f, on.number, kit, 22f) + 10f;
        nameLine(cv, s, x + 30f, y1, on, 34f, s.ink, room - chip, l, 16f);
        if (chip > 0f) numberChip(cv, s, l.name.right + 10f, y1, on.number, kit, 22f);
        if (off != null) {
            if (cv != null) {
                line.setColor(sl[SL_OFF]);
                line.setStrokeWidth(2f);
                cv.drawCircle(x + 11f, y2, 10f, line);
                arrow(cv, x + 11f, y2, 13f, sl[SL_OFF], false);
            }
            Lay l2 = new Lay();
            float chip2 = off.number.isEmpty() ? 0f : numberChip(null, s, 0f, 0f, off.number, kit, 19f) + 10f;
            nameLine(cv, s, x + 30f, y2, off, 24f, BoardColours.withAlpha(s.ink, 200), room - chip2, l2, 14f);
            l.second.set(l2.name);
            if (chip2 > 0f) numberChip(cv, s, l2.name.right + 10f, y2, off.number, kit, 19f);
        }
    }

    /** "Centre-back" as "CB": a position's short form for the substitution's rows. */
    static String abbreviation(String words) {
        switch (words == null ? "" : words) {
            case "Goalkeeper": return "GK";
            case "Centre-back": return "CB";
            case "Right-back": return "RB";
            case "Left-back": return "LB";
            case "Right wing-back": return "RWB";
            case "Left wing-back": return "LWB";
            case "Defensive mid": return "DM";
            case "Midfield": return "CM";
            case "Right mid": return "RM";
            case "Left mid": return "LM";
            case "Attacking mid": return "AM";
            case "Right wing": return "RW";
            case "Left wing": return "LW";
            case "Striker": return "ST";
            case "Defender": return "DF";
            case "Forward": return "FW";
            default: return words == null ? "" : up(words.length() > 3 ? words.substring(0, 3) : words);
        }
    }

    /** A page with no player: its small words over its big ones, the kind's pictogram where it has one. */
    private void bigWords(Canvas cv, Note n, Page p, Skin s, Geo g, Lay l) {
        boolean icon = hasPictogram(n.kind);
        float right = icon ? g.c1 - 70f : g.c1;
        if (p.scan) {
            checking(cv, s, g.c0, g.y0 + 30f, right, l);
        } else {
            String small = up(p.small);
            if (n.other && width(small, 700, 15f, 0.09f) > right - g.c0) small = up(n.match.code(1) + " v " + n.match.code(2));
            small = fit(small, 700, 15f, 0.09f, right - g.c0);
            float sw = say(cv, g.c0, g.y0 + 30f, small, 700, 15f, s.muted, 0, 0.09f, s.italic);
            l.info.set(g.c0, g.y0 + 19f, g.c0 + sw, g.y0 + 41f);
        }
        String big = T(s, p.big);
        float z = shrink(big, 800, NAME_PX, 20f, 0f, right - g.c0);
        big = fit(big, 800, z, 0f, right - g.c0);
        float bw = say(cv, g.c0, g.y0 + 66f, big, 800, z, s.ink, 0, 0f, s.italic);
        l.nameSize = z;
        l.nameSaid = big;
        l.name.set(g.c0, g.y0 + 66f - z / 2f, g.c0 + bw, g.y0 + 66f + z / 2f);
        if (icon) {
            l.pictogram.set(g.c1 - 26f - 28f, g.mid - 28f, g.c1 - 26f + 28f, g.mid + 28f);
            if (cv != null) pictogram(cv, VAR_DECISION.equals(n.kind) ? VAR_CHECK : n.kind, g.c1 - 26f, g.mid, 46f, s);
        }
    }

    static boolean hasPictogram(String kind) {
        switch (kind) {
            case ADDED: case OTHER: case KICK_OFF: case SECOND_HALF: case HALF_TIME: case FULL_TIME: return false;
            default: return true;
        }
    }

    /** Kick-off, half and full time: both clubs about the score in its well, its state under it. */
    private void teamWords(Canvas cv, Note n, Skin s, Geo g, Lay l) {
        Match m = n.match;
        float cx = g.w / 2f, bw = 120f, bh = 62f, bx0 = cx - bw / 2f, bx1 = cx + bw / 2f;
        if (cv != null) {
            Path well = rrect(new Path(), bx0, g.mid - bh / 2f, bx1, g.mid + bh / 2f, s.shape == ROUND ? bh / 2f : 10f);
            solid(cv, well, s.well);
            if (!s.light) {
                cv.save();
                cv.clipPath(well);
                fill.setColor(0x1EFFFFFF);
                cv.drawRect(bx0, g.mid - bh / 2f, bx1, g.mid - bh / 2f + 1.2f, fill);
                cv.restore();
            } else {
                line.setColor(0x1E0A1432);
                line.setStrokeWidth(1f);
                cv.drawPath(well, line);
            }
        }
        int home = n.scoreHome >= 0 ? n.scoreHome : 0, away = n.scoreAway >= 0 ? n.scoreAway : 0;
        say(cv, cx - 30f, g.mid, String.valueOf(home), 900, 46f, s.ink, 1, 0f, 0f);
        say(cv, cx, g.mid - 2f, "–", 700, 30f, BoardColours.withAlpha(s.ink, 180), 1, 0f, 0f);
        say(cv, cx + 30f, g.mid, String.valueOf(away), 900, 46f, s.ink, 1, 0f, 0f);
        l.score.set(bx0, g.mid - bh / 2f, bx1, g.mid + bh / 2f);
        String lab = KICK_OFF.equals(n.kind) || SECOND_HALF.equals(n.kind) ? "LIVE" : HALF_TIME.equals(n.kind) ? "HT" : "FT";
        // each club either side of the well: its name where that reads, its code where it does not
        for (int side = 1; side <= 2; side++) {
            float x = side == 1 ? bx0 - 12f : bx1 + 12f, maxw = side == 1 ? x - (g.c0 - 14f) : g.c1 + 10f - x;
            String nm = T(s, m.name(side));
            if (nm.isEmpty() || width(nm, 900, 22f, 0f) > maxw) nm = up(m.code(side));
            float z = shrink(nm, 900, 30f, 14f, 0f, maxw);
            nm = fit(nm, 900, z, 0f, maxw);
            int anchor = side == 1 ? 2 : 0;
            float w = say(cv, x, g.mid - 9f, nm, 900, z, s.ink, anchor, 0f, s.italic);
            String where = fit(side == 1 ? "HOME" : "AWAY", 700, 12f, 0.14f, maxw);
            say(cv, x, g.mid + 20f, where, 700, 12f, s.muted, anchor, 0.14f, 0f);
            RectF rr = side == 1 ? l.name : l.second;
            rr.set(side == 1 ? x - w : x, g.mid - 9f - z / 2f, side == 1 ? x : x + w, g.mid - 9f + z / 2f);
        }
        float lw = width(lab, 800, 13f, 0.12f) + 18f;
        if (cv != null) {
            int bg = "LIVE".equals(lab) ? RED_C : WHITE;
            solid(cv, rrect(path, cx - lw / 2f, g.mid + bh / 2f - 9f, cx + lw / 2f, g.mid + bh / 2f + 9f, 9f), bg);
            say(cv, cx, g.mid + bh / 2f, lab, 800, 13f, "LIVE".equals(lab) ? WHITE : OBS, 1, 0.12f, 0f);
        }
    }

    /** The strip: the minute, the score after the event, the second player, the note (only with room); full time's scorers. */
    private void stripWords(Canvas cv, Note n, Page p, Skin s, Geo g, Lay l) {
        float y = (g.sy0 + g.sy1) / 2f + (s.card ? 0f : (s.stripShape == HANG || s.stripShape == TAB ? 3f : 0f));
        if (s.stripShape == PILL) y = g.sy0 + (g.sy1 - g.sy0) / 2f + 4f;
        int ink = s.stripInk, muted = s.stripMuted;
        float x = g.sx0 + (s.stripShape == PILL ? 20f : 22f) + g.s * 0.2f, xr = g.sx1 - (s.stripShape == PILL ? 20f : 22f);
        if (s.card) {
            x = g.x0 + 26f;
            xr = g.x1 - 26f;
        }
        l.strip.set(x, g.sy0, xr, g.sy1);
        if (FULL_TIME.equals(n.kind)) {
            scorers(cv, n, s, g, x, xr, y, l);
            return;
        }
        boolean light = s.light && ink == KitBoards.OBSIDIAN;
        if (!s.card && !n.minute.isEmpty()) {
            float mw = width(n.minute, 800, 17f, 0f) + 22f;
            l.minute.set(x, y - 13f, x + mw, y + 13f);
            if (cv != null) {
                int chip = light ? CompBug.darker(s.tabFoot, 0f) : WHITE;
                solid(cv, rrect(path, x, y - 13f, x + mw, y + 13f, s.stripShape == PILL ? 13f : 6f), chip);
                say(cv, x + mw / 2f, y, n.minute, 800, 17f, light ? WHITE : OBS, 1, 0f, 0f);
            }
            x += mw + (s.stripShape == PILL ? 12f : 18f);
        }
        // the score after it, its changed figure in the kind's colour (the crests left out where they would not fit)
        float sep = -1f;
        if (!s.card && !n.team() && n.scoreHome >= 0 && n.scoreAway >= 0) {
            // both crests where they fit, closer together where they only fit so, else the codes alone
            int how = scoreLine(null, n, s, x, y, 0) <= xr ? 0 : scoreLine(null, n, s, x, y, 1) <= xr ? 1 : 2;
            float end = scoreLine(cv, n, s, x, y, how);
            l.score.set(x, y - 12f, end, y + 12f);
            sep = end + 10f;
            x = end + 28f;
        }
        // the second player (the assist, the keeper, the taker), only where he fits whole
        if (p.second != null && !SUB.equals(n.kind) && !p.secondWord.isEmpty()) {
            String word = up(p.secondWord);
            String nm = T(s, (p.second.first.isEmpty() ? "" : p.second.first.charAt(0) + ". ") + p.second.last);
            float ww = width(word, 800, 13f, 0.14f), nw = width(nm, 800, 17f, 0f);
            if (x + ww + 48f + nw <= xr) {
                rule(cv, sep, y, muted);
                float dx = x;
                say(cv, x, y, word, 800, 13f, muted, 0, 0.14f, 0f);
                roundel(cv, p.second, n, x + ww + 26f, y, 15f);
                float xx = x + ww + 48f;
                xx += say(cv, xx, y, nm, 800, 17f, ink, 0, 0f, s.italic) + 8f;
                String np = (p.second.number + (p.second.number.isEmpty() || p.second.position.isEmpty() ? "" : " · ") + abbreviation(p.second.position)).trim();
                if (!np.isEmpty() && xx + width(np, 600, 14f, 0.06f) <= xr) xx += say(cv, xx, y, np, 600, 14f, muted, 0, 0.06f, 0f) + 18f;
                else xx += 10f;
                l.detail.set(dx, y - 15f, Math.min(xr, xx - 9f), y + 15f);
                sep = xx - 9f;
                x = xx + 8f;
            }
        }
        String note = p.note == null ? "" : p.note.trim();
        if (!note.isEmpty() && xr - x > NOTE_ROOM) {
            rule(cv, sep, y, muted);
            float z = shrink(note, 600, 16.5f, 13f, 0f, xr - x);
            String said = fit(note, 600, z, 0f, xr - x);
            float w = say(cv, x, y, said, 600, z, p.second != null && !SUB.equals(n.kind) ? muted : ink, 0, 0f, s.italic);
            l.note.set(x, y - z / 2f, x + w, y + z / 2f);
            l.noteShown = true;
            l.noteSaid = said;
        }
    }

    /** The strip's thin rule at x before what follows (none: x below 0). */
    private void rule(Canvas cv, float x, float y, int muted) {
        if (cv == null || x < 0f) return;
        fill.setShader(null);
        fill.setColor(BoardColours.withAlpha(muted, 130));
        cv.drawRect(x, y - 11f, x + 1f, y + 11f, fill);
    }

    /**
     * The score in the strip from x: the codes about the figures, each club's crest outside them (how: 0 as designed, 1
     * closer together, 2 the codes alone); where it ends.
     */
    private float scoreLine(Canvas cv, Note n, Skin s, float x, float y, int how) {
        Match m = n.match;
        int ink = s.stripInk, muted = s.stripMuted;
        boolean crests = how < 2, tight = how == 1;
        float cz = tight ? 18f : 20f, cw = crests ? cz + (tight ? 3f : 4f) : 0f, gap = tight ? 5f : 10f, cs = tight ? 15f : 16f;
        if (cv != null && crests) club(cv, n, m.homeCrest, 1, x + cz / 2f - 1f, y, cz);
        float w = say(cv, x + cw, y, up(m.code(1)), 800, cs, ink, 0, 0.04f, s.italic);
        float xx = x + cw + w + gap;
        int[] sc = {n.scoreHome, n.scoreAway};
        for (int i = 0; i < 2; i++) {
            int col = n.changed == i + 1 && n.colour != PEN_C && n.colour != WHITE ? n.colour : ink;
            xx += say(cv, xx, y, String.valueOf(sc[i]), 900, 19f, BoardColours.legible(col, s.stripMid(), 3.0), 0, 0f, s.italic);
            if (i == 0) xx += say(cv, xx + (tight ? 4f : 5f), y, "–", 700, 16f, muted, 0, 0f, 0f) + (tight ? 8f : 10f);
        }
        w = say(cv, xx + gap, y, up(m.code(2)), 800, cs, ink, 0, 0.04f, s.italic);
        if (cv != null && crests) club(cv, n, m.awayCrest, 2, xx + gap + w + cw - cz / 2f - 1f + 2f, y, cz);
        return xx + gap + w + (crests ? cw + 2f : 0f);
    }

    /** Full time's scorers in turn, each with a small photo in his club's kit, as many as fit and "+2" for the rest. */
    private void scorers(Canvas cv, Note n, Skin s, Geo g, float x, float xr, float y, Lay l) {
        int ink = s.stripInk, muted = s.stripMuted;
        List<Scorer> all = n.match.scorers;
        if (all.isEmpty()) {
            String none = n.scoreHome == 0 && n.scoreAway == 0 ? "No goals" : "";
            say(cv, x, y, T(s, none), 700, 15f, muted, 0, 0.1f, 0f);
            return;
        }
        int count = all.size();
        float hx = x, gw = width("GOALS", 800, 13f, 0.14f);
        // the label where it leaves room for the first scorer
        if (x + gw + 18f + scorerW(s, all.get(0)) + (count > 1 ? more(count - 1) : 0f) <= xr) {
            say(cv, x, y, "GOALS", 800, 13f, muted, 0, 0.14f, 0f);
            hx = x + gw + 18f;
        }
        for (int i = 0; i < count; i++) {
            Scorer sc = all.get(i);
            int left = count - i - 1;
            float need = scorerW(s, sc);
            if (hx + need + (left > 0 ? more(left) : 0f) > xr) {
                say(cv, hx, y, "+" + (count - i), 700, 15f, muted, 0, 0f, 0f);
                break;
            }
            Person ps = new Person();
            ps.side = sc.side == 2 ? 2 : 1;
            ps.photo = sc.photo;
            roundel(cv, ps, n, hx + 15f, y, 15f);
            String nm = T(s, names(sc.name)[1]);
            float w = say(cv, hx + 38f, y, nm, 800, 17f, ink, 0, 0f, s.italic);
            say(cv, hx + 38f + w + 7f, y, sc.minute, 600, 16f, muted, 0, 0f, s.italic);
            l.scorers.add(new RectF(hx, y - 15f, hx + need, y + 15f));
            hx += need + 22f;
        }
    }

    /** A scorer's width in the strip: his photo, his last name, his minute. */
    private float scorerW(Skin s, Scorer sc) {
        return 38f + width(T(s, names(sc.name)[1]), 800, 17f, 0f) + 7f + width(sc.minute, 600, 16f, 0f);
    }

    /** The room "+n" takes after a scorer. */
    private float more(int n) {
        return 22f + width("+" + n, 700, 15f, 0f);
    }

    // ---- pictograms ------------------------------------------------------------------------------------------------------

    private void pictogram(Canvas cv, String kind, float cx, float cy, float s, Skin sk) {
        int ink = sk.light ? OBS : sk.ink;
        fill.setShader(null);
        switch (kind) {
            case GOAL: ball(cv, cx, cy, s * 0.42f, sk.light); break;
            case OWN_GOAL:
                ball(cv, cx, cy, s * 0.42f, sk.light);
                solid(cv, rrect(path, cx + s * 0.12f, cy + s * 0.12f, cx + s * 0.62f, cy + s * 0.46f, 5f), OG_C);
                say(cv, cx + s * 0.37f, cy + s * 0.29f, "OG", 900, s * 0.24f, OBS, 1, 0f, 0f);
                break;
            case PEN_MISSED: case PEN_SAVED: {
                ball(cv, cx, cy, s * 0.42f, sk.light);
                fill.setColor(MISS);
                cv.drawCircle(cx + s * 0.32f, cy + s * 0.28f, s * 0.2f, fill);
                line.setColor(WHITE);
                line.setStrokeWidth(2.6f);
                float k = s * 0.08f, ox = cx + s * 0.32f, oy = cy + s * 0.28f;
                cv.drawLine(ox - k, oy - k, ox + k, oy + k, line);
                cv.drawLine(ox - k, oy + k, ox + k, oy - k, line);
                break;
            }
            case PEN_AWARDED: {
                float fw = s * 1.15f, fh = s * 0.62f, t = cy - s * 0.48f;
                fill.setColor(ink);
                cv.drawRect(cx - fw / 2, t, cx + fw / 2, t + 3.5f, fill);
                cv.drawRect(cx - fw / 2, t, cx - fw / 2 + 3.5f, t + fh, fill);
                cv.drawRect(cx + fw / 2 - 3.5f, t, cx + fw / 2, t + fh, fill);
                fill.setColor(BoardColours.withAlpha(ink, 90));
                for (int i = 1; i < 5; i++) cv.drawRect(cx - fw / 2 + i * fw / 5, t, cx - fw / 2 + i * fw / 5 + 1, t + fh, fill);
                cv.drawRect(cx - fw / 2, t + fh * 0.5f, cx + fw / 2, t + fh * 0.5f + 1, fill);
                ball(cv, cx, cy + s * 0.3f, s * 0.2f, sk.light);
                break;
            }
            case YELLOW: card(cv, cx, cy, s * 0.92f, YELLOW_C, 0); break;
            case RED: card(cv, cx, cy, s * 0.92f, RED_C, 0); break;
            case SECOND_YELLOW: card(cv, cx, cy, s * 0.92f, RED_C, YELLOW_C); break;
            case SUB:
                fill.setColor(GREEN);
                cv.drawCircle(cx - s * 0.24f, cy, s * 0.3f, fill);
                arrow(cv, cx - s * 0.24f, cy, s * 0.36f, WHITE, true);
                fill.setColor(RED_C);
                cv.drawCircle(cx + s * 0.3f, cy, s * 0.3f, fill);
                arrow(cv, cx + s * 0.3f, cy, s * 0.36f, WHITE, false);
                break;
            case VAR_CHECK: case VAR_DECISION: {
                Path o = rrect(new Path(), cx - s * 0.62f, cy - s * 0.38f, cx + s * 0.62f, cy + s * 0.32f, 6f);
                o.op(rrect(new Path(), cx - s * 0.62f + 3, cy - s * 0.38f + 3, cx + s * 0.62f - 3, cy + s * 0.32f - 3, 4f), Path.Op.DIFFERENCE);
                solid(cv, o, ink);
                fill.setColor(ink);
                cv.drawRect(cx - s * 0.2f, cy + s * 0.32f, cx + s * 0.2f, cy + s * 0.42f, fill);
                say(cv, cx, cy - s * 0.03f, "VAR", 900, s * 0.34f, CYAN, 1, 0.04f, 0f);
                break;
            }
            case POTM:
                fill.setColor(GOLD);
                cv.drawCircle(cx, cy, s * 0.5f, fill);
                star(cv, cx, cy, s * 0.34f, OBS);
                break;
            case INJURY:
                fill.setColor(AMBER);
                cv.drawCircle(cx, cy, s * 0.48f, fill);
                fill.setColor(WHITE);
                float a = s * 0.1f, b = s * 0.3f;
                cv.drawRoundRect(new RectF(cx - a, cy - b, cx + a, cy + b), 2, 2, fill);
                cv.drawRoundRect(new RectF(cx - b, cy - a, cx + b, cy + a), 2, 2, fill);
                break;
            default:
                break;
        }
    }

    private void ball(Canvas cv, float cx, float cy, float rad, boolean light) {
        fill.setShader(null);
        fill.setColor(WHITE);
        cv.drawCircle(cx, cy, rad, fill);
        cv.save();
        path2.reset();
        path2.addCircle(cx, cy, rad, Path.Direction.CW);
        cv.clipPath(path2);
        fill.setColor(OBS);
        pentagon(cv, cx, cy, rad * 0.36f, -90f);
        for (int i = 0; i < 5; i++) {
            double a = Math.toRadians(-90 + 36 + i * 72);
            pentagon(cv, cx + (float) Math.cos(a) * rad * 0.98f, cy + (float) Math.sin(a) * rad * 0.98f, rad * 0.32f, (float) Math.toDegrees(a) + 90f);
        }
        cv.restore();
        line.setColor(light ? 0xFF12141B : 0x66000000);
        line.setStrokeWidth(1.4f);
        cv.drawCircle(cx, cy, rad, line);
    }

    private void pentagon(Canvas cv, float cx, float cy, float rad, float rot) {
        path.reset();
        for (int i = 0; i < 5; i++) {
            double a = Math.toRadians(rot + i * 72);
            float x = cx + (float) Math.cos(a) * rad, y = cy + (float) Math.sin(a) * rad;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        cv.drawPath(path, fill);
    }

    private void card(Canvas cv, float cx, float cy, float s, int colour, int behind) {
        float w = s * 0.56f, h = s * 0.78f;
        if (behind != 0) {
            cv.save();
            cv.rotate(-10, cx - s * 0.12f, cy);
            solid(cv, rrect(path, cx - s * 0.12f - w / 2, cy - h / 2, cx - s * 0.12f + w / 2, cy + h / 2, 3f), behind);
            cv.restore();
        }
        cv.save();
        cv.rotate(8, cx, cy);
        solid(cv, rrect(path, cx - w / 2 + (behind != 0 ? s * 0.1f : 0), cy - h / 2, cx + w / 2 + (behind != 0 ? s * 0.1f : 0), cy + h / 2, 3f), colour);
        fill.setColor(0x33FFFFFF);
        cv.drawRect(cx - w / 2 + (behind != 0 ? s * 0.1f : 0) + 2, cy - h / 2 + 2, cx + w / 2 + (behind != 0 ? s * 0.1f : 0) - 2, cy - h / 2 + 5, fill);
        cv.restore();
    }

    private void arrow(Canvas cv, float cx, float cy, float s, int colour, boolean upward) {
        fill.setShader(null);
        fill.setColor(colour);
        float d = upward ? -1f : 1f, hw = s * 0.3f, sw = s * 0.11f;
        path.reset();
        path.moveTo(cx, cy + d * s * 0.36f);
        path.lineTo(cx + hw, cy + d * s * 0.02f);
        path.lineTo(cx + sw, cy + d * s * 0.02f);
        path.lineTo(cx + sw, cy - d * s * 0.34f);
        path.lineTo(cx - sw, cy - d * s * 0.34f);
        path.lineTo(cx - sw, cy + d * s * 0.02f);
        path.lineTo(cx - hw, cy + d * s * 0.02f);
        path.close();
        cv.drawPath(path, fill);
    }

    private void star(Canvas cv, float cx, float cy, float rad, int colour) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = rad * (i % 2 == 0 ? 1f : 0.42f);
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        solid(cv, path, colour);
    }
}
