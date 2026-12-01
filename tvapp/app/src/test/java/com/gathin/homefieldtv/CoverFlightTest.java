package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Looper;
import android.view.View;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Exec;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * T3, the poster flying into its cover: the flight's box from a card's to the cover's (520 x 780 at 140, 140) on the
 * mock-up's ease-out in 450 ms, the words' stagger after it, a cover opened with no poster to fly from keeping its pop,
 * Lite keeping its short fade, and a frame of the way in making nothing.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class CoverFlightTest {
    @After public void after() {
        CoverPage.previewElapsed = -1;
        Motion.force(false);
        Exec.inline = false;
    }

    private static final RectF COVER = new RectF(CoverPage.POSTER_X, CoverPage.POSTER_Y, CoverPage.POSTER_X + CoverPage.POSTER_W,
            CoverPage.POSTER_Y + CoverPage.POSTER_H);

    @Test public void theFlightGoesFromTheCardToTheCoversPosterOnAnEaseOut() {
        // A row's wide card (760 x 440 at 90, 202) and a poster (280 x 440).
        RectF card = new RectF(90f, 202f, 850f, 642f), out = new RectF();
        assertEquals(card, CoverFlight.at(card, COVER, CoverFlight.flown(0), out));
        assertEquals(COVER, CoverFlight.at(card, COVER, CoverFlight.flown(CoverFlight.FLY_MS), out));
        CoverFlight.at(card, COVER, 0.5f, out);
        assertEquals((90f + 140f) / 2f, out.left, 0.01f);
        assertEquals((642f + 920f) / 2f, out.bottom, 0.01f);
        // Ease-out: most of the way done in the first half, never past it, always onward.
        assertEquals(450, CoverFlight.FLY_MS);
        assertTrue(CoverFlight.flown(225) > 0.85f);
        float was = 0f;
        for (long t = 0; t <= CoverFlight.FLY_MS; t += 15) {
            float k = CoverFlight.flown(t);
            assertTrue("onward at " + t, k >= was - 1e-4f);
            assertTrue("no overshoot at " + t, k <= 1.0001f);
            was = k;
        }
        // The ground fades in over the same time.
        assertEquals(0f, CoverFlight.ground(0), 1e-4f);
        assertEquals(1f, CoverFlight.ground(CoverFlight.GROUND_MS), 1e-4f);
    }

    @Test public void theWordsAndRowsSlideInOneAfterAnother() {
        assertEquals(0f, CoverFlight.wordsIn(CoverFlight.WORDS_FROM, 0), 1e-4f);
        for (int k = 0; k < 6; k++) {
            for (long t = 0; t < 1200; t += 20) {
                assertEquals("part " + (k + 1) + " is part " + k + " " + CoverFlight.STAGGER + " ms later", CoverFlight.wordsIn(t, k),
                        CoverFlight.wordsIn(t + CoverFlight.STAGGER, k + 1), 1e-4f);
            }
        }
        long end = CoverFlight.WORDS_FROM + CoverFlight.STAGGER * 5 + CoverFlight.WORDS_MS;
        assertEquals(1f, CoverFlight.wordsIn(end, 5), 1e-4f);
        assertTrue(CoverFlight.settled(end, 6));
        assertTrue(!CoverFlight.settled(end - 1, 6));
    }

    @Test public void withoutAPosterToFlyFromTheCoverKeepsItsPop() {
        Context c = RuntimeEnvironment.getApplication();
        // Nothing armed (Search, a deep link): nothing to take.
        assertNull(CoverFlight.take());
        CoverFlight f = new CoverFlight(90f, 202f, 850f, 642f, 18f, "", 760, 440, Pics.CROP, 1f);
        CoverFlight.arm(f);
        assertEquals(f, CoverFlight.take());
        assertNull("taken once", CoverFlight.take());
        // Armed long ago (OK on a card that opened no cover): not taken later.
        CoverFlight.arm(f);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(CoverFlight.FRESH_MS + 50));
        assertNull(CoverFlight.take());

        Motion.force(false);
        CoverPage none = new CoverPage(c, host());
        none.flyFrom(null);
        assertTrue("the pop", !flies(none));
        CoverPage full = new CoverPage(c, host());
        full.flyFrom(f);
        assertTrue("the flight", flies(full));
        Motion.force(true);
        CoverPage lite = new CoverPage(c, host());
        lite.flyFrom(f);
        assertTrue("Lite: its short fade and growth", !flies(lite));
        assertTrue(CoverPage.popScale(0, true) >= 0.95f);
    }

    private static boolean flies(CoverPage p) {
        try {
            java.lang.reflect.Field fl = CoverPage.class.getDeclaredField("flight");
            fl.setAccessible(true);
            return fl.get(p) != null;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static CoverPage.Host host() {
        return new CoverPage.Host() {
            @Override public void play(int index) {}

            @Override public void action(int index) {}
        };
    }

    /** A cover with a made-up film's words, flying in from a card. */
    private static CoverPage flying(Context c, CoverFlight f) {
        Motion.force(false);
        try {
            java.lang.reflect.Field inst = Catalog.class.getDeclaredField("instance");
            inst.setAccessible(true);
            inst.set(null, null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        com.gathin.homefieldtv.engine.Sources.clear(c);
        com.gathin.homefieldtv.engine.Sources.put(c, "p0", "Home", new com.gathin.homefieldtv.engine.Source(
                com.gathin.homefieldtv.engine.Source.XTREAM, null, null, "http://provider.example:8080", "made-up", "made-up"));
        long now = System.currentTimeMillis();
        List<String> rows = new ArrayList<>();
        rows.add("c\tm\t1\tFilms");
        rows.add("m\t101\tThe Lantern House (2025) 4K\t1\t\t7.9\t" + now + "\tmkv\t2025\t\t\t");
        Map<String, Catalog.Details> pages = new HashMap<>();
        pages.put("p0|m|101", Catalog.previewDetails("A widow returns to the lakeside house her family left.", "Drama", "Mara Ashby, Tom Reyes",
                "", "2025-01-10", "", "7.9", "12A", 134, null));
        Catalog.get(c).useForPreview(rows, pages);
        Catalog.Title t = Catalog.get(c).title("p0|m|101");
        assertNotNull("the made-up film", t);
        CoverPage p = new CoverPage(c, host());
        p.flyFrom(f);
        p.show(t, null, Catalog.get(c).cachedDetails(t));
        p.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        p.layout(0, 0, 1920, 1080);
        assertTrue(p.isOpen());
        return p;
    }

    /** The bytes a cover's frames make over its way in (the first two frames left out: its words laid out). */
    private static long wayIn(CoverPage p) {
        FrameMeter.Counting canvas = new FrameMeter.Counting(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888));
        CoverPage.previewElapsed = 0;
        p.draw(canvas);
        p.draw(canvas);
        long bytes = 0;
        for (long t = 16; t <= CoverFlight.FLY_MS + 400; t += 16) {
            CoverPage.previewElapsed = t;
            long before = FrameMeter.allocated();
            p.draw(canvas);
            bytes += FrameMeter.allocated() - before;
        }
        return bytes;
    }

    @Test public void theFlightMakesNothingMoreAFrameThanThePop() {
        Context c = RuntimeEnvironment.getApplication();
        long pop = wayIn(flying(c, null));
        long fly = wayIn(flying(c, new CoverFlight(90f, 202f, 850f, 642f, 18f, "", 760, 440, Pics.CROP, 1f)));
        System.out.println("T3 way in: " + fly + " bytes made over its frames (the pop's: " + pop + ")");
        // Its box, corners, clip and pictures are kept and moved: nothing made a frame beyond what the cover's own
        // frames make (its picture asked for while it isn't there).
        assertTrue("the flight made " + (fly - pop) + " bytes more over 53 frames", fly - pop <= 53 * 1024);
    }

    /** Previews (PREVIEW_OUT set): a few frames of the flight from a row's card, over a made-up page. */
    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        File out = new File(dir);
        assertTrue(out.isDirectory() || out.mkdirs());
        Context c = RuntimeEnvironment.getApplication();
        CoverPage p = flying(c, new CoverFlight(90f, 642f, 850f, 1082f - 0f, 18f, "", 760, 440, Pics.CROP, 0f));
        android.graphics.Paint under = new android.graphics.Paint();
        android.graphics.Paint card = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        for (long t : new long[]{0, 90, 180, 270, 360, 450, 600, 800}) {
            Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            under.setColor(0xFF101522);
            cv.drawRect(0, 0, 1920, 1080, under);
            card.setColor(0xFF2B3A66);
            for (int i = 0; i < 5; i++) cv.drawRoundRect(90 + i * 296, 642, 370 + i * 296, 1082, 18, 18, card);
            CoverPage.previewElapsed = t;
            p.draw(cv);
            try (FileOutputStream f = new FileOutputStream(new File(out, "t3-in-" + t + "ms.png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
            b.recycle();
        }
        p.previewBack();
        for (long t : new long[]{100, 250}) {
            Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            cv.drawRect(0, 0, 1920, 1080, under);
            CoverPage.previewElapsed = t;
            p.draw(cv);
            try (FileOutputStream f = new FileOutputStream(new File(out, "t3-back-" + t + "ms.png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
            b.recycle();
        }
    }
}
