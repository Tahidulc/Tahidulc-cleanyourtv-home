package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.OtherSports;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

/**
 * The sports ticked under More sports as the TV's Sports page reads them: a game as one of the hub's items (in a Game's
 * shape for the channels), a ticked competition as one more of today's feeds, read once and kept, nothing when none is
 * ticked.
 */
public class MoreFeedsTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @After public void after() {
        MoreFeeds.use((File) null, null);
        OtherSports.getter = url -> {
            throw new IOException("no network in tests");
        };
        OtherSports.clock = System::currentTimeMillis;
        OtherSports.forget();
        TodayFeed.zone = null;
        TodayFeed.clock = System::currentTimeMillis;
    }

    private static OtherSports.Fixture fixture() {
        OtherSports.Fixture f = new OtherSports.Fixture();
        f.id = "77";
        f.entry = "rugby.prem";
        f.comp = "Premiership";
        f.compLogo = "https://x.example/prem.png";
        f.home = "Northbridge Rugby";
        f.homeShort = "Northbridge";
        f.away = "Southgate Saints";
        f.awayShort = "Southgate";
        f.homeLogo = "https://x.example/n.png";
        f.awayLogo = "https://x.example/s.png";
        f.homeColour = "c8102e";
        f.awayColour = "14285a";
        f.homeScore = "24";
        f.awayScore = "37";
        f.state = "post";
        f.detail = "FT";
        f.venue = "Mill Lane";
        f.note = "Round 9";
        f.start = 1_797_692_400_000L;
        f.awayWin = true;
        return f;
    }

    @Test public void aTickedSportsGameIsOneOfTheHubsItems() {
        SportsData.Item it = MoreFeeds.item(fixture());
        assertEquals("its entry is its kind", "rugby.prem", it.kind);
        assertEquals("rugby.prem:77", it.key);
        assertEquals("Northbridge", it.home);
        assertEquals("Southgate", it.away);
        assertEquals("Premiership", it.comp);
        assertEquals("https://x.example/prem.png", it.compLogo);
        assertEquals("24\u201337", it.score);
        assertEquals("FT", it.status);
        assertTrue(it.over);
        assertFalse(it.live);
        assertEquals("only cricket's line is shown", "", it.note);
        // in a Game's shape, so the playlist's channels for it are found as for a football game
        assertNotNull(it.game);
        assertEquals("rugby.prem:77", it.game.id);
        assertEquals("Northbridge Rugby", it.game.homeFull);
        assertEquals("Southgate Saints", it.game.awayFull);
        assertEquals(Game.POST, it.game.state);
        assertEquals("c8102e", it.game.homeColor);
        assertEquals("Mill Lane", it.game.venue);
        assertEquals(1_797_692_400_000L, it.game.kickoff);
        // the page for a game without live stats reads its score from the match
        assertNotNull(it.match);
        assertEquals("37", it.match.awayScore);
        assertTrue(it.match.awayWin);
    }

    @Test public void aGameStillToComeHasNoScoreAndCricketKeepsItsLine() {
        OtherSports.Fixture f = fixture();
        f.state = "pre";
        f.homeScore = f.awayScore = f.detail = "";
        SportsData.Item it = MoreFeeds.item(f);
        assertEquals("", it.score);
        assertFalse(it.over);
        assertEquals(Game.PRE, it.game.state);
        OtherSports.Fixture c = fixture();
        c.entry = "cricket";
        c.comp = "Big Bash League";
        c.homeShort = "PS";
        c.awayShort = "HH";
        c.home = "Perth Scorchers";
        c.away = "Hobart Hurricanes";
        c.homeScore = "158/4";
        c.awayScore = "156/8";
        c.detail = "Result";
        c.note = "Scorchers won by 6 wickets";
        SportsData.Item ci = MoreFeeds.item(c);
        assertEquals("a side's three letters are not its name", "Perth Scorchers", ci.home);
        assertEquals("158/4\u2013156/8", ci.score);
        assertEquals("Scorchers won by 6 wickets", ci.note);
        assertEquals("Big Bash League", ci.comp);
    }

    @Test public void aTickedCompetitionIsOneMoreOfTodaysFeeds() throws Exception {
        assertTrue("nothing ticked: no feed beside the page's own", MoreFeeds.feeds().isEmpty());
        assertTrue(MoreFeeds.tables().isEmpty());
        File dir = tmp.newFolder("cache");
        ZoneId london = ZoneId.of("Europe/London");
        TodayFeed.zone = london;
        long now = 1_797_700_000_000L;
        TodayFeed.clock = () -> now;
        OtherSports.clock = () -> now;
        MoreFeeds.use(dir, Arrays.asList(OtherSports.of("rugby.prem"), OtherSports.of("tennis.atp"), OtherSports.of("cricket")));
        assertEquals("a feed for each ticked one that lists games", Arrays.asList("x:rugby.prem", "x:cricket"), MoreFeeds.feeds());
        assertEquals("and those with a table for Tables' list", 2, MoreFeeds.tables().size());
        int[] asked = {0};
        OtherSports.getter = url -> {
            asked[0]++;
            assertTrue(url, url.endsWith("/rugby/267979/scoreboard?dates=20261219"));
            return "{\"events\":[{\"id\":\"5\",\"date\":\"2026-12-19T17:30Z\",\"competitions\":[{\"status\":{\"type\":{\"state\":\"in\",\"shortDetail\":\"67'\"}},"
                    + "\"competitors\":[{\"homeAway\":\"home\",\"score\":\"10\",\"team\":{\"id\":\"1\",\"displayName\":\"Eastfield\",\"shortDisplayName\":\"Eastfield\"}},"
                    + "{\"homeAway\":\"away\",\"score\":\"7\",\"team\":{\"id\":\"2\",\"displayName\":\"Westbury\",\"shortDisplayName\":\"Westbury\"}}]}]}]}";
        };
        List<SportsData.Item> got = SportsData.more("x:rugby.prem");
        assertEquals(1, got.size());
        assertEquals("rugby.prem:5", got.get(0).key);
        assertTrue(got.get(0).live);
        assertEquals("10\u20137", got.get(0).score);
        assertEquals("67'", got.get(0).status);
        assertEquals(1, asked[0]);
        // read again at once: as kept (a live game is asked again after a minute, not sooner)
        assertEquals(1, SportsData.more("x:rugby.prem").size());
        assertEquals(1, asked[0]);
        // the page's first look after a restart: from the file
        OtherSports.forget();
        OtherSports.getter = url -> {
            throw new IOException("down");
        };
        assertEquals("rugby.prem:5", MoreFeeds.keptToday("rugby.prem").get(0).key);
        assertTrue("a key that is no entry gives nothing", SportsData.more("x:darts").isEmpty());
    }
}
