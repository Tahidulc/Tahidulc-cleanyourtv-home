package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import com.gathin.homefieldtv.engine.BigVod;
import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.engine.RowClock;
import com.gathin.homefieldtv.engine.RowIndex;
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
import java.util.HashMap;

/**
 * Movies, TV Shows and Home with a big VOD library (BigVod: 50,000 made-up titles in 150 categories), as the family's
 * Google TV Streamer opens them ("It's still taking ages for the Movies, TV Shows and Home sections to load"): from a
 * warm catalogue the first rows and their posters' addresses are there in the frame the page opens, with no read from
 * the provider; after the catalogue was let go for live TV (Catalog.sleep) they come from the light row index at once,
 * the catalogue still let go, where before they waited for all 50,000 titles to be read back; a cold start has the
 * index from disk; TMDB is asked only about the cards in sight. The timings are printed (JVM: a real TV is slower, the
 * ratio is what counts).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PlaylistSpeedTest {
    /** The JVM's budget for the first rows (ms): one frame on the TV is 16 ms; the JVM's first calls cost more. */
    static final long BUDGET_MS = 250;
    private ActivityController<TvActivity> tv;
    private Context app;

    @After public void after() {
        EditorialPageTest.drain();
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        TvActivity.deferWakeInTests = false;
        RowIndex.off = false;
        MarksAhead.lookup = null;
        EditorialData.clear();
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
            Resume.clear(app);
        }
        Exec.inline = false;
        EditorialData.freshCatalog();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(TabBar.REST_MS + 100));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private TvActivity start() {
        EditorialPageTest.drain();
        app = RuntimeEnvironment.getApplication();
        EditorialData.freshCatalog();
        Exec.inline = true;
        Sources.clear(app);
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        Catalog.get(app).useForPreview(BigVod.rows(), new HashMap<>());
        Resume.clear(app);
        Resume.save(app, new Resume.Point("p0|m|5", "", "Orchard", "", "", 20 * 60_000L, 100 * 60_000L, System.currentTimeMillis()));
        EditorialData.none();
        MarksAhead.lookup = (c, t) -> null;
        // Home style Editorial (New is Home as it comes: LoungePageTest).
        com.gathin.homefieldtv.prefs.HomeStyle.set(org.robolectric.RuntimeEnvironment.getApplication(), com.gathin.homefieldtv.prefs.HomeStyle.EDITORIAL);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle();
        return tv.get();
    }

    /** Movies opened, timed to its first rows (as the page is made: nothing idled before they are counted). */
    private long openMovies(TvActivity a, EditorialPage[] out) {
        long t0 = System.nanoTime();
        a.fromHome(new BrowseScreen(a, false));
        EditorialPage page = ((BrowseScreen) a.top()).editorial();
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        out[0] = page;
        return ms;
    }

    private static int categoryRows(EditorialPage page, boolean withPosters) {
        int n = 0;
        for (Editorial.Row r : page.view().rows()) {
            if (!r.id.startsWith("cat.") || r.cards.isEmpty()) continue;
            if (withPosters) for (Editorial.Card c : r.cards) assertFalse(c.name, c.poster.isEmpty());
            n++;
        }
        return n;
    }

    @Test public void moviesFromAWarmCatalogueHasItsFirstRowsAtOnceWithNoNetwork() {
        TvActivity a = start();
        a.home();
        idle();
        int net = RowClock.VOD.get();
        EditorialPage[] page = new EditorialPage[1];
        long ms = openMovies(a, page);
        int rows = categoryRows(page[0], true);
        System.out.println("BIG VOD: Movies from a warm catalogue: " + rows + " rows in " + ms + " ms; " + page[0].clock().line());
        assertTrue("the first rows in the frame the page opens: " + rows, rows >= EditorialPage.SYNC);
        assertTrue("within " + BUDGET_MS + " ms: " + ms, ms <= BUDGET_MS);
        assertEquals("no read of the provider's lists", net, RowClock.VOD.get());
        idle();
        // The rest as the remote goes down, never all 120 up front.
        int first = categoryRows(page[0], false);
        assertTrue("not every category at once: " + first, first < BigVod.FILM_CATS);
        page[0].previewFocus(first - 1, 0);
        idle();
        assertTrue("more on the way down", categoryRows(page[0], false) > first);
        assertEquals(net, RowClock.VOD.get());
    }

    @Test public void afterLiveTvTheRowsComeFromTheIndexNotTheWholeCatalogue() {
        TvActivity a = start();
        a.home();
        idle();
        Catalog cat = Catalog.get(app);
        TvActivity.deferWakeInTests = true;

        // Before: the index not used, so the page waits for all 50,000 titles to be read back.
        RowIndex.off = true;
        cat.sleep();
        assertTrue(cat.asleep());
        EditorialPage[] page = new EditorialPage[1];
        long t0 = System.nanoTime();
        openMovies(a, page);
        if (categoryRows(page[0], false) == 0) cat.wake();
        idle();
        long before = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue(categoryRows(page[0], false) > 0);
        a.home();
        idle();

        // Now: let go again; the rows from the light index, the catalogue still let go as they show.
        RowIndex.off = false;
        cat.sleep();
        assertTrue(cat.asleep());
        int net = RowClock.VOD.get();
        long ms = openMovies(a, page);
        int rows = categoryRows(page[0], true);
        System.out.println("BIG VOD: Movies after live TV: before " + before + " ms (the catalogue read back first), now " + ms
                + " ms from the index (" + rows + " rows); " + page[0].clock().line());
        assertTrue("from the index", page[0].clock().line().contains("from=index"));
        assertTrue("the catalogue not read back for them", cat.asleep());
        assertTrue(rows >= EditorialPage.SYNC);
        assertTrue("within " + BUDGET_MS + " ms: " + ms, ms <= BUDGET_MS);
        assertTrue("quicker than before: " + ms + " vs " + before, ms < before);
        assertEquals(net, RowClock.VOD.get());
        // Home the same: Continue Watching from memory, the category rows from the index.
        a.home();
        idle();
        EditorialPage home = a.homeScreen().editorial();
        assertNotNull(home);
        boolean cont = false;
        for (Editorial.Row r : home.view().rows()) cont |= r.id.equals("continue") && !r.cards.isEmpty();
        assertTrue("Continue Watching while the catalogue is let go", cont);
        assertTrue(categoryRows(home, true) >= EditorialPage.SYNC);
    }

    @Test public void aColdStartHasTheIndexFromDisk() {
        start();
        long t0 = System.nanoTime();
        assertTrue(BigVod.coldIndex(app));
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        System.out.println("BIG VOD: the light row index read from disk in " + ms + " ms (" + BigVod.indexCategories(false)
                + " film and " + BigVod.indexCategories(true) + " series categories)");
        assertEquals(BigVod.FILM_CATS, BigVod.indexCategories(false));
        assertEquals(BigVod.SERIES_CATS, BigVod.indexCategories(true));
        Catalog.Category first = BigVod.indexCategory(false, 0);
        assertEquals("Films 1", first.name);
        assertEquals(com.gathin.homefieldtv.engine.Shelves.ROW, first.titles.size());
        assertEquals((BigVod.FILMS + BigVod.FILM_CATS - 1) / BigVod.FILM_CATS, first.count);
        assertFalse(first.titles.get(0).poster.isEmpty());
    }

    @Test public void tmdbIsAskedOnlyAboutTheCardsInSight() {
        TvActivity a = start();
        a.home();
        idle();
        MarksAhead.asked.clear();
        EditorialPage[] page = new EditorialPage[1];
        openMovies(a, page);
        idle();
        page[0].previewFocus(0, 0);
        idle();
        EditorialPageTest.drain();
        idle();
        int asked = MarksAhead.asked.size();
        System.out.println("BIG VOD: TMDB asked about " + asked + " of " + (BigVod.FILMS + BigVod.SERIES) + " titles");
        // The remote's card and AROUND either side, the rows above and below in sight, the carousel, Continue Watching.
        int most = 2 * EditorialPage.AROUND + 1 + 2 * EditorialPage.IN_VIEW + 10 + 10;
        assertTrue("only those in sight: " + asked, asked <= most);
    }
}
