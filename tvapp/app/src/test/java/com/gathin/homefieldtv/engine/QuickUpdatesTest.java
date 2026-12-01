package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A playlist update kept quick (Library, Catalog, Fetch, ApiGate): an unchanged playlist asked with what the server
 * said last time and skipped (nothing parsed, made or written again), the channels read side by side giving the same
 * lists as one after another, the old lists on screen until the new ones are in, never more than three reads at once
 * and none while a stream starts, and the guide's own pictures kept in its disk copy. A small made-up Xtream provider.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class QuickUpdatesTest {
    private FakeHttp http;
    private Context app;
    private long now;

    @Before public void provider() throws Exception {
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        now = System.currentTimeMillis();
        http = new FakeHttp(20, 0, 0, 0);
        serve(http, 30, "a");
        Library.get(app).clear();
        Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
    }

    @After public void after() throws Exception {
        StreamGate.reset();
        Library.get(app).clear();
        Sources.clear(app);
        http.close();
    }

    /** n channels in three categories (the third listed first), a guide for each with a picture; tag in the names. */
    private void serve(FakeHttp h, int n, String tag) {
        StringBuilder live = new StringBuilder("[");
        for (int i = 0; i < n; i++) {
            if (i > 0) live.append(',');
            live.append("{\"num\":").append(i + 1).append(",\"name\":\"UK: Channel ").append(tag).append(i).append("\",\"stream_type\":\"live\",")
                    .append("\"stream_id\":").append(100 + i).append(",\"stream_icon\":\"http://logos.invalid/").append(i).append(".png\",")
                    .append("\"epg_channel_id\":\"c").append(i).append(".uk\",\"category_id\":\"").append(i % 3 + 1).append("\",\"tv_archive\":")
                    .append(i == 0 ? 1 : 0).append(",\"tv_archive_duration\":").append(i == 0 ? 2 : 0).append('}');
        }
        String cats = "[{\"category_id\":\"3\",\"category_name\":\"UK| Sport\"},{\"category_id\":\"1\",\"category_name\":\"UK| News\"},"
                + "{\"category_id\":\"2\",\"category_name\":\"UK| Films\"}]";
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\"?><tv>");
        long from = now - now % 3600_000L;
        for (int i = 0; i < n; i++) {
            x.append("<programme start=\"").append(FamilyProvider.time(from)).append("\" stop=\"").append(FamilyProvider.time(from + 3600_000L))
                    .append("\" channel=\"c").append(i).append(".uk\"><title>Show ").append(i).append("</title>")
                    .append("<icon src=\"https://img.invalid/epg/").append(i).append(".jpg\"/></programme>");
        }
        x.append("</tv>");
        String json = "application/json";
        h.put(FamilyProvider.api(null), FamilyProvider.account(now), json, true);
        h.put(FamilyProvider.api("get_live_categories"), bytes(cats), json, true, "\"cats-" + tag + "\"", 0, 0);
        h.put(FamilyProvider.api("get_live_streams"), bytes(live.append(']').toString()), json, true, "\"live-" + tag + "\"", 0, 0);
        h.put(FamilyProvider.xmltvPath(), bytes(x.toString()), "application/xml", true, null, now - 60_000L, 0);
        for (String a : new String[]{"get_vod_categories", "get_series_categories", "get_vod_streams", "get_series"}) {
            h.put(FamilyProvider.api(a), bytes("[]"), json, true);
        }
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static void waitIdle(Library lib) throws Exception {
        long t0 = System.currentTimeMillis(), quiet = -1;
        while (System.currentTimeMillis() - t0 < 30_000) {
            boolean idle = Exec.busy() == 0 && !lib.busy() && !lib.guideBusy();
            if (idle && quiet < 0) quiet = System.currentTimeMillis();
            if (!idle) quiet = -1;
            if (quiet > 0 && System.currentTimeMillis() - quiet > 200) return;
            Thread.sleep(5);
        }
        throw new AssertionError("never idle");
    }

    @Test public void anUnchangedPlaylistIsAskedWithWhatTheServerSaidAndSkipped() throws Exception {
        Library lib = Library.get(app);
        lib.refresh(null);
        waitIdle(lib);
        assertEquals("status: " + lib.status(), 30, lib.count());
        Object ix = lib.index(), guide = Library.guideOf(lib);
        http.resetCounts();
        lib.refresh(null);
        waitIdle(lib);
        assertTrue("the lists and the guide answered 304: " + http.notModified.get(), http.notModified.get() >= 3);
        assertSame("nothing made again", ix, lib.index());
        assertSame("the guide kept", guide, Library.guideOf(lib));
        assertTrue(UpdateLog.last, UpdateLog.last.contains("unchanged=live,guide"));
        // The provider changes its list: read whole, made again.
        serve(http, 31, "b");
        lib.refresh(null);
        waitIdle(lib);
        assertEquals(31, lib.count());
        assertFalse(ix == lib.index());
    }

    @Test public void theSameAnswerWithoutValidatorsIsSkippedByItsDigest() throws Exception {
        Fetch.forget(app);
        String url = http.base() + "/plain";
        http.put("/plain", bytes("[1,2,3]"), "application/json", true);
        try (Fetch.Answer a = Fetch.get(app, url, null, true)) {
            assertFalse(a.notModified);
            assertFalse(Fetch.same(app, a));
            Fetch.finish(a);
            Fetch.keep(app, a);
        }
        try (Fetch.Answer a = Fetch.get(app, url, null, true)) {
            Fetch.finish(a);
            assertTrue(Fetch.same(app, a));
        }
        http.put("/plain", bytes("[1,2,4]"), "application/json", true);
        try (Fetch.Answer a = Fetch.get(app, url, null, true)) {
            Fetch.finish(a);
            assertFalse(Fetch.same(app, a));
        }
        // What is kept is kept by the address's hash: never the address (it holds the login).
        String all = app.getSharedPreferences("fetched", Context.MODE_PRIVATE).getAll().toString();
        assertFalse(all.contains("127.0.0.1"));
    }

    @Test public void theStreamedListsAreTheSameAsBefore() throws Exception {
        Library lib = Library.get(app);
        lib.refresh(null);
        waitIdle(lib);
        List<Channel> got = lib.every();
        assertEquals(30, got.size());
        // In the categories' order (Sport, News, Films), each category's channels in the provider's order.
        String[] order = {"UK| Sport", "UK| News", "UK| Films"};
        int at = 0;
        for (String g : order) {
            for (int i = 0; i < 30; i++) {
                if (!order[(i % 3 + 1) % 3].equals(g)) continue;
                Channel c = got.get(at++);
                assertEquals("x:" + (100 + i), c.key);
                assertEquals("UK: Channel a" + i, c.name);
                assertEquals(g, c.group);
                assertEquals("c" + i + ".uk", c.tvgId);
                assertTrue(c.url.endsWith("/" + (100 + i) + ".m3u8"));
                assertEquals(i == 0 ? 2 : 0, c.archiveDays);
            }
        }
    }

    @Test public void theOldListsStayOnScreenUntilTheNewAreIn() throws Exception {
        Library lib = Library.get(app);
        lib.refresh(null);
        waitIdle(lib);
        Object ix = lib.index();
        serve(http, 40, "c");
        http.latencyMs = 400;
        lib.refresh(null);
        boolean sawBusy = false;
        while (lib.busy()) {
            sawBusy = true;
            // Never empty: the old channels until the new are swapped in (the copy is written after).
            int n = lib.count();
            assertTrue("old or new, never none: " + n, n == 30 || n == 40);
            if (n == 30) assertSame(ix, lib.index());
            Thread.sleep(10);
        }
        assertTrue(sawBusy);
        waitIdle(lib);
        assertEquals(40, lib.count());
    }

    @Test public void readsWaitForAStreamStartingAndAreNeverMoreThanThree() throws Exception {
        http.latencyMs = 300;
        AtomicLong first = new AtomicLong();
        http.onRequest = p -> first.compareAndSet(0, StreamGate.now());
        long t0 = StreamGate.now();
        StreamGate.startedNow(true);
        assertTrue(StreamGate.starting());
        List<Thread> ts = new ArrayList<>();
        List<Throwable> bad = Collections.synchronizedList(new ArrayList<>());
        for (int i = 0; i < 8; i++) {
            Thread t = new Thread(() -> {
                try (InputStream in = Fetch.open(http.base() + FamilyProvider.api(null), null)) {
                    //noinspection StatementWithEmptyBody
                    while (in.read() >= 0) { }
                } catch (Throwable e) {
                    bad.add(e);
                }
            });
            ts.add(t);
            t.start();
        }
        for (Thread t : ts) t.join(30_000);
        assertTrue(bad.toString(), bad.isEmpty());
        assertTrue("nothing asked while the stream started", first.get() - t0 >= StreamGate.START_MS - 50);
        assertTrue("at most three at once: " + http.mostOpen.get(), http.mostOpen.get() <= ApiGate.AT_ONCE);
        assertEquals(0, ApiGate.open());
    }

    @Test public void theGuidesOwnPicturesAreKeptInItsDiskCopy() throws Exception {
        Library lib = Library.get(app);
        lib.refresh(null);
        waitIdle(lib);
        Guide.Schedule s = lib.schedule("x:105");
        assertNotNull(s);
        assertEquals("https://img.invalid/epg/5.jpg", s.pic(0));
        // The app opened again: the guide read back from its copy, its pictures with it.
        Library.forgetRead(lib);
        lib.holdRefresh(60_000L);
        lib.ensure();
        waitIdle(lib);
        Guide.Schedule back = lib.schedule("x:105");
        assertNotNull(back);
        assertFalse(back == s);
        assertEquals("https://img.invalid/epg/5.jpg", back.pic(0));
    }
}
