package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The films and series catalogue kept between starts as it was built (CatalogCache): read back it is the very catalogue
 * (the titles in their order with their copies, the categories, each playlist's own, the newest first, the names search
 * reads, an M3U series' episodes from its file); kept only for this build and these playlists' files (a stale one of the
 * same playlists shown while it is built again, then put in its place); a file cut short or broken never used. Made-up
 * playlists.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CatalogCacheTest {
    private Context app;
    private File dir;

    @Before public void setUp() {
        // The context the app's singletons keep, and this test's own catalogue (not one an earlier test made).
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        EditorialData.freshCatalog();
        dir = new File(app.getCacheDir(), "catalog-cache-test");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
    }

    @After public void tearDown() {
        Exec.inline = false;
        Catalog.leanForTests = null;
        Catalog.useCache = true;
        Catalog.get(app).clear();
        Sources.clear(app);
    }

    /** A playlist's catalogue file (as M3uSink writes one): films in two categories, a series with two episodes. */
    private static String text(String tag, int films) {
        StringBuilder b = new StringBuilder("v1\tm3u\t1\n");
        b.append("c\tm\tAction\tAction\nc\tm\tDrama\tDrama\nc\ts\tShows\tShows\n");
        for (int i = 0; i < films; i++) {
            b.append("m\t").append(tag).append(i).append("\tFilm ").append(i).append(" (20").append(10 + i).append(")\t")
                    .append(i % 2 == 0 ? "Action" : "Drama").append("\thttp://img.invalid/").append(i).append(".jpg\t7\t")
                    .append(1_700_000_000_000L + i * 1000L).append("\tmkv\t20").append(10 + i).append("\thttp://vod.invalid/")
                    .append(tag).append(i).append(".mkv\t\t\n");
        }
        b.append("s\tshow-").append(tag).append("\tHarbour Lights (2019)\tShows\thttp://img.invalid/s.jpg\t8\t0\t2019\tA town.\t\n");
        b.append("e\tshow-").append(tag).append("\t1\t1\tPilot\thttp://vod.invalid/e1.mkv\t\t\t\n");
        b.append("e\tshow-").append(tag).append("\t1\t2\tSecond\thttp://vod.invalid/e2.mkv\t\t\t\n");
        return b.toString();
    }

    private Catalog.Read read(String name, String source, String body) throws Exception {
        File f = new File(dir, name);
        Files.write(f.toPath(), body.getBytes(StandardCharsets.UTF_8));
        return Catalog.read(f, source, null);
    }

    private static List<String> keys(List<Catalog.Title> l) {
        List<String> out = new ArrayList<>();
        for (Catalog.Title t : l) out.add(t.key);
        return out;
    }

    @Test public void aCatalogueReadBackIsTheOneWritten() throws Exception {
        // Two playlists with the same films (named the same, the same year): the second's are the first's copies.
        Catalog.Model m = Catalog.merge(Arrays.asList(read("a.tsv", "p0", text("a", 6)), read("b.tsv", "p1", text("b", 4))));
        assertNotNull("episodes left in their files: the copy can keep it", m.spans);
        File f = new File(dir, "merged.bin");
        assertTrue(CatalogCache.write(f, 42, "p0:1:2;p1:3:4;", m));
        CatalogCache.Got got = CatalogCache.read(f, 42, "p0:1:2;p1:3:4;", false, id -> new File(dir, id.equals("p0") ? "a.tsv" : "b.tsv"));
        assertNotNull(got);
        assertFalse(got.stale);
        Catalog.Model back = got.model;
        assertEquals(keys(m.films), keys(back.films));
        assertEquals(keys(m.series), keys(back.series));
        for (int i = 0; i < m.films.size(); i++) {
            Catalog.Title x = m.films.get(i), y = back.films.get(i);
            assertEquals(x.name, y.name);
            assertEquals(x.year, y.year);
            assertEquals(x.category, y.category);
            assertEquals(x.poster, y.poster);
            assertEquals(x.added, y.added);
            assertEquals(x.ext, y.ext);
            assertEquals(x.url, y.url);
            assertEquals(x.row, y.row);
            assertEquals(keys(x.copies), keys(y.copies));
        }
        assertEquals("film 0 is in both playlists", 1, back.films.get(0).copies.size());
        // A copy's key gives the title shown.
        Catalog.Title copy = back.films.get(0).copies.get(0);
        assertSame(back.films.get(0), back.byKey.get(copy.key));
        assertSame(back.series.get(0), back.byKey.get(back.series.get(0).key));
        // The categories, each playlist's own, the newest first.
        assertEquals(m.filmCategories.size(), back.filmCategories.size());
        for (int i = 0; i < m.filmCategories.size(); i++) {
            assertEquals(m.filmCategories.get(i).name, back.filmCategories.get(i).name);
            assertEquals(keys(m.filmCategories.get(i).titles), keys(back.filmCategories.get(i).titles));
        }
        assertEquals(m.filmByPlaylist.size(), back.filmByPlaylist.size());
        for (int i = 0; i < m.filmByPlaylist.size(); i++) {
            assertEquals(m.filmByPlaylist.get(i).playlist, back.filmByPlaylist.get(i).playlist);
            assertEquals(m.filmByPlaylist.get(i).name, back.filmByPlaylist.get(i).name);
            assertEquals(keys(m.filmByPlaylist.get(i).titles), keys(back.filmByPlaylist.get(i).titles));
        }
        assertEquals(m.seriesByPlaylist.size(), back.seriesByPlaylist.size());
        assertEquals(keys(m.datedFilms), keys(back.datedFilms));
        // The names as search reads them, and a series' episodes from its playlist's file.
        for (int i = 0; i < m.films.size(); i++) assertEquals(m.filmNames.name(i), back.filmNames.name(i));
        List<Catalog.Episode> eps = back.episodes.get(back.series.get(0).key);
        assertNotNull(eps);
        assertEquals(2, eps.size());
        assertEquals("Pilot", eps.get(0).title);
    }

    @Test public void itIsKeptOnlyForThisBuildAndThesePlaylists() throws Exception {
        Catalog.Model m = Catalog.merge(Arrays.asList(read("a.tsv", "p0", text("a", 3))));
        File f = new File(dir, "merged-2.bin");
        assertTrue(CatalogCache.write(f, 42, "p0:10:20;", m));
        java.util.function.Function<String, File> files = id -> new File(dir, "a.tsv");
        assertNull("another build (an update)", CatalogCache.read(f, 43, "p0:10:20;", true, files));
        assertNull("the playlist's file written again", CatalogCache.read(f, 42, "p0:11:21;", false, files));
        CatalogCache.Got stale = CatalogCache.read(f, 42, "p0:11:21;", true, files);
        assertNotNull("shown while it is built again", stale);
        assertTrue(stale.stale);
        assertEquals("p0:10:20;", stale.from);
        assertNull("another playlist added: never shown stale", CatalogCache.read(f, 42, "p0:11:21;p1:1:1;", true, files));
        assertEquals("p0;p1;", CatalogCache.ids("p0:1:2;p1:-;"));
    }

    @Test public void aBrokenOrCutShortCopyIsNeverUsed() throws Exception {
        Catalog.Model m = Catalog.merge(Arrays.asList(read("a.tsv", "p0", text("a", 8))));
        File f = new File(dir, "merged-3.bin");
        assertTrue(CatalogCache.write(f, 42, "p0:1:1;", m));
        long whole = f.length();
        // Cut short: never used, and gone.
        try (RandomAccessFile r = new RandomAccessFile(f, "rw")) {
            r.setLength(whole * 2 / 3);
        }
        assertNull(CatalogCache.read(f, 42, "p0:1:1;", false, id -> new File(dir, "a.tsv")));
        assertFalse("thrown away", f.exists());
        // Garbage after a good head.
        assertTrue(CatalogCache.write(f, 42, "p0:1:1;", m));
        try (RandomAccessFile r = new RandomAccessFile(f, "rw")) {
            r.seek(whole / 2);
            for (int i = 0; i < 64; i++) r.write(0xff);
        }
        assertNull(CatalogCache.read(f, 42, "p0:1:1;", false, id -> new File(dir, "a.tsv")));
        // Not a copy at all.
        Files.write(f.toPath(), "not a catalogue".getBytes(StandardCharsets.UTF_8));
        assertNull(CatalogCache.read(f, 42, "p0:1:1;", false, id -> new File(dir, "a.tsv")));
    }

    @Test public void theAppReadsItBackAndBuildsAStaleOneAgainBehindIt() throws Exception {
        Exec.inline = true;
        Catalog.leanForTests = false;
        Catalog cat = Catalog.get(app);
        cat.clear();
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "made-up"));
        File text = Catalog.file(app, "p0");
        Files.write(text.toPath(), text("a", 5).getBytes(StandardCharsets.UTF_8));
        // The first start: built from the playlist's own file, the merged copy kept.
        Catalog.forgetForTests(cat);
        cat.ensure();
        assertEquals(5, cat.films().size());
        assertTrue("kept", Catalog.cacheFile(app).exists());
        // The next: straight from the merged copy.
        StartClock.reset();
        StartClock.begin();
        Catalog.forgetForTests(cat);
        cat.ensure();
        assertEquals(5, cat.films().size());
        assertEquals(1, cat.series().size());
        assertTrue(StartClock.line(), StartClock.step("cache.films.merged") >= 0);
        assertEquals("nothing merged again", -1, StartClock.step("films.merge"));
        assertFalse(cat.playlistCategories(false).isEmpty());
        // The playlist's file written anew (a refresh while the films were let go): the old one shown, built again behind.
        Files.write(text.toPath(), text("a", 7).getBytes(StandardCharsets.UTF_8));
        //noinspection ResultOfMethodCallIgnored
        text.setLastModified(text.lastModified() + 5_000L);
        StartClock.reset();
        StartClock.begin();
        Catalog.forgetForTests(cat);
        cat.ensure();
        assertTrue("the stale copy read first", StartClock.step("cache.films.merged") >= 0);
        assertEquals("then built again and put in its place", 7, cat.films().size());
        // And kept for the next start.
        StartClock.reset();
        StartClock.begin();
        Catalog.forgetForTests(cat);
        cat.ensure();
        assertEquals(7, cat.films().size());
        assertEquals(-1, StartClock.step("films.merge"));
        StartClock.reset();
    }
}
