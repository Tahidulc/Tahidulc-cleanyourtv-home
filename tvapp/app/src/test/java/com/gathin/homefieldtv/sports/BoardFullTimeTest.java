package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.MatchEnd;

import org.junit.Test;

/**
 * Full time on Homefield TV's board, in time with the picture (BoardTime, MatchEnd): the clock frozen and FT shown as the
 * scores' full time reaches the picture, the clock stopped at its cap when no source ever says the game is over, the
 * scores read faster near the end, and extra time never taken for full time. Made-up games (Northfield v Riverside).
 */
public class BoardFullTimeTest {
    private static final long K = 1_800_000_000_000L;
    private static final String ID = "770002";

    private static Game read(int period, String detail, double clock, int state, boolean halftime, int home, int away) {
        Game g = new Game();
        g.id = ID;
        g.home = "NOR";
        g.away = "RIV";
        g.homeName = "Northfield";
        g.awayName = "Riverside";
        g.period = period;
        g.detail = detail;
        g.displayClock = detail;
        g.clock = clock;
        g.state = state;
        g.halftime = halftime;
        g.homeScore = home;
        g.awayScore = away;
        return g;
    }

    /** ESPN's second half as read at game second s: its minute ("90'+3'"), or full time from ft on. */
    private static Game second(double s, long ft, int home, int away) {
        if (s >= ft) return read(2, "FT", 5400, Game.POST, false, home, away);
        int m = (int) (s / 60) + 1;
        String d = m <= 90 ? m + "'" : "90'+" + (m - 90) + "'";
        return read(2, d, GameClock.minuteStart(m * 60.0, d), Game.LIVE, false, home, away);
    }

    /**
     * The scores' full time 30 s after the whistle (94:20), the channel 45 s behind with that wait set: the board's clock
     * runs to it, then FT shows as the flip reaches the picture and stays, the score frozen, the clock gone.
     */
    @Test public void fullTimeFreezesTheBoardAsItReachesThePicture() {
        BoardTime t = new BoardTime();
        long whistle = 5660, flip = whistle + 30, wait = 45;
        t.added(ID, new int[]{0, 4, 0, 0});
        long ftShown = -1;
        double last = -1;
        for (long w = K + 5000_000L; w <= K + 5900_000L; w += 1000) {
            long real = (w - K) / 1000;
            if (real % 10 == 0) t.took(second(real, flip, 2, 1), w);
            BoardTime.Shown s = t.at(ID, w, wait * 1000L);
            assertNotNull(s.r);
            if (s.r.state == Game.POST) {
                if (ftShown < 0) ftShown = w;
                assertEquals("the score frozen", "2–1", s.r.score());
                assertEquals("no clock at full time", -1, s.secs, 0.001);
            } else {
                assertTrue("full time came back to play at " + real, ftShown < 0);
                last = s.secs;
            }
        }
        assertTrue(ftShown > 0);
        long onPicture = K + (flip + 10) * 1000L + wait * 1000L;
        assertTrue("FT " + (ftShown - onPicture) + " ms from the flip on the picture", ftShown <= onPicture);
        assertTrue("FT never before the whistle on the picture", ftShown >= K + (whistle + wait) * 1000L);
        // The clock never ran past the cap, and was near the whistle when FT came.
        assertTrue("last clock " + last, last <= MatchEnd.capSecs(2, 4));
    }

    /**
     * ESPN stuck in play at "90'+4'" for ever (no flip, no FotMob): the board's clock counts on to 90 + 4 + 6 and stops
     * there at the last minute the scores gave (93:00) rather than counting on; never full time by itself.
     */
    @Test public void aClockNoSourceEverStopsStopsAtItsCap() {
        BoardTime t = new BoardTime();
        t.added(ID, new int[]{0, 4, 0, 0});
        boolean stalled = false;
        for (long w = K; w <= K + 30 * 60_000L; w += 1000) {
            if ((w - K) % 20_000L == 0) t.took(read(2, "90'+4'", 5400, Game.LIVE, false, 1, 1), w);
            BoardTime.Shown s = t.at(ID, w, 0);
            assertEquals(Game.LIVE, s.r.state);
            assertTrue("clock " + s.secs + " past the cap", s.secs <= MatchEnd.capSecs(2, 4));
            if (s.stalled) {
                stalled = true;
                assertEquals("93:00", BoardClock.clockWords(s.secs));
            } else {
                assertFalse("ticking again after it stopped", stalled);
            }
        }
        assertTrue(stalled);
    }

    /**
     * A cup tie: normal time ends with ESPN's break before extra time (END_OF_REGULATION: a break, not full time), then
     * extra time's first half is read: the board shows the break, then its clock runs on from 90:00, never FT, never stopped.
     */
    @Test public void extraTimeIsNotFullTime() {
        BoardTime t = new BoardTime();
        t.added(ID, new int[]{2, 5, 0, 0});
        boolean sawBreak = false, sawExtra = false;
        for (long w = K; w <= K + 20 * 60_000L; w += 1000) {
            long s = (w - K) / 1000;
            if (s % 20 == 0) {
                Game g;
                if (s < 300) g = read(2, "90'+" + (s / 60 + 1) + "'", 5400, Game.LIVE, false, 1, 1);
                else if (s < 600) g = read(2, "90'+5'", 5400, Game.LIVE, true, 1, 1);
                else {
                    int m = 91 + (int) ((s - 600) / 60);
                    g = read(3, m + "'", (m - 1) * 60.0, Game.LIVE, false, 1, 1);
                }
                t.took(g, w);
            }
            BoardTime.Shown at = t.at(ID, w, 0);
            assertTrue("never full time", at.r.state != Game.POST);
            if (at.r.halftime) sawBreak = true;
            if (s >= 620 && !at.r.halftime) {
                sawExtra = true;
                assertFalse("extra time's clock never stopped", at.stalled);
                assertTrue("extra time's clock " + at.secs, at.secs >= 5400 && at.secs < 7200);
            }
        }
        assertTrue(sawBreak);
        assertTrue(sawExtra);
    }

    /** The scores read faster from the 85th minute (on the latest read) through the minutes added, as usual before. */
    @Test public void nearTheEndTheScoresAreReadFaster() {
        BoardTime t = new BoardTime();
        t.added(ID, new int[]{0, 3, 0, 0});
        t.took(second(70 * 60, Long.MAX_VALUE, 0, 0), K);
        assertFalse(t.nearEnd(K + 1000));
        t.took(second(85 * 60, Long.MAX_VALUE, 0, 0), K + 900_000L);
        assertTrue(t.nearEnd(K + 901_000L));
        t.took(second(92 * 60, Long.MAX_VALUE, 0, 0), K + 1_320_000L);
        assertTrue(t.nearEnd(K + 1_321_000L));
        // full time read: not live any more
        t.took(second(95 * 60, 94 * 60, 0, 0), K + 1_500_000L);
        assertFalse(t.nearEnd(K + 1_501_000L));
    }

    @Test public void aReadingsOwnClock() {
        assertEquals(93 * 60, BoardClock.dataSecs(new BoardClock.Reading(K, 0, 0, Game.LIVE, false, 5400, "90'+4'")), 0.001);
        assertEquals(66 * 60, BoardClock.dataSecs(new BoardClock.Reading(K, 0, 0, Game.LIVE, false, 3960, "67'")), 0.001);
        assertEquals(-1, BoardClock.dataSecs(null), 0.001);
    }
}
