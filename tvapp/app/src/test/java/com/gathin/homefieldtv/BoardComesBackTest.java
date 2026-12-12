package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpChannels;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.InStep;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The board always comes back: however its going away was interrupted (a close cut short by the next show, an opening cut
 * short by the view leaving the window, the strap or a pop-up taking it away at once), the next show plays its opening and
 * ends with the board there, all of it, drawn: visible, all the way shown (the tiles' gap open), not closing.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class BoardComesBackTest {
    private ActivityController<TvActivity> tv;
    private Context app;
    private List<Channel> ch;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        clear();
        AlertSwitches.reset();
        AlertSwitches.launcher = (c, q) -> null;
        LogoHere.launcher = (c, q) -> null;
        ch = MadeUpChannels.load(app);
        List<String> recent = new ArrayList<>();
        for (Channel c : ch) recent.add(c.key);
        Library.get(app).setPicks(new ArrayList<>(), recent);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        Library.get(app).setPicks(new ArrayList<>(), new ArrayList<>());
        MadeUpChannels.unload(app);
        clear();
        tv = null;
        Exec.inline = false;
    }

    private void clear() {
        for (String p : new String[]{"scoreboard", "remote", "in_step", "sync_store", "logo_extras", "motion"}) {
            app.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private BoardLayer up(BoardBug.Style st) throws Exception {
        BoardPrefs.setStyle(app, st);
        TvActivity a = tv.get();
        a.watch(ch.get(3));
        idle(1200);
        long t = android.os.SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0));
        idle(800);
        LiveScreen live = (LiveScreen) a.top();
        BoardLayer b = (BoardLayer) ((ViewGroup) live.view()).getChildAt(0);
        InStep.setDelay(app, ch.get(3).key, 0);
        long now = System.currentTimeMillis();
        b.found(BoardLikeTiviMateTest.match("back-1"),
                Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")));
        for (String f : new String[]{"nextFind", "nextPoll", "nextSummary"}) {
            java.lang.reflect.Field x = BoardLayer.class.getDeclaredField(f);
            x.setAccessible(true);
            x.setLong(b, Long.MAX_VALUE);
        }
        idle(3000);
        assertTrue(b.bug.getVisibility() == View.VISIBLE);
        return b;
    }

    private static void boardUp(BoardLayer b, boolean want) throws Exception {
        Method m = BoardLayer.class.getDeclaredMethod("boardUp", boolean.class);
        m.setAccessible(true);
        m.invoke(b, want);
    }

    /** Visible, all the way shown, not closing, and drawn (not an empty bitmap). */
    private static void thereAndDrawn(String when, BoardLayer b) {
        assertEquals(when + ": visible", View.VISIBLE, b.bug.getVisibility());
        assertEquals(when + ": all the way shown", 1f, b.bug.shownNow(), 0f);
        assertFalse(when + ": not closing", b.bug.closing());
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(Math.max(1, b.bug.getWidth()), Math.max(1, b.bug.getHeight()), android.graphics.Bitmap.Config.ARGB_8888);
        b.bug.draw(new android.graphics.Canvas(bm));
        int ink = 0;
        for (int y = 0; y < bm.getHeight(); y += 4) for (int x = 0; x < bm.getWidth(); x += 4) if ((bm.getPixel(x, y) >>> 24) > 0) ink++;
        assertTrue(when + ": drawn (" + ink + ")", ink > 200);
    }

    /** Away, then back at every moment of its going: the next show always ends with the board there. */
    @Test public void backAfterACloseCutAnywhere() throws Exception {
        for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.TILES, BoardBug.Style.CARD, BoardBug.Style.CLASSIC}) {
            for (long cut : new long[]{0, 60, 150, 300, 500, 900, 2500}) {
                setUp2();
                BoardLayer b = up(st);
                thereAndDrawn(st + " up", b);
                boardUp(b, false);
                idle(cut);
                // the board's own next show, as the second's tick does it
                idle(1500);
                thereAndDrawn(st + " back after a close cut at " + cut, b);
                tearDown2();
            }
        }
    }

    /** The view leaves the window during its opening or closing (a screen over it, the OK panel) and comes back. */
    @Test public void backAfterTheViewWasDetachedMidWay() throws Exception {
        for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.TILES, BoardBug.Style.CARD}) {
            for (boolean closing : new boolean[]{false, true}) {
                for (long at : new long[]{40, 120, 250, 500}) {
                    setUp2();
                    BoardLayer b = up(st);
                    boardUp(b, false);
                    idle(1500);
                    if (!closing) {
                        // its opening, cut short by the view leaving
                        boardUp(b, true);
                    } else {
                        boardUp(b, false);
                    }
                    idle(at);
                    ViewGroup p = (ViewGroup) b.bug.getParent();
                    int i = p.indexOfChild(b.bug);
                    ViewGroup.LayoutParams lp = b.bug.getLayoutParams();
                    p.removeView(b.bug);
                    p.addView(b.bug, i, lp);
                    idle(2500);
                    thereAndDrawn(st + (closing ? " closing" : " opening") + " cut by a detach at " + at, b);
                    tearDown2();
                }
            }
        }
    }

    /** Taken away at once (the strap, a pop-up), then shown again, with the opening running. */
    @Test public void backAfterBeingTakenAwayAtOnce() throws Exception {
        for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.TILES, BoardBug.Style.CARD}) {
            setUp2();
            BoardLayer b = up(st);
            Method m = BoardLayer.class.getDeclaredMethod("boardAway");
            m.setAccessible(true);
            m.invoke(b);
            assertEquals(View.INVISIBLE, b.bug.getVisibility());
            idle(2500);
            thereAndDrawn(st + " back after the board was taken away", b);
            tearDown2();
        }
    }

    /** A goal's animation, its exit, then the board's next hide and show: the board is there after each. */
    @Test public void backAfterAGoalAnimationAndItsExit() throws Exception {
        for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.TILES, BoardBug.Style.CARD}) {
            for (String look : new String[]{"clubs", "generic", "flip", "burst", "shirt"}) {
                setUp2();
                BoardLayer b = up(st);
                b.bug.goalLook(look);
                b.bug.teams("364", "382");
                b.bug.goal(1);
                idle(12_000);
                thereAndDrawn(st + " after its " + look + " goal", b);
                boardUp(b, false);
                idle(2500);
                thereAndDrawn(st + " after its " + look + " goal then a hide and show", b);
                tearDown2();
            }
        }
    }

    /** A moment's pop-up (the classic one, the strap, or a pop-up look) over the board, then gone: the board comes back. */
    @Test public void backAfterThePopUpScoreboard() throws Exception {
        for (String style : new String[]{"classic", "strap", "look_silver"}) {
            for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.TILES, BoardBug.Style.CARD}) {
                setUp2();
                BoardPrefs.setPopupStyle(app, style);
                BoardLayer b = up(st);
                Method m = BoardLayer.class.getDeclaredMethod("popup", String.class, int[].class, String.class, String.class);
                m.setAccessible(true);
                // a goal's pop-up (native): it plays and hands the board back itself
                int shown = b.goalPopsShown;
                m.invoke(b, "restart", new int[]{1, 0}, "Ayo Bennett", "67'");
                idle(1500);
                assertTrue(style + " goal pop-up is on over the " + st + " board", b.goalPopsShown == shown + 1);
                // the strap's is native and hands back itself; the classic's and a look's are pages, which play nothing
                // here: they run their time out (the watchdog), as one whose page never ends does
                idle("strap".equals(style) ? 8_000 : 60_000);
                thereAndDrawn(st + " after the " + style + " goal pop-up", b);
                // a moment's page (the second half's)
                m.invoke(b, "second", new int[]{1, 0}, "", "");
                idle(1500);
                java.lang.reflect.Field pf = BoardLayer.class.getDeclaredField("popup");
                pf.setAccessible(true);
                assertTrue(style + " pop-up is on over the " + st + " board", pf.get(b) != null);
                // the pop-up runs its time out (the watchdog), as one whose page never ends does
                idle(60_000);
                thereAndDrawn(st + " after the " + style + " pop-up", b);
                tearDown2();
            }
        }
    }

    /** Left half way in by something cut short (nothing bringing it in, not closing): the next show opens it all the way. */
    @Test public void backWhenLeftHalfWayIn() throws Exception {
        for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.TILES, BoardBug.Style.CARD, BoardBug.Style.CLASSIC}) {
            setUp2();
            BoardLayer b = up(st);
            b.bug.shownAt(0.4f);
            assertTrue(st + " is stuck half way", b.bug.stuck());
            idle(2500);
            thereAndDrawn(st + " after being left half way", b);
            assertFalse(b.bug.stuck());
            tearDown2();
        }
    }

    private void setUp2() {
        if (tv == null) setUp();
    }

    private void tearDown2() {
        after();
    }
}
