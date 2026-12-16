package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The highlights found in official channels' public feeds (ClipFeeds): a feed read (made-up feeds, made-up clubs: Whitebrook
 * v Riverside), the titles that are highlights (no Shorts, extended games, press conferences, live streams, women's or
 * youth games), and the pick: the two clubs' meetings first, then their own recent games, then the competition's
 * matchweek, newest first in each, none played today.
 */
public class ClipFeedsTest {
    private static final long DAY = 86_400_000L;
    private static final long NOW = Instant.parse("2026-12-16T12:00:00Z").toEpochMilli();
    /** The competition's channel (one of the table's, so its clips start past its ident) and two clubs' (made up). */
    private static final String COMP = ClipFeeds.CHANNELS.get("pl"), WHITE = "UCwhitebrookAAAAAAAAAAAA", RIVER = "UCriversideBBBBBBBBBBBBB";

    private static String entry(String id, String title, String channel, String name, String published, boolean shortsLink) {
        return "<entry><id>yt:video:" + id + "</id><yt:videoId>" + id + "</yt:videoId><yt:channelId>" + channel
                + "</yt:channelId><title>" + title + "</title><link rel=\"alternate\" href=\"https://www.youtube.com/"
                + (shortsLink ? "shorts/" + id : "watch?v=" + id) + "\"/><author><name>" + name + "</name><uri>x</uri></author>"
                + "<published>" + published + "</published><updated>" + published + "</updated>"
                + "<media:group><media:title>" + title + "</media:title></media:group></entry>";
    }

    private static String feed(String channel, String name, String... entries) {
        StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><feed xmlns:yt=\"http://www.youtube.com/xml/schemas/2015\""
                + " xmlns:media=\"http://search.yahoo.com/mrss/\" xmlns=\"http://www.w3.org/2005/Atom\"><link rel=\"self\" href=\"x\"/>"
                + "<id>yt:channel:" + channel + "</id><yt:channelId>" + channel + "</yt:channelId><title>" + name + "</title>"
                + "<author><name>" + name + "</name><uri>x</uri></author><published>2015-01-01T00:00:00+00:00</published>");
        for (String e : entries) b.append(e);
        return b.append("</feed>").toString();
    }

    private static String ago(long days) {
        return Instant.ofEpochMilli(NOW - days * DAY).toString().replace("Z", "+00:00");
    }

    @Test public void aFeedRead() {
        String xml = feed(WHITE, "Whitebrook FC", entry("aaaaaaaaaa1", "Whitebrook 2-1 Riverside | Highlights &amp; all goals", WHITE,
                "Whitebrook FC", ago(3), false), entry("aaaaaaaaaa2", "What a strike! #shorts", WHITE, "Whitebrook FC", ago(1), true),
                entry("bad", "No id", WHITE, "Whitebrook FC", ago(1), false));
        assertEquals("Whitebrook FC", ClipFeeds.feedTitle(xml));
        List<ClipFeeds.Entry> e = ClipFeeds.parse(xml);
        assertEquals("the one without an 11-letter id left out", 2, e.size());
        assertEquals("aaaaaaaaaa1", e.get(0).id);
        assertEquals("Whitebrook 2-1 Riverside | Highlights & all goals", e.get(0).title);
        assertEquals(WHITE, e.get(0).channelId);
        assertEquals("Whitebrook FC", e.get(0).channel);
        assertEquals(NOW - 3 * DAY, e.get(0).published);
        assertFalse(e.get(0).isShort);
        assertTrue("a Short by its link", e.get(1).isShort);
        assertTrue(ClipFeeds.parse("").isEmpty());
        assertTrue(ClipFeeds.parse("<html>not a feed</html>").isEmpty());
        assertEquals("https://www.youtube.com/feeds/videos.xml?channel_id=" + WHITE, ClipFeeds.feedUrl(WHITE));
    }

    @Test public void whatIsAHighlight() {
        assertTrue(ClipFeeds.highlight("Whitebrook 2-1 Riverside | Premier League Highlights"));
        assertTrue(ClipFeeds.highlight("HIGHLIGHTS: Riverside 0-0 Whitebrook"));
        assertTrue(ClipFeeds.highlight("Resumen de Whitebrook vs Riverside (2-1)"));
        assertTrue(ClipFeeds.highlight("Whitebrook-Riverside 2-1 | Gol e Highlights | Sintesi"));
        assertTrue(ClipFeeds.highlight("Whitebrook - Riverside | Zusammenfassung"));
        assertFalse("extended", ClipFeeds.highlight("EXTENDED HIGHLIGHTS | Whitebrook 2-1 Riverside"));
        assertFalse("the whole game", ClipFeeds.highlight("Full Match: Whitebrook v Riverside highlights"));
        assertFalse("a press conference", ClipFeeds.highlight("Press conference and highlights | Whitebrook"));
        assertFalse("a Short", ClipFeeds.highlight("Highlights #shorts"));
        // short highlights are what a break wants (a Short is told by its link or #shorts)
        assertTrue(ClipFeeds.highlight("Whitebrook v Riverside | Short Highlights"));
        assertFalse("a live stream", ClipFeeds.highlight("🔴 LIVE: Whitebrook v Riverside highlights show"));
        assertFalse("a watchalong", ClipFeeds.highlight("Whitebrook v Riverside watchalong & highlights"));
        assertFalse("women's", ClipFeeds.highlight("Whitebrook Women 3-0 Riverside Women | Highlights"));
        assertFalse("youth", ClipFeeds.highlight("U21 Highlights | Whitebrook 1-1 Riverside"));
        assertFalse("academy", ClipFeeds.highlight("Academy highlights: Whitebrook U18s"));
        assertFalse("nothing to say it is", ClipFeeds.highlight("Whitebrook 2-1 Riverside"));
        assertFalse(ClipFeeds.highlight(null));
    }

    @Test public void clubsNamedAsTitlesNameThem() {
        List<String> white = ClipFeeds.names("Whitebrook Rovers FC", "Whitebrook");
        assertTrue(ClipFeeds.names("Whitebrook 2-1 Riverside | Highlights", white));
        assertFalse("a generic word alone names nobody", ClipFeeds.names("Rovers fans react", white));
        List<String> utd = ClipFeeds.names("Manchester United", "Man United");
        assertTrue(ClipFeeds.names("Man Utd 3-1 Whitebrook | Highlights", utd));
        assertFalse(ClipFeeds.names("Man City 3-1 Whitebrook | Highlights", utd));
        List<String> milan = ClipFeeds.names("AC Milan", "Milan");
        assertFalse("Inter Milan isn't AC Milan", ClipFeeds.names("Inter Milan 2-0 Whitebrook | Highlights", milan));
        assertTrue(ClipFeeds.names("Milan 2-0 Whitebrook | Highlights", milan));
        assertEquals("whitebrook rovers", ClipFeeds.plain("Whitebrook  Rovers!"));
        assertEquals("atletico", ClipFeeds.plain("Atlético"));
    }

    private static ClipFeeds.Fixture fixture() {
        ClipFeeds.Fixture f = new ClipFeeds.Fixture(ClipFeeds.names("Whitebrook FC", "Whitebrook"),
                ClipFeeds.names("Riverside Athletic", "Riverside"));
        f.homeRecent.add(ClipFeeds.names("Northgate Town"));
        f.awayRecent.add(ClipFeeds.names("Harbour Albion"));
        return f;
    }

    @Test public void thePickTheirMeetingsFirstThenTheirGamesThenTheMatchweek() {
        List<ClipFeeds.Entry> all = new ArrayList<>();
        // the competition's channel: this matchweek's other game, an old one, the two clubs' meeting last season, a Short
        all.add(new ClipFeeds.Entry("cccccccccc1", "Eastfield 1-1 Westmoor | Highlights", COMP, "League", NOW - 2 * DAY, false));
        all.add(new ClipFeeds.Entry("cccccccccc2", "Eastfield 0-3 Kingsmead | Highlights", COMP, "League", NOW - 20 * DAY, false));
        all.add(new ClipFeeds.Entry("cccccccccc3", "Whitebrook 1-2 Riverside | Highlights", COMP, "League", NOW - 200 * DAY, false));
        all.add(new ClipFeeds.Entry("cccccccccc4", "Riverside goal! #shorts", COMP, "League", NOW - DAY, true));
        // the clubs' channels: their last games, an extended one, a press conference, a women's game
        all.add(new ClipFeeds.Entry("wwwwwwwwww1", "Whitebrook 4-0 Northgate | Highlights", WHITE, "Whitebrook FC", NOW - 5 * DAY, false));
        all.add(new ClipFeeds.Entry("wwwwwwwwww2", "EXTENDED Highlights | Whitebrook 4-0 Northgate", WHITE, "Whitebrook FC", NOW - 5 * DAY, false));
        all.add(new ClipFeeds.Entry("wwwwwwwwww3", "Press conference | Whitebrook", WHITE, "Whitebrook FC", NOW - DAY, false));
        all.add(new ClipFeeds.Entry("wwwwwwwwww4", "Whitebrook Women 2-0 Northgate Women | Highlights", WHITE, "Whitebrook FC", NOW - 4 * DAY, false));
        all.add(new ClipFeeds.Entry("rrrrrrrrrr1", "Harbour 1-2 Riverside | Highlights", RIVER, "Riverside", NOW - 3 * DAY, false));
        // a title naming a club with someone it hasn't played lately (a friendly, a cup tie elsewhere): left out
        all.add(new ClipFeeds.Entry("rrrrrrrrrr2", "Riverside 5-0 Lakeside | Highlights", RIVER, "Riverside", NOW - 6 * DAY, false));
        // the same video in two feeds: once
        all.add(new ClipFeeds.Entry("rrrrrrrrrr1", "Harbour 1-2 Riverside | Highlights", COMP, "League", NOW - 3 * DAY, false));
        List<ClipFeeds.Clip> picked = ClipFeeds.pick(all, fixture(), Collections.emptySet(), NOW, 8);
        List<String> ids = new ArrayList<>();
        for (ClipFeeds.Clip c : picked) ids.add(c.id);
        assertEquals(java.util.Arrays.asList("cccccccccc3", "rrrrrrrrrr1", "wwwwwwwwww1", "cccccccccc1"), ids);
        assertEquals(ClipFeeds.MEETING, picked.get(0).rank);
        assertEquals(ClipFeeds.RECENT, picked.get(1).rank);
        assertEquals(ClipFeeds.MATCHWEEK, picked.get(3).rank);
        // a competition's clip starts past its ident, a club's past its opening
        assertEquals(ClipFeeds.COMP_START, picked.get(0).start);
        assertEquals(ClipFeeds.CLUB_START, picked.get(2).start);
        // none played today, and never more than asked
        Set<String> played = new HashSet<>(Collections.singletonList("cccccccccc3"));
        assertEquals("rrrrrrrrrr1", ClipFeeds.pick(all, fixture(), played, NOW, 8).get(0).id);
        assertEquals(2, ClipFeeds.pick(all, fixture(), Collections.emptySet(), NOW, 2).size());
        assertTrue(ClipFeeds.pick(null, fixture(), null, NOW, 8).isEmpty());
        assertTrue(picked.get(0).toString().contains("their meeting"));
    }

    @Test public void theChannelsReadForAFixture() {
        List<String> ch = ClipFeeds.channelsFor("pl", "359", "360");
        assertEquals(3, ch.size());
        assertEquals(ClipFeeds.CHANNELS.get("pl"), ch.get(0));
        assertEquals(ClipFeeds.CLUBS.get("359"), ch.get(1));
        assertEquals(ClipFeeds.CLUBS.get("360"), ch.get(2));
        assertTrue(ClipFeeds.competitionChannel(ch.get(0)));
        assertFalse(ClipFeeds.competitionChannel(ch.get(1)));
        // the three European competitions share UEFA's; a club with no verified channel, and a competition with none
        assertEquals(ClipFeeds.CHANNELS.get("ucl"), ClipFeeds.CHANNELS.get("uecl"));
        assertEquals(Collections.singletonList(ClipFeeds.CHANNELS.get("seriea")), ClipFeeds.channelsFor("seriea", "118", null));
        assertTrue(ClipFeeds.channelsFor(null, null, null).isEmpty());
        // every id is a channel's form, each club's once
        for (String id : ClipFeeds.CHANNELS.values()) assertTrue(id, id.matches("UC[A-Za-z0-9_-]{22}"));
        for (String id : ClipFeeds.CLUBS.values()) assertTrue(id, id.matches("UC[A-Za-z0-9_-]{22}"));
        assertEquals(ClipFeeds.CLUBS.size(), new HashSet<>(ClipFeeds.CLUBS.values()).size());
    }

    @Test public void onlyAVideosOwnIdIsPlayed() {
        assertTrue(ClipFeeds.validId("aB3_-9zZ0xY"));
        assertFalse(ClipFeeds.validId("aB3_-9zZ0x"));
        assertFalse(ClipFeeds.validId("aB3_-9zZ0xY'"));
        assertFalse(ClipFeeds.validId("javascript:"));
        assertFalse(ClipFeeds.validId(null));
    }
}
