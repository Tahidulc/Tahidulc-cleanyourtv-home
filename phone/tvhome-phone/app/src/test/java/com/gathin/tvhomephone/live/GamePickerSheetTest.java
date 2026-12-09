package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.sports.Game;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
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
 * Choose a game on the phone (GamePickerSheet, ScoreOverlay's pin): the list with every game when nothing is found on
 * the channel; a game picked stays the board's through a change of channel; it goes a few minutes after full time and
 * when the board is switched off. The sheet's picture is written only when PREVIEW_OUT names a folder. Clubs as ESPN
 * gave them on 9 December 2026; the channels are made up.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-xhdpi")
public class GamePickerSheetTest {
    private Activity act;
    private ScoreOverlay o;
    private Channel ch = new Channel("test.northbridge", "Northbridge Sport", "Sport", "", "http://example.invalid/n", "", null, null, 0);
    private Game own;
    private final List<Game> today = new ArrayList<>();

    @Before public void setUp() {
        ActivityController<Activity> ctl = Robolectric.buildActivity(Activity.class);
        ctl.get().setTheme(R.style.Theme_TvHome);
        act = ctl.setup().get();
        FrameLayout root = new FrameLayout(act);
        act.setContentView(root, new ViewGroup.LayoutParams(-1, -1));
        Video video = new Video(act);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1));
        root.addView(new View(act), new FrameLayout.LayoutParams(-1, -1));
        today.addAll(GamePickTest.TODAY);
        ScoreBoard.setOn(act, true);
        ScoreBoard.setHand(act, false, "", "");
        o = new ScoreOverlay(act, root, video, new ScoreOverlay.Host() {
            @Override public Channel current() { return ch; }

            @Override public Game game() { return own; }

            @Override public void openMatch() {}

            @Override public void play(Channel c) {}

            @Override public void mute(boolean on) {}
        });
        o.start();
        settle(300);
    }

    private void settle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test public void theListHasEveryGameWithNoMatchOnTheChannel() {
        // A film channel: nothing found on it, every game is still there.
        own = null;
        GamePickerSheet.Panel p = new GamePickerSheet.Panel(act, today, o.channelGame(), "", r -> {});
        int games = 0;
        for (GamePick.Row r : p.current()) if (r.kind == GamePick.GAME) games++;
        assertEquals(6, games);
        assertFalse(p.current().stream().anyMatch(r -> r.kind == GamePick.CHANNEL));
    }

    @Test public void aGamePickedStaysThroughAChangeOfChannel() {
        own = GamePickTest.LIVERPOOL;
        List<GamePick.Row> picked = new ArrayList<>();
        GamePickerSheet.Panel p = new GamePickerSheet.Panel(act, today, o.channelGame(), "", picked::add);
        GamePick.Row arsenal = null;
        for (GamePick.Row r : p.current()) if (r.kind == GamePick.GAME && r.game == GamePickTest.ARSENAL) arsenal = r;
        o.hand(arsenal.game, false);
        assertEquals("2", ScoreBoard.handGame(act));
        assertSame(GamePickTest.ARSENAL, o.game());
        // Another channel, its own game found (Derby), then one with none: the board stays on Arsenal.
        ch = new Channel("test.eastonvale", "Easton Vale TV", "Films", "", "http://example.invalid/e", "", null, null, 0);
        own = GamePickTest.DERBY;
        o.game(own);
        o.channelChanged();
        settle(300);
        assertSame(GamePickTest.ARSENAL, o.game());
        own = null;
        o.game(null);
        settle(300);
        assertSame(GamePickTest.ARSENAL, o.game());
        // The pin's watch reads it again while it is live: still pinned.
        o.pinRead("2", today, System.currentTimeMillis());
        assertTrue(ScoreBoard.handOn(act));
    }

    @Test public void thePinGoesAFewMinutesAfterFullTime() {
        Game done = GamePickTest.game("8", "uefa.champions", "Champions League", "Arsenal", "Real Madrid", Game.POST, 0);
        o.hand(done, false);
        long ft = System.currentTimeMillis();
        List<Game> after = Arrays.asList(done, GamePickTest.DERBY);
        o.pinRead("8", after, ft);
        o.pinRead("8", after, ft + GamePick.KEEP_MS - 1);
        assertTrue(ScoreBoard.handOn(act));
        o.pinRead("8", after, ft + GamePick.KEEP_MS);
        assertFalse(ScoreBoard.handOn(act));
        assertEquals("", ScoreBoard.handGame(act));
    }

    @Test public void switchingTheBoardOffLetsThePinGo() {
        o.hand(GamePickTest.ARSENAL, false);
        assertTrue(ScoreBoard.handOn(act));
        o.set(false);
        assertFalse(ScoreBoard.handOn(act));
    }

    @Test public void itsPicture() throws Exception {
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        Game on = GamePickTest.game("9", "uefa.champions", "Champions League", "Arsenal", "Real Madrid", Game.LIVE, GamePickTest.ARSENAL.kickoff);
        on.homeScore = 1;
        on.detail = "43'";
        on.homeColor = "ef0107";
        on.awayColor = "ffffff";
        List<Game> games = new ArrayList<>(GamePickTest.TODAY);
        games.set(games.indexOf(GamePickTest.ARSENAL), on);
        for (String q : new String[]{"", "real"}) {
            GamePickerSheet.Panel p = new GamePickerSheet.Panel(act, games, GamePickTest.LIVERPOOL, "9", r -> {});
            p.show(games);
            p.search(q);
            FrameLayout frame = new FrameLayout(act);
            frame.setBackgroundColor(0xFF1B1D3A);
            frame.addView(p.view, new FrameLayout.LayoutParams(-1, -2));
            int w = Ui.dp(act, 411), h = Ui.dp(act, 820);
            frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            frame.layout(0, 0, w, h);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            frame.draw(new Canvas(b));
            File dir = new File(out);
            assertTrue(dir.isDirectory() || dir.mkdirs());
            try (FileOutputStream f = new FileOutputStream(new File(dir, q.isEmpty() ? "picker-phone.png" : "picker-phone-search.png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
        }
    }
}
