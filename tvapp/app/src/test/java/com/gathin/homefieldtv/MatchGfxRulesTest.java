package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.BroadcastPop;
import com.gathin.broadcast.FullTime;
import com.gathin.broadcast.MatchGfx;
import com.gathin.broadcast.PopUps;
import com.gathin.broadcast.ShotMap;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The football graphics' rules (MatchGfx, BoardGraphics' pure parts): when each comes and what it says. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MatchGfxRulesTest {

    @Test public void theBuildUpsWindowsComeInTurnAndNeverAfterKickOff() {
        long min = 60_000L;
        assertTrue(MatchGfx.due(MatchGfx.FORMATIONS, 25 * min));
        assertFalse(MatchGfx.due(MatchGfx.FORMATIONS, 31 * min));
        assertFalse(MatchGfx.due(MatchGfx.FORMATIONS, 20 * min));
        assertTrue(MatchGfx.due(MatchGfx.WATCH, 10 * min));
        assertTrue(MatchGfx.due(MatchGfx.OFFICIALS, 7 * min));
        assertTrue(MatchGfx.due(MatchGfx.TUNNEL, 3 * min));
        assertFalse(MatchGfx.due(MatchGfx.TUNNEL, 30_000L));
        assertFalse(MatchGfx.due(MatchGfx.TUNNEL, -min));
        // in-match kinds have no window before kick-off
        assertFalse(MatchGfx.due(MatchGfx.PENALTY, 3 * min));
        // the windows never overlap, so one comes at a time
        for (long t = 0; t <= 40 * min; t += 15_000L) {
            int n = 0;
            for (int k : new int[]{MatchGfx.FORMATIONS, MatchGfx.WATCH, MatchGfx.OFFICIALS, MatchGfx.TUNNEL}) if (MatchGfx.due(k, t)) n++;
            assertTrue("at " + t, n <= 1);
        }
        assertEquals("5 MINS", MatchGfx.countdown(4 * min + 32_000L));
        assertEquals("1 MIN", MatchGfx.countdown(20_000L));
    }

    @Test public void milestonesAreTheRoundTotals() {
        assertEquals(10, MatchGfx.nextMilestone(9));
        assertTrue(MatchGfx.oneAway(9));
        assertFalse(MatchGfx.oneAway(8));
        assertTrue(MatchGfx.oneAway(14));
        assertEquals(10, MatchGfx.reached(9, 10));
        assertEquals(10, MatchGfx.reached(9, 11));
        assertEquals(0, MatchGfx.reached(10, 11));
        assertEquals("1st", MatchGfx.ordinal(1));
        assertEquals("12th", MatchGfx.ordinal(12));
        assertEquals("22nd", MatchGfx.ordinal(22));
        List<MatchGfx.Season> all = new ArrayList<>();
        all.add(season("1", "Bukayo Saka", 9));
        all.add(season("2", "Bryan Mbeumo", 14));
        all.add(season("3", "Declan Rice", 3));
        List<MatchGfx.Season> brink = MatchGfx.onTheBrink(all, 3);
        assertEquals(2, brink.size());
        assertEquals("Bryan Mbeumo", brink.get(0).name);
        String[] row = BoardGraphics.watchRow(brink.get(1), "Premier League");
        assertEquals("1 GOAL AWAY", row[0]);
        assertEquals("NEXT: 10", row[3]);
        assertTrue(row[1].startsWith("9 Premier League goals this season"));
    }

    @Test public void theRaceComesOnlyForAScorerNearTheTop() {
        List<MatchGfx.Leader> top = new ArrayList<>();
        top.add(new MatchGfx.Leader("10", "Erling Haaland", "Man City", 18));
        top.add(new MatchGfx.Leader("11", "Benjamin Sesko", "Man Utd", 14));
        top.add(new MatchGfx.Leader("12", "Bukayo Saka", "Arsenal", 11));
        top.add(new MatchGfx.Leader("13", "A", "X", 9));
        top.add(new MatchGfx.Leader("14", "B", "X", 8));
        top.add(new MatchGfx.Leader("15", "C", "X", 4));
        assertNull(MatchGfx.contender(top, "15", "C"));
        assertNull(MatchGfx.contender(top, "99", "Nobody"));
        MatchGfx.Leader s = MatchGfx.contender(top, "", "Benjamin Sesko");
        assertNotNull(s);
        List<MatchGfx.Leader> race = MatchGfx.race(top, s, 1);
        assertEquals(3, race.size());
        assertEquals(15, race.get(1).goals);
        assertEquals("Haaland 18, 3 clear", MatchGfx.raceLine(race));
        race = MatchGfx.race(top, s, 4);
        assertEquals("Sesko", MatchGfx.surnameOf(race.get(0).name));
        assertEquals("Level at the top on 18", MatchGfx.raceLine(race));
        assertEquals(1, BoardGraphics.placeOf(race, 1));
    }

    @Test public void aGoalCountsTheScorersGoalsTodayUpToIt() {
        List<String[]> goals = new ArrayList<>();
        goals.add(new String[]{"G|1|10|Saka", "Saka", "10'", "home", "", "7"});
        goals.add(new String[]{"G|1|20|Rice", "Rice", "20'", "home", "og", "8"});
        goals.add(new String[]{"G|1|30|Saka", "Saka", "30'", "home", "pen", "7"});
        goals.add(new String[]{"G|1|50|Saka", "Saka", "50'", "home", "", "7"});
        assertEquals(1, BoardGraphics.todayGoals(goals, goals.get(0), "7", "Saka"));
        assertEquals(2, BoardGraphics.todayGoals(goals, goals.get(2), "7", "Saka"));
        assertEquals(3, BoardGraphics.todayGoals(goals, goals.get(3), "", "Saka"));
    }

    @Test public void aStreakOnlyWhenItIsAtRiskOrOver() {
        List<MatchGfx.Result> rs = results("WWDWWWDWW", new int[]{0, 0, 0, 0, 1, 0, 1, 0, 0});
        assertEquals(9, MatchGfx.unbeaten(rs));
        assertEquals(2, MatchGfx.cleanSheets(rs));
        assertNull(MatchGfx.streak(rs, false, true, "Raya"));
        String[] st = MatchGfx.streak(rs, true, false, "Raya");
        assertEquals("UNBEATEN IN 9", st[0]);
        assertEquals("AT RISK", st[4]);
        List<MatchGfx.Result> clean = results("WWDW", new int[]{0, 0, 0, 0});
        st = MatchGfx.streak(clean, false, true, "Raya");
        assertEquals("4 CLEAN SHEETS IN A ROW", st[0]);
        assertEquals("ENDED", st[4]);
        assertNull(MatchGfx.streak(new ArrayList<>(), true, true, ""));
    }

    @Test public void whatTheyNeedComesOnlyWhenAGoalChangesTheTable() {
        List<FullTime.Club> base = new ArrayList<>();
        String[][] t = {{"1", "Man City", "17", "36", "30", "15"}, {"2", "Arsenal", "16", "34", "28", "12"}, {"3", "Liverpool", "17", "34", "30", "18"},
                {"4", "Chelsea", "17", "30", "28", "20"}, {"5", "Man Utd", "16", "27", "25", "22"}};
        for (int i = 0; i < t.length; i++) base.add(club(t[i], i + 1));
        // Arsenal 1-1 Man Utd: 35 points, a point behind City; a goal takes them top on 37
        String[] n = MatchGfx.need(base, "2", "5", 1, 1);
        assertNotNull(n);
        assertEquals("1", n[0]);
        assertEquals("top", n[1]);
        List<String[]> rows = MatchGfx.needRows(base, "2", "5", 1, 1, 1);
        assertFalse(rows.isEmpty());
        boolean mine = false;
        for (String[] r : rows) if (r != null && "1".equals(r[6])) mine = "Arsenal".equals(r[1]) && "1st".equals(r[5]);
        assertTrue(mine);
        // already top and winning: nothing to say
        assertNull(MatchGfx.need(base, "1", "4", 2, 0));
    }

    @Test public void anInjuryEndsCarryingOnOrReplaced() {
        List<String[]> lines = new ArrayList<>();
        lines.add(new String[]{"Delay in match because of an injury Jurriën Timber (Arsenal).", "52'", "1"});
        lines.add(new String[]{"Delay over. They are ready to continue.", "54'", "2"});
        lines.add(new String[]{"Delay in match because of an injury Bryan Mbeumo (Manchester United).", "70'", "3"});
        List<String[]> events = new ArrayList<>();
        events.add(new String[]{"72'", "Substitution", "Amad", "away", "k", "Bryan Mbeumo"});
        List<MatchGfx.Injury> in = MatchGfx.injuries(lines, events);
        assertEquals(2, in.size());
        assertEquals(1, in.get(0).state);
        assertEquals("Arsenal", in.get(0).club);
        assertEquals(2, in.get(1).state);
        assertEquals("Amad", in.get(1).by);
        assertEquals(1, BoardGraphics.sideOf("Arsenal", "Arsenal", "Manchester United"));
        assertEquals(2, BoardGraphics.sideOf("Manchester United", "Arsenal", "Manchester United"));
        assertEquals(0, BoardGraphics.sideOf("", "Arsenal", "Manchester United"));
        // still being treated: nothing yet
        List<String[]> open = new ArrayList<>();
        open.add(lines.get(0));
        assertEquals(0, MatchGfx.injuries(open, new ArrayList<>()).get(0).state);
    }

    @Test public void aShapeChangeNeedsTwoRealFormations() {
        assertTrue(MatchGfx.shapeChanged("4-3-3", "4-4-2"));
        assertFalse(MatchGfx.shapeChanged("4-3-3", "4-3-3"));
        assertFalse(MatchGfx.shapeChanged("", "4-4-2"));
        assertFalse(MatchGfx.shapeChanged("4-3-3", "4-4-3"));
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"7", "Saka", "F", "1", "9", "Saka", "", "70'"});
        rows.add(new String[]{"23", "Merino", "M", "0", "", "Merino", "70'", ""});
        rows.add(new String[]{"9", "Jesus", "F", "0", "", "Jesus", "", ""});
        List<String[]> on = MatchGfx.onPitch(rows, 3, 6, 7);
        assertEquals(1, on.size());
        assertEquals("Merino", on.get(0)[1]);
        assertEquals("1", on.get(0)[3]);
    }

    @Test public void theShootOutSaysWhoMustScoreAndWhoWon() {
        List<Integer> a = new ArrayList<>(Arrays.asList(1, 1, 0, 1, 1)), b = new ArrayList<>(Arrays.asList(1, 1, 1, 0));
        assertEquals(2, MatchGfx.mustScore(a, b));
        assertEquals("MUN must score", BoardGraphics.shootoutWords(a, b, "ARS", "MUN"));
        b.add(0);
        assertTrue(MatchGfx.settled(a, b));
        assertEquals("ARS win 4-3", BoardGraphics.shootoutWords(a, b, "ARS", "MUN"));
        assertEquals("ARS 1-0 MUN", BoardGraphics.shootoutWords(Arrays.asList(1), new ArrayList<>(), "ARS", "MUN"));
    }

    @Test public void expectedGoalsNeedFotMobsXg() {
        List<ShotMap.Shot> shots = new ArrayList<>();
        assertNull(MatchGfx.xgLines(shots, true, new ArrayList<>(), new ArrayList<>()));
        shots.add(shot(true, 23, 0.38, "goal", true));
        shots.add(shot(false, 41, 0.42, "goal", true));
        shots.add(shot(true, 60, 0.2, "miss", false));
        List<float[]> h = new ArrayList<>(), a = new ArrayList<>();
        float[] t = MatchGfx.xgLines(shots, true, h, a);
        assertEquals(1, h.size());
        assertEquals(0.38f, t[0], 0.001f);
        assertEquals(45f, t[2], 0.001f);
        assertEquals("0.38", MatchGfx.xg(t[0]));
        assertEquals(0.5f, MatchGfx.graphTop(0.38f, 0.42f), 0.001f);
        // no xG at all: nothing shown rather than zeros
        List<ShotMap.Shot> none = new ArrayList<>();
        none.add(shot(true, 10, 0, "miss", true));
        assertNull(MatchGfx.xgLines(none, false, new ArrayList<>(), new ArrayList<>()));
    }

    @Test public void theFeedsAreReadAsEspnGivesThem() throws Exception {
        JSONObject roster = new JSONObject("{\"athletes\":[{\"id\":\"7\",\"displayName\":\"Bukayo Saka\",\"statistics\":{\"splits\":{\"categories\":"
                + "[{\"stats\":[{\"name\":\"totalGoals\",\"value\":9},{\"name\":\"appearances\",\"value\":15}]}]}}},{\"id\":\"8\",\"displayName\":\"No Figures\"}]}");
        List<MatchGfx.Season> s = MatchGfx.seasons(roster, "Arsenal", true);
        assertEquals(1, s.size());
        assertEquals(9, s.get(0).goals);
        assertEquals(15, s.get(0).games);
        JSONObject stats = new JSONObject("{\"stats\":[{\"name\":\"goalsLeaders\",\"leaders\":[{\"value\":13,\"displayValue\":\"Matches: 15, Goals: 13\","
                + "\"athlete\":{\"id\":\"1\",\"displayName\":\"Erling Haaland\",\"team\":{\"name\":\"Manchester City\"}}}]}]}");
        List<MatchGfx.Leader> l = MatchGfx.leaders(stats);
        assertEquals(1, l.size());
        assertEquals(13, l.get(0).goals);
        assertEquals("Manchester City", l.get(0).club);
        assertTrue(MatchGfx.leaders(null).isEmpty());
        List<String[]> sched = new ArrayList<>();
        sched.add(new String[]{"a", "2025-08-01", "1", "Ars", "2", "9", "X", "0", "post"});
        sched.add(new String[]{"b", "2025-08-08", "9", "X", "1", "1", "Ars", "1", "post"});
        sched.add(new String[]{"c", "2025-08-15", "1", "Ars", "", "9", "X", "", "pre"});
        List<MatchGfx.Result> rs = MatchGfx.results(sched, "1", "c");
        assertEquals(2, rs.size());
        assertEquals("W", rs.get(0).r);
        assertEquals("D", rs.get(1).r);
    }

    @Test public void theBigOnesAreAFifthSmallerAndEveryOneIsAtTheChosenPlace() {
        assertTrue(MatchGfx.BIG_K <= 0.8f && MatchGfx.BIG_K >= 0.75f);
        for (int k = MatchGfx.FORMATIONS; k <= MatchGfx.SHOOTOUT; k++) {
            boolean big = k == MatchGfx.FORMATIONS || k == MatchGfx.NEED || k == MatchGfx.SHAPE || k == MatchGfx.XG
                    || k == MatchGfx.POSITIONS || k == MatchGfx.SHOOTOUT;
            assertEquals(MatchGfx.word(k), big, MatchGfx.big(k));
            assertFalse(MatchGfx.word(k).isEmpty());
            assertNotNull(MatchGfx.group(k));
        }
        // a graphic is a broadcast panel of its own kind, placed as every pop-up is (PopUps.at), never fixed to the middle
        MatchGfx.Card c = new MatchGfx.Card();
        c.kind = MatchGfx.XG;
        BroadcastPop.Spec s = MatchGfx.spec(c, "eng.1", "Premier League");
        assertEquals(BroadcastPop.GFX, s.type);
        assertTrue(s.bigGfx());
        int[] bl = PopUps.at(PopUps.BOTTOM_LEFT, 1920, 1080, 56, 40, 330, 92, 700, 380);
        int[] lt = PopUps.at(PopUps.LOWER_THIRD, 1920, 1080, 56, 40, 330, 92, 700, 380);
        assertTrue(bl[0] < 200);
        assertEquals(960, lt[0] + 350, 2);
        assertTrue(lt[1] + 380 > 1080 * 0.66f);
    }

    private static MatchGfx.Season season(String id, String name, int goals) {
        MatchGfx.Season s = new MatchGfx.Season();
        s.id = id;
        s.name = name;
        s.goals = goals;
        s.games = 15;
        return s;
    }

    private static FullTime.Club club(String[] r, int rank) {
        FullTime.Club c = new FullTime.Club();
        c.id = r[0];
        c.name = r[1];
        c.shortName = r[1];
        c.p = Integer.parseInt(r[2]);
        c.pts = Integer.parseInt(r[3]);
        c.gf = Integer.parseInt(r[4]);
        c.ga = Integer.parseInt(r[5]);
        c.rank = rank;
        return c;
    }

    private static ShotMap.Shot shot(boolean home, int minute, double xg, String kind, boolean first) {
        ShotMap.Shot s = new ShotMap.Shot();
        s.home = home;
        s.minute = minute;
        s.xg = xg;
        s.kind = kind;
        s.firstHalf = first;
        return s;
    }

    private static List<MatchGfx.Result> results(String form, int[] against) {
        List<MatchGfx.Result> out = new ArrayList<>();
        for (int i = 0; i < form.length(); i++) {
            char r = form.charAt(i);
            int ga = against[i];
            out.add(new MatchGfx.Result(r == 'W' ? ga + 1 : r == 'D' ? ga : 0, r == 'L' ? 1 : ga));
        }
        return out;
    }
}
