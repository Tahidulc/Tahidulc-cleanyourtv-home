package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The TV's squeeze-back (MatchWindow): the picture's window two thirds of the screen at a margin top left, the squeeze one
 * scale about a fixed point all the way, back to the whole screen at 0; the panels each tab shows. The glass's still
 * (GlassBackdrop): blurred, toned, opaque.
 */
public class MatchWindowTest {
    @Test public void theWindowOnAFullHdScreen() {
        assertArrayEquals(new int[]{40, 40, 1320, 760}, MatchWindow.window(1920, 1080));
        assertEquals(2f / 3f, MatchWindow.scale(1920, 1080), 1e-6f);
        float[] q = MatchWindow.at(1920, 1080, 1f, new float[3]);
        assertEquals(2f / 3f, q[0], 1e-5f);
        assertEquals(120f, q[1], 1e-3f);
        assertEquals(120f, q[2], 1e-3f);
        assertArrayEquals(new float[]{40, 40, 1320, 760}, MatchWindow.rect(1920, 1080, 1f, new float[4]), 1e-2f);
    }

    @Test public void theWindowOnA4kScreen() {
        assertArrayEquals(new int[]{80, 80, 2640, 1520}, MatchWindow.window(3840, 2160));
        assertEquals(2f / 3f, MatchWindow.scale(3840, 2160), 1e-6f);
        float[] q = MatchWindow.at(3840, 2160, 1f, new float[3]);
        assertEquals(240f, q[1], 1e-3f);
        assertArrayEquals(new float[]{80, 80, 2640, 1520}, MatchWindow.rect(3840, 2160, 1f, new float[4]), 2e-2f);
    }

    @Test public void backToTheWholeScreenAtZeroAndThePivotHeldAllTheWay() {
        assertArrayEquals(new float[]{0, 0, 1920, 1080}, MatchWindow.rect(1920, 1080, 0f, new float[4]), 1e-3f);
        assertArrayEquals(new float[]{0, 0, 3840, 2160}, MatchWindow.rect(3840, 2160, 0f, new float[4]), 1e-3f);
        float[] q = MatchWindow.at(1920, 1080, 0f, new float[3]);
        assertEquals(1f, q[0], 0f);
        // half way: half the scale, the same fixed point, the window's shape the screen's
        float[] h = MatchWindow.at(1920, 1080, 0.5f, new float[3]);
        assertEquals(5f / 6f, h[0], 1e-5f);
        assertEquals(120f, h[1], 1e-3f);
        float[] r = MatchWindow.rect(1920, 1080, 0.5f, new float[4]);
        assertEquals(16f / 9f, (r[2] - r[0]) / (r[3] - r[1]), 1e-3f);
        // out of range: held at the ends
        assertArrayEquals(new float[]{40, 40, 1320, 760}, MatchWindow.rect(1920, 1080, 2f, new float[4]), 1e-2f);
        assertArrayEquals(new float[]{0, 0, 1920, 1080}, MatchWindow.rect(1920, 1080, -1f, new float[4]), 1e-3f);
    }

    @Test public void eachTabsPanelsBesideAndUnder() {
        assertArrayEquals(new String[]{MatchCentreView.STATS, MatchCentreView.OTHERS}, MatchWindow.panels(MatchCentreView.OVERVIEW));
        assertArrayEquals(new String[]{MatchCentreView.STATS, MatchCentreView.TIMELINE}, MatchWindow.panels(MatchCentreView.STATS));
        assertArrayEquals(new String[]{MatchCentreView.LINEUPS, MatchCentreView.OTHERS}, MatchWindow.panels(MatchCentreView.LINEUPS));
        assertArrayEquals(new String[]{MatchCentreView.TABLE, MatchCentreView.OTHERS}, MatchWindow.panels(MatchCentreView.TABLE));
        assertArrayEquals(new String[]{MatchCentreView.OTHERS, MatchCentreView.TIMELINE}, MatchWindow.panels(MatchCentreView.OTHERS));
        assertArrayEquals(new String[]{MatchCentreView.TIMELINE, MatchCentreView.OTHERS}, MatchWindow.panels(MatchCentreView.TIMELINE));
    }

    @Test public void okGoesRoundTheTvsShapes() {
        assertEquals(MatchCentreView.TV_FULL, MatchCentreView.nextShape(MatchCentreView.TV_PIP));
        assertEquals(MatchCentreView.TV_COMPACT, MatchCentreView.nextShape(MatchCentreView.TV_FULL));
        assertEquals(MatchCentreView.TV_PIP, MatchCentreView.nextShape(MatchCentreView.TV_COMPACT));
    }

    @Test public void theStillIsBlurredAndToned() {
        int w = GlassBackdrop.SMALL_W, h = GlassBackdrop.SMALL_H;
        int[] px = new int[w * h], tmp = new int[w * h];
        // white on the left half, black on the right: the edge softened across, the far sides as they were
        for (int y = 0; y < h; y++) for (int x = 0; x < w / 2; x++) px[y * w + x] = 0xFFFFFFFF;
        GlassBackdrop.blur(px, tmp, w, h, GlassBackdrop.RADIUS, GlassBackdrop.PASSES);
        int row = (h / 2) * w, edge = px[row + w / 2] & 0xFF;
        assertTrue((px[row] & 0xFF) >= 240);
        assertTrue((px[row + w - 1] & 0xFF) <= 10);
        assertTrue(edge > 80 && edge < 180);
        for (int x = 1; x < w; x++) assertTrue((px[row + x] & 0xFF) <= (px[row + x - 1] & 0xFF));
        // toned: opaque, darker, a strong colour taken toward grey
        int[] one = {0xFFFF0000};
        GlassBackdrop.tone(one);
        int r = (one[0] >> 16) & 0xFF, g = (one[0] >> 8) & 0xFF;
        assertEquals(0xFF, one[0] >>> 24);
        assertTrue(r < 160 && r > 100);
        assertTrue(g > 0);
    }
}
