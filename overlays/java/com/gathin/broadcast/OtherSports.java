package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The sports beyond football a family can turn on in Sports ("More sports" on both apps): each competition's fixtures and
 * results, and its table (a league's standings, a tour's rankings, a tournament's leaderboard, Formula 1's constructors and
 * calendar), with the competition's logo and each team's crest or player's flag. All from ESPN's public JSON, as the rest
 * of Sports reads it; only the addresses that answered when this was written are listed (ALL).
 *
 * <p>Each feed is read off the main thread, one request a competition; what it gave is kept small (the games and rows, not
 * ESPN's whole answer) in memory and in a file in the app's cache folder, so a page opens on what was read last and reads
 * again behind it (kept, then games or table). Nothing is on until the family ticks it: each app keeps the ticks its own
 * way.
 */
public final class OtherSports {
    private OtherSports() {}

    static final String SITE = "https://site.api.espn.com/apis/site/v2/sports/", V2 = "https://site.api.espn.com/apis/v2/sports/";
    /** Cricket has no scoreboard of its own on ESPN: one feed lists every series' matches around today. */
    static final String CRICKET_FEED = "https://site.web.api.espn.com/apis/v2/scoreboard/header?sport=cricket";
    /** An entry's games come from cricket's one feed (not a scoreboard path). */
    static final String CRICKET = "cricket";

    /** What an entry's table is. */
    public static final int NONE = 0, STANDINGS = 1, RANKINGS = 2, LEADERBOARD = 3, FIGHTERS = 4, F1_TEAMS = 5, F1_CALENDAR = 6;

    private static final String LOGOS = "https://a.espncdn.com/i/teamlogos/leagues/500/";
    private static final String[][] RUGBY = {{"P", "gamesPlayed"}, {"W", "gamesWon"}, {"D", "gamesDrawn"}, {"L", "gamesLost"},
            {"+/-", "pointsDifference"}, {"BP", "bonusPoints"}, {"Pts", "points"}};
    private static final String[][] GRIDIRON = {{"W", "wins"}, {"L", "losses"}, {"T", "ties"}, {"Pct", "winPercent"},
            {"+/-", "pointDifferential"}, {"Strk", "streak"}};
    private static final String[][] HOOPS = {{"W", "wins"}, {"L", "losses"}, {"Pct", "winPercent"}, {"GB", "gamesBehind"}, {"Strk", "streak"}};
    private static final String[][] HOCKEY = {{"GP", "gamesPlayed"}, {"W", "wins"}, {"L", "losses"}, {"OTL", "otLosses"},
            {"+/-", "pointsDiff"}, {"Pts", "points"}};
    private static final String[][] CRICKET_COLS = {{"P", "matchesPlayed"}, {"W", "matchesWon"}, {"L", "matchesLost"}, {"D", "matchesDraw"},
            {"NR", "noresult"}, {"NRR", "netrr"}, {"Pts", "matchPoints"}};

    /** One competition (or tour) that can be turned on. */
    public static final class Entry {
        /** What its tick is kept under, and what its games' keys start with ("rugby.prem"). */
        public final String key;
        /** Its sport, the heading it is listed under ("Rugby union"); its own name ("Premiership"); its logo's address or "". */
        public final String sport, name, logo;
        /** ESPN's path for its games ("rugby/267979"), CRICKET for cricket's feed, "" when it lists none. */
        public final String games;
        /** What its table is (NONE for none) and ESPN's path for it; a league's columns (their heads and ESPN's names). */
        public final int table;
        public final String tablePath;
        final String[][] cols;

        Entry(String key, String sport, String name, String logo, String games, int table, String tablePath, String[][] cols) {
            this.key = key;
            this.sport = sport;
            this.name = name;
            this.logo = logo;
            this.games = games;
            this.table = table;
            this.tablePath = tablePath;
            this.cols = cols;
        }

        public boolean hasGames() {
            return !games.isEmpty();
        }

        public boolean hasTable() {
            return table != NONE;
        }

        /** Pure: what ticking it shows, for its row in the list. */
        public String shows() {
            String t = table == STANDINGS ? "table" : table == RANKINGS || table == FIGHTERS ? "rankings" : table == LEADERBOARD ? "leaderboard"
                    : table == F1_TEAMS ? "constructors' standings" : table == F1_CALENDAR ? "race calendar" : "";
            if (hasGames()) return t.isEmpty() ? "Fixtures and results" : "Fixtures, results and " + t;
            return t.isEmpty() ? "" : t.substring(0, 1).toUpperCase(Locale.UK) + t.substring(1);
        }

        /** Pure: its name short enough for a game's row in a list ("URC", "Test match"), else its name. */
        public String rowName() {
            return "rugby.urc".equals(key) ? "URC" : "rugby.tests".equals(key) ? "Test match" : "rugby.prem".equals(key) ? "Prem Rugby" : name;
        }

        /** Pure: what its table is called where tables are listed ("ATP rankings", "PGA Tour leaderboard", "Premiership"). */
        public String tableName() {
            return table == LEADERBOARD ? name + " leaderboard" : name;
        }
    }

    /** Everything that can be turned on, in the order it is listed (by sport). */
    public static final Entry[] ALL = {
            new Entry("rugby.sixnations", "Rugby union", "Six Nations",
                    "https://a.espncdn.com/guid/3c68c9b2-7e7c-3a78-9f96-cb954d22809d/logos/default-dark.png", "rugby/180659", STANDINGS, "rugby/180659", RUGBY),
            new Entry("rugby.prem", "Rugby union", "Premiership",
                    "https://a.espncdn.com/guid/b207ec86-a61d-31fc-8834-4777d50755aa/logos/default-dark.png", "rugby/267979", STANDINGS, "rugby/267979", RUGBY),
            new Entry("rugby.urc", "Rugby union", "United Rugby Championship", "", "rugby/270557", STANDINGS, "rugby/270557", RUGBY),
            new Entry("rugby.champions", "Rugby union", "Champions Cup", "", "rugby/271937", STANDINGS, "rugby/271937", RUGBY),
            new Entry("rugby.tests", "Rugby union", "Internationals", "", "rugby/289234", NONE, "", null),
            new Entry("league.nrl", "Rugby league", "NRL", LOGOS + "nrl.png", "rugby-league/3", STANDINGS, "rugby-league/3", RUGBY),
            new Entry("cricket", "Cricket", "Cricket", "", CRICKET, NONE, "", null),
            new Entry("cricket.county", "Cricket", "County Championship", "", "", STANDINGS, "cricket/8052", CRICKET_COLS),
            new Entry("cricket.blast", "Cricket", "Vitality Blast", "", "", STANDINGS, "cricket/8053", CRICKET_COLS),
            new Entry("cricket.ipl", "Cricket", "Indian Premier League", "https://a.espncdn.com/i/leaguelogos/cricket/500/8048.png", "", STANDINGS,
                    "cricket/8048", CRICKET_COLS),
            new Entry("cricket.bbl", "Cricket", "Big Bash League", "https://a.espncdn.com/i/leaguelogos/cricket/500/8044.png", "", STANDINGS,
                    "cricket/8044", CRICKET_COLS),
            new Entry("nfl", "American football", "NFL", LOGOS + "nfl.png", "football/nfl", STANDINGS, "football/nfl", GRIDIRON),
            new Entry("nba", "Basketball", "NBA", LOGOS + "nba.png", "basketball/nba", STANDINGS, "basketball/nba", HOOPS),
            new Entry("nhl", "Ice hockey", "NHL", "https://a.espncdn.com/i/teamlogos/leagues/500-dark/nhl.png", "hockey/nhl", STANDINGS, "hockey/nhl", HOCKEY),
            new Entry("mlb", "Baseball", "MLB", LOGOS + "mlb.png", "baseball/mlb", STANDINGS, "baseball/mlb", HOOPS),
            new Entry("tennis.atp", "Tennis", "ATP rankings", "", "", RANKINGS, "tennis/atp", null),
            new Entry("tennis.wta", "Tennis", "WTA rankings", "", "", RANKINGS, "tennis/wta", null),
            new Entry("golf.pga", "Golf", "PGA Tour", "https://a.espncdn.com/combiner/i?img=/i/teamlogos/leagues/500/pgatour.png", "", LEADERBOARD, "golf/pga", null),
            new Entry("golf.dpworld", "Golf", "DP World Tour", "https://a.espncdn.com/combiner/i?img=/i/espn/teamlogos/500/european_tour.png", "",
                    LEADERBOARD, "golf/eur", null),
            new Entry("f1.calendar", "Formula 1", "F1 calendar", LOGOS + "f1.png", "", F1_CALENDAR, "racing/f1", null),
            new Entry("f1.teams", "Formula 1", "F1 constructors", LOGOS + "f1.png", "", F1_TEAMS, "racing/f1", null),
            new Entry("ufc", "UFC", "UFC rankings", LOGOS + "ufc.png", "", FIGHTERS, "mma/ufc", null),
    };

    /** Pure: the entry kept under key, null for none. */
    public static Entry of(String key) {
        for (Entry e : ALL) if (e.key.equals(key)) return e;
        return null;
    }

    /** The preference a tick is kept under in each app's competitions file ("more.rugby.prem"): off until it is ticked. */
    public static String pref(String key) {
        return "more." + key;
    }

    /** Pure: the entries ticked, in ALL's order; prefs: each app's competitions file as read (null: none). */
    public static List<Entry> ticked(Map<String, ?> prefs) {
        List<Entry> out = new ArrayList<>();
        if (prefs == null) return out;
        for (Entry e : ALL) if (Boolean.TRUE.equals(prefs.get(pref(e.key)))) out.add(e);
        return out;
    }

    // ---- what is read -----------------------------------------------------------------------------------------------------

    /** One game: its two sides with their crests, the score, how far on, when and where. */
    public static final class Fixture {
        public String id = "", entry = "", comp = "", compLogo = "";
        public String home = "", away = "", homeShort = "", awayShort = "", homeLogo = "", awayLogo = "";
        /** Each side's colour as ESPN has it ("1c9b36"), "" for none. */
        public String homeColour = "", awayColour = "";
        /** The scores as written ("24", "378/5"), "" before the start. */
        public String homeScore = "", awayScore = "";
        /** pre, in or post; how far on in a few letters ("67'", "FT", "Final/OT", "Postponed"); a line about it ("India won by 154 runs"). */
        public String state = "pre", detail = "", note = "", venue = "";
        public long start;
        public boolean homeWin, awayWin;

        public boolean live() {
            return "in".equals(state);
        }

        public boolean over() {
            return "post".equals(state);
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("id", id).put("entry", entry).put("comp", comp).put("compLogo", compLogo)
                    .put("home", home).put("away", away).put("homeShort", homeShort).put("awayShort", awayShort)
                    .put("homeLogo", homeLogo).put("awayLogo", awayLogo).put("homeColour", homeColour).put("awayColour", awayColour)
                    .put("homeScore", homeScore).put("awayScore", awayScore).put("state", state).put("detail", detail)
                    .put("note", note).put("venue", venue).put("start", start).put("homeWin", homeWin).put("awayWin", awayWin);
        }

        static Fixture from(JSONObject o) {
            Fixture f = new Fixture();
            f.id = o.optString("id");
            f.entry = o.optString("entry");
            f.comp = o.optString("comp");
            f.compLogo = o.optString("compLogo");
            f.home = o.optString("home");
            f.away = o.optString("away");
            f.homeShort = o.optString("homeShort");
            f.awayShort = o.optString("awayShort");
            f.homeLogo = o.optString("homeLogo");
            f.awayLogo = o.optString("awayLogo");
            f.homeColour = o.optString("homeColour");
            f.awayColour = o.optString("awayColour");
            f.homeScore = o.optString("homeScore");
            f.awayScore = o.optString("awayScore");
            f.state = o.optString("state", "pre");
            f.detail = o.optString("detail");
            f.note = o.optString("note");
            f.venue = o.optString("venue");
            f.start = o.optLong("start");
            f.homeWin = o.optBoolean("homeWin");
            f.awayWin = o.optBoolean("awayWin");
            return f;
        }
    }

    /** A table: a league's standings, a tour's rankings, a leaderboard or a calendar, as rows under column heads. */
    public static final class Table {
        public String entry = "", title = "", note = "";
        /** The columns' heads after the name ("P", "W", "Pts"). */
        public String[] heads = new String[0];
        public final List<Row> rows = new ArrayList<>();

        JSONObject json() throws JSONException {
            JSONArray rs = new JSONArray();
            for (Row r : rows) {
                rs.put(new JSONObject().put("rank", r.rank).put("name", r.name).put("logo", r.logo).put("group", r.group)
                        .put("flag", r.flag).put("dim", r.dim).put("cells", new JSONArray(java.util.Arrays.asList(r.cells))));
            }
            return new JSONObject().put("entry", entry).put("title", title).put("note", note)
                    .put("heads", new JSONArray(java.util.Arrays.asList(heads))).put("rows", rs);
        }

        static Table from(JSONObject o) {
            Table t = new Table();
            t.entry = o.optString("entry");
            t.title = o.optString("title");
            t.note = o.optString("note");
            t.heads = strings(o.optJSONArray("heads"));
            JSONArray rs = o.optJSONArray("rows");
            for (int i = 0; rs != null && i < rs.length(); i++) {
                JSONObject x = rs.optJSONObject(i);
                if (x == null) continue;
                Row r = new Row();
                r.rank = x.optString("rank");
                r.name = x.optString("name");
                r.logo = x.optString("logo");
                r.group = x.optString("group");
                r.flag = x.optBoolean("flag");
                r.dim = x.optBoolean("dim");
                r.cells = strings(x.optJSONArray("cells"));
                t.rows.add(r);
            }
            return t;
        }
    }

    /** One row: its place, the team or player with a crest or a flag, and a value under each head. */
    public static final class Row {
        public String rank = "", name = "", logo = "", group = "";
        /** The logo is a country's flag (drawn small, square), not a crest; the row is past or out (drawn fainter). */
        public boolean flag, dim;
        public String[] cells = new String[0];
    }

    private static String[] strings(JSONArray a) {
        String[] out = new String[a == null ? 0 : a.length()];
        for (int i = 0; i < out.length; i++) out[i] = a.optString(i);
        return out;
    }

    // ---- addresses --------------------------------------------------------------------------------------------------------

    /** Pure: where an entry's games on a day are read. */
    public static String gamesUrl(Entry e, LocalDate day) {
        if (CRICKET.equals(e.games)) return CRICKET_FEED;
        return SITE + e.games + "/scoreboard?dates=" + day.format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    /** Pure: where an entry's table is read. */
    public static String tableUrl(Entry e) {
        switch (e.table) {
            case STANDINGS:
            case F1_TEAMS:
                return V2 + e.tablePath + "/standings";
            case RANKINGS:
            case FIGHTERS:
                return SITE + e.tablePath + "/rankings";
            case LEADERBOARD:
            case F1_CALENDAR:
                return SITE + e.tablePath + "/scoreboard";
            default:
                return "";
        }
    }

    /** ESPN's day for its scoreboards runs from about this hour GMT to the same hour the next day. */
    static final int ESPN_DAY_FROM_GMT = 6;

    /**
     * Pure: the days whose games can be on now: the device's own day, the day in GMT when that is another, and before
     * ESPN_DAY_FROM_GMT in the morning GMT the day before too (an American night's games are still on ESPN's yesterday).
     */
    public static List<LocalDate> days(long now, ZoneId zone) {
        List<LocalDate> out = new ArrayList<>();
        Instant at = Instant.ofEpochMilli(now);
        ZonedDateTime utc = at.atZone(ZoneOffset.UTC);
        LocalDate own = at.atZone(zone).toLocalDate(), gmt = utc.toLocalDate();
        out.add(own);
        if (!gmt.equals(own)) out.add(gmt);
        LocalDate espn = gmt.minusDays(1);
        if (utc.getHour() < ESPN_DAY_FROM_GMT && !out.contains(espn)) out.add(espn);
        return out;
    }

    // ---- pure: the feeds as games and tables ---------------------------------------------------------------------------------

    /** Pure: a team sport's scoreboard (rugby, the NFL, the NBA, the NHL, MLB) as an entry's games, in ESPN's order. */
    public static List<Fixture> games(JSONObject root, Entry e) {
        List<Fixture> out = new ArrayList<>();
        JSONArray events = root == null ? null : root.optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject ev = events.optJSONObject(i);
            JSONArray comps = ev == null ? null : ev.optJSONArray("competitions");
            JSONObject c = comps == null || comps.length() == 0 ? null : comps.optJSONObject(0);
            if (c == null) continue;
            Fixture f = new Fixture();
            f.id = ev.optString("id");
            f.entry = e.key;
            f.comp = e.name;
            f.compLogo = e.logo;
            f.start = time(ev.optString("date"));
            JSONObject st = c.optJSONObject("status");
            if (st == null) st = ev.optJSONObject("status");
            JSONObject type = st == null ? null : st.optJSONObject("type");
            f.state = type == null ? "pre" : type.optString("state", "pre");
            String name = type == null ? "" : type.optString("name"), brief = type == null ? "" : type.optString("shortDetail", type.optString("detail"));
            boolean off = name.contains("POSTPON") || name.contains("CANCEL") || name.contains("ABANDON");
            if (off) f.detail = name.contains("POSTPON") ? "Postponed" : name.contains("CANCEL") ? "Cancelled" : "Abandoned";
            else if (f.live()) f.detail = brief.isEmpty() && st != null ? st.optString("displayClock") : brief;
            // before the start ESPN's words are a date in America's style: the page says when itself
            else if (f.over()) f.detail = brief;
            JSONObject venue = c.optJSONObject("venue");
            if (venue != null) f.venue = venue.optString("fullName");
            JSONArray notes = c.optJSONArray("notes");
            if (notes != null && notes.length() > 0 && notes.optJSONObject(0) != null) f.note = notes.optJSONObject(0).optString("headline");
            JSONArray cs = c.optJSONArray("competitors");
            for (int k = 0; cs != null && k < cs.length(); k++) {
                JSONObject x = cs.optJSONObject(k);
                JSONObject t = x == null ? null : x.optJSONObject("team");
                if (t == null) continue;
                boolean home = "home".equals(x.optString("homeAway"));
                String full = t.optString("displayName"), brief2 = t.optString("shortDisplayName", full), logo = t.optString("logo");
                // a rugby side ESPN lists without its crest: the crest is at its number all the same
                if (logo.isEmpty() && e.games.startsWith("rugby") && !t.optString("id").isEmpty()) {
                    logo = "https://a.espncdn.com/i/teamlogos/rugby/teams/500/" + t.optString("id") + ".png";
                }
                String score = off || "pre".equals(f.state) ? "" : x.optString("score");
                if (home) {
                    f.home = full;
                    f.homeShort = brief2;
                    f.homeLogo = logo;
                    f.homeScore = score;
                    f.homeWin = x.optBoolean("winner");
                    f.homeColour = t.optString("color");
                } else {
                    f.away = full;
                    f.awayShort = brief2;
                    f.awayLogo = logo;
                    f.awayScore = score;
                    f.awayWin = x.optBoolean("winner");
                    f.awayColour = t.optString("color");
                }
            }
            if (f.home.isEmpty() || f.away.isEmpty()) continue;
            out.add(f);
        }
        return out;
    }

    /**
     * Pure: cricket's feed as games: every series' matches it lists, each under its series' name ("Big Bash League"), the
     * scores as cricket writes them ("378/5"), the result's line as its note ("India Women won by 154 runs").
     */
    public static List<Fixture> cricket(JSONObject root, Entry e) {
        List<Fixture> out = new ArrayList<>();
        JSONArray sports = root == null ? null : root.optJSONArray("sports");
        JSONObject sport = sports == null || sports.length() == 0 ? null : sports.optJSONObject(0);
        JSONArray leagues = sport == null ? null : sport.optJSONArray("leagues");
        for (int i = 0; leagues != null && i < leagues.length(); i++) {
            JSONObject l = leagues.optJSONObject(i);
            JSONArray events = l == null ? null : l.optJSONArray("events");
            for (int k = 0; events != null && k < events.length(); k++) {
                JSONObject ev = events.optJSONObject(k);
                if (ev == null) continue;
                Fixture f = new Fixture();
                f.id = ev.optString("id");
                f.entry = e.key;
                f.comp = l.optString("name", l.optString("abbreviation", e.name));
                f.compLogo = e.logo;
                f.start = time(ev.optString("date"));
                f.state = ev.optString("status", "pre");
                JSONObject full = ev.optJSONObject("fullStatus");
                JSONObject type = full == null ? null : full.optJSONObject("type");
                String summary = full == null ? "" : full.optString("summary");
                String title = ev.optString("title", ev.optString("description"));
                f.note = !summary.isEmpty() && !"pre".equals(f.state) ? summary : title;
                if (f.live()) {
                    String brief = type == null ? "" : type.optString("shortDetail", type.optString("description"));
                    f.detail = brief.isEmpty() || brief.length() > 12 ? "Live" : brief;
                } else if (f.over()) {
                    f.detail = "Result";
                }
                f.venue = ev.optString("location");
                JSONArray cs = ev.optJSONArray("competitors");
                for (int n = 0; cs != null && n < cs.length(); n++) {
                    JSONObject x = cs.optJSONObject(n);
                    if (x == null) continue;
                    boolean home = "home".equals(x.optString("homeAway")) || !x.has("homeAway") && n == 0;
                    String name = x.optString("displayName", x.optString("name")), abbr = x.optString("abbreviation");
                    String score = "pre".equals(f.state) ? "" : innings(x.optString("score"));
                    String colour = x.optString("color").replace("#", "");
                    if (home) {
                        f.home = name;
                        f.homeShort = abbr;
                        f.homeLogo = x.optString("logo");
                        f.homeScore = score;
                        f.homeWin = x.optBoolean("winner");
                        f.homeColour = colour;
                    } else {
                        f.away = name;
                        f.awayShort = abbr;
                        f.awayLogo = x.optString("logo");
                        f.awayScore = score;
                        f.awayWin = x.optBoolean("winner");
                        f.awayColour = colour;
                    }
                }
                if (f.home.isEmpty() || f.away.isEmpty()) continue;
                out.add(f);
            }
        }
        return out;
    }

    /** Pure: a cricket score without its overs and target ("224 (38.3/50 ov, target 379)": "224"). */
    static String innings(String score) {
        if (score == null) return "";
        int at = score.indexOf('(');
        return (at < 0 ? score : score.substring(0, at)).trim();
    }

    /** Pure: the games of a list that fall on a day in a zone (a game on now counts for today, whenever it began). */
    public static List<Fixture> onDay(List<Fixture> all, LocalDate day, ZoneId zone, LocalDate today) {
        List<Fixture> out = new ArrayList<>();
        for (Fixture f : all) {
            LocalDate d = Instant.ofEpochMilli(f.start).atZone(zone).toLocalDate();
            if (d.equals(day) || f.live() && day.equals(today)) out.add(f);
        }
        return out;
    }

    /**
     * Pure: a league's standings as a table: each group ESPN gives (a conference, a pool) in turn under its name, the rows
     * in their places, a value under each of the entry's columns (a column no row has a value for is left out).
     */
    public static Table standings(JSONObject root, Entry e) {
        Table t = new Table();
        t.entry = e.key;
        t.title = e.name;
        if (root == null) return t;
        List<JSONObject> groups = new ArrayList<>();
        JSONArray children = root.optJSONArray("children");
        for (int i = 0; children != null && i < children.length(); i++) if (children.optJSONObject(i) != null) groups.add(children.optJSONObject(i));
        if (groups.isEmpty() && root.optJSONObject("standings") != null) groups.add(root);
        String[][] cols = e.cols == null ? new String[0][] : e.cols;
        List<String[]> cells = new ArrayList<>();
        for (JSONObject g : groups) {
            JSONObject st = g.optJSONObject("standings");
            JSONArray entries = st == null ? null : st.optJSONArray("entries");
            if (t.note.isEmpty() && st != null) t.note = st.optString("seasonDisplayName");
            List<Row> rows = new ArrayList<>();
            List<String[]> mine = new ArrayList<>();
            List<Integer> places = new ArrayList<>();
            for (int i = 0; entries != null && i < entries.length(); i++) {
                JSONObject x = entries.optJSONObject(i);
                JSONObject team = x == null ? null : x.optJSONObject("team");
                if (team == null) continue;
                Map<String, String> stats = stats(x.optJSONArray("stats"));
                Row r = new Row();
                r.name = team.optString("displayName", team.optString("name"));
                JSONArray logos = team.optJSONArray("logos");
                r.logo = logos != null && logos.length() > 0 && logos.optJSONObject(0) != null ? logos.optJSONObject(0).optString("href") : team.optString("logo");
                r.group = groups.size() > 1 ? g.optString("name") : "";
                String place = stats.containsKey("rank") ? stats.get("rank") : stats.containsKey("playoffSeed") ? stats.get("playoffSeed") : "";
                int p = number(place);
                places.add(p > 0 ? p : Integer.MAX_VALUE);
                r.rank = p > 0 ? String.valueOf(p) : "";
                String[] row = new String[cols.length];
                for (int k = 0; k < cols.length; k++) row[k] = stats.containsKey(cols[k][1]) ? stats.get(cols[k][1]) : "";
                rows.add(r);
                mine.add(row);
            }
            // in their places (ESPN's order where it gives none)
            Integer[] order = new Integer[rows.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            java.util.Arrays.sort(order, (a, b) -> {
                int c = Integer.compare(places.get(a), places.get(b));
                return c != 0 ? c : Integer.compare(a, b);
            });
            for (int i = 0; i < order.length; i++) {
                Row r = rows.get(order[i]);
                if (r.rank.isEmpty()) r.rank = String.valueOf(i + 1);
                t.rows.add(r);
                cells.add(mine.get(order[i]));
            }
        }
        // the columns any row has a value for
        List<Integer> keep = new ArrayList<>();
        for (int k = 0; k < cols.length; k++) {
            boolean any = false;
            for (String[] row : cells) any |= !row[k].isEmpty();
            if (any) keep.add(k);
        }
        t.heads = new String[keep.size()];
        for (int k = 0; k < keep.size(); k++) t.heads[k] = cols[keep.get(k)][0];
        for (int i = 0; i < t.rows.size(); i++) {
            String[] row = new String[keep.size()];
            for (int k = 0; k < row.length; k++) row[k] = cells.get(i)[keep.get(k)];
            t.rows.get(i).cells = row;
        }
        return t;
    }

    private static Map<String, String> stats(JSONArray a) {
        Map<String, String> out = new HashMap<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject s = a.optJSONObject(i);
            if (s == null) continue;
            String name = s.optString("name"), v = s.optString("displayValue", s.optString("value"));
            if (!name.isEmpty() && !out.containsKey(name)) out.put(name, v);
        }
        return out;
    }

    private static int number(String s) {
        try {
            return s == null || s.isEmpty() ? 0 : (int) Math.round(Double.parseDouble(s));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Pure: a tennis tour's rankings as a table of at most max: each player's flag, points, and places moved since last week. */
    public static Table rankings(JSONObject root, Entry e, int max) {
        Table t = new Table();
        t.entry = e.key;
        t.title = e.name;
        t.heads = new String[]{"Points", "Move"};
        JSONArray lists = root == null ? null : root.optJSONArray("rankings");
        JSONObject list = lists == null || lists.length() == 0 ? null : lists.optJSONObject(0);
        if (list == null) return t;
        long at = time(list.optString("update"));
        if (at > 0) t.note = "Updated " + dayMonth(Instant.ofEpochMilli(at).atZone(ZoneOffset.UTC).toLocalDate());
        JSONArray ranks = list.optJSONArray("ranks");
        for (int i = 0; ranks != null && i < ranks.length() && t.rows.size() < max; i++) {
            JSONObject x = ranks.optJSONObject(i);
            JSONObject a = x == null ? null : x.optJSONObject("athlete");
            if (a == null) continue;
            Row r = new Row();
            int now = x.optInt("current"), was = x.optInt("previous");
            r.rank = now > 0 ? String.valueOf(now) : String.valueOf(t.rows.size() + 1);
            r.name = a.optString("displayName");
            r.logo = flag(a);
            r.flag = true;
            r.cells = new String[]{thousands(x.optDouble("points", 0)), move(was, now)};
            t.rows.add(r);
        }
        return t;
    }

    /** Pure: places moved up ("+2") or down ("-1") since last time, "" for none (or not known). */
    static String move(int was, int now) {
        if (was <= 0 || now <= 0 || was == now) return "";
        return was > now ? "+" + (was - now) : "-" + (now - was);
    }

    /** Pure: points as a whole number with its thousands marked ("10,350"), "" for none. */
    static String thousands(double v) {
        if (v <= 0) return "";
        return String.format(Locale.UK, "%,d", Math.round(v));
    }

    /** An athlete's flag: ESPN gives its address as a word in the rankings and as an object in the scoreboards. */
    private static String flag(JSONObject athlete) {
        Object f = athlete.opt("flag");
        if (f instanceof JSONObject) return ((JSONObject) f).optString("href");
        return f instanceof String ? (String) f : "";
    }

    /**
     * Pure: UFC's rankings as a table: each list ESPN gives under its name (the pound-for-pound lists, each division),
     * a fighter's flag and record, at most each a list and most rows in all.
     */
    public static Table fighters(JSONObject root, Entry e, int each, int most) {
        Table t = new Table();
        t.entry = e.key;
        t.title = e.name;
        t.heads = new String[]{"Record"};
        JSONArray lists = root == null ? null : root.optJSONArray("rankings");
        for (int i = 0; lists != null && i < lists.length() && t.rows.size() < most; i++) {
            JSONObject list = lists.optJSONObject(i);
            JSONArray ranks = list == null ? null : list.optJSONArray("ranks");
            String group = listName(list == null ? "" : list.optString("name"));
            boolean champions = group.toLowerCase(Locale.UK).contains("champion");
            for (int k = 0; ranks != null && k < ranks.length() && k < each && t.rows.size() < most; k++) {
                JSONObject x = ranks.optJSONObject(k);
                JSONObject a = x == null ? null : x.optJSONObject("athlete");
                if (a == null) continue;
                Row r = new Row();
                int now = x.optInt("current");
                r.rank = champions ? "C" : now > 0 ? String.valueOf(now) : String.valueOf(k + 1);
                r.name = a.optString("displayName");
                r.logo = flag(a);
                r.flag = true;
                r.group = group;
                r.cells = new String[]{x.optString("recordSummary")};
                t.rows.add(r);
            }
        }
        return t;
    }

    /** Pure: a ranking list's name as a heading ("Men's Pound for Pound Rankings": "Men's pound for pound"). */
    static String listName(String name) {
        String n = name == null ? "" : name;
        int at = n.indexOf('(');
        if (at > 0) n = n.substring(0, at);
        n = n.replace(" Rankings", "").replace(" Division", "").trim();
        if (n.isEmpty()) return n;
        return n.substring(0, 1) + n.substring(1).replace("Pound for Pound", "pound for pound").replace(" Champions", " champion");
    }

    /**
     * Pure: a golf tour's scoreboard as its tournament's leaderboard of at most max: the one being played, else the first
     * listed; each player's place (tied places as a leaderboard writes them, "T3"), flag, score to par and rounds.
     */
    public static Table leaderboard(JSONObject root, Entry e, int max) {
        Table t = new Table();
        t.entry = e.key;
        t.title = e.name;
        JSONArray events = root == null ? null : root.optJSONArray("events");
        JSONObject ev = null;
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject x = events.optJSONObject(i);
            if (x == null) continue;
            if (ev == null) ev = x;
            JSONObject type = x.optJSONObject("status") == null ? null : x.optJSONObject("status").optJSONObject("type");
            if (type != null && "in".equals(type.optString("state"))) {
                ev = x;
                break;
            }
        }
        if (ev == null) return t;
        t.title = ev.optString("name", ev.optString("shortName", e.name));
        JSONObject type = ev.optJSONObject("status") == null ? null : ev.optJSONObject("status").optJSONObject("type");
        String state = type == null ? "pre" : type.optString("state", "pre");
        long start = time(ev.optString("date"));
        t.note = "pre".equals(state) ? (start > 0 ? "Starts " + dayMonth(Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC).toLocalDate()) : "")
                : type.optString("shortDetail", type.optString("description"));
        JSONArray comps = ev.optJSONArray("competitions");
        JSONObject c = comps == null || comps.length() == 0 ? null : comps.optJSONObject(0);
        JSONArray cs = c == null ? null : c.optJSONArray("competitors");
        List<JSONObject> players = new ArrayList<>();
        for (int i = 0; cs != null && i < cs.length(); i++) if (cs.optJSONObject(i) != null) players.add(cs.optJSONObject(i));
        players.sort((x, y) -> Integer.compare(x.optInt("order", 999), y.optInt("order", 999)));
        int rounds = 0;
        String lastScore = null;
        int lastPos = 0;
        List<String[]> lines = new ArrayList<>();
        for (int i = 0; i < players.size() && t.rows.size() < max; i++) {
            JSONObject x = players.get(i);
            JSONObject a = x.optJSONObject("athlete");
            if (a == null) continue;
            String score = x.optString("score");
            int pos = score.equals(lastScore) ? lastPos : i + 1;
            boolean tied = score.equals(lastScore) || i + 1 < players.size() && score.equals(players.get(i + 1).optString("score"));
            lastScore = score;
            lastPos = pos;
            Row r = new Row();
            r.rank = (tied ? "T" : "") + pos;
            r.name = a.optString("displayName");
            r.logo = flag(a);
            r.flag = true;
            JSONArray ls = x.optJSONArray("linescores");
            String[] line = new String[1 + (ls == null ? 0 : Math.min(4, ls.length()))];
            line[0] = score;
            for (int k = 1; k < line.length; k++) {
                JSONObject l = ls.optJSONObject(k - 1);
                // a round's strokes ("68"), else as ESPN writes it
                double strokes = l == null ? 0 : l.optDouble("value", 0);
                line[k] = l == null ? "" : strokes > 0 ? String.valueOf(Math.round(strokes)) : l.optString("displayValue");
            }
            rounds = Math.max(rounds, line.length - 1);
            lines.add(line);
            t.rows.add(r);
        }
        t.heads = new String[1 + rounds];
        t.heads[0] = "Par";
        for (int k = 1; k <= rounds; k++) t.heads[k] = "R" + k;
        for (int i = 0; i < t.rows.size(); i++) {
            String[] cells = new String[1 + rounds];
            for (int k = 0; k < cells.length; k++) cells[k] = k < lines.get(i).length ? lines.get(i)[k] : "";
            t.rows.get(i).cells = cells;
        }
        return t;
    }

    /** Pure: Formula 1's constructors' championship (the standings' second list) as a table: place, team, points. */
    public static Table f1Teams(JSONObject root, Entry e) {
        Table t = new Table();
        t.entry = e.key;
        t.title = "Constructors' championship";
        t.heads = new String[]{"Pts"};
        JSONArray children = root == null ? null : root.optJSONArray("children");
        for (int i = 0; children != null && i < children.length(); i++) {
            JSONObject g = children.optJSONObject(i);
            if (g == null || !g.optString("name").toLowerCase(Locale.UK).contains("constructor")) continue;
            JSONObject st = g.optJSONObject("standings");
            JSONArray entries = st == null ? null : st.optJSONArray("entries");
            if (st != null && st.optInt("season") > 0) t.note = String.valueOf(st.optInt("season"));
            for (int k = 0; entries != null && k < entries.length(); k++) {
                JSONObject x = entries.optJSONObject(k);
                JSONObject team = x == null ? null : x.optJSONObject("team");
                if (team == null) continue;
                Map<String, String> stats = stats(x.optJSONArray("stats"));
                Row r = new Row();
                r.rank = stats.containsKey("rank") ? stats.get("rank") : String.valueOf(t.rows.size() + 1);
                r.name = team.optString("displayName", team.optString("name"));
                String pts = stats.containsKey("points") ? stats.get("points") : stats.containsKey("championshipPts") ? stats.get("championshipPts") : "";
                r.cells = new String[]{pts};
                t.rows.add(r);
            }
        }
        return t;
    }

    /**
     * Pure: Formula 1's season from its scoreboard's calendar as a table: each Grand Prix in order with its weekend's days
     * ("6–8 Mar"), those already run drawn fainter, and the next one named in the note.
     */
    public static Table f1Calendar(JSONObject root, Entry e, ZoneId zone, long now) {
        Table t = new Table();
        t.entry = e.key;
        t.title = "Formula 1 calendar";
        t.heads = new String[]{"When"};
        JSONArray leagues = root == null ? null : root.optJSONArray("leagues");
        JSONObject league = leagues == null || leagues.length() == 0 ? null : leagues.optJSONObject(0);
        JSONArray cal = league == null ? null : league.optJSONArray("calendar");
        String next = "";
        for (int i = 0; cal != null && i < cal.length(); i++) {
            JSONObject x = cal.optJSONObject(i);
            if (x == null) continue;
            long from = time(x.optString("startDate")), to = time(x.optString("endDate"));
            Row r = new Row();
            r.rank = String.valueOf(t.rows.size() + 1);
            r.name = x.optString("label");
            r.dim = to > 0 && to < now;
            String when = from <= 0 ? "" : span(Instant.ofEpochMilli(from).atZone(zone).toLocalDate(), Instant.ofEpochMilli(Math.max(from, to)).atZone(zone).toLocalDate());
            r.cells = new String[]{when};
            if (next.isEmpty() && !r.dim) next = "Next: " + r.name + (when.isEmpty() ? "" : " · " + when);
            t.rows.add(r);
        }
        t.note = t.rows.isEmpty() ? "" : next.isEmpty() ? "The season has finished" : next;
        return t;
    }

    /** Pure: "8 Mar". */
    static String dayMonth(LocalDate d) {
        return d.getDayOfMonth() + " " + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.UK);
    }

    /** Pure: a few days as one span: "8 Mar", "6–8 Mar", "28 Feb–1 Mar". */
    static String span(LocalDate from, LocalDate to) {
        if (to == null || !to.isAfter(from)) return dayMonth(from);
        if (from.getMonth() == to.getMonth()) return from.getDayOfMonth() + "–" + dayMonth(to);
        return dayMonth(from) + "–" + dayMonth(to);
    }

    static long time(String iso) {
        try {
            return OffsetDateTime.parse(iso.length() == 17 ? iso.replace("Z", ":00Z") : iso).toInstant().toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Pure: an entry's table from its feed's words (whatever kind its table is); zone and now are the calendar's. */
    public static Table table(JSONObject root, Entry e, ZoneId zone, long now) {
        switch (e.table) {
            case STANDINGS:
                return standings(root, e);
            case RANKINGS:
                return rankings(root, e, RANKS);
            case FIGHTERS:
                return fighters(root, e, 10, 120);
            case LEADERBOARD:
                return leaderboard(root, e, LEADERS);
            case F1_TEAMS:
                return f1Teams(root, e);
            case F1_CALENDAR:
                return f1Calendar(root, e, zone, now);
            default:
                return new Table();
        }
    }

    /** The most players of a tour's rankings and of a leaderboard that are kept. */
    static final int RANKS = 50, LEADERS = 40;

    // ---- reading and keeping ------------------------------------------------------------------------------------------------

    /** A feed's words fetched (the tests put their own here). */
    public interface Getter {
        String get(String url) throws IOException;
    }

    public static volatile Getter getter = url -> new String(Net.get(url, 10_000, 4 << 20), StandardCharsets.UTF_8);
    /** The time now (the tests set it). */
    public static volatile java.util.function.LongSupplier clock = System::currentTimeMillis;

    /** What a feed gave last: when, and its games or its table. */
    private static final class Got {
        final long at;
        final List<Fixture> games;
        final Table table;

        Got(long at, List<Fixture> games, Table table) {
            this.at = at;
            this.games = games;
            this.table = table;
        }
    }

    /** In memory by file name: the last few feeds read (the oldest dropped past MOST_KEPT). */
    private static final Map<String, Got> KEPT = new LinkedHashMap<>(16, 0.75f, true);
    static final int MOST_KEPT = 48;
    /** The files: their folder in the cache, the most a file is read back, how many are kept and for how long. */
    static final String DIR = "sports-more";
    static final long MOST_BYTES = 512 * 1024L, KEEP_MS = 4 * 24 * 3_600_000L;
    static final int MOST_FILES = 80;

    private static String gamesName(Entry e, LocalDate day) {
        return "games-" + e.key + "-" + day.format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    private static String tableName(Entry e) {
        return "table-" + e.key;
    }

    /** An entry's games on a day as kept from the last read (memory, else its file): empty for none. Off the main thread. */
    public static List<Fixture> keptGames(File cacheDir, Entry e, LocalDate day) {
        Got g = kept(cacheDir, gamesName(e, day));
        return g == null || g.games == null ? new ArrayList<>() : g.games;
    }

    /** An entry's table as kept from the last read; null for none. Off the main thread. */
    public static Table keptTable(File cacheDir, Entry e) {
        Got g = kept(cacheDir, tableName(e));
        return g == null ? null : g.table;
    }

    /**
     * An entry's games on a day: as kept when read within freshMs, else read again (and kept); when the feed fails, what
     * was kept before (empty for none). zone: the device's, for cricket's one feed. Off the main thread.
     */
    public static List<Fixture> games(File cacheDir, Entry e, LocalDate day, ZoneId zone, long freshMs) {
        String name = gamesName(e, day);
        Got had = kept(cacheDir, name);
        long now = clock.getAsLong();
        if (had != null && had.games != null && now - had.at < freshMs) return had.games;
        try {
            JSONObject root = new JSONObject(getter.get(gamesUrl(e, day)));
            List<Fixture> got = CRICKET.equals(e.games)
                    ? onDay(cricket(root, e), day, zone, Instant.ofEpochMilli(now).atZone(zone).toLocalDate()) : games(root, e);
            keep(cacheDir, name, new Got(now, got, null));
            return got;
        } catch (IOException | JSONException | RuntimeException failed) {
            return had == null || had.games == null ? new ArrayList<>() : had.games;
        }
    }

    /** An entry's table: as kept when read within freshMs, else read again (and kept); when the feed fails, what was kept (or null). */
    public static Table table(File cacheDir, Entry e, ZoneId zone, long freshMs) {
        String name = tableName(e);
        Got had = kept(cacheDir, name);
        long now = clock.getAsLong();
        if (had != null && had.table != null && now - had.at < freshMs) return had.table;
        try {
            Table got = table(new JSONObject(getter.get(tableUrl(e))), e, zone, now);
            keep(cacheDir, name, new Got(now, null, got));
            return got;
        } catch (IOException | JSONException | RuntimeException failed) {
            return had == null ? null : had.table;
        }
    }

    private static Got kept(File cacheDir, String name) {
        synchronized (KEPT) {
            Got g = KEPT.get(name);
            if (g != null) return g;
        }
        Got g = read(cacheDir, name);
        if (g != null) remember(name, g);
        return g;
    }

    private static void remember(String name, Got g) {
        synchronized (KEPT) {
            KEPT.put(name, g);
            java.util.Iterator<String> it = KEPT.keySet().iterator();
            while (KEPT.size() > MOST_KEPT && it.hasNext()) {
                it.next();
                it.remove();
            }
        }
    }

    private static void keep(File cacheDir, String name, Got g) {
        remember(name, g);
        if (cacheDir == null) return;
        try {
            JSONObject o = new JSONObject().put("at", g.at);
            if (g.games != null) {
                JSONArray a = new JSONArray();
                for (Fixture f : g.games) a.put(f.json());
                o.put("games", a);
            }
            if (g.table != null) o.put("table", g.table.json());
            String body = o.toString();
            if (body.length() > MOST_BYTES) return;
            File dir = new File(cacheDir, DIR);
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            File tmp = new File(dir, name + ".tmp"), f = new File(dir, name + ".json");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) tmp.delete();
        } catch (IOException | JSONException | RuntimeException ignored) {
            // not kept this time: the page reads it again when it opens
        }
    }

    private static Got read(File cacheDir, String name) {
        if (cacheDir == null) return null;
        File f = new File(new File(cacheDir, DIR), name + ".json");
        try {
            if (!f.isFile() || f.length() <= 0 || f.length() > MOST_BYTES) return null;
            JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            List<Fixture> games = null;
            JSONArray a = o.optJSONArray("games");
            if (a != null) {
                games = new ArrayList<>();
                for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) games.add(Fixture.from(a.optJSONObject(i)));
            }
            JSONObject t = o.optJSONObject("table");
            return new Got(o.optLong("at"), games, t == null ? null : Table.from(t));
        } catch (IOException | JSONException | RuntimeException e) {
            return null;
        }
    }

    /** The files let go that are older than KEEP_MS, and the oldest past MOST_FILES. Off the main thread, once a start. */
    public static void prune(File cacheDir) {
        if (cacheDir == null) return;
        File[] files = new File(cacheDir, DIR).listFiles();
        if (files == null) return;
        long now = clock.getAsLong();
        List<File> left = new ArrayList<>();
        for (File f : files) {
            if (now - f.lastModified() > KEEP_MS || f.getName().endsWith(".tmp")) f.delete();
            else left.add(f);
        }
        left.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < left.size() - MOST_FILES; i++) left.get(i).delete();
    }

    /** Tests: nothing kept in memory. */
    public static void forget() {
        synchronized (KEPT) {
            KEPT.clear();
        }
    }
}
