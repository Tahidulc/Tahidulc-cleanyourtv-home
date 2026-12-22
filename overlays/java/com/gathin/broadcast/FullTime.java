package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The full-time graphics, the same on the TV and the phone: when a followed game ends, a lower third rises from the
 * bottom of the picture with the league table as that result leaves it (the places each club moved, both clubs
 * lit), then a second with the match's stats (possession, shots, on target, expected goals, corners, fouls, cards), each
 * about twelve seconds. Drawn by fulltime.html over the picture, with the scoreboard on or off; nothing of the launcher's
 * pop-ups for the game's full time or table shows over Homefield TV meanwhile (BoardAlert.decide with its hold).
 *
 * <p>Everything here is pure: the table around both clubs, the places moved, the stats' layout from ESPN's boxscore and
 * FotMob's stats, the timing, what may show and when. FullTimeFeed reads the feeds.
 */
public final class FullTime {
    private FullTime() { }

    // ---- the timing ---------------------------------------------------------------------------------------------------

    /** How long each lower third stays up (from its rise to the start of its slide down), its slide down, and the beat between. */
    public static final long TABLE_MS = 12_000L, STATS_MS = 12_000L, OUT_MS = 600L, GAP_MS = 300L;
    /** How long a due graphic waits for a clear picture (a pop-up, the guide) before it is let go. */
    public static final long WAIT_MS = 3 * 60_000L;
    /** The table's rows around both clubs: at most, at least (a short table shows all it has). */
    public static final int ROWS_MAX = 7, ROWS_MIN = 5;

    /** One lower third's place in the run: kind ("table", "stats"), when it rises, how long it stays, and its slide down. */
    public static final class Seg {
        public final String kind;
        public final long at, show, out;

        Seg(String kind, long at, long show, long out) {
            this.kind = kind;
            this.at = at;
            this.show = show;
            this.out = out;
        }

        public long end() {
            return at + show + out;
        }
    }

    /** Pure: the run, the table first and the stats after it; only what there is to show (null: nothing). */
    public static List<Seg> run(boolean table, boolean stats) {
        List<Seg> out = new ArrayList<>();
        long at = 0;
        if (table) {
            out.add(new Seg("table", at, TABLE_MS, OUT_MS));
            at += TABLE_MS + OUT_MS + GAP_MS;
        }
        if (stats) out.add(new Seg("stats", at, STATS_MS, OUT_MS));
        return out;
    }

    /** Pure: how long the whole run lasts, in ms. */
    public static long length(List<Seg> run) {
        return run == null || run.isEmpty() ? 0 : run.get(run.size() - 1).end();
    }

    /** Pure: whether a graphic due since dueAt is still worth showing at now (it waited for a clear picture). */
    public static boolean fresh(long dueAt, long now) {
        long age = now - dueAt;
        return age < 0 || age <= WAIT_MS;
    }

    // ---- what may show -------------------------------------------------------------------------------------------------

    /**
     * Pure: whether the full-time graphics are wanted: their own switch (on unless the family switched it off) and the
     * launcher's Notifications switch for full time when the hand-over gave one (BoardAlert.allowed "ft"; none: the
     * family's defaults). The live table's own switch (off as a pop-up) has no part: this graphic replaces that pop-up.
     */
    public static boolean wanted(boolean own, Map<String, Boolean> switches) {
        return own && BoardAlert.allowed(switches, "ft");
    }

    /**
     * Pure: whether it shows now, by the one rule for where the overlays show (InChannel). On the TV that is the plain
     * full-screen live picture, nothing of the app's over it; the scoreboard being on or off has no part.
     */
    public static boolean shows(boolean front, boolean fullScreen, boolean live, boolean covered) {
        return InChannel.shows(front, fullScreen, live, covered);
    }

    /** Pure: what a full-time moment of the game's phase change brings: whether the run is due ("full": as the whistle reaches the picture). */
    public static boolean due(String momentKind, boolean fresh) {
        return "full".equals(momentKind) && fresh;
    }

    /**
     * Pure: whether the launcher's own alert of this kind for alertGame is let go because the graphics are on it: its full
     * time and its table (the live table) while a run is due, up or just done for that game (holdGame).
     */
    public static boolean holds(String holdGame, String alertGame, String kind) {
        return holdGame != null && holdGame.equals(alertGame) && ("ft".equals(kind) || "table".equals(kind));
    }

    // ---- the table ----------------------------------------------------------------------------------------------------

    /** A club's line in the table: ESPN's id, names, crest address, played, goals for and against, points, its place. */
    public static final class Club {
        public String id = "", name = "", shortName = "", logo = "";
        public int p, gf, ga, pts, rank, before;
        /** The table as it stood before this result: played, points and goal difference (the page ticks them up to the new ones). */
        public int bp, bpts, bgd;

        public Club copy() {
            Club x = new Club();
            x.id = id;
            x.name = name;
            x.shortName = shortName;
            x.logo = logo;
            x.p = p;
            x.gf = gf;
            x.ga = ga;
            x.pts = pts;
            x.rank = rank;
            x.before = before;
            x.bp = bp;
            x.bpts = bpts;
            x.bgd = bgd;
            return x;
        }

        public int gd() {
            return gf - ga;
        }

        /** Places gained by the result (positive: up the table). */
        public int moved() {
            return before > 0 && rank > 0 ? before - rank : 0;
        }
    }

    /**
     * Pure: a competition's table from ESPN's standings (its groups' entries with their stats), the group holding both clubs
     * when it has several; null when neither group has both (or none could be read).
     */
    public static List<Club> parse(JSONObject root, String homeId, String awayId) {
        if (root == null) return null;
        List<JSONObject> groups = new ArrayList<>();
        JSONArray children = root.optJSONArray("children");
        if (children != null && children.length() > 0) {
            for (int i = 0; i < children.length(); i++) {
                JSONObject st = children.optJSONObject(i) == null ? null : children.optJSONObject(i).optJSONObject("standings");
                if (st != null) groups.add(st);
            }
        } else if (root.optJSONObject("standings") != null) {
            groups.add(root.optJSONObject("standings"));
        }
        for (JSONObject st : groups) {
            List<Club> t = group(st);
            boolean h = false, a = false;
            for (Club c : t) {
                h |= c.id.equals(homeId);
                a |= c.id.equals(awayId);
            }
            if (h && a) return t;
        }
        return null;
    }

    private static List<Club> group(JSONObject standings) {
        List<Club> out = new ArrayList<>();
        JSONArray entries = standings.optJSONArray("entries");
        for (int i = 0; entries != null && i < entries.length(); i++) {
            JSONObject e = entries.optJSONObject(i);
            JSONObject team = e == null ? null : e.optJSONObject("team");
            if (team == null) continue;
            Club c = new Club();
            c.id = team.optString("id");
            c.name = team.optString("displayName");
            c.shortName = team.optString("shortDisplayName", c.name);
            JSONArray logos = team.optJSONArray("logos");
            c.logo = logos != null && logos.length() > 0 && logos.optJSONObject(0) != null ? logos.optJSONObject(0).optString("href", "") : "";
            Map<String, Double> st = new HashMap<>();
            JSONArray stats = e.optJSONArray("stats");
            for (int k = 0; stats != null && k < stats.length(); k++) {
                JSONObject o = stats.optJSONObject(k);
                if (o != null) st.put(o.optString("name"), o.optDouble("value", 0));
            }
            c.p = n(st, "gamesPlayed");
            c.gf = n(st, "pointsFor");
            c.ga = n(st, "pointsAgainst");
            if (!st.containsKey("pointsFor") && st.containsKey("pointDifferential")) c.gf = n(st, "pointDifferential");
            c.pts = n(st, "points");
            c.rank = st.containsKey("rank") ? n(st, "rank") : i + 1;
            out.add(c);
        }
        out.sort((x, y) -> Integer.compare(x.rank, y.rank));
        return out;
    }

    private static int n(Map<String, Double> st, String k) {
        Double d = st.get(k);
        return d == null || d.isNaN() ? 0 : (int) Math.round(d);
    }

    /** Pure: a club by ESPN's id, or null. */
    public static Club find(Collection<Club> t, String id) {
        if (t != null) for (Club c : t) if (c != null && c.id.equals(id)) return c;
        return null;
    }

    /** Pure: the table in order (points, goal difference, goals scored, then the place ESPN gave, then the name); each place set. */
    public static List<Club> sorted(Collection<Club> clubs) {
        List<Club> out = new ArrayList<>(clubs);
        out.sort((x, y) -> x.pts != y.pts ? y.pts - x.pts : x.gd() != y.gd() ? y.gd() - x.gd() : x.gf != y.gf ? y.gf - x.gf
                : x.rank != y.rank ? x.rank - y.rank : x.name.compareTo(y.name));
        for (int i = 0; i < out.size(); i++) out.get(i).rank = i + 1;
        return out;
    }

    private static void apply(List<Club> t, String home, String away, int hs, int as, int sign) {
        Club h = find(t, home), a = find(t, away);
        if (h == null || a == null || hs < 0 || as < 0) return;
        h.p += sign;
        a.p += sign;
        h.gf += sign * hs;
        h.ga += sign * as;
        a.gf += sign * as;
        a.ga += sign * hs;
        h.pts += sign * (hs > as ? 3 : hs == as ? 1 : 0);
        a.pts += sign * (as > hs ? 3 : hs == as ? 1 : 0);
    }

    /**
     * Pure: whether ESPN's standings already have the result: the home club's played games a game more than they were
     * when the game was still being played (before: the standings read while it was live, ESPN holds a live game out of
     * them); with none read then (before < 0), taken as not yet in them.
     */
    public static boolean included(int playedBefore, int playedNow) {
        return playedBefore >= 0 && playedNow > playedBefore;
    }

    /**
     * Pure: the table after the result, each club's place before it as it had it (Club.before): base is ESPN's standings,
     * with the result in them (included) or without. The clubs are copied; the base is left as it was. Null when either
     * club is not in it or the score is not known.
     */
    public static List<Club> after(List<Club> base, String homeId, String awayId, int hs, int as, boolean included) {
        if (base == null || hs < 0 || as < 0 || find(base, homeId) == null || find(base, awayId) == null) return null;
        List<Club> before = copy(base), after = copy(base);
        if (included) apply(before, homeId, awayId, hs, as, -1);
        else apply(after, homeId, awayId, hs, as, 1);
        sorted(before);
        List<Club> out = sorted(after);
        for (Club c : out) {
            Club b = find(before, c.id);
            c.before = b == null ? c.rank : b.rank;
            Club was = b == null ? c : b;
            c.bp = was.p;
            c.bpts = was.pts;
            c.bgd = was.gd();
        }
        return out;
    }

    private static List<Club> copy(List<Club> t) {
        List<Club> out = new ArrayList<>();
        for (Club c : t) out.add(c.copy());
        return out;
    }

    /**
     * Pure: the rows to show, about ROWS_MAX of them around both clubs: one window holding both when they are close
     * enough, else three rows around each with a gap between (null in the list). A table shorter than the window shows
     * all of it. Null when either club is not in the table.
     */
    public static List<Club> slice(List<Club> table, String homeId, String awayId) {
        Club h = find(table, homeId), a = find(table, awayId);
        if (h == null || a == null) return null;
        int size = table.size();
        List<Club> out = new ArrayList<>();
        if (size <= ROWS_MAX) {
            out.addAll(table);
            return out;
        }
        int lo = Math.min(h.rank, a.rank), hi = Math.max(h.rank, a.rank), span = hi - lo + 1;
        if (span <= ROWS_MAX) {
            int start = lo - (ROWS_MAX - span) / 2;
            start = Math.max(1, Math.min(start, size - ROWS_MAX + 1));
            for (int r = start; r < start + ROWS_MAX; r++) out.add(table.get(r - 1));
            return out;
        }
        int s1 = Math.max(1, Math.min(lo - 1, size - 2)), s2 = Math.max(1, Math.min(hi - 1, size - 2));
        for (int r = s1; r < s1 + 3; r++) out.add(table.get(r - 1));
        out.add(null);
        for (int r = s2; r < s2 + 3; r++) out.add(table.get(r - 1));
        return out;
    }

    /**
     * Pure: the zone of a place in a competition's table, for the dashed lines between zones: 1 the Champions League places,
     * 2 the Europa League's, 3 the Conference League's, 9 relegation, 0 between; -1 where the competition is not one with
     * zones known (no lines then). The Premier League, La Liga and Serie A (twenty clubs): 1-4, 5-6, 7, 18-20; the Bundesliga
     * (eighteen): 1-4, 5-6, 7, 16-18.
     */
    public static int zoneOf(String slug, int rank) {
        String s = slug == null ? "" : slug.toLowerCase(java.util.Locale.ROOT);
        int size;
        switch (s) {
            case "eng.1": case "esp.1": case "ita.1": size = 20; break;
            case "ger.1": size = 18; break;
            default: return -1;
        }
        if (rank < 1 || rank > size) return -1;
        if (rank <= 4) return 1;
        if (rank <= 6) return 2;
        if (rank == 7) return 3;
        if (rank >= size - ("ger.1".equals(s) ? 2 : 2)) return 9;
        return 0;
    }

    /** Pure: where a dashed line goes: between two places whose zones are both known and differ. */
    public static boolean zoneLine(String slug, int upper, int lower) {
        int a = zoneOf(slug, upper), b = zoneOf(slug, lower);
        return a >= 0 && b >= 0 && a != b;
    }

    /** Pure: when the swish plays: as the box comes in (the run's start) and as it goes out (its last part's out begins), once each. */
    public static long[] swishes(List<Seg> run) {
        if (run == null || run.isEmpty()) return new long[0];
        Seg last = run.get(run.size() - 1);
        return new long[]{run.get(0).at, last.at + last.show};
    }

    /** A logo this wide for its height (width over height) is a wordmark: it says the competition's name itself. */
    public static final double WORDMARK_ASPECT = 1.7;

    /** Pure: whether a logo of this shape is a wordmark (the header then shows it alone, never with the name beside it). */
    public static boolean wordmark(int w, int h) {
        return h > 0 && w / (double) h >= WORDMARK_ASPECT;
    }

    /** The rows the box is made for (its table and its stats fit the same box). */
    public static final int BOX_ROWS = 7;

    /** Pure: a place's move as the graphic writes it: "▲2", "▼1", "–" for none. */
    public static String arrow(int moved) {
        return moved > 0 ? "▲" + moved : moved < 0 ? "▼" + (-moved) : "–";
    }

    /** Pure: signed goal difference ("+12", "-3", "0"). */
    public static String gd(int gd) {
        return gd > 0 ? "+" + gd : String.valueOf(gd);
    }

    /** One row as the page is given it ({gap: true} for the gap). Crests are put in by the feed. */
    public static JSONObject row(Club c, String homeId, String awayId) throws JSONException {
        return row(c, homeId, awayId, "");
    }

    /** As row, with the zone of its place in the competition (slug) for the dashed lines. */
    public static JSONObject row(Club c, String homeId, String awayId, String slug) throws JSONException {
        JSONObject o = new JSONObject();
        if (c == null) return o.put("gap", true);
        o.put("pos", c.rank);
        o.put("moved", c.moved());
        o.put("move", arrow(c.moved()));
        o.put("id", c.id);
        o.put("name", c.shortName == null || c.shortName.isEmpty() ? c.name : c.shortName);
        o.put("p", c.p);
        o.put("gd", gd(c.gd()));
        o.put("pts", c.pts);
        int zone = zoneOf(slug, c.rank);
        if (zone >= 0) o.put("zone", zone);
        if (c.before > 0) {
            // the table before the result: the page shows it first, then moves the rows and ticks the numbers up
            o.put("bpos", c.before);
            o.put("bp", c.bp);
            o.put("bgd", c.bgd);
            o.put("bpts", c.bpts);
            o.put("gdn", c.gd());
        }
        o.put("side", c.id.equals(homeId) ? 1 : c.id.equals(awayId) ? 2 : 0);
        return o;
    }

    // ---- the stats ----------------------------------------------------------------------------------------------------

    /** The stats' keys in the order they show. */
    public static final String[] KEYS = {"possession", "xg", "shots", "ontarget", "corners", "fouls", "cards"};

    /** One line of the stats: each side's figure (and for the cards, their reds), and how the page draws it. */
    public static final class Stat {
        public final String key, label, kind;
        public final double home, away;
        public final int homeRed, awayRed;

        Stat(String key, String label, String kind, double home, double away, int homeRed, int awayRed) {
            this.key = key;
            this.label = label;
            this.kind = kind;
            this.home = home;
            this.away = away;
            this.homeRed = homeRed;
            this.awayRed = awayRed;
        }

        /** Pure: the figure as written: 58% for possession, 1.52 for expected goals, else a whole number. */
        public String text(boolean homeSide) {
            double v = homeSide ? home : away;
            switch (key) {
                case "possession": return Math.round(v) + "%";
                case "xg": return String.format(Locale.UK, "%.2f", v);
                default: return String.valueOf(Math.round(v));
            }
        }

        /** Pure: the home side's share of the split bar, 0 to 1 (an even split when neither has any). */
        public double share() {
            double t = home + away;
            return t <= 0 ? 0.5 : home / t;
        }
    }

    private static final String[] LABELS = {"POSSESSION", "EXPECTED GOALS (xG)", "SHOTS", "SHOTS ON TARGET", "CORNERS", "FOULS", "CARDS"};

    /**
     * Pure: the stats from ESPN's summary (its boxscore: possessionPct, totalShots, shotsOnTarget, wonCorners,
     * foulsCommitted, yellowCards, redCards) and FotMob's match details (content.stats: what ESPN lacks, and the expected
     * goals, which only it has); either may be null. Each in KEYS' order, only those both sides have; null when fewer than
     * three can be shown (nothing worth a lower third). homeId is ESPN's id for the home club, to tell its side in the boxscore.
     */
    public static List<Stat> stats(JSONObject espn, JSONObject fotmob, String homeId) {
        double[][] v = new double[KEYS.length][];
        double[] reds = null;
        JSONObject[] sides = boxscore(espn, homeId);
        if (sides != null) {
            String[] names = {"possessionPct", null, "totalShots", "shotsOnTarget", "wonCorners", "foulsCommitted", "yellowCards"};
            for (int i = 0; i < KEYS.length; i++) {
                if (names[i] == null) continue;
                Double h = espnStat(sides[0], names[i]), a = espnStat(sides[1], names[i]);
                if (h != null && a != null) v[i] = new double[]{h, a};
            }
            Double rh = espnStat(sides[0], "redCards"), ra = espnStat(sides[1], "redCards");
            if (rh != null && ra != null) reds = new double[]{rh, ra};
        }
        Map<String, double[]> fm = fotmobStats(fotmob);
        String[] fk = {"possession", "xg", "shots", "ontarget", "corners", "fouls", "yellow"};
        for (int i = 0; i < KEYS.length; i++) if (v[i] == null && fm.containsKey(fk[i])) v[i] = fm.get(fk[i]);
        if (reds == null && fm.containsKey("red")) reds = fm.get("red");
        List<Stat> out = new ArrayList<>();
        for (int i = 0; i < KEYS.length; i++) {
            if (v[i] == null) continue;
            boolean cards = "cards".equals(KEYS[i]);
            out.add(new Stat(KEYS[i], LABELS[i], cards ? "cards" : "split", v[i][0], v[i][1],
                    cards && reds != null ? (int) Math.round(reds[0]) : 0, cards && reds != null ? (int) Math.round(reds[1]) : 0));
        }
        return out.size() < 3 ? null : out;
    }

    private static JSONObject[] boxscore(JSONObject espn, String homeId) {
        JSONObject box = espn == null ? null : espn.optJSONObject("boxscore");
        JSONArray teams = box == null ? null : box.optJSONArray("teams");
        if (teams == null || teams.length() != 2) return null;
        JSONObject a = teams.optJSONObject(0), b = teams.optJSONObject(1);
        if (a == null || b == null) return null;
        JSONObject ta = a.optJSONObject("team");
        boolean aHome = ta != null && ta.optString("id").equals(homeId);
        if (!aHome && (b.optJSONObject("team") == null || !b.optJSONObject("team").optString("id").equals(homeId))) {
            // no id to tell by: ESPN lists the home side first in its summary's boxscore only by homeAway
            aHome = "home".equals(a.optString("homeAway"));
        }
        return aHome ? new JSONObject[]{a, b} : new JSONObject[]{b, a};
    }

    private static Double espnStat(JSONObject team, String name) {
        JSONArray st = team.optJSONArray("statistics");
        for (int i = 0; st != null && i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x != null && name.equals(x.optString("name"))) return number(x.has("value") ? x.opt("value") : x.opt("displayValue"));
        }
        return null;
    }

    /** Pure: a figure from a number or the start of its words ("58", "58%", "12 (50%)"); null for none. */
    static Double number(Object o) {
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*(-?\\d+(?:\\.\\d+)?)").matcher(String.valueOf(o));
        return m.find() ? Double.valueOf(m.group(1)) : null;
    }

    /** FotMob's stats: possession, xg, shots, ontarget, corners, fouls, yellow, red, each {home, away}. */
    private static Map<String, double[]> fotmobStats(JSONObject fotmob) {
        Map<String, double[]> out = new HashMap<>();
        JSONObject c = fotmob == null ? null : fotmob.optJSONObject("content");
        JSONObject st = c == null ? null : c.optJSONObject("stats");
        JSONObject per = st == null ? null : st.optJSONObject("Periods");
        JSONObject all = per == null ? null : per.optJSONObject("All");
        JSONArray groups = all == null ? null : all.optJSONArray("stats");
        for (int g = 0; groups != null && g < groups.length(); g++) {
            JSONObject grp = groups.optJSONObject(g);
            JSONArray items = grp == null ? null : grp.optJSONArray("stats");
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                JSONArray pair = it == null ? null : it.optJSONArray("stats");
                if (pair == null || pair.length() != 2) continue;
                String k = fotmobKey(it.optString("key"), it.optString("title"));
                Double h = number(pair.opt(0)), a = number(pair.opt(1));
                if (k != null && h != null && a != null && !out.containsKey(k)) out.put(k, new double[]{h, a});
            }
        }
        return out;
    }

    private static String fotmobKey(String key, String title) {
        String k = key == null ? "" : key.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        String t = title == null ? "" : title.toLowerCase(Locale.ROOT).trim();
        if (k.equals("ballpossesion") || k.equals("ballpossession") || t.equals("ball possession")) return "possession";
        if (k.equals("expectedgoals") || t.equals("expected goals (xg)") || t.equals("expected goals")) return "xg";
        if (k.equals("totalshots") || t.equals("total shots")) return "shots";
        if (k.equals("shotsontarget") || t.equals("shots on target")) return "ontarget";
        if (k.equals("corners") || t.equals("corners")) return "corners";
        if (k.equals("fouls") || t.equals("fouls committed") || t.equals("fouls")) return "fouls";
        if (k.equals("yellowcards") || t.equals("yellow cards")) return "yellow";
        if (k.equals("redcards") || t.equals("red cards")) return "red";
        return null;
    }

    /** One stat as the page is given it. */
    public static JSONObject row(Stat s) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("key", s.key);
        o.put("label", s.label);
        o.put("kind", s.kind);
        o.put("h", s.home);
        o.put("a", s.away);
        o.put("ht", s.text(true));
        o.put("at", s.text(false));
        o.put("share", Math.round(s.share() * 1000) / 1000.0);
        if ("cards".equals(s.kind)) {
            o.put("hr", s.homeRed);
            o.put("ar", s.awayRed);
        }
        return o;
    }

    /**
     * Pure: the page's settings for the run: the clubs, the competition, the final score, the table's rows (null: none)
     * and the stats (null: none), with the run's timing. Crests are put in by the feed (BroadcastData.image).
     */
    public static JSONObject page(BroadcastData.Match m, int[] score, List<Club> slice, List<Stat> stats) throws JSONException {
        return page(m, score, slice, stats, "");
    }

    /** As page, with the skin of a scoreboard look (its Style's name; none or unknown: the default skin) for the game's competition. */
    public static JSONObject page(BroadcastData.Match m, int[] score, List<Club> slice, List<Stat> stats, String look) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("kind", "fulltime");
        o.put("home", side(m.homeName, m.homeShort, m.homeColor, m.homeAlt));
        o.put("away", side(m.awayName, m.awayShort, m.awayColor, m.awayAlt));
        String key = BroadcastData.compKey(m.compId, m.compName);
        o.put("compName", BroadcastData.compName(key, m.compName));
        if (score != null && score.length == 2) o.put("score", new JSONArray().put(score[0]).put(score[1]));
        if (slice != null) {
            JSONArray rows = new JSONArray();
            for (Club c : slice) rows.put(row(c, m.homeId, m.awayId, m.compId));
            o.put("table", rows);
        }
        if (stats != null) {
            JSONArray rows = new JSONArray();
            for (Stat s : stats) rows.put(row(s));
            o.put("stats", rows);
        }
        List<Seg> run = run(slice != null, stats != null);
        JSONArray seq = new JSONArray();
        for (Seg s : run) seq.put(new JSONObject().put("kind", s.kind).put("at", s.at).put("show", s.show).put("out", s.out));
        o.put("seq", seq);
        long[] sw = swishes(run);
        if (sw.length == 2) o.put("swish", new JSONArray().put(sw[0]).put(sw[1]));
        o.put("boxRows", BOX_ROWS);
        o.put("length", length(run));
        FullTimeSkin.put(o, look, CompBug.forGame(m.compId, m.compName));
        // the table in the Sky look, as everywhere a league table shows (SkyTable): the competition's own two colours
        o.put("sky", sky(m.compId, m.compName));
        return o;
    }

    /**
     * Pure: the Sky look's colours for the page as CSS: the competition's light and deep colours (SkyTable.colours: the
     * Premier League's royal blue and the rest), and the words of the match's two clubs' white rows (SkyTable.litInk).
     */
    public static JSONObject sky(String slug, String name) throws JSONException {
        int[] c = SkyTable.colours(slug, name);
        return new JSONObject().put("top", SkyTable.css(c[0])).put("foot", SkyTable.css(c[1])).put("lit", SkyTable.css(SkyTable.litInk(c)));
    }

    /** The box's size on the 1920 x 1080 stage as fulltime.html draws it, and its share there at the family's pop-up place. */
    public static final int BOX_W = 1016;
    public static final float BOX_SCALE = 0.85f;

    /** Pure: the box's height on the stage for the page's settings (its rows: BOX_ROWS at least, as fulltime.js has it). */
    public static int boxHeight(JSONObject cfg) {
        JSONArray t = cfg == null ? null : cfg.optJSONArray("table");
        int rows = Math.max(cfg == null ? BOX_ROWS : cfg.optInt("boxRows", BOX_ROWS), t == null ? 0 : t.length());
        return 76 + 22 + rows * 31 + 10 + 16;
    }

    /**
     * Pure: the box put where the family puts the pop-ups (place: PopUps' place) on a screen sw by sh with the board at bx,
     * by, bw by bh (screen pixels), BOX_SCALE of its size: cfg.box {x, y, s} on the stage, which the page fits to the screen
     * (scaled, centred). Nothing changes without a place or a screen.
     */
    public static void box(JSONObject cfg, String place, int sw, int sh, int bx, int by, int bw, int bh) throws JSONException {
        if (cfg == null || place == null || sw <= 0 || sh <= 0) return;
        float k = Math.min(sw / 1920f, sh / 1080f), ox = (sw - 1920 * k) / 2f, oy = (sh - 1080 * k) / 2f;
        int w = Math.round(BOX_W * BOX_SCALE), h = Math.round(boxHeight(cfg) * BOX_SCALE);
        int sbx = Math.round((bx - ox) / k), sby = Math.round((by - oy) / k), sbw = Math.round(bw / k), sbh = Math.round(bh / k);
        int[] at = PopUps.at(place, 1920, 1080, sbx, sby, bw > 0 ? sbw : 0, bh > 0 ? sbh : 0, w, h);
        cfg.put("box", new JSONObject().put("x", at[0]).put("y", at[1]).put("s", BOX_SCALE));
    }

    private static JSONObject side(String name, String shortName, int colour, int alt) throws JSONException {
        JSONObject s = new JSONObject();
        s.put("name", name == null ? "" : name);
        s.put("short", BroadcastData.shortOf(shortName, name));
        if (BroadcastData.hex(colour) != null) s.put("color", BroadcastData.hex(colour));
        if (BroadcastData.hex(alt) != null) s.put("color2", BroadcastData.hex(alt));
        return s;
    }
}
