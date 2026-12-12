package com.gathin.homefieldtv.prefs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.exoplayer.upstream.DefaultAllocator;

import org.junit.Test;

/**
 * Live TV's first channel as the app starts (PlayerSetup.Cushioned): it starts with two seconds in rather than three
 * quarters of one, so the start's work behind it never stalls it into a five-second wait; Minimal and the larger sizes
 * as the family chose them, and every later start and every start after a stall as before.
 */
public class StartCushionTest {
    @Test public void theStartsCushionForEachSize() {
        int[] normal = PlayerPrefs.bufferMs(true, PlayerPrefs.NORMAL), small = PlayerPrefs.bufferMs(true, PlayerPrefs.SMALL);
        assertEquals(PlayerPrefs.START_CUSHION_MS, PlayerPrefs.startMs(PlayerPrefs.NORMAL, normal));
        assertEquals(PlayerPrefs.START_CUSHION_MS, PlayerPrefs.startMs(PlayerPrefs.SMALL, small));
        // Minimal: the family's own choice of the least wait.
        int[] minimal = PlayerPrefs.bufferMs(true, PlayerPrefs.MINIMAL);
        assertEquals(minimal[2], PlayerPrefs.startMs(PlayerPrefs.MINIMAL, minimal));
        // Large and Very large start later than that already.
        for (int s = PlayerPrefs.LARGE; s <= PlayerPrefs.VERY_LARGE; s++) {
            int[] b = PlayerPrefs.bufferMs(true, s);
            assertEquals(b[2], PlayerPrefs.startMs(s, b));
        }
        // Never more than is kept at least, never more than the wait after a stall.
        for (int s = PlayerPrefs.MINIMAL; s <= PlayerPrefs.VERY_LARGE; s++) {
            int[] b = PlayerPrefs.bufferMs(true, s);
            int start = PlayerPrefs.startMs(s, b);
            assertTrue(start >= b[2] && start <= b[0] && start <= Math.max(b[2], b[3]));
        }
    }

    @Test public void theCushionAsMedia3SeesIt() {
        int[] b = PlayerPrefs.bufferMs(true, PlayerPrefs.NORMAL);
        PlayerSetup.Cushioned c = new PlayerSetup.Cushioned(new DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE), b,
                32 << 20, PlayerPrefs.startMs(PlayerPrefs.NORMAL, b));
        // An MPEG-TS channel (no live offset): two seconds in.
        assertFalse(c.cushioned(750_000, C.TIME_UNSET, 0));
        assertFalse(c.cushioned(1_999_000, C.TIME_UNSET, 0));
        assertTrue(c.cushioned(2_000_000, C.TIME_UNSET, 0));
        // An HLS channel three seconds from live: half of that, as Media3 caps its own.
        assertTrue(c.cushioned(1_500_000, 3_000_000, 0));
        // A full buffer starts whatever it holds.
        assertTrue(c.cushioned(0, C.TIME_UNSET, 32 << 20));
    }
}
