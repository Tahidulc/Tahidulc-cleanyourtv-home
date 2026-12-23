package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;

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

/**
 * The scoreboard's menu sheet drawn at the rows with Try it (the kick-off and goal pop-up, the goal animation, the
 * notifications), into PREVIEW_OUT/phone when set: to look at, as BoardMenuTest checks what it does. A made-up channel
 * and game.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-xhdpi")
public class BoardMenuSheetPreviewTest {
    private static void settle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test public void theSheetAtTheRowsWithTryIt() throws Exception {
        org.robolectric.android.controller.ActivityController<Activity> ctl = Robolectric.buildActivity(Activity.class);
        ctl.get().setTheme(R.style.Theme_TvHome);
        Activity act = ctl.setup().get();
        FrameLayout root = new FrameLayout(act);
        act.setContentView(root, new ViewGroup.LayoutParams(-1, -1));
        Video video = new Video(act);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1));
        root.addView(new View(act), new FrameLayout.LayoutParams(-1, -1));
        root.addView(new View(act), new FrameLayout.LayoutParams(-1, -1));
        Channel ch = new Channel("test.northbridge", "Northbridge Sport", "Sport", "", "http://example.invalid/n", "", null, null, 0);
        Game game = new Game();
        game.id = "test-1";
        game.home = "NBR";
        game.away = "EST";
        game.homeName = "Northbridge";
        game.awayName = "Easton Vale";
        game.state = Game.LIVE;
        game.kickoff = System.currentTimeMillis() - 80 * 60_000L;
        ScoreBoard.setOn(act, true);
        ScoreOverlay o = new ScoreOverlay(act, root, video, new ScoreOverlay.Host() {
            @Override public Channel current() { return ch; }

            @Override public Game game() { return game; }

            @Override public void openMatch() {}

            @Override public void play(Channel c) {}

            @Override public void mute(boolean on) {}

            @Override public boolean badgeCoverHere() { return false; }

            @Override public void lineUpBadgeCover() {}

            @Override public void removeBadgeCover() {}
        });
        o.start();
        o.game(game);
        settle(1200);
        o.boardMenu();
        settle(800);
        View panel = o.menu().panel;
        View[] got = {null};
        find(panel, v -> {
            if (got[0] == null && v.getContentDescription() != null && ("Kick-off pop-up: " + OverlayMenu.TRY_WORDS).contentEquals(v.getContentDescription())) {
                got[0] = v;
            }
        });
        assertNotNull("Try it on the kick-off pop-up", got[0]);
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        // the sheet scrolled to the pop-ups' rows, as the phone shows it
        int y = 0;
        View v = got[0];
        while (v.getParent() instanceof View && !(v.getParent() instanceof ScrollView)) {
            y += v.getTop();
            v = (View) v.getParent();
        }
        if (v.getParent() instanceof ScrollView) ((ScrollView) v.getParent()).scrollTo(0, Math.max(0, y - 900));
        settle(300);
        View all = act.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(Math.max(1, all.getWidth()), Math.max(1, all.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(0xFF22402C);
        all.draw(cv);
        File dir = new File(out, "phone");
        dir.mkdirs();
        try (FileOutputStream f = new FileOutputStream(new File(dir, "sheet-try-it.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
        b.recycle();
    }

    private static void find(View v, java.util.function.Consumer<View> each) {
        each.accept(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) find(g.getChildAt(i), each);
        }
    }
}
