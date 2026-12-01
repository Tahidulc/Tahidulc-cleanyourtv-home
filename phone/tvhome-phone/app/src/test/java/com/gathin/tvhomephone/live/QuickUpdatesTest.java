package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.FakeHttp;
import com.gathin.broadcast.FamilyProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The phone's playlist update kept quick (Library, Vod, Fetch, ApiGate): an unchanged playlist asked with what the
 * server said last time and skipped, the old channels on screen until the new are in, the films' index left as it is
 * when its lists are the same (and only the changed list read when one is), never more than three reads at once and
 * none while a stream starts. A small made-up Xtream provider.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class QuickUpdatesTest {
    private FakeHttp http;
    private Context app;
    private long now;
    private Sources.Entry entry;

    @Before public void provider() throws Exception {
        app = libraryContext();
        now = System.currentTimeMillis();
        http = new FakeHttp(20, 0, 0, 0);
        serve(30, "a", "f1");
        Library.get(app).clear();
        entry = Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
    }

    @After public void after() throws Exception {
        ApiGate.startedNow(false);
        Vod.dayMs = 24 * 3600_000L;
        Library.get(app).clear();
        http.close();
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private void serve(int n, String tag, String films) {
        StringBuilder live = new StringBuilder("[");
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\"?><tv>");
        long from = now - now % 3600_000L;
        for (int i = 0; i < n; i++) {
            if (i > 0) live.append(',');
            live.append("{\"name\":\"UK: Channel ").append(tag).append(i).append("\",\"stream_type\":\"live\",\"stream_id\":").append(100 + i)
                    .append(",\"epg_channel_id\":\"c").append(i).append(".uk\",\"category_id\":\"1\"}");
            x.append("<programme start=\"").append(FamilyProvider.time(from)).append("\" stop=\"").append(FamilyProvider.time(from + 3600_000L))
                    .append("\" channel=\"c").append(i).append(".uk\"><title>Show ").append(i).append("</title></programme>");
        }
        String json = "application/json";
        http.put(FamilyProvider.api(null), FamilyProvider.account(now), json, true);
        http.put(FamilyProvider.api("get_live_categories"), bytes("[{\"category_id\":\"1\",\"category_name\":\"UK| News\"}]"), json, true, "\"c\"", 0, 0);
        http.put(FamilyProvider.api("get_live_streams"), bytes(live.append(']').toString()), json, true, "\"live-" + tag + "\"", 0, 0);
        http.put(FamilyProvider.xmltvPath(), bytes(x.append("</tv>").toString()), "application/xml", true, null, now - 60_000L, 0);
        http.put(FamilyProvider.api("get_vod_categories"), bytes("[{\"category_id\":\"7\",\"category_name\":\"EN| Films\"}]"), json, true, "\"vc\"", 0, 0);
        http.put(FamilyProvider.api("get_series_categories"), bytes("[{\"category_id\":\"8\",\"category_name\":\"EN| Series\"}]"), json, true, "\"sc\"", 0, 0);
        String list = "f1".equals(films) ? "[{\"stream_id\":1,\"name\":\"EN - Silent Harbour (1999)\",\"category_id\":\"7\"}]"
                : "[{\"stream_id\":1,\"name\":\"EN - Silent Harbour (1999)\",\"category_id\":\"7\"},{\"stream_id\":2,\"name\":\"EN - New Arrival (2026)\",\"category_id\":\"7\"}]";
        http.put(FamilyProvider.api("get_vod_streams"), bytes(list), json, true, "\"" + films + "\"", 0, 0);
        http.put(FamilyProvider.api("get_series"), bytes("[{\"series_id\":5,\"name\":\"EN - Lantern House\",\"category_id\":\"8\"}]"), json, true,
                "\"s\"", 0, 0);
    }

    /** An update to its end (its log line written). */
    private static void update(Library lib) throws Exception {
        String before = UpdateLog.last;
        lib.refresh(null);
        long t0 = System.currentTimeMillis();
        //noinspection StringEquality: the line the update writes as it ends, a new one
        while (UpdateLog.last == before) {
            if (System.currentTimeMillis() - t0 > 30_000) throw new AssertionError("the update never ended");
            Thread.sleep(5);
        }
    }

    @Test public void anUnchangedPlaylistIsAskedWithWhatTheServerSaidAndSkipped() throws Exception {
        Library lib = Library.get(app);
        update(lib);
        assertEquals(30, lib.count());
        Channel c = lib.byKey("x:100");
        assertNotNull(c);
        http.resetCounts();
        update(lib);
        assertTrue("the lists and the guide answered 304: " + http.notModified.get(), http.notModified.get() >= 3);
        assertSame("nothing made again", c, lib.byKey("x:100"));
        assertTrue(UpdateLog.last, UpdateLog.last.contains("unchanged=live,guide"));
        serve(31, "b", "f1");
        update(lib);
        assertEquals(31, lib.count());
        assertEquals("UK: Channel b0", lib.byKey("x:100").name);
    }

    @Test public void theOldChannelsStayUntilTheNewAreIn() throws Exception {
        Library lib = Library.get(app);
        update(lib);
        Channel c = lib.byKey("x:100");
        serve(40, "c", "f1");
        http.latencyMs = 400;
        lib.refresh(null);
        boolean sawBusy = false;
        while (lib.busy()) {
            sawBusy = true;
            // Never empty: the old channels until the new are swapped in (the copy is written after).
            int n = lib.count();
            assertTrue("old or new, never none: " + n, n == 30 || n == 40);
            if (n == 30) assertSame(c, lib.byKey("x:100"));
            Thread.sleep(10);
        }
        assertTrue(sawBusy);
        assertEquals(40, lib.count());
    }

    @Test public void theFilmsIndexStaysWhenTheSameAndOnlyTheChangedListIsRead() throws Exception {
        File f = Vod.index(app, entry);
        assertTrue(f.exists());
        long was = f.lastModified(), len = f.length();
        Vod.dayMs = 0;
        http.resetCounts();
        Vod.index(app, entry);
        assertEquals("the index left as it is", was, f.lastModified());
        assertEquals(len, f.length());
        assertTrue(http.notModified.get() >= 2);
        // A new film: only the films' list sent again, the series' rows kept from the index.
        serve(30, "a", "f2");
        http.resetCounts();
        Vod.index(app, entry);
        assertEquals("one list sent whole", 1, http.requests.get() - http.notModified.get() - 2);
        String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        assertTrue(text.contains("New Arrival"));
        assertTrue(text.contains("Lantern House"));
        assertTrue(text.contains("EN| Series"));
    }

    @Test public void readsWaitForAStreamStartingAndAreNeverMoreThanThree() throws Exception {
        http.latencyMs = 300;
        AtomicLong first = new AtomicLong();
        long t0 = System.nanoTime() / 1_000_000L;
        http.onRequest = p -> first.compareAndSet(0, System.nanoTime() / 1_000_000L);
        ApiGate.startedNow(true);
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
        assertTrue("nothing asked while the stream started", first.get() - t0 >= ApiGate.START_MS - 50);
        assertTrue("at most three at once: " + http.mostOpen.get(), http.mostOpen.get() <= ApiGate.AT_ONCE);
        assertFalse(ApiGate.starting());
    }

    /** The context the library keeps (it is made once, by the first test to ask): its files and settings. */
    static Context libraryContext() throws Exception {
        Library lib = Library.get(RuntimeEnvironment.getApplication());
        java.lang.reflect.Field f = Library.class.getDeclaredField("app");
        f.setAccessible(true);
        return (Context) f.get(lib);
    }
}
