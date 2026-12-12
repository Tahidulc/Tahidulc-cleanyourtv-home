package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.io.Reader;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The live picture first as the app starts (StartQuiet): the start's work that can wait is held until the channel the
 * app opened on has drawn its first frame and played a few seconds, then done on the quiet thread (background priority,
 * one at a time); the downloads beside it paced (Pace); the playlist read as it comes, never whole (M3u).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StartQuietTest {
    private boolean wasInline;

    @Before public void before() {
        wasInline = Exec.inline;
        Exec.inline = true;
        StartQuiet.reset();
        StartClock.reset();
    }

    @After public void after() {
        StartQuiet.reset();
        StartClock.reset();
        Exec.inline = wasInline;
    }

    @Test public void theStartsWorkWaitsForTheFirstFrameAndASettle() {
        AtomicInteger ran = new AtomicInteger();
        Runnable work = ran::incrementAndGet;
        StartQuiet.begin(1_000, true);
        assertTrue(StartQuiet.holding());
        StartQuiet.after(work);
        assertEquals("held while the stream starts", 0, ran.get());
        StartQuiet.streamAsked(1_200);
        assertFalse(StartQuiet.poll(4_000));
        assertTrue(StartQuiet.framed(4_500));
        assertFalse("the first frame is only the start of the settle", StartQuiet.poll(4_500));
        assertFalse(StartQuiet.poll(4_500 + StartQuiet.SETTLE_MS - 1));
        assertEquals(0, ran.get());
        assertTrue(StartQuiet.poll(4_500 + StartQuiet.SETTLE_MS));
        assertEquals("done once the picture has settled", 1, ran.get());
        assertFalse(StartQuiet.holding());
        // Asked for after: at once.
        StartQuiet.after(work);
        assertEquals(2, ran.get());
        // A later frame (another channel) holds nothing.
        assertFalse(StartQuiet.framed(20_000));
    }

    @Test public void theSameWorkIsHeldOnce() {
        AtomicInteger ran = new AtomicInteger();
        Runnable work = ran::incrementAndGet;
        StartQuiet.begin(0, true);
        StartQuiet.after(work);
        StartQuiet.after(work);
        assertEquals(1, StartQuiet.heldCount());
        StartQuiet.framed(500);
        StartQuiet.poll(500 + StartQuiet.SETTLE_MS);
        assertEquals(1, ran.get());
    }

    @Test public void aStreamThatNeverShowsHoldsItAtMostMostMs() {
        AtomicInteger ran = new AtomicInteger();
        StartQuiet.begin(0, true);
        StartQuiet.after(ran::incrementAndGet);
        StartQuiet.streamAsked(300);
        assertFalse(StartQuiet.poll(StartQuiet.MOST_MS - 1));
        assertTrue(StartQuiet.poll(StartQuiet.MOST_MS));
        assertEquals(1, ran.get());
        // A first frame late in the window still never holds past MOST_MS.
        assertEquals(StartQuiet.MOST_MS, StartQuiet.dueAt(0, true, 300, StartQuiet.MOST_MS - 1_000));
    }

    @Test public void withNoStreamToWaitForItGoesSoon() {
        AtomicInteger ran = new AtomicInteger();
        StartQuiet.begin(0, false);
        StartQuiet.after(ran::incrementAndGet);
        assertFalse(StartQuiet.poll(StartQuiet.NO_STREAM_MS - 1));
        assertTrue(StartQuiet.poll(StartQuiet.NO_STREAM_MS));
        assertEquals(1, ran.get());
        // A channel picked before then still has its first frame waited for.
        assertEquals(StartQuiet.MOST_MS, StartQuiet.dueAt(0, false, 1_000, 0));
    }

    @Test public void notArmedNothingIsHeld() {
        AtomicInteger ran = new AtomicInteger();
        assertFalse(StartQuiet.holding());
        StartQuiet.after(ran::incrementAndGet);
        assertEquals("a reminder's alarm, the tests: at once as before", 1, ran.get());
    }

    @Test public void theRefreshesWaitingForThePaintWaitForTheStreamToo() {
        AtomicInteger ran = new AtomicInteger();
        Runnable refresh = ran::incrementAndGet;
        StartClock.begin();
        StartQuiet.begin(0, true);
        StartClock.whenPainted(refresh);
        StartClock.mark("paint");
        assertEquals("the first screen is up, the stream isn't", 0, ran.get());
        assertEquals(1, StartQuiet.heldCount());
        // Asked again after the paint while still held: held, once.
        StartClock.whenPainted(refresh);
        assertEquals(1, StartQuiet.heldCount());
        StartQuiet.framed(1_000);
        StartQuiet.poll(1_000 + StartQuiet.SETTLE_MS);
        assertEquals(1, ran.get());
    }

    @Test public void theHeldWorkRunsOnTheQuietThreadAtBackgroundPriority() throws Exception {
        assertTrue("one or two threads at most", Exec.QUIET_THREADS >= 1 && Exec.QUIET_THREADS <= 2);
        Exec.inline = false;
        AtomicReference<String> name = new AtomicReference<>();
        AtomicInteger javaPriority = new AtomicInteger(), androidPriority = new AtomicInteger(Integer.MIN_VALUE);
        CountDownLatch done = new CountDownLatch(1);
        StartQuiet.begin(0, true);
        StartQuiet.after(() -> {
            name.set(Thread.currentThread().getName());
            javaPriority.set(Thread.currentThread().getPriority());
            androidPriority.set(android.os.Process.getThreadPriority(android.os.Process.myTid()));
            done.countDown();
        });
        StartQuiet.framed(100);
        assertTrue(StartQuiet.poll(100 + StartQuiet.SETTLE_MS));
        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(Exec.QUIET_NAME, name.get());
        assertEquals(Thread.MIN_PRIORITY, javaPriority.get());
        assertEquals(android.os.Process.THREAD_PRIORITY_BACKGROUND, androidPriority.get());
    }

    @Test public void downloadsArePacedWhileAPictureNeedsTheLine() {
        // No limit: no pause.
        assertEquals(0, Pace.pauseMs(10_000_000, 0, 0));
        // 1 MB in 1 s at 512 KB/s: about a second behind, a pause of at most MOST_PAUSE_MS at a time.
        assertEquals(Pace.MOST_PAUSE_MS, Pace.pauseMs(1024 * 1024, 1_000, Pace.START_BPS));
        assertEquals(0, Pace.pauseMs(512 * 1024, 1_000, Pace.START_BPS));
        assertEquals(250, Pace.pauseMs(512 * 1024 + 128 * 1024, 1_000, Pace.START_BPS));
        // As the app starts the line is the stream's; while a channel plays a wider share; else no limit.
        assertEquals(0, Pace.rate());
        StartQuiet.begin(StreamGate.now(), true);
        assertEquals(Pace.START_BPS, Pace.rate());
        StartQuiet.reset();
        Playing.reset();
        Playing.set(true);
        try {
            assertEquals(Pace.PLAYING_BPS, Pace.rate());
        } finally {
            Playing.reset();
        }
        assertTrue(Pace.START_BPS < Pace.PLAYING_BPS);
    }

    @Test public void thePlaylistIsReadAsItComesNeverWhole() throws Exception {
        int n = 20_000;
        Lazy playlist = new Lazy(n);
        AtomicInteger films = new AtomicInteger();
        AtomicInteger readWhenFirst = new AtomicInteger(-1);
        M3u.Result r = M3u.parse(playlist, entry -> {
            if (films.getAndIncrement() == 0) readWhenFirst.set(playlist.given);
        });
        assertEquals(n / 2, r.channels.size());
        assertEquals(n / 2, films.get());
        assertTrue("nothing kept of the films", r.vod.isEmpty());
        // The first film was handed on with only the start of the playlist read (one buffer's worth), not all of it.
        assertTrue(readWhenFirst.get() > 0);
        assertTrue("read " + readWhenFirst.get() + " of " + playlist.given, readWhenFirst.get() < playlist.given / 10);
    }

    /** A playlist made as it is read (never all in memory): channels and films by turns. */
    private static final class Lazy extends Reader {
        private final int entries;
        private int next = -1, at;
        private String line = "#EXTM3U\n";
        int given;

        Lazy(int entries) {
            this.entries = entries;
        }

        @Override public int read(char[] buf, int off, int len) throws IOException {
            if (at >= line.length()) {
                next++;
                if (next >= entries) return -1;
                boolean film = next % 2 == 1;
                line = "#EXTINF:-1 tvg-id=\"c" + next + "\" group-title=\"G\",Entry " + next + "\n"
                        + "http://s.invalid/" + (film ? "movie/u/p/" + next + ".mp4" : "live/u/p/" + next + ".ts") + "\n";
                at = 0;
            }
            int k = Math.min(len, line.length() - at);
            line.getChars(at, at + k, buf, off);
            at += k;
            given += k;
            return k;
        }

        @Override public void close() {
            // nothing held
        }
    }
}
