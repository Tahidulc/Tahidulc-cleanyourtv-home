package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gathin.homefieldtv.engine.RowClock;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Home, Movies and TV Shows moving lighter and their posters sooner: the page's picture behind it follows the remote once it
 * rests (not on every press), the posters a press of Down or Up brings into sight read ahead, decodes never wait behind a
 * download, a trailer's frames counted apart from the page's, and the memory log saying when every card in sight is shown.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class SmoothRowsTest {
    @Test public void theGroundFollowsOnlyOnceTheRemoteRests() {
        assertTrue("the page's first picture at once", EditorialPage.groundAtOnce(true, false, false));
        assertTrue("Lite shows a colour while moving anyway", EditorialPage.groundAtOnce(false, true, false));
        assertTrue("tests draw at once", EditorialPage.groundAtOnce(false, false, true));
        assertFalse("Full, moving: after a rest", EditorialPage.groundAtOnce(false, false, false));
        assertEquals(Ground.REST_MS, EditorialPage.GROUND_REST_MS);
    }

    @Test public void downBringsTheNextRowsPicturesFirst() {
        int[] counts = {10, 10, 10, 10};
        int[] focus = {0, 3, 0, 8};
        List<int[]> a = EditorialPage.rowsAhead(1, counts, focus, 6);
        // The next row's wide card, then the one above's, then the posters two down and above.
        assertArrayEquals(new int[]{2, 0, 1}, a.get(0));
        assertArrayEquals(new int[]{0, 0, 1}, a.get(1));
        assertArrayEquals(new int[]{3, 8, 0}, a.get(2));
        assertArrayEquals(new int[]{3, 9, 0}, a.get(3));
        assertArrayEquals(new int[]{0, 0, 0}, a.get(4));
        assertEquals(2 + 2 + 6, a.size());
    }

    @Test public void theCarouselReadsTheFirstRows() {
        List<int[]> a = EditorialPage.rowsAhead(-1, new int[]{5, 2}, new int[]{0, 0}, 6);
        assertArrayEquals(new int[]{0, 0, 1}, a.get(0));
        // Row 1's posters, both of them; nothing above the carousel.
        assertEquals(3, a.size());
        assertArrayEquals(new int[]{1, 1, 0}, a.get(2));
    }

    @Test public void lightReadsOnlyTheWideCardsAndEmptyRowsNothing() {
        List<int[]> a = EditorialPage.rowsAhead(0, new int[]{4, 0, 4}, new int[]{9, 0, -1}, 0);
        assertEquals("row 1 empty, row 2 not in sight of a press, no posters in Light", 0, a.size());
        a = EditorialPage.rowsAhead(1, new int[]{4, 4, 4}, new int[]{9, 0, -1}, 0);
        assertEquals(2, a.size());
        assertArrayEquals("focus past the end held to the last card", new int[]{0, 3, 1}, a.get(1));
    }

    @Test public void decodesNeverWaitBehindDownloads() {
        assertEquals(2, Pics.decodes(1));
        assertEquals(2, Pics.decodes(2));
        assertEquals(3, Pics.decodes(4));
        assertEquals(3, Pics.decodes(8));
        for (int c = 1; c <= 8; c++) assertEquals(Pics.decodes(c) + 2, Pics.threads(c));
    }

    @Test public void aTrailersFramesAreCountedApart() {
        assertEquals("Home", FrameStats.tagged("Home", false));
        assertEquals("HomeTrailer", FrameStats.tagged("Home", true));
    }

    @Test public void theGuidesPicturesLineGivesDecodeTimes() {
        assertEquals(0, ProgrammePictures.perRead(5_000_000, 0));
        assertEquals(5, ProgrammePictures.perRead(10_000_000, 2));
    }

    @Test public void theRowsLineIsWrittenWhenEveryCardInSightIsShown() {
        RowClock.last = "";
        RowClock.Open o = RowClock.begin("movies", "index");
        o.rows(3, 24);
        o.poster();
        assertEquals("not yet: posters still coming", "", RowClock.last);
        o.shown();
        assertTrue(RowClock.last, RowClock.last.matches(
                "rows page=movies from=index rows=3/24 first=\\S+s poster=\\S+s shown=\\S+s net=\\d+ vod=\\d+ tmdb=\\d+"));
        String once = RowClock.last;
        o.shown();
        assertEquals(once, RowClock.last);
    }

    private static void assertArrayEquals(int[] want, int[] got) {
        org.junit.Assert.assertArrayEquals(java.util.Arrays.toString(got), want, got);
    }

    private static void assertArrayEquals(String msg, int[] want, int[] got) {
        org.junit.Assert.assertArrayEquals(msg + " " + java.util.Arrays.toString(got), want, got);
    }
}
