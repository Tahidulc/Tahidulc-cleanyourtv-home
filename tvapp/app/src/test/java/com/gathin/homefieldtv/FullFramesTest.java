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
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Full as smooth as Light (the family on the Streamer: "I like how fast homefield tv is when in lite mode ... make it so
 * it's smooth in the full mode"): the screens the Streamer's memory log had slow in Full (the guide at 45 to 96 ms a
 * frame, Movies 84, TV Shows 74, Home 61) drawn frame by frame as the remote moves (FrameMeter), in Full and in Light,
 * side by side. Full keeps its look (pictures in the guide's cells, the page's blurred picture, shadows, glows, cards
 * growing, the carousel sliding) but costs close to Light: the graphics chip's fill a frame and the calls drawn within
 * FULL_OVER_LIGHT of Light's (each with a little room, FILL_ROOM screens and OPS_ROOM calls, for what Full only draws
 * once: the remote's own lifted card or cell), next to nothing made on the heap a frame, no offscreen layer opened while
 * moving and no shadow made.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class FullFramesTest {
    /**
     * Full's cost against Light's: at most this many times, plus a little room for the remote's own lifted part (in the
     * guide, the channel tiles settling as the remote moves down them: about a fifth of a screen).
     */
    static final double FULL_OVER_LIGHT = 1.3, FILL_ROOM = 0.2, OPS_ROOM = 12;
    /**
     * The guide's calls a frame against Light's: each programme's picture is its own few small calls (the picture, the
     * cell's colour either side of it, the shade under the words, the hairline) where Light fills the cell once. Calls are
     * the processor's to record, cheap next to the fill; the fill is held to FULL_OVER_LIGHT like every screen's.
     */
    static final double GUIDE_OPS = 2.5;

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

    private void onRow(EditorialPage page, String id) {
        int i = page.previewRow(id);
        assertTrue(id + " is shown", i >= 0);
        page.previewFocus(i, 0);
        for (int f = 0; f < 30; f++) meter.tick();
    }

    @Test public void fullCostsCloseToLightOnTheStreamersSlowScreens() throws Exception {
        start();
        Motion.force(false);
        leaveBar();
        // Once through before anything counts: the JVM's first call of each drawing path (a kept part's first recording
        // on the TV's canvas) makes garbage the TV never does.
        scenarios(" (warm)");
        runs.clear();
        a.home();
        idle();
        scenarios(" (Full)");
        a.home();
        idle();
        Motion.forceLight(true);
        scenarios(" (Light)");
        Motion.force(false);

        StringBuilder b = new StringBuilder("\nFULL AGAINST LIGHT (JVM, a frame of motion; fill in whole 1920x1080 screens)\n");
        b.append(FrameMeter.Run.header()).append('\n');
        for (FrameMeter.Run r : runs.values()) b.append(r.row()).append('\n');
        b.append(String.format(Locale.ROOT, "%n%-30s %8s %8s %8s %8s%n", "Full / Light", "fill", "ops", "rec", "ui ms"));
        for (FrameMeter.Run r : runs.values()) {
            if (!r.name.endsWith("(Full)")) continue;
            FrameMeter.Run l = runs.get(r.name.replace("(Full)", "(Light)"));
            b.append(String.format(Locale.ROOT, "%-30s %8.2f %8.2f %8.2f %8.2f%n", r.name.replace(" (Full)", ""), r.fillPerFrame() / l.fillPerFrame(),
                    r.opsPerFrame() / l.opsPerFrame(), r.recPerFrame() / l.recPerFrame(), r.medianMs() / Math.max(1e-6, l.medianMs())));
        }
        if (FrameMeter.TRACE) for (FrameMeter.Run r : runs.values()) b.append(r.views()).append('\n');
        System.out.println(b);
        for (FrameMeter.Run r : runs.values()) {
            assertTrue(r.name + " drew no frame", r.frames > 0);
            assertEquals(r.name + ": shadows made while moving", 0, r.sprites);
            assertEquals(r.name + ": offscreen layers", 0.0, r.layersPerFrame(), 0.0);
            assertTrue(r.name + ": a frame made " + r.bytesMedian() + " bytes", r.bytesMedian() <= FrameCostTest.FRAME_BYTES);
            assertTrue(r.name + ": frames made " + r.bytesPerFrame() + " bytes on average", r.bytesPerFrame() <= FrameCostTest.MEAN_BYTES);
            if (!r.name.endsWith("(Full)")) continue;
            FrameMeter.Run l = runs.get(r.name.replace("(Full)", "(Light)"));
            assertNotNull(l);
            double fill = FULL_OVER_LIGHT * l.fillPerFrame() + FILL_ROOM;
            assertTrue(r.name + ": " + r.fillPerFrame() + " screens of fill a frame, Light " + l.fillPerFrame() + " (at most " + fill + ")",
                    r.fillPerFrame() <= fill);
            double ops = (r.name.startsWith("Guide") ? GUIDE_OPS : FULL_OVER_LIGHT) * l.recPerFrame() + OPS_ROOM;
            assertTrue(r.name + ": " + r.recPerFrame() + " calls recorded a frame, Light " + l.recPerFrame() + " (at most " + ops + ")",
                    r.recPerFrame() <= ops);
            assertTrue(r.name + ": " + r.fullPerFrame() + " whole screens filled a frame", r.fullPerFrame() <= 1.02);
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

        // Home (Editorial): along a row, down the rows.
        a.home();
        idle();
        leaveBar();
        EditorialPage home = a.homeScreen().editorial();
        assertNotNull("Home is Editorial as it comes", home);
        onRow(home, EditorialFrameTest.firstCategory(home));
        measure("Home: a row" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 6);
        measure("Home: rows down" + tier, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP, 3);

        // Movies: along a row, down the rows, along the carousel.
        a.home();
        idle();
        a.fromHome(new BrowseScreen(a, false));
        idle();
        leaveBar();
        EditorialPage movies = ((BrowseScreen) a.top()).editorial();
        assertNotNull("Movies is Editorial as it comes", movies);
        onRow(movies, EditorialFrameTest.firstCategory(movies));
        measure("Movies: a row" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 6);
        measure("Movies: rows down" + tier, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP, 3);
        movies.previewFocus(-1, 0);
        for (int f = 0; f < 30; f++) meter.tick();
        measure("Movies: carousel" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 4);

        // TV Shows: its carousel, a row.
        a.home();
        idle();
        a.fromHome(new BrowseScreen(a, true));
        idle();
        leaveBar();
        EditorialPage shows = ((BrowseScreen) a.top()).editorial();
        assertNotNull("TV Shows is Editorial as it comes", shows);
        shows.previewFocus(-1, 0);
        for (int f = 0; f < 30; f++) meter.tick();
        measure("TV Shows: carousel" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 3);
        onRow(shows, EditorialFrameTest.firstCategory(shows));
        measure("TV Shows: a row" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 4);

        // A series' page: along its episodes.
        a.home();
        idle();
        a.openTitle(Catalog.get(app).title("p0|s|1"));
        idle();
        ((TitleScreen) a.top()).page().toPart(TitlePage.EPISODES);
        idle();
        measure("Title: episodes" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 8);
        a.home();
        idle();
    }
}
