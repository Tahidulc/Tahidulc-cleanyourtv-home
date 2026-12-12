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
import org.robolectric.annotation.LooperMode;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Only what changed is read (Fetch.Spool, Library, Catalog): an answer read whole into a file first, a 304 or the very
 * bytes parsed last time leaving it unparsed: an M3U playlist (with and without ETag), its guide (no validators at all,
 * the same digest), and an Xtream account's film and series lists, each only the one that changed parsed again. A
 * made-up server on this machine.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class ConditionalFetchTest {
    private FakeHttp http;
    private Context app;
    private long now;

    @Before public void setUp() throws Exception {
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        waitIdle(Library.get(app));
        now = System.currentTimeMillis();
        http = new FakeHttp(5, 0, 0, 0);
        // This test's own catalogue (not one an earlier test made for its own context).
        EditorialData.freshCatalog();
        Catalog.leanForTests = false;
        Library.get(app).clear();
        Library.unholdForTests(Library.get(app));
        Playing.reset();
        StartClock.reset();
    }

    @After public void tearDown() throws Exception {
        waitIdle(Library.get(app));
        StreamGate.reset();
        Catalog.leanForTests = null;
        Library.get(app).clear();
        Sources.clear(app);
        http.close();
    }

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static void waitIdle(Library lib) throws Exception {
        long t0 = System.currentTimeMillis(), quiet = -1;
        while (System.currentTimeMillis() - t0 < 30_000) {
            boolean idle = Exec.busy() == 0 && !lib.busy() && !lib.guideBusy() && !Catalog.get(Library.appOf(lib)).busy();
            if (idle && quiet < 0) quiet = System.currentTimeMillis();
            if (!idle) quiet = -1;
            if (quiet > 0 && System.currentTimeMillis() - quiet > 200) return;
            Thread.sleep(5);
        }
        throw new AssertionError("never idle");
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
        return o.toString("UTF-8");
    }

    @Test public void aSpoolSaysWhetherItIsTheSameAsLastTime() throws Exception {
        Fetch.forget(app);
        String url = http.base() + "/big";
        File into = new File(app.getCacheDir(), "spool-test.gz");
        http.put("/big", b("<tv>one</tv>"), "application/xml", true);
        try (Fetch.Spool s = Fetch.spool(app, url, null, true, into)) {
            assertFalse(s.notModified);
            assertFalse("nothing kept before", s.same);
            try (InputStream in = s.open()) {
                assertEquals("<tv>one</tv>", read(in));
            }
            Fetch.keep(app, s.answer);
        }
        assertFalse("its file gone once closed", into.exists());
        // No validators, the same bytes: the same (never parsed).
        try (Fetch.Spool s = Fetch.spool(app, url, null, true, into)) {
            assertTrue(s.same);
        }
        // Changed: parsed from its file.
        http.put("/big", b("<tv>two</tv>"), "application/xml", true);
        try (Fetch.Spool s = Fetch.spool(app, url, null, true, into)) {
            assertFalse(s.same);
            try (InputStream in = s.open()) {
                assertEquals("<tv>two</tv>", read(in));
            }
            Fetch.keep(app, s.answer);
        }
        // An ETag: a 304, no body at all.
        http.put("/big", b("<tv>two</tv>"), "application/xml", true, "\"v2\"", 0, 0);
        try (Fetch.Spool s = Fetch.spool(app, url, null, true, into)) {
            Fetch.keep(app, s.answer);
        }
        http.resetCounts();
        try (Fetch.Spool s = Fetch.spool(app, url, null, true, into)) {
            assertTrue(s.notModified);
            assertNull(s.open());
        }
        assertEquals(1, http.notModified.get());
    }

    /** An M3U playlist of n channels whose guide is at /epg.xml (no validators: served the same, only the digest says so). */
    private void m3u(int n, String etag) {
        StringBuilder m = new StringBuilder("#EXTM3U url-tvg=\"" + http.base() + "/epg.xml\"\n");
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\"?><tv>");
        long from = now - now % 3600_000L;
        for (int i = 0; i < n; i++) {
            m.append("#EXTINF:-1 tvg-id=\"c").append(i).append(".uk\" group-title=\"News\",Channel ").append(i).append('\n')
                    .append("http://stream.invalid/").append(i).append(".ts\n");
            x.append("<programme start=\"").append(FamilyProvider.time(from)).append("\" stop=\"").append(FamilyProvider.time(from + 3600_000L))
                    .append("\" channel=\"c").append(i).append(".uk\"><title>Show ").append(i).append("</title></programme>");
        }
        http.put("/list.m3u", b(m.toString()), "audio/x-mpegurl", true, etag, 0, 0);
        http.put("/epg.xml", b(x.append("</tv>").toString()), "application/xml", true);
    }

    @Test public void anUnchangedM3uAndGuideAreNeverParsedAgain() throws Exception {
        m3u(12, null);
        Sources.put(app, "", "Home", new Source(Source.M3U, http.base() + "/list.m3u", "", "", "", ""));
        Library lib = Library.get(app);
        lib.refresh(null);
        waitIdle(lib);
        assertEquals("status: " + lib.status(), 12, lib.count());
        assertNotNull(lib.schedule(lib.every().get(0).key));
        Object ix = lib.index(), guide = Library.guideOf(lib);
        int m3u = Library.m3uParses.get(), xml = Library.guideParses.get();
        // Read again: the same bytes (no ETag): neither parsed, nothing made again.
        lib.refresh(null);
        waitIdle(lib);
        assertEquals("the playlist not parsed", m3u, Library.m3uParses.get());
        assertEquals("the guide not parsed", xml, Library.guideParses.get());
        assertSame(ix, lib.index());
        assertSame(guide, Library.guideOf(lib));
        assertTrue(UpdateLog.last, UpdateLog.last.matches(".*unchanged=\\S*live.*") && UpdateLog.last.matches(".*unchanged=\\S*guide.*"));
        // With an ETag: asked with it, a 304.
        m3u(12, "\"m1\"");
        lib.refresh(null);
        waitIdle(lib);
        http.resetCounts();
        int m3u2 = Library.m3uParses.get();
        lib.refresh(null);
        waitIdle(lib);
        assertTrue("a 304 for the playlist", http.notModified.get() >= 1);
        assertEquals(m3u2, Library.m3uParses.get());
        // The provider adds channels: parsed, made again.
        m3u(15, "\"m2\"");
        lib.refresh(null);
        waitIdle(lib);
        assertEquals(UpdateLog.last + " parses=" + (Library.m3uParses.get() - m3u2) + " status=" + lib.status(), 15, lib.count());
        assertEquals(m3u2 + 1, Library.m3uParses.get());
        assertFalse(ix == lib.index());
    }

    @Test public void onlyTheFilmOrSeriesListThatChangedIsParsedAgain() throws Exception {
        Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
        String json = "application/json";
        http.put(FamilyProvider.api(null), FamilyProvider.account(now), json, true);
        http.put(FamilyProvider.api("get_vod_categories"), b("[{\"category_id\":\"1\",\"category_name\":\"Action\"}]"), json, true);
        http.put(FamilyProvider.api("get_series_categories"), b("[{\"category_id\":\"1\",\"category_name\":\"British\"}]"), json, true);
        http.put(FamilyProvider.api("get_vod_streams"), b(films(3)), json, true);
        http.put(FamilyProvider.api("get_series"), b("[{\"series_id\":9,\"name\":\"Copper Orchard\",\"category_id\":\"1\"}]"), json, true);
        Catalog cat = Catalog.get(app);
        cat.refresh(true);
        waitIdle(Library.get(app));
        assertEquals("status: " + cat.status(), 3, cat.films().size());
        int parses = Catalog.listParses.get();
        Object films = cat.films();
        // The same lists again (no validators): neither parsed, nothing made again.
        cat.refresh(true);
        waitIdle(Library.get(app));
        assertEquals(parses, Catalog.listParses.get());
        assertSame(films, cat.films());
        // The films change, the series don't: only the films parsed; the series kept from the file as they were.
        http.put(FamilyProvider.api("get_vod_streams"), b(films(5)), json, true);
        cat.refresh(true);
        waitIdle(Library.get(app));
        assertEquals(parses + 1, Catalog.listParses.get());
        assertEquals(5, cat.films().size());
        assertEquals(1, cat.series().size());
        assertEquals("Copper Orchard", cat.series().get(0).name);
    }

    private String films(int n) {
        StringBuilder f = new StringBuilder("[");
        for (int i = 0; i < n; i++) {
            if (i > 0) f.append(',');
            f.append("{\"stream_id\":").append(500 + i).append(",\"name\":\"Lantern Harbour ").append(i).append("\",\"category_id\":\"1\",")
                    .append("\"added\":\"").append(now / 1000 - i).append("\",\"container_extension\":\"mkv\"}");
        }
        return f.append(']').toString();
    }
}
