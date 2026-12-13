package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The match centre's reads of ESPN's public football feeds, the same on the TV and the phone: a game's summary (its key
 * events each with the moment it happened, wall clock and match clock; the commentary's VAR decisions and minutes added;
 * the box score's stats; both line-ups with their formations; the competition's table; the status) and a competition's
 * scoreboard for the other scores. Everything here is as the feed has it now, ahead of the picture: PictureSync decides
 * what of it the picture has reached. Pure: the tests read a saved summary through it.
 */
public final class MatchFeed {
    private MatchFeed() { }

    static final String SITE = "https://site.api.espn.com/apis/site/v2/sports/soccer/";

    /** The summary's address for a game. */
    public static String summaryUrl(String slug, String id) {
        return SITE + slug + "/summary?event=" + id;
    }

    /** A competition's scoreboard (today's games) for the other scores. */
    public static String scoreboardUrl(String slug) {
        return SITE + slug + "/scoreboard";
    }

    // ---- what happened -------------------------------------------------------------------------------------------------

    /** The kinds of event: what happened in play, and the marks of the halves (a half starting, ending). */
    public static final String GOAL = "goal", OWN_GOAL = "own", PEN_MISS = "penmiss", YELLOW = "yellow", RED = "red",
            SUB = "sub", VAR = "var", START = "start", END = "end";

    /** The sides: neither, home, away. */
    public static final int NONE = 0, HOME = 1, AWAY = 2;

    /** One thing that happened, as the feed has it. */
    public static final class Event {
        /** ESPN's own id (the key it is kept by: a goal taken back by VAR goes from the feed). */
        public String id = "", kind = "";
        /** Its half (1 to 4, 5 the shootout), and the side it counts for (an own goal: the side it is given to). */
        public int period, side;
        /** The match clock in seconds as given (held at a half's end through its added time: 2700 for "45'+2'"). */
        public double secs;
        /** The minute as the feed words it ("58'", "45'+2'"). */
        public String minute = "";
        /** When it happened, wall clock ms (0: not given). */
        public long wall;
        /** The player; the second one (the assist for a goal, the one going off for a substitution); a note. */
        public String player = "", other = "", note = "";

        /** Whether it is a goal (a side's score goes up). */
        public boolean goal() {
            return GOAL.equals(kind) || OWN_GOAL.equals(kind);
        }

        /** Whether it marks a half starting or ending rather than something in play. */
        public boolean mark() {
            return START.equals(kind) || END.equals(kind);
        }
    }

    /** One side: ESPN's id, its names and colours, its formation and its line-up (LineupsBar.P_* rows). */
    public static final class Side {
        public String id = "", name = "", shortName = "", abbrev = "", colour = "", alt = "", formation = "";
        public final List<String[]> lineup = new ArrayList<>();
    }

    /** The stats the match centre shows, ESPN's names, in order, with their words. */
    public static final String[][] STATS = {{"possessionPct", "Possession"}, {"totalShots", "Shots"},
            {"shotsOnTarget", "On target"}, {"wonCorners", "Corners"}, {"foulsCommitted", "Fouls"}, {"offsides", "Offsides"},
            {"saves", "Saves"}, {"yellowCards", "Yellow cards"}, {"redCards", "Red cards"}};

    /** A game's summary as read. */
    public static final class Summary {
        public String gameId = "", slug = "", league = "", venue = "";
        public final Side home = new Side(), away = new Side();
        /** The score the feed has now (ahead of the picture: never shown as it is). */
        public int homeScore, awayScore;
        /** The status: ESPN's name, state ("pre", "in", "post"), period, clock in seconds, short words; MatchEnd's reading of it. */
        public String status = "", state = "", detail = "";
        public int period, phase = MatchEnd.PLAYING;
        public double clock;
        /** Everything that happened, oldest first: the key events and the commentary's VAR decisions. */
        public final List<Event> events = new ArrayList<>();
        /** The stats by ESPN's name: {home, away} as given ("58.2", "12"). */
        public final Map<String, String[]> stats = new LinkedHashMap<>();
        /** The minutes added put up in each half (and each of extra time's), -1 until they are. */
        public final int[] added = {-1, -1, -1, -1};
        /** The competition's table as it stood (ESPN keeps a live game out of it); null without one. */
        public List<FullTime.Club> table;

        /** The side by ESPN's team id (NONE for neither). */
        public int sideOf(String teamId) {
            if (teamId == null || teamId.isEmpty()) return NONE;
            return teamId.equals(home.id) ? HOME : teamId.equals(away.id) ? AWAY : NONE;
        }

        public boolean over() {
            return phase == MatchEnd.OVER;
        }
    }

    /** "2026-12-12T17:50:55Z" as ms; 0 when it can't be read. */
    public static long wall(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            return Instant.parse(s).toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static final Pattern ADDED = Pattern.compile("announced (\\d{1,2}) minutes? of added time", Pattern.CASE_INSENSITIVE);

    /** Pure: a summary from ESPN's answer; whatever could be read (never null). */
    public static Summary summary(JSONObject root, String slug, String id) {
        Summary s = new Summary();
        s.slug = slug == null ? "" : slug;
        s.gameId = id == null ? "" : id;
        if (root == null) return s;
        try {
            header(root, s);
            rosters(root, s);
            keyEvents(root.optJSONArray("keyEvents"), s);
            commentary(root.optJSONArray("commentary"), s);
            boxscore(root.optJSONObject("boxscore"), s);
            s.table = table(root.optJSONObject("standings"), s.home.id, s.away.id);
            JSONObject info = root.optJSONObject("gameInfo");
            JSONObject venue = info == null ? null : info.optJSONObject("venue");
            if (venue != null) s.venue = venue.optString("fullName", "");
        } catch (RuntimeException ignored) {
            // what was read so far
        }
        // the events in the order they happened: by half, then wall clock (else the match clock), as given otherwise
        List<Event> ev = new ArrayList<>(s.events);
        java.util.Collections.sort(ev, (a, b) -> {
            if (a.period != b.period) return Integer.compare(a.period, b.period);
            if (a.wall > 0 && b.wall > 0 && a.wall != b.wall) return Long.compare(a.wall, b.wall);
            return Double.compare(a.secs, b.secs);
        });
        s.events.clear();
        s.events.addAll(ev);
        return s;
    }

    private static void header(JSONObject root, Summary s) {
        JSONObject header = root.optJSONObject("header");
        JSONObject league = header == null ? null : header.optJSONObject("league");
        if (league != null) s.league = league.optString("name", "");
        JSONArray comps = header == null ? null : header.optJSONArray("competitions");
        JSONObject comp = comps != null && comps.length() > 0 ? comps.optJSONObject(0) : null;
        if (comp == null) return;
        JSONArray cs = comp.optJSONArray("competitors");
        for (int i = 0; cs != null && i < cs.length(); i++) {
            JSONObject t = cs.optJSONObject(i);
            if (t == null) continue;
            boolean home = "home".equals(t.optString("homeAway"));
            Side side = home ? s.home : s.away;
            JSONObject team = t.optJSONObject("team");
            if (team != null) {
                side.id = team.optString("id", t.optString("id", ""));
                side.name = team.optString("displayName", "");
                side.shortName = team.optString("shortDisplayName", side.name);
                side.abbrev = team.optString("abbreviation", "");
                side.colour = team.optString("color", "");
                side.alt = team.optString("alternateColor", "");
            } else {
                side.id = t.optString("id", "");
            }
            int score = number(t.optString("score", "0"));
            if (home) s.homeScore = score;
            else s.awayScore = score;
        }
        JSONObject st = comp.optJSONObject("status");
        JSONObject type = st == null ? null : st.optJSONObject("type");
        if (st != null) {
            s.period = st.optInt("period", 0);
            s.clock = st.optDouble("clock", 0);
            if (Double.isNaN(s.clock)) s.clock = 0;
        }
        if (type != null) {
            s.status = type.optString("name", "");
            s.state = type.optString("state", "");
            s.detail = type.optString("shortDetail", type.optString("detail", ""));
            s.phase = MatchEnd.espn(s.status, s.state, type.optBoolean("completed"), s.detail);
        }
    }

    private static void rosters(JSONObject root, Summary s) {
        JSONArray rs = root.optJSONArray("rosters");
        for (int i = 0; rs != null && i < rs.length(); i++) {
            JSONObject r = rs.optJSONObject(i);
            if (r == null) continue;
            Side side = "home".equals(r.optString("homeAway")) ? s.home : s.away;
            side.formation = r.optString("formation", "");
            JSONObject uniform = r.optJSONObject("uniform");
            if (uniform != null && !uniform.optString("color").isEmpty()) {
                side.colour = uniform.optString("color");
                if (!uniform.optString("alternateColor").isEmpty()) side.alt = uniform.optString("alternateColor");
            }
            JSONArray players = r.optJSONArray("roster");
            for (int p = 0; players != null && p < players.length(); p++) {
                JSONObject pl = players.optJSONObject(p);
                if (pl != null) side.lineup.add(player(pl));
            }
        }
    }

    /**
     * Pure: one player as LineupsBar's rows hold them: {number, name, position, "1" starter / "0" bench, place in the
     * formation, short name, "", "", "", "", "", ESPN's id}. What he has done in the game (on, off, goals, cards) is left out:
     * the match centre marks it from the events the picture has reached.
     */
    static String[] player(JSONObject pl) {
        JSONObject a = pl.optJSONObject("athlete");
        JSONObject pos = pl.optJSONObject("position");
        String name = a == null ? "" : a.optString("displayName", "");
        String last = a == null ? "" : a.optString("lastName", "");
        String shortName = a == null ? "" : a.optString("shortName", "");
        if (last.isEmpty()) last = shortName.matches("^\\p{L}\\. .+") ? shortName.substring(3) : shortName.isEmpty() ? name : shortName;
        boolean starter = pl.optBoolean("starter");
        return new String[]{pl.optString("jersey", ""), name, pos == null ? "" : pos.optString("abbreviation", ""),
                starter ? "1" : "0", starter ? pl.optString("formationPlace", "") : "", last, "", "", "", "", "",
                a == null ? "" : a.optString("id", "")};
    }

    private static void keyEvents(JSONArray key, Summary s) {
        for (int i = 0; key != null && i < key.length(); i++) {
            JSONObject k = key.optJSONObject(i);
            if (k == null) continue;
            JSONObject type = k.optJSONObject("type");
            String t = type == null ? "" : type.optString("type", type.optString("text", "")).toLowerCase(Locale.ROOT);
            String words = type == null ? "" : type.optString("text", "");
            Event e = new Event();
            e.id = k.optString("id", "");
            JSONObject period = k.optJSONObject("period");
            e.period = period == null ? 0 : period.optInt("number", 0);
            JSONObject clock = k.optJSONObject("clock");
            e.secs = clock == null ? 0 : clock.optDouble("value", 0);
            if (Double.isNaN(e.secs)) e.secs = 0;
            e.minute = clock == null ? "" : clock.optString("displayValue", "");
            e.wall = wall(k.optString("wallclock", ""));
            JSONObject team = k.optJSONObject("team");
            e.side = team == null ? NONE : s.sideOf(team.optString("id", ""));
            JSONArray who = k.optJSONArray("participants");
            e.player = athlete(who, 0);
            e.other = athlete(who, 1);
            if (!kind(t, words, e)) continue;
            if (e.id.isEmpty()) e.id = e.kind + "|" + e.period + "|" + e.minute + "|" + e.player;
            if (e.period <= 0) e.period = Whistle.periodOf((long) e.secs);
            s.events.add(e);
        }
    }

    /**
     * Pure: what an event of ESPN's type (its slug, "goal---header", and its words, "Goal - Header") is, set on e; false
     * for one the match centre leaves out (a delay in play, a pass, a kick-off of a period it marks from its start).
     */
    static boolean kind(String type, String words, Event e) {
        String t = type == null ? "" : type.toLowerCase(Locale.ROOT);
        if (t.isEmpty()) t = words == null ? "" : words.toLowerCase(Locale.ROOT).replace(' ', '-');
        if (t.contains("delay")) return false;
        if (t.equals("kickoff") || t.equals("kick-off")) {
            e.kind = START;
            if (e.period <= 0) e.period = 1;
            e.side = NONE;
            e.player = e.other = "";
            return true;
        }
        if (t.startsWith("start-") || t.startsWith("start ")) {
            e.kind = START;
            e.side = NONE;
            e.player = e.other = "";
            return true;
        }
        if (t.equals("halftime") || t.startsWith("end-") || t.contains("full-time") || t.equals("fulltime")
                || t.startsWith("end ")) {
            e.kind = END;
            e.side = NONE;
            e.player = e.other = "";
            return true;
        }
        if (t.contains("own-goal") || t.contains("own goal")) {
            e.kind = OWN_GOAL;
            e.note = "Own goal";
            return true;
        }
        if (t.startsWith("penalty")) {
            if (t.contains("scored")) {
                e.kind = GOAL;
                e.note = "Penalty";
                return true;
            }
            if (t.contains("missed") || t.contains("saved")) {
                e.kind = PEN_MISS;
                e.note = t.contains("saved") ? "Penalty saved" : "Penalty missed";
                return true;
            }
            return false;
        }
        if (t.contains("goal") && !t.contains("kick")) {
            e.kind = GOAL;
            if (t.contains("header")) e.note = "Header";
            else if (t.contains("free-kick")) e.note = "Free kick";
            else if (t.contains("penalty")) e.note = "Penalty";
            else if (t.contains("volley")) e.note = "Volley";
            return true;
        }
        if (t.contains("yellow-red") || t.contains("second-yellow") || t.contains("red-card") || t.equals("red card")) {
            e.kind = RED;
            if (t.contains("yellow")) e.note = "Second yellow";
            return true;
        }
        if (t.contains("yellow")) {
            e.kind = YELLOW;
            return true;
        }
        if (t.contains("substitution")) {
            e.kind = SUB;
            return true;
        }
        if (t.startsWith("var")) {
            e.kind = VAR;
            return true;
        }
        return false;
    }

    private static String athlete(JSONArray who, int i) {
        if (who == null || who.length() <= i) return "";
        JSONObject p = who.optJSONObject(i);
        JSONObject a = p == null ? null : p.optJSONObject("athlete");
        return a == null ? "" : a.optString("displayName", "");
    }

    /** The commentary's VAR decisions (the key events have none) and the minutes added each half. */
    private static void commentary(JSONArray com, Summary s) {
        for (int i = 0; com != null && i < com.length(); i++) {
            JSONObject c = com.optJSONObject(i);
            if (c == null) continue;
            String text = c.optString("text", "");
            Matcher m = ADDED.matcher(text);
            if (m.find()) {
                JSONObject time = c.optJSONObject("time");
                double v = time == null ? 0 : time.optDouble("value", 0);
                // "announced" at 45:00 is the first half's; at 90:00 the second's; at 105:00 extra time's first, 120:00 its second
                int half = v >= 7200 ? 4 : v >= 6300 ? 3 : v >= 5400 ? 2 : 1;
                int n = number(m.group(1));
                if (n >= 0 && n < 20) s.added[half - 1] = n;
                continue;
            }
            JSONObject play = c.optJSONObject("play");
            JSONObject type = play == null ? null : play.optJSONObject("type");
            String t = type == null ? "" : type.optString("type", "").toLowerCase(Locale.ROOT);
            if (!t.startsWith("var")) continue;
            Event e = new Event();
            e.kind = VAR;
            e.id = "var|" + play.optString("id", String.valueOf(c.optInt("sequence", i)));
            JSONObject period = play.optJSONObject("period");
            e.period = period == null ? 0 : period.optInt("number", 0);
            JSONObject clock = play.optJSONObject("clock");
            e.secs = clock == null ? 0 : clock.optDouble("value", 0);
            if (Double.isNaN(e.secs)) e.secs = 0;
            e.minute = clock == null ? "" : clock.optString("displayValue", "");
            if (e.period <= 0) e.period = Whistle.periodOf((long) e.secs);
            e.wall = wall(play.optString("wallclock", ""));
            e.note = varWords(text.isEmpty() ? play.optString("text", "") : text);
            JSONArray who = play.optJSONArray("participants");
            e.player = athlete(who, 0);
            s.events.add(e);
        }
    }

    /** Pure: VAR's decision in a few words: "VAR Decision: Goal Manchester City 2-3 Chelsea (Cole Palmer)." to "Goal stands". */
    static String varWords(String text) {
        String t = text == null ? "" : text.trim();
        String low = t.toLowerCase(Locale.ROOT);
        if (low.contains("no goal") || low.contains("disallowed") || low.contains("overturned")) return "Goal ruled out";
        if (low.contains("no penalty")) return "No penalty";
        if (low.contains("penalty")) return "Penalty given";
        if (low.contains("red card") && (low.contains("no red") || low.contains("cancel") || low.contains("rescind"))) return "Red card taken back";
        if (low.contains("red card")) return "Red card";
        if (low.contains("goal")) return "Goal stands";
        return "VAR check";
    }

    private static void boxscore(JSONObject box, Summary s) {
        JSONArray bt = box == null ? null : box.optJSONArray("teams");
        if (bt == null) return;
        Map<String, String> h = new HashMap<>(), a = new HashMap<>();
        for (int i = 0; i < bt.length(); i++) {
            JSONObject t = bt.optJSONObject(i);
            if (t == null) continue;
            JSONObject team = t.optJSONObject("team");
            int side = s.sideOf(team == null ? "" : team.optString("id", ""));
            if (side == NONE) side = i == 0 ? HOME : AWAY;
            Map<String, String> into = side == HOME ? h : a;
            JSONArray st = t.optJSONArray("statistics");
            for (int k = 0; st != null && k < st.length(); k++) {
                JSONObject x = st.optJSONObject(k);
                if (x != null && !x.optString("name").isEmpty()) into.put(x.optString("name"), x.optString("displayValue", ""));
            }
        }
        for (String[] want : STATS) {
            String hv = h.get(want[0]), av = a.get(want[0]);
            if (hv == null || av == null) continue;
            s.stats.put(want[0], new String[]{hv, av});
        }
    }

    /** Pure: the summary's standings (one group's entries: a name, an id and figures each) as the table; null without both clubs. */
    static List<FullTime.Club> table(JSONObject standings, String homeId, String awayId) {
        JSONArray groups = standings == null ? null : standings.optJSONArray("groups");
        for (int g = 0; groups != null && g < groups.length(); g++) {
            JSONObject grp = groups.optJSONObject(g);
            JSONObject st = grp == null ? null : grp.optJSONObject("standings");
            JSONArray entries = st == null ? null : st.optJSONArray("entries");
            List<FullTime.Club> out = new ArrayList<>();
            boolean h = false, a = false;
            for (int i = 0; entries != null && i < entries.length(); i++) {
                JSONObject e = entries.optJSONObject(i);
                if (e == null) continue;
                FullTime.Club c = new FullTime.Club();
                Object team = e.opt("team");
                if (team instanceof JSONObject) {
                    JSONObject t = (JSONObject) team;
                    c.id = t.optString("id", e.optString("id", ""));
                    c.name = t.optString("displayName", "");
                    c.shortName = t.optString("shortDisplayName", c.name);
                } else {
                    c.id = e.optString("id", "");
                    c.name = team == null ? "" : String.valueOf(team);
                    c.shortName = c.name;
                }
                Map<String, Double> v = new HashMap<>();
                JSONArray stats = e.optJSONArray("stats");
                for (int k = 0; stats != null && k < stats.length(); k++) {
                    JSONObject x = stats.optJSONObject(k);
                    if (x != null) v.put(x.optString("name"), x.optDouble("value", 0));
                }
                c.p = n(v, "gamesPlayed");
                c.pts = n(v, "points");
                c.gf = v.containsKey("pointsFor") ? n(v, "pointsFor") : n(v, "pointDifferential");
                c.ga = v.containsKey("pointsFor") ? n(v, "pointsAgainst") : 0;
                c.rank = v.containsKey("rank") ? n(v, "rank") : i + 1;
                h |= c.id.equals(homeId);
                a |= c.id.equals(awayId);
                out.add(c);
            }
            if (h && a) {
                out.sort((x, y) -> Integer.compare(x.rank, y.rank));
                return out;
            }
        }
        return null;
    }

    private static int n(Map<String, Double> v, String k) {
        Double d = v.get(k);
        return d == null || d.isNaN() ? 0 : (int) Math.round(d);
    }

    static int number(String v) {
        try {
            return Integer.parseInt(v == null ? "" : v.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    // ---- the other scores ------------------------------------------------------------------------------------------------

    /** Another game of the competition today, as its scoreboard has it now. */
    public static final class Other {
        public String id = "", home = "", away = "", homeId = "", awayId = "", detail = "", state = "";
        /** Each side's three letters ("ARS"), for the strip of other scores; "" when the feed has none. */
        public String homeAbbr = "", awayAbbr = "";
        public int homeScore, awayScore;
        public long kickoff;
        /** Its latest goal's minute when it came in the last read ("63'"), "" otherwise. */
        public String goal = "";

        public boolean live() {
            return "in".equals(state);
        }
    }

    /** Pure: the games on a competition's scoreboard, but the one being watched (skip). */
    public static List<Other> scoreboard(JSONObject root, String skip) {
        List<Other> out = new ArrayList<>();
        JSONArray events = root == null ? null : root.optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject ev = events.optJSONObject(i);
            if (ev == null || ev.optString("id").equals(skip)) continue;
            JSONArray comps = ev.optJSONArray("competitions");
            JSONObject comp = comps != null && comps.length() > 0 ? comps.optJSONObject(0) : null;
            if (comp == null) continue;
            Other o = new Other();
            o.id = ev.optString("id", "");
            o.kickoff = wall(seconds(ev.optString("date", "")));
            JSONArray cs = comp.optJSONArray("competitors");
            for (int k = 0; cs != null && k < cs.length(); k++) {
                JSONObject t = cs.optJSONObject(k);
                if (t == null) continue;
                JSONObject team = t.optJSONObject("team");
                String name = team == null ? "" : team.optString("shortDisplayName", team.optString("displayName", ""));
                String id = team == null ? t.optString("id", "") : team.optString("id", t.optString("id", ""));
                int score = number(t.optString("score", "0"));
                String abbr = team == null ? "" : team.optString("abbreviation", "");
                if ("home".equals(t.optString("homeAway"))) {
                    o.homeAbbr = abbr;
                    o.home = name;
                    o.homeId = id;
                    o.homeScore = score;
                } else {
                    o.awayAbbr = abbr;
                    o.away = name;
                    o.awayId = id;
                    o.awayScore = score;
                }
            }
            JSONObject st = comp.optJSONObject("status");
            if (st == null) st = ev.optJSONObject("status");
            JSONObject type = st == null ? null : st.optJSONObject("type");
            if (type != null) {
                o.state = type.optString("state", "");
                o.detail = type.optString("shortDetail", "");
            }
            out.add(o);
        }
        // live first, then those over, then those to come (by kick-off)
        out.sort((a, b) -> {
            int ra = rank(a), rb = rank(b);
            return ra != rb ? Integer.compare(ra, rb) : Long.compare(a.kickoff, b.kickoff);
        });
        return out;
    }

    /** Pure: ESPN's "2026-12-12T17:30Z" with its seconds ("2026-12-12T17:30:00Z"), as Instant reads it. */
    static String seconds(String date) {
        return date != null && date.matches(".*T\\d\\d:\\d\\dZ$") ? date.substring(0, date.length() - 1) + ":00Z" : date;
    }

    private static int rank(Other o) {
        return o.live() ? 0 : "post".equals(o.state) ? 1 : 2;
    }

    /** Pure: the other games read now, each marked with a goal since the read before (was: by id, null for the first read). */
    public static void goalsSince(List<Other> now, Map<String, int[]> was) {
        if (now == null) return;
        for (Other o : now) {
            int[] w = was == null ? null : was.get(o.id);
            o.goal = w != null && o.live() && (o.homeScore + o.awayScore) > (w[0] + w[1]) ? "GOAL" : "";
        }
    }
}
