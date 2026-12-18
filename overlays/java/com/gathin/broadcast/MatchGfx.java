package com.gathin.broadcast;

import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The football broadcast graphics drawn in the Broadcast pop-up look (BroadcastPop's GFX kind, MatchGfxArt draws them),
 * the same on Homefield TV and the phone: before kick-off the formations board, the officials, the tunnel and the
 * milestones in reach; during the match a penalty's taker and keeper, a milestone reached, the Golden Boot race, a run at
 * risk, what a side needs late on, a change of shape and an injury; at half time and full time the expected goals; a
 * shoot-out kick by kick. Each comes where the family's pop-ups go (PopUps.at), never fixed to the middle; the big ones
 * a little smaller than the mock-ups (BIG_K), so they cover less of the picture.
 *
 * <p>Here: what one says (Card), and the pure rules for when each comes and what it says, from the feeds the apps
 * already read. Nothing is made up: a graphic whose figures are not there simply does not come.
 */
public final class MatchGfx {
    private MatchGfx() { }

    // ---- the kinds ------------------------------------------------------------------------------------------------------

    public static final int FORMATIONS = 1, OFFICIALS = 2, TUNNEL = 3, WATCH = 4, PENALTY = 5, MILESTONE = 6, BOOT = 7,
            STREAK = 8, NEED = 9, SHAPE = 10, INJURY = 11, XG = 12, POSITIONS = 13, SHOOTOUT = 14;

    /**
     * The share of the mock-ups' size the big ones are drawn at (the formations board, the live table, the shape change, the
     * expected goals, the average positions, the shoot-out): about a fifth smaller, as the family asked; the others as the
     * other lower thirds (BroadcastPop.STRIP).
     */
    public static final float BIG_K = 0.78f;

    /** Pure: whether a kind is one of the big ones (drawn at BIG_K). */
    public static boolean big(int kind) {
        return kind == FORMATIONS || kind == NEED || kind == SHAPE || kind == XG || kind == POSITIONS || kind == SHOOTOUT;
    }

    /**
     * Pure: whether a kind is a quick notification (its pop-up sound the swish: the tunnel, a penalty, a milestone, an
     * injury, a shoot-out kick); the rest are detailed panels (the other sound), as BoardDrop.detailed has it.
     */
    public static boolean quick(int kind) {
        return kind == TUNNEL || kind == PENALTY || kind == MILESTONE || kind == INJURY || kind == SHOOTOUT;
    }

    /** Pure: how long each is held once in, ms: the panels as the stats' (PANEL_HOLD_MS), the quick ones a little less. */
    public static long hold(int kind) {
        if (kind == FORMATIONS) return 12_000L;
        return quick(kind) ? 7_000L : BroadcastPop.PANEL_HOLD_MS;
    }

    /** Pure: the name a kind goes by (the pop-up's alert words, the logs). */
    public static String word(int kind) {
        switch (kind) {
            case FORMATIONS: return "Formations";
            case OFFICIALS: return "Match officials";
            case TUNNEL: return "Tunnel";
            case WATCH: return "Milestone watch";
            case PENALTY: return "Penalty";
            case MILESTONE: return "Milestone";
            case BOOT: return "Golden Boot race";
            case STREAK: return "Streaks";
            case NEED: return "What they need";
            case SHAPE: return "Shape change";
            case INJURY: return "Injury";
            case XG: return "Expected goals";
            case POSITIONS: return "Average positions";
            case SHOOTOUT: return "Penalty shoot-out";
            default: return "";
        }
    }

    /** The groups the menu switches (each on unless switched off): before kick-off, during the match, at half and full time. */
    public static final String GROUP_BEFORE = "gfx_before", GROUP_DURING = "gfx_during", GROUP_BREAK = "gfx_break";

    /** Pure: the switch a kind follows. */
    public static String group(int kind) {
        switch (kind) {
            case FORMATIONS: case OFFICIALS: case TUNNEL: case WATCH: return GROUP_BEFORE;
            case XG: case POSITIONS: return GROUP_BREAK;
            default: return GROUP_DURING;
        }
    }

    // ---- what one says --------------------------------------------------------------------------------------------------

    /** A player (or the referee) as a graphic shows him: his names, shirt, club, side, photo; where he stood (0 to 1). */
    public static final class Who {
        public String name = "", first = "", number = "", club = "", id = "";
        public boolean home;
        /** His photo (null: his club's crest on a white disc, else a plain figure). */
        public Bitmap pic;
        /** His average place, 0 to 1 along the pitch (home attacking right) and across it (0 the top touchline). */
        public float x, y;
        /** Picked out (the one who came on, the scorer). */
        public boolean hi;

        public Who() { }

        public Who(String name, String number, boolean home) {
            this.name = name == null ? "" : name;
            this.number = number == null ? "" : number;
            this.home = home;
        }
    }

    /** What the end tabs hold. */
    public static final int TAB_NONE = 0, TAB_PHOTO = 1, TAB_CREST = 2, TAB_COMP = 3;

    /**
     * One graphic as it is drawn: its kind, the label over its top ("PENALTY  ·  MAN UTD"), its words and figures, its
     * pictures. Which fields a kind reads is said with each.
     */
    public static final class Card {
        public int kind;
        /** The white label over its top edge, and its second part in grey. */
        public String label = "", extra = "";
        /** The main words, the line under them, a third line (each kind its own). */
        public String title = "", sub = "", note = "";
        /** Both sides: names, codes, formations (before; shapeA2 after a shape change), crests, kit colours. */
        public String nameA = "", nameB = "", codeA = "", codeB = "", shapeA = "", shapeB = "", shapeA2 = "";
        public Bitmap crestA, crestB;
        public int kitA = 0xFFDB0007, kitA2 = WHITE, kitB = 0xFF1C1C1C, kitB2 = WHITE;
        /** The starters by line, keeper first (LineupsBar.Team.lines' order: each line right to left as the side plays). */
        public final List<List<Who>> linesA = new ArrayList<>(), linesB = new ArrayList<>(), linesA2 = new ArrayList<>();
        /** The people it names (milestone rows, the race, the taker and keeper, positions, the scorers on the xG lines). */
        public final List<Who> people = new ArrayList<>();
        /**
         * Rows: milestone watch {chip, line, big, small, "1" for a green chip}; the race {place, name, club, goals};
         * the table {pos, name, played, gd, pts, if, "1" this side, "1" playing now}, null a gap; officials' cells {value, words}.
         */
        public final List<String[]> rows = new ArrayList<>();
        /** The end tabs: what each holds, their pictures, the left's ground; the right's caption under it ("MUST SCORE"). */
        public int leftTab = TAB_NONE, rightTab = TAB_NONE;
        public Bitmap leftPic, rightPic;
        public int leftGround = WHITE;
        public String rightCaption = "";
        /** The thin edge at its left in a club's colour (0: none). */
        public int accent;
        /** The minute ("71'"), a big figure ("15", "70"), its words ("LEAGUE GOALS"). */
        public String minute = "", big = "", bigWords = "";
        /** A streak's form, oldest first ("W", "D"); its band's words and pill (red: at risk; else grey). */
        public final List<String> form = new ArrayList<>();
        public String band = "", bandLine = "", pill = "";
        public boolean pillRed = true;
        /** An injury's state: 0 treatment, 1 carries on, 2 replaced (people.get(0) the one who came on). */
        public int state;
        /** Expected goals: each side's shots {minute, xG, 1 a goal}, oldest first; the graph's last minute. */
        public final List<float[]> shotsA = new ArrayList<>(), shotsB = new ArrayList<>();
        public int lastMinute = 45;
        /** A shoot-out's kicks so far, each side's in order: 1 scored, 0 not. */
        public final List<Integer> kicksA = new ArrayList<>(), kicksB = new ArrayList<>();
        /** Who kicks next in a shoot-out (0 none known, 1 home, 2 away). */
        public int next;
    }

    static final int WHITE = 0xFFFFFFFF;

    /** Pure: a Spec of the GFX kind for a card, in the competition's colours. */
    public static BroadcastPop.Spec spec(Card c, String slug, String comp) {
        BroadcastPop.Spec s = new BroadcastPop.Spec();
        s.type = BroadcastPop.GFX;
        s.gfx = c;
        s.title = c.title;
        s.sub = c.sub;
        s.slug = slug == null ? "" : slug;
        s.comp = comp == null ? "" : comp;
        s.accent = c.accent;
        s.hold = hold(c.kind);
        return s;
    }

    // ---- before kick-off: when each comes -------------------------------------------------------------------------------

    /**
     * The windows before kick-off on the picture, ms to go {from, to]: the formations board (before the match card and the
     * line-ups), the milestones in reach (after the line-ups), the officials, the tunnel in the last few minutes.
     */
    public static final long[] FORMATIONS_AT = {30 * 60_000L, 20 * 60_000L}, WATCH_AT = {14 * 60_000L, 9 * 60_000L},
            OFFICIALS_AT = {9 * 60_000L, 6 * 60_000L}, TUNNEL_AT = {5 * 60_000L, 60_000L};

    /** Pure: whether a kind's window before kick-off holds this much time to go (untilKickoff, ms). */
    public static boolean due(int kind, long untilKickoff) {
        long[] w;
        switch (kind) {
            case FORMATIONS: w = FORMATIONS_AT; break;
            case WATCH: w = WATCH_AT; break;
            case OFFICIALS: w = OFFICIALS_AT; break;
            case TUNNEL: w = TUNNEL_AT; break;
            default: return false;
        }
        return untilKickoff <= w[0] && untilKickoff > w[1];
    }

    /** Pure: the tunnel's countdown as said ("4 MINS", "1 MIN"), rounded up, from ms to go. */
    public static String countdown(long untilKickoff) {
        int m = (int) Math.max(1, (untilKickoff + 59_999L) / 60_000L);
        return m + (m == 1 ? " MIN" : " MINS");
    }

    // ---- milestones -----------------------------------------------------------------------------------------------------

    /** The season's goal totals that are a milestone. */
    static final int[] MILESTONES = {10, 15, 20, 25, 30, 35, 40, 50};

    /** Pure: the next milestone above a total (0: none). */
    public static int nextMilestone(int goals) {
        for (int m : MILESTONES) if (m > goals) return m;
        return 0;
    }

    /** Pure: whether a player with this many goals is one away from a milestone. */
    public static boolean oneAway(int goals) {
        int n = nextMilestone(goals);
        return n > 0 && n - goals == 1;
    }

    /** Pure: the milestone a goal took him to (before it and after; 0: none). */
    public static int reached(int before, int after) {
        for (int m : MILESTONES) if (before < m && after >= m) return m;
        return 0;
    }

    /** Pure: 1st, 2nd, 3rd, 4th, 11th, 12th, 13th, 21st... */
    public static String ordinal(int n) {
        int t = n % 100;
        String s = t >= 11 && t <= 13 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th";
        return n + s;
    }

    /** One player's season so far in the competition: ESPN's id, his name, goals and games. */
    public static final class Season {
        public String id = "", name = "", club = "";
        public int goals, games;
        public boolean home;
    }

    /** Pure: the players one goal away from a milestone, most goals first, at most most. */
    public static List<Season> onTheBrink(List<Season> all, int most) {
        List<Season> out = new ArrayList<>();
        if (all == null) return out;
        for (Season s : all) if (s != null && oneAway(s.goals)) out.add(s);
        out.sort((a, b) -> Integer.compare(b.goals, a.goals));
        while (out.size() > most) out.remove(out.size() - 1);
        return out;
    }

    // ---- the Golden Boot race --------------------------------------------------------------------------------------------

    /** A leader in the competition's scoring as it stood before the game: ESPN's id, name, club, goals. */
    public static final class Leader {
        public String id = "", name = "", club = "";
        public int goals;

        public Leader() { }

        public Leader(String id, String name, String club, int goals) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.club = club == null ? "" : club;
            this.goals = goals;
        }
    }

    /** How near the top a scorer must be for a goal of his to bring the race: in the top this many before the game. */
    public static final int CONTENDERS = 5;

    /** Pure: whether a scorer (his ESPN id, else his name) was in the top CONTENDERS places before the game. */
    public static Leader contender(List<Leader> before, String id, String name) {
        if (before == null) return null;
        List<Leader> sorted = new ArrayList<>(before);
        sorted.sort((a, b) -> Integer.compare(b.goals, a.goals));
        for (int i = 0; i < sorted.size(); i++) {
            Leader l = sorted.get(i);
            int place = 1;
            for (Leader o : sorted) if (o.goals > l.goals) place++;
            if (place > CONTENDERS) break;
            if (same(l, id, name)) return l;
        }
        return null;
    }

    private static boolean same(Leader l, String id, String name) {
        if (id != null && !id.isEmpty() && id.equals(l.id)) return true;
        return name != null && !name.trim().isEmpty() && name.trim().equalsIgnoreCase(l.name.trim());
    }

    /** Pure: the race now, his goals today added to his total before it: the top three, most first (ties as they stood). */
    public static List<Leader> race(List<Leader> before, Leader scorer, int today) {
        List<Leader> all = new ArrayList<>();
        for (Leader l : before) {
            if (l == scorer) all.add(new Leader(l.id, l.name, l.club, l.goals + Math.max(0, today)));
            else all.add(l);
        }
        all.sort((a, b) -> {
            int d = Integer.compare(b.goals, a.goals);
            if (d != 0) return d;
            // his at the top of a tie: he just drew level
            return Boolean.compare(b.id.equals(scorer.id), a.id.equals(scorer.id));
        });
        return new ArrayList<>(all.subList(0, Math.min(3, all.size())));
    }

    /** Pure: the race's line under it: "Haaland 18, 3 clear", "Level at the top on 15", "Šeško top on 16". */
    public static String raceLine(List<Leader> top) {
        if (top == null || top.isEmpty()) return "";
        Leader a = top.get(0);
        if (top.size() > 1 && top.get(1).goals == a.goals) return "Level at the top on " + a.goals;
        int gap = top.size() > 1 ? a.goals - top.get(1).goals : 0;
        return surnameOf(a.name) + " " + a.goals + (gap > 0 ? ", " + gap + " clear" : "");
    }

    /** Pure: a name's last word ("Erling Haaland" → "Haaland"). */
    public static String surnameOf(String name) {
        String n = name == null ? "" : name.trim();
        int sp = n.lastIndexOf(' ');
        return sp < 0 ? n : n.substring(sp + 1);
    }

    /** Pure: a name's first words ("Erling Haaland" → "Erling"; "" for one name). */
    public static String firstOf(String name) {
        String n = name == null ? "" : name.trim();
        int sp = n.lastIndexOf(' ');
        return sp < 0 ? "" : n.substring(0, sp);
    }

    // ---- streaks --------------------------------------------------------------------------------------------------------

    /** One result: "W", "D" or "L", goals for, goals against. */
    public static final class Result {
        public final String r;
        public final int gf, ga;

        public Result(int gf, int ga) {
            this.gf = gf;
            this.ga = ga;
            this.r = gf > ga ? "W" : gf == ga ? "D" : "L";
        }
    }

    /** Pure: the games unbeaten up to the last (results oldest first). */
    public static int unbeaten(List<Result> rs) {
        int n = 0;
        for (int i = rs.size() - 1; i >= 0 && !"L".equals(rs.get(i).r); i--) n++;
        return n;
    }

    /** Pure: the clean sheets in a row up to the last. */
    public static int cleanSheets(List<Result> rs) {
        int n = 0;
        for (int i = rs.size() - 1; i >= 0 && rs.get(i).ga == 0; i--) n++;
        return n;
    }

    /** The shortest runs worth a graphic. */
    public static final int UNBEATEN_LEAST = 5, CLEAN_LEAST = 3;

    /**
     * Pure: the streak graphic as a side concedes (results before today, oldest first; behind: they are behind now;
     * first: the first they conceded today): an unbeaten run of UNBEATEN_LEAST or more at risk as they fall behind, a run of
     * CLEAN_LEAST clean sheets or more over with the first goal against. {title, form letters (as a string), band, band
     * line, pill, "1" when the pill is red} or null when neither.
     */
    public static String[] streak(List<Result> rs, boolean behind, boolean first, String keeper) {
        if (rs == null || rs.isEmpty()) return null;
        int u = unbeaten(rs), cs = cleanSheets(rs);
        boolean run = behind && u >= UNBEATEN_LEAST, clean = first && cs >= CLEAN_LEAST;
        if (!run && !clean) return null;
        int shown = Math.min(10, Math.max(run ? u : 0, clean ? cs : 0));
        StringBuilder form = new StringBuilder();
        for (int i = rs.size() - shown; i < rs.size(); i++) form.append(rs.get(i).r);
        String title = run ? "UNBEATEN IN " + u : cs + " CLEAN SHEETS IN A ROW";
        String band = "", line = "", pill;
        boolean red;
        if (run && clean) {
            band = "CLEAN SHEET RUN OVER";
            line = (keeper == null || keeper.isEmpty() ? "" : keeper + ": ") + cs + " in a row before today";
            pill = "AT RISK";
            red = true;
        } else if (run) {
            pill = "AT RISK";
            red = true;
        } else {
            pill = "ENDED";
            red = false;
        }
        return new String[]{title, form.toString(), band, line, pill, red ? "1" : ""};
    }

    // ---- what they need --------------------------------------------------------------------------------------------------

    /** The minute from which a side's need is said (the last ten minutes or so). */
    public static final int NEED_FROM = 80;
    /** The bottom places (relegation) in a table of at least this many: three. */
    public static final int DROP_PLACES = 3, DROP_TABLE_LEAST = 16;

    /**
     * Pure: what a goal would do for one side late on, as the table stands with this score: {side (1 home, 2 away), "top"
     * or "safe"} when one more goal for it takes it top (it is not top now) or out of the bottom three (it is in them);
     * null when a goal changes neither for either side.
     */
    public static String[] need(List<FullTime.Club> base, String homeId, String awayId, int hs, int as) {
        List<FullTime.Club> now = Stories.asItStands(base, homeId, awayId, hs, as);
        if (now == null) return null;
        int size = now.size();
        for (int side = 1; side <= 2; side++) {
            String id = side == 1 ? homeId : awayId;
            List<FullTime.Club> then = Stories.asItStands(base, homeId, awayId, hs + (side == 1 ? 1 : 0), as + (side == 2 ? 1 : 0));
            if (then == null) continue;
            int was = FullTime.find(now, id).rank, will = FullTime.find(then, id).rank;
            if (was > 1 && will == 1) return new String[]{String.valueOf(side), "top"};
            if (size >= DROP_TABLE_LEAST && was > size - DROP_PLACES && will <= size - DROP_PLACES) return new String[]{String.valueOf(side), "safe"};
        }
        return null;
    }

    /**
     * Pure: the table's rows for what one side needs: about five round the place it would reach (the top, or the line out of
     * the bottom three) and its own, each {pos, name, played, gd, pts, place if it scores, "1" this side, "1" playing now};
     * null a gap between two runs.
     */
    public static List<String[]> needRows(List<FullTime.Club> base, String homeId, String awayId, int hs, int as, int side) {
        List<FullTime.Club> now = Stories.asItStands(base, homeId, awayId, hs, as);
        List<FullTime.Club> then = Stories.asItStands(base, homeId, awayId, hs + (side == 1 ? 1 : 0), as + (side == 2 ? 1 : 0));
        List<String[]> out = new ArrayList<>();
        if (now == null || then == null) return out;
        String mine = side == 1 ? homeId : awayId, other = side == 1 ? awayId : homeId;
        int me = FullTime.find(now, mine).rank, size = now.size();
        int target = FullTime.find(then, mine).rank;
        List<Integer> places = new ArrayList<>();
        int lo = Math.min(me, target), hi = Math.max(me, target);
        if (hi - lo + 1 <= 4) {
            int start = Math.max(1, Math.min(lo - (4 - (hi - lo + 1)) / 2, size - 3));
            for (int r = start; r < start + 4 && r <= size; r++) places.add(r);
        } else {
            for (int r = Math.max(1, target - 1); r <= Math.min(size, target + 1); r++) places.add(r);
            places.add(-1);
            places.add(me);
        }
        int otherRank = FullTime.find(now, other).rank;
        if (!places.contains(otherRank) && places.size() < 6) {
            places.add(-1);
            places.add(otherRank);
        }
        for (int r : places) {
            if (r < 0) {
                if (!out.isEmpty() && out.get(out.size() - 1) != null) out.add(null);
                continue;
            }
            FullTime.Club c = now.get(r - 1);
            FullTime.Club t = FullTime.find(then, c.id);
            int gd = c.gd();
            out.add(new String[]{String.valueOf(c.rank), c.shortName.isEmpty() ? c.name : c.shortName, String.valueOf(c.p),
                    (gd > 0 ? "+" : "") + gd, String.valueOf(c.pts), t == null ? "" : ordinal(t.rank),
                    c.id.equals(mine) ? "1" : "", c.id.equals(mine) || c.id.equals(other) ? "1" : ""});
        }
        while (!out.isEmpty() && out.get(out.size() - 1) == null) out.remove(out.size() - 1);
        return out;
    }

    // ---- a change of shape -------------------------------------------------------------------------------------------------

    /**
     * Pure: a side's players on the pitch now from its line-up rows (ESPN's, BroadcastPop's P_* indexes as Espn has them):
     * the starters not gone off, and those come on not gone off, each marked a starter so LineupsBar.team lines them up.
     */
    public static List<String[]> onPitch(List<String[]> rows, int starter, int on, int off) {
        List<String[]> out = new ArrayList<>();
        if (rows == null) return out;
        for (String[] r : rows) {
            if (r == null || r.length <= Math.max(starter, Math.max(on, off))) continue;
            boolean started = "1".equals(r[starter]), cameOn = r[on] != null && !r[on].trim().isEmpty(), wentOff = r[off] != null && !r[off].trim().isEmpty();
            if ((started || cameOn) && !wentOff) {
                String[] c = r.clone();
                c[starter] = "1";
                out.add(c);
            }
        }
        return out;
    }

    /** Pure: whether a formation changed in the game ("4-3-3" to "4-4-2"; neither empty, both adding up to ten). */
    public static boolean shapeChanged(String before, String after) {
        return valid(before) && valid(after) && !before.trim().equals(after.trim());
    }

    static boolean valid(String shape) {
        if (shape == null || !shape.trim().matches("[0-9](-[0-9]){1,4}")) return false;
        int sum = 0;
        for (String p : shape.trim().split("-")) sum += Integer.parseInt(p);
        return sum == 10;
    }

    // ---- an injury ------------------------------------------------------------------------------------------------------

    private static final Pattern HURT = Pattern.compile("Delay in match because of an injury (.+?) \\(([^()]+)\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern OVER = Pattern.compile("^Delay over", Pattern.CASE_INSENSITIVE);

    /** One injury as the commentary tells it: who, his club, the minute, and how it ended (0 not yet, 1 carries on, 2 replaced). */
    public static final class Injury {
        public String player = "", club = "", minute = "", by = "";
        public int state;

        public String key() {
            return minute + "|" + player;
        }
    }

    /**
     * Pure: the injuries in the commentary's lines ({text, minute, sequence}, oldest first) and how each ended: replaced
     * when a substitution of his side took him off within a few minutes of it (events {minute, what, player, side, key,
     * player off}), else carrying on once the delay is over; not yet while neither is known.
     */
    public static List<Injury> injuries(List<String[]> lines, List<String[]> events) {
        List<Injury> out = new ArrayList<>();
        if (lines == null) return out;
        Injury open = null;
        for (String[] l : lines) {
            String t = l == null || l.length == 0 || l[0] == null ? "" : l[0].trim();
            Matcher m = HURT.matcher(t);
            if (m.find()) {
                open = new Injury();
                open.player = m.group(1).trim();
                open.club = m.group(2).trim();
                open.minute = l.length > 1 && l[1] != null ? l[1].trim() : "";
                out.add(open);
            } else if (open != null && OVER.matcher(t).find()) {
                if (open.state == 0) open.state = 1;
                open = null;
            }
        }
        for (Injury in : out) {
            int at = minuteOf(in.minute);
            for (String[] e : events == null ? new ArrayList<String[]>() : events) {
                if (e == null || e.length < 6 || e[1] == null || !e[1].toLowerCase(Locale.ROOT).contains("substitution")) continue;
                int em = minuteOf(e[0]);
                if (at < 0 || em < at || em - at > 4) continue;
                if (sameName(e[5], in.player)) {
                    in.state = 2;
                    in.by = e[2] == null ? "" : e[2].trim();
                }
            }
        }
        return out;
    }

    static boolean sameName(String a, String b) {
        if (a == null || b == null) return false;
        String x = a.trim(), y = b.trim();
        if (x.isEmpty() || y.isEmpty()) return false;
        return x.equalsIgnoreCase(y) || surnameOf(x).equalsIgnoreCase(surnameOf(y)) && firstOf(x).isEmpty() != firstOf(y).isEmpty();
    }

    /** Pure: the minute in "45'+2'" or "67'" (45, 67), -1 for none. */
    public static int minuteOf(String m) {
        if (m == null) return -1;
        Matcher x = Pattern.compile("([0-9]{1,3})").matcher(m);
        return x.find() ? Integer.parseInt(x.group(1)) : -1;
    }

    // ---- expected goals ---------------------------------------------------------------------------------------------------

    /**
     * Pure: a side's shots for the xG graph ({minute, xG, 1 a goal}, oldest first) from FotMob's (ShotMap.Shot), the first
     * half's at half time; with the totals {home, away} and the last minute to draw to. Null when there are none or FotMob
     * gives no xG at all.
     */
    public static float[] xgLines(List<ShotMap.Shot> all, boolean firstHalfOnly, List<float[]> home, List<float[]> away) {
        if (all == null || all.isEmpty()) return null;
        float th = 0, ta = 0;
        int last = firstHalfOnly ? 45 : 90;
        List<ShotMap.Shot> shots = ShotMap.of(all, firstHalfOnly);
        shots.sort((a, b) -> Integer.compare(a.minute, b.minute));
        for (ShotMap.Shot s : shots) {
            float[] p = {s.minute, (float) Math.max(0, s.xg), "goal".equals(s.kind) ? 1 : 0};
            if (s.home) {
                home.add(p);
                th += p[1];
            } else {
                away.add(p);
                ta += p[1];
            }
            last = Math.max(last, s.minute + 1);
        }
        if (th + ta <= 0.001f) return null;
        return new float[]{th, ta, last};
    }

    /** Pure: xG as said ("1.24"). */
    public static String xg(float v) {
        return String.format(Locale.UK, "%.2f", Math.max(0f, v));
    }

    /** Pure: a graph's top value: 0.5 steps over the most either side reached (0.5 at least). */
    public static float graphTop(float a, float b) {
        float m = Math.max(a, b);
        return Math.max(0.5f, (float) Math.ceil(m * 2f + 0.001f) / 2f);
    }

    // ---- a shoot-out ------------------------------------------------------------------------------------------------------

    /**
     * Pure: who must score with the next kick (1 home, 2 away, 0 nobody yet), from the kicks so far (home kicks first in
     * each round, as ESPN lists them; best of five, then sudden death).
     */
    public static int mustScore(List<Integer> home, List<Integer> away) {
        int h = sum(home), a = sum(away), nh = home.size(), na = away.size();
        if (settled(home, away)) return 0;
        boolean homeNext = nh == na;
        if (na >= 5 && nh >= 5 || !homeNext && na >= 5) {
            // sudden death: the second kicker of a round must score when the first did
            return !homeNext && h > a ? 2 : 0;
        }
        // a miss now leaves the kicker's side short even if every other kick goes their way
        if (homeNext) return h + (4 - nh) < a ? 1 : 0;
        return a + (4 - na) < h ? 2 : 0;
    }

    /** Pure: whether the shoot-out is over (one side out of reach after best of five, or a sudden-death round settled). */
    public static boolean settled(List<Integer> home, List<Integer> away) {
        int h = sum(home), a = sum(away), nh = home.size(), na = away.size();
        if (nh <= 5 && na <= 5) return h > a + (5 - na) || a > h + (5 - nh);
        return nh == na && h != a;
    }

    static int sum(List<Integer> k) {
        int s = 0;
        for (Integer i : k) if (i != null && i == 1) s++;
        return s;
    }

    // ---- reading the feeds --------------------------------------------------------------------------------------------

    /**
     * Pure: each player's season in the competition from ESPN's roster for it (athletes, flat or in groups of items, each
     * with statistics.splits.categories[].stats[] by name: totalGoals, appearances); a player with no figures left out.
     */
    public static List<Season> seasons(JSONObject roster, String club, boolean home) {
        List<Season> out = new ArrayList<>();
        JSONArray as = roster == null ? null : roster.optJSONArray("athletes");
        for (int i = 0; as != null && i < as.length(); i++) {
            JSONObject a = as.optJSONObject(i);
            if (a == null) continue;
            JSONArray items = a.optJSONArray("items");
            if (items != null) {
                for (int j = 0; j < items.length(); j++) season(items.optJSONObject(j), club, home, out);
            } else {
                season(a, club, home, out);
            }
        }
        return out;
    }

    private static void season(JSONObject a, String club, boolean home, List<Season> out) {
        if (a == null || a.optString("id", "").isEmpty()) return;
        int goals = stat(a, "totalGoals"), games = stat(a, "appearances");
        if (goals < 0) return;
        Season s = new Season();
        s.id = a.optString("id", "");
        s.name = a.optString("displayName", a.optString("fullName", ""));
        s.club = club == null ? "" : club;
        s.goals = goals;
        s.games = Math.max(0, games);
        s.home = home;
        out.add(s);
    }

    /** A season's figure from a roster athlete's statistics by its name; -1 when it has none. */
    static int stat(JSONObject a, String name) {
        JSONObject st = a.optJSONObject("statistics");
        JSONObject splits = st == null ? null : st.optJSONObject("splits");
        JSONArray cats = splits == null ? null : splits.optJSONArray("categories");
        for (int i = 0; cats != null && i < cats.length(); i++) {
            JSONObject cat = cats.optJSONObject(i);
            JSONArray stats = cat == null ? null : cat.optJSONArray("stats");
            for (int j = 0; stats != null && j < stats.length(); j++) {
                JSONObject one = stats.optJSONObject(j);
                if (one != null && name.equals(one.optString("name")) && one.has("value")) return (int) Math.round(one.optDouble("value", -1));
            }
        }
        return -1;
    }

    private static final Pattern GOALS_IN = Pattern.compile("Goals:\\s*([0-9]+)");

    /**
     * Pure: the competition's top scorers from ESPN's statistics (stats[] named goalsLeaders, its leaders[] each {value,
     * displayValue "Matches: 15, Goals: 13", athlete {id, displayName, team {name}}}), most first; empty without.
     */
    public static List<Leader> leaders(JSONObject statistics) {
        List<Leader> out = new ArrayList<>();
        JSONArray stats = statistics == null ? null : statistics.optJSONArray("stats");
        for (int i = 0; stats != null && i < stats.length(); i++) {
            JSONObject st = stats.optJSONObject(i);
            if (st == null || !"goalsLeaders".equals(st.optString("name"))) continue;
            JSONArray ls = st.optJSONArray("leaders");
            for (int j = 0; ls != null && j < ls.length(); j++) {
                JSONObject l = ls.optJSONObject(j);
                JSONObject a = l == null ? null : l.optJSONObject("athlete");
                if (a == null) continue;
                Matcher m = GOALS_IN.matcher(l.optString("displayValue", ""));
                int goals = m.find() ? Integer.parseInt(m.group(1)) : (int) Math.round(l.optDouble("value", -1));
                if (goals <= 0) continue;
                JSONObject team = a.optJSONObject("team");
                out.add(new Leader(a.optString("id"), a.optString("displayName"), team == null ? "" : team.optString("shortDisplayName", team.optString("name", "")), goals));
            }
        }
        out.sort((x, y) -> Integer.compare(y.goals, x.goals));
        return out;
    }

    /**
     * Pure: a club's results in the competition before a game (schedule rows {id, date, home id, home name, home goals,
     * away id, away name, away goals, state}, oldest first), the game itself and any not finished left out.
     */
    public static List<Result> results(List<String[]> schedule, String teamId, String gameId) {
        List<Result> out = new ArrayList<>();
        if (schedule == null || teamId == null) return out;
        for (String[] r : schedule) {
            if (r == null || r.length < 9 || !"post".equals(r[8]) || r[0].equals(gameId)) continue;
            int hg, ag;
            try {
                hg = Integer.parseInt(r[4].trim());
                ag = Integer.parseInt(r[7].trim());
            } catch (NumberFormatException e) {
                continue;
            }
            if (teamId.equals(r[2])) out.add(new Result(hg, ag));
            else if (teamId.equals(r[5])) out.add(new Result(ag, hg));
        }
        return out;
    }
}
