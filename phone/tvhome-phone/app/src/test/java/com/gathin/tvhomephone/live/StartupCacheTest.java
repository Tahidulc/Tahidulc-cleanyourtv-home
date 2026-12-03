package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import com.gathin.broadcast.FakeHttp;
import com.gathin.broadcast.FamilyProvider;
import com.gathin.broadcast.PicLinks;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * The phone opening on what it kept (stale-while-revalidate): the channels, the guide and the films' index from the
 * phone's copies with nothing asked of the provider; nothing read again while fresher than Refresh playlists; an old
 * copy read again once, in the background, only after the first screen is drawn and never while a stream plays; an old
 * films' index given at once and read again behind it; Refresh now (and Home pulled down) reading everything however
 * new; and the guide's binary copy giving back what was written. A small made-up Xtream provider.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class StartupCacheTest {
    private FakeHttp http;
    private Context app;
    private long now;
    private Sources.Entry entry;
    private final ConcurrentLinkedQueue<String> asked = new ConcurrentLinkedQueue<>();

    @Before public void provider() throws Exception {
        app = QuickUpdatesTest.libraryContext();
        now = System.currentTimeMillis();
        http = new FakeHttp(5, 0, 0, 0);
        serve();
        StartClock.reset();
        PlayLock.reset();
        Library.get(app).clear();
        RefreshPrefs.setHours(app, RefreshPrefs.DEFAULT);
        entry = Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
        http.onRequest = asked::add;
        // The first open: read from the provider, the copies kept; the films' index made.
        Library.get(app).refresh(null);
        waitIdle();
        assertEquals(30, Library.get(app).count());
        Vod.index(app, entry);
        assertTrue(Library.fileOf(Library.get(app), Library.GUIDE_COPY).exists());
    }

    @After public void after() throws Exception {
        StartClock.reset();
        PlayLock.reset();
        Vod.dayMs = 24 * 3600_000L;
        RefreshPrefs.setHours(app, RefreshPrefs.DEFAULT);
        Library.get(app).clear();
        http.close();
    }

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private void serve() {
        StringBuilder live = new StringBuilder("[");
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\"?><tv>");
        long from = now - now % 3600_000L;
        for (int i = 0; i < 30; i++) {
            if (i > 0) live.append(',');
            live.append("{\"name\":\"UK: Channel ").append(i).append("\",\"stream_type\":\"live\",\"stream_id\":").append(100 + i)
                    .append(",\"epg_channel_id\":\"c").append(i).append(".uk\",\"category_id\":\"1\"}");
            x.append("<programme start=\"").append(FamilyProvider.time(from)).append("\" stop=\"").append(FamilyProvider.time(from + 3600_000L))
                    .append("\" channel=\"c").append(i).append(".uk\"><title>Show ").append(i).append("</title><desc>About ").append(i)
                    .append(".</desc></programme>");
        }
        String json = "application/json";
        http.put(FamilyProvider.api(null), FamilyProvider.account(now), json, true);
        http.put(FamilyProvider.api("get_live_categories"), b("[{\"category_id\":\"1\",\"category_name\":\"UK| News\"}]"), json, true, "\"c\"", 0, 0);
        http.put(FamilyProvider.api("get_live_streams"), b(live.append(']').toString()), json, true, "\"live\"", 0, 0);
        http.put(FamilyProvider.xmltvPath(), b(x.append("</tv>").toString()), "application/xml", true, "\"x\"", now - 60_000L, 0);
        http.put(FamilyProvider.api("get_vod_categories"), b("[{\"category_id\":\"7\",\"category_name\":\"EN| Films\"}]"), json, true, "\"vc\"", 0, 0);
        http.put(FamilyProvider.api("get_series_categories"), b("[{\"category_id\":\"8\",\"category_name\":\"EN| Series\"}]"), json, true, "\"sc\"", 0, 0);
        http.put(FamilyProvider.api("get_vod_streams"), b("[{\"stream_id\":1,\"name\":\"EN - Silent Harbour (1999)\",\"category_id\":\"7\"}]"),
                json, true, "\"vs\"", 0, 0);
        http.put(FamilyProvider.api("get_series"), b("[{\"series_id\":5,\"name\":\"EN - Lantern House\",\"category_id\":\"8\"}]"), json, true,
                "\"s\"", 0, 0);
    }

    private void waitIdle() throws Exception {
        Library lib = Library.get(app);
        ThreadPoolExecutor io = (ThreadPoolExecutor) com.gathin.tvhomephone.App.io;
        long t0 = System.currentTimeMillis(), quiet = -1;
        while (System.currentTimeMillis() - t0 < 30_000) {
            shadowOf(Looper.getMainLooper()).idle();
            boolean idle = io.getActiveCount() == 0 && io.getQueue().isEmpty() && !lib.busy();
            if (idle && quiet < 0) quiet = System.currentTimeMillis();
            if (!idle) quiet = -1;
            if (quiet > 0 && System.currentTimeMillis() - quiet > 250) return;
            Thread.sleep(5);
        }
        throw new AssertionError("never idle");
    }

    private int askedFor(String action) {
        int n = 0;
        for (String a : asked) if (a.contains("action=" + action)) n++;
        return n;
    }

    /** The app opened again: nothing in memory, the copies on disk. */
    private void reopen() {
        Library.forgetRead(Library.get(app));
        RefreshPrefs.forgetStart();
        http.resetCounts();
        asked.clear();
    }

    @Test public void aWarmCacheShowsTheChannelsGuideAndFilmsWithNoNetwork() throws Exception {
        reopen();
        int before = Library.autoRefreshes.get();
        // The films' index a day old: given at once all the same, read again behind it.
        Vod.dayMs = 0;
        StartClock.begin();
        Library lib = Library.get(app);
        lib.ensure();
        waitIdle();
        assertEquals(30, lib.count());
        assertNotNull(lib.schedule("x:100"));
        assertEquals("Show 0", lib.schedule("x:100").title[0]);
        assertEquals("About 0.", lib.schedule("x:100").desc[0]);
        File idx = Vod.indexNow(app, entry);
        assertTrue(idx.exists());
        assertTrue(StartClock.step("cache.guide") >= 0);
        assertEquals("nothing asked of the provider before the first screen: " + asked, 0, http.requests.get());
        StartClock.mark("paint");
        waitIdle();
        assertEquals("the channels are fresh: not read again " + asked, 0, askedFor("get_live_streams"));
        assertEquals(before, Library.autoRefreshes.get());
        assertEquals("the old films' index read again behind it", 1, askedFor("get_vod_streams"));
        assertEquals(0, StartClock.netBeforePaint());
    }

    @Test public void noRefreshWhileFresherThanTheSetting() throws Exception {
        for (int hours : new int[]{6, 12, 24}) {
            RefreshPrefs.setHours(app, hours);
            reopen();
            Library lib = Library.get(app);
            lib.ensure();
            waitIdle();
            Library.setLoadedAtForTests(lib, now - hours * 3600_000L + 120_000L);
            lib.ensure();
            Vod.indexNow(app, entry);
            waitIdle();
            assertEquals("every " + hours + " hours: " + asked, 0, http.requests.get());
        }
        assertFalse(RefreshPrefs.due(12, now - 11 * 3600_000L, now));
        assertTrue(RefreshPrefs.due(12, now - 13 * 3600_000L, now));
        assertFalse("On open: never by age", RefreshPrefs.due(RefreshPrefs.ON_OPEN, 0, now));
    }

    @Test public void aStaleCacheRefreshesOnceAfterTheFirstPaint() throws Exception {
        reopen();
        int before = Library.autoRefreshes.get();
        StartClock.begin();
        Library lib = Library.get(app);
        lib.ensure();
        waitIdle();
        Library.setLoadedAtForTests(lib, now - 13 * 3600_000L);
        lib.ensure();
        waitIdle();
        assertEquals("nothing before the first screen: " + asked, 0, http.requests.get());
        StartClock.mark("paint");
        waitIdle();
        assertEquals(before + 1, Library.autoRefreshes.get());
        assertEquals("the channels asked once " + asked, 1, askedFor("get_live_streams"));
        assertEquals(30, lib.count());
    }

    @Test public void aRefreshDueWhilePlayingWaitsUntilItStops() throws Exception {
        reopen();
        Library lib = Library.get(app);
        lib.ensure();
        waitIdle();
        PlayLock lock = new PlayLock(app, "test");
        lock.set(true);
        assertTrue(PlayLock.busy());
        Library.setLoadedAtForTests(lib, now - 13 * 3600_000L);
        lib.ensure();
        waitIdle();
        assertEquals("nothing read while a stream plays: " + asked, 0, http.requests.get());
        lock.set(false);
        waitIdle();
        assertEquals("read once it stopped " + asked, 1, askedFor("get_live_streams"));
    }

    @Test public void refreshNowReadsEverythingHoweverNew() throws Exception {
        reopen();
        Library lib = Library.get(app);
        lib.ensure();
        waitIdle();
        assertEquals(0, http.requests.get());
        lib.refreshNow(null);
        waitIdle();
        assertEquals(1, askedFor("get_live_streams"));
        assertEquals("the films' index too, however new", 1, askedFor("get_vod_streams"));
        // On open: read again each time the app opens, once the first screen is up.
        RefreshPrefs.setHours(app, RefreshPrefs.ON_OPEN);
        reopen();
        StartClock.begin();
        lib.ensure();
        waitIdle();
        assertEquals(0, http.requests.get());
        StartClock.mark("paint");
        waitIdle();
        assertEquals(1, askedFor("get_live_streams"));
        assertEquals(1, askedFor("get_vod_streams"));
    }

    @Test public void theGuidesBinaryCopyGivesBackWhatWasWritten() throws Exception {
        long h = 3600_000L, t = now - now % h;
        PicLinks.Builder pl = new PicLinks.Builder();
        pl.add("https://img.invalid/p/1.jpg");
        PicLinks links = pl.build();
        Map<String, Guide.Schedule> g = new HashMap<>();
        g.put("x:1", new Guide.Schedule(new long[]{t - 5 * h, t, t + h, t + 4 * 86_400_000L},
                new long[]{t - 4 * h, t + h, t + 2 * h, t + 4 * 86_400_000L + h}, new String[]{"Gone", "News", "News", "Too far"},
                new String[]{"", "The news.", "", ""}, new int[]{-1, 0, -1, -1}, links, new byte[]{0, 3, 0, 0}));
        File f = new File(app.getCacheDir(), "rt-guide.bin");
        GuideCopy.write(f, "fp", 77L, g, now);
        assertNull(GuideCopy.read(f, "other", now - h));
        GuideCopy.Got got = GuideCopy.read(f, "fp", now - h);
        assertNotNull(got);
        assertEquals(77L, got.at);
        Guide.Schedule s = got.guide.get("x:1");
        assertEquals(2, s.start.length);
        assertEquals(t, s.start[0]);
        assertEquals(t + h, s.stop[0]);
        assertEquals("News", s.title[0]);
        assertEquals("The news.", s.desc[0]);
        assertEquals("https://img.invalid/p/1.jpg", s.pic(0));
        assertEquals("", s.pic(1));
        assertEquals(3, s.kindCode(0));
        assertTrue("one string for both titles", s.title[0] == s.title[1]);
    }
}
