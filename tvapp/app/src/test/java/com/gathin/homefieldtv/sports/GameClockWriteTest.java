package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * A live game's clock written for a place that draws it again every second (the Sports page's rows and its game card):
 * the same words as GameClock.show at every moment, the minutes added after a space, nothing when the game is not
 * running, and the seconds going on between the scores' reads.
 */
public class GameClockWriteTest {
    private static String written(double total, int period, String displayClock) {
        char[] buf = new char[GameClock.MOST];
        return new String(buf, 0, GameClock.write(total, period, displayClock, buf));
    }

    private static String shown(double total, int period, String displayClock) {
        String[] s = GameClock.show(total, period, displayClock);
        return s[1].isEmpty() ? s[0] : s[0] + " " + s[1];
    }

    @Test public void theWordsAreShowsAtEveryMoment() {
        String[] clocks = {null, "", "1'", "45'", "45'+2'", "67'", "90'", "90'+5'", "90'+12'", "105'+1'", "120'+3'"};
        for (int period = 0; period <= 4; period++) {
            for (String dc : clocks) {
                for (int total = 0; total <= 131 * 60; total += 7) {
                    assertEquals("at " + total + " s, period " + period + ", " + dc, shown(total, period, dc), written(total, period, dc));
                }
            }
        }
    }

    @Test public void minutesAndSecondsAndTheMinutesAdded() {
        assertEquals("00:00", written(0.001, 1, "1'"));
        assertEquals("07:05", written(7 * 60 + 5, 1, "8'"));
        assertEquals("67:23", written(67 * 60 + 23, 2, "68'"));
        assertEquals("45:00 +2", written(46 * 60 + 30, 1, "45'+2'"));
        assertEquals("90:00 +5", written(94 * 60 + 10, 2, "90'+5'"));
        assertEquals("90:00 +12", written(101 * 60, 2, "90'+12'"));
        assertEquals("extra time goes on past 100 minutes", "104:59", written(104 * 60 + 59, 3, "105'"));
        assertEquals("120:00 +1", written(120 * 60 + 20, 4, "120'"));
    }

    private static Game live(String id, double clock, String display) {
        Game g = new Game();
        g.id = id;
        g.state = Game.LIVE;
        g.clock = clock;
        g.displayClock = display;
        g.detail = display;
        g.period = 2;
        return g;
    }

    private static String at(Game g, long now) {
        char[] buf = new char[GameClock.MOST];
        return new String(buf, 0, GameClock.write(g, now, buf));
    }

    @Test public void itGoesOnSecondBySecondBetweenTheReads() {
        Game g = live("write-1", 66 * 60, "67'");
        long t = 1_797_700_000_000L;
        assertEquals("66:00", at(g, t));
        assertEquals("66:01", at(g, t + 1_000));
        assertEquals("66:23", at(g, t + 23_400));
        assertEquals("never past the minute's end while the feed still says the same", "66:59", at(g, t + 75_000));
        // the feed's next minute: on from there
        g.clock = 67 * 60;
        g.displayClock = "68'";
        assertEquals("67:00", at(g, t + 76_000));
        assertEquals("67:04", at(g, t + 80_000));
        // the same words as the clock other places show
        String[] s = GameClock.show(g, t + 80_000);
        assertEquals("67:04", s[0]);
    }

    @Test public void nothingWhenTheGameIsNotRunning() {
        char[] buf = new char[GameClock.MOST];
        long t = 1_797_700_000_000L;
        Game g = live("write-2", 45 * 60, "45'");
        g.halftime = true;
        assertEquals("half time keeps its own words", 0, GameClock.write(g, t, buf));
        g.halftime = false;
        g.state = Game.PRE;
        assertEquals(0, GameClock.write(g, t, buf));
        g.state = Game.POST;
        assertEquals("full time keeps its own words", 0, GameClock.write(g, t, buf));
        assertEquals(0, GameClock.write(null, t, buf));
        g.state = Game.LIVE;
        assertEquals("a buffer too short is left alone", 0, GameClock.write(g, t, new char[4]));
        assertEquals(5, GameClock.write(g, t, buf));
    }
}
