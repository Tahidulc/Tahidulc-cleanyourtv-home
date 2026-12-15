package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * When the line-ups come up (LineupsDue), as the TV launcher's kick-off reminder with its line-up card: every Premier
 * League, FA Cup and EFL Cup game, every game of Barcelona, Real Madrid and England, a Champions League game only with an
 * English club in it; once, in the last fifteen minutes before kick-off, never after it; in Homefield TV and the phone only
 * with the scoreboard on and up. Made-up ids for the clubs that are not the three named.
 */
public class LineupsDueTest {
    @After public void forget() {
        LineupsDue.forget();
    }

    private static final Set<String> NONE = Collections.emptySet();

    @Test public void theGamesTheLauncherGivesThemTo() {
        // its competitions, by ESPN's short name (the launcher's) or slug (Homefield TV's and the phone's)
        assertTrue(LineupsDue.game("PL", "", "9001", "9002", NONE));
        assertTrue(LineupsDue.game("FA CUP", "", "9001", "9002", NONE));
        assertTrue(LineupsDue.game("EFL CUP", "", "9001", "9002", NONE));
        assertTrue(LineupsDue.game("Premier League", "eng.1", "9001", "9002", NONE));
        assertTrue(LineupsDue.game("", "eng.fa", "9001", "9002", NONE));
        assertTrue(LineupsDue.game("", "eng.league_cup", "9001", "9002", NONE));
        // Barcelona, Real Madrid, England, home or away, in any competition
        assertTrue(LineupsDue.game("LALIGA", "esp.1", "83", "9002", NONE));
        assertTrue(LineupsDue.game("LALIGA", "esp.1", "9001", "86", NONE));
        assertTrue(LineupsDue.game("FRIENDLY", "fifa.friendly", "448", "9002", NONE));
        // other games have none
        assertFalse(LineupsDue.game("BUNDESLIGA", "ger.1", "9001", "9002", NONE));
        assertFalse(LineupsDue.game("CHAMPIONSHIP", "eng.2", "9001", "9002", NONE));
        assertFalse(LineupsDue.game(null, null, null, null, NONE));
    }

    @Test public void aChampionsLeagueGameOnlyWithAnEnglishClub() {
        assertFalse(LineupsDue.game("UCL", "uefa.champions", "9001", "9100", NONE));
        Set<String> english = new HashSet<>(Collections.singleton("9001"));
        assertTrue(LineupsDue.game("UCL", "uefa.champions", "9001", "9100", english));
        assertTrue(LineupsDue.game("UCL", "uefa.champions", "9100", "9001", english));
        assertFalse(LineupsDue.game("UCL", "uefa.champions", "9100", "9101", english));
        // the English clubs as learnt from the Premier League's games read, as the launcher learns them
        assertFalse(LineupsDue.game("UCL", "uefa.champions", "9001", "9100"));
        LineupsDue.seen("eng.1", "PL", "9001", "9002");
        LineupsDue.seen("ger.1", "BUNDESLIGA", "9100", "9101");
        assertTrue(LineupsDue.game("UCL", "uefa.champions", "9001", "9100"));
        assertFalse(LineupsDue.game("UCL", "uefa.champions", "9100", "9101"));
    }

    @Test public void inTheLastFifteenMinutesBeforeKickOffNeverAfter() {
        long min = 60_000L;
        assertEquals(15 * min, LineupsDue.REMIND_MS);
        assertFalse(LineupsDue.due(60 * min));
        assertFalse(LineupsDue.due(15 * min + 1));
        assertTrue(LineupsDue.due(15 * min));
        assertTrue(LineupsDue.due(7 * min));
        assertTrue(LineupsDue.due(1));
        assertFalse(LineupsDue.due(0));
        assertFalse(LineupsDue.due(-5 * min));
        // the phone waits until they are due
        assertEquals(45 * min, LineupsDue.waitFor(60 * min));
        assertEquals(0L, LineupsDue.waitFor(10 * min));
        assertEquals(0L, LineupsDue.waitFor(-min));
    }

    @Test public void onlyWithTheScoreboardOnAndUp() {
        assertTrue(LineupsDue.shows(true, true, true, true));
        assertFalse("the scoreboard off", LineupsDue.shows(false, false, true, true));
        assertFalse("switched on but not up (covered, away)", LineupsDue.shows(true, false, true, true));
        assertFalse("its line-ups switched off", LineupsDue.shows(true, true, false, true));
        assertFalse("the family's kick-off switch off", LineupsDue.shows(true, true, true, false));
    }
}
