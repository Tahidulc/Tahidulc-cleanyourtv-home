package com.gathin.tvhomephone.home;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import com.gathin.broadcast.ComingUp;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.sports.Game;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Home style Cover drawn without a phone at 1080 x 2340, with made-up titles, clubs and channels and pictures drawn here,
 * saved as PNGs in the folder PREVIEW_OUT names: the Cover with a film, with a game coming up, and Matchday before
 * kick-off, in the first half, at half time and at full time. Skipped unless PREVIEW_OUT is set; nothing here goes into
 * the app.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w360dp-h780dp-port-xxhdpi")
public class CoverPreviewTest {
    private static final int W = 1080, H = 2340;
    private static final long MIN = 60_000L;
    private static final CoverHomeScreen.Host HOST = new CoverHomeScreen.Host() {
        @Override public void play(Pick p) { }

        @Override public void open(Pick p) { }

        @Override public boolean list(Pick p) {
            return true;
        }

        @Override public boolean remind(ComingUp.Panel p) {
            return true;
        }

        @Override public void matchPage(ComingUp.Panel p) { }

        @Override public void game(Game g) { }

        @Override public void watch(String channel) { }

        @Override public void tune(LiveNow l) { }

        @Override public void resume(Resume.Card k) { }

        @Override public void myList() { }

        @Override public void sports() { }
    };

    private File out;
    private View root;

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
    }

    private void shot(String name) throws Exception {
        for (int round = 0; round < 3; round++) {
            root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, W, H);
            idle();
        }
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void theCoverAndMatchday() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue("PREVIEW_OUT not set", !dir.isEmpty());
        out = new File(dir);
        assertTrue(out.isDirectory() || out.mkdirs());
        File pics = new File(out, "phone-pictures");
        assertTrue(pics.isDirectory() || pics.mkdirs());
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        a.setTheme(R.style.Theme_TvHome);
        CoverHomeScreen s = new CoverHomeScreen(a, HOST);
        // the made-up pictures, read here at once (Glide's answer comes too late to draw in a test)
        s.pictures = (v, url, w, h, crop) -> v.setImageBitmap(url == null || url.isEmpty() ? null : BitmapFactory.decodeFile(url));
        a.setContentView(s.view());
        root = a.getWindow().getDecorView();
        long now = System.currentTimeMillis();
        s.previewNow(now);
        ZoneId zone = ZoneId.systemDefault();

        List<Cover.Feature> titles = new ArrayList<>();
        titles.add(Cover.title(CoverData.pick(pics, 1, false, "The Long Harbour", "Drama  ·  Adventure"), true));
        titles.add(Cover.title(CoverData.pick(pics, 2, true, "Harbour Lights", "Mystery"), false));
        titles.add(Cover.title(CoverData.pick(pics, 3, false, "Glass River", "Thriller"), false));
        titles.add(Cover.title(CoverData.pick(pics, 4, false, "Quiet Engines", "Drama"), false));
        Game next = CoverData.game(pics, "9302", 4, 5, Game.PRE, now + 27 * 60 * MIN);
        ComingUp.Panel nextPanel = CoverData.panel(next, "Harbour Sports 2");
        List<Cover.Tile> tiles = Cover.tiles(Cover.live(CoverData.live(pics)), Cover.resume(CoverData.resume(pics)),
                Cover.coming(nextPanel, now, zone), Cover.list(CoverData.list(pics)));

        // The Cover with a film
        s.features(Cover.featured(null, titles));
        s.tiles(tiles);
        shot("phone-cover-film");
        s.show(1);
        shot("phone-cover-series");

        // The Cover with a game coming up on the family's channels (three hours off, then inside its last hour)
        Game soon = CoverData.game(pics, "9301", 2, 3, Game.PRE, now + 3 * 60 * MIN + 12 * MIN);
        ComingUp.Panel soonPanel = CoverData.panel(soon, "Harbour Sports 1");
        s.features(Cover.featured(Cover.game(soonPanel, now, zone, false), titles));
        shot("phone-cover-game-coming-up");
        soon.kickoff = soonPanel.start = now + 43 * MIN + 7_000L;
        s.features(Cover.featured(Cover.game(soonPanel, now, zone, true), titles));
        shot("phone-cover-game-last-hour");

        // Matchday: a club the family follows plays
        Game mine = CoverData.game(pics, "9303", 0, 1, Game.PRE, now + 38 * MIN + 14_000L);
        Game other = CoverData.game(pics, "9304", 2, 3, Game.PRE, now - 30 * MIN);
        Game third = CoverData.game(pics, "9305", 6, 7, Game.PRE, now - 30 * MIN);
        s.match(mine, "Harbour Sports 1");
        shot("phone-matchday-before-kick-off");

        CoverData.playing(mine, 1, 24, 1, 0);
        CoverData.playing(other, 1, 22, 0, 1);
        CoverData.playing(third, 1, 25, 2, 2);
        s.match(mine, "Harbour Sports 1");
        s.scores(Arrays.asList(other, third));
        shot("phone-matchday-first-half");

        mine.halftime = true;
        mine.homeScore = 2;
        mine.goals.add(new String[]{"h9", "Marsh", "45'+1'", "home", "", ""});
        other.halftime = true;
        CoverData.playing(third, 1, 45, 2, 2);
        third.displayClock = third.detail = "45'+3'";
        third.clock = 45 * 60;
        s.match(mine, "Harbour Sports 1");
        s.scores(Arrays.asList(other, third));
        shot("phone-matchday-half-time");

        mine.halftime = false;
        mine.state = Game.POST;
        mine.homeScore = 3;
        mine.awayScore = 1;
        mine.goals.add(new String[]{"a9", "Dunne", "58'", "away", "", ""});
        mine.goals.add(new String[]{"h10", "Vale", "81'", "home", "", ""});
        s.match(mine, "");
        s.scores(null);
        shot("phone-matchday-full-time");
    }
}
