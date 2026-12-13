package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Which app shows a match alert: Homefield TV's claim while its board is on over a channel playing, a lease that runs out. */
public class AlertRouteTest {
    @Test public void claimedOnlyWhileTheBoardIsOnOverAChannelPlaying() {
        assertTrue(AlertRoute.claims(true, true, true, true));
        assertFalse("the live screen gone", AlertRoute.claims(false, true, true, true));
        assertFalse("the channel not playing", AlertRoute.claims(true, false, true, true));
        assertFalse("a menu over the picture", AlertRoute.claims(true, true, false, true));
        assertFalse("the scoreboard switched off", AlertRoute.claims(true, true, true, false));
    }

    @Test public void theLeaseRunsOutByItself() {
        long t = 1_000L;
        long until = AlertRoute.until(t, AlertRoute.LEASE_MS);
        assertTrue(AlertRoute.held(until, t + AlertRoute.LEASE_MS - 1));
        assertFalse(AlertRoute.held(until, t + AlertRoute.LEASE_MS));
        assertFalse("let go at once", AlertRoute.held(AlertRoute.until(t, 0), t));
        assertEquals(t + AlertRoute.LEASE_MAX_MS, AlertRoute.until(t, Long.MAX_VALUE));
        assertTrue("renewed well before it runs out", AlertRoute.RENEW_MS * 2 < AlertRoute.LEASE_MS);
    }

    @Test public void sentWhenItChangesAndRenewedWhileItHolds() {
        assertTrue("claimed", AlertRoute.send(true, false, 0, 10));
        assertFalse(AlertRoute.send(true, true, 10, 10 + AlertRoute.RENEW_MS - 1));
        assertTrue("renewed", AlertRoute.send(true, true, 10, 10 + AlertRoute.RENEW_MS));
        assertTrue("let go at once", AlertRoute.send(false, true, 10, 11));
        assertFalse("nothing to say while it is not claimed", AlertRoute.send(false, false, 0, 100_000));
        assertTrue("the clock stepped back", AlertRoute.send(true, true, 10_000, 5));
    }
}
