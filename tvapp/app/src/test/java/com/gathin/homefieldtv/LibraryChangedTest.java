package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import com.gathin.homefieldtv.engine.BigPlaylist;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Perf;
import com.gathin.homefieldtv.prefs.HomeStyle;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The channels or the guide read in the background (Library.changed) and the screens told: a burst of changes tells each
 * listener once, a screen out of sight under another page is made again only once it is shown again, and with the
 * family's playlist at its largest (BigPlaylist: 50,000 channels) every message the main thread runs after the change
 * stays short, Home's sections made off it and Editorial's rows made a slice at a time. The Streamer froze 450 ms and
 * 866 ms on it (main.stall … library.changed).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LibraryChangedTest {
    /**
     * The longest any one message on the main thread may take after the change, on the JVM (each takes a few ms here;
     * a generous bound, as BigPlaylistTest's, so a slow machine running the tests never fails it).
     */
    private static final double MESSAGE_LIMIT_MS = 80;

    private Context app;
    private boolean big;
    private final StringBuilder out = new StringBuilder();

    @After public void after() {
        if (out.length() > 0) System.out.println(out);
        EditorialPage.sliceNanos = EditorialPage.PUBLISH_SLICE_MS * 1_000_000L;
        Exec.inline = false;
        if (big) {
            EditorialPageTest.drain();
            EditorialData.clear();
            BigPlaylist.unload(app);
            EditorialData.freshCatalog();
            HomeStyle.set(app, HomeStyle.EDITORIAL);
        }
    }

    private static long realNanos() {
        java.time.Instant i = java.time.Clock.systemUTC().instant();
        return i.getEpochSecond() * 1_000_000_000L + i.getNano();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * The main thread's messages run one at a time for forMs of the main thread's clock (the work off it waited for as it
     * comes), each timed on the wall clock: the longest, in ms. The slow ones are printed with what the main thread was
     * told it was doing (Perf.tag).
     */
    private double profile(String what, long forMs) throws InterruptedException {
        ShadowLooper l = shadowOf(Looper.getMainLooper());
        List<String> slow = new ArrayList<>();
        double worst = 0;
        long until = android.os.SystemClock.uptimeMillis() + forMs;
        for (int guard = 0; guard < 500_000; guard++) {
            if (!l.isIdle()) {
                long t0 = realNanos();
                l.runOneTask();
                double ms = (realNanos() - t0) / 1e6;
                worst = Math.max(worst, ms);
                if (ms > 8) slow.add(String.format(Locale.ROOT, "  %8.1f ms  %s", ms, Perf.tag()));
                continue;
            }
            if (Exec.busy() > 0) {
                Thread.sleep(1);
                continue;
            }
            if (android.os.SystemClock.uptimeMillis() >= until) break;
            ShadowSystemClock.advanceBy(Duration.ofMillis(8));
        }
        out.append(String.format(Locale.ROOT, "%-58s longest message %6.1f ms%n", what, worst));
        for (String s : slow) out.append(s).append('\n');
        return worst;
    }

    // ---- telling the listeners ---------------------------------------------------------------------------------------

    @Test public void aBurstOfChangesTellsEachListenerOnce() {
        app = RuntimeEnvironment.getApplication();
        Library lib = Library.get(app);
        idle();
        AtomicInteger a = new AtomicInteger(), b = new AtomicInteger();
        Runnable ra = a::incrementAndGet, rb = b::incrementAndGet;
        lib.addListener("test.a", ra);
        lib.addListener(rb);
        try {
            int was = lib.tellings();
            // The channels, the lists made again, the guide: three changes before the main thread gets to them.
            lib.setPicks(null, null);
            lib.setPicks(null, null);
            lib.setPicks(null, null);
            assertEquals("nothing told before the main thread runs", 0, a.get());
            idle();
            assertEquals(1, a.get());
            assertEquals(1, b.get());
            assertEquals(was + 1, lib.tellings());
            // A change after that telling is told again.
            lib.setPicks(null, null);
            idle();
            assertEquals(2, a.get());
            assertEquals(2, b.get());
        } finally {
            lib.removeListener(ra);
            lib.removeListener(rb);
        }
    }

    @Test public void aListenerTakenAwayBeforeItsTurnIsNotTold() {
        app = RuntimeEnvironment.getApplication();
        Library lib = Library.get(app);
        idle();
        AtomicInteger told = new AtomicInteger();
        Runnable[] second = new Runnable[1];
        // The first one told takes the second away (a screen closed by what the first did).
        Runnable first = () -> lib.removeListener(second[0]);
        second[0] = told::incrementAndGet;
        lib.addListener("test.first", first);
        lib.addListener("test.second", second[0]);
        try {
            lib.setPicks(null, null);
            idle();
            assertEquals(0, told.get());
        } finally {
            lib.removeListener(first);
            lib.removeListener(second[0]);
        }
    }

    // ---- the screens --------------------------------------------------------------------------------------------------

    @Test public void aScreenOutOfSightIsMadeAgainOnlyWhenShownAgain() throws Exception {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        big = true;
        BigPlaylist.load(app);
        HomeStyle.set(app, HomeStyle.CLASSIC);
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        a.openGuide(null);
        idle();
        HomeScreen home = a.homeScreen();
        assertFalse(home.channelsStale);
        Library.get(app).setPicks(null, null);
        idle();
        assertTrue("Home under the guide: left until it is shown", home.channelsStale);
        a.pop();
        idle();
        assertFalse("made again as it came back", home.channelsStale);
        // On top: told at once.
        Library.get(app).setPicks(null, null);
        idle();
        assertFalse(home.channelsStale);
    }

    /**
     * The family's playlist at its largest, the channels told changed (the same lists, then new lists and a new guide, as
     * a start's read brings) with Classic Home, a channel full screen and the guide on top, and Editorial Home: no message
     * on the main thread long, Classic Home's sections made off it; Editorial's rows made a row a message all come.
     */
    @Test public void fiftyThousandChannelsChangedKeepEachMessageShort() throws Exception {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        big = true;
        EditorialPageTest.drain();
        EditorialData.freshCatalog();
        BigPlaylist.load(app);
        Library lib = Library.get(app);
        List<Channel> chans = BigPlaylist.channels();
        HomeStyle.set(app, HomeStyle.CLASSIC);
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        Exec.inline = false;
        profile("(settle)", 2000);
        out.setLength(0);
        List<Double> worst = new ArrayList<>();

        lib.setPicks(null, null);
        worst.add(profile("Classic Home: changed", 3000));
        assertFalse("Home's sections made off the main thread", a.homeScreen().madeOnMain);
        Exec.inline = true;
        lib.useForPreview(chans, BigPlaylist.guide(chans, System.currentTimeMillis()));
        Exec.inline = false;
        worst.add(profile("Classic Home: new lists and guide", 3000));
        assertFalse(a.homeScreen().madeOnMain);

        a.watch(lib.all().get(10));
        profile("(settle)", 2000);
        lib.setPicks(null, null);
        worst.add(profile("Live: changed", 3000));
        a.home();
        profile("(settle)", 2000);
        a.openGuide(null);
        profile("(settle)", 2000);
        lib.setPicks(null, null);
        worst.add(profile("Guide: changed", 3000));
        a.home();
        worst.add(profile("Home again, made as it is shown", 3000));

        // Editorial Home, its rows made one a message (the slowest a TV could be).
        HomeStyle.set(app, HomeStyle.EDITORIAL);
        Exec.inline = true;
        TvActivity b = Robolectric.buildActivity(TvActivity.class).setup().get();
        Exec.inline = false;
        profile("(settle)", 3000);
        EditorialPage page = b.homeScreen().editorial();
        int rows = page.view().rows().size();
        assertTrue("rows: " + rows, rows > 2);
        EditorialPage.sliceNanos = 0;
        b.homeScreen().catalogChanged();
        worst.add(profile("Editorial Home: catalogue changed, a row a message", 4000));
        assertFalse(page.publishPending());
        assertEquals("every row in, a row at a time", rows, page.view().rows().size());
        lib.setPicks(null, null);
        worst.add(profile("Editorial Home: changed", 3000));
        for (double w : worst) assertTrue("a message kept the main thread " + w + " ms\n" + out, w < MESSAGE_LIMIT_MS);
    }
}
