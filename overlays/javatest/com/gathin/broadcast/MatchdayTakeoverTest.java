package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Home's big picture gives way to the Matchday panel when one of the family's clubs plays (the family: "Build The Cover
 * with Matchday when my teams play"): from an hour before kick-off to a quarter of an hour after full time.
 */
public class MatchdayTakeoverTest {
    private static final long MIN = 60_000L, KO = 1_800_000_000_000L;

    @Test public void anHourBeforeKickOffThroughTheGameToAQuarterOfAnHourAfter() {
        // Before: The Cover until the hour before.
        assertFalse(MatchdayTakeover.on(MatchdayTakeover.BEFORE, KO, 0, KO - 61 * MIN));
        assertTrue(MatchdayTakeover.on(MatchdayTakeover.BEFORE, KO, 0, KO - 60 * MIN));
        assertTrue(MatchdayTakeover.on(MatchdayTakeover.BEFORE, KO, 0, KO - MIN));
        // Kick-off passed with the feed still saying "to come" (a late start): the panel stays.
        assertTrue(MatchdayTakeover.on(MatchdayTakeover.BEFORE, KO, 0, KO + 5 * MIN));
        // A game the feed never started (postponed) lets go once it should have ended.
        assertFalse(MatchdayTakeover.on(MatchdayTakeover.BEFORE, KO, 0, KO + MatchdayTakeover.USUAL_MS));
        // Being played, whatever the clock says.
        assertTrue(MatchdayTakeover.on(MatchdayTakeover.LIVE, KO, 0, KO + 50 * MIN));
        assertTrue(MatchdayTakeover.on(MatchdayTakeover.LIVE, 0, 0, KO));
        // Over: the final score for a quarter of an hour, then The Cover again.
        long end = KO + 108 * MIN;
        assertTrue(MatchdayTakeover.on(MatchdayTakeover.ENDED, KO, end, end + MIN));
        assertTrue(MatchdayTakeover.on(MatchdayTakeover.ENDED, KO, end, end + 14 * MIN));
        assertFalse(MatchdayTakeover.on(MatchdayTakeover.ENDED, KO, end, end + 15 * MIN));
        // No end told: reckoned from kick-off.
        assertTrue(MatchdayTakeover.on(MatchdayTakeover.ENDED, KO, 0, KO + MatchdayTakeover.USUAL_MS + 5 * MIN));
        assertFalse(MatchdayTakeover.on(MatchdayTakeover.ENDED, KO, 0, KO + MatchdayTakeover.USUAL_MS + 20 * MIN));
        // Yesterday's result, or nothing known about its time: not a matchday.
        assertFalse(MatchdayTakeover.on(MatchdayTakeover.ENDED, KO - 24 * 60 * MIN, 0, KO));
        assertFalse(MatchdayTakeover.on(MatchdayTakeover.ENDED, 0, 0, KO));
        assertFalse(MatchdayTakeover.on(MatchdayTakeover.BEFORE, 0, 0, KO));
    }

    @Test public void whichGameTakesThePicture() {
        long now = KO;
        // One being played comes first, in the family's own order of clubs.
        int[] st = {MatchdayTakeover.BEFORE, MatchdayTakeover.LIVE, MatchdayTakeover.LIVE, MatchdayTakeover.ENDED};
        long[] ko = {KO + 30 * MIN, KO - 20 * MIN, KO - 70 * MIN, KO - 120 * MIN};
        long[] end = {0, 0, 0, KO - 5 * MIN};
        assertEquals(1, MatchdayTakeover.pick(st, ko, end, now));
        // None being played: the next to kick off (within its hour).
        st = new int[] {MatchdayTakeover.ENDED, MatchdayTakeover.BEFORE, MatchdayTakeover.BEFORE, MatchdayTakeover.BEFORE};
        ko = new long[] {KO - 120 * MIN, KO + 50 * MIN, KO + 20 * MIN, KO + 300 * MIN};
        end = new long[] {KO - 5 * MIN, 0, 0, 0};
        assertEquals(2, MatchdayTakeover.pick(st, ko, end, now));
        // Only results: the one that ended last, while its quarter of an hour runs.
        st = new int[] {MatchdayTakeover.ENDED, MatchdayTakeover.ENDED, MatchdayTakeover.BEFORE};
        ko = new long[] {KO - 125 * MIN, KO - 118 * MIN, KO + 400 * MIN};
        end = new long[] {KO - 12 * MIN, KO - 3 * MIN, 0};
        assertEquals(1, MatchdayTakeover.pick(st, ko, end, now));
        // Nothing of the family's today, or nothing at all: The Cover stays.
        assertEquals(-1, MatchdayTakeover.pick(new int[] {MatchdayTakeover.BEFORE}, new long[] {KO + 300 * MIN}, new long[] {0}, now));
        assertEquals(-1, MatchdayTakeover.pick(new int[0], new long[0], new long[0], now));
        assertEquals(-1, MatchdayTakeover.pick(null, new long[0], new long[0], now));
    }

    @Test public void theCountToKickOff() {
        assertEquals(43, MatchdayTakeover.minutesTo(KO, KO - 43 * MIN));
        assertEquals(43, MatchdayTakeover.minutesTo(KO, KO - 43 * MIN + 20_000L));
        assertEquals(1, MatchdayTakeover.minutesTo(KO, KO - 1_000L));
        assertEquals(0, MatchdayTakeover.minutesTo(KO, KO));
        assertEquals(0, MatchdayTakeover.minutesTo(KO, KO + 5 * MIN));
    }
}
