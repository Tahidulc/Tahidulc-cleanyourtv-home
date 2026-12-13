package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Today's goals & highlights: a summary's clips (from a small made-up fixture), the games' order, the empty case. */
public class HighlightsTest {
    private static final long NOW = Instant.parse("2026-03-14T20:00:00Z").toEpochMilli();

    /** ESPN's summary as its videos look, made up: a reaction, the goals, the highlights, one for phones only, one expired. */
    private static final String SUMMARY = "{\"videos\":["
            + "{\"id\":1,\"headline\":\"Manager reacts\",\"duration\":95,\"thumbnail\":\"https://pic.invalid/1.jpg\","
            + "\"links\":{\"source\":{\"href\":\"https://video.invalid/1.mp4\"}}},"
            + "{\"id\":2,\"headline\":\"All three goals\",\"duration\":160,\"thumbnail\":\"https://pic.invalid/2.jpg\","
            + "\"deviceRestrictions\":{\"type\":\"whitelist\",\"devices\":[\"desktop\",\"settop\"]},"
            + "\"links\":{\"source\":{\"href\":\"https://video.invalid/2.mp4\",\"HD\":{\"href\":\"https://video.invalid/2-hd.mp4\"},"
            + "\"HLS\":{\"href\":\"https://video.invalid/2.m3u8\"}}}},"
            + "{\"id\":3,\"headline\":\"Harbourside 2-1 Millbrook\",\"description\":\"Match highlights\",\"duration\":552,"
            + "\"thumbnail\":\"https://pic.invalid/3.jpg\",\"links\":{\"source\":{\"full\":{\"href\":\"https://video.invalid/3.mp4\"}}}},"
            + "{\"id\":4,\"headline\":\"Phones only\",\"duration\":30,"
            + "\"deviceRestrictions\":{\"type\":\"whitelist\",\"devices\":[\"handset\"]},"
            + "\"links\":{\"source\":{\"href\":\"https://video.invalid/4.mp4\"}}},"
            + "{\"id\":5,\"headline\":\"Old goal\",\"duration\":30,"
            + "\"timeRestrictions\":{\"embargoDate\":\"2026-01-01T00:00:00Z\",\"expirationDate\":\"2026-02-01T00:00:00Z\"},"
            + "\"links\":{\"source\":{\"href\":\"https://video.invalid/5.mp4\"}}},"
            + "{\"id\":6,\"headline\":\"Stream only\",\"links\":{\"source\":{\"HLS\":{\"href\":\"https://video.invalid/6.m3u8\"}}}},"
            + "{\"id\":7,\"headline\":\"Plain http\",\"links\":{\"source\":{\"href\":\"http://video.invalid/7.mp4\"}}}"
            + "]}";

    @Test public void parseKeepsPlayableClipsHighlightsFirst() throws Exception {
        List<Highlights.Clip> clips = Highlights.parse(new JSONObject(SUMMARY), NOW);
        assertEquals(3, clips.size());
        assertEquals("3", clips.get(0).id);
        assertEquals("https://video.invalid/3.mp4", clips.get(0).url);
        assertEquals(552, clips.get(0).seconds);
        assertEquals("2", clips.get(1).id);
        assertEquals("the HD mp4 before the rest", "https://video.invalid/2-hd.mp4", clips.get(1).url);
        assertEquals("1", clips.get(2).id);
        assertEquals("https://pic.invalid/1.jpg", clips.get(2).still);
    }

    @Test public void emptyAndMissingSummariesGiveNoClips() throws Exception {
        assertTrue(Highlights.parse(null, NOW).isEmpty());
        assertTrue(Highlights.parse(new JSONObject("{}"), NOW).isEmpty());
        assertTrue(Highlights.parse(new JSONObject("{\"videos\":[]}"), NOW).isEmpty());
        assertTrue(Highlights.matches(Collections.singletonList(game("1", "eng.1", 0)), new HashMap<>()).isEmpty());
        assertNull(new Highlights.Match(game("1", "eng.1", 0), null).first());
    }

    @Test public void lengthsAndMinutes() {
        assertEquals("0:44", Highlights.length(44));
        assertEquals("9:12", Highlights.length(552));
        assertEquals("1:02:05", Highlights.length(3725));
        assertEquals("", Highlights.length(0));
        assertEquals("10 min", Highlights.minutes(552));
        assertEquals("", Highlights.minutes(0));
    }

    @Test public void starredClubThenWatchedGameThenLeagueOrder() {
        Game other = game("10", "eng.1", 100);
        Game watched = game("11", "esp.1", 200);
        watched.homeName = "Harbourside";
        watched.awayName = "Millbrook";
        Game starred = game("12", "ita.1", 50);
        starred.awayId = "999";
        Game notOver = game("13", "eng.1", 300);
        notOver.state = Game.LIVE;
        Game twice = game("10", "uefa.champions", 100);
        List<Game> out = Highlights.rank(Arrays.asList(other, watched, starred, notOver, twice), Collections.singleton("999"),
                Collections.singletonList("LaLiga: Harbourside v Millbrook"), 8);
        assertEquals(3, out.size());
        assertEquals("12", out.get(0).id);
        assertEquals("11", out.get(1).id);
        assertEquals("10", out.get(2).id);
        assertEquals(2, Highlights.rank(Arrays.asList(other, watched, starred), null, null, 2).size());
    }

    @Test public void onlyGamesWithClipsBecomeMatches() {
        Game a = game("1", "eng.1", 0), b = game("2", "eng.1", 0);
        b.home = "Harbourside";
        b.awayName = "Millbrook";
        Map<String, List<Highlights.Clip>> clips = new HashMap<>();
        clips.put("1", new ArrayList<>());
        clips.put("2", Collections.singletonList(new Highlights.Clip("9", "Highlights", "", "https://video.invalid/9.mp4", "", 60)));
        List<Highlights.Match> m = Highlights.matches(Arrays.asList(a, b), clips);
        assertEquals(1, m.size());
        assertEquals("Harbourside 2–1 Millbrook", m.get(0).line());
        assertEquals("9", m.get(0).first().id);
    }

    @Test public void newForThreeHoursAfterTheGame() {
        Game g = game("1", "eng.1", NOW - 3 * 3600_000L);
        assertTrue(Highlights.fresh(g, NOW));
        assertFalse(Highlights.fresh(g, NOW + 4 * 3600_000L));
    }

    private static Game game(String id, String slug, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.slug = slug;
        g.state = Game.POST;
        g.kickoff = kickoff;
        g.homeId = "h" + id;
        g.awayId = "a" + id;
        g.home = "North " + id;
        g.away = "South " + id;
        g.homeScore = 2;
        g.awayScore = 1;
        return g;
    }
}
