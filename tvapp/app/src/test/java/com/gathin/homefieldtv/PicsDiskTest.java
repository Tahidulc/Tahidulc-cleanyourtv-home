package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/**
 * The pictures' disk path kept quick (the streamer's log: a 2000 x 3000 poster and a 1920 x 1080 backdrop decoded from
 * the disk for a 280 x 440 card and a 240 x 135 one, 400 to 1000 ms each): a larger copy on disk read only while it is
 * not much larger than the size drawn, a large picture read once and kept as a smaller copy that later reads decode
 * instead, and a picture let down by the network or the memory asked again later rather than left blank for good. The
 * pages' big pictures still asked for at the size of the screen. Invented addresses.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PicsDiskTest {
    @Test(timeout = 20_000) public void aLargerCopyOnDiskOnlyWhileItIsNotMuchLarger() {
        assertEquals(1280, PicSize.widthOf("https://image.tmdb.org/t/p/w1280/a.jpg"));
        assertEquals(Integer.MAX_VALUE, PicSize.widthOf("https://image.tmdb.org/t/p/original/a.jpg"));
        assertEquals(250, PicSize.widthOf("https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/L.png/250px-L.png"));
        assertEquals(250, PicSize.widthOf("https://www.thesportsdb.com/images/media/team/badge/x.png/small"));
        assertEquals(Integer.MAX_VALUE, PicSize.widthOf("http://provider.example/covers/123.jpg"));
        // A w500 on disk does for a w300 card; a w1280 or an original doesn't (the w300 is fetched once instead).
        assertTrue(PicSize.diskCopyWillDo("https://image.tmdb.org/t/p/w500/a.jpg", "https://image.tmdb.org/t/p/w300/a.jpg"));
        assertFalse(PicSize.diskCopyWillDo("https://image.tmdb.org/t/p/w1280/a.jpg", "https://image.tmdb.org/t/p/w300/a.jpg"));
        assertFalse(PicSize.diskCopyWillDo("https://image.tmdb.org/t/p/original/a.jpg", "https://image.tmdb.org/t/p/w300/a.jpg"));
    }

    @Test(timeout = 20_000) public void aSmallerCopyIsMadeOnlyForAPictureMuchLargerThanItsPlace() {
        // The streamer's poster: 2000 x 3000 for a 280 x 440 card: kept at a quarter (500 x 750).
        assertEquals(4, PicSize.reducedSample(2000, 3000, 280, 440));
        // Its logo: 1344 x 768 for a 123 x 64 box: an eighth (168 x 96).
        assertEquals(8, PicSize.reducedSample(1344, 768, 123, 64));
        // Already about its place's size: no copy.
        assertEquals(1, PicSize.reducedSample(300, 450, 280, 440));
        // Each copy covers its place's step on both sides (cropped or fitted, never drawn from too few pixels).
        int[] at = PicSize.sampled(1920, 1080, PicSize.reducedSample(1920, 1080, 240, 135));
        assertTrue(at[0] >= PicSize.reducedStep(240) && at[1] >= PicSize.reducedStep(135));
    }

    @Test(timeout = 60_000) public void theDiskPathDecodesTheSmallerCopyOnceMade() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Pics.init(app);
        java.lang.reflect.Method name = Pics.class.getDeclaredMethod("name", String.class);
        name.setAccessible(true);
        java.lang.reflect.Field disk = Pics.class.getDeclaredField("disk");
        disk.setAccessible(true);
        File dir = (File) disk.get(null);
        // A provider's poster that takes no size (as the streamer's 2000 x 3000 ones), already on disk.
        String url = "http://provider.example/covers/made-up-" + System.nanoTime() + ".jpg";
        Bitmap big = Bitmap.createBitmap(2000, 3000, Bitmap.Config.RGB_565);
        new Canvas(big).drawColor(0xFF336699);
        File whole = new File(dir, (String) name.invoke(null, url));
        try (FileOutputStream o = new FileOutputStream(whole)) {
            big.compress(Bitmap.CompressFormat.JPEG, 80, o);
        }
        big.recycle();
        int before = dir.list().length;
        Bitmap first = Pics.readNow(url, 280, 440, Pics.CROP);
        assertNotNull(first);
        int[] at = Pics.decodeSize(280, 440, Pics.CROP);
        assertEquals(at[0], first.getWidth());
        assertEquals(at[1], first.getHeight());
        assertEquals("a smaller copy kept beside it", before + 1, dir.list().length);
        // The whole one gone: the card is read from the smaller copy alone, the same size as before.
        assertTrue(whole.delete());
        Bitmap again = Pics.readNow(url, 280, 440, Pics.CROP);
        assertNotNull("read from the smaller copy", again);
        assertEquals(at[0], again.getWidth());
        assertEquals(at[1], again.getHeight());
    }

    @Test(timeout = 20_000) public void aPictureLetDownByTheNetworkIsAskedAgainLater() {
        Pics.Failed f = new Pics.Failed();
        f.soft("http://provider.example/a.jpg", 1_000L);
        assertTrue(f.contains("http://provider.example/a.jpg", 1_000L + Pics.SOFT_MS - 1));
        assertFalse("asked again after SOFT_MS", f.contains("http://provider.example/a.jpg", 1_000L + Pics.SOFT_MS));
        // One that is no picture stays left out; a soft mark never undoes it.
        f.add("http://provider.example/b.jpg");
        f.soft("http://provider.example/b.jpg", 5_000L);
        assertTrue(f.contains("http://provider.example/b.jpg", Long.MAX_VALUE - 1));
        // A busy server or a timeout is soft; a missing picture is not.
        assertTrue(Pics.softStatus(503));
        assertTrue(Pics.softStatus(429));
        assertFalse(Pics.softStatus(404));
    }

    @Test(timeout = 20_000) public void thePagesBigPicturesAreAskedForAtTheSizeOfTheScreen() {
        String backdrop = "https://image.tmdb.org/t/p/original/hero.jpg";
        // The carousel's picture across the page (FACE) and a series' page ground: TMDB's widest, w1280.
        int heroW = Math.round(Editorial.HERO_W), heroH = Math.round(Editorial.HERO_H);
        String hero = Pics.smaller(backdrop, heroW, heroH, Pics.FACE);
        assertTrue(hero, PicSize.widthOf(hero) >= Math.min(1280, heroW));
        assertEquals("https://image.tmdb.org/t/p/w1280/hero.jpg", Pics.smaller(backdrop, 1280, 720, Pics.CROP));
        // The card grown into its backdrop: at least as wide as it is drawn.
        int wideW = Math.round(Editorial.WIDE_W), wideH = Math.round(Editorial.CARD_H);
        String wide = Pics.smaller(backdrop, wideW, wideH, Pics.CROP);
        assertTrue(wide, PicSize.widthOf(wide) >= Pics.need(wideW, wideH, Pics.CROP));
        // The title's cover poster (520 x 780): at least as wide as drawn.
        String poster = Pics.smaller("https://image.tmdb.org/t/p/original/p.jpg", 520, 780, Pics.CROP);
        assertTrue(poster, PicSize.widthOf(poster) >= Pics.need(520, 780, Pics.CROP));
    }
}
