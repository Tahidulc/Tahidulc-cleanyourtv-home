package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The full-time lower thirds (FullTime): the table around both clubs from a made-up league, the places moved and their
 * arrows, the stats' layout from made-up ESPN and FotMob answers, the timing, what may show, and that the launcher's own
 * full time and table never double them. Nothing is fetched.
 */
public class FullTimeTest {
    /** A made-up ESPN standings answer: twenty clubs "1" to "20", each 3 points and 2 goals of difference apart, 20 played. */
    private static JSONObject league(int clubs) throws Exception {
        JSONArray entries = new JSONArray();
        for (int i = 0; i < clubs; i++) {
            JSONObject team = new JSONObject().put("id", String.valueOf(i + 1)).put("displayName", "Club " + (i + 1) + " FC")
                    .put("shortDisplayName", "Club " + (i + 1)).put("logos", new JSONArray().put(new JSONObject().put("href", "https://example.test/c" + (i + 1) + ".png")));
            JSONArray stats = new JSONArray();
            stats.put(stat("gamesPlayed", 20)).put(stat("points", 60 - 3 * i)).put(stat("pointsFor", 40 - i)).put(stat("pointsAgainst", 20 + i))
                    .put(stat("rank", i + 1));
            entries.put(new JSONObject().put("team", team).put("stats", stats));
        }
        return new JSONObject().put("children", new JSONArray().put(new JSONObject().put("standings", new JSONObject().put("entries", entries))));
    }

    private static JSONObject stat(String name, double v) throws Exception {
        return new JSONObject().put("name", name).put("value", v);
    }

    private static List<FullTime.Club> table(int clubs) throws Exception {
        return FullTime.parse(league(clubs), "1", "2");
    }

    private static int[] ranks(List<FullTime.Club> rows) {
        int[] out = new int[rows.size()];
        for (int i = 0; i < out.length; i++) out[i] = rows.get(i) == null ? -1 : rows.get(i).rank;
        return out;
    }

    private static void ranksAre(List<FullTime.Club> rows, int first, int count) {
        assertEquals(count, rows.size());
        for (int i = 0; i < count; i++) assertEquals(first + i, rows.get(i).rank);
    }

    @Test public void theTableIsReadFromESPNsStandings() throws Exception {
        List<FullTime.Club> t = table(20);
        assertEquals(20, t.size());
        FullTime.Club c = FullTime.find(t, "3");
        assertEquals("Club 3", c.shortName);
        assertEquals(54, c.pts);
        assertEquals(20, c.p);
        assertEquals(c.gf - c.ga, c.gd());
        assertEquals("https://example.test/c3.png", c.logo);
        // a table without both clubs (a cup, or another competition's) is none
        assertNull(FullTime.parse(league(20), "1", "99"));
        assertNull(FullTime.parse(null, "1", "2"));
    }

    @Test public void theSliceAroundBothClubsAtTheTopTheMiddleAndTheBottom() throws Exception {
        List<FullTime.Club> t = table(20);
        // the top: the window starts at the first place, never above it
        ranksAre(FullTime.slice(FullTime.after(t, "1", "2", 1, 1, false), "1", "2"), 1, 7);
        // the middle: both clubs, the window centred on them
        List<FullTime.Club> mid = FullTime.slice(FullTime.after(t, "10", "11", 0, 0, false), "10", "11");
        ranksAre(mid, 8, 7);
        // the bottom: the window ends at the last place
        ranksAre(FullTime.slice(FullTime.after(t, "19", "20", 2, 0, false), "19", "20"), 14, 7);
        // clubs a few places apart still both in one window
        List<FullTime.Club> apart = FullTime.slice(FullTime.after(t, "8", "12", 1, 1, false), "8", "12");
        assertEquals(7, apart.size());
        assertNotNull(FullTime.find(apart, "8"));
        assertNotNull(FullTime.find(apart, "12"));
    }

    @Test public void clubsFarApartAreThreeRowsEachWithAGapBetween() throws Exception {
        List<FullTime.Club> t = table(20);
        List<FullTime.Club> s = FullTime.slice(FullTime.after(t, "2", "18", 3, 0, false), "2", "18");
        assertEquals(7, s.size());
        assertNull(s.get(3));
        assertEquals(1, s.get(0).rank);
        assertEquals(3, s.get(2).rank);
        assertEquals(17, s.get(4).rank);
        assertEquals(19, s.get(6).rank);
        assertNotNull(FullTime.find(s, "2"));
        assertNotNull(FullTime.find(s, "18"));
        // one at the very top and one at the very bottom
        List<FullTime.Club> e = FullTime.slice(FullTime.after(t, "1", "20", 0, 0, false), "1", "20");
        assertEquals(1, e.get(0).rank);
        assertEquals(20, e.get(6).rank);
        // a short table shows all it has
        assertEquals(6, FullTime.slice(FullTime.after(table(6), "1", "2", 0, 0, false), "1", "2").size());
        assertNull(FullTime.slice(t, "1", "99"));
    }

    @Test public void thePlacesMovedAndTheirArrows() throws Exception {
        List<FullTime.Club> t = table(20);
        // 6th beats 5th 3-0: they swap, the winner up one, the loser down one
        List<FullTime.Club> a = FullTime.after(t, "6", "5", 3, 0, false);
        FullTime.Club home = FullTime.find(a, "6"), away = FullTime.find(a, "5");
        assertEquals(5, home.rank);
        assertEquals(6, away.rank);
        assertEquals(1, home.moved());
        assertEquals(-1, away.moved());
        assertEquals("▲1", FullTime.arrow(home.moved()));
        assertEquals("▼1", FullTime.arrow(away.moved()));
        assertEquals(48, home.pts);
        assertEquals(21, home.p);
        // a draw between neighbours: nobody moves, a dash
        List<FullTime.Club> d = FullTime.after(t, "6", "5", 1, 1, false);
        assertEquals(0, FullTime.find(d, "6").moved());
        assertEquals("–", FullTime.arrow(0));
        // the 12th beats the 3rd 4-0: past the 11th on goal difference, one place; the 3rd, losing none of its points, stays
        List<FullTime.Club> far = FullTime.after(t, "12", "3", 4, 0, false);
        assertEquals(20, far.size());
        assertEquals(1, FullTime.find(far, "12").moved());
        assertEquals(0, FullTime.find(far, "3").moved());
        assertEquals("+12", FullTime.gd(12));
        assertEquals("-3", FullTime.gd(-3));
        assertEquals("0", FullTime.gd(0));
        // the base is left as it was
        assertEquals(6, FullTime.find(t, "6").rank);
        assertEquals(45, FullTime.find(t, "6").pts);
    }

    @Test public void theResultAlreadyInESPNsTableIsNotCountedTwice() throws Exception {
        List<FullTime.Club> t = table(20);
        List<FullTime.Club> counted = FullTime.after(t, "6", "5", 3, 0, false);
        // ESPN's table once it has the result: the same game counted in, then taken out again to find the places before
        List<FullTime.Club> again = FullTime.after(counted, "6", "5", 3, 0, true);
        for (FullTime.Club c : counted) {
            FullTime.Club x = FullTime.find(again, c.id);
            assertEquals(c.rank, x.rank);
            assertEquals(c.pts, x.pts);
            assertEquals(c.p, x.p);
            assertEquals(c.moved(), x.moved());
        }
        assertEquals(1, FullTime.find(again, "6").moved());
        // told by the played games, noted while it was on
        assertTrue(FullTime.included(20, 21));
        assertFalse(FullTime.included(20, 20));
        assertFalse("none noted: not in it yet", FullTime.included(-1, 21));
        assertNull(FullTime.after(t, "6", "99", 1, 0, false));
        assertNull(FullTime.after(t, "6", "5", -1, 0, false));
    }

    // ---- the stats --------------------------------------------------------------------------------------------------

    private static JSONObject team(String id, String... nv) throws Exception {
        JSONArray st = new JSONArray();
        for (int i = 0; i < nv.length; i += 2) st.put(new JSONObject().put("name", nv[i]).put("displayValue", nv[i + 1]));
        return new JSONObject().put("team", new JSONObject().put("id", id)).put("statistics", st);
    }

    /** A made-up ESPN summary: the away side listed first, as ESPN sometimes does. */
    private static JSONObject espn() throws Exception {
        JSONArray teams = new JSONArray()
                .put(team("5", "possessionPct", "42", "totalShots", "9", "shotsOnTarget", "3", "wonCorners", "2", "foulsCommitted", "13",
                        "yellowCards", "3", "redCards", "1"))
                .put(team("6", "possessionPct", "58", "totalShots", "17", "shotsOnTarget", "7", "wonCorners", "8", "foulsCommitted", "9",
                        "yellowCards", "1", "redCards", "0"));
        return new JSONObject().put("boxscore", new JSONObject().put("teams", teams));
    }

    private static JSONObject fotmob() throws Exception {
        JSONArray top = new JSONArray()
                .put(new JSONObject().put("title", "Expected goals (xG)").put("key", "expected_goals").put("stats", new JSONArray().put(1.52).put(0.8)))
                .put(new JSONObject().put("title", "Ball possession").put("key", "BallPossesion").put("stats", new JSONArray().put(61).put(39)))
                .put(new JSONObject().put("title", "Total shots").put("key", "total_shots").put("stats", new JSONArray().put(15).put(10)))
                .put(new JSONObject().put("title", "Accurate passes").put("key", "accurate_passes").put("stats", new JSONArray().put("412 (88%)").put("301 (80%)")));
        JSONObject all = new JSONObject().put("stats", new JSONArray().put(new JSONObject().put("title", "Top stats").put("stats", top)));
        return new JSONObject().put("content", new JSONObject().put("stats", new JSONObject().put("Periods", new JSONObject().put("All", all))));
    }

    @Test public void theStatsLayoutFromTheBoxscoreAndFotMob() throws Exception {
        List<FullTime.Stat> s = FullTime.stats(espn(), fotmob(), "6");
        assertNotNull(s);
        // in the order they show: possession, xG (FotMob's alone), shots, on target, corners, fouls, cards
        String[] keys = new String[s.size()];
        for (int i = 0; i < keys.length; i++) keys[i] = s.get(i).key;
        assertEquals("[possession, xg, shots, ontarget, corners, fouls, cards]", java.util.Arrays.toString(keys));
        // the home side is the one with ESPN's id for it, whichever the boxscore lists first
        FullTime.Stat poss = s.get(0);
        assertEquals("58%", poss.text(true));
        assertEquals("42%", poss.text(false));
        assertEquals(0.58, poss.share(), 0.001);
        assertEquals("1.52", s.get(1).text(true));
        assertEquals("0.80", s.get(1).text(false));
        assertEquals("17", s.get(2).text(true));
        assertEquals("9", s.get(2).text(false));
        assertEquals("split", s.get(2).kind);
        FullTime.Stat cards = s.get(6);
        assertEquals("cards", cards.kind);
        assertEquals("1", cards.text(true));
        assertEquals("3", cards.text(false));
        assertEquals(0, cards.homeRed);
        assertEquals(1, cards.awayRed);
        JSONObject row = FullTime.row(poss);
        assertEquals("POSSESSION", row.getString("label"));
        assertEquals("58%", row.getString("ht"));
        assertEquals(0.58, row.getDouble("share"), 0.001);
        assertEquals(1, FullTime.row(cards).getInt("ar"));
    }

    @Test public void statsFromFotMobAloneAndTooFewIsNone() throws Exception {
        // no ESPN answer: what FotMob has (possession, xG, shots), and no cards or corners made up
        List<FullTime.Stat> s = FullTime.stats(null, fotmob(), "6");
        assertNotNull(s);
        assertEquals(3, s.size());
        assertEquals("61%", s.get(0).text(true));
        assertEquals("15", s.get(2).text(true));
        // nothing at all, or only two lines: not worth a lower third
        assertNull(FullTime.stats(null, null, "6"));
        JSONObject two = new JSONObject().put("boxscore", new JSONObject().put("teams", new JSONArray()
                .put(team("6", "possessionPct", "50", "totalShots", "5")).put(team("5", "possessionPct", "50", "totalShots", "5"))));
        assertNull(FullTime.stats(two, null, "6"));
        // an even split when neither side has any
        FullTime.Stat none = new FullTime.Stat("corners", "CORNERS", "split", 0, 0, 0, 0);
        assertEquals(0.5, none.share(), 0.0001);
    }

    @Test public void figuresAreReadFromNumbersAndWords() {
        assertEquals(58.0, FullTime.number("58%"), 0);
        assertEquals(12.0, FullTime.number("12 (50%)"), 0);
        assertEquals(1.5, FullTime.number(1.5), 0);
        assertNull(FullTime.number("n/a"));
        assertNull(FullTime.number(null));
    }

    // ---- the timing, what may show, and no doubles ------------------------------------------------------------------

    @Test public void eachLowerThirdStaysAboutTwelveSecondsTableFirst() {
        List<FullTime.Seg> both = FullTime.run(true, true);
        assertEquals(2, both.size());
        assertEquals("table", both.get(0).kind);
        assertEquals(0, both.get(0).at);
        assertEquals(12_000L, both.get(0).show);
        assertEquals("stats", both.get(1).kind);
        assertEquals(12_000L, both.get(1).show);
        // the stats rise after the table has slid down, with a beat between
        assertEquals(both.get(0).end() + FullTime.GAP_MS, both.get(1).at);
        assertEquals(12_000L + 600L + 300L + 12_000L + 600L, FullTime.length(both));
        assertEquals(12_600L, FullTime.length(FullTime.run(false, true)));
        assertEquals(12_600L, FullTime.length(FullTime.run(true, false)));
        assertEquals(0, FullTime.length(FullTime.run(false, false)));
        // a run waits for a clear picture for three minutes, then is let go
        assertTrue(FullTime.fresh(1_000L, 1_000L + 179_000L));
        assertFalse(FullTime.fresh(1_000L, 1_000L + 181_000L));
        assertTrue(FullTime.fresh(5_000L, 1_000L));
    }

    @Test public void dueAsFullTimeReachesThePictureAndNeverForAStaleOne() {
        assertTrue(FullTime.due(Moments.moment("h2", "ft"), true));
        assertFalse(FullTime.due(Moments.moment("h2", "ft"), false));
        assertFalse(FullTime.due(Moments.moment("pre", "h1"), true));
        assertFalse(FullTime.due(null, true));
        // never for a game first seen over
        assertFalse(FullTime.due(Moments.moment(null, "ft"), true));
    }

    @Test public void onlyInTheChannelWithTheScoreboardOnOrOff() {
        assertTrue(FullTime.shows(true, true, true, false));
        assertFalse("not full screen", FullTime.shows(true, false, true, false));
        assertFalse("not in front", FullTime.shows(false, true, true, false));
        assertFalse("behind live", FullTime.shows(true, true, false, false));
        assertFalse("a panel over it", FullTime.shows(true, true, true, true));
    }

    @Test public void theirOwnSwitchAndTheLaunchersFullTimeSwitch() {
        assertTrue("on by default, no launcher", FullTime.wanted(true, null));
        assertFalse("their own switch off", FullTime.wanted(false, null));
        Map<String, Boolean> sw = new HashMap<>();
        sw.put("ft", false);
        assertFalse("the launcher's full time off", FullTime.wanted(true, sw));
        sw.put("ft", true);
        sw.put("table", false);
        assertTrue("the live table's own switch (off as a pop-up) has no part", FullTime.wanted(true, sw));
        sw.put("table", true);
        assertTrue(FullTime.wanted(true, sw));
    }

    @Test public void theLaunchersFullTimeAndTableNeverDoubleThem() {
        // the board is away (it goes at full time): the launcher's would show, but not for the game the graphics hold
        assertEquals(BoardAlert.NOT_UP, BoardAlert.decide(false, null, "g1", "ft", false, false));
        assertEquals(BoardAlert.SAID, BoardAlert.decide(false, null, "g1", "ft", false, false, "g1"));
        assertEquals(BoardAlert.SAID, BoardAlert.decide(false, null, "g1", "table", false, false, "g1"));
        assertEquals(BoardAlert.SAID, BoardAlert.decide(true, "g1", "g1", "table", false, false, "g1"));
        // only that game, and only those two kinds
        assertEquals(BoardAlert.NOT_UP, BoardAlert.decide(false, null, "g2", "ft", false, false, "g1"));
        assertEquals(BoardAlert.NOT_UP, BoardAlert.decide(false, null, "g1", "goal", false, false, "g1"));
        assertEquals(BoardAlert.SHOWN, BoardAlert.decide(true, "g1", "g2", "ft", false, false, "g1"));
        // nothing held: as before
        assertEquals(BoardAlert.SAID, BoardAlert.decide(true, "g1", "g1", "ft", false, false, null));
        assertEquals(BoardAlert.SHOWN, BoardAlert.decide(true, "g1", "g1", "table", false, false, null));
        assertFalse(FullTime.holds(null, "g1", "ft"));
        assertFalse(FullTime.holds("g1", null, "ft"));
        assertTrue(FullTime.holds("g1", "g1", "table"));
    }

    @Test public void thePagesSettingsHoldTheRowsTheStatsAndTheTiming() throws Exception {
        BroadcastData.Match m = new BroadcastData.Match();
        m.homeName = "Club 6 FC";
        m.awayName = "Club 5 FC";
        m.homeShort = "SIX";
        m.awayShort = "FIV";
        m.homeColor = 0xFFC8102E;
        m.awayColor = 0xFF1B3F8F;
        m.compId = "eng.1";
        m.compName = "Premier League";
        m.homeId = "6";
        m.awayId = "5";
        List<FullTime.Club> slice = FullTime.slice(FullTime.after(table(20), "6", "5", 3, 0, false), "6", "5");
        JSONObject o = FullTime.page(m, new int[]{3, 0}, slice, FullTime.stats(espn(), fotmob(), "6"));
        assertEquals("fulltime", o.getString("kind"));
        assertEquals("#c8102e", o.getJSONObject("home").getString("color"));
        assertEquals("Premier League", o.getString("compName"));
        assertEquals(3, o.getJSONArray("score").getInt(0));
        JSONArray rows = o.getJSONArray("table");
        assertEquals(7, rows.length());
        int lit = 0;
        for (int i = 0; i < rows.length(); i++) if (rows.getJSONObject(i).getInt("side") > 0) lit++;
        assertEquals("both clubs lit", 2, lit);
        assertEquals(7, o.getJSONArray("stats").length());
        assertEquals(2, o.getJSONArray("seq").length());
        assertEquals(25_500L, o.getLong("length"));
        // the table alone when there are no stats, the stats alone for a cup
        assertEquals(12_600L, FullTime.page(m, new int[]{3, 0}, slice, null).getLong("length"));
        JSONObject cup = FullTime.page(m, new int[]{3, 0}, null, FullTime.stats(espn(), fotmob(), "6"));
        assertFalse(cup.has("table"));
        assertEquals(12_600L, cup.getLong("length"));
    }

    @Test public void onlyLeaguesHaveATable() {
        assertTrue(FullTimeFeed.hasTable("eng.1"));
        assertTrue(FullTimeFeed.hasTable("uefa.champions"));
        assertFalse(FullTimeFeed.hasTable("eng.fa"));
        assertFalse(FullTimeFeed.hasTable(null));
    }
}
