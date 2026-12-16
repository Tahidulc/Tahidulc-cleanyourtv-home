package com.gathin.homefieldtv.sports;

import com.gathin.broadcast.AsSeen;
import com.gathin.broadcast.MatchStats;
import com.gathin.broadcast.SideStats;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The stats beside Homefield TV's scoreboard (BoardStats, by SideStats' names), worked out off the main thread from what
 * the board reads anyway: ESPN's summary (possession, shots, on target, corners, fouls, cards, pass accuracy, saves,
 * form, the table, the win chance before kick-off) and FotMob's match details (expected goals and on target, big chances,
 * touches in the box, duels, tackles, the momentum and who is on top, each side's longest spell on top, the shots since
 * the last goal, the top rated, the shot map, the head to head and each side's run). FotMob's own read is its shared
 * once-a-minute one (FotMob.forGame); nothing is read here that the board did not ask for, and nothing is made up.
 */
public final class StatsFeed {
    private StatsFeed() { }

    /** One read's stats: by name (SideStats.pick's), the latest moment it has in it (AsSeen), and FotMob's goals in it. */
    public static final class Read {
        public final Map<String, String[]> by = new HashMap<>();
        public int upTo = -1;
        public int[] goals = {-1, -1};
    }

    /**
     * The game's stats now (off the main thread): ESPN's from its summary s (null: none), FotMob's on top when fotmob (its
     * read shared with the board's own, at most once a minute). homeCode and awayCode name the sides as the board does
     * ("HAR"), home and away as words do ("Harbourside").
     */
    public static Read read(Game g, Espn.Summary s, boolean fotmob, String homeCode, String awayCode, String home, String away) {
        Read out = new Read();
        if (g == null) return out;
        boolean pre = g.state == Game.PRE, over = g.state == Game.POST;
        FotMob.Match m = null;
        if (fotmob && g.id != null) {
            try {
                m = FotMob.forGame(g.id, g.homeName, g.awayName, g.kickoff);
            } catch (RuntimeException ignored) {
                m = null;
            }
        }
        if (m != null) {
            out.by.putAll(SideStats.fromFotMob(m.stats));
            out.upTo = AsSeen.latest(m.shotsRaw, m.events);
            out.goals = AsSeen.goals(m.shotsRaw, m.homeTeamId);
        }
        if (s != null) {
            if (!pre) espn(out.by, s);
            out.upTo = Math.max(out.upTo, AsSeen.latestMinute(s.events, 0));
            String fh = SideStats.form(s.homeLast), fa = SideStats.form(s.awayLast);
            if (fh.isEmpty()) fh = g.homeForm == null ? "" : g.homeForm;
            if (fa.isEmpty()) fa = g.awayForm == null ? "" : g.awayForm;
            if (!fh.isEmpty() && !fa.isEmpty()) out.by.put("Form", new String[]{"Form", fh, fa, "form"});
            String th = place(s.table, s.homeId), ta = place(s.table, s.awayId);
            if (!th.isEmpty() && !ta.isEmpty()) out.by.put("League table", new String[]{"League table", th, ta, "text"});
            if (s.win != null) out.by.put("Win chance", new String[]{"Win chance", s.win[0] + "%", s.win[2] + "%", "bar"});
        }
        // FotMob's pair alone (no ESPN summary, or before kick-off): kept only when it adds up
        if (s == null || pre) SideStats.shotsPair(out.by, null, null, out.by.get("Shots"), out.by.get("On target"));
        if (m != null) fotmob(out, m, g, s, pre, over, homeCode, awayCode, home, away);
        return out;
    }

    /** ESPN's basics (its own over FotMob's where both have them), its pass accuracy and its keepers' saves. */
    private static void espn(Map<String, String[]> by, Espn.Summary s) {
        // Shots and on target as one pair from one source (SideStats.shotsPair): never ESPN's shots with FotMob's on target
        String[] fmShots = by.get("Shots"), fmOn = by.get("On target"), eShots = null, eOn = null;
        for (String[] x : s.stats) {
            if (x == null || x.length < 3 || x[1] == null || x[2] == null) continue;
            if ("Shots".equals(x[0])) eShots = x;
            else if ("On target".equals(x[0])) eOn = x;
        }
        for (String[] x : s.stats) {
            if (x.length < 3 || x[1] == null || x[2] == null) continue;
            if ("Shots".equals(x[0]) || "On target".equals(x[0])) continue;
            if (x.length < 3 || x[1] == null || x[2] == null) continue;
            String hv = x[1], av = x[2];
            if ("Possession".equals(x[0])) {
                hv = Math.round(SideStats.number(hv)) + "%";
                av = Math.round(SideStats.number(av)) + "%";
            }
            by.put(x[0], new String[]{x[0], hv, av, "bar"});
        }
        SideStats.shotsPair(by, eShots, eOn, fmShots, fmOn);
        String ph = passes(s.homeNumbers), pa = passes(s.awayNumbers);
        if (!ph.isEmpty() && !pa.isEmpty()) by.put("Pass accuracy", new String[]{"Pass accuracy", ph, pa, "bar"});
        if (!by.containsKey("Saves")) {
            String hs = s.homeNumbers.get("saves"), as = s.awayNumbers.get("saves");
            String[] on = by.get("On target");
            String[] sv = hs == null || as == null ? null : SideStats.saves(new String[]{hs, as}, on == null ? null : new String[]{on[1], on[2]});
            if (sv != null) by.put("Saves", sv);
        }
    }

    /** FotMob's: its figures by name, who is on top, the spells, the xG story, since the goal, the top rated, the map, the meetings. */
    private static void fotmob(Read out, FotMob.Match m, Game g, Espn.Summary s, boolean pre, boolean over, String hc, String ac,
            String home, String away) {
        Map<String, String[]> by = out.by;
        bar(by, m, "expected_goals", "Expected goals");
        bar(by, m, "expected_goals_on_target", "xG on target");
        bar(by, m, "big_chance", "Big chances");
        bar(by, m, "touches_opp_box", "Touches in box");
        String[] dist = m.stats.get("physical_metrics_distance_covered");
        if (dist != null) {
            String dh = FotMob.km(dist[0]), da = FotMob.km(dist[1]);
            if (dh != null && da != null) by.put("Distance run", new String[]{"Distance run", dh + " km", da + " km", "bar"});
        }
        // Before kick-off: the meetings and each side's run.
        String[] h2h = MatchStats.h2h(m.h2h, m.homeTeamId, m.awayTeamId, hc, ac);
        if (h2h != null) by.put("Head to head", h2h);
        String[] sh = MatchStats.streak(m.homeForm, hc), sa = MatchStats.streak(m.awayForm, ac);
        if (sh != null) by.put("Streak home", sh);
        if (sa != null) by.put("Streak away", sa);
        if (pre) return;
        int now = m.momentum.isEmpty() ? -1 : m.momentum.get(m.momentum.size() - 1)[0];
        int minute = Math.max(now, minuteOf(out.upTo));
        String[] top = SideStats.whoIsOnTop(m.momentum, now, home, away);
        if (top != null) by.put("Who's on top", top);
        String[] spell = SideStats.longestSpell(m.momentum, now);
        if (spell != null) by.put("Longest spell on top", spell);
        String[] since = SideStats.sinceGoal(m.shotsRaw, m.homeTeamId, Math.max(minute, now));
        if (since != null) by.put("Since the goal", since);
        String[] xg = m.stats.get("expected_goals");
        if (xg != null && out.goals[0] >= 0) {
            String[] story = SideStats.xgStory(SideStats.number(xg[0]), SideStats.number(xg[1]), out.goals[0], out.goals[1], home, away);
            if (story != null) by.put("xG story", story);
        }
        String[] best = SideStats.topRated(over ? "Player of the match" : "Top rated", m.homeTop, m.awayTop);
        if (best != null) by.put(over ? "Player of the match" : "Top rated", best);
        if (over && m.potm != null && !m.potm[0].isEmpty() && !m.potm[2].isEmpty()) {
            boolean homeSide = m.potm[1] != null && g.homeName != null && FotMob.sameClub(m.potm[1], g.homeName);
            by.put("Player of the match", new String[]{"Player of the match", SideStats.surname(m.potm[0]), m.potm[2], "player",
                    homeSide ? "1" : "2", m.potm[0]});
        }
        String[] map = SideStats.shotMap(m.shots, g.halftime, hc, ac);
        if (map != null) by.put("Shot map", map);
        for (String[] i : m.insights) {
            String said = FotMob.insight(i, m, hc, ac);
            if (said != null && said.length() <= 64) {
                by.put("Insight", new String[]{"Did you know", said, "", "one"});
                break;
            }
        }
        // The table as it stands, the score as FotMob has it in this read.
        if (s != null && s.standings != null && out.goals[0] >= 0) {
            String[] t = MatchStats.asItStands(s.standings, g.homeId, g.awayId, out.goals[0], out.goals[1], hc, ac);
            if (t != null) by.put("As it stands", t);
        }
        // Each side's drought: still without a goal at the half hour, after a run without one.
        if (out.goals[0] >= 0) {
            String[] dh = MatchStats.drought(m.homeForm, hc, out.goals[0], minute), da = MatchStats.drought(m.awayForm, ac, out.goals[1], minute);
            if (dh != null) by.put("Goal drought home", dh);
            if (da != null) by.put("Goal drought away", da);
        }
    }

    /** Pure: a moment's minute (AsSeen.at's: its half, then the game's clock in seconds); -1 for none. */
    static int minuteOf(int at) {
        if (at < 0) return -1;
        return (at - AsSeen.at(AsSeen.periodOf(at), 0)) / 60;
    }

    private static void bar(Map<String, String[]> by, FotMob.Match m, String key, String name) {
        String[] v = m.stats.get(key);
        if (v == null || v[0].isEmpty() || v[1].isEmpty()) return;
        by.put(name, new String[]{name, v[0], v[1], "bar"});
    }

    /** Pure: the share of a side's passes that found a team-mate ("84%"); "" without its figures. */
    static String passes(Map<String, String> m) {
        int ok = (int) SideStats.number(m.get("accuratePasses")), all = (int) SideStats.number(m.get("totalPasses"));
        return all > 0 ? Math.round(ok * 100f / all) + "%" : "";
    }

    /** Pure: a side's place in the table and its points ("2nd · 61 pts"); "" when it isn't in it. */
    static String place(List<String[]> table, String teamId) {
        for (String[] t : table) {
            if (teamId == null || teamId.isEmpty() || t.length < 4 || !teamId.equals(t[0])) continue;
            int rank = (int) SideStats.number(t[2]);
            if (rank <= 0) return "";
            return MatchStats.ordinal(rank) + " · " + (t[3] == null || t[3].isEmpty() ? "0" : t[3]) + " pts";
        }
        return "";
    }

    /**
     * A scorer's season after his goal (off the main thread): his goals and assists in the game's competition from ESPN's
     * athlete overview, tonight's goals counted ({"This season", ...}); null when ESPN has none or he can't be found in the
     * line-ups.
     */
    public static String[] scorerSeason(Game g, String scorer, List<String[]> lineup, int tonight) {
        if (g == null || scorer == null || scorer.isEmpty()) return null;
        String id = SideStats.athleteId(lineup, scorer, Espn.P_NAME, Espn.P_SHORT, Espn.P_ID);
        if (id == null) return null;
        org.json.JSONObject o = Espn.athleteOverview(g.slug, id);
        String comp = g.leagueName == null || g.leagueName.isEmpty() ? Espn.name(g.slug) : g.leagueName;
        int[] season = SideStats.season(o, g.id, comp, Espn.name(g.slug));
        return SideStats.seasonLine(scorer, season, tonight, comp);
    }
}
