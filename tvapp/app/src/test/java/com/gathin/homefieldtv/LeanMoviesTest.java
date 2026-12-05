package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.MemoryTier;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * On the TCL (an app memory limit of 192 MB) Home, Movies and TV Shows draw their rows from the light row index and the
 * lean store's next titles: opening Movies never loads the catalogue into the heap, nor does going along and down its
 * rows; a title's page and search read only what they need from the disk. Invented titles.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LeanMoviesTest {
    private ActivityController<TvActivity> tv;
    private Context made;

    @After public void after() {
        Exec.inline = true;
        if (tv != null) tv.pause().stop().destroy();
        if (made != null) Catalog.get(made).clear();
        com.gathin.homefieldtv.engine.EditorialData.freshCatalog();
        tv = null;
        Exec.inline = false;
        MemoryTier.forget();
        Motion.force(false);
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void openingMoviesDoesNotLoadTheCatalogue() {
        Exec.inline = true;
        MemoryTier.pretend(192, true);
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        com.gathin.homefieldtv.engine.EditorialData.freshCatalog();
        Catalog cat = Catalog.get(app);
        cat.useForPreview(catalogue(System.currentTimeMillis()), new HashMap<>());
        assertTrue("kept lean on the TCL", cat.lean());
        assertEquals(40_000, cat.size());

        tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        idle(400);
        assertTrue(Motion.light());
        a.fromHome(new BrowseScreen(a, false));
        idle(400);
        EditorialPage movies = ((BrowseScreen) a.top()).editorial();
        assertNotNull(movies);
        String row = EditorialFrameTest.firstCategory(movies);
        assertFalse("its rows shown", row.isEmpty());
        // Along its first row past what the row index keeps, and down the rows.
        movies.previewFocus(movies.previewRow(row), 0);
        idle(100);
        for (int i = 0; i < 60; i++) {
            a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_RIGHT));
            a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_DPAD_RIGHT));
            idle(60);
        }
        for (int i = 0; i < 4; i++) {
            a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_DOWN));
            a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN));
            idle(100);
        }
        assertTrue("still lean", cat.lean());
        assertTrue("no film held in the heap", cat.films().isEmpty());
        assertTrue("no series held in the heap", cat.series().isEmpty());

        // A title's page and search: what they need, read from the disk.
        Catalog.Title t = cat.title("p0|m|200123");
        assertNotNull(t);
        assertTrue(t.name.startsWith("Harbour Lights"));
        a.openTitle(t);
        idle(400);
        assertTrue(a.top() instanceof TitleScreen);
        assertFalse(cat.search("harbour lights 7", false, 10).isEmpty());
        assertTrue("still nothing held", cat.films().isEmpty());
    }

    /** 30,000 films and 10,000 series in 400 categories, as an Xtream login's catalogue file has them. */
    private static List<String> catalogue(long now) {
        List<String> rows = new ArrayList<>();
        for (int c = 0; c < 300; c++) rows.add("c\tm\t" + c + "\tEN| Films " + (c + 1));
        for (int c = 0; c < 100; c++) rows.add("c\ts\t" + c + "\tEN| Series " + (c + 1));
        for (int i = 0; i < 30_000; i++) {
            int year = 1980 + i % 47;
            rows.add("m\t" + (200_000 + i) + "\tEN| Harbour Lights " + (i / 100 + 1) + " (" + year + ")\t" + (i % 300)
                    + "\thttp://images.provider.invalid/p/m" + i + ".jpg\t" + (5 + i % 5) + ".1\t" + (now - (long) i * 3_600_000L) + "\tmkv\t"
                    + year + "\t\t\t");
        }
        for (int i = 0; i < 10_000; i++) {
            int year = 1990 + i % 37;
            rows.add("s\t" + (300_000 + i) + "\tEN| The Long Tide " + (i / 300 + 1) + "\t" + (i % 100) + "\thttp://images.provider.invalid/p/s" + i
                    + ".jpg\t7.2\t" + (now - (long) i * 7_200_000L) + "\t" + year + "\tA family keeps the harbour going.\t");
        }
        return rows;
    }
}
