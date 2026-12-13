package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The stats beside the scoreboard (SideStats), shared by Homefield TV and the phone: when the pages come out, who is on
 * top from FotMob's momentum, only the stats there really are, and the new ones (the xG story, since the goal, saves,
 * spells, a scorer's season, the win chance). Made-up clubs: Harbourside (HAR) and Northgate (NOR).
 */
public class SideStatsTest {

    // ---- when the pages come out ------------------------------------------------------------------------------------------

    @Test
    public void thePagesComeBeforeKickOffThroughEachHalfAtTheBreakAndAtFullTime() {
        assertEquals(SideStats.PRE, SideStats.slot(true, 8 * 60_000L, false, false, false, -1));
        assertNull("not in its last minute", SideStats.slot(true, 30_000L, false, false, false, -1));
        assertNull("not too early", SideStats.slot(true, 20 * 60_000L, false, false, false, -1));
        assertNull(SideStats.slot(false, 0, true, false, false, 5));
        assertEquals(SideStats.M15, SideStats.slot(false, 0, true, false, false, 15));
        assertEquals(SideStats.M30, SideStats.slot(false, 0, true, false, false, 31));
        assertEquals(SideStats.END1, SideStats.slot(false, 0, true, false, false, 42));
        assertEquals(SideStats.HT, SideStats.slot(false, 0, false, true, false, -1));
        assertEquals(SideStats.M60, SideStats.slot(false, 0, true, false, false, 60));
        assertEquals(SideStats.M75, SideStats.slot(false, 0, true, false, false, 76));
        assertEquals(SideStats.END2, SideStats.slot(false, 0, true, false, false, 87));
        assertEquals(SideStats.FT, SideStats.slot(false, 0, false, false, true, -1));
        // never between them, or without the board's minute
        for (int m : new int[]{0, 10, 20, 25, 36, 47, 52, 66, 70, 81, 92}) {
            assertNull("minute " + m, SideStats.slot(false, 0, true, false, false, m));
        }
        assertNull(SideStats.slot(false, 0, true, false, false, -1));
        // six moments in play, each a separate window (each once a game)
        Set<String> seen = new HashSet<>();
        for (int m = 0; m <= 95; m++) {
            String s = SideStats.slot(false, 0, true, false, false, m);
            if (s != null) seen.add(s);
        }
        assertEquals(6, seen.size());
    }

    @Test
    public void theStatsAreReadEveryMinuteAndEveryHalfMinuteNearAMoment() {
        assertEquals(60_000L, SideStats.readEvery(false, 0, true, false, 8));
        assertEquals(30_000L, SideStats.readEvery(false, 0, true, false, 12));
        assertEquals(30_000L, SideStats.readEvery(false, 0, true, false, 16));
        assertEquals(60_000L, SideStats.readEvery(false, 0, true, false, 22));
        assertEquals(30_000L, SideStats.readEvery(false, 0, false, true, -1));
        assertEquals(30_000L, SideStats.readEvery(true, 9 * 60_000L, false, false, -1));
        assertEquals(60_000L, SideStats.readEvery(true, 40 * 60_000L, false, false, -1));
        for (int m = 0; m < 100; m++) assertTrue(SideStats.readEvery(false, 0, true, false, m) >= 30_000L);
    }

    @Test
    public void aPageWaitsForTheGoalsPopUpAnAlertAndThePicture() {
        assertTrue(SideStats.mayShow(true, true, false, false, -1, false));
        assertFalse("the board away", SideStats.mayShow(false, true, false, false, -1, false));
        assertFalse("switched off", SideStats.mayShow(true, false, false, false, -1, false));
        assertFalse("an alert out beside the board", SideStats.mayShow(true, true, true, false, -1, false));
        assertFalse("the goal's pop-up or a lower third up", SideStats.mayShow(true, true, false, true, -1, false));
        assertFalse("just after a goal", SideStats.mayShow(true, true, false, false, 30_000L, false));
        assertTrue("a while after it", SideStats.mayShow(true, true, false, false, SideStats.QUIET_AFTER_GOAL_MS, false));
        assertFalse("the scores ahead of the picture", SideStats.mayShow(true, true, false, false, -1, true));
        AsSeen.Picture p = new AsSeen.Picture();
        p.home = 1;
        p.away = 0;
        p.scoresHome = 2;
        p.scoresAway = 0;
        assertTrue(SideStats.ahead(p));
        p.scoresHome = 1;
        assertFalse(SideStats.ahead(p));
        assertFalse(SideStats.ahead(null));
        // the goal's own page comes after the quiet time is over
        assertTrue(SideStats.AFTER_GOAL_MS >= SideStats.QUIET_AFTER_GOAL_MS);
    }

    // ---- only the stats there are ------------------------------------------------------------------------------------------

    private static Map<String, String[]> stats() {
        Map<String, String[]> by = new HashMap<>();
        by.put("Possession", new String[]{"Possession", "61%", "39%", "bar"});
        by.put("Shots", new String[]{"Shots", "9", "4", "bar"});
        by.put("On target", new String[]{"On target", "4", "1", "bar"});
        by.put("Expected goals", new String[]{"Expected goals", "1.84", "0.42", "bar"});
        by.put("Corners", new String[]{"Corners", "0", "0", "bar"});
        return by;
    }

    @Test
    public void aPageTakesOnlyTheStatsThereAreAndNoneThatSayNothing() {
        List<String[]> ht = SideStats.pick(SideStats.HT, stats());
        List<String> names = new ArrayList<>();
        for (String[] s : ht) names.add(s[0]);
        assertEquals(java.util.Arrays.asList("Possession", "Expected goals", "Shots", "On target"), names);
        assertFalse("nothing on both sides says nothing", names.contains("Corners"));
        // too few for its moment: none
        Map<String, String[]> one = new HashMap<>();
        one.put("Expected goals", stats().get("Expected goals"));
        assertTrue(SideStats.pick(SideStats.M30, one).isEmpty());
        assertTrue(SideStats.pick(SideStats.HT, new HashMap<>()).isEmpty());
        assertTrue(SideStats.pick("nothing", stats()).isEmpty());
        // before kick-off one is enough
        Map<String, String[]> pre = new HashMap<>();
        pre.put("Form", new String[]{"Form", "WWDLW", "LDLWW", "form"});
        assertEquals(1, SideStats.pick(SideStats.PRE, pre).size());
        // at most a few at each moment
        Map<String, String[]> lots = stats();
        for (String n : new String[]{"Big chances", "Top rated", "Pass accuracy", "Duels won", "Fouls"}) lots.put(n, new String[]{n, "3", "2", "bar"});
        lots.put("Shot map", new String[]{"Shot map", "0.5:0.5:1:0:0.10", "HAR 9 · 4 NOR", "map"});
        assertTrue(SideStats.pick(SideStats.HT, lots).size() <= 7);
        assertFalse(SideStats.worth(new String[]{"Shots", "", "3"}));
        assertFalse(SideStats.worth(null));
        assertTrue(SideStats.worth(new String[]{"xG story", "Harbourside's xG 1.8 · 0 goals — wasteful", "", "one"}));
    }

    @Test
    public void eachStatComesUnderItsOwnSwitch() {
        assertEquals("basics", SideStats.groupOf("Possession"));
        assertEquals("xg", SideStats.groupOf("Expected goals"));
        assertEquals("momentum", SideStats.groupOf("Who's on top"));
        assertEquals("spells", SideStats.groupOf("Longest spell on top"));
        assertEquals("since", SideStats.groupOf("Shots since 52'"));
        assertEquals("keeper", SideStats.groupOf("Saves"));
        assertEquals("duels", SideStats.groupOf("Tackles won"));
        assertEquals("ratings", SideStats.groupOf("Top rated"));
        assertEquals("scorer", SideStats.groupOf("This season"));
        assertEquals("shotmap", SideStats.groupOf("Shot map"));
        assertEquals("streaks", SideStats.groupOf("Streak home"));
        assertEquals("table", SideStats.groupOf("As it stands"));
        assertEquals("", SideStats.groupOf("Did you know"));
        // every group a stat comes under is one the menus list
        Set<String> keys = new HashSet<>(java.util.Arrays.asList(SideStats.keys()));
        for (String n : new String[]{"Possession", "Expected goals", "xG on target", "xG story", "Big chances", "Touches in box",
                "Who's on top", "Longest spell on top", "Since the goal", "Saves", "Duels won", "Top rated", "This season", "Shot map",
                "Form", "Win chance", "Streak away", "Head to head", "Goal drought home", "Comeback", "Early goal", "Referee",
                "League table", "Big save"}) {
            assertTrue(n, keys.contains(SideStats.groupOf(n)));
        }
        assertEquals(SideStats.GROUPS.length, keys.size());
    }

    // ---- who is on top -------------------------------------------------------------------------------------------------------

    private static List<int[]> momentum(int from, int to, int value) {
        List<int[]> out = new ArrayList<>();
        for (int m = from; m <= to; m++) out.add(new int[]{m, value});
        return out;
    }

    @Test
    public void whoIsOnTopSaysTheSideAndForHowLong() {
        // level for the first 22 minutes, then Harbourside pressing from 23 to 32
        List<int[]> mom = momentum(1, 22, 0);
        mom.addAll(momentum(23, 32, 40));
        int[] top = SideStats.onTop(mom, 32);
        assertArrayEquals(new int[]{1, 10}, top);
        assertEquals("Harbourside on top for the last 10 minutes", SideStats.onTopLine(top, "Harbourside", "Northgate"));
        // Northgate's turn, for a long while
        List<int[]> away = momentum(1, 40, -35);
        int[] t2 = SideStats.onTop(away, 40);
        assertEquals(2, t2[0]);
        assertEquals(30, t2[1]);
        assertEquals("Northgate on top for the last 30 minutes", SideStats.onTopLine(t2, "Harbourside", "Northgate"));
        // neither
        int[] even = SideStats.onTop(momentum(1, 30, 3), 30);
        assertEquals(0, even[0]);
        assertEquals("Evenly matched over the last 10 minutes", SideStats.onTopLine(even, "Harbourside", "Northgate"));
        // too little to say
        assertNull(SideStats.onTop(momentum(1, 2, 50), 2));
        assertNull(SideStats.onTop(null, 30));
        // the stat: the last fifteen minutes' wave (its minutes 17' to 32'), then the line
        String[] s = SideStats.whoIsOnTop(mom, 32, "Harbourside", "Northgate");
        assertNotNull(s);
        assertEquals("Who's on top", s[0]);
        assertEquals("wave", s[3]);
        assertEquals("Harbourside on top for the last 10 minutes", s[2]);
        assertEquals(16, SideStats.waveValues(s[1]).size());
        // what the picture has not reached is not used: up to minute 20 it was even
        assertEquals(0, SideStats.onTop(mom, 20)[0]);
    }

    @Test
    public void theLongestSpellOnTopIsEachSidesMostMinutesInARow() {
        List<int[]> mom = momentum(1, 5, 2);
        mom.addAll(momentum(6, 19, 30));   // Harbourside 6'–19'
        mom.add(new int[]{20, 1});           // one quiet minute
        mom.addAll(momentum(21, 23, 25));  // still Harbourside's
        mom.addAll(momentum(24, 30, -28)); // Northgate 24'–30'
        int[][] sp = SideStats.spells(mom, 30);
        assertArrayEquals(new int[]{18, 6, 23}, sp[0]);
        assertArrayEquals(new int[]{7, 24, 30}, sp[1]);
        String[] s = SideStats.longestSpell(mom, 30);
        assertEquals("Longest spell on top", s[0]);
        assertEquals("18 mins · 6'–23'", s[1]);
        assertEquals("7 mins · 24'–30'", s[2]);
        assertNull(SideStats.longestSpell(momentum(1, 30, 1), 30));
    }

    // ---- the new stats -------------------------------------------------------------------------------------------------------

    @Test
    public void theXgStorySaysWastefulOrClinicalOnlyWhenTheFiguresDo() {
        assertEquals("Harbourside's xG 1.8 · 0 goals — wasteful", SideStats.xgStory(1.84, 0.4, 0, 0, "Harbourside", "Northgate")[1]);
        assertEquals("Northgate's xG 0.6 · 2 goals — clinical", SideStats.xgStory(0.9, 0.6, 1, 2, "Harbourside", "Northgate")[1]);
        assertEquals("Harbourside making the better chances: xG 1.6 to 0.4",
                SideStats.xgStory(1.6, 0.4, 1, 0, "Harbourside", "Northgate")[1]);
        assertNull(SideStats.xgStory(0.5, 0.4, 0, 1, "Harbourside", "Northgate"));
        assertNull(SideStats.xgStory(-1, 0.4, 0, 0, "Harbourside", "Northgate"));
    }

    private static JSONObject shot(int min, int team, String type) throws Exception {
        return new JSONObject().put("min", min).put("teamId", team).put("eventType", type).put("period", "FirstHalf");
    }

    @Test
    public void theShotsSinceTheLastGoalCountFromItsMinute() throws Exception {
        JSONArray shots = new JSONArray()
                .put(shot(10, 1, "Miss")).put(shot(30, 2, "Goal"))
                .put(shot(33, 1, "AttemptSaved")).put(shot(35, 1, "Miss")).put(shot(38, 2, "Miss")).put(shot(41, 1, "Miss"));
        String[] s = SideStats.sinceGoal(shots, 1, 41);
        assertArrayEquals(new String[]{"Shots since 30'", "3", "1", "bar"}, s);
        assertNull("too soon after it", SideStats.sinceGoal(shots, 1, 35));
        assertNull("no goal yet", SideStats.sinceGoal(new JSONArray().put(shot(5, 1, "Miss")), 1, 40));
        // a shot the picture has not reached is not counted
        assertEquals("2", SideStats.sinceGoal(shots, 1, 38)[1]);
    }

    @Test
    public void fotMobsOwnFiguresAndTheKeepersSaves() {
        Map<String, String[]> st = new HashMap<>();
        st.put("accurate_passes", new String[]{"412 (88%)", "203 (74%)"});
        st.put("duel_won", new String[]{"41", "33"});
        st.put("ShotsOnTarget", new String[]{"5", "4"});
        st.put("keeper_saves", new String[]{"3", "4"});
        st.put("BallPossesion", new String[]{"61", "39"});
        Map<String, String[]> out = SideStats.fromFotMob(st);
        assertArrayEquals(new String[]{"Pass accuracy", "88%", "74%", "bar"}, out.get("Pass accuracy"));
        assertArrayEquals(new String[]{"Duels won", "41", "33", "bar"}, out.get("Duels won"));
        assertArrayEquals(new String[]{"Possession", "61%", "39%", "bar"}, out.get("Possession"));
        // Harbourside's keeper faced Northgate's 4 on target and kept out 3
        assertArrayEquals(new String[]{"Saves", "3 · 75%", "4 · 80%", "bar"}, out.get("Saves"));
        assertNull("only what FotMob gives", out.get("Tackles won"));
        assertTrue(SideStats.fromFotMob(null).isEmpty());
        assertArrayEquals(new String[]{"Saves", "2", "0", "bar"}, SideStats.saves(new String[]{"2", "0"}, null));
        assertNull(SideStats.saves(null, null));
    }

    @Test
    public void theTopRatedIsTheBetterOfTheTwoSidesBest() {
        String[] t = SideStats.topRated("Top rated", new String[]{"Ayo Bennett", "7.9", "11"}, new String[]{"Rui Calder", "8.3", "12"});
        assertArrayEquals(new String[]{"Top rated", "Calder", "8.3", "player", "2", "Rui Calder"}, t);
        assertNull(SideStats.topRated("Top rated", null, null));
        assertEquals("1", SideStats.topRated("Top rated", new String[]{"Ayo Bennett", "7.0"}, null)[4]);
    }

    @Test
    public void aScorersSeasonCountsTonightsGoalOnce() throws Exception {
        JSONObject overview = new JSONObject().put("statistics", new JSONObject()
                .put("labels", new JSONArray().put("APP").put("G").put("A"))
                .put("splits", new JSONArray().put(new JSONObject().put("displayName", "Northern Shield")
                        .put("stats", new JSONArray().put("20").put("8").put("3")))));
        int[] s = SideStats.season(overview, "990001", "Northern Shield");
        assertArrayEquals(new int[]{8, 3, 0}, s);
        assertArrayEquals(new String[]{"This season", "Bennett: 9 goals, 3 assists in the Northern Shield", "", "one"},
                SideStats.seasonLine("Ayo Bennett", s, 1, "Northern Shield"));
        overview.put("gameLog", new JSONObject().put("events", new JSONObject().put("990001", new JSONObject())));
        int[] counted = SideStats.season(overview, "990001", "Northern Shield");
        assertEquals(1, counted[2]);
        assertEquals("Bennett: 8 goals, 3 assists in the Northern Shield", SideStats.seasonLine("Ayo Bennett", counted, 1, "Northern Shield")[1]);
        assertNull(SideStats.season(overview, "990001", "Southern Cup"));
        assertNull(SideStats.seasonLine("Ayo Bennett", null, 1, ""));
    }

    @Test
    public void theWinChanceIsPercentagesThatMakeAHundred() throws Exception {
        JSONArray odds = new JSONArray().put(new JSONObject()
                .put("homeTeamOdds", new JSONObject().put("moneyLine", -150))
                .put("awayTeamOdds", new JSONObject().put("moneyLine", 400))
                .put("drawOdds", new JSONObject().put("moneyLine", 275)));
        int[] w = SideStats.winChance(odds);
        assertEquals(100, w[0] + w[1] + w[2]);
        assertTrue(w[0] > w[1] && w[1] > w[2]);
        assertNull(SideStats.winChance(new JSONArray()));
        assertNull(SideStats.winChance(null));
    }

    @Test
    public void theWaveAndTheMapGoAndComeBackAsWritten() {
        List<int[]> v = momentum(21, 23, 5);
        assertEquals("21:5,22:5,23:5", SideStats.waveCode(v));
        assertEquals(3, SideStats.waveValues("21:5,22:5,23:5").size());
        float[] m = SideStats.mapValues("0.500:0.250:1:2:0.31;0.100:0.900:2:0:0.05");
        assertEquals(10, m.length);
        assertEquals(2f, m[3], 0f);
        assertEquals(0, SideStats.mapValues("").length);
        assertEquals("WWDL", SideStats.form(java.util.Arrays.asList(new String[]{"W"}, new String[]{"w"}, new String[]{"D"}, new String[]{"L"})));
    }
}
