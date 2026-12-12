package com.gathin.tvhomephone.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.time.ZoneId;

/**
 * Full time on the phone's board, in time with the picture (OnScreen, MatchEnd): the clock frozen and FT shown as the
 * scores' full time reaches the picture, the clock stopped at its cap when no source ever says the game is over, the
 * scores read faster near the end, extra time never taken for full time, and ESPN's ways of saying a game is over.
 */
public class OnScreenFullTimeTest {
    private static final long T0 = 50_000_000L;

    private static Game read(int period, String detail, double clock, int state, boolean halftime, int home, int away) {
        Game g = new Game();
        g.id = "g9";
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

    /** ESPN's second half as read at game second s, full time from ft on. */
    private static Game second(long s, long ft) {
        if (s >= ft) return read(2, "FT", 5400, Game.POST, false, 2, 1);
        int m = (int) (s / 60) + 1;
        String d = m <= 90 ? m + "'" : "90'+" + (m - 90) + "'";
        return read(2, d, GameClock.minuteStart(m * 60.0, d), Game.LIVE, false, 2, 1);
    }

    /** No channel clock read: FT shows as the scores' flip reaches the picture (45 s behind) and stays; the clock goes. */
    @Test public void fullTimeFreezesTheBoardAsItReachesThePicture() {
        OnScreen s = new OnScreen();
        long delay = 45_000, whistle = 5660, flip = whistle + 30;
        s.behind(delay);
        s.whistle().added("g9", 2, 4);
        long ft = -1;
        for (long wall = T0 + 5010_000L; wall <= T0 + 5900_000L; wall += 1000) {
            long real = (wall - T0) / 1000;
            if (real % 15 == 0) s.add(second(real, flip), wall);
            Game g = s.game(wall);
            String[] clock = s.boardClock(wall);
            if (g.state == Game.POST) {
                if (ft < 0) ft = wall;
                assertNull("no clock at full time", clock);
                assertEquals(2, g.homeScore);
                assertEquals(1, g.awayScore);
            } else {
                assertTrue("back to play after full time", ft < 0);
            }
        }
        assertTrue(ft > 0);
        assertTrue("FT never before the whistle on the picture", ft >= T0 + whistle * 1000 + delay);
        assertTrue("FT " + (ft - (T0 + flip * 1000 + delay)) + " ms after the flip on the picture", ft - (T0 + flip * 1000 + delay) <= 15_000);
    }

    /** ESPN stuck at "90'+3'" for ever: the clock counts on to 90 + 3 + 6 and then stands at 92:00, never full time. */
    @Test public void aClockNoSourceEverStopsStopsAtItsCap() {
        OnScreen s = new OnScreen();
        s.whistle().added("g9", 2, 3);
        boolean capped = false;
        for (long wall = T0; wall <= T0 + 30 * 60_000L; wall += 1000) {
            if ((wall - T0) % 15_000L == 0) s.add(read(2, "90'+3'", 5400, Game.LIVE, false, 0, 0), wall);
            String[] clock = s.boardClock(wall);
            assertNotNull(clock);
            assertEquals(Game.LIVE, s.game(wall).state);
            assertTrue(clock[0], clock[0].compareTo("99:00") <= 0);
            // counting on to 99:00 (90 + 3 + 6) within about nine minutes; from then on it stands at 92:00, the scores' minute
            if (wall - T0 >= 12 * 60_000L) {
                assertEquals("stands at the scores' last minute", "92:00", clock[0]);
                capped = true;
            }
        }
        assertTrue(capped);
    }

    /** A cup tie: the break before extra time is a break, extra time's clock runs from 90:00, never full time nor capped. */
    @Test public void extraTimeIsNotFullTime() {
        OnScreen s = new OnScreen();
        s.whistle().added("g9", 2, 5);
        boolean sawBreak = false, sawExtra = false;
        for (long wall = T0; wall <= T0 + 20 * 60_000L; wall += 1000) {
            long t = (wall - T0) / 1000;
            if (t % 15 == 0) {
                Game g;
                if (t < 300) g = read(2, "90'+" + (t / 60 + 1) + "'", 5400, Game.LIVE, false, 1, 1);
                else if (t < 600) g = read(2, "90'+5'", 5400, Game.LIVE, true, 1, 1);
                else {
                    int m = 91 + (int) ((t - 600) / 60);
                    g = read(3, m + "'", (m - 1) * 60.0, Game.LIVE, false, 1, 1);
                }
                s.add(g, wall);
            }
            Game g = s.game(wall);
            assertTrue("never full time", g.state != Game.POST);
            if (g.halftime) sawBreak = true;
            if (t >= 620 && !g.halftime) {
                sawExtra = true;
                String[] clock = s.boardClock(wall);
                assertNotNull(clock);
                int min = Integer.parseInt(clock[0].substring(0, clock[0].indexOf(':')));
                assertTrue(clock[0], min >= 90 && min < 105);
            }
        }
        assertTrue(sawBreak);
        assertTrue(sawExtra);
    }

    @Test public void nearTheEndTheScoresAreReadFaster() {
        OnScreen s = new OnScreen();
        s.add(second(70 * 60, Long.MAX_VALUE), T0);
        assertFalse(s.nearEnd(T0 + 1000));
        s.add(second(86 * 60, Long.MAX_VALUE), T0 + 960_000L);
        assertTrue(s.nearEnd(T0 + 961_000L));
        s.add(second(96 * 60, 95 * 60), T0 + 1_560_000L);
        assertFalse(s.nearEnd(T0 + 1_561_000L));
    }

    private static Game espn(String name, String state, boolean completed, String shortDetail) throws Exception {
        String json = "{\"id\":\"9100003\",\"date\":\"2026-12-12T15:00Z\",\"competitions\":[{"
                + "\"status\":{\"period\":2,\"displayClock\":\"90'+4'\",\"clock\":5400,\"type\":{\"state\":\"" + state
                + "\",\"completed\":" + completed + ",\"shortDetail\":\"" + shortDetail + "\",\"name\":\"" + name + "\"}},"
                + "\"competitors\":["
                + "{\"homeAway\":\"home\",\"score\":\"2\",\"team\":{\"id\":\"9201\",\"abbreviation\":\"HLT\",\"displayName\":\"Hollins Town\"}},"
                + "{\"homeAway\":\"away\",\"score\":\"1\",\"team\":{\"id\":\"9202\",\"abbreviation\":\"BRK\",\"displayName\":\"Brookfield Rovers\"}}]}]}";
        return Espn.parse(new JSONObject(json), ZoneId.of("Europe/London"));
    }

    @Test public void espnsWaysOfSayingItIsOver() throws Exception {
        assertEquals(Game.POST, espn("STATUS_FULL_TIME", "post", true, "FT").state);
        assertEquals(Game.POST, espn("STATUS_FULL_TIME", "in", false, "90'+4'").state);
        assertEquals(Game.POST, espn("STATUS_FINAL_PEN", "in", false, "FT-Pens").state);
        assertEquals(Game.POST, espn("STATUS_IN_PROGRESS", "in", true, "90'+4'").state);
        assertEquals(Game.LIVE, espn("STATUS_SECOND_HALF", "in", false, "90'+4'").state);
        Game et = espn("STATUS_END_OF_REGULATION", "in", false, "90'+5'");
        assertEquals(Game.LIVE, et.state);
        assertTrue(et.halftime);
    }
}
