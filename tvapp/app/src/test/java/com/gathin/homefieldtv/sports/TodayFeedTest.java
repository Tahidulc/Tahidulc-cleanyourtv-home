package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.gathin.homefieldtv.engine.Exec;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The Sports page's read of today's games (TodayFeed): what was kept shown before ESPN answers, the read on its own
 * threads while the quiet thread and the download threads are held up, the competitions read side by side (at most
 * PARALLEL at once) with one failing, and live games first. ESPN's answers are the morning's scoreboards (TodaysGamesTest).
 */
@RunWith(RobolectricTestRunner.class)
public class TodayFeedTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private JSONObject fx;
    private final List<CountDownLatch> toRelease = new ArrayList<>();

    @Before public void before() throws Exception {
        fx = TodaysGamesTest.fixture();
        Exec.inline = false;
        TodayFeed.reset();
        TodayFeed.zone = TodaysGamesTest.LONDON;
        TodayFeed.clock = System::currentTimeMillis;
        TodayFeed.more = feed -> new ArrayList<>();
        Espn.forget();
        ScoreStore.forget();
    }

    @After public void after() {
        for (CountDownLatch l : toRelease) l.countDown();
        Espn.getter = Net::get;
        TodayFeed.more = SportsData::more;
        TodayFeed.zone = null;
        TodayFeed.reset();
        Espn.forget();
    }

    /** The competition a scoreboard's address is for. */
    static String slugOf(String url) {
        int a = url.indexOf("/soccer/") + 8, b = url.indexOf("/scoreboard");
        return url.substring(a, b);
    }

    /** ESPN's answer for a competition: the fixture's, or an empty day for one it doesn't have. */
    private String answer(String slug) throws Exception {
        return fx.has(slug) ? fx.getJSONObject(slug).toString() : "{\"leagues\":[],\"events\":[]}";
    }

    /** A listener that keeps what it is told. */
    private static final class Told implements TodayFeed.Listener {
        final List<Object[]> got = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch done = new CountDownLatch(1), first = new CountDownLatch(1);
        final AtomicReference<String> thread = new AtomicReference<>();

        @Override public void games(List<SportsData.Item> items, String source, boolean d) {
            got.add(new Object[]{items, source, d});
            thread.compareAndSet(null, Thread.currentThread().getName());
            first.countDown();
            if (d) done.countDown();
        }

        @SuppressWarnings("unchecked") List<SportsData.Item> last() {
            return (List<SportsData.Item>) got.get(got.size() - 1)[0];
        }
    }

    @Test(timeout = 30_000) public void whatWasKeptShowsBeforeEspnAnswers() throws Exception {
        File dir = tmp.newFolder();
        LocalDate today = LocalDate.now(TodaysGamesTest.LONDON);
        // A game live when the page was last open, kept on file (an app started again since).
        JSONObject sb = new JSONObject(fx.getJSONObject("eng.1").toString());
        JSONObject type = sb.getJSONArray("events").getJSONObject(0).getJSONArray("competitions").getJSONObject(0)
                .getJSONObject("status").getJSONObject("type");
        type.put("state", "in").put("name", "STATUS_FIRST_HALF").put("shortDetail", "12'");
        ScoreStore.write(dir, "eng.1", today, sb.toString(), System.currentTimeMillis());
        CountDownLatch espn = new CountDownLatch(1);
        toRelease.add(espn);
        Espn.getter = url -> {
            espn.await(20, TimeUnit.SECONDS);
            return answer(slugOf(url));
        };
        Told told = new Told();
        TodayFeed.open(dir, TodayFeed.FRESH_MS, told);
        assertTrue("the kept games, while ESPN has not answered", told.first.await(10, TimeUnit.SECONDS));
        Object[] first = told.got.get(0);
        assertEquals("cache", first[1]);
        assertFalse((Boolean) first[2]);
        @SuppressWarnings("unchecked") List<SportsData.Item> kept = (List<SportsData.Item>) first[0];
        assertEquals(5, kept.size());
        assertTrue("live first", kept.get(0).live);
        espn.countDown();
        assertTrue(told.done.await(15, TimeUnit.SECONDS));
        // Then ESPN's answers in their place: the game no longer live (the morning's scoreboard has it to come).
        List<SportsData.Item> fresh = told.last();
        assertEquals("net", told.got.get(told.got.size() - 1)[1]);
        assertEquals(21, fresh.size());
        for (SportsData.Item it : fresh) assertFalse(it.live);
        // And kept in memory for the next time the page opens.
        assertEquals(21, TodayFeed.last().size());
    }

    @Test(timeout = 30_000) public void thePagesReadNeverWaitsOnTheQuietThreadOrTheDownloads() throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        toRelease.add(held);
        // The start's quiet work stuck (a catalogue build), and every download thread busy (a 58 s guide).
        Exec.quiet(() -> await(held));
        for (int i = 0; i < 4; i++) Exec.io(() -> await(held));
        Espn.getter = url -> answer(slugOf(url));
        Told told = new Told();
        long t0 = System.nanoTime();
        TodayFeed.open(tmp.newFolder(), TodayFeed.FRESH_MS, told);
        assertTrue("read while the quiet thread and the downloads are held", told.done.await(10, TimeUnit.SECONDS));
        assertTrue((System.nanoTime() - t0) / 1_000_000L < 10_000L);
        assertEquals(TodayFeed.THREAD_NAME, told.thread.get());
        assertEquals(21, told.last().size());
        held.countDown();
    }

    @Test(timeout = 30_000) public void competitionsAreReadSideBySideAndOneFailingHoldsNoneBack() throws Exception {
        AtomicInteger now = new AtomicInteger(), most = new AtomicInteger();
        Espn.getter = url -> {
            int n = now.incrementAndGet();
            most.accumulateAndGet(n, Math::max);
            try {
                Thread.sleep(60);
                String slug = slugOf(url);
                if ("eng.1".equals(slug)) throw new java.io.IOException("HTTP 503");
                return answer(slug);
            } finally {
                now.decrementAndGet();
            }
        };
        TodayFeed.more = feed -> {
            if ("nba".equals(feed)) throw new RuntimeException("down");
            return new ArrayList<>();
        };
        Told told = new Told();
        long t0 = System.nanoTime();
        TodayFeed.open(tmp.newFolder(), TodayFeed.FRESH_MS, told);
        assertTrue(told.done.await(15, TimeUnit.SECONDS));
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        // Several at once, never more than PARALLEL.
        assertTrue("at once: " + most.get(), most.get() >= 2);
        assertTrue("at most PARALLEL: " + most.get(), most.get() <= TodayFeed.PARALLEL);
        // One after another would take a competition's 60 ms each, twenty of them.
        int feeds = SportsData.days(System.currentTimeMillis(), TodaysGamesTest.LONDON).size() * Espn.LEAGUES.length;
        assertTrue("side by side: " + ms + " ms for " + feeds, ms < feeds * 60L);
        // The Premier League failed: every other competition's games are there.
        List<SportsData.Item> got = told.last();
        assertEquals(16, got.size());
        for (SportsData.Item it : got) assertFalse("eng.1".equals(it.game.slug));
        List<String> marks = TodayFeed.marks();
        assertTrue(marks.toString(), marks.stream().anyMatch(m -> m.startsWith("sports.fetch eng.1 ") && m.endsWith("failed")));
        assertTrue(marks.toString(), marks.stream().anyMatch(m -> m.startsWith("sports.fetch esp.1 ") && m.endsWith("ok")));
        assertTrue(marks.toString(), marks.stream().anyMatch(m -> m.startsWith("sports.fetch nba ") && m.endsWith("failed")));
        assertTrue(marks.toString(), marks.stream().anyMatch(m -> m.startsWith("sports.round ")));
    }

    @Test(timeout = 30_000) public void aFailedCompetitionKeepsWhatWasReadOfItBefore() throws Exception {
        File dir = tmp.newFolder();
        ScoreStore.write(dir, "eng.1", LocalDate.now(TodaysGamesTest.LONDON), answer("eng.1"), System.currentTimeMillis());
        Espn.getter = url -> {
            if ("eng.1".equals(slugOf(url))) throw new java.net.SocketTimeoutException("timed out");
            return answer(slugOf(url));
        };
        Told told = new Told();
        TodayFeed.open(dir, TodayFeed.FRESH_MS, told);
        assertTrue(told.done.await(15, TimeUnit.SECONDS));
        assertEquals(21, told.last().size());
    }

    @Test(timeout = 30_000) public void liveGamesComeFirstAndASecondOpenJoinsTheRead() throws Exception {
        JSONObject sco = new JSONObject(fx.getJSONObject("sco.1").toString());
        sco.getJSONArray("events").getJSONObject(0).getJSONArray("competitions").getJSONObject(0).getJSONObject("status")
                .getJSONObject("type").put("state", "in").put("name", "STATUS_HALFTIME").put("shortDetail", "HT");
        CountDownLatch go = new CountDownLatch(1);
        toRelease.add(go);
        Espn.getter = url -> {
            go.await(10, TimeUnit.SECONDS);
            String slug = slugOf(url);
            return "sco.1".equals(slug) ? sco.toString() : answer(slug);
        };
        Told a = new Told(), b = new Told();
        TodayFeed.open(tmp.newFolder(), TodayFeed.FRESH_MS, a);
        assertTrue(TodayFeed.reading());
        TodayFeed.open(null, TodayFeed.FRESH_MS, b);
        go.countDown();
        assertTrue(a.done.await(15, TimeUnit.SECONDS));
        assertTrue(b.done.await(15, TimeUnit.SECONDS));
        SportsData.Item top = a.last().get(0);
        assertTrue(top.live);
        assertEquals("HT", top.status);
        assertNotNull(top.game);
        assertEquals("sco.1", top.game.slug);
        assertEquals(a.last().size(), b.last().size());
        assertFalse(TodayFeed.reading());
    }

    @Test(timeout = 30_000) public void filesKeptOnlyAFewDays() throws Exception {
        File dir = tmp.newFolder();
        LocalDate today = LocalDate.of(2026, 12, 13);
        ScoreStore.write(dir, "eng.1", today.minusDays(5), "{}", 1L);
        ScoreStore.write(dir, "eng.1", today, "{}", 1L);
        ScoreStore.prune(dir, today);
        assertEquals(null, ScoreStore.read(dir, "eng.1", today.minusDays(5)));
        assertEquals("{}", ScoreStore.read(dir, "eng.1", today));
    }

    private static void await(CountDownLatch l) {
        try {
            l.await(25, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
