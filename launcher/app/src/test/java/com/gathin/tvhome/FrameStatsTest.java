package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Home's frames added up for the memory log's minute line (PerfLog). */
public class FrameStatsTest {
    private static final long MS = 1_000_000L;

    @Test public void countsSlowFrozenAndIdleFrames() {
        FrameStats f = new FrameStats();
        for (int i = 0; i < 90; i++) f.add(8 * MS, false);
        for (int i = 0; i < 9; i++) f.add(24 * MS, false);
        f.add(900 * MS, true);
        assertEquals(100, f.frames());
        assertEquals(10, f.slow());
        assertEquals(1, f.idle());
        assertEquals("the top of its 2 ms bucket", 10, f.percentileMs(50));
        assertEquals(10, f.percentileMs(90));
        assertEquals(26, f.percentileMs(95));
        assertEquals(900, f.percentileMs(100));
        assertEquals("frames=100 slow=10(10.0%) frozen=1 p90=10ms worst=900ms idle=1", f.takeLine());
    }

    @Test public void aMinuteWithoutFramesAndTheNextStartsAfresh() {
        FrameStats f = new FrameStats();
        assertEquals("frames=0", f.takeLine());
        f.add(10 * MS, false);
        f.takeLine();
        assertEquals("frames=0", f.takeLine());
        assertEquals(0, f.percentileMs(90));
    }

    @Test public void aFrameJustInBudgetIsNotSlow() {
        FrameStats f = new FrameStats();
        f.add(FrameStats.BUDGET_NS, false);
        f.add(FrameStats.BUDGET_NS + 1, false);
        assertEquals(1, f.slow());
        f.add(-5, false);   // a bad figure is left out
        assertEquals(2, f.frames());
    }

    @Test public void aMinuteOfManyFramesStaysTheSameSmallSize() {
        // A minute at 60 frames a second, and far more: buckets, nothing kept per frame.
        FrameStats f = new FrameStats();
        for (int i = 0; i < 1_000_000; i++) f.add((i % 40) * MS, i % 2 == 0);
        assertEquals(1_000_000, f.frames());
        String line = f.takeLine();
        assertTrue(line, line.startsWith("frames=1000000 slow="));
        assertTrue(line, line.endsWith(" worst=39ms idle=500000"));
    }
}
