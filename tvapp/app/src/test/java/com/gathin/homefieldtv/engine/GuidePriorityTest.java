package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.homefieldtv.prefs.Categories;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The guide's channels watched first (GuideCopy, Library): its disk copy keeps the favourites, the recent and last
 * channels and the guide's first rows ahead of the rest; a start reads those alone, the rest after the live picture has
 * settled on the quiet thread a part at a time, and a channel a screen shows meanwhile is read from the copy at once.
 * A channel in a hidden category (not a favourite) is never parsed into memory, and is read again when shown. A made-up
 * Xtream provider on this machine.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class GuidePriorityTest {
    private FakeHttp http;
    private Context app;
    private long now;

    @Before public void setUp() throws Exception {
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        waitIdle();
        now = System.currentTimeMillis();
        http = new FakeHttp(5, 0, 0, 0);
        StartQuiet.reset();
        StartClock.reset();
        Playing.reset();
        Library.get(app).clear();
        Library.unholdForTests(Library.get(app));
        Categories.showAll(app);
    }

    @After public void tearDown() throws Exception {
        StartQuiet.reset();
        waitIdle();
        Categories.showAll(app);
        StreamGate.reset();
        Library.get(app).clear();
        Sources.clear(app);
        http.close();
    }

    private void waitIdle() throws Exception {
        Library lib = Library.get(app);
        long t0 = System.currentTimeMillis(), quiet = -1;
        while (System.currentTimeMillis() - t0 < 30_000) {
            boolean idle = Exec.busy() == 0 && !lib.busy() && !lib.guideBusy() && !Catalog.get(app).busy();
            if (idle && quiet < 0) quiet = System.currentTimeMillis();
            if (!idle) quiet = -1;
            if (quiet > 0 && System.currentTimeMillis() - quiet > 250) return;
            Thread.sleep(5);
        }
        throw new AssertionError("never idle");
    }

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    /** n channels in three categories (Sport, News, Films), each with an hour of guide. */
    private void serve(int n) {
        StringBuilder live = new StringBuilder("[");
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\"?><tv>");
        long from = now - now % 3600_000L;
        for (int i = 0; i < n; i++) {
            if (i > 0) live.append(',');
            live.append("{\"num\":").append(i + 1).append(",\"name\":\"UK: Channel ").append(i).append("\",\"stream_type\":\"live\",")
                    .append("\"stream_id\":").append(100 + i).append(",\"epg_channel_id\":\"c").append(i).append(".uk\",\"category_id\":\"")
                    .append(i % 3 + 1).append("\"}");
            x.append("<programme start=\"").append(FamilyProvider.time(from)).append("\" stop=\"").append(FamilyProvider.time(from + 3600_000L))
                    .append("\" channel=\"c").append(i).append(".uk\"><title>Show ").append(i).append("</title></programme>");
        }
        String cats = "[{\"category_id\":\"3\",\"category_name\":\"UK| Sport\"},{\"category_id\":\"1\",\"category_name\":\"UK| News\"},"
                + "{\"category_id\":\"2\",\"category_name\":\"UK| Films\"}]";
        String json = "application/json";
        http.put(FamilyProvider.api(null), FamilyProvider.account(now), json, true);
        http.put(FamilyProvider.api("get_live_categories"), b(cats), json, true, "\"c\"", 0, 0);
        http.put(FamilyProvider.api("get_live_streams"), b(live.append(']').toString()), json, true, "\"l\"", 0, 0);
        http.put(FamilyProvider.xmltvPath(), b(x.append("</tv>").toString()), "application/xml", true);
        for (String a : new String[]{"get_vod_categories", "get_series_categories", "get_vod_streams", "get_series"}) {
            http.put(FamilyProvider.api(a), b("[]"), json, true);
        }
        Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
    }

    private static Guide.Schedule one(long t, String title) {
        Guide.Builder b = new Guide.Builder();
        b.add(t, t + 3600_000L, title, "", -1, (byte) 0);
        return b.build(com.gathin.broadcast.PicLinks.EMPTY);
    }

    @Test public void theCopyKeepsTheChannelsWatchedFirstAhead() {
        long t = now - now % 3600_000L;
        Map<String, Guide.Schedule> g = new HashMap<>();
        for (int i = 0; i < 10; i++) g.put("k" + i, one(t, "Show " + i));
        // Two keys showing one schedule (the same channel in two playlists): it comes first with either.
        g.put("k10", g.get("k9"));
        File f = new File(app.getCacheDir(), "guide-first.bin");
        Set<String> first = new HashSet<>();
        first.add("k2");
        first.add("k10");
        try {
            GuideCopy.write(f, "fp", 77L, g, now, first);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        GuideCopy.Got head = GuideCopy.readFirst(f, "fp", Collections.emptyMap(), now - Guide.BEHIND_MS);
        assertNotNull(head);
        assertTrue("more after them", head.rest);
        assertEquals(77L, head.at);
        assertEquals(new HashSet<>(java.util.Arrays.asList("k2", "k9", "k10")), head.guide.keySet());
        assertEquals("Show 2", head.guide.get("k2").title[0]);
        // The rest, three schedules at a time: every other channel, none of the first again.
        List<Map<String, Guide.Schedule>> parts = new ArrayList<>();
        assertTrue(GuideCopy.readRest(f, "fp", Collections.emptyMap(), now - Guide.BEHIND_MS, 3, p -> parts.add(new HashMap<>(p))));
        Set<String> rest = new HashSet<>();
        for (Map<String, Guide.Schedule> p : parts) {
            assertTrue(p.size() <= 3);
            rest.addAll(p.keySet());
        }
        assertEquals(3, parts.size());
        assertEquals(8, rest.size());
        assertFalse(rest.contains("k2"));
        // Stopped part way: the guide was replaced meanwhile.
        int[] taken = {0};
        assertFalse(GuideCopy.readRest(f, "fp", Collections.emptyMap(), now - Guide.BEHIND_MS, 3, p -> ++taken[0] < 2));
        assertEquals(2, taken[0]);
        // One channel alone (a screen shows it before the rest is in).
        GuideCopy.Got one = GuideCopy.readKeys(f, "fp", Collections.emptyMap(), now - Guide.BEHIND_MS, Collections.singleton("k7"));
        assertNotNull(one);
        assertEquals(Collections.singleton("k7"), one.guide.keySet());
        assertEquals("Show 7", one.guide.get("k7").title[0]);
        // A copy with none first is read whole, as before; and the whole of this one too.
        try {
            GuideCopy.write(f, "fp", 77L, g, now);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        GuideCopy.Got whole = GuideCopy.readFirst(f, "fp", Collections.emptyMap(), now - Guide.BEHIND_MS);
        assertNotNull(whole);
        assertFalse(whole.rest);
        assertEquals(11, whole.guide.size());
        assertFalse("no first part: no rest to read", GuideCopy.readRest(f, "fp", Collections.emptyMap(), now, 3, p -> true));
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    @Test public void aStartShowsTheChannelsWatchedFirstThenTheRestAndAnyAskedForAtOnce() throws Exception {
        serve(120);
        Library lib = Library.get(app);
        lib.refresh(null);
        waitIdle();
        assertEquals("status: " + lib.status(), 120, lib.count());
        List<Channel> all = lib.all();
        // A favourite far down the list, and the channel watched last.
        Channel fav = all.get(110), last = all.get(70), far = all.get(95);
        lib.toggleFavourite(fav);
        lib.tuned(last);
        Library.writeGuideForTests(lib, lib.guideAt());
        assertEquals(120, Library.guideOf(lib).size());

        // The app opened again, a channel starting (StartQuiet holds what can wait).
        Library.forgetRead(lib);
        Library.setGuide(lib, Collections.emptyMap());
        StartQuiet.begin(StreamGate.now(), true);
        lib.ensure();
        waitIdle();
        assertTrue("only the first part in", Library.guidePartialForTests(lib));
        Map<String, Guide.Schedule> g = Library.guideOf(lib);
        assertTrue(g.containsKey(fav.key));
        assertTrue(g.containsKey(last.key));
        assertTrue("the guide's first rows", g.containsKey(all.get(0).key));
        assertTrue(g.containsKey(all.get(Library.FIRST_ROWS - 1).key));
        assertFalse("the rest not yet", g.containsKey(far.key));
        assertTrue(g.size() < 120);

        // A screen shows a channel not read yet: read from the copy at once (the rest still held).
        assertNull(lib.schedule(far.key));
        waitIdle();
        assertNotNull("read on demand", lib.schedule(far.key));
        assertEquals("Show " + (Integer.parseInt(far.key.substring(2)) - 100), lib.schedule(far.key).title[0]);
        assertTrue(Library.guidePartialForTests(lib));

        // The picture settled: the rest read on the quiet thread, every channel in.
        StartQuiet.poll(StreamGate.now() + StartQuiet.MOST_MS + 1);
        waitIdle();
        assertFalse(Library.guidePartialForTests(lib));
        for (Channel c : all) assertNotNull(c.key, lib.schedule(c.key));
    }

    /**
     * The channels read after the picture has settled (the Streamer's 100,000 take a while): the rest of the guide read at
     * once on its own, not queued behind the quiet thread's long work (the films' read), as it was.
     */
    @Test public void theRestReadOnceSettledDoesNotWaitBehindTheQuietThread() throws Exception {
        serve(120);
        Library lib = Library.get(app);
        lib.refresh(null);
        waitIdle();
        lib.toggleFavourite(lib.all().get(110));
        Library.writeGuideForTests(lib, lib.guideAt());
        Library.forgetRead(lib);
        Library.setGuide(lib, Collections.emptyMap());
        int parses = Library.guideParses.get();
        java.util.concurrent.CountDownLatch films = new java.util.concurrent.CountDownLatch(1);
        Exec.quiet(() -> {
            try {
                films.await(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            lib.ensure();
            long t0 = System.currentTimeMillis();
            while (Library.guidePartialForTests(lib) || Library.guideOf(lib).size() < 120) {
                if (System.currentTimeMillis() - t0 > 10_000) {
                    throw new AssertionError("the rest waited: " + Library.guideOf(lib).size());
                }
                Thread.sleep(5);
            }
            assertEquals("from the copy, not parsed again", parses, Library.guideParses.get());
        } finally {
            films.countDown();
        }
        waitIdle();
        for (Channel c : lib.all()) assertNotNull(c.key, lib.schedule(c.key));
    }

    @Test public void aHiddenCategoryIsNotParsedUntilShownAgain() throws Exception {
        serve(30);
        Library lib = Library.get(app);
        lib.refresh(null);
        waitIdle();
        assertEquals(30, lib.count());
        List<Channel> sport = new ArrayList<>();
        for (Channel c : lib.every()) if ("UK| Sport".equals(c.group)) sport.add(c);
        assertEquals(10, sport.size());
        // One of them a favourite: Favourites still shows it.
        lib.toggleFavourite(sport.get(0));
        Categories.setHidden(app, "UK| Sport", true);
        waitIdle();
        int parses = Library.guideParses.get();
        lib.updateGuide();
        waitIdle();
        assertEquals("read again for what is shown", parses + 1, Library.guideParses.get());
        Map<String, Guide.Schedule> g = Library.guideOf(lib);
        assertTrue("the favourite kept", g.containsKey(sport.get(0).key));
        for (int i = 1; i < sport.size(); i++) assertFalse(sport.get(i).key, g.containsKey(sport.get(i).key));
        assertEquals(21, g.size());
        // Shown again: read again, its channels' programmes back.
        Categories.setHidden(app, "UK| Sport", false);
        waitIdle();
        g = Library.guideOf(lib);
        for (Channel c : sport) assertTrue(c.key, g.containsKey(c.key));
    }
}
