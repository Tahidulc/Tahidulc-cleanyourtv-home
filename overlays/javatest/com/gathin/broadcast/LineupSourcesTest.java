package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * The line-ups' photo sources' pure parts (LineupSources, the TV launcher's own, shared with Homefield TV and the phone):
 * the Premier League's list matched by name at a club, its older address, TheSportsDB's best match, the flags, the names
 * and clubs, and the order the players are looked up in. Made-up players and clubs.
 */
public class LineupSourcesTest {
    private static final List<String[]> LEAGUE = Arrays.asList(
            new String[]{"1001", "Whitebrook", "Tomas", "Okoro", "Okoro"},
            new String[]{"1002", "Whitebrook", "Diogo", "Lindqvist Teixeira", "Lindqvist"},
            new String[]{"1003", "Riverside", "José María", "Andrés", "Chema"},
            new String[]{"1004", "Riverside", "Ao", "Batista", "Batista"},
            new String[]{"1005", "Calder Town", "Fatawu", "Issahaku", "Fatawu"});

    @Test public void thePremierLeaguesOwnPhotoByNameAtHisClub() {
        assertEquals("https://resources.premierleague.com/premierleague25/photos/players/110x140/1001.png",
                LineupSources.plMatch(LEAGUE, "Tomas Okoro", "Whitebrook"));
        // any of his surnames, or the name the app shows
        assertTrue(LineupSources.plMatch(LEAGUE, "Diogo Lindqvist", "Whitebrook").endsWith("/1002.png"));
        // at his club, the only one by that surname
        assertTrue(LineupSources.plMatch(LEAGUE, "Chema Andrés", "Riverside").endsWith("/1003.png"));
        // the name the app shows is one of his names
        assertTrue(LineupSources.plMatch(LEAGUE, "Fatawu", "Calder Town").endsWith("/1005.png"));
        // not at another club, not someone else
        assertNull(LineupSources.plMatch(LEAGUE, "Tomas Okoro", "Riverside"));
        assertNull(LineupSources.plMatch(LEAGUE, "Kai Nakamura", "Whitebrook"));
        // last season's, on the older address
        assertEquals("https://resources.premierleague.com/premierleague/photos/players/250x250/p1001.png",
                LineupSources.olderPhoto("https://resources.premierleague.com/premierleague25/photos/players/110x140/1001.png"));
        assertNull(LineupSources.olderPhoto(null));
    }

    @Test public void theSportsDbsBestMatchSameClubFirst() throws Exception {
        JSONObject answer = new JSONObject("{\"player\":["
                + "{\"strSport\":\"Soccer\",\"strPlayer\":\"Tomas Okoro\",\"strTeam\":\"Eastmoor\",\"strCutout\":\"https://x/a.png\",\"strNationality\":\"Ghana\"},"
                + "{\"strSport\":\"Soccer\",\"strPlayer\":\"T. Okoro\",\"strTeam\":\"Whitebrook FC\",\"strCutout\":\"https://x/b.png\",\"strNationality\":\"Nigeria\"},"
                + "{\"strSport\":\"Basketball\",\"strPlayer\":\"Tomas Okoro\",\"strTeam\":\"Whitebrook\",\"strCutout\":\"https://x/c.png\"}]}");
        assertArrayEquals(new String[]{"https://x/b.png/medium", "Nigeria"}, LineupSources.bestCutout(answer, "Tomas Okoro", "Whitebrook"));
        // no same club: the same name; no one: ""
        assertArrayEquals(new String[]{"https://x/a.png/medium", "Ghana"}, LineupSources.bestCutout(answer, "Tomas Okoro", "Marsh Vale"));
        assertArrayEquals(new String[]{"", ""}, LineupSources.bestCutout(new JSONObject("{\"player\":null}"), "Tomas Okoro", "Whitebrook"));
    }

    @Test public void namesClubsAndFlags() {
        assertTrue(LineupSources.sameName("Tomás Okoro", "T. Okoro"));
        assertFalse(LineupSources.sameName("Ben White", "Benjamin Whiteman"));
        assertTrue(LineupSources.sameClub("Brighton and Hove Albion", "Brighton & Hove Albion"));
        assertTrue(LineupSources.sameClub("Whitebrook FC", "Whitebrook"));
        assertFalse(LineupSources.sameClub("Riverside", "Whitebrook"));
        assertEquals("https://flagcdn.com/w80/gb-eng.png", LineupSources.flagUrl("England"));
        assertEquals("https://flagcdn.com/w80/ci.png", LineupSources.flagUrl("Côte d'Ivoire"));
        assertNull(LineupSources.flagUrl("Atlantis"));
        assertNull(LineupSources.flagUrl(""));
    }

    @Test public void homeAndAwayInTurn() {
        // the launcher's: the list split in two halves, taken a player from each in turn
        assertEquals(Arrays.asList("h1", "a1", "h2", "a2", "h3", "a3"),
                LineupSources.turns(Arrays.asList("h1", "h2", "h3", "a1", "a2", "a3")));
        assertEquals(Arrays.asList("h1", "a1", "a2"), LineupSources.turns(Arrays.asList("h1", "a1", "a2")));
        assertTrue(LineupSources.turns(Arrays.<String>asList()).isEmpty());
    }

    @Test public void fetchedAheadFromEightyMinutesBeforeKickOff() {
        long min = 60_000L;
        assertTrue(LineupSources.prefetchDue(80 * min));
        assertTrue(LineupSources.prefetchDue(min));
        assertFalse(LineupSources.prefetchDue(81 * min));
        assertFalse(LineupSources.prefetchDue(0));
        assertEquals(60_000L, LineupSources.FILL_MS);
        assertEquals(2_000L, LineupSources.RETRY_MS);
        assertEquals(60_000L, LineupSources.PREFETCH_RETRY_MS);
    }
}
