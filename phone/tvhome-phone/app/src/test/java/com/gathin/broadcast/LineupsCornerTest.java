package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Where the line-ups go before a game (LineupsCorner), the cover (LineupsIntro) and every line-ups page (LineupsCard):
 * the bottom-left corner of the safe area; smaller, in proportion, only where they would take more than 55 % of the
 * screen's width or half its height, never with their words under 22 pixels at 1080 lines; just above a board in that
 * corner, else right of it. Pure.
 */
public class LineupsCornerTest {
    private static final float E = 1e-4f;

    // ---- the size ------------------------------------------------------------------------------------------------------

    @Test public void smallEnoughItKeepsItsOwnSize() {
        // the card: 616 x 204 at 1080 lines, a third of the width, a fifth of the height
        float k = LineupsCard.scaleFor(1920);
        assertEquals(k, LineupsCard.fit(k, 1920, 1080), E);
        assertEquals(k, LineupsCorner.fit(k, 100, 100, 10, 1920, 1080), E);
        // never larger than its own size, however much room
        assertEquals(0.5f, LineupsCorner.fit(0.5f, 100, 100, 10, 3840, 2160), E);
    }

    @Test public void tooTallItIsScaledDownInProportionToHalfTheHeight() {
        // the cover: 0.85 of 660 x 760 is 646 high at 1080 lines, more than half: 540 high
        float s = LineupsCorner.fit(LineupsIntro.scaleFor(1920), LineupsIntro.W, LineupsIntro.H, LineupsIntro.COUNTDOWN_PX, 1920, 1080);
        assertEquals(540f, LineupsIntro.H * s, 0.01f);
        assertTrue(LineupsIntro.W * s <= 1920 * LineupsCorner.MAX_W);
        // the same share at 720 lines
        s = LineupsCorner.fit(LineupsIntro.scaleFor(1280), LineupsIntro.W, LineupsIntro.H, LineupsIntro.COUNTDOWN_PX, 1280, 720);
        assertEquals(360f, LineupsIntro.H * s, 0.01f);
    }

    @Test public void tooWideItIsScaledDownInProportionTo55PerCentOfTheWidth() {
        float s = LineupsCorner.fit(1f, 1600, 200, 60, 1920, 1080);
        assertEquals(1920 * 0.55f, 1600 * s, 0.01f);
        // both too wide and too tall: the tighter of the two
        s = LineupsCorner.fit(1f, 1600, 900, 60, 1920, 1080);
        assertEquals(Math.min(1920 * 0.55f / 1600, 540f / 900), s, E);
    }

    @Test public void neverSoSmallThatItsWordsReadUnder22PixelsAt1080Lines() {
        // words 40 design pixels: never under 22 / 40 at 1080 lines (11 / 40 at 540), however tall
        assertEquals(22f / 40f, LineupsCorner.fit(1f, 500, 4000, 40, 1920, 1080), E);
        assertEquals(11f / 40f, LineupsCorner.fit(1f, 500, 4000, 40, 960, 540), E);
        // words already under 22 pixels at its own size: never made smaller than that size (the card's names)
        assertEquals(0.5f, LineupsCorner.fit(0.5f, 500, 4000, 17, 1920, 1080), E);
        // the cover's countdown stays at 22 pixels or more at 1080 lines
        float s = LineupsCorner.fit(LineupsIntro.scaleFor(1920), LineupsIntro.W, LineupsIntro.H, LineupsIntro.COUNTDOWN_PX, 1920, 1080);
        assertTrue(LineupsIntro.COUNTDOWN_PX * s >= LineupsCorner.MIN_TEXT);
    }

    // ---- the place -----------------------------------------------------------------------------------------------------

    @Test public void theBottomLeftCornerOfTheSafeArea() {
        // no board, or a board at the top right
        assertArrayEquals2(new int[]{96, 1080 - 54 - 204}, LineupsCorner.at(1920, 1080, 0, 0, 0, 0, 616, 204));
        assertArrayEquals2(new int[]{96, 1080 - 54 - 204}, LineupsCorner.at(1920, 1080, 1920 - 96 - 400, 54, 400, 90, 616, 204));
        // a board at the top left, at the bottom right: the corner as well
        assertArrayEquals2(new int[]{96, 1080 - 54 - 204}, LineupsCorner.at(1920, 1080, 96, 54, 400, 90, 616, 204));
        assertArrayEquals2(new int[]{96, 1080 - 54 - 204}, LineupsCorner.at(1920, 1080, 1920 - 96 - 400, 1080 - 54 - 90, 400, 90, 616, 204));
    }

    @Test public void aBoardInThatCornerHasItJustAboveTheBoard() {
        int bl = 96, bw = 400, bh = 90, bt = 1080 - 54 - bh, w = 616, h = 204;
        int[] at = LineupsCorner.at(1920, 1080, bl, bt, bw, bh, w, h);
        int g = LineupsCorner.gap(1080);
        assertEquals(96, at[0]);
        assertEquals(bt - g, at[1] + h);
        assertFalse(PopUps.overlaps(at[0], at[1], w, h, bl - g, bt - g, bw + 2 * g, bh + 2 * g));
        // a board along the foot's middle reaching into the corner too
        at = LineupsCorner.at(1920, 1080, 400, 900, 700, 120, w, h);
        assertEquals(900 - g, at[1] + h);
    }

    @Test public void theGapAboveTheBoardIsTightForTheCoverToo() {
        int bl = 96, bw = 400, bh = 90, bt = 1080 - 54 - bh, w = 469, h = 540;
        int[] at = LineupsCorner.at(1920, 1080, bl, bt, bw, bh, w, h);
        int gap = bt - (at[1] + h);
        assertTrue("gap " + gap, gap > 0 && gap <= 14);
    }

    @Test public void withNoRoomAboveTheBoardItGoesRightOfIt() {
        // a tall board in the corner: no room over it inside the safe area
        int bl = 96, bw = 400, bh = 700, bt = 1080 - 54 - bh, w = 469, h = 540;
        int[] at = LineupsCorner.at(1920, 1080, bl, bt, bw, bh, w, h);
        int g = LineupsCorner.gap(1080);
        assertEquals(bl + bw + g, at[0]);
        assertEquals(1080 - 54, at[1] + h);
        assertFalse(PopUps.overlaps(at[0], at[1], w, h, bl - g, bt - g, bw + 2 * g, bh + 2 * g));
        assertTrue(at[0] + w <= 1920 - 96);
    }

    @Test public void theCardGoesWhereTheCoverWent() {
        float k = LineupsCard.fit(LineupsCard.scaleFor(1920), 1920, 1080);
        int[] size = LineupsCard.size(k);
        for (int[] b : new int[][]{{1920 - 96 - 400, 54, 400, 90}, {96, 1080 - 54 - 90, 400, 90}, {96, 54, 400, 90}}) {
            int[] at = LineupsCard.corner(1920, 1080, b[0], b[1], b[2], b[3], k);
            assertArrayEquals2(LineupsCorner.at(1920, 1080, b[0], b[1], b[2], b[3], size[0], size[1]), at);
            assertEquals(96, at[0]);
            assertFalse(PopUps.overlaps(at[0], at[1], size[0], size[1], b[0], b[1], b[2], b[3]));
        }
    }

    private static void assertArrayEquals2(int[] want, int[] got) {
        assertEquals(java.util.Arrays.toString(want), java.util.Arrays.toString(got));
    }
}
