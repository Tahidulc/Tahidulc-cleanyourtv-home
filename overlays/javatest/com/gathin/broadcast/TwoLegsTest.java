package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Two-legged ties and extra time: the first leg from the reads the apps take, the bar's words, the clock's, when it hides. */
public class TwoLegsTest {
    /** ESPN's summary header's competition in a second leg: the leg, the series' aggregates, the score now. */
    static final String ESPN = "{\"leg\":{\"value\":2,\"displayValue\":\"2nd Leg\"},"
            + "\"series\":{\"type\":\"aggregate\",\"title\":\"Aggregate\",\"summary\":\"Agg 3-3\",\"totalCompetitions\":2,"
            + "\"competitors\":[{\"id\":\"101\",\"aggregateScore\":3},{\"id\":\"202\",\"aggregateScore\":3}]},"
            + "\"competitors\":[{\"id\":\"101\",\"homeAway\":\"home\",\"score\":\"2\"},{\"id\":\"202\",\"homeAway\":\"away\",\"score\":\"1\"}]}";

    @Test public void theFirstLegFromEspnsSummary() throws Exception {
        TwoLegs.Tie t = TwoLegs.espn(new JSONObject(ESPN));
        assertNotNull(t);
        assertEquals(2, t.leg);
        assertTrue(t.second());
        // home now 2 of its 3, away 1 of its 3: the first leg 1-2 (this game's home side first)
        assertEquals(1, t.firstHome);
        assertEquals(2, t.firstAway);
        // a first leg: a tie, but nothing for the bar
        TwoLegs.Tie first = TwoLegs.espn(new JSONObject("{\"leg\":{\"value\":1},\"competitors\":[]}"));
        assertEquals(1, first.leg);
        assertFalse(first.second());
        // not a tie at all
        assertNull(TwoLegs.espn(new JSONObject("{\"competitors\":[{\"homeAway\":\"home\",\"score\":\"0\"}]}")));
        assertNull(TwoLegs.espn(null));
    }

    @Test public void theFirstLegFromFotmobsDetails() throws Exception {
        JSONObject d = new JSONObject("{\"header\":{\"teams\":[{\"name\":\"Riverside\",\"score\":2},{\"name\":\"Harbourside\",\"score\":1}],"
                + "\"status\":{\"aggregatedStr\":\"3 - 3\",\"tvLeg\":\"2nd leg\"}}}");
        TwoLegs.Tie t = TwoLegs.fotmob(d);
        assertNotNull(t);
        assertEquals(1, t.firstHome);
        assertEquals(2, t.firstAway);
        assertNull(TwoLegs.fotmob(new JSONObject("{\"header\":{\"status\":{}}}")));
        // sums that make no sense: none
        assertNull(TwoLegs.fotmob(new JSONObject("{\"header\":{\"teams\":[{\"score\":4},{\"score\":0}],\"status\":{\"aggregatedStr\":\"3 - 3\"}}}")));
    }

    @Test public void theBarsWords() throws Exception {
        TwoLegs.Tie t = TwoLegs.espn(new JSONObject(ESPN));
        TwoLegs.Line l = TwoLegs.line(t, 2, 1, "Riverside", "Harbourside", false, false);
        assertEquals("AGG", l.chip);
        assertEquals("3–3", l.agg);
        assertEquals("2nd leg", l.note);
        // the first leg as it was played: the away side at home then
        assertEquals("Harbourside 2–1 Riverside", l.second);
        assertEquals(2, l.secondSide);
        assertFalse(l.awayGoals);
        // the score as the board shows it moves the aggregate
        assertEquals("4–3", TwoLegs.line(t, 3, 1, "Riverside", "Harbourside", false, false).agg);
        // extra time: one line, its note
        TwoLegs.Line et = TwoLegs.line(t, 2, 1, "Riverside", "Harbourside", true, false);
        assertTrue(et.et);
        assertEquals("penalties if level at 120", et.note);
        assertEquals("extra time", TwoLegs.line(t, 3, 1, "Riverside", "Harbourside", true, false).note);
        assertNull(TwoLegs.line(null, 2, 1, "A", "B", false, false));
        assertNull(TwoLegs.line(t, -1, 1, "A", "B", false, false));
    }

    @Test public void awayGoalsOnlyWhereTheyStillCount() throws Exception {
        // none of the big competitions counts them now
        for (String s : new String[]{"uefa.champions", "uefa.europa", "eng.league_cup", "conmebol.libertadores"}) assertFalse(s, TwoLegs.awayGoals(s));
        TwoLegs.Tie t = TwoLegs.espn(new JSONObject(ESPN));
        // where the rule counts: level at 3-3, the home side's away goals 1 (its first leg), the away side's tonight 1: level too
        assertFalse(TwoLegs.line(t, 2, 1, "Riverside", "Harbourside", false, true).awayGoals);
        TwoLegs.Tie u = new TwoLegs.Tie();
        u.leg = 2;
        u.firstHome = 0;
        u.firstAway = 2;
        // 2-0 tonight: 2-2 on aggregate, and no away goal either side
        TwoLegs.Line l = TwoLegs.line(u, 2, 0, "Riverside", "Harbourside", false, true);
        assertFalse("0 v 0 on away goals: level, the plain line", l.awayGoals);
        TwoLegs.Tie v = new TwoLegs.Tie();
        v.leg = 2;
        v.firstHome = 1;
        v.firstAway = 2;
        TwoLegs.Line w = TwoLegs.line(v, 1, 0, "Riverside", "Harbourside", false, true);
        assertTrue(w.awayGoals);
        assertEquals(1, w.secondSide);
        assertEquals("Riverside ahead on away goals (1 v 0)", w.second);
    }

    @Test public void theClockInExtraTime() {
        assertEquals("ET 1ST HALF", TwoLegs.etWords(3));
        assertEquals("ET 2ND HALF", TwoLegs.etWords(4));
        assertEquals("", TwoLegs.etWords(2));
        assertEquals("ET 1ST HALF", TwoLegs.etWords(3, 98, true));
        assertEquals("ET 2ND HALF", TwoLegs.etWords(0, 112, true));
        // not before the picture's clock is past 90, not in the second half's added time, not when not live
        assertEquals("", TwoLegs.etWords(3, 89, true));
        assertEquals("", TwoLegs.etWords(2, 93, true));
        assertEquals("", TwoLegs.etWords(3, 98, false));
        assertEquals("", TwoLegs.etWords(5, 120, true));
        // the kit boards' amber only off added time's red and before kick-off
        CompBug.Data d = new CompBug.Data();
        d.et = "ET 1ST HALF";
        assertTrue(CompBug.extraTime(d));
        d.stoppage = true;
        assertFalse(CompBug.extraTime(d));
    }

    private static MatchExtras.Now now(boolean live, boolean shootout) {
        MatchExtras.Now n = new MatchExtras.Now();
        n.live = live;
        n.shootout = shootout;
        n.home = 2;
        n.away = 1;
        return n;
    }

    @Test public void theBarHidesInAShootoutAndOffPlay() throws Exception {
        TwoLegs.Tie t = TwoLegs.espn(new JSONObject(ESPN));
        MatchExtras.Match m = new MatchExtras.Match();
        m.homeName = "Riverside";
        m.awayName = "Harbourside";
        assertNotNull(MatchExtras.barLine(t, m, now(true, false)));
        assertNull("the shootout's own strip says it", MatchExtras.barLine(t, m, now(true, true)));
        assertNull("before kick-off and over", MatchExtras.barLine(t, m, now(false, false)));
        MatchExtras.Now off = now(true, false);
        off.aggOn = false;
        assertNull(MatchExtras.barLine(t, m, off));
        MatchExtras.Now et = now(true, false);
        et.et = "ET 2ND HALF";
        assertTrue(MatchExtras.barLine(t, m, et).et);
        assertNull(MatchExtras.barLine(null, m, now(true, false)));
    }

    @Test public void theExtrasPureParts() throws Exception {
        List<String[]> evs = Arrays.asList(new String[]{"12'", "Goal", "A", "home"}, new String[]{"30'", "Yellow Card", "B", "away"},
                new String[]{"44'", "Substitution", "C", "home"}, new String[]{"90'+2'", "Goal - Header", "D", "away"});
        assertEquals(Arrays.asList(12, 30, 92), MatchExtras.moments(evs));
        List<String[]> table = Arrays.asList(new String[]{"101", "Riverside", "3", "30", "14"}, new String[]{"202", "Harbourside", "9", "20", "13"});
        int[] w = MatchExtras.weeks(table, "101", "202", 0L);
        assertEquals(15, w[1]);
        assertEquals(14, w[2]);
        assertTrue(MatchExtras.overlaps(new int[]{0, 0, 10, 10}, new int[]{5, 5, 10, 10}));
        assertFalse(MatchExtras.overlaps(new int[]{0, 0, 10, 10}, new int[]{10, 0, 10, 10}));
        java.util.Map<String, Integer> season = MatchExtras.seasonOf(new JSONObject(BansTest.ROSTER), null);
        assertEquals(Integer.valueOf(4), season.get("e5002"));
    }
}
