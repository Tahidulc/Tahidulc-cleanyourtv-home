package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/**
 * The veil behind a title page's trailer, its pure parts: the box blur (a flat page stays flat, a bright spot spreads
 * evenly and keeps its light, nothing wraps round, the edges hold), the dim (colour darkened, opacity kept), the small
 * picture's size, the ease and the lift, and the timing in and out (from wherever it was, never jumping).
 */
public class TrailerVeilTest {
    private static int grey(int v) {
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    @Test public void aFlatPageStaysFlat() {
        int[] px = new int[40 * 30];
        Arrays.fill(px, 0xFF336699);
        TrailerVeil.blur(px, 40, 30, TrailerVeil.RADIUS, TrailerVeil.PASSES);
        for (int c : px) assertEquals(0xFF336699, c);
    }

    @Test public void aBrightSpotSpreadsEvenlyAndKeepsItsLight() {
        int w = 41, h = 41;
        int[] px = new int[w * h];
        Arrays.fill(px, grey(0));
        for (int y = 19; y <= 21; y++) for (int x = 19; x <= 21; x++) px[y * w + x] = grey(255);
        long before = 0;
        for (int c : px) before += c & 0xFF;
        TrailerVeil.blur(px, w, h, 3, 3);
        long after = 0;
        for (int c : px) after += c & 0xFF;
        // Its light kept, give or take the rounding.
        assertTrue("its light kept: " + after + " of " + before, Math.abs(after - before) <= before / 10);
        int mid = px[20 * w + 20] & 0xFF, near = px[20 * w + 23] & 0xFF;
        assertTrue("dimmer than it was", mid < 255);
        assertTrue("spread round it", near > 0);
        assertTrue("brightest in the middle", mid >= near);
        // The same on both sides, across and down.
        assertEquals(px[20 * w + 17], px[20 * w + 23]);
        assertEquals(px[17 * w + 20], px[23 * w + 20]);
        assertTrue(Math.abs((px[20 * w + 23] & 0xFF) - (px[23 * w + 20] & 0xFF)) <= 1);
        // Far away: nothing (it doesn't wrap round the edges).
        assertEquals(0, px[0] & 0xFF);
        assertEquals(0, px[w - 1] & 0xFF);
        assertEquals(0xFF, px[0] >>> 24);
    }

    @Test public void theEdgesHoldAndNothingRunsPastThem() {
        int w = 16, h = 4;
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = x < w / 2 ? grey(0) : grey(200);
        TrailerVeil.blur(px, w, h, 2, 2);
        assertEquals(0, px[0] & 0xFF);
        assertEquals(200, px[w - 1] & 0xFF);
        for (int x = 1; x < w; x++) assertTrue("an even ramp", (px[x] & 0xFF) >= (px[x - 1] & 0xFF));
        // Nothing asked for: as it was.
        int[] same = {1, 2, 3, 4};
        TrailerVeil.blur(same, 2, 2, 0, 3);
        assertEquals(Arrays.toString(new int[]{1, 2, 3, 4}), Arrays.toString(same));
    }

    @Test public void theDimDarkensTheColourAndKeepsItsOpacity() {
        int[] px = {0xFFFFFFFF, 0x80C86432, 0xFF000000};
        TrailerVeil.dim(px, 0.5f);
        assertEquals(0xFF7F7F7F, px[0]);
        assertEquals(0x80643219, px[1]);
        assertEquals(0xFF000000, px[2]);
        int[] one = {0xFF123456};
        TrailerVeil.dim(one, 1f);
        assertEquals(0xFF123456, one[0]);
    }

    @Test public void theSmallPictureIsAnEighth() {
        assertEquals(240, TrailerVeil.small(1920));
        assertEquals(135, TrailerVeil.small(1080));
        assertEquals(1, TrailerVeil.small(3));
        assertEquals(1, TrailerVeil.small(0));
    }

    @Test public void theEaseAndTheLift() {
        assertEquals(0f, TrailerVeil.ease(0f), 0f);
        assertEquals(1f, TrailerVeil.ease(1f), 0f);
        assertEquals(1f, TrailerVeil.ease(2f), 0f);
        assertTrue("quick to start", TrailerVeil.ease(0.5f) > 0.8f);
        for (float t = 0.05f; t <= 1f; t += 0.05f) assertTrue(TrailerVeil.ease(t) >= TrailerVeil.ease(t - 0.05f));
        assertEquals(1f, TrailerVeil.lift(0f), 0f);
        assertEquals(1.06f, TrailerVeil.lift(1f), 1e-6f);
        assertEquals(1.03f, TrailerVeil.lift(0.5f), 1e-6f);
        assertEquals(1.06f, TrailerVeil.lift(3f), 1e-6f);
        assertEquals(320L, TrailerVeil.MS);
    }

    @Test public void itFadesInAndOutFromWhereverItWas() {
        TrailerVeil v = new TrailerVeil();
        assertEquals(0f, v.value(0), 0f);
        assertFalse(v.target());
        v.to(true, 1000);
        assertTrue(v.target());
        assertEquals(0f, v.value(1000), 0f);
        assertTrue(v.moving(1100));
        float mid = v.value(1000 + TrailerVeil.MS / 2);
        assertTrue(mid > 0.5f && mid < 1f);
        assertEquals(1f, v.value(1000 + TrailerVeil.MS), 0f);
        assertFalse(v.moving(1000 + TrailerVeil.MS));
        // Asked again on its way: it carries on, no restart.
        TrailerVeil w = new TrailerVeil();
        w.to(true, 0);
        float at = w.value(100);
        w.to(true, 100);
        assertEquals(at, w.value(100), 0f);
        // Back out half-way: from where it was, no jump, in its share of the time.
        float there = w.value(100);
        w.to(false, 100);
        assertFalse(w.target());
        assertEquals(there, w.value(100), 1e-6f);
        assertTrue(w.value(150) < there);
        long back = Math.round(TrailerVeil.MS * there);
        assertEquals(0f, w.value(100 + back), 0f);
        assertFalse(w.moving(100 + back));
        // At once.
        w.jump(true);
        assertEquals(1f, w.value(0), 0f);
        assertFalse(w.moving(0));
        w.to(true, 5);
        assertFalse("already there", w.moving(5));
    }
}
