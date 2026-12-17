package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The stacked boards' pure sums (Holographic Cyber Glass): their layout from their width and height, words set to fit, the glass's tints. */
public class StackedBoardTest {
    private static final float EDGE = 0.045f, ROUND = 0.075f;

    @Test public void itsPartsShareItsHeightAndFitInside() {
        for (float[] wh : new float[][]{{400, 150}, {900, 80}, {180, 260}, {60, 30}, {2400, 600}}) {
            StackedBoard.Geo g = StackedBoard.geo(wh[0], wh[1], EDGE, ROUND);
            String at = wh[0] + "x" + wh[1];
            assertEquals(at, g.b - g.t, g.headH + 2f * g.rowH + g.tabH, 1e-3f);
            assertEquals(at, g.row2B, g.headB + 2f * g.rowH, 1e-3f);
            assertTrue(at, g.l >= 0f && g.r <= wh[0] && g.t >= 0f && g.b <= wh[1]);
            assertTrue(at, g.l < g.crestR && g.crestR <= g.codeL && g.codeL <= g.codeR && g.codeR <= g.ruleX && g.ruleX < g.r);
            assertTrue(at, g.scoreCx > g.ruleX && g.scoreCx < g.r);
            assertTrue(at, g.hair >= 1f && g.hair <= Math.max(1f, wh[1] * 0.01f));
            assertTrue(at, g.logoH <= g.headH && g.logoH <= (g.r - g.l) * 0.11f + 1e-3f);
            assertEquals(at, g.rowH * 2f, g.rowFoot(2) - g.rowTop(1), 1e-3f);
        }
    }

    @Test public void everythingGrowsWithItsOwnSideAlone() {
        StackedBoard.Geo a = StackedBoard.geo(400, 150, EDGE, ROUND);
        StackedBoard.Geo tall = StackedBoard.geo(400, 300, EDGE, ROUND);
        StackedBoard.Geo wide = StackedBoard.geo(800, 150, EDGE, ROUND);
        // twice as tall: the rows, the words, the clock and the radius twice as big
        assertEquals(a.rowH * 2f, tall.rowH, 1e-2f);
        assertEquals(a.codeSize * 2f, tall.codeSize, 1e-2f);
        assertEquals(a.scoreSize * 2f, tall.scoreSize, 1e-2f);
        assertEquals(a.clockSize * 2f, tall.clockSize, 1e-2f);
        assertEquals(a.radius * 2f, tall.radius, 1e-2f);
        // twice as wide: the same height of everything, the codes' room the wider
        assertEquals(a.rowH, wide.rowH, 1e-3f);
        assertEquals(a.codeSize, wide.codeSize, 1e-3f);
        assertEquals(a.crestR - a.l, wide.crestR - wide.l, 1e-3f);
        assertTrue(wide.codeR - wide.codeL > (a.codeR - a.codeL) + 350f);
        assertTrue(wide.tabMost > a.tabMost * 1.9f);
    }

    @Test public void aNarrowBoardKeepsRoomForItsCodes() {
        // narrower than its rows need: the crest and the score share it, never more than their part of it
        StackedBoard.Geo g = StackedBoard.geo(120, 200, EDGE, ROUND);
        float pw = g.r - g.l;
        assertTrue(g.crestR - g.l <= pw * StackedBoard.MOST + 1e-3f);
        assertTrue(g.r - g.ruleX <= pw * StackedBoard.MOST + 1e-3f);
        assertTrue(g.codeR - g.codeL > pw * 0.2f);
    }

    @Test public void wordsAreSetSmallerOnlyWhenTheyWouldNotFit() {
        assertEquals(40f, StackedBoard.fit(40f, 100f, 120f), 0f);
        assertEquals(40f, StackedBoard.fit(40f, 120f, 120f), 0f);
        assertEquals(20f, StackedBoard.fit(40f, 200f, 100f), 1e-4f);
        // in proportion, so they then fit exactly
        float s = StackedBoard.fit(40f, 173f, 101f);
        assertEquals(101f, 173f * s / 40f, 1e-3f);
        // never under MIN_FIT of their size; nothing to fit or no room: as they are
        assertEquals(40f * StackedBoard.MIN_FIT, StackedBoard.fit(40f, 10_000f, 10f), 1e-4f);
        assertEquals(40f, StackedBoard.fit(40f, 0f, 10f), 0f);
        assertEquals(40f, StackedBoard.fit(40f, 50f, 0f), 0f);
    }

    @Test public void itsWidthFollowsItsHeightAndItsWordsOnly() {
        float a = StackedBoard.natural(60f, EDGE, 1.9f, 6f), b = StackedBoard.natural(120f, EDGE, 1.9f, 6f);
        assertEquals(a * 2f, b, 1e-2f);
        // longer codes: wider; a long competition name widens it no more than half as much again as its rows
        assertTrue(StackedBoard.natural(60f, EDGE, 2.4f, 6f) > a);
        float rows = StackedBoard.natural(60f, EDGE, 1.9f, 0f);
        assertTrue(StackedBoard.natural(60f, EDGE, 1.9f, 99f) <= (rows - 2f * 60f * EDGE) * 1.5f + 2f * 60f * EDGE + 1e-2f);
        // drawn at its own width, its codes fit at their size
        StackedBoard.Geo g = StackedBoard.geo(a, 60f, EDGE, ROUND);
        assertTrue(1.9f * g.codeSize <= g.codeR - g.codeL + 0.5f);
    }

    @Test public void theGlassKeepsAKitsColourAsFarAsWhiteReadsOnIt() {
        // a deep red reads already: its own colour
        assertEquals(0xFFC8102E, StackedBoard.glassTint(0xC8102E));
        for (int kit : new int[]{0xFF6CABDD, 0xFFFFFFFF, 0xFFF5C518, 0xFF8FD400, 0xFFC8102E, 0xFF000000, 0xFF1B458F}) {
            int t = StackedBoard.glassTint(kit);
            String what = Integer.toHexString(kit);
            assertEquals(what, 0xFF, t >>> 24);
            assertTrue(what, BoardColours.contrast(0xFFFFFFFF, t) >= StackedBoard.LARGE);
        }
        // a sky blue stays blue: its blue the strongest, not taken all the way to the deep
        int sky = StackedBoard.glassTint(0x6CABDD);
        assertTrue((sky & 0xFF) > ((sky >> 16) & 0xFF) + 40);
        assertTrue(BoardColours.luminance(sky) > BoardColours.luminance(StackedBoard.DEEP) * 3f);
    }

    @Test public void theClockTabIsAsWideAsItsWordsWithinItsBounds() {
        StackedBoard.Geo g = StackedBoard.geo(400, 150, EDGE, ROUND);
        assertEquals(g.crestR - g.l, StackedBoard.tabWidth(g, 0f), 1e-3f);
        assertEquals(g.tabMost, StackedBoard.tabWidth(g, 10_000f), 1e-3f);
        float mid = g.crestR - g.l + 40f;
        assertEquals(mid + g.tabH * 0.7f, StackedBoard.tabWidth(g, mid), 1e-3f);
    }

    @Test public void wordsAreWhiteWhereWhiteReadsElseNearBlack() {
        for (int ground : new int[]{0xFFC8102E, 0xFF6CABDD, 0xFFFFFFFF, 0xFFF5C518, 0xFF1B458F, 0xFF000000, 0xFF8FD400, 0xFFF0483E, 0xFF7A7A7A}) {
            String what = Integer.toHexString(ground);
            int ink = StackedBoard.inkOn(ground, TextInk.MIN);
            assertTrue(what, ink == TextInk.WHITE || ink == TextInk.NEAR_BLACK || ink == 0xFF000000);
            // whichever it is, it reads at 4.5 to 1 (a middling grey's pure black)
            assertTrue(what, BoardColours.contrast(ink, ground) >= TextInk.MIN);
            // white first: where white reads, white
            if (BoardColours.contrast(TextInk.WHITE, ground) >= TextInk.MIN) assertEquals(what, TextInk.WHITE, ink);
        }
        assertEquals(TextInk.WHITE, StackedBoard.inkOn(0xFFC8102E, TextInk.MIN));
        assertEquals(TextInk.NEAR_BLACK, StackedBoard.inkOn(0xFFFFFFFF, TextInk.MIN));
        assertEquals(TextInk.NEAR_BLACK, StackedBoard.inkOn(0xFF6CABDD, TextInk.MIN));
        // for large heavy words (3 to 1) a sky blue still takes white... only where white reads at 3
        assertEquals(BoardColours.contrast(TextInk.WHITE, 0xFF8FD400) >= 3 ? TextInk.WHITE : TextInk.NEAR_BLACK,
                StackedBoard.inkOn(0xFF8FD400, StackedBoard.LARGE));
    }

    @Test public void everyCompetitionsHeaderTakesItsWhiteNameAndIcon() {
        for (CompBug.Kind k : CompBug.Kind.values()) {
            int head = StackedBoard.headGround(KitBoards.skyColour(k, null, null));
            assertEquals(k.name(), 0xFF, head >>> 24);
            assertTrue(k.name(), BoardColours.contrast(TextInk.WHITE, head) >= TextInk.MIN);
        }
        for (String[] c : new String[][]{{"eng.1", "Premier League"}, {"uefa.champions", "UEFA Champions League"}, {"esp.1", "LaLiga"},
                {"ita.1", "Serie A"}, {"eng.fa", "FA Cup"}, {"ger.1", "Bundesliga"}, {"", "Some Cup"}}) {
            int head = StackedBoard.headGround(KitBoards.skyColour(null, c[0], c[1]));
            assertTrue(c[1], BoardColours.contrast(TextInk.WHITE, head) >= TextInk.MIN);
        }
        // the Premier League keeps the Sky boards' royal blue as it is (white reads on it already)
        assertEquals(KitBoards.SKY_PREMIER, StackedBoard.headGround(KitBoards.skyColour(CompBug.Kind.PL, "eng.1", "Premier League")));
        // a deep colour kept, a light one deepened in its own hue
        assertEquals(0xFF0A1A4F, StackedBoard.headGround(0xFF0A1A4F));
        int coral = StackedBoard.headGround(0xFFF0483E);
        assertTrue(((coral >> 16) & 0xFF) > ((coral >> 8) & 0xFF) * 2);
    }
}
