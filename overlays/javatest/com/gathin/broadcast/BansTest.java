package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Cards and bans: the rules known, one from a ban, the season's yellows from a roster, each tab once. */
public class BansTest {
    @Test public void onlyTheRulesKnown() {
        assertTrue(Bans.known("eng.1"));
        assertTrue(Bans.known("uefa.champions"));
        assertFalse(Bans.known("eng.fa"));
        assertFalse(Bans.known("ita.1"));
        assertFalse(Bans.known(null));
        // the Premier League: the fifth up to its 19th game, the tenth up to its 32nd, the fifteenth any time
        assertTrue(Bans.bans("eng.1", 5, 19));
        assertFalse(Bans.bans("eng.1", 5, 20));
        assertTrue(Bans.bans("eng.1", 10, 32));
        assertFalse(Bans.bans("eng.1", 10, 33));
        assertTrue(Bans.bans("eng.1", 15, 38));
        assertFalse(Bans.bans("eng.1", 4, 10));
        // UEFA: the third, then every second one
        assertTrue(Bans.bans("uefa.champions", 3, 0));
        assertFalse(Bans.bans("uefa.champions", 4, 0));
        assertTrue(Bans.bans("uefa.europa", 5, 0));
        // LaLiga every fifth; the Bundesliga the fifth, tenth, fifteenth
        assertTrue(Bans.bans("esp.1", 20, 30));
        assertTrue(Bans.bans("ger.1", 10, 30));
        assertFalse(Bans.bans("ger.1", 20, 30));
        // nothing where the rule is not known
        assertFalse(Bans.bans("ita.1", 5, 10));
        assertFalse(Bans.oneFrom("ita.1", 4, 10));
        assertTrue(Bans.oneFrom("eng.1", 4, 12));
        assertFalse(Bans.oneFrom("eng.1", 4, 25));
        assertTrue(Bans.oneFrom("uefa.champions", 2, 5));
        assertFalse(Bans.oneFrom("eng.1", -1, 5));
    }

    @Test public void matchweekFromTheTableElseTheDate() {
        assertEquals(13, Bans.matchweek(12, 11, 2));
        assertEquals(10, Bans.matchweek(0, 9, 1));
        assertEquals(25, Bans.matchweek(0, 2, 1));
        assertEquals(35, Bans.matchweek(0, 5, 1));
    }

    static final String ROSTER = "{\"athletes\":[{\"id\":\"5002\",\"displayName\":\"Tomas Okafor\",\"statistics\":{\"splits\":{\"categories\":["
            + "{\"name\":\"general\",\"stats\":[{\"name\":\"appearances\",\"value\":12},{\"name\":\"yellowCards\",\"value\":4,\"displayValue\":\"4\"}]}]}}},"
            + "{\"id\":\"5003\",\"displayName\":\"Ben Hale\",\"statistics\":{\"splits\":{\"categories\":["
            + "{\"name\":\"general\",\"stats\":[{\"name\":\"yellowCards\",\"displayValue\":\"1\"}]}]}}},"
            + "{\"id\":\"5004\",\"displayName\":\"No Figures\"}]}";

    @Test public void theSeasonsYellowsFromARoster() throws Exception {
        Map<String, Integer> y = Bans.yellows(new JSONObject(ROSTER));
        assertEquals(4, Bans.of(y, "5002", "Tomas Okafor"));
        assertEquals(1, Bans.of(y, "", "Ben Hale"));
        assertEquals(4, Bans.of(y, "999", "Tomás Okafor"));
        assertEquals(-1, Bans.of(y, "5004", "No Figures"));
        assertTrue(Bans.yellows(null).isEmpty());
    }

    private static Spotlight.Player player(String id, String name, int side, boolean starter, int onMinute) {
        Spotlight.Player p = new Spotlight.Player();
        p.espnId = id;
        p.name = name;
        p.last = name.substring(name.lastIndexOf(' ') + 1);
        p.side = side;
        p.starter = starter;
        p.onMinute = onMinute;
        p.on = true;
        return p;
    }

    private static String[] event(String minute, String what, String player, String side, String key, String id) {
        return new String[]{minute, what, player, side, key, "", id};
    }

    @Test public void oneFromABanOnceThenBannedIfBooked() {
        Map<String, Integer> season = new HashMap<>();
        season.put("e5002", 4);
        season.put("e5003", 3);
        List<Spotlight.Player> ps = Arrays.asList(player("5002", "Tomas Okafor", 2, true, -1), player("5003", "Ben Hale", 2, false, 61));
        Bans.Run run = new Bans.Run();
        run.game("g1");
        int[] weeks = {0, 12, 12};
        List<Bans.Card> none = new ArrayList<>();
        run.at(3, "eng.1", ps, season, weeks, none, true, true, false);
        assertEquals(1, run.waiting.size());
        Bans.Tab t = run.waiting.poll();
        assertEquals(Bans.ONE_FROM, t.kind);
        assertEquals("Okafor", t.player);
        assertEquals(4, t.yellows);
        assertEquals("ONE FROM A BAN", Bans.head(t.kind));
        assertEquals("4 yellows this season", Bans.seasonWords(t.kind, t.yellows));
        // once only
        run.at(4, "eng.1", ps, season, weeks, none, true, true, false);
        assertTrue(run.waiting.isEmpty());
        // booked on the picture: banned next game
        List<Bans.Card> cards = Bans.cards(Collections.singletonList(event("34'", "Yellow Card", "Tomas Okafor", "away", "k1", "5002")));
        run.at(33, "eng.1", ps, season, weeks, cards, true, true, false);
        assertTrue("not before the picture's clock passes the card", run.waiting.isEmpty());
        run.at(34, "eng.1", ps, season, weeks, cards, true, true, false);
        Bans.Tab b = run.waiting.poll();
        assertEquals(Bans.BANNED, b.kind);
        assertEquals(5, b.yellows);
        assertEquals("5th yellow this season", Bans.seasonWords(b.kind, b.yellows));
        run.at(40, "eng.1", ps, season, weeks, cards, true, true, false);
        assertTrue(run.waiting.isEmpty());
        // a substitute one from a ban, warned as he comes on; Hale has 3: not one from a ban in the Premier League
        assertTrue(run.waiting.isEmpty());
    }

    @Test public void notWhereTheRuleIsUnknownNorWhenTheCardSaysIt() {
        Map<String, Integer> season = new HashMap<>();
        season.put("e5002", 4);
        List<Spotlight.Player> ps = Collections.singletonList(player("5002", "Tomas Okafor", 2, true, -1));
        Bans.Run run = new Bans.Run();
        run.game("g1");
        run.at(3, "ita.1", ps, season, new int[]{0, 12, 12}, new ArrayList<>(), true, true, false);
        assertTrue(run.waiting.isEmpty());
        // too late in the game for a starter's warning
        run.at(30, "eng.1", ps, season, new int[]{0, 12, 12}, new ArrayList<>(), true, true, false);
        assertTrue(run.waiting.isEmpty());
        // booked, the card's own pop-up says the ban already
        List<Bans.Card> cards = Bans.cards(Collections.singletonList(event("34'", "Yellow Card", "Tomas Okafor", "away", "k1", "5002")));
        run.at(35, "eng.1", ps, season, new int[]{0, 12, 12}, cards, true, true, true);
        assertTrue(run.waiting.isEmpty());
    }

    @Test public void aSidesThirdYellowOnce() {
        List<String[]> evs = Arrays.asList(event("12'", "Yellow Card", "A One", "home", "k1", ""),
                event("30'", "Yellow Card", "A Two", "home", "k2", ""), event("41'", "Red Card", "B One", "away", "k3", ""),
                event("55'", "Yellow Card", "A Three", "home", "k4", ""), event("70'", "Yellow Card", "A Four", "home", "k5", ""));
        List<Bans.Card> cards = Bans.cards(evs);
        assertEquals(5, cards.size());
        assertTrue(cards.get(2).red);
        assertEquals(2, Bans.yellowsBy(cards, 1, 54));
        assertEquals(3, Bans.yellowsBy(cards, 1, 55));
        assertEquals(0, Bans.yellowsBy(cards, 2, 90));
        Bans.Run run = new Bans.Run();
        run.game("g1");
        run.at(54, "ita.1", null, null, null, cards, true, true, false);
        assertTrue(run.waiting.isEmpty());
        run.at(55, "ita.1", null, null, null, cards, true, true, false);
        Bans.Tab t = run.waiting.poll();
        assertEquals(Bans.TEAM, t.kind);
        assertEquals(1, t.side);
        assertEquals(3, t.teamYellows);
        assertEquals("RED-CARD RISK", Bans.head(t.kind));
        run.at(70, "ita.1", null, null, null, cards, true, true, false);
        assertTrue("once a side", run.waiting.isEmpty());
        // off: nothing
        Bans.Run off = new Bans.Run();
        off.game("g2");
        off.at(80, "ita.1", null, null, null, cards, false, false, false);
        assertTrue(off.waiting.isEmpty());
    }

    @Test public void aSubstituteWarnedAsHeComesOn() {
        Map<String, Integer> season = new HashMap<>();
        season.put("e5003", 2);
        List<Spotlight.Player> ps = Collections.singletonList(player("5003", "Ben Hale", 1, false, 61));
        Bans.Run run = new Bans.Run();
        run.game("g1");
        run.at(60, "uefa.champions", ps, season, null, new ArrayList<>(), true, true, false);
        assertTrue(run.waiting.isEmpty());
        run.at(63, "uefa.champions", ps, season, null, new ArrayList<>(), true, true, false);
        assertEquals(Bans.ONE_FROM, run.waiting.poll().kind);
    }
}
