package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Coming up's player photos fill their half of the picture (ComingUpArt.fillRect): as tall as the picture, standing on
 * its foot, never narrower than the half, centred across it.
 */
public class ComingUpFillTest {
    private static final float E = 1e-3f;

    @Test public void aTallCutOutIsAsTallAsThePictureAndStandsOnItsFoot() {
        // a 200 x 400 cut-out in a 200 x 230 half
        float[] f = ComingUpArt.fillRect(200, 400, 0, 0, 200, 230);
        assertEquals(230f, f[3], E);
        assertTrue("tall enough to fill the picture", f[3] - f[1] >= 230f * 0.98f - E);
        assertTrue("widened past fitting the height alone, but the head kept in", f[2] - f[0] > 200f * 230f * 0.98f / 400f
                && f[3] - f[1] <= 230f * 1.25f + E);
    }

    @Test public void aSquareHeadshotFillsTheHalfAndIsCentred() {
        float[] f = ComingUpArt.fillRect(260, 190, 10, 0, 210, 230);
        assertEquals(230f, f[3], E);
        assertTrue(f[3] - f[1] >= 230f * 0.98f - E);
        assertEquals(110f, (f[0] + f[2]) / 2f, E);
    }

    @Test public void aNarrowFullLengthPhotoIsWidenedOnlySoFarThatTheHeadStaysIn() {
        float[] f = ComingUpArt.fillRect(100, 300, 0, 0, 200, 230);
        assertEquals(230f, f[3], E);
        assertTrue("never more than a quarter taller than the picture", f[3] - f[1] <= 230f * 1.25f + E);
        assertTrue("wider than fitting the height alone", f[2] - f[0] > 100f * 230f * 0.98f / 300f);
    }
}
