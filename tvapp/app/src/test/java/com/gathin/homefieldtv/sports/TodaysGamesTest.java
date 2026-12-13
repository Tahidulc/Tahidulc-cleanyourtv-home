package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Today's football as the Sports page reads it: ESPN's scoreboards of 13 December 2026 (eight competitions as read that
 * morning; the clubs' names, crests and grounds taken out and made up) through the app's own parser, then the same games
 * put in play in each of ESPN's live statuses; and the days read at the edges of the day (midnight GMT, ESPN's own day,
 * Britain's summer time, a TV in a far time zone).
 */
@RunWith(RobolectricTestRunner.class)
public class TodaysGamesTest {
    static final ZoneId LONDON = ZoneId.of("Europe/London");
    static final String[] SLUGS = {"eng.1", "eng.2", "uefa.champions", "esp.1", "ita.1", "ger.1", "fra.1", "sco.1"};

    static JSONObject fixture() throws Exception {
        try (InputStream in = TodaysGamesTest.class.getResourceAsStream("/sports/scoreboards-1213.json")) {
            byte[] b = new byte[512 * 1024];
            int n = 0, r;
            while ((r = in.read(b, n, b.length - n)) > 0) n += r;
            return new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8));
        }
    }

    private static List<SportsData.Item> all(JSONObject fx) throws Exception {
        List<SportsData.Item> out = new ArrayList<>();
        for (String slug : SLUGS) for (Game g : Espn.board(slug, fx.getJSONObject(slug), LONDON)) out.add(SportsData.item(g));
        return out;
    }

    @Test(timeout = 60_000) public void todaysScoreboardsGiveEveryGame() throws Exception {
        JSONObject fx = fixture();
        List<SportsData.Item> items = all(fx);
        // 5 + 1 + 0 + 4 + 4 + 3 + 3 + 1: every game of the morning's scoreboards, none lost.
        assertEquals(21, items.size());
        for (SportsData.Item it : items) {
            assertFalse(it.live);
            assertFalse(it.over);
            assertTrue(it.home.startsWith("Club "));
            assertTrue(it.score.isEmpty());
        }
        // The Premier League's 14:00 GMT kick-offs read as 14:00 in Britain, its name and tag from the slug.
        Game first = Espn.board("eng.1", fx.getJSONObject("eng.1"), LONDON).get(0);
        assertEquals("14:00", first.detail);
        assertEquals("Premier League", first.leagueName);
        assertEquals(Instant.parse("2026-12-13T14:00:00Z").toEpochMilli(), first.kickoff);
        // In order: none live or over yet, so by kick-off.
        List<SportsData.Item> ordered = SportsData.order(items, Instant.parse("2026-12-13T13:00:00Z").toEpochMilli());
        for (int i = 1; i < ordered.size(); i++) assertTrue(ordered.get(i - 1).start <= ordered.get(i).start);
    }

    /** The fixture's slug's first game put in play in ESPN's words. */
    private static Game inPlay(JSONObject fx, String slug, String name, String shortDetail, int period) throws Exception {
        JSONObject sb = new JSONObject(fx.getJSONObject(slug).toString());
        JSONObject e = sb.getJSONArray("events").getJSONObject(0);
        JSONObject st = e.getJSONArray("competitions").getJSONObject(0).getJSONObject("status");
        st.put("period", period);
        st.put("clock", period * 2400);
        st.put("displayClock", shortDetail);
        JSONObject t = st.getJSONObject("type");
        t.put("state", "in");
        t.put("name", name);
        t.put("completed", false);
        t.put("shortDetail", shortDetail);
        return Espn.board(slug, sb, LONDON).get(0);
    }

    @Test(timeout = 60_000) public void everyLiveStatusIsLive() throws Exception {
        JSONObject fx = fixture();
        String[][] live = {{"STATUS_FIRST_HALF", "23'", "1"}, {"STATUS_HALFTIME", "HT", "1"}, {"STATUS_SECOND_HALF", "67'", "2"},
                {"STATUS_IN_PROGRESS", "90'+4'", "2"}, {"STATUS_END_OF_REGULATION", "90'+6'", "2"}, {"STATUS_OVERTIME", "98'", "3"},
                {"STATUS_FIRST_HALF_EXTRA_TIME", "101'", "3"}, {"STATUS_END_OF_EXTRATIME", "120'+2'", "4"}, {"STATUS_SHOOTOUT", "PEN", "5"},
                {"STATUS_DELAYED", "Delayed", "1"}, {"STATUS_ADDED_TIME", "45'+2'", "1"}};
        for (String[] s : live) {
            Game g = inPlay(fx, "eng.1", s[0], s[1], Integer.parseInt(s[2]));
            assertEquals(s[0], Game.LIVE, g.state);
            SportsData.Item it = SportsData.item(g);
            assertTrue(s[0], it.live);
            assertFalse(s[0], it.over);
        }
        assertTrue(inPlay(fx, "eng.1", "STATUS_HALFTIME", "HT", 1).halftime);
        // Over however ESPN says it, still "in" (MatchEnd): not live.
        assertEquals(Game.POST, inPlay(fx, "eng.1", "STATUS_FULL_TIME", "FT", 2).state);
    }

    @Test(timeout = 60_000) public void liveGamesComeFirst() throws Exception {
        JSONObject fx = fixture();
        List<SportsData.Item> items = all(fx);
        SportsData.Item live = SportsData.item(inPlay(fx, "sco.1", "STATUS_SECOND_HALF", "61'", 2));
        // The live one replaces its scheduled self (same key), as a new read does.
        items.removeIf(it -> it.key.equals(live.key));
        items.add(live);
        List<SportsData.Item> ordered = SportsData.order(items, Instant.parse("2026-12-13T16:00:00Z").toEpochMilli());
        assertEquals(live.key, ordered.get(0).key);
        assertEquals(1, SportsData.liveOf(ordered).size());
    }

    @Test(timeout = 60_000) public void oneGameInAnOddShapeLosesOnlyItself() throws Exception {
        JSONObject sb = new JSONObject(fixture().getJSONObject("esp.1").toString());
        // The first game without its competitors: the three after it are still read.
        sb.getJSONArray("events").getJSONObject(0).getJSONArray("competitions").getJSONObject(0).remove("competitors");
        assertEquals(3, Espn.board("esp.1", sb, LONDON).size());
    }

    @Test(timeout = 60_000) public void aGameAfterMidnightGmt() throws Exception {
        // ESPN's day of the 13th runs to about 06:00 GMT on the 14th: a game at 02:07 GMT is on it.
        JSONObject sb = new JSONObject(fixture().getJSONObject("sco.1").toString());
        sb.getJSONArray("events").getJSONObject(0).put("date", "2026-12-14T02:07Z");
        Game g = Espn.board("sco.1", sb, LONDON).get(0);
        assertEquals("02:07", g.detail);
        assertEquals(Instant.parse("2026-12-14T02:07:00Z").toEpochMilli(), g.kickoff);
    }

    @Test(timeout = 60_000) public void theDaysReadAtTheEdges() {
        // Sunday morning in Britain: the 13th alone.
        assertEquals(Collections.singletonList(LocalDate.of(2026, 12, 13)),
                SportsData.days(Instant.parse("2026-12-13T10:00:00Z").toEpochMilli(), LONDON));
        // 01:00 GMT on Monday: ESPN's Sunday still has its late games on it, so the 13th too.
        assertEquals(Arrays.asList(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 13)),
                SportsData.days(Instant.parse("2026-12-14T01:00:00Z").toEpochMilli(), LONDON));
        // From 06:00 GMT ESPN's day is the new one alone.
        assertEquals(Collections.singletonList(LocalDate.of(2026, 12, 14)),
                SportsData.days(Instant.parse("2026-12-14T06:00:00Z").toEpochMilli(), LONDON));
        // British summer time, 00:30 on the 2nd in Britain (23:30 GMT on the 1st): both days.
        assertEquals(Arrays.asList(LocalDate.of(2026, 7, 2), LocalDate.of(2026, 7, 1)),
                SportsData.days(Instant.parse("2026-07-01T23:30:00Z").toEpochMilli(), LONDON));
        // 03:00 in Britain in the summer (02:00 GMT): the day and ESPN's day before.
        assertEquals(Arrays.asList(LocalDate.of(2026, 7, 2), LocalDate.of(2026, 7, 1)),
                SportsData.days(Instant.parse("2026-07-02T02:00:00Z").toEpochMilli(), LONDON));
        // A TV on Singapore's time early on the 14th GMT: its own day, GMT's, and ESPN's day before, each once.
        assertEquals(Arrays.asList(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 13)),
                SportsData.days(Instant.parse("2026-12-14T01:00:00Z").toEpochMilli(), ZoneId.of("Asia/Singapore")));
    }
}
