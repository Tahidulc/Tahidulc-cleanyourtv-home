package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Two-legged ties and extra time, the same on Homefield TV and the phone (the approved mock-ups 05, 05-b and 05-c): a
 * slim bar under the board in a tie's second leg, "AGG 3–3 · 2nd leg" over the first leg's score, the aggregate the first
 * leg's goals and the score as the board shows it (so never ahead of the picture); "ahead on away goals" only for a
 * competition that still counts them (AWAY_GOALS: none of the big ones does now, so none by default); in extra time its
 * AGG chip amber and "penalties if level at 120". Gone in a shootout (the shootout's own strip says it).
 *
 * <p>The first leg's score is worked out once from a read that has both the aggregate and its own score (ESPN's summary:
 * header.competitions[0].series and leg; else FotMob's header.status.aggregatedStr), nothing more read for it. The
 * board's clock in extra time says which half ("ET 1ST HALF", "ET 2ND HALF") with its own amber style, always. The
 * family's switch "Aggregate bar" (on unless switched off), synced as board.aggregate. Pure but for AggBar.
 */
public final class TwoLegs {
    private TwoLegs() {}

    /** Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). */
    public static final String KEY = "aggregate", SYNC = "board.aggregate";
    /** The amber of extra time (its clock's header, its AGG chip) and the ink on it. */
    public static final int AMBER = 0xFFF5A623, AMBER_INK = 0xFF1A1206;
    /**
     * The competitions that still decide a level tie on away goals (ESPN's slugs). UEFA's, the domestic cups' and
     * CONMEBOL's have all dropped the rule; none here, so no "away goals" line unless one is added with care.
     */
    static final String[] AWAY_GOALS = {};

    /** A tie as read: which leg this game is (1, 2; 0 not a tie or not known), the first leg's goals of this game's sides. */
    public static final class Tie {
        public int leg;
        /** In the first leg: the goals of this game's home side and of its away side (-1: not known). */
        public int firstHome = -1, firstAway = -1;

        public boolean second() {
            return leg == 2 && firstHome >= 0 && firstAway >= 0;
        }
    }

    /** Pure: whether a competition still counts away goals (default no). */
    public static boolean awayGoals(String slug) {
        for (String s : AWAY_GOALS) if (s.equals(slug)) return true;
        return false;
    }

    /**
     * Pure: the tie from ESPN's competition (the summary's header.competitions[0], or the scoreboard's): its leg
     * ({"value": 2}) and series ({"type": "aggregate", "competitors": [{"id", "aggregateScore"}]}), and its competitors'
     * scores in the same read; the first leg each side's aggregate less its score in this game. null when it says nothing
     * of a tie (or the sums make no sense).
     */
    public static Tie espn(JSONObject comp) {
        if (comp == null) return null;
        Tie t = new Tie();
        JSONObject leg = comp.optJSONObject("leg");
        if (leg != null) t.leg = leg.optInt("value", 0);
        JSONObject series = comp.optJSONObject("series");
        JSONArray cs = comp.optJSONArray("competitors"), ss = series == null ? null : series.optJSONArray("competitors");
        if (series != null && t.leg == 0 && "aggregate".equalsIgnoreCase(series.optString("type"))) {
            int total = series.optInt("totalCompetitions", 0);
            if (total == 2 && ss != null) t.leg = 2;
        }
        if (t.leg == 0) return null;
        if (ss == null || cs == null) return t;
        String homeId = "";
        int home = -1, away = -1;
        for (int i = 0; i < cs.length(); i++) {
            JSONObject c = cs.optJSONObject(i);
            if (c == null) continue;
            int sc = score(c.opt("score"));
            if ("home".equals(c.optString("homeAway"))) {
                homeId = c.optString("id");
                home = sc;
            } else {
                away = sc;
            }
        }
        int aggH = -1, aggA = -1;
        for (int i = 0; i < ss.length(); i++) {
            JSONObject c = ss.optJSONObject(i);
            if (c == null || !c.has("aggregateScore")) continue;
            int a = c.optInt("aggregateScore", -1);
            if (homeId.equals(c.optString("id"))) aggH = a; else aggA = a;
        }
        first(t, aggH, aggA, Math.max(0, home), Math.max(0, away));
        return t;
    }

    private static final Pattern TWO = Pattern.compile("(\\d+)\\s*[-–:]\\s*(\\d+)");

    /**
     * Pure: the tie from FotMob's match details: its aggregate (header.status.aggregatedStr, "3 - 3", this game's home side
     * first) less the score in the same read (header.teams[].score); a game with an aggregate is a second leg. null
     * without one.
     */
    public static Tie fotmob(JSONObject details) {
        JSONObject header = details == null ? null : details.optJSONObject("header");
        JSONObject status = header == null ? null : header.optJSONObject("status");
        String agg = status == null ? "" : status.optString("aggregatedStr", "");
        Matcher m = TWO.matcher(agg);
        if (!m.find()) return null;
        JSONArray teams = header.optJSONArray("teams");
        int home = 0, away = 0;
        if (teams != null && teams.length() == 2) {
            home = Math.max(0, score(teams.optJSONObject(0) == null ? null : teams.optJSONObject(0).opt("score")));
            away = Math.max(0, score(teams.optJSONObject(1) == null ? null : teams.optJSONObject(1).opt("score")));
        }
        Tie t = new Tie();
        t.leg = 2;
        first(t, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), home, away);
        return t.second() ? t : null;
    }

    /** The first leg from the aggregate and this game's score in the same read (none when either comes out below nought). */
    private static void first(Tie t, int aggH, int aggA, int home, int away) {
        if (aggH < 0 || aggA < 0) return;
        int fh = aggH - home, fa = aggA - away;
        if (fh < 0 || fa < 0) return;
        t.firstHome = fh;
        t.firstAway = fa;
    }

    private static int score(Object v) {
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof JSONObject) return score(((JSONObject) v).opt("value"));
        try {
            return (int) Math.round(Double.parseDouble(String.valueOf(v).trim()));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    // ---- what the bar says -------------------------------------------------------------------------------------------------

    /** The bar's words: its chip, the aggregate, the note after it, the second line (and whose: 1 home, 2 away, 0 none). */
    public static final class Line {
        public String chip = "AGG", agg = "", note = "", second = "";
        public int secondSide;
        /** Extra time: the chip amber, one line. Away goals: the second line on amber. */
        public boolean et, awayGoals;
    }

    /**
     * Pure: what the bar says in a second leg at the board's score (home, away) between home and away (names): the
     * aggregate, "2nd leg" and the first leg's score ("Harbourside 2–1 Riverside": the away side was at home then); a level
     * aggregate where away goals count, who is ahead on them ("Riverside ahead on away goals (2 v 0)"); in extra time
     * "penalties if level at 120" while it is level. null when the tie is not a second leg known.
     */
    public static Line line(Tie t, int home, int away, String homeName, String awayName, boolean et, boolean awayRule) {
        if (t == null || !t.second() || home < 0 || away < 0) return null;
        Line l = new Line();
        int h = t.firstHome + home, a = t.firstAway + away;
        l.agg = h + "–" + a;
        l.et = et;
        if (et) {
            l.note = h == a ? "penalties if level at 120" : "extra time";
            return l;
        }
        l.note = "2nd leg";
        // away goals: the home side's are those it scored in the first leg (away then), the away side's tonight's
        int ah = t.firstHome, aa = away;
        if (awayRule && h == a && ah != aa) {
            l.awayGoals = true;
            l.secondSide = ah > aa ? 1 : 2;
            l.second = (ah > aa ? homeName : awayName) + " ahead on away goals (" + Math.max(ah, aa) + " v " + Math.min(ah, aa) + ")";
            return l;
        }
        l.secondSide = 2;
        l.second = awayName + " " + t.firstAway + "–" + t.firstHome + " " + homeName;
        return l;
    }

    /** Pure: the board's clock's words in extra time: "ET 1ST HALF" (period 3), "ET 2ND HALF" (4); "" otherwise. */
    public static String etWords(int period) {
        return period == 3 ? "ET 1ST HALF" : period == 4 ? "ET 2ND HALF" : "";
    }

    /**
     * Pure: the board's clock's words in extra time as the picture shows it: live, the board's clock (its minute, in step
     * with the picture) past 90 and the game in extra time (period 3 or 4; 0 not known: the clock's minute says which
     * half). "" otherwise, so never before the picture's clock is there.
     */
    public static String etWords(int period, int clockMinute, boolean live) {
        if (!live || clockMinute < 90) return "";
        if (period > 0 && period < 3 || period > 4) return "";
        return etWords(period >= 3 ? period : clockMinute < 105 ? 3 : 4);
    }
}
