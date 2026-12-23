package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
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
import com.gathin.homefieldtv.sports.Game;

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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The frame budget of Home style Cover (FrontPage, FrontView), as FrameCostTest measures every other 07 screen (FrameMeter,
 * the made-up family playlist of FrameCostData, made-up clubs): the remote along the big picture's buttons, along the
 * strip's tiles, and a second of the Matchday panel's clock and the scores line's, in the Full tier and in Lite. Each frame
 * of motion must make next to nothing on the heap, no shadow may be made while moving, and a second's tick draws only the
 * clocks' own small views again: nothing of the page under them.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class FrontFrameTest {
    /**
     * A second's tick may fill at most this part of the screen again: only the clocks' own small views are drawn again, and
     * the frame's damage is the one box round them (the panel's clock in the middle and the scores line's at the left).
     */
    static final double TICK_DAMAGE = 0.25;
    private Context app;
    private TvActivity a;
    private FrameMeter meter;
    private final List<FrameMeter.Run> runs = new ArrayList<>();

    @After public void after() {
        Motion.force(false);
        Exec.inline = false;
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
        }
        ComingUpTv.forget();
        FrontPage.forgetEnds();
        EditorialData.clear();
        EditorialData.freshCatalog();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void keys(int code, int n) {
        for (int i = 0; i < n; i++) {
            FrameMeter.down(a, code, 0);
            FrameMeter.up(a, code);
            for (int f = 0; f < 4; f++) meter.tick();
        }
    }

    /** Warm (pictures read, words measured, the drawing paths called once), then the presses measured there and back. */
    private void measure(String name, int code, int back, int n) {
        Exec.inline = true;
        keys(code, n);
        keys(back, n);
        Exec.inline = false;
        for (int i = 0; i < 70; i++) meter.tick();
        keys(code, n);
        for (int i = 0; i < 40; i++) meter.tick();
        keys(back, n);
        for (int i = 0; i < 70; i++) meter.tick();
        FrameMeter.Run run = new FrameMeter.Run(name);
        for (int i = 0; i < n; i++) meter.press(a, run, code);
        for (int i = 0; i < n; i++) meter.press(a, run, back);
        runs.add(run);
    }

    @Test public void theCoverMovesAndTicksWithinItsBudget() throws Exception {
        EditorialData.freshCatalog();
        app = RuntimeEnvironment.getApplication();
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
        a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        View root = a.getWindow().getDecorView();
        FrameMeter.layout(root);
        meter = new FrameMeter(root);
        FrontPage page = a.homeScreen().cover();
        FrontView v = page.view();
        long now = System.currentTimeMillis();
        Game mine = FrontData.game(dir, "9501", 0, 1, Game.PRE, now - 70 * 60_000L);
        Game other = FrontData.game(dir, "9502", 2, 3, Game.PRE, now - 70 * 60_000L);
        FrontData.playing(mine, 2, 67, 2, 1);
        FrontData.playing(other, 2, 64, 0, 0);
        List<Game> none = new ArrayList<>();

        for (boolean lite : new boolean[]{false, true}) {
            Motion.force(lite);
            String tier = lite ? " (Lite)" : " (Full)";
            Exec.inline = true;
            page.previewGames(none, FrontData.clubs(0), null, now);
            if (a.tabs().active()) a.tabs().leave();
            idle();
            v.previewFocus(FrontView.HERO, 0);
            for (int i = 0; i < 10; i++) meter.tick();
            assertEquals(3, v.current().buttons().length);
            measure("Cover: buttons" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 2);
            assertEquals("still on the same featured thing", 0, v.button());
            keys(KeyEvent.KEYCODE_DPAD_DOWN, 1);
            assertEquals(FrontView.STRIP, v.area());
            measure("Cover: strip" + tier, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, 3);
            keys(KeyEvent.KEYCODE_DPAD_UP, 1);

            // Matchday: nothing touched, the clocks ticking for five seconds
            Exec.inline = true;
            page.previewGames(Arrays.asList(mine, other), FrontData.clubs(0), null, now);
            for (int i = 0; i < 130; i++) meter.tick();
            Exec.inline = false;
            for (int i = 0; i < 130; i++) meter.tick();
            assertTrue(v.ticking());
            FrameMeter.Run run = new FrameMeter.Run("Cover: a clock tick" + tier);
            meter.frames(run, 320);
            assertTrue(run.name + ": " + run.frames + " frames drawn in five seconds", run.frames >= 4 && run.frames <= 7);
            assertTrue(run.name + ": a tick drew " + run.damagePerFrame() + " of the screen again", run.damagePerFrame() <= TICK_DAMAGE);
            runs.add(run);
        }

        StringBuilder b = new StringBuilder("\nFRAME COST of Home style Cover (JVM, a frame of motion; as FrameCostTest's table)\n");
        b.append(FrameMeter.Run.header()).append('\n');
        for (FrameMeter.Run r : runs) b.append(r.row()).append('\n');
        if (FrameMeter.TRACE) for (FrameMeter.Run r : runs) b.append(r.views()).append('\n');
        System.out.println(b);
        for (FrameMeter.Run r : runs) {
            assertTrue(r.name + " drew no frame", r.frames > 0);
            assertTrue(r.name + ": frames made " + r.bytesPerFrame() + " bytes on average", r.bytesPerFrame() <= FrameCostTest.MEAN_BYTES);
            assertEquals(r.name + ": shadows made while moving", 0, r.sprites);
            if (r.name.endsWith("(Lite)")) assertEquals(r.name + ": drawn in perspective (Lite has no tilt)", 0.0, r.perspectivePerFrame(), 0.0);
            if (r.name.contains("clock tick")) assertTrue(r.name + ": a tick made " + r.bytesMedian() + " bytes", r.bytesMedian() <= FrameCostTest.FRAME_BYTES);
        }
    }
}
