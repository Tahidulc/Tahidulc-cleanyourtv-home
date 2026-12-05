package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The family's TCL at its own size (its memory log, 3 Dec: 215,166 films and series, 26,466 channels, a guide of 4,941
 * channels and 95,998 programmes) with the catalogue in the lean store (TitleStore: what a small-memory TV keeps): all of
 * it read back as the app starts must add less than ALL_MB to the heap (the catalogue held whole was some 70 MB of the
 * TCL's 192 on its own), the store's index under INDEX_MB, and everything the screens ask of the catalogue still works
 * from the disk: the rows and their next titles, a title by its key with its story, search, the newest, TMDB's matching,
 * an M3U series' episodes, and the store read back from disk at the next start (not made again). The same catalogue held
 * whole is measured after, for the record. Every name is invented, every address .invalid.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LeanCatalogueTest {
    static final int TITLES = 215_166, CHANNELS = 26_466, GUIDE_CHANNELS = 4_941, PROGRAMMES = 95_998;
    static final double ALL_MB = 80, INDEX_MB = 16;

    private final Map<String, Double> sizes = new LinkedHashMap<>();
    private Context app;

    @After public void after() {
        StringBuilder b = new StringBuilder("\nTHE TCL'S SIZE, LEAN (MB, JVM heap once made)\n");
        for (Map.Entry<String, Double> e : sizes.entrySet()) b.append(String.format(Locale.ROOT, "  %-64s %8.1f%n", e.getKey(), e.getValue()));
        System.out.println(b);
        Catalog.leanForTests = null;
        Exec.inline = false;
        if (app != null) {
            Catalog.get(app).clear();
            Library.get(app).clear();
            Sources.clear(app);
        }
        EditorialData.freshCatalog();
    }

    private static double mb(long bytes) {
        return bytes / 1048576.0;
    }

    @Test public void theTclsLoadStaysUnder80MbWithTheCatalogueLean() throws Exception {
        Exec.inline = true;
        Library lib = Library.get(RuntimeEnvironment.getApplication());
        app = Library.appOf(lib);
        lib.clear();
        // This test's own app's catalogue (not one an earlier test made for its own).
        EditorialData.freshCatalog();
        Catalog cat = Catalog.get(app);
        cat.clear();
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "made-up"));
        String fp = Sources.fingerprint(app);
        long now = System.currentTimeMillis();
        TheFamilysSizeTest.writeChannels(app, fp, CHANNELS, GUIDE_CHANNELS);
        TheFamilysSizeTest.writeGuide(app, fp, now, GUIDE_CHANNELS, PROGRAMMES);
        TheFamilysSizeTest.writeCatalogue(Catalog.file(app, "p0"), now, TITLES);
        Catalog.leanForTests = true;

        long base = MemoryDietTest.used();
        Library.forgetRead(lib);
        lib.ensure();
        assertEquals(CHANNELS, lib.count());
        assertEquals(PROGRAMMES, lib.guideSize()[1]);
        long withGuide = MemoryDietTest.used();

        // As the app starts on the TCL: the lean store made from the catalogue's file (the first time), the rows' index with it.
        Catalog.forgetForTests(cat);
        long t0 = System.nanoTime();
        cat.ensure();
        double makeMs = (System.nanoTime() - t0) / 1e6;
        assertTrue(cat.lean());
        assertTrue(cat.ready());
        assertEquals(TITLES, cat.size());
        assertEquals(TITLES, cat.count(false) + cat.count(true));
        assertTrue("nothing held whole", cat.films().isEmpty() && cat.series().isEmpty());
        long withLean = MemoryDietTest.used();
        sizes.put("channels 26,466 + guide 4,941 ch / 95,998 programmes", mb(withGuide - base));
        sizes.put("catalogue 215,166 titles, lean (index, rows, newest)", mb(withLean - withGuide));
        sizes.put("the lean store's own index (its count)", mb(cat.leanBytes()));
        sizes.put("all of it, lean", mb(withLean - base));
        sizes.put("lean store made (ms, JVM)", makeMs);

        // The rows: each playlist category with its count, its titles read from the disk as the remote goes along it.
        List<Catalog.Category> rows = cat.playlistCategories(false);
        assertFalse(rows.isEmpty());
        Catalog.Category first = rows.get(0);
        assertTrue(first.count > Shelves.CATEGORY_MOST);
        List<Catalog.Title> head = cat.titlesOf(first, 0, Shelves.ROW), next = cat.titlesOf(first, Shelves.ROW, 2 * Shelves.ROW);
        assertEquals(Shelves.ROW, head.size());
        assertEquals(Shelves.ROW, next.size());
        for (Catalog.Title t : next) assertEquals(first.name, t.category);
        assertFalse(head.get(0).key.equals(next.get(0).key));
        // A row made as Movies makes it, and its next titles.
        Shelves.Shelf shelf = Shelves.make(app, new CategorySet.Entry("movies", "cat.x", first.name,
                Shelves.categorySource(false, first.playlist, first.name), 0, CategorySet.ROW, ""));
        assertEquals(Shelves.ROW, shelf.picks.size());
        assertTrue(shelf.more());
        Shelves.Shelf more = Shelves.more(app, shelf);
        assertEquals(2 * Shelves.ROW, more.picks.size());

        // A title by its key, whole (a series' story too), the same one asked again.
        Catalog.Title film = cat.title("p0|m|1000001"), show = cat.title("p0|s|500006");
        assertNotNull(film);
        assertNotNull(show);
        assertFalse(film.series);
        assertTrue(show.series);
        assertFalse(show.plot.isEmpty());
        assertSame(film, cat.title(film.key));

        // Search: through the names on disk, those starting with the words first.
        List<Catalog.Title> found = cat.search(film.name, false, 10);
        assertTrue(found.contains(film));
        List<Catalog.Title> some = cat.search("crimson", false, 20);
        assertEquals(20, some.size());
        for (Catalog.Title t : some) assertTrue(t.name, t.name.toLowerCase(Locale.ROOT).contains("crimson"));

        // The newest (Home's and the carousel's): by when added, newest first.
        List<Catalog.Title> recent = cat.recent(false, 120);
        assertEquals(120, recent.size());
        for (int i = 1; i < recent.size(); i++) assertTrue(recent.get(i - 1).added >= recent.get(i).added);

        // TMDB's lists matched to it.
        MatchIndex m = MatchIndex.of(cat);
        assertTrue(m.size() >= TITLES);
        Catalog.Title matched = m.find(false, film.name, null, Integer.parseInt(film.year));
        assertNotNull(matched);
        assertEquals(film.name, matched.name);

        // The next start: read back from disk (not made again), the same titles there.
        Catalog.forgetForTests(cat);
        RowIndex.forget();
        long t1 = System.nanoTime();
        cat.ensure();
        sizes.put("lean store read back at the next start (ms, JVM)", (System.nanoTime() - t1) / 1e6);
        assertTrue(cat.lean());
        assertEquals(TITLES, cat.size());
        assertEquals(film.name, cat.title(film.key).name);
        assertFalse(cat.playlistCategories(true).isEmpty());

        // For the record: the same catalogue held whole (as before, and as the Streamer still holds it).
        Catalog.leanForTests = false;
        long beforeWhole = MemoryDietTest.used();
        cat.rebuildForTests();
        assertFalse(cat.lean());
        assertEquals(TITLES, cat.films().size() + cat.series().size());
        long whole = MemoryDietTest.used();
        sizes.put("catalogue 215,166 titles held whole (before)", mb(whole - beforeWhole + (withLean - withGuide)));
        sizes.put("all of it, held whole (before)", mb(whole - base));

        assertTrue("lean index " + sizes, mb(cat.leanBytes()) < INDEX_MB);
        assertTrue("all of it, lean " + sizes, mb(withLean - base) < ALL_MB);
    }

    /** An M3U playlist's series kept lean: its episodes read from the playlist's file when its page asks. */
    @Test public void anM3uSeriesEpisodesComeFromItsFile() throws Exception {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        EditorialData.freshCatalog();
        Catalog cat = Catalog.get(app);
        cat.clear();
        Sources.put(app, "p0", "Home", new Source(Source.M3U, "http://provider.invalid/list.m3u", null, null, null, null));
        Catalog.leanForTests = true;
        StringBuilder m3u = new StringBuilder("#EXTM3U\n");
        for (int s = 1; s <= 3; s++) {
            for (int e = 1; e <= 6; e++) {
                m3u.append("#EXTINF:-1 group-title=\"Drama\",The Long Tide S0").append(s).append("E0").append(e).append('\n');
                m3u.append("http://provider.invalid/series/tide/").append(s).append('/').append(e).append(".mkv\n");
            }
        }
        m3u.append("#EXTINF:-1 group-title=\"Films\",Harbour Lights (2019)\nhttp://provider.invalid/movie/harbour.mkv\n");
        java.io.File f = Catalog.file(app, "p0");
        try (Catalog.M3uSink sink = Catalog.m3uSink(app, "p0")) {
            M3u.parse(new java.io.StringReader(m3u.toString()), sink);
            sink.save();
        }
        assertTrue(f.exists());
        Catalog.forgetForTests(cat);
        cat.ensure();
        assertTrue(cat.lean());
        List<Catalog.Title> shows = cat.search("long tide", true, 5);
        assertEquals(1, shows.size());
        List<Catalog.Episode> eps = cat.episodesOf(shows.get(0));
        assertNotNull(eps);
        assertEquals(18, eps.size());
        assertEquals(1, eps.get(0).season);
        assertEquals(3, eps.get(eps.size() - 1).season);
    }
}
