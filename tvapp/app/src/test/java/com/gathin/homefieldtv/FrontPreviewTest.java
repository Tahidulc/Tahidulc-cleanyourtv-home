package com.gathin.homefieldtv;

import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.broadcast.ComingUp;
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
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Home style Cover drawn at 1920 x 1080 with the frame-cost tests' made-up family playlist and made-up clubs, for looking
 * at: The Cover with a film, with a game coming up, and the Matchday panel before kick-off, in the first half, at half
 * time and at full time. Written only when the system property preview.out names a folder (env PREVIEW_OUT).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class FrontPreviewTest {
    private static final long MIN = 60_000L;
    private Context app;
    private File out;

    @After public void after() {
        Motion.force(false);
        Motion.forceLight(false);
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
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private void shot(TvActivity a, String name) throws Exception {
        idle();
        View root = a.getWindow().getDecorView();
        FrameMeter.layout(root);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        idle();
        FrameMeter.layout(root);
        b.eraseColor(0);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void theCoverAndMatchday() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue(!dir.isEmpty());
        out = new File(dir);
        //noinspection ResultOfMethodCallIgnored
        out.mkdirs();
        EditorialData.freshCatalog();
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        File pics = new File(app.getCacheDir(), "frame-cost");
        FrameCostData.load(app, pics);
        Library lib = Library.get(app);
        for (int ci = 0; ci < FrameCostData.MADE.size(); ci++) {
            Channel ch = FrameCostData.MADE.get(ci);
            Guide.Schedule s = lib.schedule(ch.key);
            if (s == null) continue;
            for (int i = 0; i < s.start.length; i++) ProgrammePictures.preview(ch, s, i, FrameCostData.programmeOf(pics, ci, i));
        }
        EditorialData.load(Catalog.get(app).films(), Catalog.get(app).series());
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        FrontPage page = a.homeScreen().cover();
        FrontView v = page.view();
        long now = System.currentTimeMillis();
        Channel ch = FrameCostData.MADE.get(2);
        List<String> clubs = FrontData.clubs(0);
        List<Game> none = new ArrayList<>();

        // The Cover with a film: as the app starts (the remote on the bar), then on Play, on My List and on the strip
        shot(a, "tv-cover-film-at-rest");
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        shot(a, "tv-cover-film");
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        shot(a, "tv-cover-film-my-list");
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        shot(a, "tv-cover-strip");
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);

        // The Cover with a game coming up on the family's channels (three hours off, then inside its last hour)
        Game soon = FrontData.game(pics, "9301", 2, 3, Game.PRE, now + 3 * 60 * MIN + 12 * MIN);
        Game next = FrontData.game(pics, "9302", 4, 5, Game.PRE, now + 27 * 60 * MIN);
        ComingUp.Panel soonPanel = FrontData.panel(soon, "Harbour Sports 1"), nextPanel = FrontData.panel(next, "Harbour Sports 2");
        page.previewComing(Arrays.asList(soonPanel, nextPanel));
        page.previewGames(none, clubs, null, now);
        v.show(0);
        shot(a, "tv-cover-game-coming-up");
        soon.kickoff = soonPanel.start = now + 43 * MIN + 7_000L;
        page.previewComing(Arrays.asList(soonPanel, nextPanel));
        page.previewGames(none, clubs, null, now);
        shot(a, "tv-cover-game-last-hour");

        // Matchday: a club the family follows plays
        Game mine = FrontData.game(pics, "9303", 0, 1, Game.PRE, now + 38 * MIN + 14_000L);
        Game other = FrontData.game(pics, "9304", 2, 3, Game.PRE, now + 38 * MIN);
        Game third = FrontData.game(pics, "9305", 6, 7, Game.PRE, now + 38 * MIN);
        page.previewComing(Arrays.asList(FrontData.panel(mine, "Harbour Sports 1"), nextPanel));
        page.previewGames(Arrays.asList(mine, other, third), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now);
        shot(a, "tv-matchday-before-kick-off");

        FrontData.playing(mine, 1, 24, 1, 0);
        FrontData.playing(other, 1, 22, 0, 1);
        FrontData.playing(third, 1, 25, 2, 2);
        page.previewGames(Arrays.asList(mine, other, third), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now);
        page.previewGames(Arrays.asList(mine, other, third), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now + 17_000L);
        shot(a, "tv-matchday-first-half");

        mine.halftime = true;
        other.halftime = true;
        mine.homeScore = 2;
        mine.goals.add(new String[]{"h9", "Marsh", "45'+1'", "home", "", ""});
        FrontData.playing(third, 1, 45, 2, 2);
        third.displayClock = third.detail = "45'+3'";
        third.clock = 45 * 60;
        page.previewGames(Arrays.asList(mine, other, third), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now + 60_000L);
        shot(a, "tv-matchday-half-time");

        FrontData.playing(mine, 2, 79, 3, 1);
        FrontData.playing(other, 2, 77, 0, 1);
        page.previewGames(Arrays.asList(mine, other), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now + 120_000L);
        page.previewGames(Arrays.asList(mine, other), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now + 120_000L + 41_000L);
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        shot(a, "tv-matchday-second-half-strip");
        press(a, KeyEvent.KEYCODE_DPAD_UP);

        mine.state = Game.POST;
        other.state = Game.POST;
        page.previewGames(Arrays.asList(mine, other), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now + 240_000L);
        shot(a, "tv-matchday-full-time");

        // the Lite performance setting: the same page, the picture cut instead of faded
        Motion.forceLight(true);
        page.previewGames(none, clubs, null, now);
        page.previewComing(new ArrayList<>());
        shot(a, "tv-cover-film-lite");
    }
}
