package com.gathin.tvhomephone.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.gathin.tvhomephone.live.BreakingNews.Story;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** The new Home's choices: what leads the spotlight, what Recommended shows, the pills, the score, the lines. */
public class NewHomeTest {
    private static Pick pick(int id, boolean tv, String title, String backdrop) {
        Pick p = new Pick();
        p.id = id;
        p.tv = tv;
        p.title = title;
        p.backdrop = backdrop;
        return p;
    }

    private static Feed.Result feed() {
        Feed.Result r = new Feed.Result();
        r.films = new Feed.Row();
        r.shows = new Feed.Row();
        r.films.picks.add(pick(1, false, "A", "a.jpg"));
        r.films.picks.add(pick(2, false, "B", null));
        r.films.picks.add(pick(3, false, "C", "c.jpg"));
        r.shows.picks.add(pick(1, true, "S1", "s1.jpg"));
        r.shows.picks.add(pick(2, true, "S2", null));
        r.hero.add(r.shows.picks.get(0));
        return r;
    }

    @Test public void theSpotlightLeadsWithTheHeroThenPicksWithABackdrop() {
        List<Pick> s = NewHomeScreen.spotlight(feed(), 6);
        assertEquals(3, s.size());
        assertEquals("S1", s.get(0).title);
        assertEquals("A", s.get(1).title);
        assertEquals("C", s.get(2).title);
        assertEquals(2, NewHomeScreen.spotlight(feed(), 2).size());
        assertTrue(NewHomeScreen.spotlight(null, 6).isEmpty());
    }

    @Test public void recommendedTakesFilmsAndTvByTurnsLessTheSpotlight() {
        Feed.Result r = feed();
        List<Pick> rec = NewHomeScreen.recommended(r, NewHomeScreen.spotlight(r, 6));
        assertEquals(Arrays.asList("B", "S2"), Arrays.asList(rec.get(0).title, rec.get(1).title));
        assertEquals(2, rec.size());
        // Everything in the spotlight: all of them, rather than an empty row.
        Feed.Result one = new Feed.Result();
        one.films = new Feed.Row();
        one.films.picks.add(pick(9, false, "Only", "o.jpg"));
        assertEquals(1, NewHomeScreen.recommended(one, NewHomeScreen.spotlight(one, 6)).size());
    }

    @Test public void pillsSayOnlyWhatIsKnown() {
        Pick p = pick(1, false, "A", null);
        assertTrue(NewHomeScreen.pills(p).isEmpty());
        p.cert = "15";
        p.quality = 4; // UHD
        assertEquals(Arrays.asList("15", "4K"), NewHomeScreen.pills(p));
        p.quality = 3 | 5 << 3 | 1 << 6; // 1080p, Dolby Vision, Atmos
        assertEquals(Arrays.asList("15", "HD", "DV", "ATMOS"), NewHomeScreen.pills(p));
    }

    @Test public void theRingIsTmdbsScoreAsAPercentage() {
        Pick p = pick(1, false, "A", null);
        assertEquals(-1, NewHomeScreen.score(p));
        p.vote = 7.84;
        assertEquals(78, NewHomeScreen.score(p));
        assertEquals(Graphite.GOOD, Graphite.ringColour(78));
        assertEquals(Graphite.FAIR, Graphite.ringColour(55));
        assertEquals(Graphite.POOR, Graphite.ringColour(40));
    }

    @Test public void theLinesReadAsTheCardsShowThem() {
        Pick p = pick(1, false, "A", null);
        p.genre = "Thriller";
        p.year = "2024";
        p.length = "2h 10m";
        assertEquals("Thriller  ·  2024  ·  2h 10m", NewHomeScreen.genreLine(p));
        assertEquals("32m left", NewHomeScreen.timeLeft("S2 E4  ·  32m left"));
        assertEquals("1h 05m left", NewHomeScreen.timeLeft("1h 05m left"));
        assertEquals("Next: S1 E7", NewHomeScreen.timeLeft("Next: S1 E7"));
        assertEquals("", NewHomeScreen.timeLeft(null));
    }

    @Test public void liveNowsTimesAndProgress() {
        assertEquals(0.5f, LiveNow.progress(1000, 3000, 2000), 0.001f);
        assertEquals(1f, LiveNow.progress(1000, 3000, 9000), 0.001f);
        assertEquals(-1f, LiveNow.progress(3000, 3000, 3000), 0.001f);
        assertEquals("21:45", LiveNow.clock(21, 45, true));
        assertEquals("09:05", LiveNow.clock(9, 5, true));
        assertEquals("9.45pm", LiveNow.clock(21, 45, false));
        assertEquals("12.00am", LiveNow.clock(0, 0, false));
        assertEquals("", LiveNow.nextLine(0, " ", true));
        assertTrue(LiveNow.nextLine(0, "News", true).startsWith("Next "));
        assertTrue(LiveNow.nextLine(0, "News", true).endsWith("  News"));
    }

    @Test public void theHeadlinesComeByTurns() {
        Headlines.Read r = new Headlines.Read();
        r.feeds.add(Arrays.asList(new Story("n1", "", "https://x/1", 0, ""), new Story("n2", "", "https://x/2", 0, "")));
        r.feeds.add(Arrays.asList(new Story("s1", "", "https://x/3", 0, "")));
        List<Object[]> s = NewHomeScreen.stories(r, 10);
        assertEquals(3, s.size());
        assertEquals("BBC News", s.get(0)[1]);
        assertEquals("BBC Sport", s.get(1)[1]);
        assertEquals("n2", ((Story) s.get(2)[0]).title);
        assertEquals(2, NewHomeScreen.stories(r, 2).size());
        assertTrue(NewHomeScreen.stories(null, 5).isEmpty());
    }

    @Test public void continueWatchingSaysTheTimeLeftInPlainWords() {
        assertEquals("2hrs 29mins", NewHomeScreen.plainLeft("2h 29m left"));
        assertEquals("1hr 5mins", NewHomeScreen.plainLeft("1h 05m left"));
        assertEquals("1hr", NewHomeScreen.plainLeft("1h 00m left"));
        assertEquals("48mins", NewHomeScreen.plainLeft("48m left"));
        assertEquals("1min", NewHomeScreen.plainLeft("1m left"));
        assertEquals("S2 E4  ·  32mins", NewHomeScreen.plainLeft("S2 E4 · 32m left"));
        assertEquals("Next: S1 E7", NewHomeScreen.plainLeft("Next: S1 E7"));
        assertEquals("", NewHomeScreen.plainLeft(null));
    }

    @Test public void anUnknownStyleIsTheCover() {
        assertEquals(HomeStyle.COVER, HomeStyle.clamp(7));
        assertEquals(HomeStyle.CLASSIC, HomeStyle.clamp(HomeStyle.CLASSIC));
        assertEquals(HomeStyle.NEW, HomeStyle.clamp(HomeStyle.NEW));
    }
}
