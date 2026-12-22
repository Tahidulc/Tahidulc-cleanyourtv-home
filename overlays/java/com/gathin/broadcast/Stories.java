package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Three cards over the picture that tell the story of the watched game, the same on Homefield TV and the phone (StoryRun
 * says when, StoryArt draws them, StoryView shows them): "How it happened", a goal's card half a minute after the goal
 * reached the picture (the shot's place on a half pitch from FotMob's shot map, its expected goals, the assist as ESPN
 * names it, the scorer's picture); the live table "as it stands", once a game in a league at its most telling moment; and
 * the full-time summary after the whistle (the score, the scorers, possession and shots, the man of the match, the table
 * now). Real figures only: a card, or a part of one, without them is left out.
 *
 * <p>Pure here, for the tests: the shot matched to the goal, the minute read, the line under the card, the table as it
 * stands and when it is worth showing, what the full-time card says, and where a card goes.
 */
public final class Stories {
    private Stories() { }

    // ---- the switches (both apps' board settings, synced as board.story.*) ------------------------------------------------

    /** The preference keys both apps keep them under, in their scoreboard's preferences; on unless switched off. */
    public static final String KEY_REPLAY = "story_replay", KEY_TABLE = "story_table", KEY_FT = "story_ft";
    /** Their names as the family's devices sync them (SYNC.md), each a switch. */
    public static final String SYNC_REPLAY = "board.story.replay", SYNC_TABLE = "board.story.table", SYNC_FT = "board.story.ft";
    /** {key, name, what it does}, as the menus show them. */
    public static final String[][] SWITCHES = {
            {KEY_REPLAY, "Goal replay card", "How a goal happened, half a minute after it"},
            {KEY_TABLE, "Live table", "The table as it stands, once a game, late on or after a big goal"},
            {KEY_FT, "Full-time summary", "The score, scorers, man of the match and the table, after the whistle"}};

    // ---- the timings ---------------------------------------------------------------------------------------------------

    /** A goal's card: this long after the goal reached the picture (its pop-up and the quiet after it first), at most until WAIT. */
    public static final long REPLAY_AFTER_MS = 30_000L, REPLAY_WAIT_MS = 150_000L, REPLAY_MS = 10_000L;
    /** The live table: up this long; after a goal no sooner than this; a goal's big move worth showing for this long. */
    public static final long TABLE_MS = 10_000L, TABLE_AFTER_GOAL_MS = 45_000L, TABLE_GOAL_WAIT_MS = 180_000L;
    /** The live table's minutes: never before NEVER_BEFORE; late on between FROM and TO (tried until LAST). */
    public static final int NEVER_BEFORE = 30, LATE_FROM = 75, LATE_TO = 85, LATE_LAST = 88;
    /** Places a side moves for a goal to bring the table on at once (second half). */
    public static final int BIG_MOVE = 2;
    /** The full-time card: up this long (OK or Back closes it), waited for at most this long after the whistle. */
    public static final long FT_MS = 15_000L, FT_WAIT_MS = 100_000L;
    /** How long the full-time card waits for FotMob's read (its man of the match) before it comes without it. */
    public static final long FT_READ_WAIT_MS = 20_000L;
    /** How long a card may take to be made (its pictures fetched, drawn) before it is let go. */
    public static final long MAKE_MS = 8_000L;
    /** Coming in and going out. */
    public static final long IN_MS = 380L, OUT_MS = 300L;
    /** The kinds of card. */
    public static final String REPLAY = "replay", TABLE = "table", FT = "ft";

    // ---- how it happened -------------------------------------------------------------------------------------------------

    /** One goal in FotMob's shot map: who, when, where (x 0..105 towards the goal, y 0..68), how good, how. */
    public static final class Shot {
        public String name = "", fullName = "";
        public int playerId, minute, added;
        public float x, y;
        public double xg = -1;
        /** FotMob's situation ("RegularPlay", "FromCorner", "SetPiece", "FastBreak", "Penalty", "FreeKick", "ThrowInSetPiece"). */
        public String situation = "";
        /** FotMob's shot type ("LeftFoot", "RightFoot", "Header", "OtherBodyParts"). */
        public String type = "";
        public boolean home, own;
        /** Where it crossed the goal line across the goal (FotMob's goalCrossedY, about 30.3 to 37.7), -1 unknown. */
        public float goalY = -1;
    }

    /** Pure: the goals in FotMob's shots (content.shotmap.shots), oldest first; an own goal for the side it counts for. */
    public static List<Shot> goals(JSONArray shots, int homeTeamId) {
        List<Shot> out = new ArrayList<>();
        for (int i = 0; shots != null && i < shots.length(); i++) {
            JSONObject s = shots.optJSONObject(i);
            if (s == null || !"Goal".equals(s.optString("eventType")) || !s.has("x") || !s.has("y")) continue;
            Shot o = new Shot();
            o.own = s.optBoolean("isOwnGoal");
            o.home = o.own != (s.optInt("teamId") == homeTeamId);
            o.x = (float) s.optDouble("x");
            o.y = (float) s.optDouble("y");
            o.xg = s.isNull("expectedGoals") || !s.has("expectedGoals") ? -1 : s.optDouble("expectedGoals", -1);
            o.situation = s.optString("situation", "");
            o.type = s.optString("shotType", "");
            o.name = s.optString("lastName", "");
            o.fullName = s.optString("fullName", s.optString("playerName", ""));
            if (o.name.isEmpty()) o.name = surname(o.fullName);
            o.playerId = s.optInt("playerId");
            o.minute = s.optInt("min");
            o.added = Math.max(0, s.optInt("minAdded"));
            o.goalY = s.has("goalCrossedY") && !s.isNull("goalCrossedY") ? (float) s.optDouble("goalCrossedY", -1) : -1;
            out.add(o);
        }
        return out;
    }

    /** Pure: a minute as ESPN or the board writes it ("22'", "45'+2", "90+3'") as {minute, added}; null for none. */
    public static int[] minute(String text) {
        if (text == null) return null;
        String t = text.replace('’', '\'').replace(" ", "");
        int plus = t.indexOf('+');
        int m = digits(plus < 0 ? t : t.substring(0, plus));
        if (m < 0) return null;
        int a = plus < 0 ? 0 : Math.max(0, digits(t.substring(plus + 1)));
        return new int[]{m, a};
    }

    private static int digits(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (Character.isDigit(ch)) b.append(ch);
            else if (b.length() > 0) break;
        }
        if (b.length() == 0 || b.length() > 3) return -1;
        return Integer.parseInt(b.toString());
    }

    /**
     * Pure: the goal in FotMob's shots that is this one: its side, its minute (a minute either way: the two count their
     * minutes differently; added time read as such), and its scorer by surname when the board names one (an own goal's
     * name is the one who put it in). The nearest minute wins; null when none is (the card is left out).
     */
    public static Shot match(List<Shot> goals, int minute, int added, String scorer, boolean home) {
        if (goals == null || minute < 0) return null;
        String want = plain(stripMarks(scorer));
        Shot best = null;
        int bestGap = Integer.MAX_VALUE;
        for (Shot s : goals) {
            if (s.home != home) continue;
            int gap = Math.abs(s.minute + s.added - (minute + added));
            if (gap > 1) continue;
            if (!want.isEmpty() && !sameName(want, s.name, s.fullName)) continue;
            if (gap < bestGap) {
                bestGap = gap;
                best = s;
            }
        }
        return best;
    }

    private static boolean sameName(String want, String last, String full) {
        String l = plain(last), f = plain(full);
        if (!l.isEmpty() && (want.equals(l) || want.endsWith(" " + l) || l.endsWith(" " + want))) return true;
        if (!f.isEmpty() && (want.equals(f) || f.endsWith(" " + want) || want.endsWith(" " + surname(f)))) return true;
        return false;
    }

    /** The board's marks on a name taken off ("Havertz (pen)", "Gabriel (OG)"). */
    static String stripMarks(String s) {
        if (s == null) return "";
        int i = s.indexOf(" (");
        return (i > 0 ? s.substring(0, i) : s).trim();
    }

    /** Pure: a name without accents or case, letters and single spaces only. */
    static String plain(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return n.replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Pure: whether two names are the same club ("Riverside" and "Riverside FC", "Man Utd" is not "Man City"). */
    public static boolean sameClub(String a, String b) {
        String x = plain(a).replaceAll("\\b(fc|afc|cf|sc)\\b", "").trim(), y = plain(b).replaceAll("\\b(fc|afc|cf|sc)\\b", "").trim();
        if (x.isEmpty() || y.isEmpty()) return false;
        if (x.equals(y) || x.startsWith(y + " ") || y.startsWith(x + " ")) return true;
        String fx = x.split(" ")[0], fy = y.split(" ")[0];
        return fx.equals(fy) && fx.length() >= 5 && !"manchester".equals(fx);
    }

    /** Pure: a name's last word ("Kofi Mensah": "Mensah"). */
    public static String surname(String full) {
        if (full == null) return "";
        String t = full.trim();
        int i = t.lastIndexOf(' ');
        return i < 0 ? t : t.substring(i + 1);
    }

    /**
     * Pure: who made the goal, as ESPN's summary names it (its events: {minute, what, player, side, key, second player}):
     * the goal's event on that side in that minute (either way) by that scorer, its second player; "" when ESPN names
     * none (the card then has no assist at all, never a made-up one).
     */
    public static String assist(List<String[]> events, String scorer, String minuteText, boolean home) {
        int[] m = minute(minuteText);
        if (events == null || m == null) return "";
        String want = plain(stripMarks(scorer)), side = home ? "home" : "away";
        for (String[] e : events) {
            if (e == null || e.length < 6 || e[1] == null || !e[1].toLowerCase(Locale.ROOT).contains("goal")) continue;
            if (e[1].toLowerCase(Locale.ROOT).contains("own")) continue;
            if (!side.equals(e[3])) continue;
            int[] em = minute(e[0]);
            if (em == null || Math.abs(em[0] + em[1] - m[0] - m[1]) > 1) continue;
            String who = plain(e[2]);
            if (!want.isEmpty() && !(who.equals(want) || who.endsWith(" " + want) || want.endsWith(" " + surname(who)))) continue;
            return e[5] == null ? "" : e[5].trim();
        }
        return "";
    }

    /**
     * Pure: the line under the card, from what FotMob says of the shot and ESPN of the assist: "From a corner · header",
     * "Assisted by Varga · left foot", "Penalty · right foot"; "" when there is nothing to say.
     */
    public static String describe(Shot s, String assister) {
        if (s == null) return "";
        if (s.own) return "Own goal";
        List<String> parts = new ArrayList<>();
        String how;
        switch (s.situation == null ? "" : s.situation) {
            case "FromCorner": how = "From a corner"; break;
            case "SetPiece": how = "From a set piece"; break;
            case "FreeKick": how = "Direct free kick"; break;
            case "FastBreak": how = "On the counter"; break;
            case "Penalty": how = "Penalty"; break;
            case "ThrowInSetPiece": how = "From a throw-in"; break;
            default: how = "";
        }
        if (!how.isEmpty()) parts.add(how);
        String by = assister == null ? "" : surname(assister.trim());
        if (!by.isEmpty() && !"Penalty".equals(how) && !"Direct free kick".equals(how)) {
            parts.add(parts.isEmpty() ? "Assisted by " + by : "assisted by " + by);
        }
        String foot;
        switch (s.type == null ? "" : s.type) {
            case "LeftFoot": foot = "left foot"; break;
            case "RightFoot": foot = "right foot"; break;
            case "Header": foot = "header"; break;
            default: foot = "";
        }
        if (!foot.isEmpty()) {
            boolean box = s.x >= 88.5f && Math.abs(s.y - 34f) <= 20.16f;
            if (!box && !"Penalty".equals(how) && !"Direct free kick".equals(how)) foot = foot + " from outside the box";
            parts.add(foot);
        }
        if (parts.isEmpty()) return "";
        String line = String.join(" · ", parts);
        return Character.toUpperCase(line.charAt(0)) + line.substring(1);
    }

    /** Pure: expected goals as the chip says them ("0.34"); "" when FotMob gives none. */
    public static String xg(double xg) {
        return xg < 0 ? "" : String.format(Locale.UK, "%.2f", xg);
    }

    /**
     * Pure: where a shot sits on the card's half pitch, the goal at the top: {across 0..1 (left to right as the shooter
     * faces the goal), down 0..1 (0 the goal line, 1 the halfway line)}.
     */
    public static float[] onHalf(float x, float y) {
        float across = 1f - Math.max(0f, Math.min(68f, y)) / 68f;
        float down = Math.max(0f, Math.min(52.5f, 105f - x)) / 52.5f;
        return new float[]{across, down};
    }

    /** A goal's card: what it says, every part real (an empty one left off). */
    public static final class Replay {
        public String gameId = "", scorer = "", club = "", minute = "", assist = "", line = "", xg = "", number = "";
        public boolean home;
        public Shot shot;
        /** Where the assist came from on the half pitch ({across, down}), only when a feed gives it; null: the name alone. */
        public float[] assistAt;
        /** ESPN's id for the scorer ("": none), for his picture. */
        public String athlete = "";
    }

    /**
     * Pure: a goal's card from the goal as the board has it ({key, player, minute, side, kind, ESPN id}), FotMob's goals
     * and ESPN's events; null when its shot is not in FotMob's map (the card is left out).
     */
    public static Replay replay(String gameId, String[] goal, int side, String club, List<Shot> goals, List<String[]> events) {
        if (goal == null || goal.length < 3 || side < 1 || side > 2) return null;
        int[] m = minute(goal[2]);
        if (m == null) return null;
        boolean home = side == 1, own = goal.length > 4 && "og".equals(goal[4]);
        Shot s = match(goals, m[0], m[1], goal[1], home);
        if (s == null) return null;
        Replay r = new Replay();
        r.gameId = gameId == null ? "" : gameId;
        r.home = home;
        r.shot = s;
        r.scorer = goal[1] == null || goal[1].isEmpty() ? s.fullName : stripMarks(goal[1]);
        if (!s.fullName.isEmpty() && plain(s.fullName).endsWith(plain(surname(r.scorer)))) r.scorer = s.fullName;
        r.club = club == null ? "" : club;
        r.minute = m[1] > 0 ? m[0] + "'+" + m[1] : m[0] + "'";
        r.assist = own ? "" : assist(events, goal[1], goal[2], home);
        r.line = describe(s, r.assist);
        r.xg = own ? "" : xg(s.xg);
        r.athlete = goal.length > 5 && goal[5] != null ? goal[5] : "";
        return r;
    }

    // ---- the live table ------------------------------------------------------------------------------------------------

    /**
     * Pure: the table from ESPN's summary's standings (its groups' entries: {id, team, stats}) for the group that has both
     * sides, in ESPN's order with its places; null when none has both.
     */
    public static List<FullTime.Club> clubs(JSONObject standings, String homeId, String awayId) {
        JSONArray groups = standings == null ? null : standings.optJSONArray("groups");
        for (int gi = 0; groups != null && gi < groups.length(); gi++) {
            JSONObject g = groups.optJSONObject(gi);
            JSONObject s = g == null ? null : g.optJSONObject("standings");
            JSONArray es = s == null ? null : s.optJSONArray("entries");
            if (es == null) continue;
            List<FullTime.Club> t = new ArrayList<>();
            for (int i = 0; i < es.length(); i++) {
                JSONObject e = es.optJSONObject(i);
                if (e == null) continue;
                FullTime.Club c = new FullTime.Club();
                Object team = e.opt("team");
                c.id = e.optString("id", team instanceof JSONObject ? ((JSONObject) team).optString("id") : "");
                c.name = team instanceof JSONObject ? ((JSONObject) team).optString("displayName") : e.optString("team");
                c.shortName = c.name;
                JSONArray st = e.optJSONArray("stats");
                double rank = -1;
                for (int k = 0; st != null && k < st.length(); k++) {
                    JSONObject o = st.optJSONObject(k);
                    if (o == null) continue;
                    int v = (int) Math.round(o.optDouble("value", 0));
                    switch (o.optString("name")) {
                        case "gamesPlayed": c.p = v; break;
                        case "pointsFor": c.gf = v; break;
                        case "pointsAgainst": c.ga = v; break;
                        case "points": c.pts = v; break;
                        case "rank": rank = v; break;
                        default: break;
                    }
                }
                c.rank = rank > 0 ? (int) rank : t.size() + 1;
                t.add(c);
            }
            if (FullTime.find(t, homeId) != null && FullTime.find(t, awayId) != null) {
                t.sort((x, y) -> Integer.compare(x.rank, y.rank));
                return t;
            }
        }
        return null;
    }

    /** Pure: the table if the score stayed as it is (a live game is not in ESPN's standings), each club's place before it set. */
    public static List<FullTime.Club> asItStands(List<FullTime.Club> base, String homeId, String awayId, int hs, int as) {
        return FullTime.after(base, homeId, awayId, hs, as, false);
    }

    /** Pure: both sides' places as it stands ({home, away}); null without the table or the score. */
    public static int[] places(List<FullTime.Club> base, String homeId, String awayId, int hs, int as) {
        List<FullTime.Club> t = asItStands(base, homeId, awayId, hs, as);
        if (t == null) return null;
        return new int[]{FullTime.find(t, homeId).rank, FullTime.find(t, awayId).rank};
    }

    /** The table's rows on the card: about five. */
    public static final int ROWS = 5;

    /**
     * Pure: about five rows round both sides: one run holding both when they are close enough, else three round the
     * higher one and two round the lower with a gap (null) between. Null when either is not in it.
     */
    public static List<FullTime.Club> slice(List<FullTime.Club> table, String homeId, String awayId) {
        FullTime.Club h = FullTime.find(table, homeId), a = FullTime.find(table, awayId);
        if (h == null || a == null) return null;
        int size = table.size();
        List<FullTime.Club> out = new ArrayList<>();
        if (size <= ROWS) {
            out.addAll(table);
            return out;
        }
        int lo = Math.min(h.rank, a.rank), hi = Math.max(h.rank, a.rank);
        if (hi - lo + 1 <= ROWS) {
            int start = Math.max(1, Math.min(lo - (ROWS - (hi - lo + 1)) / 2, size - ROWS + 1));
            for (int r = start; r < start + ROWS; r++) out.add(table.get(r - 1));
            return out;
        }
        // far apart: the higher side with the rows either side of it, the lower with the row above it
        int s1 = Math.max(1, lo - 1);
        for (int r = s1; r < s1 + 3; r++) out.add(table.get(r - 1));
        out.add(null);
        for (int r = hi - 1; r <= hi; r++) out.add(table.get(r - 1));
        return out;
    }

    /**
     * Pure: whether the live table comes on now, and why ("goal": a second-half goal moved a side BIG_MOVE places or more;
     * "late": between LATE_FROM and LATE_TO with a side's place changed by the score): null for not now. Never off, out of
     * a league, once it has been, or before NEVER_BEFORE minutes.
     */
    public static String tableDue(boolean on, boolean league, boolean shown, int period, int minute, boolean bigMove, boolean moved) {
        if (!on || !league || shown || minute < NEVER_BEFORE || period < 1) return null;
        if (bigMove && period >= 2) return "goal";
        // late on (LATE_FROM to LATE_TO; tried until LATE_LAST when something else was up), only when a place changes
        return period == 2 && minute >= LATE_FROM && minute <= LATE_LAST && moved ? "late" : null;
    }

    /** Pure: whether a goal moved a side BIG_MOVE places or more (places before it and after, {home, away}). */
    public static boolean bigMove(int[] before, int[] after) {
        if (before == null || after == null) return false;
        return Math.abs(before[0] - after[0]) >= BIG_MOVE || Math.abs(before[1] - after[1]) >= BIG_MOVE;
    }

    /** Pure: whether either side's place as it stands is not the one it had before the game. */
    public static boolean moved(List<FullTime.Club> table, String homeId, String awayId) {
        FullTime.Club h = FullTime.find(table, homeId), a = FullTime.find(table, awayId);
        return h != null && a != null && (h.moved() != 0 || a.moved() != 0);
    }

    /** The live table's card: its rows (null a gap), both sides, the line at its head's right ("after Mensah 22'", "78'"). */
    public static final class Table {
        public String gameId = "", homeId = "", awayId = "", note = "";
        public List<FullTime.Club> rows = new ArrayList<>();
        /** The whole table as it stands (SkyTable draws its ten rows round the two clubs from it); empty: rows only. */
        public List<FullTime.Club> all = new ArrayList<>();
        /** Full time: the table as the result leaves it ("THE TABLE NOW"). */
        public boolean over;
    }

    /** Pure: an ordinal ("1st", "2nd", "3rd", "11th", "22nd"). */
    public static String ordinal(int n) {
        int t = n % 100;
        if (t >= 11 && t <= 13) return n + "th";
        switch (n % 10) {
            case 1: return n + "st";
            case 2: return n + "nd";
            case 3: return n + "rd";
            default: return n + "th";
        }
    }

    /** Pure: a goal difference as the table writes it ("+11", "−2", "0"). */
    public static String gd(int d) {
        return d > 0 ? "+" + d : d < 0 ? "−" + (-d) : "0";
    }

    // ---- the full-time card --------------------------------------------------------------------------------------------

    /** The full-time card: every part real, an empty one left off. */
    public static final class Summary {
        public String gameId = "", home = "", away = "", homeLine = "", awayLine = "";
        public int homeGoals, awayGoals;
        public List<String> homeScorers = new ArrayList<>(), awayScorers = new ArrayList<>();
        /** "Possession 54–46 · Shots 14–9", or as much of it as ESPN gives; "" none. */
        public String figures = "";
        /** The man of the match (FotMob's player of the match): name, his line ("Riverside · 1 goal"), rating; "" none. */
        public String motm = "", motmLine = "", rating = "";
        public boolean motmHome;
        public int motmId;
        /** The table now: each side's place and the place before ({home now, home before, away now, away before}); null none. */
        public int[] table;
    }

    /**
     * Pure: each scorer of a side with his minutes, as the card lists them ("Mensah 22', 67'", "Abara (pen) 54'",
     * "Lane (OG) 80'"), in the order they scored, from the board's goals ({key, player, minute, side, kind, id}).
     */
    public static List<String> scorers(List<String[]> goals, boolean home) {
        List<String> names = new ArrayList<>(), out = new ArrayList<>();
        List<StringBuilder> mins = new ArrayList<>();
        String side = home ? "home" : "away";
        if (goals != null) {
            for (String[] g : goals) {
                if (g == null || g.length < 4 || !side.equals(g[3]) || g[1] == null || g[1].isEmpty()) continue;
                String kind = g.length > 4 && g[4] != null ? g[4] : "";
                String name = surname(stripMarks(g[1])) + ("og".equals(kind) ? " (OG)" : "pen".equals(kind) ? " (pen)" : "");
                int[] m = minute(g[2]);
                String min = m == null ? "" : m[1] > 0 ? m[0] + "'+" + m[1] : m[0] + "'";
                int at = names.indexOf(name);
                if (at < 0) {
                    names.add(name);
                    mins.add(new StringBuilder(min));
                } else if (!min.isEmpty()) {
                    StringBuilder b = mins.get(at);
                    if (b.length() > 0) b.append(", ");
                    b.append(min);
                }
            }
        }
        for (int i = 0; i < names.size(); i++) out.add(mins.get(i).length() == 0 ? names.get(i) : names.get(i) + " " + mins.get(i));
        return out;
    }

    /** Pure: "Possession 54–46 · Shots 14–9" from ESPN's figures ({label, home, away}); as much as there is, "" none. */
    public static String figures(List<String[]> stats) {
        String pos = null, shots = null;
        if (stats != null) {
            for (String[] s : stats) {
                if (s == null || s.length < 3 || s[1] == null || s[2] == null || s[1].isEmpty() || s[2].isEmpty()) continue;
                if ("Possession".equalsIgnoreCase(s[0])) pos = Math.round(SideStats.number(s[1])) + "–" + Math.round(SideStats.number(s[2]));
                if ("Shots".equalsIgnoreCase(s[0])) shots = Math.round(SideStats.number(s[1])) + "–" + Math.round(SideStats.number(s[2]));
            }
        }
        List<String> parts = new ArrayList<>();
        if (pos != null) parts.add("Possession " + pos);
        if (shots != null) parts.add("Shots " + shots);
        return String.join("  ·  ", parts);
    }

    /**
     * Pure: what the man of the match did, as the card's line says it: his club, then his goals and assists in this game
     * (the board's goals, ESPN's events' second players): "Riverside · 1 goal, 1 assist"; the club alone without them.
     */
    public static String motmLine(String club, String name, List<String[]> goals, List<String[]> events) {
        String want = plain(surname(name));
        int g = 0, a = 0;
        if (goals != null) {
            for (String[] x : goals) {
                if (x == null || x.length < 2 || x.length > 4 && "og".equals(x[4])) continue;
                if (!want.isEmpty() && plain(surname(stripMarks(x[1]))).equals(want)) g++;
            }
        }
        if (events != null) {
            for (String[] e : events) {
                if (e == null || e.length < 6 || e[1] == null || !e[1].toLowerCase(Locale.ROOT).contains("goal") || e[5] == null) continue;
                if (!want.isEmpty() && plain(surname(e[5])).equals(want)) a++;
            }
        }
        List<String> did = new ArrayList<>();
        if (g > 0) did.add(g + (g == 1 ? " goal" : " goals"));
        if (a > 0) did.add(a + (a == 1 ? " assist" : " assists"));
        String c = club == null ? "" : club;
        if (did.isEmpty()) return c;
        return c.isEmpty() ? String.join(", ", did) : c + " · " + String.join(", ", did);
    }

    /** Pure: a FotMob rating as the chip says it ("8.4"); "" for none. */
    public static String rating(String r) {
        double v = SideStats.number(r);
        return v > 0 && v <= 10 ? String.format(Locale.UK, "%.1f", v) : "";
    }

    /** Pure: the table now after the final score ({home now, home before, away now, away before}); null without a table. */
    public static int[] tableNow(List<FullTime.Club> base, String homeId, String awayId, int hs, int as) {
        List<FullTime.Club> t = asItStands(base, homeId, awayId, hs, as);
        if (t == null) return null;
        FullTime.Club h = FullTime.find(t, homeId), a = FullTime.find(t, awayId);
        return new int[]{h.rank, h.before, a.rank, a.before};
    }

    // ---- where a card goes -----------------------------------------------------------------------------------------------

    /**
     * Pure: where a card w by h goes on a screen sw by sh with the board at (bx, by, bw, bh): the full-time card in the
     * middle; the others beside the board in line with it (its foot for a board in the bottom half, its top for one in the
     * top half), on the side with the most room, a gap between; where neither side has the room, above or under it. In
     * the 5 % safe area, never over the board. {x, y}.
     */
    public static int[] at(boolean middle, int sw, int sh, int bx, int by, int bw, int bh, int w, int h) {
        int mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE);
        if (middle || bw <= 0 || bh <= 0) {
            int x = (sw - w) / 2, y = (sh - h) / 2;
            if (bw > 0 && bh > 0 && overlaps(x, y, w, h, bx, by, bw, bh)) {
                boolean top = by + bh / 2 < sh / 2;
                y = top ? Math.max(y, by + bh + Math.round(sh * 0.03f)) : Math.min(y, by - h - Math.round(sh * 0.03f));
            }
            return new int[]{clamp(x, mx, sw - mx - w), clamp(y, my, sh - my - h)};
        }
        int gap = Math.max(8, Math.round(sh * 0.026f));
        boolean top = by + bh / 2 < sh / 2;
        int roomLeft = bx - gap - mx, roomRight = sw - mx - (bx + bw + gap);
        int y = top ? by : by + bh - h;
        y = clamp(y, my, sh - my - h);
        if (Math.max(roomLeft, roomRight) >= w) {
            int x = roomLeft >= roomRight ? bx - gap - w : bx + bw + gap;
            return new int[]{x, y};
        }
        // no room beside: under a board at the top, above one at the bottom, its near edge in line with the board's
        int x = clamp(bx + bw - w >= mx && bx + bw / 2 > sw / 2 ? bx + bw - w : bx, mx, sw - mx - w);
        int yy = top ? by + bh + gap : by - gap - h;
        return new int[]{x, clamp(yy, my, sh - my - h)};
    }

    private static boolean overlaps(int x, int y, int w, int h, int bx, int by, int bw, int bh) {
        return x < bx + bw && bx < x + w && y < by + bh && by < y + h;
    }

    private static int clamp(int v, int lo, int hi) {
        return hi < lo ? lo : Math.max(lo, Math.min(hi, v));
    }

    /** Pure: a card's size at a screen height: the goal's, the full time's; {w, h} (the table's: tableHeight, TABLE_W). */
    public static int[] size(String kind, int sh) {
        float k = sh / 1080f;
        if (REPLAY.equals(kind)) return new int[]{Math.round(660 * k), Math.round(440 * k)};
        if (TABLE.equals(kind)) return new int[]{Math.round(TABLE_W * k), Math.round(200 * k)};
        return new int[]{Math.round(1080 * k), Math.round(500 * k)};
    }

    /** The live table's width at 1080 high. */
    public static final int TABLE_W = 700;

    /** Pure: the live table's height for its rows (a gap shorter than a row). */
    public static int tableHeight(List<FullTime.Club> rows, int sh) {
        float k = sh / 1080f;
        float h = (56 + 34 + 12) * k;
        if (rows != null) for (FullTime.Club c : rows) h += (c == null ? 26 : 52) * k;
        return Math.round(h);
    }
}
