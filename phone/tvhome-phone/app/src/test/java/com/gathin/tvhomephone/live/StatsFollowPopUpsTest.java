package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.PopUps;
import com.gathin.broadcast.SideStats;
import com.gathin.tvhomephone.sports.Events;
import com.gathin.tvhomephone.sports.Game;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The phone's stats beside the scoreboard follow the notifications, as Homefield TV's: popping up on screen, they come
 * out where the pop-ups go (above a board at the bottom, and every other place), in the safe area, clear of the board;
 * popping out of the board, beside it as before; never out with a notification. And the quick line after a card or a
 * substitution from real figures only. Made-up clubs (Whitebrook v Riverside).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class StatsFollowPopUpsTest {
    private static final int W = 1920, H = 1080, BOARD_X = 1300;

    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    @After public void clear() {
        app().getSharedPreferences("score_overlay", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "stats-follow";
        g.slug = "made.up";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        g.state = Game.LIVE;
        g.period = 2;
        return g;
    }

    private static ScoreBoard board(Context c, FrameLayout root, int boardTop) {
        ScoreBoard b = new ScoreBoard(c, new ScoreBoard.Source() {
            @Override public com.gathin.tvhomephone.live.Channel channel() { return null; }

            @Override public Game game() { return null; }

            @Override public long behindMs(boolean channelGame) { return 0; }

            @Override public void tapped() {}

            @Override public void held() {}

            @Override public void alertTapped(Events.Alert a) {}
        });
        root.addView(b.view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(b.pop, root.indexOfChild(b.view) + 1);
        root.addView(b.statsPop, root.indexOfChild(b.pop) + 1);
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(root);
        layout(root);
        b.frame(0, 0, W, H, BOARD_X, boardTop);
        return b;
    }

    private static void layout(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, W, H);
    }

    private static List<String[]> pages() {
        return Arrays.asList(new String[]{"Possession", "61%", "39%", "bar"}, new String[]{"Expected goals", "1.84", "0.42", "bar"});
    }

    private static ScoreBoard.Drop card() {
        ScoreBoard.Drop d = new ScoreBoard.Drop();
        d.chip = "YELLOW CARD";
        d.title = "Marco Okafor";
        d.line = "71'";
        d.side = 2;
        return d;
    }

    private static Rect boardRect(ScoreBoard b, int boardTop) {
        View bug = b.bug;
        int bw = bug.getLayoutParams().width > 0 ? bug.getLayoutParams().width : bug.getWidth() > 0 ? bug.getWidth() : b.bug.natural(bug.getLayoutParams().height);
        return new Rect(BOARD_X, boardTop, BOARD_X + bw, boardTop + bug.getLayoutParams().height);
    }

    @Test public void withPopUpsOnScreenTheyComeOutAboveABoardAtTheBottom() {
        Context c = app();
        ScoreBoard.setNotifyMode(c, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        ScoreBoard.setNotifyLook(c, PopUps.LOOK_BOARD);
        ScoreBoard.setNotifyPlace(c, false, PopUps.ABOVE);
        FrameLayout root = new FrameLayout(c);
        int boardTop = H - 54 - 30;
        ScoreBoard b = board(c, root, boardTop);
        assertFalse(b.boardAtTop());
        b.previewStats(pages());
        layout(root);
        assertTrue("popped up", b.statsPop.isOut());
        assertFalse("not beside the board", b.stats.isOut());
        assertTrue(b.statsPop.detached());
        Rect at = b.statsAt(), board = boardRect(b, boardTop);
        assertFalse(at + " " + board, Rect.intersects(at, board));
        assertTrue("above the board " + at + " " + board, at.bottom <= board.top);
        int[] want = PopUps.at(PopUps.ABOVE, W, H, board.left, board.top, board.width(), board.height(), at.width(), at.height());
        assertEquals(want[0], at.left);
        assertEquals(want[1], at.top);
        int mx = Math.round(W * PopUps.SAFE), my = Math.round(H * PopUps.SAFE);
        assertTrue(at.toString(), at.left >= mx && at.right <= W - mx && at.top >= my && at.bottom <= H - my);
        b.stop();
        // every other place: in the safe area, clear of the board, where a notification of its size goes
        for (boolean top : new boolean[]{true, false}) {
            for (String place : PopUps.places(top)) {
                ScoreBoard.setNotifyPlace(c, top, place);
                FrameLayout r = new FrameLayout(c);
                int bt = top ? 60 : boardTop;
                ScoreBoard s = board(c, r, bt);
                s.previewStats(pages());
                Rect a = s.statsAt(), bd = boardRect(s, bt);
                String what = (top ? "top " : "bottom ") + place;
                assertFalse(what, Rect.intersects(a, bd));
                assertTrue(what + " " + a, a.left >= mx && a.right <= W - mx && a.top >= my && a.bottom <= H - my);
                int[] w2 = PopUps.at(place, W, H, bd.left, bd.top, bd.width(), bd.height(), a.width(), a.height());
                assertEquals(what, w2[0], a.left);
                assertEquals(what, w2[1], a.top);
                s.stop();
            }
        }
    }

    @Test public void poppingOutOfTheBoardTheyStayBesideIt() {
        Context c = app();
        ScoreBoard.setNotifyMode(c, PopUps.OUT);
        FrameLayout root = new FrameLayout(c);
        ScoreBoard b = board(c, root, H - 84);
        b.previewStats(pages());
        assertTrue(b.stats.isOut());
        assertFalse(b.statsPop.isOut());
        assertFalse(b.stats.detached());
        b.stop();
        // and with no place for pop-ups (the host added none): beside the board too
        ScoreBoard.setNotifyMode(c, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        ScoreBoard.setNotifyLook(c, PopUps.LOOK_BOARD);
        FrameLayout r = new FrameLayout(c);
        ScoreBoard s = board(c, r, H - 84);
        r.removeView(s.statsPop);
        s.previewStats(pages());
        assertTrue(s.stats.isOut());
        s.stop();
    }

    @Test public void aNotificationFoldsThemAwayFirstNeverBothOut() {
        Context c = app();
        ScoreBoard.setNotifyMode(c, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        ScoreBoard.setNotifyLook(c, PopUps.LOOK_BOARD);
        ScoreBoard.setNotifyPlace(c, false, PopUps.ABOVE);
        FrameLayout root = new FrameLayout(c);
        ScoreBoard b = board(c, root, H - 84);
        b.previewStats(pages());
        assertTrue(b.statsUp());
        b.show(card());
        for (int t = 0; t < 40; t++) {
            idle(25);
            assertFalse("never both out " + t, b.pop.isOut() && b.statsPop.isOut());
        }
        assertFalse(b.statsUp());
        assertTrue(b.pop.isOut());
        b.stop();
    }

    @Test public void theQuickLineSaysRealFiguresOnlyAndNothingWithoutThem() {
        Game g = game();
        Map<String, String[]> by = new HashMap<>();
        by.put("Fouls", new String[]{"Fouls", "9", "12", "bar"});
        assertArrayEquals(new String[]{"Riverside", "3rd booking · 12 fouls", "", "one"}, ScoreBoard.quickLine(g, false, true, 2, 3, by));
        assertArrayEquals(new String[]{"Whitebrook", "2 of 5 subs used", "", "one"}, ScoreBoard.quickLine(g, false, false, 1, 2, by));
        assertArrayEquals(new String[]{"Riverside", "12 fouls", "", "one"}, ScoreBoard.quickLine(g, true, true, 2, 0, by));
        assertNull(ScoreBoard.quickLine(g, false, true, 2, 0, null));
        assertNull(ScoreBoard.quickLine(g, false, false, 2, 0, by));
        // a red card's place among its side's (the game's reds: {key, player, minute, side, kind}), by its key
        List<String[]> reds = Arrays.asList(new String[]{"r1", "A. One", "20'", "away", ""}, new String[]{"r2", "B. Two", "50'", "home", ""},
                new String[]{"r3", "C. Three", "77'", "away", ""});
        assertEquals(2, ScoreBoard.nthRed(reds, "r3"));
        assertEquals(1, ScoreBoard.nthRed(reds, "r2"));
        assertEquals(0, ScoreBoard.nthRed(reds, "nope"));
        // FotMob's substitutions ({type, minute, side "1"/"0", ...}): a side's changes up to the one made
        List<String[]> events = Arrays.asList(new String[]{"Substitution", "46", "1", "x"}, new String[]{"Card", "50", "1", "y"},
                new String[]{"Substitution", "60", "0", "z"}, new String[]{"Substitution", "70", "1", "w"});
        assertEquals(2, SideStats.countUpTo(events, 3, 2, "1", 0, "substitution"));
        assertEquals(1, SideStats.countUpTo(events, 2, 2, "0", 0, "substitution"));
        // its own switch, among the stats', on unless switched off
        assertTrue(Arrays.asList(BoardLab.KEYS).contains(SideStats.AFTER));
        assertTrue(ScoreBoard.statOn(app(), SideStats.AFTER));
    }
}
