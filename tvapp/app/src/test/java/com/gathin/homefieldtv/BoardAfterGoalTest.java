package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;

import com.gathin.broadcast.BroadcastView;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpChannels;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.InStep;

import org.json.JSONObject;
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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * After a goal the board comes back, every way it goes for one (the TCL: "it comes up but then the scoreboard doesn't
 * come back up after that"): with lighter motion, with the animations off (duration scale 0), two goals back to back, a
 * goal while the line-ups' page is up, in Pop up on screen, with each goal look and each pop-up style; and when the
 * pop-up's page never says it is done, or the board's second is cut short. Each time the board is back by itself within
 * the time it should take: visible, all of it shown, at alpha 1, where it sits, at its own size.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class BoardAfterGoalTest {
    private ActivityController<TvActivity> tv;
    private Context app;
    private List<Channel> ch;
    /** The score on the board, and the minute of its last reading. */
    private int home, away, minute;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        clear();
        // the pop-up style's one-off move to the strap done now, so a style a test sets is the one it gets
        BoardPrefs.popupStyle(app);
        AlertSwitches.reset();
        AlertSwitches.launcher = (c, q) -> null;
        LogoHere.launcher = (c, q) -> null;
        ch = MadeUpChannels.load(app);
        List<String> recent = new ArrayList<>();
        for (Channel c : ch) recent.add(c.key);
        Library.get(app).setPicks(new ArrayList<>(), recent);
        Motion.load(app);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle(400);
    }

    @After public void after() throws Exception {
        if (tv != null) tv.pause().stop().destroy();
        Library.get(app).setPicks(new ArrayList<>(), new ArrayList<>());
        MadeUpChannels.unload(app);
        clear();
        Motion.load(app);
        durationScale(1f);
        tv = null;
        Exec.inline = false;
    }

    private void clear() {
        for (String p : new String[]{"scoreboard", "remote", "in_step", "sync_store", "logo_extras", "motion"}) {
            app.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    private void again() throws Exception {
        after();
        setUp();
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void durationScale(float s) throws Exception {
        Method m = ValueAnimator.class.getDeclaredMethod("setDurationScale", float.class);
        m.setAccessible(true);
        m.invoke(null, s);
    }

    /** The board up over a live match on the channel, 1-0 in the 68th minute. */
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
        home = 1;
        away = 0;
        minute = 67;
        b.found(BoardLikeTiviMateTest.match("goal-back"),
                Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")));
        for (String f : new String[]{"nextFind", "nextPoll", "nextSummary"}) {
            Field x = BoardLayer.class.getDeclaredField(f);
            x.setAccessible(true);
            x.setLong(b, Long.MAX_VALUE);
        }
        idle(3000);
        back("up to begin with", b);
        return b;
    }

    /** A goal for side 1 (home) or 2 (away) on the scores, as a poll brings it: the board sees it within its second. */
    @SuppressWarnings("unchecked")
    private void goal(BoardLayer b, int side) throws Exception {
        if (side == 1) home++;
        else away++;
        minute++;
        Field f = BoardLayer.class.getDeclaredField("readings");
        f.setAccessible(true);
        ArrayDeque<BoardClock.Reading> rs = (ArrayDeque<BoardClock.Reading>) f.get(b);
        BoardClock.add(rs, new BoardClock.Reading(System.currentTimeMillis(), home, away, Game.LIVE, false, minute * 60, (minute + 1) + "'"));
        idle(1100);
    }

    private static Object field(BoardLayer b, String name) throws Exception {
        Field f = BoardLayer.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(b);
    }

    private static BroadcastView popup(BoardLayer b) throws Exception {
        return (BroadcastView) field(b, "popup");
    }

    /** The pop-up's page saying something, as its script does (started, done). */
    private static void page(BroadcastView v, String call) throws Exception {
        WebView w = null;
        for (int i = 0; i < v.getChildCount(); i++) if (v.getChildAt(i) instanceof WebView) w = (WebView) v.getChildAt(i);
        assertNotNull("the page is still there", w);
        Object bridge = shadowOf(w).getJavascriptInterface("AndroidBroadcast");
        Method m = bridge.getClass().getDeclaredMethod(call);
        m.setAccessible(true);
        m.invoke(bridge);
    }

    /** The board back: visible, all of it shown, not going, at alpha 1, where it sits (only its burn-in step), its own size. */
    private static void back(String when, BoardLayer b) {
        assertEquals(when + ": the layer visible", View.VISIBLE, b.getVisibility());
        assertEquals(when + ": the layer at alpha 1", 1f, b.getAlpha(), 0f);
        assertEquals(when + ": visible", View.VISIBLE, b.bug.getVisibility());
        assertEquals(when + ": at alpha 1", 1f, b.bug.getAlpha(), 0f);
        assertEquals(when + ": all of it shown", 1f, b.bug.shownNow(), 0f);
        assertFalse(when + ": not going", b.bug.closing());
        assertEquals(when + ": its own width", 1f, b.bug.getScaleX(), 0f);
        assertEquals(when + ": its own height", 1f, b.bug.getScaleY(), 0f);
        assertTrue(when + ": in its place across (" + b.bug.getTranslationX() + ")", Math.abs(b.bug.getTranslationX()) <= 3f);
        assertTrue(when + ": in its place down (" + b.bug.getTranslationY() + ")", Math.abs(b.bug.getTranslationY()) <= 3f);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) b.bug.getLayoutParams();
        android.graphics.Rect r = b.boardBox();
        assertEquals(when + ": where it sits", r.left, lp.leftMargin);
        assertEquals(when + ": where it sits", r.top, lp.topMargin);
    }

    /** The pop-up's page saying where its strap or bar is, held on its last frame (BX.handback). */
    private static void handback(BroadcastView v, float x, float y, float w, float h) throws Exception {
        WebView wv = null;
        for (int i = 0; i < v.getChildCount(); i++) if (v.getChildAt(i) instanceof WebView) wv = (WebView) v.getChildAt(i);
        assertNotNull("the page is still there", wv);
        Object bridge = shadowOf(wv).getJavascriptInterface("AndroidBroadcast");
        Method m = bridge.getClass().getDeclaredMethod("handback", float.class, float.class, float.class, float.class);
        m.setAccessible(true);
        m.invoke(bridge, x, y, w, h);
    }

    private static GoalPop goalPop(BoardLayer b) throws Exception {
        return (GoalPop) field(b, "goalPop");
    }

    /** Waits (up to 45 s) for the next goal pop-up after the shown count was n: whether it came. */
    private static boolean nextGoalPop(BoardLayer b, int n) {
        long waited = 0;
        while (b.goalPopsShown == n && waited < 45_000) {
            idle(250);
            waited += 250;
        }
        return b.goalPopsShown > n;
    }

    /** The classic page's quick goal up now (popup kind "restart"), or null. */
    private static BroadcastView goalPage(BoardLayer b) throws Exception {
        BroadcastView v = popup(b);
        return v != null && !v.isOver() && "restart".equals(field(b, "popupKind")) ? v : null;
    }

    /**
     * The classic page's quick goal played as its script does: started, up to its CLOSE (4.96 s), then its bar handed back
     * (BX.handback: the bar between its crest discs) and shrunk into the board's place. How long it was up, in ms.
     */
    private static long playGoalPage(String what, BoardLayer b, BroadcastView v) throws Exception {
        page(v, "started");
        idle(1200);
        assertTrue(what + ": away for its pop-up", b.bug.getVisibility() != View.VISIBLE || b.bug.getAlpha() == 0f || b.bug.closing());
        idle(4960 - 1200);
        handback(v, 317, 874, 1286, 88);
        long waited = 0;
        while (!v.isOver() && waited < 4_000) {
            idle(40);
            waited += 40;
        }
        assertTrue(what + ": the page went after its hand-back", v.isOver());
        return 4960 + waited;
    }

    /**
     * A goal through to its pop-up after it (the restart's, forty seconds on: native, GoalPop, in my scoreboard's look; the
     * classic page made quick in the classic), the pop-up through to its hand-back; then the board must be back within
     * withinMs of it going, by its own hand-back, not forced.
     */
    private void goalAndPopUp(String what, BoardLayer b, int side, long withinMs) throws Exception {
        int n = b.goalPopsShown;
        goal(b, side);
        // The goal's own moment on the board: up all along.
        back(what + ": during the goal's moment", b);
        // Its pop-up comes once play starts again (Moments: forty seconds after the goal, blind).
        assertTrue(what + ": the pop-up after the goal came", nextGoalPop(b, n));
        int forcedBefore = forced();
        GoalPop p = goalPop(b);
        BroadcastView page = goalPage(b);
        if (page != null) {
            long up = playGoalPage(what, b, page);
            assertTrue(what + ": the classic one over in about 5.6 s (" + up + " ms)", up <= 6_000);
        }
        if (p != null) {
            idle(1200);
            if (!p.isOver()) assertTrue(what + ": away for its pop-up", b.bug.getVisibility() != View.VISIBLE || b.bug.getAlpha() == 0f);
            long waited = 0;
            while (!p.isOver() && waited < 10_000) {
                idle(100);
                waited += 100;
            }
            assertTrue(what + ": the pop-up is over", p.isOver());
            assertTrue(what + ": over in about 6 s (" + (waited + 1200) + " ms)", waited + 1200 <= 6_600);
        }
        assertEquals(what + ": taken down", null, goalPop(b));
        // handed back: the board there at once, where it sits
        back(what + ": as the pop-up went", b);
        idle(withinMs);
        back(what + ": " + withinMs + " ms after the pop-up went", b);
        // back by its own hand-back, not by the keeper
        assertEquals(what + ": not forced back", forcedBefore, forced());
    }

    /** The second goal's pop-up (if it came, after shown count n) through to its end. */
    private static void throughNextGoalPop(BoardLayer b, int n, long waitMs) throws Exception {
        long waited = 0;
        while (b.goalPopsShown == n && waited < waitMs) {
            idle(500);
            waited += 500;
        }
        BroadcastView page = goalPage(b);
        if (page != null) playGoalPage("the next goal's page", b, page);
        GoalPop p = goalPop(b);
        waited = 0;
        while (p != null && !p.isOver() && waited < 10_000) {
            idle(100);
            waited += 100;
        }
    }

    /** How many times the board's log has it forced back so far. */
    private static int forced() {
        int n = 0;
        for (String line : com.gathin.broadcast.BoardLog.lines()) if (line.contains("forced back")) n++;
        return n;
    }

    /** The board's time to come back after a pop-up: its next second, its opening, and the watchdog's grace. */
    private static final long BACK_MS = 2_600L;

    private static String pageField(BroadcastView v, String name) throws Exception {
        Field f = BroadcastView.class.getDeclaredField(name);
        f.setAccessible(true);
        return (String) f.get(v);
    }

    /**
     * Where a goal's pop-up goes: in the classic style the classic page (kickoff.html) made quick, opening on the score
     * before the goal and ticking the side that scored, handing its bar back; in my scoreboard's look the native GoalPop.
     */
    @Test public void aGoalsPopUpGoesByItsStyle() throws Exception {
        for (boolean light : new boolean[]{false, true}) {
            again();
            if (light) Motion.set(app, Motion.LITE);
            BoardPrefs.setPopupStyle(app, "classic");
            BoardLayer b = up(BoardBug.Style.CARD);
            int n = b.goalPopsShown;
            goal(b, 2);
            assertTrue("classic: its pop-up came", nextGoalPop(b, n));
            assertEquals("classic: not the native one", null, goalPop(b));
            BroadcastView v = goalPage(b);
            assertNotNull("classic: the classic page", v);
            assertEquals("classic: the kick-off pop-up's page", "kickoff", pageField(v, "page"));
            JSONObject cfg = new JSONObject(pageField(v, "cfg"));
            assertEquals("restart", cfg.getString("kind"));
            assertTrue("in goal mode", cfg.getBoolean("goal"));
            assertTrue("it hands its bar back", cfg.getBoolean("handback"));
            assertEquals("the away side scored", 2, cfg.getInt("side"));
            assertEquals("the score after", "[1,1]", cfg.getJSONArray("score").toString());
            assertEquals("the score before, to tick from", "[1,0]", cfg.getJSONArray("prev").toString());
            assertEquals("lighter motion as set", light, cfg.getBoolean("light"));
            int forcedBefore = forced();
            long upMs = playGoalPage("classic" + (light ? ", light" : ""), b, v);
            assertTrue("classic: about 5.6 s (" + upMs + " ms)", upMs >= 5_000 && upMs <= 6_000);
            back("classic: as its page went", b);
            idle(BACK_MS);
            back("classic: after", b);
            assertEquals("classic: not forced back", forcedBefore, forced());
        }
        again();
        BoardPrefs.setPopupStyle(app, "strap");
        BoardLayer b = up(BoardBug.Style.CARD);
        int n = b.goalPopsShown;
        goal(b, 1);
        // native (GoalPop): counted as shown with no page put up for it (a page stays up here until it is handed back)
        assertTrue("strap: its pop-up came", nextGoalPop(b, n));
        assertEquals("strap: native, no page", null, goalPage(b));
        assertEquals("strap: no page at all", null, popup(b));
    }

    /**
     * A goal's pop-up in one of the pop-up looks: their page (looks.html), opening on the score before the goal and
     * ticking the side that scored, the assist and lighter motion as set, its sound as the classic's; it hands its
     * bar back and the board is there, by its own hand-back, not forced.
     */
    @Test public void aGoalsPopUpInALook() throws Exception {
        String[] looks = {"angled", "glossy", "silver", "minimal", "pattern"};
        for (int i = 0; i < looks.length; i++) {
            boolean light = i % 2 == 1;
            again();
            if (light) Motion.set(app, Motion.LITE);
            BoardPrefs.setPopupStyle(app, "look_" + looks[i]);
            BoardLayer b = up(BoardBug.Style.CARD);
            int n = b.goalPopsShown;
            goal(b, 2);
            String what = looks[i] + (light ? ", light" : "");
            assertTrue(what + ": its pop-up came", nextGoalPop(b, n));
            assertEquals(what + ": not the native one", null, goalPop(b));
            BroadcastView v = goalPage(b);
            assertNotNull(what + ": the looks page", v);
            assertEquals(what, "looks", pageField(v, "page"));
            JSONObject cfg = new JSONObject(pageField(v, "cfg"));
            assertEquals(looks[i], cfg.getString("look"));
            assertEquals("restart", cfg.getString("kind"));
            assertTrue(what + ": it hands its bar back", cfg.getBoolean("handback"));
            assertEquals(what + ": the away side scored", 2, cfg.getInt("side"));
            assertEquals("[1,1]", cfg.getJSONArray("score").toString());
            assertEquals(what + ": the score before, to tick from", "[1,0]", cfg.getJSONArray("prev").toString());
            assertEquals(what + ": lighter motion as set", light, cfg.getBoolean("light"));
            assertTrue(what + ": its sound on, as the classic's (the app's level sets how loud)", cfg.getBoolean("sound"));
            int forcedBefore = forced();
            long upMs = playGoalPage(what, b, v);
            assertTrue(what + ": about 5 s (" + upMs + " ms)", upMs >= 4_500 && upMs <= 6_000);
            back(what + ": as its page went", b);
            idle(BACK_MS);
            back(what + ": after", b);
            assertEquals(what + ": not forced back", forcedBefore, forced());
        }
    }

    /** Lighter motion on (Settings › Performance: Light, as the TCL is): every pop-up style. */
    @Test public void aGoalWithLighterMotion() throws Exception {
        for (String style : new String[]{"strap", "classic", "look_glossy", "look_neon", "off"}) {
            again();
            Motion.set(app, Motion.LITE);
            assertTrue(Motion.light());
            BoardPrefs.setPopupStyle(app, style);
            BoardLayer b = up(BoardBug.Style.TILES);
            if ("off".equals(style)) {
                goal(b, 1);
                idle(12_000);
                back("light, no pop-up", b);
                continue;
            }
            goalAndPopUp("light, " + style, b, 1, BACK_MS);
        }
    }

    /** The animations off (the system's animator duration scale at 0): the openings and closings end at once. */
    @Test public void aGoalWithTheAnimationsOff() throws Exception {
        for (String style : new String[]{"strap", "classic", "look_chrome"}) {
            again();
            durationScale(0f);
            BoardPrefs.setPopupStyle(app, style);
            BoardLayer b = up(BoardBug.Style.CARD);
            goalAndPopUp("scale 0, " + style, b, 1, BACK_MS);
        }
    }

    /** Two goals back to back: the second during the first's pop-up, and its own pop-up after; the board back after both. */
    @Test public void twoGoalsBackToBack() throws Exception {
        for (String style : new String[]{"strap", "classic", "look_angled"}) {
            again();
            BoardPrefs.setPopupStyle(app, style);
            BoardLayer b = up(BoardBug.Style.TILES);
            goal(b, 1);
            idle(5_000);
            // the second, before the first's pop-up
            goalAndPopUp(style + ", the second goal five seconds after the first", b, 2, BACK_MS);
            // the second's pop-up (or none, if it came while the first's was on): the board back after it as well
            throughNextGoalPop(b, b.goalPopsShown, 60_000);
            idle(BACK_MS);
            back(style + ", after both goals", b);
        }
    }

    /** A goal while the classic line-ups' page is up over the picture: the board back once the page goes. */
    @Test public void aGoalWhileTheLineupsPageIsUp() throws Exception {
        BoardLayer b = up(BoardBug.Style.CARD);
        Method gone = BoardLayer.class.getDeclaredMethod("popupGone", BroadcastView.class);
        gone.setAccessible(true);
        BroadcastView v = BroadcastView.page(app, "lineups", new JSONObject().put("home", new JSONObject()), x -> {
            try {
                gone.invoke(b, x);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        Method show = BoardLayer.class.getDeclaredMethod("showPopup", BroadcastView.class, String.class);
        show.setAccessible(true);
        show.invoke(b, v, "lineups");
        page(v, "started");
        idle(2_500);
        assertTrue("the board is away for the line-ups", b.bug.getVisibility() != View.VISIBLE || b.bug.closing() || b.bug.shownNow() < 1f);
        int n = b.goalPopsShown;
        goal(b, 1);
        idle(20_000);
        page(v, "done");
        idle(10);
        assertTrue(v.isOver());
        idle(BACK_MS);
        back("after the line-ups' page, with a goal during it", b);
        // and its pop-up after the goal, then back again
        throughNextGoalPop(b, n, 45_000);
        idle(BACK_MS);
        back("after the goal's pop-up that followed the line-ups", b);
    }

    /** Pop up on screen: the goal's alert a card of its own on the screen, then the pop-up; the board back after both. */
    @Test public void aGoalInPopUpOnScreen() throws Exception {
        for (String style : new String[]{"strap", "classic", "off"}) {
            for (boolean light : new boolean[]{false, true}) {
                again();
                if (light) Motion.set(app, Motion.LITE);
                BoardPrefs.setNotifyMode(app, com.gathin.broadcast.PopUps.SCREEN);
                BoardPrefs.setPopupStyle(app, style);
                BoardLayer b = up(BoardBug.Style.TILES);
                assertTrue(b.popsOnScreen());
                String what = "on screen, " + style + (light ? ", light" : "");
                if ("off".equals(style)) {
                    goal(b, 1);
                    // the scorer's card up on the screen, then gone
                    idle(15_000);
                    back(what + ", the scorer's card", b);
                    continue;
                }
                goalAndPopUp(what, b, 1, BACK_MS);
                // what comes after it (the scorer's card, if the pop-up didn't say it) and goes
                idle(12_000);
                back(what + ", after all of it", b);
            }
        }
    }

    /** Each goal look, in each pop-up style: the goal's moment on the board, its pop-up, and the board back. */
    @Test public void aGoalWithEachGoalLookAndEachPopUpStyle() throws Exception {
        for (String look : com.gathin.broadcast.GoalLooks.ALL) {
            for (String style : new String[]{"strap", "classic", "off"}) {
                again();
                BoardPrefs.setGoalLook(app, look);
                BoardPrefs.setPopupStyle(app, style);
                BoardLayer b = up(BoardBug.Style.CARD);
                String what = look + ", " + style;
                if ("off".equals(style)) {
                    goal(b, 2);
                    idle(12_000);
                    back(what, b);
                    continue;
                }
                goalAndPopUp(what, b, 2, BACK_MS);
            }
        }
    }

    /** A moment's page (the second half's: the strap or the classic pop-up as the style is) put up as its moment does. */
    private static BroadcastView momentPage(BoardLayer b, String kind) throws Exception {
        Method m = BoardLayer.class.getDeclaredMethod("popup", String.class, int[].class, String.class, String.class);
        m.setAccessible(true);
        m.invoke(b, kind, new int[]{1, 0}, "", "");
        idle(50);
        BroadcastView v = popup(b);
        assertNotNull(kind + ": its page is up", v);
        return v;
    }

    /**
     * The board's second going wrong from the pop-up on (an error each second before it decides up or away): the keeper
     * puts it back once the pop-up's grace is over, and writes why under HFBoard. A moment's page that ends without handing
     * back (an old page, say); and a goal's pop-up, which hands the board back itself.
     */
    @Test public void backByItsKeeperWhenItsSecondGoesWrong() throws Exception {
        for (String style : new String[]{"strap", "classic"}) {
            again();
            BoardPrefs.setPopupStyle(app, style);
            BoardLayer b = up(BoardBug.Style.TILES);
            BroadcastView v = momentPage(b, "second");
            page(v, "started");
            idle(2_000);
            assertTrue(style + ": away for its pop-up", b.bug.getVisibility() != View.VISIBLE || b.bug.closing() || b.bug.shownNow() < 1f);
            // from now on each second fails before the board is decided
            Field time = BoardLayer.class.getDeclaredField("time");
            time.setAccessible(true);
            Object kept = time.get(b);
            time.set(b, null);
            try {
                idle(3_000);
                page(v, "done");
                idle(10);
                assertTrue(v.isOver());
                idle(BoardKeep.BACK_GRACE_MS + 200);
                back(style + ": put back by its keeper", b);
                boolean said = false;
                for (String line : com.gathin.broadcast.BoardLog.lines()) said |= line.contains("forced back");
                assertTrue(style + ": the forced return is in the board's log", said);
                // and it stays there through the seconds that still go wrong
                idle(5_000);
                back(style + ": still there", b);
                // a goal's pop-up while the seconds still go wrong: the board back after it all the same
                int n = b.goalPopsShown;
                time.set(b, kept);
                goal(b, 1);
                time.set(b, null);
                assertTrue(style + ": the goal's pop-up came", nextGoalPop(b, n));
                idle(1_000);
                GoalPop p = goalPop(b);
                BroadcastView gp = goalPage(b);
                if (gp != null) {
                    // the classic's page ending without handing back (an old page): the keeper has the board back
                    page(gp, "started");
                    idle(4_000);
                    page(gp, "done");
                    idle(10);
                    assertTrue(style + ": the goal's page is over", gp.isOver());
                }
                assertTrue(style + ": the goal's pop-up is over", p == null || waitOver(p));
                idle(BoardKeep.BACK_GRACE_MS + 200);
                back(style + ": back after the goal's pop-up", b);
            } finally {
                time.set(b, kept);
            }
        }
    }

    private static boolean waitOver(GoalPop p) {
        long waited = 0;
        while (!p.isOver() && waited < 10_000) {
            idle(100);
            waited += 100;
        }
        return p.isOver();
    }

    /**
     * The live screen going and coming back (a screen over it) between a goal and its pop-up: the board comes back with the
     * picture, not held away for the pop-up still to come (whose wait went with the screen).
     */
    @Test public void backAfterTheScreenWentBetweenTheGoalAndItsPopUp() throws Exception {
        BoardPrefs.setPopupStyle(app, "strap");
        BoardLayer b = up(BoardBug.Style.TILES);
        goal(b, 1);
        idle(8_000);
        b.stop();
        idle(3_000);
        b.start();
        idle(BACK_MS);
        back("back with the picture, the goal's pop-up still to come", b);
    }

    /** A goal while a panel covers the picture: the board back as soon as the picture is plain again. */
    @Test public void backAfterAPanelCoveredTheGoal() throws Exception {
        BoardPrefs.setPopupStyle(app, "classic");
        BoardLayer b = up(BoardBug.Style.CARD);
        boolean[] plain = {true};
        b.showOnlyWhen(() -> plain[0]);
        plain[0] = false;
        b.coverChanged();
        idle(1_000);
        goal(b, 2);
        idle(4_000);
        plain[0] = true;
        b.coverChanged();
        idle(BACK_MS);
        back("back once the panel went, the goal's pop-up still to come", b);
    }

    /** The keeper's rule: only away for a moment, nothing up for its grace, and wanted by the board's own reasons. */
    @Test public void theKeepersRule() {
        long g = BoardKeep.BACK_GRACE_MS;
        assertEquals(null, BoardKeep.forceBack(-1, -1, 100_000, false, true, false));
        assertEquals(null, BoardKeep.forceBack(10_000, 50_000, 50_000 + g - 1, false, true, false));
        assertNotNull(BoardKeep.forceBack(10_000, 50_000, 50_000 + g, false, true, false));
        // a pop-up still up, the board not wanted (half time resting, switched off, covered), or already there: left alone
        assertEquals(null, BoardKeep.forceBack(10_000, 50_000, 90_000, true, true, false));
        assertEquals(null, BoardKeep.forceBack(10_000, 50_000, 90_000, false, false, false));
        assertEquals(null, BoardKeep.forceBack(10_000, 50_000, 90_000, false, true, true));
        // away with no pop-up ever seen: from when it went
        assertNotNull(BoardKeep.forceBack(10_000, -1, 10_000 + g, false, true, false));
    }

    /**
     * A moment's page never says it is done nor hands back (a slow TV's WebView): its own time out ends it, and the board
     * comes back.
     */
    @Test public void aPopUpWhosePageNeverEnds() throws Exception {
        for (String style : new String[]{"strap", "classic"}) {
            again();
            Motion.set(app, Motion.LITE);
            BoardPrefs.setPopupStyle(app, style);
            BoardLayer b = up(BoardBug.Style.TILES);
            BroadcastView v = momentPage(b, "second");
            idle(1_500);
            page(v, "started");
            long waited = 0;
            while (!v.isOver() && waited < 30_000) {
                idle(250);
                waited += 250;
            }
            assertTrue(style + ": its time out ended it", v.isOver());
            idle(BoardKeep.BACK_GRACE_MS + 1_100);
            back(style + ", never done", b);
        }
    }

    /**
     * A moment's page (the second half's, each style, lighter motion or not) handing back: held on its last frame, it
     * shrinks into the board's place while the board fades in on the same path. Every 40 ms one of them shows (no empty
     * frame), the board's alpha only rises and ends at 1, the page goes, and the board is where it sits, not forced.
     */
    @Test public void aMomentsPageHandsBackToTheBoard() throws Exception {
        for (String style : new String[]{"strap", "classic"}) {
            for (boolean light : new boolean[]{false, true}) {
                again();
                if (light) Motion.set(app, Motion.LITE);
                BoardPrefs.setPopupStyle(app, style);
                BoardLayer b = up(BoardBug.Style.CARD);
                String what = style + (light ? ", light" : "");
                BroadcastView v = momentPage(b, "second");
                page(v, "started");
                idle(3_000);
                int forcedBefore = forced();
                if ("strap".equals(style)) handback(v, 310, 806, 1300, 124);
                else handback(v, 317, 874, 1286, 88);
                float last = -1f;
                boolean boardSeen = false;
                for (int i = 0; i < 40 && !v.isOver(); i++) {
                    idle(40);
                    boolean pageShows = !v.isOver() && v.getAlpha() > 0.02f;
                    boolean boardShows = b.bug.getVisibility() == View.VISIBLE && b.bug.getAlpha() > 0.02f;
                    assertTrue(what + ": frame " + i + " shows the page or the board", pageShows || boardShows);
                    if (b.bug.getVisibility() == View.VISIBLE) {
                        assertTrue(what + ": the board's alpha only rises (" + last + " to " + b.bug.getAlpha() + ")", b.bug.getAlpha() >= last - 1e-4f);
                        last = b.bug.getAlpha();
                        boardSeen = true;
                    }
                }
                assertTrue(what + ": the page went", v.isOver());
                assertTrue(what + ": the board came in on the page's path", boardSeen);
                assertTrue(what + ": no dip at the end (" + b.bug.getAlpha() + ")", b.bug.getAlpha() >= 0.9f);
                back(what + ": as the page went", b);
                idle(BACK_MS);
                back(what + ": " + BACK_MS + " ms after", b);
                assertEquals(what + ": not forced back", forcedBefore, forced());
            }
        }
    }
}
