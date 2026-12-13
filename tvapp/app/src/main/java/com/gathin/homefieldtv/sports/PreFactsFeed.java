package com.gathin.homefieldtv.sports;

import com.gathin.broadcast.BoardFx;
import com.gathin.broadcast.PreFacts;
import com.gathin.broadcast.SideStats;

import java.util.Set;

/**
 * The facts for the strip under the board before kick-off (PreFacts), from what the board already reads: the game's
 * summary (its last read, kept by the board) and FotMob's details (its shared once-a-minute read, the same the board's
 * pre-match stats ask for, and only in their window). Off the main thread; nothing read that the board did not already.
 */
public final class PreFactsFeed {
    private PreFactsFeed() {}

    /** Pure but for FotMob's shared read: the facts for g now (starred: the family's clubs' ESPN ids). */
    public static java.util.List<PreFacts.Fact> facts(Game g, Espn.Summary s, Set<String> starred, long now) {
        FotMob.Match m = null;
        if (g != null && g.id != null && g.state == Game.PRE && g.kickoff - now <= SideStats.PRE_MS + 5 * 60_000L) {
            try {
                m = FotMob.forGame(g.id, g.homeName, g.awayName, g.kickoff);
            } catch (RuntimeException ignored) {
                m = null;
            }
        }
        return PreFacts.build(input(g, s, m, starred, now));
    }

    /** Pure: what the facts are made from, for the tests. */
    static PreFacts.Input input(Game g, Espn.Summary s, FotMob.Match m, Set<String> starred, long now) {
        PreFacts.Input in = new PreFacts.Input();
        in.now = now;
        if (g == null) return in;
        in.home = word(g.homeName, g.home);
        in.away = word(g.awayName, g.away);
        in.homeCode = word(g.home, g.homeName);
        in.awayCode = word(g.away, g.awayName);
        in.homeId = g.homeId == null ? "" : g.homeId;
        in.awayId = g.awayId == null ? "" : g.awayId;
        in.venue = g.venue == null ? "" : g.venue;
        in.kickoff = g.kickoff;
        in.homeForm = g.homeForm == null ? "" : g.homeForm;
        in.awayForm = g.awayForm == null ? "" : g.awayForm;
        if (starred != null) in.mine = starred.contains(in.homeId) && !in.homeId.isEmpty() ? 1
                : starred.contains(in.awayId) && !in.awayId.isEmpty() ? 2 : 0;
        if (s != null) {
            in.homeLast.addAll(s.homeLast);
            in.awayLast.addAll(s.awayLast);
            in.table.addAll(s.table);
            in.leaders.addAll(s.leaders);
            in.meetings.addAll(s.meetings);
            in.win = s.win;
            in.referee = s.referee == null ? "" : s.referee;
            in.lineups = !s.homeLineup.isEmpty() && !s.awayLineup.isEmpty();
            in.homeShape = s.homeFormation == null ? "" : s.homeFormation;
            in.awayShape = s.awayFormation == null ? "" : s.awayFormation;
            if (!s.homeId.isEmpty()) in.homeId = s.homeId;
            if (!s.awayId.isEmpty()) in.awayId = s.awayId;
        }
        if (m != null) {
            in.h2h = m.h2h;
            in.homeRun = m.homeForm;
            in.awayRun = m.awayForm;
            in.homeTeamId = m.homeTeamId;
            in.awayTeamId = m.awayTeamId;
            if (in.referee.isEmpty() && m.referee != null) in.referee = m.referee;
            in.refereeCountry = m.refereeCountry == null ? "" : m.refereeCountry;
            if (m.weatherIcon >= 0) {
                in.sky = BoardFx.sky(m.weatherIcon, m.rain, m.snow, m.windKmh, m.cloudCover);
                in.windKmh = m.windKmh;
            }
        }
        in.open = "press OK";
        return in;
    }

    private static String word(String a, String b) {
        return a != null && !a.isEmpty() ? a : b == null ? "" : b;
    }
}
