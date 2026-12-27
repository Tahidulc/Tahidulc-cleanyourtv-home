package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A football match's deeper figures from ESPN, by ESPN's own id for it: expected goals (and on target), big chances,
 * touches in the box, every shot with where it was taken, which side is on top, the added time, each side's last games
 * and their meetings. FotMob gave these until it closed its data to apps (December 2026: a bot check, and its robots.txt
 * keeps apps out), so they are written in the shape its match details had and the apps read them as before. What ESPN
 * has no figure for (player ratings, the player of the match, distance run) is left out, never made up. Some
 * competitions have no expected goals at ESPN: those rows are then left out too.
 */
public final class EspnFigures {
    private EspnFigures() { }

    private static final String CORE = "https://sports.core.api.espn.com/v2/sports/soccer/leagues/all/events/%s/competitions/%s/";
    private static final String SITE = "https://site.api.espn.com/apis/site/v2/sports/soccer/all/summary?event=";
    private static final int PAGE = 200;
    private static final long FRESH_MS = 40_000L;

    /** One page of a match's plays, kept as what is wanted of it. */
    static final class Page {
        final List<JSONObject> shots = new ArrayList<>();
        /** Each minute's pressure, {the home side's, the away side's}. */
        final Map<Integer, double[]> press = new TreeMap<>();
        int plays, pages, period, minute;
    }

    private static final class Game {
        String home = "", away = "";
        JSONObject h2h;
        JSONArray form;
        final int[] added = new int[4];
        final List<Page> pages = new ArrayList<>();
        JSONObject last;
        long at;
    }

    private static final Map<String, Game> games = new HashMap<>();

    /** The match's figures, in the shape of FotMob's match details; null when ESPN can't be read. Off the main thread. */
    public static JSONObject details(String id) {
        if (id == null || !id.matches("\\d{5,}")) return null;
        Game g;
        synchronized (games) {
            g = games.get(id);
            if (g == null) {
                if (games.size() > 12) games.clear();
                games.put(id, g = new Game());
            }
        }
        synchronized (g) {
            long now = System.currentTimeMillis();
            if (g.at > 0 && now - g.at < FRESH_MS) return g.last;
            g.at = now;
            try {
                if (g.home.isEmpty()) summary(g, new JSONObject(Net.text(SITE + id)));
                String core = String.format(Locale.ROOT, CORE, id, id);
                Map<String, String> h = stats(new JSONObject(Net.text(core + "competitors/" + g.home + "/statistics")));
                Map<String, String> a = stats(new JSONObject(Net.text(core + "competitors/" + g.away + "/statistics")));
                try {
                    plays(g, core);
                    // The added time is only in the commentary (a big read): asked for as a half ends, until it is known.
                    Page p = g.pages.isEmpty() ? null : g.pages.get(g.pages.size() - 1);
                    if (p != null && ending(p.period, p.minute) && g.added[p.period - 1] == 0) {
                        added(new JSONObject(Net.text(SITE + id)).optJSONArray("commentary"), g.added);
                    }
                } catch (Exception ignored) {
                    // the plays not this time: what was read before stands
                }
                g.last = build(g.home, g.away, h, a, g.pages, g.added, g.h2h, g.form);
            } catch (Exception e) {
                // ESPN not answering: the figures read before, if any
            }
            return g.last;
        }
    }

    /** The plays read since: every page once, and the last two again (a goal ruled out changes one already read). */
    private static void plays(Game g, String core) throws Exception {
        int from = Math.max(1, g.pages.size() - 1);
        for (int n = from, of = n; n <= of && n <= 25; n++) {
            Page p = page(new JSONObject(Net.text(core + "plays?limit=" + PAGE + "&page=" + n)), g.home);
            of = p.pages;
            if (p.plays == 0) break;
            if (n <= g.pages.size()) g.pages.set(n - 1, p);
            else g.pages.add(p);
        }
    }

    /** Pure: whether a half is about to end (its added time is put up). */
    static boolean ending(int period, int minute) {
        return period == 1 && minute >= 45 || period == 2 && minute >= 90 || period == 3 && minute >= 105 || period == 4 && minute >= 120;
    }

    private static void summary(Game g, JSONObject d) {
        JSONObject c = d.optJSONObject("header") == null ? null : d.optJSONObject("header").optJSONArray("competitions").optJSONObject(0);
        JSONArray cs = c == null ? null : c.optJSONArray("competitors");
        String home = "", away = "";
        for (int i = 0; cs != null && i < cs.length(); i++) {
            JSONObject t = cs.optJSONObject(i);
            if ("home".equals(t.optString("homeAway"))) home = t.optString("id");
            else away = t.optString("id");
        }
        if (home.isEmpty() || away.isEmpty()) throw new IllegalStateException("no sides");
        g.away = away;
        g.home = home;
        g.form = form(d.optJSONArray("lastFiveGames"), home, away);
        g.h2h = meetings(d.optJSONArray("seasonseries"));
        added(d.optJSONArray("commentary"), g.added);
    }

    /** Pure: every figure of a side by its name ("expectedGoals" to "0.98"). */
    static Map<String, String> stats(JSONObject d) {
        Map<String, String> out = new HashMap<>();
        JSONObject sp = d == null ? null : d.optJSONObject("splits");
        JSONArray cats = sp == null ? null : sp.optJSONArray("categories");
        for (int i = 0; cats != null && i < cats.length(); i++) {
            JSONArray st = cats.optJSONObject(i).optJSONArray("stats");
            for (int k = 0; st != null && k < st.length(); k++) {
                JSONObject s = st.optJSONObject(k);
                String v = s.optString("displayValue", "");
                if (!v.isEmpty()) out.put(s.optString("name"), v);
            }
        }
        return out;
    }

    /** Pure: a page of ESPN's plays: its shots as FotMob's shot map had them, and the pressure each minute. */
    static Page page(JSONObject d, String home) throws JSONException {
        Page out = new Page();
        JSONArray it = d.optJSONArray("items");
        out.pages = d.optInt("pageCount", 1);
        out.plays = it == null ? 0 : it.length();
        for (int i = 0; i < out.plays; i++) {
            JSONObject p = it.optJSONObject(i);
            if (p == null) continue;
            JSONObject per = p.optJSONObject("period"), clock = p.optJSONObject("clock"), type = p.optJSONObject("type");
            int period = per == null ? 0 : per.optInt("number");
            int[] at = minute(clock == null ? "" : clock.optString("displayValue"));
            if (period >= 1 && period <= 4 && at[0] > 0) {
                out.period = period;
                out.minute = at[0];
            }
            String team = team(p.optJSONObject("team")), name = type == null ? "" : type.optString("text");
            if (team.isEmpty() || at[0] <= 0) continue;
            boolean own = name.startsWith("Own Goal"), shot = own || p.has("expectedGoals") || p.optBoolean("scoringPlay");
            boolean known = p.has("fieldPositionX") && !p.isNull("fieldPositionX");
            if (shot) out.shots.add(shot(p, name, team, home, period, at, own));
            if (own || !known || period > 4) continue;
            double w = weight(p.optDouble("fieldPositionX", 0), p.optDouble("fieldPositionY", 50))
                    + (shot ? 4 + 20 * p.optDouble("expectedGoals", 0) : 0);
            if (w <= 0) continue;
            double[] v = out.press.get(at[0]);
            if (v == null) out.press.put(at[0], v = new double[2]);
            v[team.equals(home) ? 0 : 1] += w;
        }
        return out;
    }

    /** Pure: how much a touch says about being on top, by where it is (0 to 100 towards the goal attacked). */
    static double weight(double x, double y) {
        return x >= 83 && y > 21 && y < 79 ? 3 : x >= 67 ? 1 : 0;
    }

    private static JSONObject shot(JSONObject p, String name, String team, String home, int period, int[] at, boolean own) throws JSONException {
        JSONObject s = new JSONObject();
        boolean goal = p.optBoolean("scoringPlay");
        String who = who(p.optString("text"));
        // An own goal is written against the side it counts for: FotMob's had the scorer's.
        if (own) s.put("isOwnGoal", true).put("byOther", team.equals(home));
        s.put("id", p.optString("id")).put("teamId", num(team)).put("playerName", who)
                .put("lastName", who.substring(who.lastIndexOf(' ') + 1))
                .put("min", at[0]).put("minAdded", at[1])
                .put("period", period == 1 ? "FirstHalf" : period == 2 ? "SecondHalf" : period == 3 ? "FirstHalfExtra"
                        : period == 4 ? "SecondHalfExtra" : "PenaltyShootout")
                .put("x", p.optDouble("fieldPositionX", 88) * 1.05).put("y", p.optDouble("fieldPositionY", 50) * 0.68);
        boolean saved = name.contains("On Target") || name.contains("Saved"), blocked = name.contains("Blocked");
        s.put("eventType", goal ? "Goal" : name.contains("Woodwork") ? "Post" : saved || blocked ? "AttemptSaved" : "Miss");
        s.put("isBlocked", blocked).put("isOnTarget", goal || saved);
        if (name.contains("Penalty")) s.put("situation", "Penalty");
        if (p.has("expectedGoals")) s.put("expectedGoals", p.optDouble("expectedGoals", 0));
        if (p.has("expectedGoalsOnTarget")) s.put("expectedGoalsOnTarget", p.optDouble("expectedGoalsOnTarget", 0));
        return s;
    }

    private static final Pattern TEAM = Pattern.compile("/teams/(\\d+)");

    static String team(JSONObject t) {
        if (t == null) return "";
        Matcher m = TEAM.matcher(t.optString("$ref"));
        return m.find() ? m.group(1) : t.optString("id");
    }

    /** Pure: "45'+2'" as {45, 2}, "17'" as {17, 0}; {0, 0} for none. */
    static int[] minute(String s) {
        Matcher m = Pattern.compile("^(\\d+)'?(?:\\s*\\+\\s*(\\d+))?").matcher(s == null ? "" : s.trim());
        return m.find() ? new int[]{Integer.parseInt(m.group(1)), m.group(2) == null ? 0 : Integer.parseInt(m.group(2))} : new int[2];
    }

    /** Pure: who a shot's words are about ("Goal! A 0, B 1. Erling Haaland (B) left footed shot…": Erling Haaland). */
    static String who(String text) {
        String t = text == null ? "" : text.trim();
        if (t.startsWith("Own Goal by ")) {
            int c = t.indexOf(',');
            return c < 0 ? "" : t.substring(12, c).trim();
        }
        int end = t.indexOf(" (");
        if (end < 0) return "";
        t = t.substring(0, end);
        int from = Math.max(t.lastIndexOf(". ") , t.lastIndexOf("! "));
        return (from < 0 ? t : t.substring(from + 2)).trim();
    }

    private static final Pattern ADDED = Pattern.compile("announced (\\d+) minutes? of added time");

    /** Pure: the minutes added in each half as the fourth official put them up, into to (first, second, extra time's two). */
    static void added(JSONArray commentary, int[] to) {
        for (int i = 0; commentary != null && i < commentary.length(); i++) {
            JSONObject c = commentary.optJSONObject(i), t = c == null ? null : c.optJSONObject("time");
            Matcher m = c == null ? null : ADDED.matcher(c.optString("text"));
            if (m == null || !m.find()) continue;
            int at = minute(t == null ? "" : t.optString("displayValue"))[0];
            int half = at <= 0 ? 0 : at <= 45 ? 1 : at <= 90 ? 2 : at <= 105 ? 3 : 4;
            if (half > 0) to[half - 1] = Integer.parseInt(m.group(1));
        }
    }

    /** Pure: both sides' last games (home side first), each oldest first: {score, home: {isOurTeam}, away: {isOurTeam}}. */
    static JSONArray form(JSONArray five, String home, String away) {
        JSONArray out = new JSONArray();
        try {
            for (String side : new String[]{home, away}) {
                JSONArray to = new JSONArray();
                for (int i = 0; five != null && i < five.length(); i++) {
                    JSONObject f = five.optJSONObject(i), t = f == null ? null : f.optJSONObject("team");
                    if (t == null || !side.equals(t.optString("id"))) continue;
                    JSONArray ev = f.optJSONArray("events");
                    List<JSONObject> list = new ArrayList<>();
                    for (int k = 0; ev != null && k < ev.length(); k++) list.add(ev.optJSONObject(k));
                    list.sort((x, y) -> x.optString("gameDate").compareTo(y.optString("gameDate")));
                    for (JSONObject e : list) {
                        boolean at = side.equals(e.optString("homeTeamId"));
                        to.put(new JSONObject().put("score", e.optString("homeTeamScore") + " - " + e.optString("awayTeamScore"))
                                .put("home", new JSONObject().put("isOurTeam", at)).put("away", new JSONObject().put("isOurTeam", !at)));
                    }
                }
                out.put(to);
            }
        } catch (JSONException ignored) {
            // nothing to say of them
        }
        return out;
    }

    /** Pure: the sides' meetings, newest first, as FotMob's h2h had them; null without any. */
    static JSONObject meetings(JSONArray series) {
        JSONArray ev = null;
        for (int i = 0; series != null && i < series.length(); i++) {
            JSONObject s = series.optJSONObject(i);
            if (s != null && "head-to-head".equals(s.optString("type"))) ev = s.optJSONArray("events");
        }
        if (ev == null || ev.length() == 0) return null;
        List<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < ev.length(); i++) list.add(ev.optJSONObject(i));
        list.sort((x, y) -> y.optString("date").compareTo(x.optString("date")));
        try {
            JSONArray ms = new JSONArray();
            for (JSONObject e : list) {
                JSONObject m = new JSONObject(), type = e.optJSONObject("statusType");
                String[] goals = {"", ""};
                JSONArray cs = e.optJSONArray("competitors");
                for (int k = 0; cs != null && k < cs.length(); k++) {
                    JSONObject c = cs.optJSONObject(k), t = c.optJSONObject("team");
                    boolean at = "home".equals(c.optString("homeAway"));
                    goals[at ? 0 : 1] = c.optString("score");
                    if (t != null) m.put(at ? "home" : "away", new JSONObject().put("id", t.optString("id")).put("name", t.optString("displayName")));
                }
                boolean over = type != null && type.optBoolean("completed") && !goals[0].isEmpty() && !goals[1].isEmpty();
                ms.put(m.put("status", new JSONObject().put("finished", over).put("scoreStr", goals[0] + " - " + goals[1]))
                        .put("time", new JSONObject().put("utcTime", e.optString("date"))));
            }
            return new JSONObject().put("matches", ms);
        } catch (JSONException e) {
            return null;
        }
    }

    /** Pure: which side was on top each minute from the pressure, 100 all the home side's to -100, each over three minutes. */
    static JSONArray momentum(List<Page> pages) throws JSONException {
        Map<Integer, double[]> all = new TreeMap<>();
        int last = 0;
        for (Page p : pages) {
            for (Map.Entry<Integer, double[]> e : p.press.entrySet()) {
                double[] v = all.get(e.getKey());
                if (v == null) all.put(e.getKey(), v = new double[2]);
                v[0] += e.getValue()[0];
                v[1] += e.getValue()[1];
                last = Math.max(last, e.getKey());
            }
        }
        JSONArray out = new JSONArray();
        for (int m = 1; m <= last; m++) {
            double h = 0, a = 0;
            for (int k = m - 2; k <= m; k++) {
                double[] v = all.get(k);
                if (v != null) {
                    h += v[0];
                    a += v[1];
                }
            }
            out.put(new JSONObject().put("minute", m).put("value", Math.round(100 * (h - a) / (h + a + 8))));
        }
        return out;
    }

    private static final String[][] ROWS = {{"expected_goals", "expectedGoals"}, {"expected_goals_on_target", "expectedGoalsOnTarget"},
            {"big_chance", "bigChanceCreated"}, {"touches_opp_box", "touchesInOppBox"}};

    /** Pure: it all as one match's details, in FotMob's shape. */
    static JSONObject build(String home, String away, Map<String, String> h, Map<String, String> a, List<Page> pages, int[] added,
                            JSONObject h2h, JSONArray form) throws JSONException {
        JSONArray rows = new JSONArray();
        for (String[] r : ROWS) {
            String x = h.get(r[1]), y = a.get(r[1]);
            if (x != null && y != null) rows.put(new JSONObject().put("key", r[0]).put("stats", new JSONArray().put(x).put(y)));
        }
        JSONArray shots = new JSONArray();
        for (Page p : pages) {
            for (JSONObject s : p.shots) {
                if (s.has("byOther")) s.put("teamId", num(s.optBoolean("byOther") ? away : home));
                shots.put(s);
            }
        }
        JSONArray events = new JSONArray();
        int[] ends = {45, 90, 105, 120};
        for (int i = 0; i < 4; i++) {
            if (added[i] > 0) events.put(new JSONObject().put("type", "AddedTime").put("time", ends[i]).put("minutesAddedInput", added[i]));
        }
        JSONObject facts = new JSONObject().put("events", new JSONObject().put("events", events));
        if (form != null) facts.put("teamForm", form);
        JSONObject content = new JSONObject().put("matchFacts", facts)
                .put("stats", new JSONObject().put("Periods", new JSONObject().put("All", new JSONObject().put("stats",
                        new JSONArray().put(new JSONObject().put("stats", rows))))))
                .put("shotmap", new JSONObject().put("shots", shots))
                .put("momentum", new JSONObject().put("main", new JSONObject().put("data", momentum(pages))));
        if (h2h != null) content.put("h2h", h2h);
        return new JSONObject().put("content", content).put("general", new JSONObject()
                .put("homeTeam", new JSONObject().put("id", num(home))).put("awayTeam", new JSONObject().put("id", num(away))));
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
