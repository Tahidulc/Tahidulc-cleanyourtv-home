package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The score ticker's games (TickerFeed) and the Up next card's (UpNext), from what has been read already: scoreboards
 * kept in memory and nothing more (a stale one left out), a live game's minute carried on between reads, the next game
 * after the board's, followed clubs' games live now. Made-up clubs.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TickerFeedTest {
    @After public void forget() {
        TickerFeed.forget();
    }

    static String event(String id, String state, String detail, String home, String away, int hs, int as, String date) {
        return "{\"id\":\"" + id + "\",\"date\":\"" + date + "\",\"competitions\":[{\"status\":{\"period\":1,\"displayClock\":\"" + detail
                + "\",\"type\":{\"state\":\"" + state + "\",\"name\":\"STATUS_IN_PROGRESS\",\"shortDetail\":\"" + detail + "\"}},"
                + "\"competitors\":[{\"homeAway\":\"home\",\"score\":\"" + hs + "\",\"team\":{\"id\":\"" + id + "1\",\"abbreviation\":\"" + home
                + "\",\"shortDisplayName\":\"" + home + "\",\"color\":\"e3263d\"}},{\"homeAway\":\"away\",\"score\":\"" + as
                + "\",\"team\":{\"id\":\"" + id + "2\",\"abbreviation\":\"" + away + "\",\"shortDisplayName\":\"" + away + "\",\"color\":\"1d4ed8\"}}]}]}";
    }

    @Test public void theGamesAreThoseAlreadyReadNeverOldOnes() {
        long now = System.currentTimeMillis();
        LocalDate today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate();
        String date = Instant.ofEpochMilli(now - 40 * 60_000L).toString();
        String slug = Espn.LEAGUES[0][0];
        Espn.keep(Espn.scoreboardUrl(slug, today), "{\"events\":[" + event("901", "in", "34'", "NOR", "MIL", 1, 0, date) + "]}", now - 60_000L);
        List<TickerFeed.Read> got = TickerFeed.kept(now);
        boolean found = false;
        for (TickerFeed.Read r : got) {
            if (!"901".equals(r.game.id)) continue;
            found = true;
            assertEquals(Game.LIVE, r.game.state);
            assertEquals(1, r.game.homeScore);
            assertEquals(now - 60_000L, r.at);
        }
        assertTrue(found);
        // read longer ago than STALE_MS: not shown
        Espn.keep(Espn.scoreboardUrl(slug, today), "{\"events\":[" + event("901", "in", "34'", "NOR", "MIL", 1, 0, date) + "]}",
                now - TickerFeed.STALE_MS - 1);
        for (TickerFeed.Read r : TickerFeed.kept(now)) assertTrue(!"901".equals(r.game.id));
    }

    @Test public void aLiveMinuteCountsOnToTheHalfsEnd() {
        assertEquals("37'", TickerFeed.minuteNow("34'", 1, 3 * 60_000L + 5_000L));
        assertEquals("45'", TickerFeed.minuteNow("44'", 1, 10 * 60_000L));
        assertEquals("90'", TickerFeed.minuteNow("80'", 2, 30 * 60_000L));
        assertEquals("45'+2'", TickerFeed.minuteNow("45'+2'", 1, 60_000L));
        assertEquals("HT", TickerFeed.minuteNow("HT", 1, 60_000L));
    }

    private static Game game(String id, int state, long kickoff, String homeId, String awayId) {
        Game g = new Game();
        g.id = id;
        g.state = state;
        g.kickoff = kickoff;
        g.homeId = homeId;
        g.awayId = awayId;
        return g;
    }

    @Test public void theGamesThatCouldBeNextAreTheSoonestNotStarted() {
        long now = 1_000_000_000L;
        List<Game> all = Arrays.asList(game("board", Game.PRE, now + 60_000L, "a", "b"), game("late", Game.PRE, now + 3 * 3_600_000L, "c", "d"),
                game("soon", Game.PRE, now + 15 * 60_000L, "e", "f"), game("live", Game.LIVE, now - 60_000L, "g", "h"),
                game("far", Game.PRE, now + 9 * 3_600_000L, "i", "j"));
        List<String> ids = new ArrayList<>();
        for (Game g : UpNext.upcoming(all, "board", now, 4 * 3_600_000L)) ids.add(g.id);
        assertEquals(Arrays.asList("soon", "late"), ids);
    }

    @Test public void followedGamesLiveNowAreTheClubsFollowedLatestFirst() {
        Game a = game("a", Game.LIVE, 1_000L, "7", "8"), b = game("b", Game.LIVE, 2_000L, "9", "7"), ht = game("ht", Game.LIVE, 3_000L, "7", "5");
        ht.halftime = true;
        Game other = game("o", Game.LIVE, 4_000L, "1", "2"), board = game("board", Game.LIVE, 5_000L, "7", "3");
        List<Game> got = UpNext.followedLive(Arrays.asList(a, b, ht, other, board), Arrays.asList("7"), "board");
        assertEquals(2, got.size());
        assertEquals("b", got.get(0).id);
        assertEquals("a", got.get(1).id);
        assertTrue(UpNext.followedLive(Arrays.asList(a, b), new ArrayList<>(), "board").isEmpty());
    }
}
