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

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The match centre's read of ESPN's summary (MatchFeed), from a real full-time summary with every name, crest and id
 * made up (espn-summary-matchcentre.json: a 3-3 league game), and that game replayed through PictureSync as the feed had
 * it, read every 12 s.
 */
public class MatchFeedTest {
    static MatchFeed.Summary fixture() throws Exception {
        try (InputStream in = MatchFeedTest.class.getResourceAsStream("espn-summary-matchcentre.json")) {
            assertNotNull(in);
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return MatchFeed.summary(new JSONObject(json), "eng.1", "401000001");
        }
    }

    static MatchFeed.Event find(MatchFeed.Summary s, String minute, String kind) {
        for (MatchFeed.Event e : s.events) if (e.minute.equals(minute) && e.kind.equals(kind)) return e;
        throw new AssertionError(minute + " " + kind);
    }

    @Test public void theSummarysTeamsScoreAndStatus() throws Exception {
        MatchFeed.Summary s = fixture();
        assertEquals("Harbourside", s.home.name);
        assertEquals("Millbrook", s.away.name);
        assertEquals("9000", s.home.id);
        assertEquals("HAR", s.home.abbrev);
        assertEquals(3, s.homeScore);
        assertEquals(3, s.awayScore);
        assertTrue(s.over());
        assertEquals("post", s.state);
        assertEquals("Premier League", s.league);
        assertEquals(MatchFeed.HOME, s.sideOf("9000"));
        assertEquals(MatchFeed.AWAY, s.sideOf("9001"));
        assertEquals(MatchFeed.NONE, s.sideOf("9142"));
    }

    @Test public void theKeyEventsWithTheirMinutePlayerAssistAndWallClock() throws Exception {
        MatchFeed.Summary s = fixture();
        // 22 key events but the delays in play, and one VAR decision from the commentary
        assertEquals(23, s.events.size());
        MatchFeed.Event ko = s.events.get(0);
        assertEquals(MatchFeed.START, ko.kind);
        assertEquals(1, ko.period);
        assertEquals(MatchFeed.wall("2026-12-12T17:31:09Z"), ko.wall);

        MatchFeed.Event first = find(s, "20'", MatchFeed.GOAL);
        assertEquals(MatchFeed.AWAY, first.side);
        assertEquals("Wes Tennant", first.player);
        assertEquals("Finn Corrigan", first.other);
        assertEquals(1185, first.secs, 0);
        assertEquals(MatchFeed.wall("2026-12-12T17:50:55Z"), first.wall);

        MatchFeed.Event header = find(s, "74'", MatchFeed.GOAL);
        assertEquals("Header", header.note);
        // an own goal counts for the side it was scored for, by the other side's player
        MatchFeed.Event own = find(s, "84'", MatchFeed.OWN_GOAL);
        assertEquals(MatchFeed.HOME, own.side);
        assertEquals("Wes Tennant", own.player);
        assertTrue(own.goal());

        MatchFeed.Event sub = find(s, "26'", MatchFeed.SUB);
        assertEquals("Hal Ellery", sub.player); // on
        assertEquals("Eli Birch", sub.other); // off
        assertEquals(MatchFeed.YELLOW, find(s, "90'+8'", MatchFeed.YELLOW).kind);

        MatchFeed.Event ht = find(s, "45'+7'", MatchFeed.END);
        assertEquals(1, ht.period);
        assertEquals(MatchFeed.NONE, ht.side);
        MatchFeed.Event second = find(s, "45'", MatchFeed.START);
        assertEquals(2, second.period);
        assertEquals(MatchFeed.END, s.events.get(s.events.size() - 1).kind);

        MatchFeed.Event var = find(s, "78'", MatchFeed.VAR);
        assertEquals("var|56391491", var.id);
        assertEquals("Goal stands", var.note);
        assertEquals(MatchFeed.wall("2026-12-12T19:10:38Z"), var.wall);
        assertEquals(2, var.period);
        // in the order they happened: the second half's substitution before its start is still in the second half
        long last = 0;
        int period = 0;
        for (MatchFeed.Event e : s.events) {
            assertTrue(e.period >= period);
            if (e.period == period) assertTrue(e.wall >= last);
            period = e.period;
            last = e.wall;
        }
    }

    @Test public void theMinutesAddedStatsLineUpsAndTable() throws Exception {
        MatchFeed.Summary s = fixture();
        assertArrayEquals(new int[]{5, 11, -1, -1}, s.added);
        assertArrayEquals(new String[]{"67.9", "32.1"}, s.stats.get("possessionPct"));
        assertArrayEquals(new String[]{"15", "7"}, s.stats.get("totalShots"));
        assertArrayEquals(new String[]{"6", "3"}, s.stats.get("shotsOnTarget"));
        assertArrayEquals(new String[]{"13", "5"}, s.stats.get("wonCorners"));
        assertArrayEquals(new String[]{"0", "4"}, s.stats.get("saves"));
        assertEquals("4-2-3-1", s.home.formation);
        assertEquals("4-2-3-1", s.away.formation);
        int starters = 0;
        for (String[] p : s.home.lineup) if ("1".equals(p[LineupsBar.P_STARTER])) starters++;
        assertEquals(11, starters);
        assertTrue(s.home.lineup.size() > 11);
        String[] keeper = s.home.lineup.get(0);
        assertEquals("1", keeper[LineupsBar.P_NUMBER]);
        assertEquals("Ari Okafor", keeper[LineupsBar.P_NAME]);
        assertEquals("Okafor", keeper[LineupsBar.P_SHORT]);
        assertEquals("1", keeper[LineupsBar.P_PLACE]);
        assertEquals("700002", keeper[LineupsBar.P_ID]);
        assertNotNull(s.table);
        assertEquals(20, s.table.size());
        assertEquals("Kingsbridge", s.table.get(0).name);
        assertEquals("9000", s.table.get(1).id);
        assertEquals(2, s.table.get(1).rank);
        assertNotNull(FullTime.find(s.table, "9001"));
    }

    @Test public void emptyOrBrokenAnswersReadAsLittleAsTheyHave() throws Exception {
        MatchFeed.Summary none = MatchFeed.summary(null, "eng.1", "1");
        assertTrue(none.events.isEmpty());
        assertNull(none.table);
        MatchFeed.Summary bits = MatchFeed.summary(new JSONObject().put("keyEvents", new JSONArray().put(new JSONObject()
                .put("type", new JSONObject().put("type", "goal")).put("clock", new JSONObject().put("value", 3000)))), "eng.1", "1");
        assertEquals(1, bits.events.size());
        assertEquals(2, bits.events.get(0).period);
        assertEquals(0, bits.events.get(0).wall);
        assertEquals("Goal ruled out", MatchFeed.varWords("VAR Decision: No Goal Harbourside 1-0 Millbrook."));
        assertEquals("No penalty", MatchFeed.varWords("VAR Decision: No penalty Millbrook."));
        assertEquals("VAR check", MatchFeed.varWords("VAR: checking"));
    }

    @Test public void theOtherGamesOnTheScoreboard() throws Exception {
        JSONObject root = new JSONObject().put("events", new JSONArray()
                .put(game("1", "in", 1, 0, "2026-12-12T15:00Z"))
                .put(game("2", "pre", 0, 0, "2026-12-12T17:30Z"))
                .put(game("3", "post", 2, 2, "2026-12-12T12:30Z"))
                .put(game("4", "in", 0, 0, "2026-12-12T15:00Z")));
        List<MatchFeed.Other> o = MatchFeed.scoreboard(root, "4");
        assertEquals(3, o.size());
        assertEquals("1", o.get(0).id);
        assertEquals("3", o.get(1).id);
        assertEquals("2", o.get(2).id);
        assertEquals(MatchFeed.wall("2026-12-12T17:30:00Z"), o.get(2).kickoff);
        Map<String, int[]> was = new HashMap<>();
        was.put("1", new int[]{0, 0});
        MatchFeed.goalsSince(o, was);
        assertEquals("GOAL", o.get(0).goal);
        assertEquals("", o.get(1).goal);
        // the strip's words: the three letters, the score (or "v" before kick-off) and the minute or time
        assertEquals("HM1", o.get(0).homeAbbr);
        assertEquals("", o.get(0).awayAbbr);
        String[] live = MatchCentreView.stripWords(o.get(0));
        assertEquals("HM1", live[0]);
        assertEquals("  1–0  ", live[1]);
        assertFalse("no letters from the feed: the name's initials", live[2].isEmpty());
        assertEquals("  v  ", MatchCentreView.stripWords(o.get(2))[1]);
    }

    @Test public void theLineUpsCardsLookAsTheSportsPagesCards() {
        // the ground keeps white words readable (7:1), the coin is the club's colour, a white club's coin white with dark ink
        SquadLook red = SquadLook.of("c8102e", "ffffff");
        assertTrue(SquadLook.contrast(0xFFFFFFFF, red.ground) >= 7.0);
        assertEquals(0xFFFFFFFF, red.coinInk);
        SquadLook white = SquadLook.of("ffffff", "");
        assertEquals(0xFFF2F3F7, white.coin);
        assertEquals(0xFF141726, white.coinInk);
        // a white club with a coloured second colour is built on that one
        assertEquals(SquadLook.of("1a7f3c", "").ground, SquadLook.of("ffffff", "1a7f3c").ground);
        assertEquals(SquadLook.ground(SquadLook.NAVY), SquadLook.of("", "").ground);
        // the panel: lighter and nearly opaque at the top, see-through at the foot
        assertEquals(0xE6, red.panelTop >>> 24);
        assertEquals(0x8C, red.panelBottom >>> 24);
        // the names on the card
        String[] p = MatchCentreView.parts("Erling Braut Haaland", "F");
        assertEquals("Erling Braut", p[0]);
        assertEquals("Haaland", p[1]);
        assertEquals("F", p[4]);
        assertEquals("", MatchCentreView.parts("Pedri", "M")[0]);
        assertEquals("Pedri", MatchCentreView.parts("Pedri", "M")[1]);
    }

    static JSONObject game(String id, String state, int h, int a, String date) throws Exception {
        JSONObject comp = new JSONObject()
                .put("competitors", new JSONArray()
                        .put(new JSONObject().put("homeAway", "home").put("score", String.valueOf(h))
                                .put("team", new JSONObject().put("id", "h" + id).put("shortDisplayName", "Home " + id)
                                        .put("abbreviation", "HM" + id)))
                        .put(new JSONObject().put("homeAway", "away").put("score", String.valueOf(a))
                                .put("team", new JSONObject().put("id", "a" + id).put("shortDisplayName", "Away " + id))))
                .put("status", new JSONObject().put("type", new JSONObject().put("state", state).put("shortDetail", state)));
        return new JSONObject().put("id", id).put("date", date).put("competitions", new JSONArray().put(comp));
    }

    /** The feed as it stood at at: the events read 20 s after they happened, the score they make, still in play. */
    static MatchFeed.Summary asAt(MatchFeed.Summary full, long at) {
        MatchFeed.Summary s = new MatchFeed.Summary();
        s.gameId = full.gameId;
        s.slug = full.slug;
        s.home.id = full.home.id;
        s.away.id = full.away.id;
        s.state = "in";
        s.status = "STATUS_IN_PROGRESS";
        s.phase = MatchEnd.PLAYING;
        for (int i = 0; i < 4; i++) s.added[i] = full.added[i];
        for (MatchFeed.Event e : full.events) {
            if (e.wall + 20_000 > at) continue;
            s.events.add(e);
            if (e.goal()) {
                if (e.side == MatchFeed.HOME) s.homeScore++;
                else s.awayScore++;
            }
            s.period = e.period;
            if (MatchFeed.END.equals(e.kind)) s.phase = e.period == 2 ? MatchEnd.OVER : MatchEnd.BREAK;
            if (MatchFeed.START.equals(e.kind)) s.phase = MatchEnd.PLAYING;
        }
        if (s.phase == MatchEnd.OVER) s.state = "post";
        return s;
    }

    @Test public void theGameReplayedThroughThePicturesDelay() throws Exception {
        MatchFeed.Summary full = fixture();
        long ko = full.events.get(0).wall;
        long delay = 38_000;
        PictureSync p = new PictureSync();
        p.delay(delay);
        long first = ko - 300_000;
        List<String> order = new ArrayList<>();
        boolean sawHalfTime = false;
        PictureSync.Shown s = null;
        for (long now = first, read = first; now < ko + 2 * 3_600_000L + 900_000L; now += 1000) {
            if (now >= read) {
                p.read(asAt(full, read), read);
                read += 12_000;
            }
            s = p.at(now);
            for (int i = s.lines.size() - 1; i >= 0; i--) {
                PictureSync.Line l = s.lines.get(i);
                // never before it happened plus the feed's 20 s and the delay
                assertTrue(l.e.minute + " " + l.e.kind + " early", l.e.wall + 20_000 + delay <= now);
                if (!order.contains(l.e.id)) order.add(l.e.id);
            }
            if ("HT".equals(s.clock)) {
                sawHalfTime = true;
                assertEquals(0, s.home);
                assertEquals(1, s.away);
            }
        }
        assertTrue(sawHalfTime);
        assertEquals("FT", s.clock);
        assertEquals(PictureSync.OVER, s.phase);
        assertEquals(3, s.home);
        assertEquals(3, s.away);
        assertEquals(21, s.lines.size());
        assertEquals(MatchFeed.END, s.lines.get(0).e.kind);
        assertEquals(3, s.lines.get(1).home);
        // each event came in the order it happened
        List<String> happened = new ArrayList<>();
        for (MatchFeed.Event e : full.events) if (!MatchFeed.START.equals(e.kind)) happened.add(e.id);
        assertEquals(happened, order);
        assertFalse(p.lag() < 20_000);
    }
}
