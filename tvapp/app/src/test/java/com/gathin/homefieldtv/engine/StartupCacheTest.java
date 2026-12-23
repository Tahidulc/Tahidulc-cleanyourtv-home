package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;

import com.gathin.homefieldtv.prefs.GuidePrefs;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.BufferedReader;
import java.io.File;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The app opening on what it kept (stale-while-revalidate): with the disk copies there, the channels, the guide and
 * the films' rows are on screen with nothing asked of the provider; nothing is read again while they are fresher than
 * Settings › Playlists › Update the playlists; an old copy is read again once, in the background, only after the first
 * screen is drawn, and never while something plays; Update all playlists reads them however new; and each binary copy
 * gives back what was written. A small made-up Xtream provider.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class StartupCacheTest {
    private FakeHttp http;
    private Context app;
    private long now;
    private final ConcurrentLinkedQueue<String> asked = new ConcurrentLinkedQueue<>();

    @Before public void provider() throws Exception {
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        // Whatever an earlier test left reading in the background (the same Library) done first.
        waitIdle();
        now = System.currentTimeMillis();
        http = new FakeHttp(5, 0, 0, 0);
        serve();
        Library.get(app).clear();
        Catalog.get(app).clear();
        StartClock.reset();
        Playing.reset();
        // A channel from the launcher in an earlier test holds the refresh for a while (holdRefresh): not here.
        Library.unholdForTests(Library.get(app));
        GuidePrefs.setListsHours(app, GuidePrefs.LISTS_DEFAULT);
        GuidePrefs.setAtStart(app, false);
        Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
        http.onRequest = asked::add;
        // The first open: read from the provider, and the copies kept.
        Library.get(app).refresh(null);
        waitIdle();
        assertEquals("read from this provider " + asked, 1, askedFor("get_live_streams"));
        assertEquals(30, Library.get(app).count());
        assertTrue(Catalog.get(app).ready());
        Catalog.get(app).ensure();
        waitIdle();
    }

    @After public void after() throws Exception {
        StreamGate.reset();
        StartClock.reset();
        Playing.reset();
        Catalog.refreshMs = Catalog.REFRESH_MS;
        GuidePrefs.setListsHours(app, GuidePrefs.LISTS_DEFAULT);
        Library.get(app).clear();
        Catalog.get(app).clear();
        Sources.clear(app);
        http.close();
    }

    private void serve() {
        StringBuilder live = new StringBuilder("["), films = new StringBuilder("["), series = new StringBuilder("[");
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\"?><tv>");
        long from = now - now % 3600_000L;
        for (int i = 0; i < 30; i++) {
            if (i > 0) {
                live.append(',');
                films.append(',');
                series.append(',');
            }
            live.append("{\"num\":").append(i + 1).append(",\"name\":\"UK: Channel ").append(i).append("\",\"stream_type\":\"live\",\"stream_id\":")
                    .append(100 + i).append(",\"epg_channel_id\":\"c").append(i).append(".uk\",\"category_id\":\"").append(i % 3 + 1).append("\"}");
            films.append("{\"stream_id\":").append(500 + i).append(",\"name\":\"EN | Lantern Harbour ").append(i).append(" (20").append(10 + i % 15)
                    .append(") 4K\",\"category_id\":\"").append(i % 2 + 1).append("\",\"stream_icon\":\"http://img.invalid/").append(i)
                    .append(".jpg\",\"rating\":\"7.1\",\"added\":\"").append(now / 1000 - i * 60).append("\",\"container_extension\":\"mkv\"}");
            series.append("{\"series_id\":").append(900 + i).append(",\"name\":\"Copper Orchard ").append(i).append("\",\"category_id\":\"1\",")
                    .append("\"cover\":\"http://img.invalid/s").append(i).append(".jpg\",\"plot\":\"A town by the sea.\"}");
            x.append("<programme start=\"").append(FamilyProvider.time(from)).append("\" stop=\"").append(FamilyProvider.time(from + 3600_000L))
                    .append("\" channel=\"c").append(i).append(".uk\"><title>Show ").append(i).append("</title><desc>About ").append(i)
                    .append(".</desc><icon src=\"https://img.invalid/epg/").append(i).append(".jpg\"/></programme>");
        }
        String json = "application/json";
        http.put(FamilyProvider.api(null), FamilyProvider.account(now), json, true);
        http.put(FamilyProvider.api("get_live_categories"), b("[{\"category_id\":\"1\",\"category_name\":\"UK| News\"},"
                + "{\"category_id\":\"2\",\"category_name\":\"UK| Films\"},{\"category_id\":\"3\",\"category_name\":\"UK| Sport\"}]"), json, true, "\"lc\"", 0, 0);
        http.put(FamilyProvider.api("get_live_streams"), b(live.append(']').toString()), json, true, "\"ls\"", 0, 0);
        http.put(FamilyProvider.xmltvPath(), b(x.append("</tv>").toString()), "application/xml", true, "\"x\"", now - 60_000L, 0);
        http.put(FamilyProvider.api("get_vod_categories"), b("[{\"category_id\":\"1\",\"category_name\":\"Action\"},"
                + "{\"category_id\":\"2\",\"category_name\":\"Drama\"}]"), json, true, "\"vc\"", 0, 0);
        http.put(FamilyProvider.api("get_series_categories"), b("[{\"category_id\":\"1\",\"category_name\":\"British\"}]"), json, true, "\"sc\"", 0, 0);
        http.put(FamilyProvider.api("get_vod_streams"), b(films.append(']').toString()), json, true, "\"vs\"", 0, 0);
        http.put(FamilyProvider.api("get_series"), b(series.append(']').toString()), json, true, "\"ss\"", 0, 0);
    }

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private void waitIdle() throws Exception {
        Library lib = Library.get(app);
        Catalog cat = Catalog.get(app);
        long t0 = System.currentTimeMillis(), quiet = -1;
        while (System.currentTimeMillis() - t0 < 30_000) {
            boolean idle = Exec.busy() == 0 && !lib.busy() && !lib.guideBusy() && !cat.busy();
            if (idle && quiet < 0) quiet = System.currentTimeMillis();
            if (!idle) quiet = -1;
            if (quiet > 0 && System.currentTimeMillis() - quiet > 250) return;
            Thread.sleep(5);
        }
        throw new AssertionError("never idle");
    }

    private int guidesAsked() {
        int n = 0;
        for (String a : asked) if (a.contains("xmltv.php")) n++;
        return n;
    }

    private int askedFor(String action) {
        int n = 0;
        for (String a : asked) if (a.contains("action=" + action)) n++;
        return n;
    }

    /** The app closed and opened again: nothing in memory, the copies on disk, a new start of the process. */
    private void reopen() {
        Library lib = Library.get(app);
        Library.forgetRead(lib);
        Library.setGuide(lib, Collections.emptyMap());
        Catalog.forgetForTests(Catalog.get(app));
        GuidePrefs.forgetStart();
        http.resetCounts();
        asked.clear();
    }

    @Test public void aWarmCacheShowsEverythingWithNoNetwork() throws Exception {
        assertTrue("binary copies kept", Library.fileOf(Library.get(app), Library.CHANNEL_COPY).exists());
        assertTrue(Library.fileOf(Library.get(app), Library.GUIDE_COPY).exists());
        reopen();
        int before = Library.autoRefreshes.get();
        StartClock.begin();
        Library lib = Library.get(app);
        Catalog cat = Catalog.get(app);
        lib.ensure();
        cat.ensure();
        waitIdle();
        // On screen before the first frame is even drawn: the channels, the guide, the films' and series' rows.
        assertEquals(30, lib.count());
        assertEquals(30, lib.all().size());
        assertNotNull(lib.schedule("x:100"));
        assertEquals("Show 0", lib.schedule("x:100").title[0]);
        assertTrue(cat.ready());
        assertEquals(30, cat.films().size());
        assertEquals(30, cat.series().size());
        assertFalse(cat.playlistCategories(false).isEmpty());
        assertEquals("from the binary copies", -1, StartClock.step("cache.films.tsv"));
        assertTrue(StartClock.step("cache.live") >= 0);
        assertTrue(StartClock.step("cache.guide") >= 0);
        assertEquals("nothing asked of the provider: " + asked, 0, http.requests.get());
        // The first screen drawn: fresh copies, so still nothing.
        StartClock.mark("paint");
        waitIdle();
        assertEquals("fresher than 12 hours: no refresh " + asked, 0, http.requests.get());
        assertEquals(before, Library.autoRefreshes.get());
        assertEquals(0, StartClock.netBeforePaint());
        assertTrue(StartClock.line(), StartClock.line().contains("refresh=-"));
    }

    @Test public void noRefreshWhileFresherThanTheSetting() throws Exception {
        for (int hours : new int[]{6, 12, 24}) {
            GuidePrefs.setListsHours(app, hours);
            reopen();
            Library lib = Library.get(app);
            lib.ensure();
            Catalog.get(app).ensure();
            waitIdle();
            // Read a little less than the setting ago: not due.
            Library.setLoadedAtForTests(lib, now - hours * 3600_000L + 120_000L);
            lib.ensure();
            Catalog.get(app).ensure();
            waitIdle();
            assertEquals("every " + hours + " hours: " + asked, 0, http.requests.get());
        }
    }

    @Test public void aStaleCacheRefreshesOnceAfterTheFirstPaint() throws Exception {
        reopen();
        int before = Library.autoRefreshes.get();
        StartClock.begin();
        Library lib = Library.get(app);
        lib.ensure();
        Catalog.get(app).ensure();
        waitIdle();
        assertEquals(30, lib.count());
        // Read 13 hours ago (the setting: 12), the films and series too.
        Library.setLoadedAtForTests(lib, now - 13 * 3600_000L);
        Sources.Entry e = Sources.inUse(app).get(0);
        assertTrue(Catalog.file(app, e.id).setLastModified(now - 13 * 3600_000L));
        app.getSharedPreferences("catalog", Context.MODE_PRIVATE).edit().remove("read:" + e.id).commit();
        lib.ensure();
        waitIdle();
        assertEquals("nothing before the first screen is drawn: " + asked, 0, http.requests.get());
        assertEquals(before, Library.autoRefreshes.get());
        StartClock.mark("paint");
        waitIdle();
        assertEquals("one refresh", before + 1, Library.autoRefreshes.get());
        assertEquals("the live channels asked once " + asked, 1, askedFor("get_live_streams"));
        assertEquals("the films asked once " + asked, 1, askedFor("get_vod_streams"));
        assertTrue(StartClock.step("refresh") >= StartClock.step("paint"));
        // The provider said nothing changed (its ETags): the lists on screen are kept as they were.
        assertTrue(http.notModified.get() > 0);
        assertEquals(30, lib.count());
        // Nothing more once it is done.
        asked.clear();
        lib.ensure();
        Catalog.get(app).ensure();
        waitIdle();
        assertEquals(0, askedFor("get_live_streams"));
    }

    @Test public void aRefreshDueWhilePlayingWaitsUntilItStops() throws Exception {
        reopen();
        Library lib = Library.get(app);
        lib.ensure();
        waitIdle();
        Playing.set(true);
        Library.setLoadedAtForTests(lib, now - 13 * 3600_000L);
        lib.ensure();
        Catalog.refreshMs = 1;
        Catalog.get(app).ensure();
        waitIdle();
        Thread.sleep(200);
        assertEquals("nothing read while a channel plays: " + asked, 0, http.requests.get());
        assertTrue(Library.refreshWaits(true, 0, now));
        assertFalse("not for ever", Library.refreshWaits(true, now - Library.REFRESH_WAIT_MS, now));
        Playing.set(false);
        waitIdle();
        assertEquals("read once it stopped " + asked, 1, askedFor("get_live_streams"));
        assertTrue(askedFor("get_vod_streams") >= 1);
    }

    @Test public void aGuideReadThatFailedIsTriedAgainBesideThePictureOnlyWhenTheLineHasRoom() throws Exception {
        reopen();
        Library lib = Library.get(app);
        lib.ensure();
        waitIdle();
        assertEquals("the last read worked", Long.MAX_VALUE, Library.guideRetryAtForTests(lib));
        // The provider's guide gone: a read fails, and is counted.
        http.remove(FamilyProvider.xmltvPath());
        lib.refreshGuide();
        waitIdle();
        long at = Library.guideRetryAtForTests(lib);
        assertTrue("tried again a quarter of an hour on", at > now + 14 * 60_000L && at < now + 17 * 60_000L);
        // That time come, a channel playing, the provider's guide back.
        serve();
        Library.setGuideFailedForTests(lib, 1, now - 16 * 60_000L);
        http.resetCounts();
        asked.clear();
        int before = Library.guideRetries.get();
        Playing.set(true);
        try {
            // Nothing known of the line (a film, MPEG-TS): the picture is left alone.
            PlayHealth.clear();
            lib.ensure();
            waitIdle();
            assertEquals("not beside a picture with no measure of the line: " + asked, before, Library.guideRetries.get());
            // The line at twice what the stream takes: not enough.
            PlayHealth.minute(18_000_000L, 9_000_000L);
            PlayHealth.buffered(30_000L);
            lib.ensure();
            waitIdle();
            assertEquals("not on a line without room: " + asked, before, Library.guideRetries.get());
            assertEquals(0, guidesAsked());
            // Four times, half a minute buffered: read, only the guide.
            PlayHealth.minute(36_000_000L, 9_000_000L);
            PlayHealth.buffered(30_000L);
            lib.ensure();
            waitIdle();
            assertEquals("read beside the picture: " + asked, before + 1, Library.guideRetries.get());
            assertEquals(1, guidesAsked());
            assertEquals("only the guide", 0, askedFor("get_live_streams") + askedFor("get_vod_streams"));
            assertEquals("it worked: nothing to try again", Long.MAX_VALUE, Library.guideRetryAtForTests(lib));
            assertNotNull(lib.schedule("x:100"));
        } finally {
            PlayHealth.clear();
            Playing.set(false);
            waitIdle();
        }
    }

    @Test public void aRowThatHasRunOutIsFilledFromItsChannelsOwnShortGuideAndAskedOnce() throws Exception {
        reopen();
        Library lib = Library.get(app);
        lib.ensure();
        waitIdle();
        Channel c = lib.byKey("x:100");
        Guide.Schedule was = lib.schedule(c.key);
        assertNotNull(was);
        int n = was.start.length;
        long end = was.stop[n - 1];
        java.util.List<String> urls = new java.util.concurrent.CopyOnWriteArrayList<>();
        String b64 = java.util.Base64.getEncoder().encodeToString("Harbour Lights".getBytes(StandardCharsets.UTF_8));
        GuideFill.reset();
        GuideFill.answer = url -> {
            urls.add(url);
            return "{\"epg_listings\":[{\"title\":\"" + b64 + "\",\"description\":\"\",\"start_timestamp\":" + end / 1000
                    + ",\"stop_timestamp\":" + (end + 3600_000L) / 1000 + "},{\"title\":\"" + b64 + "\",\"description\":\"\","
                    + "\"start_timestamp\":" + (end + 3600_000L) / 1000 + ",\"stop_timestamp\":" + (end + 2 * 3600_000L) / 1000 + "}]}";
        };
        try {
            // Plenty still to come: nothing asked.
            GuideFill.want(lib, c, end - 2 * 3600_000L);
            waitIdle();
            assertEquals(0, urls.size());
            // Ten minutes of guide left: its server asked for that one channel, and the row goes on.
            GuideFill.want(lib, c, end - 10 * 60_000L);
            waitIdle();
            assertEquals(1, urls.size());
            assertTrue("only that channel's short guide", urls.get(0).contains("action=get_short_epg") && urls.get(0).contains("stream_id=100"));
            Guide.Schedule now = lib.schedule(c.key);
            assertEquals("two programmes after the ones it had", n + 2, now.start.length);
            assertEquals(was.title[n - 1], now.title[n - 1]);
            assertEquals("Harbour Lights", now.title[n]);
            assertEquals(end, now.start[n]);
            assertEquals(was.pic(n - 1), now.pic(n - 1));
            assertEquals("", now.pic(n));
            // Not run out any more: nothing asked.
            GuideFill.want(lib, c, end - 10 * 60_000L);
            GuideFill.want(lib, c, end + 3600_000L);
            waitIdle();
            assertEquals(1, urls.size());
            // A guide read again without those programmes (a copy read back): put back from what was kept, nothing asked.
            lib.guideFilled(c.key, was);
            GuideFill.want(lib, c, end - 10 * 60_000L);
            assertEquals(n + 2, lib.schedule(c.key).start.length);
            assertEquals(1, urls.size());
        } finally {
            GuideFill.answer = null;
            GuideFill.reset();
        }
    }

    @Test public void theDescriptionsEitherSideOfAChannelAreReadAheadOnce() throws Exception {
        reopen();
        Library lib = Library.get(app);
        lib.ensure();
        waitIdle();
        // On now on every channel, with no description in the guide (the big guide's budget ran out before them).
        long wall = System.currentTimeMillis(), start = wall - 20 * 60_000L, stop = wall + 40 * 60_000L;
        java.util.Map<String, Guide.Schedule> g = new java.util.HashMap<>();
        for (int i = 0; i < 30; i++) {
            g.put("x:" + (100 + i), new Guide.Schedule(new long[]{start}, new long[]{stop}, new String[]{"Show " + i}, new String[]{""}));
        }
        // One of the neighbours has its description already: never asked.
        Channel mid = lib.byKey("x:110"), up = lib.step(mid, -1), down = lib.step(mid, 1), down2 = lib.step(down, 1);
        g.put(down2.key, new Guide.Schedule(new long[]{start}, new long[]{stop}, new String[]{"Told"}, new String[]{"It says what it is."}));
        Library.setGuide(lib, g);
        java.util.List<String> ids = new java.util.concurrent.CopyOnWriteArrayList<>();
        String b64 = java.util.Base64.getEncoder().encodeToString("A lighthouse keeper counts the boats home.".getBytes(StandardCharsets.UTF_8));
        ShortEpg.reset();
        ShortEpg.answer = url -> {
            ids.add(url.replaceAll(".*stream_id=(\\d+).*", "$1"));
            return "{\"epg_listings\":[{\"title\":\"\",\"description\":\"" + b64 + "\",\"start_timestamp\":" + start / 1000
                    + ",\"stop_timestamp\":" + stop / 1000 + "}]}";
        };
        try {
            assertEquals("", ShortEpg.desc(up, start, stop));
            ShortEpg.ahead(lib, mid, false, wall);
            waitIdle();
            java.util.Set<String> asked = new java.util.TreeSet<>(ids);
            assertEquals("two either side, but for the one that has its own: " + ids, 3, ids.size());
            assertTrue(asked + "", asked.contains(up.key.substring(2)) && asked.contains(down.key.substring(2)));
            assertFalse("not the channel itself", asked.contains(mid.key.substring(2)));
            assertFalse("nor one the guide describes", asked.contains(down2.key.substring(2)));
            assertTrue("there the moment the card gets to it", ShortEpg.desc(up, start, stop).contains("lighthouse"));
            assertTrue(ShortEpg.desc(down, start, stop).contains("lighthouse"));
            // Again from the same channel: nothing more asked; with the channel itself (it started playing): only it.
            ShortEpg.ahead(lib, mid, false, wall + 5_000L);
            waitIdle();
            assertEquals(3, ids.size());
            ShortEpg.ahead(lib, mid, true, wall + 6_000L);
            waitIdle();
            assertEquals(4, ids.size());
            assertEquals(mid.key.substring(2), ids.get(3));
        } finally {
            ShortEpg.answer = null;
            ShortEpg.reset();
        }
    }

    @Test public void aDownloadBesideThePictureIsLetGoOfWhenToldToStop() throws Exception {
        java.io.File into = new java.io.File(app.getCacheDir(), "stopped.xml.gz");
        try {
            Fetch.spool(app, http.base() + FamilyProvider.xmltvPath(), null, false, into, true, () -> true);
            fail("stopped");
        } catch (Fetch.Stopped e) {
            assertFalse("nothing of it kept", into.exists());
        }
        Fetch.Spool whole = Fetch.spool(app, http.base() + FamilyProvider.xmltvPath(), null, false, into, true, () -> false);
        assertTrue(into.length() > 0);
        whole.close();
    }

    @Test public void updateAllPlaylistsReadsThemHoweverNew() throws Exception {
        reopen();
        Library lib = Library.get(app);
        lib.ensure();
        Catalog.get(app).ensure();
        waitIdle();
        assertEquals(0, http.requests.get());
        // Settings' Update all playlists (ExtraSettings' do:refresh): the channels, then the films and series, now.
        lib.refresh(null);
        Catalog.get(app).refresh(true);
        waitIdle();
        assertEquals(1, askedFor("get_live_streams"));
        assertTrue(askedFor("get_vod_streams") >= 1);
        // Every time the app opens: read again at the start, the films and series with them.
        GuidePrefs.setListsHours(app, GuidePrefs.ON_OPEN);
        reopen();
        StartClock.begin();
        lib.ensure();
        Catalog.get(app).ensure();
        waitIdle();
        assertEquals(0, http.requests.get());
        StartClock.mark("paint");
        waitIdle();
        assertEquals(1, askedFor("get_live_streams"));
        assertEquals(1, askedFor("get_vod_streams"));
    }

    @Test public void aChannelCopyFromAnotherBuildIsMadeAgainOnceAndKept() throws Exception {
        Library lib = Library.get(app);
        File f = Library.fileOf(lib, Library.CHANNEL_COPY);
        String fp = Sources.fingerprint(app), hid = ChannelCopy.hiddenKey(Sources.hidden(app));
        ChannelCopy.Got g = ChannelCopy.read(f, BuildStamp.of(app), fp, hid);
        assertNotNull(g);
        assertNotNull(g.mains);
        // As a build that stamped its install time left it (the Streamer's first open after the update, and every one after).
        ChannelCopy.write(f, 1_765_000_000_000L, fp, hid, g.at, g.guideUrl, g.raw, new Lists.Index(g.mains, g.lower, g.genre));
        assertNull(ChannelCopy.read(f, BuildStamp.of(app), fp, hid).mains);
        reopen();
        lib.ensure();
        waitIdle();
        assertEquals(30, lib.count());
        // Made again from the channels once, and written so: the next start reads the lists as they are.
        ChannelCopy.Got again = ChannelCopy.read(f, BuildStamp.of(app), fp, hid);
        assertNotNull("written again in this build's form", again.mains);
        assertEquals(30, again.mains.size());
        assertEquals("nothing asked of the provider: " + asked, 0, http.requests.get());
    }

    @Test public void aGuideReadOnOneOpenIsNotReadAgainOnTheNext() throws Exception {
        // Every time the app opens: the playlists read again at the start (as the Streamer's are set).
        GuidePrefs.setListsHours(app, GuidePrefs.ON_OPEN);
        Library lib = Library.get(app);
        reopen();
        StartClock.begin();
        lib.ensure();
        waitIdle();
        StartClock.mark("paint");
        waitIdle();
        assertEquals("the playlists read on open " + asked, 1, askedFor("get_live_streams"));
        int guides = 0;
        for (String a : asked) if (a.contains("xmltv.php")) guides++;
        assertEquals("the guide read minutes ago is not read again with them " + asked, 0, guides);
        assertNotNull("the guide from the copy on the TV", lib.schedule("x:100"));
        // Update EPG (asked for): read now, however new.
        asked.clear();
        lib.updateGuide();
        waitIdle();
        for (String a : asked) if (a.contains("xmltv.php")) guides++;
        assertEquals("Update EPG reads it " + asked, 1, guides);
        // Pure: why a guide is read, or not.
        assertEquals("manual", Library.guideWhy(Library.GUIDE_MANUAL, true, true, 0, 6));
        assertEquals("shown", Library.guideWhy(Library.GUIDE_SHOWN, true, true, 0, 6));
        assertEquals("first", Library.guideWhy(Library.GUIDE_WITH_LISTS, false, true, 0, 6));
        assertEquals("changed", Library.guideWhy(Library.GUIDE_WITH_LISTS, true, false, 0, 6));
        assertNull("5 minutes old", Library.guideWhy(Library.GUIDE_WITH_LISTS, true, true, 5 * 60_000L, 6));
        assertNull(Library.guideWhy(Library.GUIDE_AGE, true, true, 5 * 3600_000L, 6));
        assertEquals("age", Library.guideWhy(Library.GUIDE_AGE, true, true, 7 * 3600_000L, 6));
        assertNull("never by itself", Library.guideWhy(Library.GUIDE_AGE, true, true, 70 * 3600_000L, 0));
        // A long parse's pause: as long as it worked, within its bounds; longer while the start settles.
        assertEquals(Pace.CHEW_MIN_MS, Pace.chewMs(1, false));
        assertEquals(80L, Pace.chewMs(80, false));
        assertEquals(Pace.CHEW_MOST_MS, Pace.chewMs(5_000, false));
        assertEquals(Pace.CHEW_START_MS, Pace.chewMs(1, true));
    }

    @Test public void theBinaryCopiesGiveBackWhatWasWritten() throws Exception {
        File dir = app.getCacheDir();
        // The channels, a backup under its main channel, with what the lists work out from them.
        Channel a = new Channel("x:1", "UK: One HD", "UK| News", "http://l.invalid/1.png", "http://s.invalid/1.ts", "one.uk", "UA", "",
                7, "xc", "", 3, "Europe/London");
        Channel b = new Channel("p1:x:9", "UK: One HD", "UK| News", "", "http://t.invalid/9.ts", "", "", "http://r.invalid", 0);
        a.alternates.add(b);
        Channel c = new Channel("x:2", "Kids Two", "Kids", "", "http://s.invalid/2.ts", "", "", "", 0);
        // A hidden playlist's channel: kept, out of the lists.
        Channel d = new Channel("p2:x:5", "Hidden Five", "Other", "", "http://h.invalid/5.ts", "", "", "", 0);
        Lists.Index ix = new Lists.Index(java.util.Arrays.asList(a, c));
        File cf = new File(dir, "rt-channels.bin");
        String hid = ChannelCopy.hiddenKey(Collections.singleton("p2"));
        ChannelCopy.write(cf, 42, "fp", hid, 1234L, "http://g.invalid/x.xml", java.util.Arrays.asList(a, b, c, d), ix);
        ChannelCopy.Got update = ChannelCopy.read(cf, 43, "fp", hid);
        assertNotNull("after an update the channels are still there", update);
        assertNull("their lists made again by this build", update.mains);
        assertEquals(4, update.raw.size());
        assertNull("another playlists' copy isn't used", ChannelCopy.read(cf, 42, "other", hid));
        ChannelCopy.Got other = ChannelCopy.read(cf, 42, "fp", "");
        assertNotNull(other);
        assertNull("other playlists hidden: the lists made again", other.mains);
        assertEquals(4, other.raw.size());
        ChannelCopy.Got g = ChannelCopy.read(cf, 42, "fp", hid);
        assertNotNull(g);
        assertEquals(1234L, g.at);
        assertEquals("http://g.invalid/x.xml", g.guideUrl);
        assertEquals(2, g.mains.size());
        assertEquals(4, g.raw.size());
        assertEquals("p2:x:5", g.raw.get(3).key);
        Channel ra = g.mains.get(0);
        assertEquals(a.key, ra.key);
        assertEquals(a.name, ra.name);
        assertEquals(a.logo, ra.logo);
        assertEquals(a.url, ra.url);
        assertEquals(a.tvgId, ra.tvgId);
        assertEquals(a.userAgent, ra.userAgent);
        assertEquals(7, ra.number);
        assertEquals("xc", ra.catchup);
        assertEquals(3, ra.archiveDays);
        assertEquals("Europe/London", ra.zone);
        assertEquals(1, ra.alternates.size());
        assertEquals(b.key, ra.alternates.get(0).key);
        assertEquals("http://r.invalid", ra.alternates.get(0).referrer);
        assertEquals(ix.lower[1], g.lower[1]);
        assertEquals(ix.genre[0], g.genre[0]);
        assertEquals(ix.genre[1], g.genre[1]);
        Lists.Index back = new Lists.Index(g.mains, g.lower, g.genre);
        assertEquals(ix.groups, back.groups);
        assertEquals(ix.sizes, back.sizes);

        // The guide: titles, descriptions, pictures and kinds; what has ended left out, a catch-up channel's past kept.
        Guide.Builder gb = new Guide.Builder();
        long h = 3600_000L, t = now - now % h;
        gb.add(t - 5 * h, t - 4 * h, "Gone", "", -1, (byte) 0);
        gb.add(t, t + h, "News at One", "The news.", 0, (byte) 3);
        gb.add(t + h, t + 2 * h, "News at One", "", -1, (byte) 0);
        gb.add(t + 4 * 86_400_000L, t + 4 * 86_400_000L + h, "Too far", "", -1, (byte) 0);
        com.gathin.broadcast.PicLinks.Builder pl = new com.gathin.broadcast.PicLinks.Builder();
        pl.add("https://img.invalid/p/1.jpg");
        Map<String, Guide.Schedule> guide = new HashMap<>();
        guide.put("x:1", gb.build(pl.build()));
        guide.put("x:2", gb.build(pl.build()));
        File gf = new File(dir, "rt-guide.bin");
        GuideCopy.write(gf, "fp", 999L, guide, now);
        assertNull(GuideCopy.read(gf, "other", Collections.emptyMap(), now - h));
        Map<String, Long> since = new HashMap<>();
        since.put("x:2", t - 6 * h);
        GuideCopy.Got gg = GuideCopy.read(gf, "fp", since, now - h);
        assertNotNull(gg);
        assertEquals(999L, gg.at);
        Guide.Schedule s1 = gg.guide.get("x:1");
        assertEquals("ended and too far ahead left out", 2, s1.start.length);
        assertEquals(t, s1.start[0]);
        assertEquals(t + h, s1.stop[0]);
        assertEquals("News at One", s1.title[0]);
        assertEquals("The news.", s1.desc[0]);
        assertEquals("https://img.invalid/p/1.jpg", s1.pic(0));
        assertEquals("", s1.pic(1));
        assertEquals(3, s1.kind[0]);
        assertEquals("its catch-up keeps the past", 3, gg.guide.get("x:2").start.length);

        // A catalogue: every title as it was made from the text, its categories and its series' episodes' places.
        File text = new File(dir, "rt-cat.tsv");
        String rows = "v1\txtream\t1\n" + "c\tm\t1\tAction\n" + "c\ts\t1\tBritish\n"
                + "m\t501\tEN | Lantern Harbour (2019) 4K Atmos\t1\thttp://img.invalid/1.jpg\t7.1\t1700000000000\tmkv\t2019\t\t\t\n"
                + "s\t901\tCopper Orchard (2021)\t1\thttp://img.invalid/s.jpg\t8\t0\t2021\tA town by the sea.\thttp://img.invalid/b.jpg\n";
        java.nio.file.Files.write(text.toPath(), rows.getBytes(StandardCharsets.UTF_8));
        Catalog.Read r = Catalog.read(text, "p0", null);
        CatalogCopy.write(r, text, 7);
        assertNull(CatalogCopy.read(text, "p0", null, 8));
        Catalog.Read back2 = CatalogCopy.read(text, "p0", null, 7);
        assertNotNull(back2);
        assertEquals(r.filmCats, back2.filmCats);
        assertEquals(r.seriesCats, back2.seriesCats);
        for (int k = 0; k < 2; k++) {
            Catalog.Title x = k == 0 ? r.films.get(0) : r.series.get(0), y = k == 0 ? back2.films.get(0) : back2.series.get(0);
            assertEquals(x.key, y.key);
            assertEquals(x.name, y.name);
            assertEquals(x.year, y.year);
            assertEquals(x.category, y.category);
            assertEquals(x.poster, y.poster);
            assertEquals(x.backdrop, y.backdrop);
            assertEquals(x.rating, y.rating);
            assertEquals(x.plot, y.plot);
            assertEquals(x.added, y.added);
            assertEquals(x.picture, y.picture);
            assertEquals(x.dolbyVision, y.dolbyVision);
            assertEquals(x.atmos, y.atmos);
            assertEquals(x.hdr, y.hdr);
            assertEquals(x.sound, y.sound);
            assertEquals(x.ext, y.ext);
            assertEquals(x.row, y.row);
        }
        assertEquals("Lantern Harbour", back2.films.get(0).name);
        assertEquals(Catalog.searchable("Lantern Harbour"), back2.filmFind.get(0));
        // The same rows read again keep their very titles (one catalogue in memory, not two).
        Catalog.Model m = Catalog.merge(Collections.singletonList(back2));
        Catalog.Read again = CatalogCopy.read(text, "p0", m.byKey, 7);
        assertTrue(again.films.get(0) == back2.films.get(0));
        // The copy is of that very text: the text written again, the copy isn't used.
        java.nio.file.Files.write(text.toPath(), (rows + "m\t502\tOther (2020)\t1\t\t\t0\tmp4\t2020\t\t\t\n").getBytes(StandardCharsets.UTF_8));
        assertNull(CatalogCopy.read(text, "p0", null, 7));
        List<Catalog.Title> none = Catalog.read(new BufferedReader(new StringReader("")), "p0").films;
        assertTrue(none.isEmpty());
    }
}
