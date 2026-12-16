package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** At most one intro an ad break, and four minutes at least between intros. */
public class BreakGateTest {
    private static final long SEC = 1_000L, MIN = 60_000L, T = 1_800_000_000_000L;

    @Test public void oneIntroABreak() {
        BreakGate g = new BreakGate();
        assertEquals(BreakGate.PLAY, g.signal(T));
        g.played(T);
        // the same break, signalled again (the logo gone, then black between adverts, then a cue repeated)
        assertEquals(BreakGate.SAME_BREAK, g.signal(T + 3 * SEC));
        assertEquals(BreakGate.SAME_BREAK, g.signal(T + 90 * SEC));
        // a black frame between adverts within three minutes of the last signal: still the same break
        assertEquals(BreakGate.SAME_BREAK, g.signal(T + 4 * MIN + 30 * SEC));
        assertTrue(g.inBreak());
    }

    @Test public void theProgrammeBackMakesTheNextSignalANewBreak() {
        BreakGate g = new BreakGate();
        assertEquals(BreakGate.PLAY, g.signal(T));
        g.played(T);
        g.back();
        assertFalse(g.inBreak());
        // a new break, but under four minutes since the intro
        assertEquals(BreakGate.TOO_SOON, g.signal(T + 3 * MIN));
        // which has had its chance: not played later in the same break
        assertEquals(BreakGate.SAME_BREAK, g.signal(T + 4 * MIN + 10 * SEC));
        g.back();
        assertEquals(BreakGate.PLAY, g.signal(T + 9 * MIN));
    }

    @Test public void fourMinutesBetweenIntros() {
        BreakGate g = new BreakGate();
        g.played(T);
        assertEquals(BreakGate.TOO_SOON, g.peek(T + 4 * MIN - SEC));
        assertEquals(BreakGate.PLAY, g.peek(T + 4 * MIN));
        assertEquals(T, g.lastIntro());
        // a break with no sign of the programme since, but well after the last signal: a new one
        assertEquals(BreakGate.PLAY, g.signal(T + 5 * MIN));
        assertEquals(BreakGate.PLAY, g.signal(T + 9 * MIN));
    }

    @Test public void anotherChannelKeepsTheGap() {
        BreakGate g = new BreakGate();
        assertEquals(BreakGate.PLAY, g.signal(T));
        g.played(T);
        g.reset();
        assertFalse(g.inBreak());
        assertEquals(BreakGate.TOO_SOON, g.signal(T + 2 * MIN));
        assertEquals(T, g.lastIntro());
    }

    @Test public void peekKeepsNothing() {
        BreakGate g = new BreakGate();
        assertEquals(BreakGate.PLAY, g.peek(T));
        assertFalse(g.inBreak());
        assertEquals(BreakGate.PLAY, g.signal(T));
    }
}
