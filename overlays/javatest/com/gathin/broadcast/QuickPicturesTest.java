package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Programme pictures found quickly, the same in both apps: a catalogue's picture shown before it is checked and replaced
 * afterwards only when it was a placeholder card (PicFinder.quick, vet); each check kept on disk, so the next start asks
 * nothing again; the catalogues' pages read side by side, a screen's worth ahead (prefetch); and each picture asked for
 * at the width it is drawn (PicSources.atWidth). Made-up catalogues on a made-up server (GuideWorld, FakeHttp).
 */
public class QuickPicturesTest {
    private FakeHttp http;
    private File dir;

    @After public void after() throws Exception {
        PicFetch.route = null;
        if (http != null) http.close();
        if (dir != null) {
            File[] all = dir.listFiles();
            if (all != null) for (File f : all) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    private GuideWorld world(int latencyMs) throws Exception {
        http = new FakeHttp(latencyMs, 0, 0, 0);
        GuideWorld w = new GuideWorld(http, System.currentTimeMillis());
        PicFetch.route = w.route();
        dir = Files.createTempDirectory("quick-pictures").toFile();
        return w;
    }

    /** A programme on Sky Sports Main Event (Sky's only) whose episode picture is Sky's "Image unavailable" card. */
    private static GuideWorld.Programme placeholder(GuideWorld w) {
        for (GuideWorld.Programme p : w.screen) if (p.channel == 4 && GuideWorld.unavailable(p.channel, p.start)) return p;
        throw new AssertionError("the world has one");
    }

    @Test public void aPictureIsShownBeforeItIsCheckedAndReplacedOnlyWhenAPlaceholder() throws Exception {
        GuideWorld w = world(5);
        PicFinder f = new PicFinder(dir, null, 640, 640);
        GuideWorld.Programme bad = placeholder(w);
        PicFinder.Programme p = PicTimingTest.programme(bad);
        http.resetCounts();
        PicFinder.Found quick = f.quick(p);
        // At once: Sky's picture, not checked (no HEAD asked for yet).
        assertEquals(PicFinder.SKY, quick.source);
        String sky = SkyListing.picture(GuideWorld.uuid(4, bad.start), 640);
        assertEquals(Arrays.asList(sky), PicSources.parts(quick.chain));
        assertEquals(Arrays.asList(sky), quick.unvetted);
        assertEquals("no picture checked before it is shown", 0, http.asked("/images.metadata.sky.com/pd-image/" + GuideWorld.uuid(4, bad.start)
                + "/16-9/640"));
        // Checked later: the card is found out, and the season's picture takes its place.
        PicFinder.Found again = f.vet(quick, p);
        assertNotNull(again);
        assertEquals(PicFinder.SKY_SERIES, again.source);
        assertFalse(again.chain.contains(sky));
        assertTrue(again.unvetted.isEmpty());

        // One that is a picture: shown at once, and the check leaves it as it is.
        GuideWorld.Programme good = null;
        for (GuideWorld.Programme q : w.screen) if (q.channel == 4 && !GuideWorld.unavailable(q.channel, q.start)) good = q;
        assertNotNull(good);
        PicFinder.Found fine = f.quick(PicTimingTest.programme(good));
        assertEquals(1, fine.unvetted.size());
        assertNull(f.vet(fine, PicTimingTest.programme(good)));
        // Checked now: the next look takes it without a check.
        assertTrue(f.quick(PicTimingTest.programme(good)).unvetted.isEmpty());
    }

    @Test public void theChecksAreKeptOnDiskForTheNextStart() throws Exception {
        GuideWorld w = world(5);
        GuideWorld.Programme bad = placeholder(w);
        PicFinder first = new PicFinder(dir, null, 640, 640);
        assertNotNull(first.vet(first.quick(PicTimingTest.programme(bad)), PicTimingTest.programme(bad)));
        // The app started again: a new finder with the same folder knows the card already (nothing asked again).
        http.resetCounts();
        PicFinder next = new PicFinder(dir, null, 640, 640);
        PicFinder.Found f = next.quick(PicTimingTest.programme(bad));
        assertEquals(PicFinder.SKY_SERIES, f.source);
        assertTrue(f.unvetted.isEmpty());
        assertEquals("the catalogues' pages and the checks from disk", 0, http.requests.get());
        // A check that can't be told now (away from the network) is never kept.
        PicFetch.route = null;
        PicFetch fetch = new PicFetch(dir);
        assertNull(fetch.head("http://127.0.0.1:1/none.jpg"));
        assertNull(fetch.keptHead("http://127.0.0.1:1/none.jpg", 60_000));
    }

    @Test public void theCataloguesArePrefetchedSideBySideAndEachPageOnce() throws Exception {
        GuideWorld w = world(150);
        PicFinder f = new PicFinder(dir, null, 640, 640);
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String[] c : GuideWorld.CHANNELS) names.add(c[0]);
        f.prefetch(names, w.from, w.to);
        assertTrue("several pages at once: " + http.mostOpen.get(), http.mostOpen.get() >= 2);
        assertTrue("at most " + PicFinder.PREFETCH_AT_ONCE + " at once: " + http.mostOpen.get(), http.mostOpen.get() <= PicFinder.PREFETCH_AT_ONCE);
        // Then the screen needs no page it hasn't got; many asking at once ask for each page once.
        http.resetCounts();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Future<PicFinder.Found>> all = new java.util.ArrayList<>();
        for (GuideWorld.Programme p : w.screen) all.add(pool.submit(() -> f.quick(PicTimingTest.programme(p))));
        for (Future<PicFinder.Found> x : all) assertFalse(x.get().chain.isEmpty());
        pool.shutdown();
        assertEquals(0, http.requests.get());
    }

    @Test public void eachPictureIsAskedForAtTheWidthItIsDrawn() {
        String sky = SkyListing.picture("abc", 640);
        // A guide cell (an hour, a row high) shows the picture at its height: Sky's smallest.
        assertEquals(SkyListing.picture("abc", 320), PicSources.atWidth(sky, PicSources.drawnWidth(600, 86)));
        assertTrue(PicSources.drawnWidth(600, 86) < 200);
        // A panel about its shape: the width that covers it; a whole screen the largest.
        assertEquals(SkyListing.picture("abc", 640), PicSources.atWidth(sky, PicSources.drawnWidth(1100, 330)));
        assertEquals(SkyListing.picture("abc", 1920), PicSources.atWidth(sky, PicSources.drawnWidth(1920, 1080)));
        assertEquals(SkyListing.picture("abc", 1920), PicSources.atWidth(sky, 4000));
        String virgin = Catalogues.virginImage("crid:~~2F~~2Fmade.up~~2F7", 1280);
        assertEquals(Catalogues.virginImage("crid:~~2F~~2Fmade.up~~2F7", 640), PicSources.atWidth(virgin, 150));
        assertEquals(Catalogues.virginImage("crid:~~2F~~2Fmade.up~~2F7", 1920), PicSources.atWidth(virgin, 1500));
        // Any other address as it is (Freeview's one width, TMDB's, the guide's own).
        String fv = "https://img.freeview.invalid/p/1.jpg?w=800";
        assertEquals(fv, PicSources.atWidth(fv, 150));
        assertEquals(Arrays.asList(fv), PicSources.widths(fv));
        assertEquals("its own, then its other widths", 4, PicSources.widths(sky).size());
        assertEquals(sky, PicSources.widths(sky).get(0));
    }
}
