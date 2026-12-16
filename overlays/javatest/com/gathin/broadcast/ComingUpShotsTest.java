package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;

/**
 * The Coming up posters' match photos (ComingUpShots): the photo's whole size from ESPN's address, the season it was
 * taken in, and the words that say whose photo it is: the player named first as one of his club's ("NAME of CLUB …" or
 * "CLUB's … NAME …", accents aside); another player named first, another club or last season's photo turned down.
 * Plain JVM, no network.
 */
public class ComingUpShotsTest {
    private static long day(int y, int m, int d) {
        return LocalDate.of(y, m, d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    private static final long NOW = day(2026, 12, 16) + 12 * 3_600_000L;

    // ---- the photo's whole size --------------------------------------------------------------------------------------

    @Test public void theWholePhotoIsTheAddressWithoutItsSize() {
        assertEquals("https://a.espncdn.com/photo/2026/1213/r1759429.jpg",
                ComingUpShots.original("https://a.espncdn.com/photo/2026/1213/r1759429_1296x729_16-9.jpg"));
        assertEquals("https://a.espncdn.com/photo/2026/1214/r1759784.jpg",
                ComingUpShots.original("https://a.espncdn.com/photo/2026/1214/r1759784_1296x729_16-9.jpg"));
        // a size with no shape, a version ("_2") kept, its own kind of file kept
        assertEquals("https://a.espncdn.com/photo/2026/1120/r1742512_2.jpg",
                ComingUpShots.original("https://a.espncdn.com/photo/2026/1120/r1742512_2_1296x729_16-9.jpg"));
        assertEquals("https://a.espncdn.com/photo/2026/1101/r1739598.png",
                ComingUpShots.original("https://a.espncdn.com/photo/2026/1101/r1739598_1296x864_3-2.png"));
        assertEquals("https://a.espncdn.com/photo/2026/1213/r1759429.jpg",
                ComingUpShots.original("https://a.espncdn.com/photo/2026/1213/r1759429_576x324.jpg"));
        // already whole: as it is
        assertEquals("https://a.espncdn.com/photo/2026/1213/r1759429.jpg",
                ComingUpShots.original("https://a.espncdn.com/photo/2026/1213/r1759429.jpg"));
    }

    @Test public void anythingElseHasNoWholePhoto() {
        assertEquals("", ComingUpShots.original(null));
        assertEquals("", ComingUpShots.original(""));
        // a video's still, a combiner's picture, another site's
        assertEquals("", ComingUpShots.original("https://a.espncdn.com/media/motion/2026/1213/dm_261213_goal/dm_261213_goal.jpg"));
        assertEquals("", ComingUpShots.original("https://a.espncdn.com/combiner/i?img=/photo/2026/1213/r1759429_1296x729_16-9.jpg"));
        assertEquals("", ComingUpShots.original("https://example.com/photo/2026/1213/r1759429_1296x729_16-9.jpg"));
    }

    @Test public void thePhotosDayIsInItsAddress() {
        assertEquals(day(2026, 12, 13), ComingUpShots.photoDay("https://a.espncdn.com/photo/2026/1213/r1759429.jpg"));
        assertEquals(0L, ComingUpShots.photoDay("https://a.espncdn.com/i/headshots/soccer/players/full/1.png"));
    }

    // ---- this season -------------------------------------------------------------------------------------------------

    @Test public void theSeasonStartsOnTheFirstOfJuly() {
        assertEquals(day(2026, 7, 1), ComingUpShots.seasonStart(NOW));
        assertEquals(day(2026, 7, 1), ComingUpShots.seasonStart(day(2027, 3, 10)));
        assertEquals(day(2027, 7, 1), ComingUpShots.seasonStart(day(2027, 7, 1)));
    }

    @Test public void lastSeasonsPhotoIsTurnedDown() {
        assertTrue(ComingUpShots.thisSeason(day(2026, 12, 13), NOW));
        assertTrue(ComingUpShots.thisSeason(day(2026, 7, 1), NOW));
        assertFalse(ComingUpShots.thisSeason(day(2026, 6, 30), NOW));
        assertFalse(ComingUpShots.thisSeason(day(2026, 5, 24), NOW));
        assertFalse(ComingUpShots.thisSeason(0L, NOW));
        // not one said to be from days ahead
        assertFalse(ComingUpShots.thisSeason(day(2026, 12, 25), NOW));
    }

    // ---- whose photo -------------------------------------------------------------------------------------------------

    @Test public void theNameFirstAsOneOfHisClubs() {
        assertTrue(ComingUpShots.namesFirst(
                "Martin Odegaard of Arsenal celebrates after scoring their side's second goal from the penalty spot",
                "Martin Odegaard", "Arsenal"));
        assertTrue(ComingUpShots.namesFirst("Kai Havertz of Arsenal reacts during the Premier League match", "Kai Havertz", "Arsenal"));
        // his position after his name
        assertTrue(ComingUpShots.namesFirst("Bryan Mbeumo forward of Manchester United celebrates", "Bryan Mbeumo", "Manchester United"));
    }

    @Test public void accentsAside() {
        assertTrue(ComingUpShots.namesFirst("Martin Odegaard of Arsenal celebrates", "Martin Ødegaard", "Arsenal"));
        assertTrue(ComingUpShots.namesFirst("Martin Ødegaard of Arsenal celebrates", "Martin Odegaard", "Arsenal"));
        assertTrue(ComingUpShots.namesFirst("Viktor Gyökeres of Arsenal celebrates", "Viktor Gyokeres", "Arsenal"));
    }

    @Test public void theClubsPlayer() {
        assertTrue(ComingUpShots.namesFirst("Manchester United's Portuguese midfielder #08 Bruno Fernandes reacts after a missed chance",
                "Bruno Fernandes", "Manchester United"));
        assertTrue(ComingUpShots.namesFirst("Liverpool's German midfielder #07 Florian Wirtz controls the ball", "Florian Wirtz", "Liverpool"));
        assertTrue(ComingUpShots.namesFirst("Liverpool's Virgil van Dijk heads clear", "Virgil van Dijk", "Liverpool"));
        // a curly apostrophe, and one broken on its way
        assertTrue(ComingUpShots.namesFirst("Tottenham’s James Maddison celebrates", "James Maddison", "Tottenham Hotspur"));
        assertTrue(ComingUpShots.namesFirst("Tottenhamâ€™s James Maddison celebrates", "James Maddison", "Tottenham Hotspur"));
    }

    @Test public void anotherPlayerNamedFirstIsTurnedDown() {
        assertFalse(ComingUpShots.namesFirst("Declan Rice of Arsenal celebrates with Martin Odegaard after the second goal",
                "Martin Odegaard", "Arsenal"));
        assertFalse(ComingUpShots.namesFirst("Arsenal's Declan Rice and Martin Odegaard celebrate", "Martin Odegaard", "Arsenal"));
        // nobody first: the club, or a match
        assertFalse(ComingUpShots.namesFirst("Arsenal players celebrate as Martin Odegaard scores", "Martin Odegaard", "Arsenal"));
        assertFalse(ComingUpShots.namesFirst("A general view of the Emirates Stadium", "Martin Odegaard", "Arsenal"));
    }

    @Test public void anotherClubIsTurnedDown() {
        assertFalse(ComingUpShots.namesFirst("Martin Odegaard of Norway celebrates", "Martin Odegaard", "Arsenal"));
        assertFalse(ComingUpShots.namesFirst("Bruno Fernandes of Benfica celebrates", "Bruno Fernandes", "Manchester United"));
        assertFalse(ComingUpShots.namesFirst("Chelsea's Cole Palmer celebrates", "Cole Palmer", "Arsenal"));
        // his old club, his name right
        assertFalse(ComingUpShots.namesFirst("Mason Mount of Chelsea looks on", "Mason Mount", "Manchester United"));
    }

    @Test public void hisPhotosThisSeasonTheNewestFirst() {
        String json = "{\"articles\":["
                + "{\"published\":\"2026-12-14T18:00:00Z\",\"images\":["
                + "{\"url\":\"https://a.espncdn.com/photo/2026/1214/r1759784_1296x729_16-9.jpg\",\"caption\":\"Fans before the match\"},"
                + "{\"url\":\"https://a.espncdn.com/photo/2026/1213/r1759429_1296x729_16-9.jpg\","
                + "\"caption\":\"Martin Odegaard of Arsenal celebrates after scoring\",\"alt\":\"Martin Odegaard\"}]},"
                + "{\"published\":\"2026-11-30T18:00:00Z\",\"images\":["
                + "{\"url\":\"https://a.espncdn.com/photo/2026/1130/r1750001_1296x729_16-9.jpg\","
                + "\"caption\":\"Martin Odegaard of Arsenal applauds the fans\"},"
                + "{\"url\":\"https://a.espncdn.com/media/motion/2026/1130/dm_x/dm_x.jpg\",\"caption\":\"Martin Odegaard of Arsenal\"}]},"
                + "{\"published\":\"2026-05-24T18:00:00Z\",\"images\":["
                + "{\"url\":\"https://a.espncdn.com/photo/2026/0524/r1700001_1296x729_16-9.jpg\","
                + "\"caption\":\"Martin Odegaard of Arsenal lifts his arms\"}]},"
                + "{\"published\":\"2026-12-10T18:00:00Z\",\"images\":["
                + "{\"url\":\"https://a.espncdn.com/photo/2026/1210/r1755555_1296x729_16-9.jpg\","
                + "\"caption\":\"Martin Odegaard of Norway celebrates\"}]}]}";
        List<ComingUpShots.Shot> all = ComingUpShots.shots(json);
        // ESPN's photos once each, at their whole size, the video's still left out
        assertEquals(5, all.size());
        assertEquals("https://a.espncdn.com/photo/2026/1213/r1759429.jpg", all.get(1).url);
        assertEquals(Arrays.asList("Martin Odegaard of Arsenal celebrates after scoring", "Martin Odegaard"), all.get(1).captions);
        List<ComingUpShots.Shot> his = ComingUpShots.his(all, "Martin Ødegaard", "Arsenal", NOW);
        assertEquals(2, his.size());
        assertEquals("https://a.espncdn.com/photo/2026/1213/r1759429.jpg", his.get(0).url);
        assertEquals("https://a.espncdn.com/photo/2026/1130/r1750001.jpg", his.get(1).url);
    }

    @Test public void theSamePhotoInTwoFeedsIsKeptOnce() {
        String a = "{\"articles\":[{\"images\":[{\"url\":\"https://a.espncdn.com/photo/2026/1213/r1759429_1296x729_16-9.jpg\","
                + "\"caption\":\"Martin Odegaard of Arsenal celebrates\"}]}]}";
        String b = "{\"articles\":[{\"images\":[{\"url\":\"https://a.espncdn.com/photo/2026/1213/r1759429_576x324_16-9.jpg\","
                + "\"caption\":\"Arsenal's Martin Odegaard celebrates\"}]}]}";
        List<ComingUpShots.Shot> both = ComingUpShots.merge(Arrays.asList(ComingUpShots.shots(a), ComingUpShots.shots(b)));
        assertEquals(1, both.size());
        assertEquals(2, both.get(0).captions.size());
    }

    // ---- where they are read, and how big ----------------------------------------------------------------------------

    @Test public void aClubsNewsIsReadInItsCompetitions() {
        assertEquals("https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/news?team=359&limit=50",
                ComingUpShots.newsUrl("eng.1", "359"));
        assertEquals("", ComingUpShots.newsUrl("eng.1", "Arsenal"));
        assertEquals("", ComingUpShots.newsUrl("../x", "359"));
        assertEquals("https://site.api.espn.com/apis/site/v2/sports/soccer/uefa.champions/news?limit=50",
                ComingUpShots.leagueNewsUrl("uefa.champions"));
        assertEquals("", ComingUpShots.leagueNewsUrl("../x"));
        // a Premier League club's European night: its own news first (and its Premier League news), then every club's
        // news in that competition, the Premier League's, Europe's and the two cups', each once
        String site = "https://site.api.espn.com/apis/site/v2/sports/soccer/";
        assertEquals(Arrays.asList(site + "uefa.champions/news?team=359&limit=50", site + "eng.1/news?team=359&limit=50",
                site + "uefa.champions/news?limit=50", site + "eng.1/news?limit=50", site + "uefa.europa/news?limit=50",
                site + "uefa.europa.conf/news?limit=50", site + "eng.league_cup/news?limit=50", site + "eng.fa/news?limit=50"),
                ComingUpShots.feeds("uefa.champions", "359"));
        List<String> league = ComingUpShots.feeds("eng.1", "359");
        assertEquals(site + "eng.1/news?team=359&limit=50", league.get(0));
        assertEquals(7, league.size());
        assertEquals(league.size(), new java.util.HashSet<>(league).size());
        // a club from elsewhere: its news and its competition's
        assertEquals(Arrays.asList(site + "esp.1/news?team=83&limit=50", site + "esp.1/news?limit=50"),
                ComingUpShots.feeds("esp.1", "83"));
        assertTrue("no club: nothing", ComingUpShots.feeds("eng.1", "").isEmpty());
        assertEquals("ESPN gives fifty at most", 50, ComingUpShots.NEWS_MAX);
    }

    @Test public void aFaceIsNeverEnlargedPastTheLimit() {
        // the poster's eyes are 37 design px apart: at 3 px a design px, eyes 74 px apart are enlarged 1.5 times
        assertEquals(1.5f, ComingUpShots.up(74f, 3f), 1e-4f);
        assertTrue(ComingUpShots.up(73f, 3f) > ComingUpShots.MAX_UP);
        assertTrue(ComingUpShots.up(148f, 3f) <= ComingUpShots.MAX_UP);
        assertTrue(ComingUpShots.up(0f, 1f) > ComingUpShots.MAX_UP);
    }
}
