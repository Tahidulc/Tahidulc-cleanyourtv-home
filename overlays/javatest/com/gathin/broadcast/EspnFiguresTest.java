package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** ESPN's figures in the shape the apps read (made-up players, ESPN's own wording). */
public class EspnFiguresTest {
    private static String play(String id, String type, int team, int period, String clock, String text, String more) {
        return "{'id':'" + id + "','type':{'text':'" + type + "'},'text':'" + text + "','period':{'number':" + period + "},'clock':{'displayValue':'"
                + clock.replace("'", "\\'") + "'},'team':{'$ref':'http://x/teams/" + team + "?lang=en'}" + more + "}";
    }

    private static final String PAGE = "{'pageCount':1,'items':["
            + play("1", "Goal", 20, 1, "17'", "Goal! Reds 0, Blues 1. Sam Van Dale (Blues) left footed shot from the box.",
                    ",'scoringPlay':true,'expectedGoals':0.06,'expectedGoalsOnTarget':0.3,'fieldPositionX':90,'fieldPositionY':50") + ","
            + play("2", "Shot On Target", 10, 1, "45'+2'", "Attempt saved. Al Bee (Reds) header.",
                    ",'expectedGoals':0.2,'expectedGoalsOnTarget':0.6,'fieldPositionX':95,'fieldPositionY':40") + ","
            + play("3", "Own Goal", 10, 2, "60'", "Own Goal by Cy Dee, Blues. Reds 1, Blues 1.", ",'scoringPlay':true,'fieldPositionX':98,'fieldPositionY':50") + ","
            + play("4", "Shot Blocked", 20, 2, "61'", "Attempt blocked. Ed Eff (Blues) shot.", ",'expectedGoals':0.1,'fieldPositionX':80,'fieldPositionY':50") + ","
            + play("5", "Pass", 10, 2, "62'", "", ",'fieldPositionX':90,'fieldPositionY':50") + "]}";

    private static JSONObject built() throws Exception {
        JSONObject st = new JSONObject("{'splits':{'categories':[{'stats':[{'name':'expectedGoals','displayValue':'0.98'},{'name':'touchesInOppBox','displayValue':'21'}]}]}}");
        List<EspnFigures.Page> pages = Arrays.asList(EspnFigures.page(new JSONObject(PAGE), "10"));
        int[] added = new int[4];
        EspnFigures.added(new JSONArray("[{'time':{'displayValue':\"45'+1'\"},'text':'Fourth official has announced 3 minutes of added time.'}]"), added);
        return EspnFigures.build("10", "20", EspnFigures.stats(st), EspnFigures.stats(st), pages, added, null, null);
    }

    @Test public void theShotMapReadsThem() throws Exception {
        JSONObject c = built().getJSONObject("content");
        List<ShotMap.Shot> s = ShotMap.parse(c, 10);
        assertEquals(4, s.size());
        assertEquals("goal", s.get(0).kind);
        assertFalse(s.get(0).home);
        assertEquals("Dale", s.get(0).player);
        assertEquals("saved", s.get(1).kind);
        assertTrue(s.get(1).firstHalf);
        assertTrue("an own goal counts for the side it is written to", s.get(2).home);
        assertEquals("goal", s.get(2).kind);
        assertEquals("blocked", s.get(3).kind);
        assertArrayEquals(new int[]{1, 1}, AsSeen.goals(c.getJSONObject("shotmap").getJSONArray("shots"), 10));
    }

    @Test public void theMomentsReadThem() throws Exception {
        JSONArray shots = built().getJSONObject("content").getJSONObject("shotmap").getJSONArray("shots");
        assertEquals("Big save", MatchStats.shotMoment(shots, new java.util.HashSet<>())[0]);
        java.util.Set<String> shown = new java.util.HashSet<>(Arrays.asList("2"));
        assertEquals("Dale scored a 0.06 xG chance", MatchStats.shotMoment(shots, shown)[1]);
    }

    @Test public void statsAddedTimeAndMomentum() throws Exception {
        JSONObject c = built().getJSONObject("content");
        JSONArray rows = c.getJSONObject("stats").getJSONObject("Periods").getJSONObject("All").getJSONArray("stats").getJSONObject(0).getJSONArray("stats");
        assertEquals("only what ESPN has", 2, rows.length());
        assertEquals("expected_goals", rows.getJSONObject(0).getString("key"));
        assertEquals(3, c.getJSONObject("matchFacts").getJSONObject("events").getJSONArray("events").getJSONObject(0).getInt("minutesAddedInput"));
        JSONArray m = c.getJSONObject("momentum").getJSONObject("main").getJSONArray("data");
        assertEquals(62, m.length());
        assertTrue("the away side's goal", m.getJSONObject(16).getInt("value") < -12);
        assertTrue("the home side's chance", m.getJSONObject(44).getInt("value") > 12);
    }

    @Test public void theWords() {
        assertEquals("Sam Van Dale", EspnFigures.who("Goal! St. Reds 0, Blues 1. Sam Van Dale (Blues) shot"));
        assertEquals("Cy Dee", EspnFigures.who("Own Goal by Cy Dee, Blues. Reds 1, Blues 1."));
        assertArrayEquals(new int[]{90, 9}, EspnFigures.minute("90'+9'"));
        assertTrue(EspnFigures.ending(1, 45));
        assertFalse(EspnFigures.ending(2, 80));
    }

    @Test public void formAndMeetings() throws Exception {
        String g = "{'gameDate':'2026-1%d-01','homeTeamId':'%s','homeTeamScore':'%d','awayTeamScore':'0'}";
        JSONArray five = new JSONArray("[{'team':{'id':'10'},'events':[" + String.format(g, 2, "10", 3) + "," + String.format(g, 1, "10", 2) + ","
                + String.format(g, 0, "10", 1) + "]}]");
        JSONArray f = EspnFigures.form(five, "10", "20");
        assertEquals("1 - 0", f.getJSONArray(0).getJSONObject(0).getString("score"));
        assertEquals("RED have won their last 3", MatchStats.streak(f.getJSONArray(0), "RED")[1]);
        String side = "{'homeAway':'%s','team':{'id':'%s','displayName':'X'},'score':'%s'}";
        JSONObject h = EspnFigures.meetings(new JSONArray("[{'type':'head-to-head','events':[{'date':'2026-03-07T20:00:00Z','statusType':{'completed':true},"
                + "'competitors':[" + String.format(side, "home", "10", "1") + "," + String.format(side, "away", "20", "2") + "]}]}]"));
        String[] said = MatchStats.h2h(h, 10, 20, "RED", "BLU");
        assertEquals("Last 1: RED 0W 0D 1L", said[1]);
        assertTrue(said[2].contains("2026"));
        assertNull(EspnFigures.meetings(new JSONArray()));
    }
}
