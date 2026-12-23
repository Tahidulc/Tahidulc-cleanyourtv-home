package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The guide read again after a read that failed, while a channel plays: when (a quarter of an hour, half an hour, then
 * hourly), only on a line measured at three times what the stream takes with a healthy buffer, and let go of once that
 * buffer drains. A read that worked, a film, or a stream that doesn't measure the line: never beside the picture.
 */
public class GuideRetryTest {
    private static final long MIN = 60_000L, T = 1_800_000_000_000L;

    @Test public void theRetriesComeAQuarterHalfThenAWholeHourOn() {
        assertEquals("never failed: never", Long.MAX_VALUE, Library.guideRetryAt(0, 0));
        assertEquals(Long.MAX_VALUE, Library.guideRetryAt(0, T));
        assertEquals(T + 15 * MIN, Library.guideRetryAt(1, T));
        assertEquals(T + 30 * MIN, Library.guideRetryAt(2, T));
        assertEquals(T + 60 * MIN, Library.guideRetryAt(3, T));
        assertEquals("and hourly from then", T + 60 * MIN, Library.guideRetryAt(9, T));
    }

    @Test public void aRetryIsAlwaysReadAndAnAgeCheckStillOnlyWhenDue() {
        assertNotNull(Library.guideWhy(Library.GUIDE_RETRY, true, true, 10 * MIN, 6));
        assertNull("a routine look at a new guide reads nothing", Library.guideWhy(Library.GUIDE_AGE, true, true, 10 * MIN, 6));
    }

    @Test public void theLineHasRoomAtThreeTimesTheStreamWithAHealthyBuffer() {
        assertTrue(PlayHealth.room(27_000_000L, 9_000_000L, 30_000L));
        assertFalse("twice is not enough", PlayHealth.room(18_000_000L, 9_000_000L, 30_000L));
        assertFalse("a thin buffer", PlayHealth.room(90_000_000L, 9_000_000L, 4_000L));
        assertFalse("no measure of the line (MPEG-TS, a film)", PlayHealth.room(0, 9_000_000L, 30_000L));
        assertFalse("nothing known of the stream", PlayHealth.room(90_000_000L, 0, 30_000L));
    }

    @Test public void theDownloadIsLetGoOfOnceTheBufferHalvesOrRunsLow() {
        assertFalse(PlayHealth.draining(30_000L, 28_000L));
        assertFalse("the ups and downs of a live buffer", PlayHealth.draining(30_000L, 18_000L));
        assertTrue("half gone", PlayHealth.draining(30_000L, 14_000L));
        assertTrue("low, whatever it was", PlayHealth.draining(10_000L, 5_500L));
        assertFalse("nothing said by the player: not for that", PlayHealth.draining(30_000L, -1));
    }

    @Test public void whatThePlayerSaidCountsOnlyWhileItIsNew() {
        long[] clock = {1_000_000L};
        java.util.function.LongSupplier was = PlayHealth.Clock.source;
        PlayHealth.Clock.source = () -> clock[0];
        try {
            PlayHealth.clear();
            assertFalse(PlayHealth.room());
            PlayHealth.minute(40_000_000L, 9_000_000L);
            PlayHealth.buffered(30_000L);
            assertTrue(PlayHealth.room());
            assertEquals(30_000L, PlayHealth.bufferedNow());
            clock[0] += PlayHealth.SECOND_FRESH_MS + 1;
            assertFalse("the player silent for seconds", PlayHealth.room());
            assertEquals(-1, PlayHealth.bufferedNow());
            PlayHealth.buffered(30_000L);
            assertTrue(PlayHealth.room());
            clock[0] += PlayHealth.MINUTE_FRESH_MS + 1;
            PlayHealth.buffered(30_000L);
            assertFalse("the line last measured minutes ago", PlayHealth.room());
            PlayHealth.minute(40_000_000L, 9_000_000L);
            assertTrue(PlayHealth.room());
            PlayHealth.clear();
            assertFalse("live TV let go of", PlayHealth.room());
        } finally {
            PlayHealth.Clock.source = was;
            PlayHealth.clear();
        }
    }
}
