package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.FrameCostData;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.prefs.HomeStyle;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The TCL's four slowest screens (its memory log, 3 Dec: the guide at 100 ms a frame, Title 87, Movies 86, Sports 88, the
 * graphics chip's own 34 to 82 ms at their 95th percentile) drawn frame by frame as the remote moves (FrameMeter, the
 * made-up family playlist and pictures of FrameCostData, Editorial's TMDB lists of EditorialData), in Full and in Light,
 * side by side. Light must stay within the TCL's budget: at most LIGHT_FILL screens of fill a frame (its Mali-G52 fills a
 * whole 1080p screen in about 2 ms: LIGHT_FILL is some 4.5 ms of a 33 ms frame, leaving the rest to the processor and the
 * video), at most one whole screen filled a frame (the page's flat ground), no offscreen layer, nothing in perspective, no
 * shadow made, no picture sent to the chip while moving beyond UPLOAD_KB a frame, and next to nothing made on the heap;
 * and never more fill than Full.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LightFramesTest {
    /** Light's budget a frame: screens of fill, of them reading a picture, and KB of pictures sent to the chip. */
    static final double LIGHT_FILL = 2.25, LIGHT_TEXTURED = 1.25, UPLOAD_KB = 64;
    /** The TCL's Mali-G52: about this many ms a whole 1080p screen of fill (FrameMeter). */
    static final double MS_A_SCREEN = 2.0;

    private Context app;
    private TvActivity a;
    private FrameMeter meter;
    private final Map<String, FrameMeter.Run> runs = new LinkedHashMap<>();

    @After public void after() {
        Motion.force(false);
        Exec.inline = false;
        EditorialPageTest.drain();
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
        }
        EditorialData.clear();
        Exec.inline = false;
        EditorialData.freshCatalog();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void start() throws Exception {
        EditorialPageTest.drain();
        app = RuntimeEnvironment.getApplication();
        EditorialData.freshCatalog();
        Exec.inline = true;
        File dir = new File(app.getCacheDir(), "frame-cost");
        FrameCostData.load(app, dir);
        // The guide's programmes with their pictures (Full draws them behind every cell; Light behind the remote's only).
        Library lib = Library.get(app);
        for (int ci = 0; ci < FrameCostData.MADE.size(); ci++) {
            Channel ch = FrameCostData.MADE.get(ci);
            Guide.Schedule s = lib.schedule(ch.key);
            if (s == null) continue;
            for (int i = 0; i < s.start.length; i++) ProgrammePictures.preview(ch, s, i, FrameCostData.programmeOf(dir, ci, i));
        }
        EditorialData.load(Catalog.get(app).films(), Catalog.get(app).series());
        HomeStyle.set(app, HomeStyle.EDITORIAL);
        a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        View root = a.getWindow().getDecorView();
        FrameMeter.layout(root);
        meter = new FrameMeter(root);
    }

    private void warm(Runnable motion, Runnable back) {
        Exec.inline = true;
        for (int i = 0; i < 3; i++) meter.tick();
        motion.run();
        for (int i = 0; i < 3; i++) meter.tick();
        back.run();
        for (int i = 0; i < 3; i++) meter.tick();
        Exec.inline = false;
        for (int i = 0; i < 70; i++) meter.tick();
        motion.run();
        for (int i = 0; i < 40; i++) meter.tick();
        back.run();
        for (int i = 0; i < 70; i++) meter.tick();
    }

    private void keys(int code, int n) {
        for (int i = 0; i < n; i++) {
            FrameMeter.down(a, code, 0);
            FrameMeter.up(a, code);
            for (int f = 0; f < 4; f++) meter.tick();
        }
    }

    private void measure(String name, int code, int back, int n) {
        warm(() -> keys(code, n), () -> keys(back, n));
        FrameMeter.Run run = new FrameMeter.Run(name);
        meter.hold(a, run, code, n);
        meter.hold(a, run, back, n);
        meter.press(a, run, code);
        runs.put(name, run);
    }

    private void leaveBar() {
        if (a.tabs().active()) a.tabs().leave();
        idle();
    }

    @Test public void guideMoviesTitleAndSportsAreWithinTheTclsBudgetInLight() throws Exception {
        start();
        // Once along a row before anything is measured: the JVM's first calls of each drawing path make garbage.
        Motion.force(false);
        leaveBar();
        scenarios(" (Full)");
        a.home();
        idle();
        Motion.forceLight(true);
        scenarios(" (Light)");
        Motion.force(false);

        StringBuilder b = new StringBuilder("\nLIGHT FRAME COST (JVM, a frame of motion; fill in whole 1920x1080 screens; chip ms: the fill"
                + " at the TCL's " + MS_A_SCREEN + " ms a screen)\n");
        b.append(FrameMeter.Run.header()).append("  chip ms\n");
        for (FrameMeter.Run r : runs.values()) {
            b.append(r.row()).append(String.format(Locale.ROOT, "  %7.1f", r.fillPerFrame() * MS_A_SCREEN)).append('\n');
        }
        System.out.println(b);
        for (FrameMeter.Run r : runs.values()) {
            assertTrue(r.name + " drew no frame", r.frames > 0);
            assertEquals(r.name + ": shadows made while moving", 0, r.sprites);
            if (!r.name.endsWith("(Light)")) continue;
            assertTrue(r.name + ": a frame made " + r.bytesMedian() + " bytes", r.bytesMedian() <= FrameCostTest.FRAME_BYTES);
            assertTrue(r.name + ": frames made " + r.bytesPerFrame() + " bytes on average", r.bytesPerFrame() <= FrameCostTest.MEAN_BYTES);
            assertEquals(r.name + ": drawn in perspective", 0.0, r.perspectivePerFrame(), 0.0);
            assertEquals(r.name + ": offscreen layers", 0.0, r.layersPerFrame(), 0.0);
            // (A series' page draws its kept ground again as its section rises: a frame or two of two.)
            assertTrue(r.name + ": " + r.fullPerFrame() + " whole screens filled a frame", r.fullPerFrame() <= 1.02);
            assertTrue(r.name + ": " + r.fillPerFrame() + " screens of fill a frame (at most " + LIGHT_FILL + ")", r.fillPerFrame() <= LIGHT_FILL);
            assertTrue(r.name + ": " + r.texturedPerFrame() + " screens of pictures a frame (at most " + LIGHT_TEXTURED + ")",
                    r.texturedPerFrame() <= LIGHT_TEXTURED);
            assertTrue(r.name + ": " + r.uploadKbPerFrame() + " KB sent to the chip a frame", r.uploadKbPerFrame() <= UPLOAD_KB);
            FrameMeter.Run full = runs.get(r.name.replace("(Light)", "(Full)"));
            assertNotNull(full);
            assertTrue(r.name + ": no more fill than Full (" + r.fillPerFrame() + " against " + full.fillPerFrame() + ")",
                    r.fillPerFrame() <= full.fillPerFrame() + 1e-9);
        }
    }

    private void scenarios(String tier) {
        // The guide: down its channels, along its times.
        a.home();
        idle();
        a.fromHome(new GuideScreen(a, null));
        idle();
        leaveBar();
        measure("Guide: channels" + tier, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP, 8);
        measure("Guide: times" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 4);

        // Movies (Editorial, as it comes): along a row, down the rows, along the carousel.
        a.home();
        idle();
        a.fromHome(new BrowseScreen(a, false));
        idle();
        leaveBar();
        EditorialPage movies = ((BrowseScreen) a.top()).editorial();
        assertNotNull("Movies is Editorial as it comes", movies);
        int row = movies.previewRow(EditorialFrameTest.firstCategory(movies));
        assertTrue(row >= 0);
        movies.previewFocus(row, 0);
        for (int f = 0; f < 30; f++) meter.tick();
        measure("Movies: a row" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 6);
        measure("Movies: rows down" + tier, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP, 3);
        movies.previewFocus(-1, 0);
        for (int f = 0; f < 30; f++) meter.tick();
        measure("Movies: carousel" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 4);

        // A series' page: its episodes, along them.
        a.home();
        idle();
        a.openTitle(Catalog.get(app).title("p0|s|1"));
        idle();
        ((TitleScreen) a.top()).page().toPart(TitlePage.EPISODES);
        idle();
        measure("Title: episodes" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 8);

        // Sports: today's games.
        a.home();
        idle();
        SportsScreen hub = new SportsScreen(a);
        a.fromHome(hub);
        idle();
        hub.preview(FrameCostTest.games(), new HashMap<>());
        idle();
        leaveBar();
        measure("Sports: today" + tier, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP, 5);
        a.home();
        idle();
    }
}
