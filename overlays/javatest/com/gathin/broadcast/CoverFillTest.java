package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The logo cover's ground from the picture round the logo (CoverFill): filled inward from the ring alone, so a gradient
 * ring gives that gradient and the logo inside never leaks; a side off the picture made from the one across; which
 * ground (the fill, or frosted glass) from how the readings come back; the fade between fills; and what a reading costs.
 * Made-up pictures only.
 */
public class CoverFillTest {
    private static final int W = CoverFill.COPY_W, H = CoverFill.COPY_H, R = CoverFill.RING;
    private static final int LOGO = 0xFFFF00FF;

    /** A straight gradient at copy pixel (x, y), as a picture would show one: red across, green down, blue both. */
    private static int gradient(float x, float y) {
        int r = Math.round(20 + 5 * x), g = Math.round(220 - 9 * y), b = Math.round(60 + 2 * x + 4 * y);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int channel(int c, int k) {
        return (c >> (16 - 8 * k)) & 0xFF;
    }

    private static boolean nearLogo(int c) {
        return channel(c, 0) > 0xC0 && channel(c, 1) < 0x40 && channel(c, 2) > 0xC0;
    }

    @Test public void aGradientRingFillsAsThatGradientWithNothingOfTheLogo() {
        int[] copy = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                boolean ring = x < R || x >= W - R || y < R || y >= H - R;
                copy[y * W + x] = ring ? gradient(x + 0.5f, y + 0.5f) : LOGO;
            }
        }
        CoverFill f = new CoverFill();
        f.ring(copy);
        int[] out = new int[CoverFill.GW * CoverFill.GH];
        f.fill(out);
        for (int j = 0; j < CoverFill.GH; j++) {
            for (int i = 0; i < CoverFill.GW; i++) {
                int want = gradient(R + i + 0.5f, R + j + 0.5f), got = out[j * CoverFill.GW + i];
                for (int k = 0; k < 3; k++) {
                    assertEquals("cell " + i + "," + j + " channel " + k, channel(want, k), channel(got, k), 2);
                }
                assertFalse(nearLogo(got));
                assertEquals(0xFF, got >>> 24);
            }
        }
        // Smooth: no step between cells larger than the gradient's own.
        for (int j = 0; j < CoverFill.GH; j++) {
            for (int i = 1; i < CoverFill.GW; i++) {
                assertTrue(Math.abs(channel(out[j * CoverFill.GW + i], 0) - channel(out[j * CoverFill.GW + i - 1], 0)) <= 6);
            }
        }
        assertFalse(f.black());
    }

    @Test public void readFromAFrameTheLogoNeverLeaksEvenAtThePicturesEdge() {
        // A 480 x 270 frame in a smooth gradient, a logo (magenta) at the very top right, the cover's region round it.
        int fw = 480, fh = 270;
        int[] frame = new int[fw * fh];
        for (int y = 0; y < fh; y++) {
            for (int x = 0; x < fw; x++) frame[y * fw + x] = gradient(x / 12f, y / 14f);
        }
        // The logo from x 380 to 460, y 0 to 40; the cover's ground a little past it, the ring past that.
        for (int y = 0; y < 40; y++) {
            for (int x = 380; x < 460; x++) frame[y * fw + x] = LOGO;
        }
        float ix0 = 374f / fw, ix1 = 466f / fw, iy0 = -6f / fh, iy1 = 46f / fh;
        float gx = (ix1 - ix0) * R / CoverFill.GW, gy = (iy1 - iy0) * R / CoverFill.GH;
        CoverFill f = new CoverFill();
        // The region reaches past the top: the copy shows the frame from its top only.
        float wy0 = iy0 - gy;
        assertTrue(f.resample(frame, fw, fh, 0f, 0f, 1f, 1f, ix0 - gx, wy0, ix1 + gx, iy1 + gy));
        int[] out = new int[CoverFill.GW * CoverFill.GH];
        f.fill(out);
        for (int c : out) assertFalse("logo leaked: " + Integer.toHexString(c), nearLogo(c));
        // Down the cells green still falls as the picture's does (the sides' gradient carried in; the top made from the bottom).
        int top = channel(out[CoverFill.GW / 2], 1), bottom = channel(out[(CoverFill.GH - 1) * CoverFill.GW + CoverFill.GW / 2], 1);
        assertTrue(top + " over " + bottom, top > bottom);
        // Inside the picture, a side copied at its own size reads as it is (bilinear at the pixels' middles).
        int[] small = new int[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) small[y * W + x] = gradient(x + 0.5f, y + 0.5f);
        assertTrue(f.resample(small, W, H, 0.2f, 0.2f, 0.4f, 0.4f, 0.2f, 0.2f, 0.4f, 0.4f));
        f.fill(out);
        assertEquals(channel(gradient(R + 3.5f, R + 5.5f), 0), channel(out[5 * CoverFill.GW + 3], 0), 2);
    }

    @Test public void aBlackRingIsSeenAndTheAverageTintsTheGlass() {
        int[] copy = new int[W * H];
        java.util.Arrays.fill(copy, 0xFF000000);
        for (int y = R; y < H - R; y++) for (int x = R; x < W - R; x++) copy[y * W + x] = LOGO;
        CoverFill f = new CoverFill();
        f.ring(copy);
        int[] out = new int[CoverFill.GW * CoverFill.GH];
        f.fill(out);
        assertTrue(f.black());
        java.util.Arrays.fill(copy, 0xFF406080);
        f.ring(copy);
        f.fill(out);
        assertFalse(f.black());
        assertEquals(0xFF406080, f.average());
        assertEquals(0xFF406080, out[0]);
    }

    @Test public void theGroundIsTheFillUntilThePictureCantBeReadThenGlass() {
        CoverFill.Chooser c = new CoverFill.Chooser();
        // Before any reading: glass (the logo hidden from the first frame).
        assertEquals(CoverFill.Chooser.GLASS, c.ground());
        assertEquals(CoverFill.Chooser.FILL, c.result(true, 5, false));
        assertEquals(CoverFill.Chooser.EVERY_MS, c.next());
        // A copy that fails: glass at once, tried again now and then; three in a row: no more.
        assertEquals(CoverFill.Chooser.GLASS, c.result(false, 0, false));
        assertEquals(CoverFill.Chooser.AGAIN_MS, c.next());
        assertEquals(CoverFill.Chooser.FILL, c.result(true, 5, false));
        c.result(false, 0, false);
        c.result(false, 0, false);
        assertFalse(c.stopped());
        c.result(false, 0, false);
        assertTrue(c.stopped());
        assertEquals(-1L, c.next());
        assertEquals(CoverFill.Chooser.GLASS, c.ground());

        // Slow: one slow copy is let be, the second is the end of reading on this channel (glass).
        c.reset();
        assertEquals(CoverFill.Chooser.FILL, c.result(true, CoverFill.Chooser.SLOW_MS + 10, false));
        assertEquals(CoverFill.Chooser.FILL, c.result(true, 8, false));
        assertEquals(CoverFill.Chooser.GLASS, c.result(true, CoverFill.Chooser.SLOW_MS + 1, false));
        assertTrue(c.stopped());
        assertTrue(c.why().contains("slow"));

        // Black: a moment of it (a fade to black) keeps the fill; a run of it is a protected picture: glass, looked at
        // now and then, and the fill again on the first reading that isn't black.
        c.reset();
        c.result(true, 5, false);
        for (int i = 1; i < CoverFill.Chooser.BLACK_RUN; i++) assertEquals(CoverFill.Chooser.FILL, c.result(true, 5, true));
        assertEquals(CoverFill.Chooser.EVERY_MS, c.next());
        assertEquals(CoverFill.Chooser.GLASS, c.result(true, 5, true));
        assertEquals(CoverFill.Chooser.AGAIN_MS, c.next());
        assertFalse(c.stopped());
        assertEquals(CoverFill.Chooser.FILL, c.result(true, 5, false));
    }

    @Test public void fillsFadeIntoEachOtherOverTheFade() {
        assertEquals(0f, CoverFill.fade(1000, 1000, 150), 1e-6f);
        assertEquals(0.5f, CoverFill.fade(1075, 1000, 150), 1e-6f);
        assertEquals(1f, CoverFill.fade(1150, 1000, 150), 1e-6f);
        assertEquals(1f, CoverFill.fade(9999, 1000, 150), 1e-6f);
        assertEquals(0f, CoverFill.fade(900, 1000, 150), 1e-6f);
        assertEquals(1f, CoverFill.fade(1000, 1000, 0), 1e-6f);
        int[] a = {0xFF000000, 0xFF204060}, b = {0xFFFFFFFF, 0xFF204060}, out = new int[2];
        CoverFill.mix(a, b, 0.5f, out, 2);
        assertEquals(0xFF808080, out[0]);
        assertEquals(0xFF204060, out[1]);
        CoverFill.mix(a, b, 0f, out, 2);
        assertEquals(0xFF000000, out[0]);
        CoverFill.mix(a, b, 1f, out, 2);
        assertEquals(0xFFFFFFFF, out[0]);
        // Too close to see: not faded to at all.
        int[] c = {0xFF405060}, d = {0xFF445464};
        assertTrue(CoverFill.close(c, d, 1));
        d[0] = 0xFF506070;
        assertFalse(CoverFill.close(c, d, 1));
    }

    @Test public void aReadingCostsLittleAndMakesNothing() {
        // The worker's part of a reading: a copy as PixelCopy gives it, read into the ring, filled inward.
        int[] copy = new int[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) copy[y * W + x] = gradient(x, y) ^ ((x * 31 + y * 17) & 0x0F);
        CoverFill f = new CoverFill();
        int[] out = new int[CoverFill.GW * CoverFill.GH];
        for (int i = 0; i < 3000; i++) {
            f.resample(copy, W, H, 0.1f, 0.1f, 0.3f, 0.2f, 0.1f, 0.1f, 0.3f, 0.2f);
            f.fill(out);
        }
        int n = 2000;
        long before = allocated(), t0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            f.resample(copy, W, H, 0.1f, 0.1f, 0.3f, 0.2f, 0.1f, 0.1f, 0.3f, 0.2f);
            f.fill(out);
        }
        long each = (System.nanoTime() - t0) / n, made = (allocated() - before) / n;
        System.out.println("CoverFill: a reading's fill " + each / 1000 + " us, " + made + " bytes made");
        // Well under a millisecond (a frame is 16 ms; the reading is a few times a second, on its own thread).
        assertTrue("a reading took " + each + " ns", each < 1_000_000L);
        assertEquals(0L, made);
    }

    /** The JVM's count of the bytes this thread has made (com.sun.management.ThreadMXBean). */
    private static long allocated() {
        try {
            Class<?> mf = Class.forName("java.lang.management.ManagementFactory");
            Object bean = mf.getMethod("getThreadMXBean").invoke(null);
            Class<?> api = Class.forName("com.sun.management.ThreadMXBean");
            java.lang.reflect.Method m = api.getMethod("getThreadAllocatedBytes", long.class);
            return (long) m.invoke(bean, Thread.currentThread().getId());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
