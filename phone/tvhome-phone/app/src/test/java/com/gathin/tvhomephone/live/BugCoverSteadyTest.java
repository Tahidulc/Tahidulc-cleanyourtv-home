package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BugCoverSteadyTest {
    @Test public void aMomentaryLossNeverHidesTheBoard() {
        BugCover.Steady s = new BugCover.Steady();
        long t = 0;
        for (int i = 0; i < 9; i++, t += 300) assertFalse(s.step(true, t)); // 2.7 s gone: still on
        assertFalse(s.step(false, t));
    }

    @Test public void aRealReplayHidesThenComesBack() {
        BugCover.Steady s = new BugCover.Steady();
        long t = 0;
        for (; t <= 3_000; t += 300) s.step(true, t);
        assertTrue(s.step(true, t));
        long back = t;
        for (; t < back + 1_500; t += 300) assertTrue(s.step(false, t));
        assertFalse(s.step(false, t));
    }

    @Test public void aChannelThatFlickersIsLeftAlone() {
        BugCover.Steady s = new BugCover.Steady();
        long t = 0;
        for (int n = 0; n < 4; n++) {
            long from = t;
            for (; t <= from + 3_300; t += 300) s.step(true, t);
            from = t;
            for (; t <= from + 1_800; t += 300) s.step(false, t);
        }
        for (long end = t + 5_000; t < end; t += 300) assertFalse(s.step(true, t));
    }
}
