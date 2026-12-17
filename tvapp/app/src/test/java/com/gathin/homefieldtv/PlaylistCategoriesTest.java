package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.FakeXtream;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.PlaylistRows;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.engine.TorBox;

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
 * Movies, TV Shows and Home from the IPTV playlist's own categories only: a made-up Xtream provider (FakeXtream: three
 * film categories, one for adults, two series ones) read as a real one is; Movies shows exactly its film categories in
 * its order, TV Shows its series ones, Home only rows from them beside Continue Watching, My List and Live now; the adult
 * category never shows. A film from the playlist lists the playlist's stream and the family's TorBox copy on its page,
 * and TorBox is asked about a title only once its page opens.
 */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PlaylistCategoriesTest {
    private ActivityController<TvActivity> tv;
    private Context app;

    @After public void after() {
        EditorialPageTest.drain();
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        EditorialData.clear();
        if (app != null) {
            FakeXtream.noTorbox(app);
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

    private TvActivity start() throws Exception {
        EditorialPageTest.drain();
        app = RuntimeEnvironment.getApplication();
        EditorialData.freshCatalog();
        Exec.inline = true;
        Sources.clear(app);
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        Catalog.get(app).useForPreview(FakeXtream.rows(), new HashMap<>());
        Resume.clear(app);
        Resume.save(app, new Resume.Point("p0|m|101", "", "Ember Road", "", "", 20 * 60_000L, 100 * 60_000L, System.currentTimeMillis()));
        EditorialData.none();
        // Home style Editorial (New is Home as it comes: LoungePageTest).
        com.gathin.homefieldtv.prefs.HomeStyle.set(org.robolectric.RuntimeEnvironment.getApplication(), com.gathin.homefieldtv.prefs.HomeStyle.EDITORIAL);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle();
        return tv.get();
    }

    private static EditorialPage open(TvActivity a, boolean series) {
        a.fromHome(new BrowseScreen(a, series));
        idle();
        EditorialPage page = ((BrowseScreen) a.top()).editorial();
        assertNotNull(page);
        return page;
    }

    private static List<String> titles(EditorialPage page) {
        List<String> out = new ArrayList<>();
        for (Editorial.Row r : page.view().rows()) out.add(r.title);
        return out;
    }

    @Test public void moviesAndTvShowsAreExactlyThePlaylistsCategoriesInItsOrder() throws Exception {
        TvActivity a = start();
        assertEquals(FakeXtream.FILMS_SHOWN, titles(open(a, false)));
        a.home();
        idle();
        assertEquals(FakeXtream.SHOWS_SHOWN, titles(open(a, true)));
        // Each row holds its category's titles, in the provider's order.
        a.home();
        idle();
        Editorial.Row action = open(a, false).view().rows().get(0);
        assertEquals(3, action.cards.size());
        assertEquals("Ember Road", action.cards.get(0).title().name);
        assertEquals("Northbound", action.cards.get(2).title().name);
    }

    @Test public void homeIsOnlyThoseCategoriesBesideTheFamilysOwnRows() throws Exception {
        TvActivity a = start();
        EditorialPage home = a.homeScreen().editorial();
        List<String> allowed = new ArrayList<>(FakeXtream.FILMS_SHOWN);
        allowed.addAll(FakeXtream.SHOWS_SHOWN);
        List<String> cats = new ArrayList<>();
        boolean cont = false;
        for (Editorial.Row r : home.view().rows()) {
            if (r.id.equals(PlaylistRows.CONTINUE) || r.id.equals(PlaylistRows.MYLIST) || r.id.equals(LiveNowRow.ID)) {
                cont |= r.id.equals(PlaylistRows.CONTINUE);
                continue;
            }
            assertTrue(r.id + " is one of the playlist's categories", r.id.startsWith("cat."));
            assertTrue(r.title, allowed.contains(r.title));
            cats.add(r.title);
        }
        assertTrue("Continue Watching kept", cont);
        // Films and series in turn, each in the provider's order.
        assertEquals(java.util.Arrays.asList("Action Movies", "Crime Drama", "Family Films", "Kids TV", "Comedy"), cats);
    }

    @Test public void adultCategoriesStayHidden() throws Exception {
        TvActivity a = start();
        for (Editorial.Row r : a.homeScreen().editorial().view().rows()) {
            assertFalse(r.title, r.title.contains("XXX"));
            for (Editorial.Card c : r.cards) if (c.title() != null) assertFalse(c.title().name, c.title().name.equals("Late Velvet"));
        }
        for (String t : titles(open(a, false))) assertFalse(t, t.contains("XXX"));
        // The catalogue still has it (Classic's lists and search are as they were): only the rows leave it out.
        boolean there = false;
        for (Catalog.Category k : Catalog.get(app).playlistCategories(false)) there |= k.name.equals("XXX Adults");
        assertTrue(there);
    }

    /** A canvas that counts the times a word is written on it. */
    private static final class Counting extends android.graphics.Canvas {
        private final String word;
        int times;

        Counting(String word) {
            super(android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888));
            this.word = word;
        }

        private void saw(CharSequence s) {
            if (s != null && s.toString().contains(word)) times++;
        }

        @Override public void drawText(String s, float x, float y, android.graphics.Paint p) {
            saw(s);
            super.drawText(s, x, y, p);
        }

        @Override public void drawText(String s, int a, int b, float x, float y, android.graphics.Paint p) {
            saw(s.substring(a, b));
            super.drawText(s, a, b, x, y, p);
        }

        @Override public void drawText(CharSequence s, int a, int b, float x, float y, android.graphics.Paint p) {
            saw(s.subSequence(a, b));
            super.drawText(s, a, b, x, y, p);
        }

        @Override public void drawText(char[] s, int i, int n, float x, float y, android.graphics.Paint p) {
            saw(new String(s, i, n));
            super.drawText(s, i, n, x, y, p);
        }
    }

    /** How many times the page writes a word in one frame. */
    private static int written(EditorialPage page, String word) {
        idle();
        Counting c = new Counting(word);
        page.view().draw(c);
        return c.times;
    }

    /**
     * A title with no logo (none of these has one) has its name written once on its card: the wide card the remote is
     * on its lettering only (not the poster's name under it too), a poster card its own name, the carousel its own.
     */
    @Test public void aCardWithNoLogoHasItsNameOnce() throws Exception {
        TvActivity a = start();
        EditorialPage movies = open(a, false);
        assertEquals("the carousel's title", 1, written(movies, "Ember Road") - rowCards(movies, "Ember Road"));
        movies.previewFocus(0, 1);
        idle();
        assertEquals("Iron Bay", movies.view().card().name);
        assertEquals("the wide card the remote is on", 1, written(movies, "Iron Bay"));
        assertEquals("a poster card beside it", 1, written(movies, "Northbound"));
    }

    /** How many of a page's row cards are this title (each a card of its own, its name on it once). */
    private static int rowCards(EditorialPage page, String name) {
        int n = 0;
        for (Editorial.Row r : page.view().rows()) for (Editorial.Card c : r.cards) if (name.equals(c.name)) n++;
        return n;
    }

    /** Previews (PREVIEW_OUT set): Movies with the made-up categories, the remote in its rows, and a film's page's sources. */
    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        org.junit.Assume.assumeTrue(!dir.isEmpty());
        java.io.File out = new java.io.File(dir);
        assertTrue(out.isDirectory() || out.mkdirs());
        TvActivity a = start();
        FakeXtream.torbox(app, "Ember.Road.2018.2160p.WEB-DL.DV.Atmos.mkv");
        EditorialPage movies = open(a, false);
        shot(a, new java.io.File(out, "tv-movies.png"));
        movies.previewFocus(0, 1);
        idle();
        shot(a, new java.io.File(out, "tv-movies-rows.png"));
        a.openTitle(Catalog.get(app).title("p0|m|101"));
        idle();
        shot(a, new java.io.File(out, "tv-title-sources.png"));
    }

    private static void shot(TvActivity a, java.io.File f) throws Exception {
        idle();
        android.view.View root = a.getWindow().getDecorView();
        root.measure(android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1920, 1080);
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888);
        root.draw(new android.graphics.Canvas(b));
        idle();
        b.eraseColor(0);
        root.draw(new android.graphics.Canvas(b));
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
            b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void aPlaylistFilmListsItsStreamAndTorBoxsAndTorBoxWaitsForItsPage() throws Exception {
        TvActivity a = start();
        FakeXtream.torbox(app, "Ember.Road.2018.1080p.WEB-DL.mkv", "Unrelated.Film.2011.720p.mkv");
        int before = TorBox.lookups();
        // Every page built and gone down: no title's copies looked for.
        open(a, false);
        a.home();
        idle();
        open(a, true);
        a.home();
        idle();
        assertEquals("TorBox not asked for any title in the rows", before, TorBox.lookups());
        Catalog.Title ember = Catalog.get(app).title("p0|m|101");
        a.openTitle(ember);
        idle();
        assertEquals("asked once, as its page opened", before + 1, TorBox.lookups());
        List<Catalog.Play> copies = ((TitleScreen) a.top()).copies();
        assertEquals(2, copies.size());
        boolean iptv = false, torbox = false;
        for (Catalog.Play p : copies) {
            if (p.torbox) {
                torbox = true;
                assertTrue("its size", p.size > 0);
            } else {
                iptv = true;
                assertEquals("Home", p.playlist);
            }
        }
        assertTrue(iptv);
        assertTrue(torbox);
    }
}
