package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Ambient mode's wait (IdleClock): Off as it comes, the minutes chosen, a key starting it again, never while playing. */
public class IdleClockTest {
    private static final long MIN = 60_000L;

    @Test(timeout = 20000) public void offAsItComes() {
        IdleClock c = new IdleClock(0, 0);
        assertFalse(c.on());
        assertFalse(c.due(10 * 60 * MIN, false));
        assertEquals(-1, c.untilDue(5 * MIN));
        assertFalse(c.weatherSoon(5 * MIN, false));
    }

    @Test(timeout = 20000) public void comesAfterTheMinutesChosen() {
        IdleClock c = new IdleClock(10, 1_000);
        assertFalse(c.due(1_000 + 10 * MIN - 1, false));
        assertTrue(c.due(1_000 + 10 * MIN, false));
        assertEquals(4 * MIN, c.untilDue(1_000 + 6 * MIN));
    }

    @Test(timeout = 20000) public void aKeyStartsTheWaitAgain() {
        IdleClock c = new IdleClock(5, 0);
        c.touch(4 * MIN);
        assertFalse(c.due(5 * MIN, false));
        assertTrue(c.due(9 * MIN, false));
    }

    @Test(timeout = 20000) public void neverWhilePlayingAndCountedFromWhenItStops() {
        IdleClock c = new IdleClock(5, 0);
        assertFalse(c.due(30 * MIN, true));
        // Stopped at 30 minutes: the full wait from then.
        assertFalse(c.due(31 * MIN, false));
        assertFalse(c.due(34 * MIN, false));
        assertTrue(c.due(35 * MIN, false));
    }

    @Test(timeout = 20000) public void weatherOnlyWhenShowingOrAboutTo() {
        IdleClock c = new IdleClock(15, 0);
        assertFalse(c.weatherSoon(10 * MIN, false));
        assertTrue(c.weatherSoon(14 * MIN, false));
        assertTrue(c.weatherSoon(0, true));
    }

    @Test(timeout = 20000) public void aNewChoiceStartsFromNow() {
        IdleClock c = new IdleClock(30, 0);
        c.setMinutes(5, 20 * MIN);
        assertFalse(c.due(24 * MIN, false));
        assertTrue(c.due(25 * MIN, false));
        assertEquals(3, IdleClock.index(15));
        assertEquals(0, IdleClock.index(7));
    }
}
