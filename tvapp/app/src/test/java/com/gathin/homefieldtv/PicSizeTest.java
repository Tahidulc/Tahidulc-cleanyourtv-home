package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Pictures at the size the TV shows them (PicSize, Pics): each asked for at the width it is drawn where its source takes
 * one (TMDB, Wikimedia's thumbnails, TheSportsDB), never wider than asked; decoded sampled down so a bitmap is never much
 * larger than its place; and the memory and disk they keep sized by the TV (less on the TCL's 192 MB heap). Invented
 * addresses.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PicSizeTest {
    private static final String POSTER = "https://image.tmdb.org/t/p/w342/abc.jpg";
    private static final String BACKDROP = "https://image.tmdb.org/t/p/w1280/def.jpg";

    @Test public void aPosterBehindAWideHeroIsReadOnlyWhereItShows() {
        // The Streamer's start: a 2000 x 3000 poster for a 1740 x 580 hero, decoded whole (890 ms). Only 2000 x 667 shows.
        int[] r = PicSize.cropRegion(2000, 3000, 1740, 580);
        assertEquals(0, r[0]);
        assertEquals(2000, r[2]);
        assertEquals(667, r[3] - r[1], 1);
        // Its upper part, as CROP draws a tall picture in a wide place: a quarter of what is cut is above it.
        assertEquals((3000 - 667) / 4, r[1], 1);
        assertTrue("4.5 times fewer pixels", (r[2] - r[0]) * (r[3] - r[1]) * 4 < 2000 * 3000);
        // Sampled to the place from the part read: never fewer pixels than the place.
        assertEquals(1, PicSize.sample(r[2] - r[0], r[3] - r[1], 1740, 580, false));
        assertEquals(2, PicSize.sample(r[2] - r[0], r[3] - r[1], 870, 290, false));
        // A wide picture across: its middle.
        int[] w = PicSize.cropRegion(3840, 1080, 400, 600);
        assertEquals((3840 - 720) / 2, w[0], 1);
        assertEquals(1080, w[3] - w[1]);
        // Most of it shows: read whole as before.
        assertNull(PicSize.cropRegion(1920, 1080, 1740, 1000));
        assertNull(PicSize.cropRegion(0, 1080, 1740, 1000));
    }

    @Test public void tmdbAtTheWidthDrawnNeverWiderThanAsked() {
        // A poster card 180 px across: w185, not w342.
        assertEquals("https://image.tmdb.org/t/p/w185/abc.jpg", PicSize.at(POSTER, 180));
        // A backdrop on a 640 px card: w780, not w1280; a page's 1240: w1280 as asked.
        assertEquals("https://image.tmdb.org/t/p/w780/def.jpg", PicSize.at(BACKDROP, 640));
        assertEquals(BACKDROP, PicSize.at(BACKDROP, 1240));
        // Never wider than the address asked for: a w342 poster drawn at 500 stays w342.
        assertEquals(POSTER, PicSize.at(POSTER, 500));
        // An original: the width drawn; past TMDB's widest, the original.
        assertEquals("https://image.tmdb.org/t/p/w500/ghi.png", PicSize.at("https://image.tmdb.org/t/p/original/ghi.png", 480));
        assertEquals("https://image.tmdb.org/t/p/original/ghi.png", PicSize.at("https://image.tmdb.org/t/p/original/ghi.png", 1920));
        // The tiniest.
        assertEquals("https://image.tmdb.org/t/p/w92/abc.jpg", PicSize.at(POSTER, 60));
    }

    @Test public void otherSourcesThatTakeAWidthAndTheRestAsTheyAre() {
        String wiki = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Logo.svg/960px-Logo.svg.png";
        assertEquals("https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Logo.svg/250px-Logo.svg.png", PicSize.at(wiki, 200));
        String small = wiki.replace("960px", "120px");
        assertEquals("never wider", small, PicSize.at(small, 600));
        String db = "https://r2.thesportsdb.com/images/media/team/badge/xyz.png";
        assertEquals(db + "/tiny", PicSize.at(db, 40));
        assertEquals(db + "/small", PicSize.at(db, 200));
        assertEquals(db + "/medium", PicSize.at(db, 400));
        assertEquals(db, PicSize.at(db, 900));
        // Anything else (a provider's logo, Sky's own sizes are PicSources'): as it is.
        assertEquals("http://tv.invalid/logo.png", PicSize.at("http://tv.invalid/logo.png", 100));
        assertEquals("https://a.espncdn.com/i/teamlogos/soccer/500/1.png", PicSize.at("https://a.espncdn.com/i/teamlogos/soccer/500/1.png", 60));
    }

    @Test public void theWidthEachPlaceNeeds() {
        // Fitted whole (a logo): its box's width.
        assertEquals(300, PicSize.needWidth(true, 300, 100));
        // Filling (cropped): its width, or a poster's width at its height in a narrow place.
        assertEquals(230, PicSize.needWidth(false, 230, 345));
        assertEquals(200, PicSize.needWidth(false, 100, 300));
        // As Pics asks: a poster card's CROP, a page's blurred picture at an eighth of its size.
        assertEquals(230, Pics.need(230, 345, Pics.CROP));
        assertEquals(240, Pics.need(1920, 1080, Pics.BLUR));
        assertEquals(320, Pics.need(320, 180, Pics.FIT));
        assertEquals("https://image.tmdb.org/t/p/w300/def.jpg", Pics.smaller(BACKDROP, 1920, 1080, Pics.BLUR));
        assertEquals("https://image.tmdb.org/t/p/w300/abc.jpg", Pics.smaller(POSTER, 230, 345, Pics.CROP));
        assertEquals("https://image.tmdb.org/t/p/w154/abc.jpg", Pics.smaller(POSTER, 150, 225, Pics.CROP));
    }

    @Test public void sampledDownNeverBelowItsPlace() {
        // A 2000 x 3000 poster for a 230 x 345 card: read an eighth (250 x 375), never less than the card.
        int s = PicSize.sample(2000, 3000, 230, 345, false);
        assertEquals(8, s);
        int[] got = PicSize.sampled(2000, 3000, s);
        assertTrue(got[0] >= 230 && got[1] >= 345);
        // Halving once more would go under the card on a side.
        int[] less = PicSize.sampled(2000, 3000, s * 2);
        assertTrue(less[0] < 230 || less[1] < 345);
        // Already small: as it is.
        assertEquals(1, PicSize.sample(200, 300, 230, 345, false));
        // A wide logo fitted whole into 300 x 100: sampled while either side still covers its box.
        assertEquals(2, PicSize.sample(1000, 200, 300, 100, true));
        // Every size from tiny to 4K: never under the place (cropped), never more than twice it on both sides.
        for (int sw = 50; sw <= 4000; sw += 173) {
            for (int sh = 50; sh <= 4000; sh += 211) {
                int k = PicSize.sample(sw, sh, 320, 180, false);
                int[] r = PicSize.sampled(sw, sh, k);
                if (sw >= 320 && sh >= 180) assertTrue(r[0] >= 320 && r[1] >= 180);
                assertTrue("not both sides twice the place: " + sw + "x" + sh, r[0] < 640 || r[1] < 360);
            }
        }
        // Bad sizes: not sampled.
        assertEquals(1, PicSize.sample(0, 0, 10, 10, false));
    }

    @Test public void theMemoryCacheSizedByTheHeap() {
        long mb = 1L << 20;
        // The TCL's 192 MB heap: a tenth (smaller than the eighth it was), the buffer and the guide come first there.
        int tcl = PicSize.memoryBudget(192 * mb);
        assertTrue("TCL: " + tcl / mb + " MB", tcl <= 20 * mb && tcl >= 12 * mb);
        assertTrue(tcl < (192 * mb) / 8);
        // The streamer's 384 MB: more of the rows kept decoded than the 40 MB before.
        int streamer = PicSize.memoryBudget(384 * mb);
        assertTrue("streamer: " + streamer / mb + " MB", streamer > 40 * mb && streamer <= PicSize.MEMORY_MAX);
        // Bounds: at least 12 MB, at most 56.
        assertEquals(PicSize.MEMORY_MIN, PicSize.memoryBudget(64 * mb));
        assertEquals(PicSize.MEMORY_MIN, PicSize.memoryBudget(0));
        assertEquals(PicSize.MEMORY_MAX, PicSize.memoryBudget(2048 * mb));
        // Never smaller on a larger heap.
        int last = 0;
        for (long h = 32; h <= 4096; h += 16) {
            int b = PicSize.memoryBudget(h * mb);
            assertTrue(b >= last);
            last = b;
        }
        // The one in use is this rule's.
        assertEquals(PicSize.memoryBudget(Runtime.getRuntime().maxMemory()), Pics.BUDGET);
    }

    @Test public void theDiskCacheSizedByTheSpaceFree() {
        long mb = 1L << 20;
        assertEquals("plenty free: 220 MB", PicSize.DISK_MOST, PicSize.diskMax(8000 * mb, 100 * mb));
        assertEquals("little free: a tenth of what it could have", 100 * mb, PicSize.diskMax(900 * mb, 100 * mb));
        assertEquals("hardly any: 48 MB still", PicSize.DISK_LEAST, PicSize.diskMax(50 * mb, 0));
        assertTrue(PicSize.diskKeep(PicSize.DISK_MOST) < PicSize.DISK_MOST);
        assertTrue("larger than before (160 MB)", PicSize.DISK_MOST > 160 * mb);
    }
}
