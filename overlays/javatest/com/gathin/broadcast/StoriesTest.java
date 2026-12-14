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
import java.util.Arrays;
import java.util.List;

/**
 * The story cards (Stories, StoryRun): a goal's shot found in FotMob's map by its minute and scorer (left out when it is
 * not), the assist as a name when no place is known, the live table's moment (once a game, late on, after a big goal,
 * never in the first half hour, leagues only, its stat page beside the board not doubled), the full-time card's content
 * and that the full-time run waits for it; where each goes. Made-up clubs and players; nothing is fetched.
 */
public class StoriesTest {
    // ---- made-up reads ---------------------------------------------------------------------------------------------------

    private static final int HOME_TEAM = 9001;

    private static JSONObject shot(String event, int team, String last, String full, int min, int added, double x, double y, double xg,
                                   String situation, String type) throws Exception {
        return new JSONObject().put("eventType", event).put("teamId", team).put("lastName", last).put("fullName", full)
                .put("min", min).put("minAdded", added).put("x", x).put("y", y).put("expectedGoals", xg)
                .put("situation", situation).put("shotType", type).put("playerId", 77).put("isOwnGoal", false);
    }

    private static JSONArray shots() throws Exception {
        return new JSONArray()
                .put(shot("Miss", HOME_TEAM, "Mensah", "Kofi Mensah", 10, 0, 90, 30, 0.05, "RegularPlay", "RightFoot"))
                .put(shot("Goal", HOME_TEAM, "Mensah", "Kofi Mensah", 22, 0, 96.5, 30.2, 0.34, "RegularPlay", "LeftFoot"))
                .put(shot("Goal", 4242, "Okafor", "Daniel Okafor", 45, 2, 88, 40, 0.08, "FromCorner", "Header"))
                .put(shot("Goal", HOME_TEAM, "Mensah", "Kofi Mensah", 67, 0, 99, 34, 0.76, "Penalty", "RightFoot"));
    }

    private static String[] goal(String player, String minute, String side, String kind) {
        return new String[]{"k" + minute, player, minute, side, kind, "e1"};
    }

    /** ESPN's events: {minute, what, player, side, key, second player}. */
    private static List<String[]> events() {
        List<String[]> e = new ArrayList<>();
        e.add(new String[]{"22'", "Goal", "Kofi Mensah", "home", "goal", "Leo Varga"});
        e.add(new String[]{"45'+2", "Goal - Header", "Daniel Okafor", "away", "goal", ""});
        return e;
    }

    /** A made-up ESPN standings answer: clubs "1" to n, 3 points and 2 goals of difference apart. */
    private static JSONObject league(int n) throws Exception {
        JSONArray es = new JSONArray();
        for (int i = 0; i < n; i++) {
            JSONArray st = new JSONArray()
                    .put(new JSONObject().put("name", "gamesPlayed").put("value", 16))
                    .put(new JSONObject().put("name", "points").put("value", 45 - 3 * i))
                    .put(new JSONObject().put("name", "pointsFor").put("value", 30 - i))
                    .put(new JSONObject().put("name", "pointsAgainst").put("value", 15 + i))
                    .put(new JSONObject().put("name", "rank").put("value", i + 1));
            es.put(new JSONObject().put("id", String.valueOf(i + 1)).put("team", "Club " + (i + 1)).put("stats", st));
        }
        return new JSONObject().put("groups", new JSONArray().put(new JSONObject().put("standings", new JSONObject().put("entries", es))));
    }

    /** A made-up table by points (all level on goals): clubs "1" to n in the order given. */
    private static JSONObject byPoints(int... pts) throws Exception {
        JSONArray es = new JSONArray();
        for (int i = 0; i < pts.length; i++) {
            JSONArray st = new JSONArray()
                    .put(new JSONObject().put("name", "gamesPlayed").put("value", 16))
                    .put(new JSONObject().put("name", "points").put("value", pts[i]))
                    .put(new JSONObject().put("name", "pointsFor").put("value", 20))
                    .put(new JSONObject().put("name", "pointsAgainst").put("value", 20))
                    .put(new JSONObject().put("name", "rank").put("value", i + 1));
            es.put(new JSONObject().put("id", String.valueOf(i + 1)).put("team", "Club " + (i + 1)).put("stats", st));
        }
        return new JSONObject().put("groups", new JSONArray().put(new JSONObject().put("standings", new JSONObject().put("entries", es))));
    }

    // ---- a goal's card -----------------------------------------------------------------------------------------------------

    @Test
    public void minutesAsTheBoardAndEspnWriteThem() {
        assertArrayEquals(new int[]{22, 0}, Stories.minute("22'"));
        assertArrayEquals(new int[]{45, 2}, Stories.minute("45'+2"));
        assertArrayEquals(new int[]{90, 3}, Stories.minute("90+3'"));
        assertNull(Stories.minute(""));
        assertNull(Stories.minute(null));
    }

    @Test
    public void theGoalsShotIsFoundByItsMinuteAndScorer() throws Exception {
        List<Stories.Shot> g = Stories.goals(shots(), HOME_TEAM);
        assertEquals(3, g.size());
        Stories.Shot s = Stories.match(g, 22, 0, "Mensah", true);
        assertNotNull(s);
        assertEquals(0.34, s.xg, 1e-9);
        // a minute either way: the two count their minutes differently
        assertEquals(22, Stories.match(g, 23, 0, "K. Mensah", true).minute);
        // the second of his goals by its minute, not the first
        assertEquals(67, Stories.match(g, 67, 0, "Mensah (pen)", true).minute);
        // added time read as such
        assertEquals(45, Stories.match(g, 45, 2, "Okafor", false).minute);
        // the other side's, another scorer, too far off: none
        assertNull(Stories.match(g, 22, 0, "Mensah", false));
        assertNull(Stories.match(g, 22, 0, "Varga", true));
        assertNull(Stories.match(g, 30, 0, "Mensah", true));
    }

    @Test
    public void theCardIsLeftOutWhenTheShotIsNotInTheMap() throws Exception {
        List<Stories.Shot> g = Stories.goals(shots(), HOME_TEAM);
        assertNull(Stories.replay("g1", goal("Mensah", "35'", "home", ""), 1, "Riverside", g, events()));
        assertNull(Stories.replay("g1", goal("Mensah", "22'", "home", ""), 1, "Riverside", new ArrayList<>(), events()));
        assertNull(Stories.replay("g1", goal("Mensah", "22'", "home", ""), 1, "Riverside", null, events()));
    }

    @Test
    public void theAssistIsItsNameAloneWhenNoPlaceIsKnown() throws Exception {
        Stories.Replay r = Stories.replay("g1", goal("Mensah", "22'", "home", ""), 1, "Riverside", Stories.goals(shots(), HOME_TEAM), events());
        assertNotNull(r);
        assertEquals("Kofi Mensah", r.scorer);
        assertEquals("22'", r.minute);
        assertEquals("Leo Varga", r.assist);
        assertEquals("xG 0.34", "xG " + r.xg);
        // ESPN's plays give no place for the assist: none made up
        assertNull(r.assistAt);
        assertTrue(r.line, r.line.startsWith("Assisted by Varga"));
        assertTrue(r.line, r.line.contains("left foot"));
    }

    @Test
    public void noAssistNoArrowAndAHeaderFromACorner() throws Exception {
        Stories.Replay r = Stories.replay("g1", goal("Okafor", "45'+2", "away", ""), 2, "Harbourside", Stories.goals(shots(), HOME_TEAM), events());
        assertNotNull(r);
        assertEquals("", r.assist);
        assertEquals("45'+2", r.minute);
        assertTrue(r.line, r.line.toLowerCase(java.util.Locale.ROOT).contains("corner"));
        assertTrue(r.line, r.line.toLowerCase(java.util.Locale.ROOT).contains("header"));
    }

    @Test
    public void theShotOnTheHalfPitch() {
        float[] at = Stories.onHalf(105, 34);
        assertEquals(0.5f, at[0], 1e-4);
        assertEquals(0f, at[1], 1e-4);
        assertEquals(1f, Stories.onHalf(52.5f, 34)[1], 1e-4);
    }

    // ---- the live table ----------------------------------------------------------------------------------------------------

    @Test
    public void theTablesMomentRules() {
        // never off, out of a league, twice, or in the first half hour
        assertNull(Stories.tableDue(false, true, false, 2, 80, false, true));
        assertNull(Stories.tableDue(true, false, false, 2, 80, false, true));
        assertNull(Stories.tableDue(true, true, true, 2, 80, true, true));
        assertNull(Stories.tableDue(true, true, false, 1, 29, true, true));
        // late on, when a place changes; not before 75', not when nothing changes
        assertEquals("late", Stories.tableDue(true, true, false, 2, 75, false, true));
        assertEquals("late", Stories.tableDue(true, true, false, 2, 85, false, true));
        assertNull(Stories.tableDue(true, true, false, 2, 74, false, true));
        assertNull(Stories.tableDue(true, true, false, 2, 80, false, false));
        // a second-half goal that moves a side two places: sooner
        assertEquals("goal", Stories.tableDue(true, true, false, 2, 55, true, true));
        // a first-half one does not
        assertNull(Stories.tableDue(true, true, false, 1, 40, true, true));
        assertTrue(Stories.bigMove(new int[]{5, 9}, new int[]{3, 9}));
        assertFalse(Stories.bigMove(new int[]{5, 9}, new int[]{4, 9}));
    }

    @Test
    public void theSliceRoundBothSidesWithAGap() throws Exception {
        List<FullTime.Club> base = Stories.clubs(league(20), "3", "7");
        assertNotNull(base);
        List<FullTime.Club> t = Stories.asItStands(base, "3", "7", 2, 1);
        List<FullTime.Club> s = Stories.slice(t, "3", "7");
        assertEquals(5, s.size());
        // close: one run with both in it
        assertNotNull(FullTime.find(s, "3"));
        assertNotNull(FullTime.find(s, "7"));
        // far apart: a gap between
        List<FullTime.Club> far = Stories.slice(Stories.asItStands(Stories.clubs(league(20), "2", "17"), "2", "17", 0, 0), "2", "17");
        assertTrue(far.contains(null));
        assertNotNull(FullTime.find(far, "2"));
        assertNotNull(FullTime.find(far, "17"));
        assertEquals("1st", Stories.ordinal(1));
        assertEquals("12th", Stories.ordinal(12));
        assertEquals("23rd", Stories.ordinal(23));
    }

    @Test
    public void theStatPageAsItStandsIsLeftToTheCard() {
        assertFalse(StoryRun.keepStat("As it stands", true));
        assertTrue(StoryRun.keepStat("As it stands", false));
        assertTrue(StoryRun.keepStat("Possession", true));
    }

    // ---- the full-time card --------------------------------------------------------------------------------------------

    @Test
    public void scorersFiguresAndTheManOfTheMatch() {
        List<String[]> goals = Arrays.asList(goal("Kofi Mensah", "22'", "home", ""), goal("Daniel Okafor", "45'+2", "away", ""),
                goal("Kofi Mensah", "67'", "home", "pen"), goal("Tom Lane", "80'", "away", "og"));
        assertEquals(Arrays.asList("Mensah 22'", "Mensah (pen) 67'"), Stories.scorers(goals, true));
        assertEquals(Arrays.asList("Okafor 45'+2", "Lane (OG) 80'"), Stories.scorers(goals, false));
        List<String[]> stats = Arrays.asList(new String[]{"Possession", "54", "46"}, new String[]{"Shots", "14", "9"});
        assertEquals("Possession 54–46  ·  Shots 14–9", Stories.figures(stats));
        assertEquals("", Stories.figures(new ArrayList<>()));
        assertEquals("Riverside · 2 goals", Stories.motmLine("Riverside", "Kofi Mensah", goals, events()));
        assertEquals("Riverside · 1 assist", Stories.motmLine("Riverside", "Leo Varga", goals, events()));
        assertEquals("8.4", Stories.rating("8.43"));
        assertEquals("", Stories.rating(""));
    }

    @Test
    public void whereTheCardsGoNeverOverTheBoard() {
        // a board at the foot on the right: the goal's card beside it on its left, in line with its foot
        int[] at = Stories.at(false, 1920, 1080, 1500, 900, 300, 70, 660, 440);
        assertTrue(at[0] + 660 <= 1500);
        assertEquals(900 + 70 - 440, at[1]);
        // the full-time card in the middle, clear of a board there
        int[] m = Stories.at(true, 1920, 1080, 800, 700, 300, 80, 1080, 500);
        assertTrue(m[1] + 500 <= 700);
        for (int[] a : new int[][]{at, m}) {
            assertTrue(a[0] >= Math.round(1920 * PopUps.SAFE));
            assertTrue(a[1] >= Math.round(1080 * PopUps.SAFE));
        }
    }

    // ---- when they come (StoryRun) -------------------------------------------------------------------------------------

    /** A made-up board: busy or not, the picture, what has been read. */
    private static final class Fake implements StoryRun.Host {
        boolean busy, replayOn = true, tableOn = true, ftOn = true;
        AsSeen.Picture p = new AsSeen.Picture();
        StoryRun.Facts f;
        final List<String> shown = new ArrayList<>();

        @Override public boolean on(String key) {
            return Stories.KEY_REPLAY.equals(key) ? replayOn : Stories.KEY_TABLE.equals(key) ? tableOn : ftOn;
        }

        @Override public String gameId() {
            return "g1";
        }

        @Override public boolean busy() {
            return busy;
        }

        @Override public boolean room(boolean board) {
            return true;
        }

        @Override public AsSeen.Picture picture() {
            return p;
        }

        @Override public StoryRun.Facts facts() {
            return f;
        }

        @Override public boolean show(String kind, Object card) {
            shown.add(kind);
            return true;
        }

        void at(int period, int minute, int home, int away) {
            p.state = AsSeen.PLAY;
            p.period = period;
            p.secs = minute * 60;
            p.home = home;
            p.away = away;
        }
    }

    private static Fake fake(boolean league) throws Exception {
        Fake h = new Fake();
        StoryRun.Facts f = new StoryRun.Facts();
        f.gameId = "g1";
        f.homeId = "3";
        f.awayId = "7";
        f.homeName = "Riverside";
        f.awayName = "Harbourside";
        f.league = league;
        f.standings = league(20);
        f.events = events();
        f.shots = shots();
        f.fmHome = HOME_TEAM;
        f.goals = new ArrayList<>();
        h.f = f;
        return h;
    }

    @Test
    public void aGoalsCardComesHalfAMinuteOnWhenNothingElseIsOut() throws Exception {
        Fake h = fake(true);
        StoryRun run = new StoryRun(h);
        h.at(1, 22, 1, 0);
        String[] g = goal("Mensah", "22'", "home", "");
        h.f.goals.add(g);
        run.tick(0);
        run.goal("g1", g, 1, 1_000);
        run.tick(20_000);
        assertTrue(h.shown.isEmpty());
        h.busy = true;
        run.tick(31_000);
        assertTrue(h.shown.isEmpty());
        h.busy = false;
        run.tick(32_000);
        assertEquals(Arrays.asList(Stories.REPLAY), h.shown);
        assertTrue(run.out(33_000));
    }

    @Test
    public void aGoalsCardIsLetGoWhenItsShotNeverComesOrItIsOff() throws Exception {
        Fake h = fake(true);
        StoryRun run = new StoryRun(h);
        h.at(1, 35, 1, 0);
        run.goal("g1", goal("Mensah", "35'", "home", ""), 1, 0);
        for (long t = 30_000; t <= Stories.REPLAY_WAIT_MS + 10_000; t += 1_000) run.tick(t);
        assertTrue(h.shown.isEmpty());
        assertFalse(run.wantsRead());
        h.replayOn = false;
        run.goal("g1", goal("Mensah", "22'", "home", ""), 1, 200_000);
        run.tick(240_000);
        assertTrue(h.shown.isEmpty());
    }

    @Test
    public void theTableComesOnceLateOnAndNeverInTheFirstHalfHour() throws Exception {
        Fake h = fake(true);
        StoryRun run = new StoryRun(h);
        // 1-0 in the first half: places change, but not before 75'
        h.at(1, 20, 3, 0);
        run.tick(0);
        h.at(2, 60, 3, 0);
        run.tick(1_000);
        assertTrue(h.shown.isEmpty());
        h.at(2, 76, 3, 0);
        run.tick(2_000);
        assertEquals(Arrays.asList(Stories.TABLE), h.shown);
        run.closed();
        h.at(2, 80, 4, 0);
        run.tick(100_000);
        run.tick(200_000);
        assertEquals("once a game", 1, h.shown.size());
    }

    @Test
    public void noTableWhenNothingChangesOrOutOfALeague() throws Exception {
        Fake h = fake(true);
        StoryRun run = new StoryRun(h);
        // 0-0 between third and seventh: neither moves
        h.at(2, 78, 0, 0);
        run.tick(0);
        assertTrue(h.shown.isEmpty());
        Fake cup = fake(false);
        StoryRun r2 = new StoryRun(cup);
        cup.at(2, 78, 3, 0);
        r2.tick(0);
        assertTrue(cup.shown.isEmpty());
        Fake off = fake(true);
        off.tableOn = false;
        StoryRun r3 = new StoryRun(off);
        off.at(2, 78, 3, 0);
        r3.tick(0);
        assertTrue(off.shown.isEmpty());
    }

    @Test
    public void aBigSecondHalfGoalBringsTheTableSooner() throws Exception {
        Fake h = fake(true);
        h.replayOn = false;
        StoryRun run = new StoryRun(h);
        // sixth at home, level on points round third: a goal that wins it takes them up three places
        h.f.standings = byPoints(40, 35, 33, 31, 31, 30, 28, 26, 20, 18);
        h.f.homeId = "6";
        h.f.awayId = "10";
        h.at(2, 54, 0, 0);
        run.tick(0);
        h.at(2, 55, 1, 0);
        h.f.goals.add(goal("Mensah", "55'", "home", ""));
        run.tick(1_000);
        // a little after the goal, not at once
        run.tick(10_000);
        assertTrue(h.shown.isEmpty());
        h.at(2, 56, 1, 0);
        run.tick(1_000 + Stories.TABLE_AFTER_GOAL_MS);
        assertEquals(Arrays.asList(Stories.TABLE), h.shown);
    }

    @Test
    public void theFullTimeCardFirstThenTheRunAfterIt() throws Exception {
        Fake h = fake(true);
        h.f.potm = new String[]{"Kofi Mensah", "Riverside", "8.43", "77"};
        h.f.stats = Arrays.asList(new String[]{"Possession", "54", "46"}, new String[]{"Shots", "14", "9"});
        h.f.goals.add(goal("Kofi Mensah", "22'", "home", ""));
        StoryRun run = new StoryRun(h);
        h.p.state = AsSeen.OVER;
        h.p.home = 2;
        h.p.away = 1;
        run.fullTime("g1", 0);
        // the full-time table and stats wait for it, while its pop-up is on too
        h.busy = true;
        run.tick(1_000);
        assertTrue(run.holdsFullTime("g1", 1_000));
        assertTrue(h.shown.isEmpty());
        h.busy = false;
        run.tick(5_000);
        assertEquals(Arrays.asList(Stories.FT), h.shown);
        assertTrue(run.holdsFullTime("g1", 6_000));
        run.closed();
        assertFalse(run.holdsFullTime("g1", 21_000));
        // let go when off
        Fake off = fake(true);
        off.ftOn = false;
        StoryRun r2 = new StoryRun(off);
        r2.fullTime("g1", 0);
        assertFalse(r2.holdsFullTime("g1", 0));
    }

    @Test
    public void theFullTimeCardSaysWhatThereIs() throws Exception {
        Fake h = fake(true);
        h.f.potm = new String[]{"Kofi Mensah", "Riverside", "8.43", "77"};
        h.f.stats = Arrays.asList(new String[]{"Possession", "54", "46"}, new String[]{"Shots", "14", "9"});
        h.f.goals.add(goal("Kofi Mensah", "22'", "home", ""));
        h.f.goals.add(goal("Daniel Okafor", "45'+2", "away", ""));
        h.f.goals.add(goal("Kofi Mensah", "67'", "home", ""));
        h.p.state = AsSeen.OVER;
        h.p.home = 2;
        h.p.away = 1;
        Stories.Summary s = StoryRun.summary("g1", h.f, h.p);
        assertNotNull(s);
        assertEquals(2, s.homeGoals);
        assertEquals(1, s.awayGoals);
        assertEquals(Arrays.asList("Mensah 22', 67'"), s.homeScorers);
        assertEquals("Possession 54–46  ·  Shots 14–9", s.figures);
        assertEquals("Kofi Mensah", s.motm);
        assertTrue(s.motmHome);
        assertEquals("Riverside · 2 goals", s.motmLine);
        assertEquals("8.4", s.rating);
        assertEquals(77, s.motmId);
        assertNotNull(s.table);
        // third at home wins: stays third or better; seventh away loses: no better than seventh
        assertTrue(s.table[0] <= s.table[1]);
        assertTrue(s.table[2] >= s.table[3]);
        // no man of the match, no table out of a league: left off
        h.f.potm = null;
        h.f.league = false;
        Stories.Summary bare = StoryRun.summary("g1", h.f, h.p);
        assertEquals("", bare.motm);
        assertNull(bare.table);
        // no score on the picture: no card
        h.p.home = -1;
        assertNull(StoryRun.summary("g1", h.f, h.p));
    }
}
