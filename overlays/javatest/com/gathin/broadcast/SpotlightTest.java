package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Player in focus: FotMob's per-player figures, the players, the numbers shown, who is picked and when. */
public class SpotlightTest {
    /** FotMob's match details as it gives them: playerStats with its stat groups, and the line-ups' ratings. */
    static final String DETAILS = "{\"header\":{\"teams\":[{\"name\":\"Riverside\",\"score\":1},{\"name\":\"Harbourside\",\"score\":0}]},"
            + "\"content\":{\"playerStats\":{"
            + "\"901\":{\"name\":\"Kofi Mensah\",\"id\":901,\"teamId\":11,\"stats\":[{\"title\":\"Top stats\",\"stats\":{"
            + "\"FotMob rating\":{\"key\":\"rating_title\",\"stat\":{\"value\":7.86,\"type\":\"double\"}},"
            + "\"Accurate passes\":{\"key\":\"accurate_passes\",\"stat\":{\"value\":40,\"total\":46,\"type\":\"fractionWithPercentage\"}},"
            + "\"Chances created\":{\"key\":\"chances_created\",\"stat\":{\"value\":2,\"type\":\"integer\"}},"
            + "\"Total shots\":{\"key\":\"total_shots\",\"stat\":{\"value\":3,\"type\":\"integer\"}}}}]},"
            + "\"902\":{\"name\":\"Tomas Okafor\",\"id\":902,\"teamId\":12,\"stats\":[{\"title\":\"Top stats\",\"stats\":{"
            + "\"Accurate passes\":{\"key\":\"accurate_passes\",\"stat\":{\"value\":\"21/30 (70%)\"}}}}]}},"
            + "\"lineup\":{\"homeTeam\":{\"id\":11,\"starters\":[{\"id\":901,\"name\":\"Kofi Mensah\",\"performance\":{\"rating\":7.1}}]},"
            + "\"awayTeam\":{\"id\":12,\"starters\":[{\"id\":902,\"name\":\"Tomas Okafor\",\"performance\":{\"rating\":\"6.4\"}},"
            + "{\"id\":903,\"name\":\"Ari Lund\",\"performance\":{\"rating\":0}}]}}}}";

    /** ESPN's line-up row (Espn.P_*): number, name, position, starter, place, short, on, off, goals, cards, own, id, rating, shots. */
    static String[] row(String number, String name, String pos, boolean starter, String on, String off, String cards, String id,
                        String rating, String shots) {
        String last = name.substring(name.lastIndexOf(' ') + 1);
        return new String[]{number, name, pos, starter ? "1" : "0", "", last, on, off, "0", cards, "0", id, rating, shots};
    }

    @Test public void fotmobsFiguresFromTheSameRead() throws Exception {
        Map<String, Spotlight.Stats> s = Spotlight.fotmob(new JSONObject(DETAILS));
        Spotlight.Stats mensah = s.get("901");
        assertEquals("Kofi Mensah", mensah.name);
        assertEquals("7.9", mensah.rating);
        assertEquals(3, mensah.shots);
        assertEquals(2, mensah.keyPasses);
        assertEquals(40, mensah.passes);
        assertEquals(46, mensah.passesTotal);
        Spotlight.Stats okafor = s.get("902");
        // the older words, and the line-ups' rating where the stats have none
        assertEquals(21, okafor.passes);
        assertEquals(30, okafor.passesTotal);
        assertEquals("6.4", okafor.rating);
        assertEquals(-1, okafor.keyPasses);
        // a rating of 0 (not played yet) is none
        assertFalse(s.containsKey("903"));
        assertTrue(Spotlight.fotmob(new JSONObject("{}")).isEmpty());
        assertTrue(Spotlight.fotmob(null).isEmpty());
    }

    @Test public void playersMatchedByNameWithEspnFirstForShots() throws Exception {
        List<String[]> home = Collections.singletonList(row("10", "Kofi Mensah", "AM", true, "", "", "", "5001", "6.9", "4"));
        List<String[]> away = Arrays.asList(row("5", "Tomás Okafor", "CD-L", true, "", "", "Y", "5002", "6.6", ""),
                row("19", "Ben Hale", "F", false, "61'", "", "", "5003", "", ""));
        List<Spotlight.Player> ps = Spotlight.players(home, away, Spotlight.fotmob(new JSONObject(DETAILS)));
        Spotlight.Player m = ps.get(0);
        assertEquals("KOFI", m.first.toUpperCase());
        assertEquals("Mensah", m.last);
        assertEquals("Midfielder", m.position);
        // FotMob's rating before ESPN's worked-out one, ESPN's shots before FotMob's
        assertEquals("7.9", m.rating);
        assertEquals(4, m.shots);
        assertEquals(2, m.keyPasses);
        assertEquals(87, m.passPct);
        assertEquals("Riverside · No. 10 · Midfielder", Spotlight.line("Riverside", m));
        // an accent in one source only still matches; a substitute on from 61'
        Spotlight.Player o = ps.get(1);
        assertEquals(70, o.passPct);
        assertEquals(2, o.side);
        assertEquals("Defender", o.position);
        Spotlight.Player h = ps.get(2);
        assertTrue(h.on);
        assertFalse(h.starter);
        assertEquals(61, h.onMinute);
    }

    @Test public void onlyTheKnownNumbers() {
        Spotlight.Player p = new Spotlight.Player();
        p.shots = 3;
        p.rating = "7.86";
        assertEquals(2, Spotlight.chips(p).size());
        p.passPct = 87;
        List<String[]> three = Spotlight.chips(p);
        assertEquals(3, three.size());
        assertEquals("87%", three.get(1)[0]);
        assertEquals("RATING", three.get(2)[1]);
        assertEquals("7.9", three.get(2)[0]);
        p.keyPasses = 2;
        assertEquals(4, Spotlight.chips(p).size());
        assertEquals("KEY PASSES", Spotlight.chips(p).get(1)[1]);
    }

    private static Spotlight.Player player(String name, int side, String rating, int shots, int keys, int pct) {
        Spotlight.Player p = new Spotlight.Player();
        p.name = name;
        p.side = side;
        p.rating = rating;
        p.shots = shots;
        p.keyPasses = keys;
        p.passPct = pct;
        p.on = true;
        return p;
    }

    @Test public void theBestRatedOfTheFollowedSideElseOfAll() {
        Spotlight.Player a = player("A One", 1, "7.2", 2, 1, 80), b = player("B Two", 2, "8.1", 1, 3, 90),
                c = player("C Three", 2, "8.4", 2, -1, -1), d = player("D Four", 1, "6.8", 1, 0, 70);
        List<Spotlight.Player> all = Arrays.asList(a, b, c, d);
        // C has two numbers only: passed over
        assertSame(b, Spotlight.pick(all, 0, null));
        assertSame(a, Spotlight.pick(all, 1, null));
        assertSame(b, Spotlight.pick(all, 2, null));
        // never one shown already, never one off the pitch
        assertSame(a, Spotlight.pick(all, 0, new HashSet<>(Collections.singleton(b.key()))));
        a.on = false;
        assertSame(d, Spotlight.pick(all, 0, new HashSet<>(Arrays.asList(b.key()))));
        assertNull(Spotlight.pick(new ArrayList<>(), 0, null));
    }

    @Test public void aboutEveryTwentyMinutesAtMostThree() {
        assertEquals(-1, Spotlight.slot(10));
        assertEquals(0, Spotlight.slot(25));
        assertEquals(0, Spotlight.slot(36));
        assertEquals(-1, Spotlight.slot(37));
        assertEquals(1, Spotlight.slot(50));
        assertEquals(2, Spotlight.slot(70));
        Spotlight.Run run = new Spotlight.Run();
        run.game("g1");
        List<Integer> none = new ArrayList<>();
        assertFalse(run.due(24, true, none, Long.MAX_VALUE));
        assertTrue(run.due(25, true, none, Long.MAX_VALUE));
        // not at half time, not with something just out, not within two minutes of a goal or a card on the picture
        assertFalse(run.due(25, false, none, Long.MAX_VALUE));
        assertFalse(run.due(25, true, none, 5_000L));
        assertFalse(run.due(26, true, Collections.singletonList(25), Long.MAX_VALUE));
        assertTrue(run.due(27, true, Collections.singletonList(25), Long.MAX_VALUE));
        Spotlight.Player p = player("A One", 1, "7.2", 2, 1, 80);
        run.took(27, p);
        assertFalse(run.due(30, true, none, Long.MAX_VALUE));
        assertTrue(run.due(52, true, none, Long.MAX_VALUE));
        run.took(52, player("B Two", 1, "7.0", 1, 1, 70));
        run.took(71, player("C Three", 1, "7.0", 1, 1, 70));
        assertEquals(3, run.count());
        assertFalse(run.due(75, true, none, Long.MAX_VALUE));
        // a new game: all again
        run.game("g2");
        assertTrue(run.due(25, true, none, Long.MAX_VALUE));
        assertTrue(run.shown.isEmpty());
    }

    @Test public void wordsAndMinutes() {
        assertEquals(67, Spotlight.minute("67'"));
        assertEquals(93, Spotlight.minute("90'+3'"));
        assertEquals(58, Spotlight.minute("58:20"));
        assertEquals(-1, Spotlight.minute("HT"));
        assertEquals("Goalkeeper", Spotlight.positionWords("G"));
        assertEquals("Forward", Spotlight.positionWords("CF-R"));
        assertEquals("21st", Spotlight.ordinalOf(21));
        assertEquals("12th", Spotlight.ordinalOf(12));
        assertEquals(0xFF1FB45A, Spotlight.ratingColour("7.9"));
        assertEquals(0xFF2F7BEF, Spotlight.ratingColour("8.0"));
    }
}
