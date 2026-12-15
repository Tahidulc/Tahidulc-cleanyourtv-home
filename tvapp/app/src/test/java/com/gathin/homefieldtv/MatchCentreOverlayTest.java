package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import com.gathin.broadcast.MatchCentre;
import com.gathin.broadcast.MatchCentreView;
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
import org.robolectric.annotation.LooperMode;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The match centre over the playing match (BoardLayer, MatchCentre): opened from the scoreboard menu or the info (TV data)
 * key on the game the board follows, the remote its own while it is up (Left and Right the tabs, Up to the sync line
 * where Left and Right nudge the channel's delay, the board's own InStep timing), the live picture squeezed back into
 * its window beside it (the same picture layer scaled, nothing played again), OK its other shapes (kept), Back closes it
 * and the picture glides back to the whole screen as the channel plays on. No network: the feed reads fail. An invented match (Northfield v Riverside).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class MatchCentreOverlayTest {
    private ActivityController<TvActivity> tv;
    private Context app;
    private List<Channel> ch;
    private MatchCentre.Reader was;

    @Before public void setUp() {
        Exec.inline = true;
        was = MatchCentre.reader;
        MatchCentre.reader = (url, max) -> {
            throw new IOException("offline");
        };
        MatchCentre.photosOn = false;
        app = RuntimeEnvironment.getApplication();
        clear();
        ch = MadeUpChannels.load(app);
        List<String> recent = new ArrayList<>();
        for (Channel c : ch) recent.add(c.key);
        Library.get(app).setPicks(new ArrayList<>(), recent);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle();
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        Library.get(app).setPicks(new ArrayList<>(), new ArrayList<>());
        MadeUpChannels.unload(app);
        clear();
        tv = null;
        Exec.inline = false;
        MatchCentre.reader = was;
        MatchCentre.photosOn = true;
    }

    private void clear() {
        for (String p : new String[]{"scoreboard", "remote", "in_step", "sync_store", BoardLayer.CENTRE_PREFS}) {
            app.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit();
        }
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

    private static void hold(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + TvActivity.LONG_MS + 100, KeyEvent.ACTION_DOWN, code, 1));
        a.dispatchKeyEvent(new KeyEvent(t, t + TvActivity.LONG_MS + 120, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private LiveScreen plainPlayback(int i) {
        TvActivity a = tv.get();
        a.watch(ch.get(i));
        idle();
        LiveScreen live = (LiveScreen) a.top();
        press(a, KeyEvent.KEYCODE_BACK);
        return live;
    }

    private static BoardLayer board(LiveScreen s) {
        View v = ((ViewGroup) s.view()).getChildAt(0);
        assertTrue(v instanceof BoardLayer);
        return (BoardLayer) v;
    }

    private static Game match() {
        Game g = new Game();
        g.id = "centre-771";
        g.slug = "made.up";
        g.league = "Northern Shield";
        g.leagueName = "Northern Shield";
        g.home = "NOR";
        g.away = "RIV";
        g.homeName = "Northfield";
        g.awayName = "Riverside";
        g.state = Game.LIVE;
        g.homeScore = 1;
        g.detail = "68'";
        g.kickoff = System.currentTimeMillis() - 70 * 60_000L;
        return g;
    }

    private void overAMatch(BoardLayer b, int i, int delayS) {
        InStep.setDelay(app, ch.get(i).key, delayS);
        long now = System.currentTimeMillis();
        b.found(match(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")));
        idle();
    }

    @Test public void fromTheMenuOverTheMatchItsRemoteItsNudgeAndBack() {
        TvActivity a = tv.get();
        LiveScreen live = plainPlayback(2);
        BoardLayer b = board(live);
        overAMatch(b, 2, 30);
        String key = ch.get(2).key;
        hold(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(b.menuOpen());
        assertEquals(BoardMenu.MATCH_LINE, BoardMenu.menuLines(b.menuState())[BoardMenu.M_MATCH]);
        while (BoardMenu.seqPos(b.menu.at) < BoardMenu.seqPos(BoardMenu.M_MATCH)) press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(b.menuOpen());
        assertTrue(b.centreOpen());
        assertTrue(b.takesKeys());
        MatchCentre centre = b.centre();
        assertEquals("centre-771", centre.gameId());
        assertEquals(View.VISIBLE, centre.view.getVisibility());
        assertEquals(MatchCentreView.TV_PIP, centre.view.shape());
        assertEquals(MatchCentreView.OVERVIEW, centre.view.tab());
        // the picture in its window: two thirds of the screen, the same picture (the channel not started again)
        int started = a.live.streamsStarted;
        assertEquals(1f, b.squeezeAt(), 1e-4f);
        assertEquals(2f / 3f, a.live.squeezed(), 1e-3f);

        // Right: the next tab; Up: the sync line, where Right is later and Left sooner, the board's own timing
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(MatchCentreView.STATS, centre.view.tab());
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(1, centre.view.focus());
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(30 + InStep.STEP_S, InStep.delay(app, key));
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(30 - InStep.STEP_S, InStep.delay(app, key));
        assertEquals(MatchCentreView.STATS, centre.view.tab());

        // OK: the see-through overlay over the whole picture, then the column down the right, then the window again
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(MatchCentreView.TV_FULL, centre.view.shape());
        assertEquals(0f, b.squeezeAt(), 1e-4f);
        assertEquals(1f, a.live.squeezed(), 1e-4f);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(MatchCentreView.TV_COMPACT, centre.view.shape());
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(MatchCentreView.TV_PIP, centre.view.shape());
        assertEquals(2f / 3f, a.live.squeezed(), 1e-3f);

        // Back: away, the picture whole again, the channel still playing as it was (never started again)
        press(a, KeyEvent.KEYCODE_BACK);
        assertFalse(b.centreOpen());
        assertEquals(View.GONE, centre.view.getVisibility());
        assertEquals(0f, b.squeezeAt(), 1e-4f);
        assertEquals(1f, a.live.squeezed(), 1e-4f);
        assertEquals(started, a.live.streamsStarted);
        assertFalse(b.takesKeys());
        assertTrue(a.top() == live);

        // The info (TV data) key opens it again, in the shape kept, and closes it
        press(a, KeyEvent.KEYCODE_TV_DATA_SERVICE);
        assertTrue(b.centreOpen());
        assertEquals(MatchCentreView.TV_PIP, centre.view.shape());
        press(a, KeyEvent.KEYCODE_TV_DATA_SERVICE);
        assertFalse(b.centreOpen());
    }

    @Test public void withNoMatchOnTheChannelItSaysSoAndStaysShut() {
        TvActivity a = tv.get();
        LiveScreen live = plainPlayback(1);
        BoardLayer b = board(live);
        press(a, KeyEvent.KEYCODE_TV_DATA_SERVICE);
        assertFalse(b.centreOpen());
        assertFalse(b.takesKeys());
    }

    @Test public void thePicturesWindowOnFullHdAnd4kAndBackToTheWholeScreen() {
        assertArrayEquals(new int[]{40, 40, 1320, 760}, com.gathin.broadcast.MatchWindow.window(1920, 1080));
        assertArrayEquals(new int[]{80, 80, 2640, 1520}, com.gathin.broadcast.MatchWindow.window(3840, 2160));
        assertArrayEquals(new float[]{40, 40, 1320, 760}, com.gathin.broadcast.MatchWindow.rect(1920, 1080, 1f, new float[4]), 1e-2f);
        assertArrayEquals(new float[]{80, 80, 2640, 1520}, com.gathin.broadcast.MatchWindow.rect(3840, 2160, 1f, new float[4]), 2e-2f);
        assertArrayEquals(new float[]{0, 0, 1920, 1080}, com.gathin.broadcast.MatchWindow.rect(1920, 1080, 0f, new float[4]), 1e-3f);
        assertArrayEquals(new float[]{0, 0, 3840, 2160}, com.gathin.broadcast.MatchWindow.rect(3840, 2160, 0f, new float[4]), 1e-3f);
    }

    @Test public void aShapeKeptIsTheTvsOwnElseTheWindow() {
        assertEquals(MatchCentreView.TV_PIP, BoardLayer.centreShape(MatchCentreView.TV_PIP));
        assertEquals(MatchCentreView.TV_FULL, BoardLayer.centreShape(MatchCentreView.TV_FULL));
        assertEquals(MatchCentreView.TV_COMPACT, BoardLayer.centreShape(MatchCentreView.TV_COMPACT));
        assertEquals(MatchCentreView.TV_PIP, BoardLayer.centreShape(MatchCentreView.PHONE));
        assertEquals(MatchCentreView.TV_PIP, BoardLayer.centreShape(-1));
    }

    @Test public void theBoardsClockSetAtKickOffIsThePicturesMoment() {
        assertNull(BoardLayer.centreClock(null, 1000L));
        long t = 1_800_000_000_000L;
        assertArrayEquals(new double[]{1, 600, 0, t + 600_000L}, BoardLayer.centreClock(new long[]{0, t, 1}, t + 600_000L), 1e-9);
        assertArrayEquals(new double[]{2, 2760, 0, t + 60_000L}, BoardLayer.centreClock(new long[]{2700, t, 2}, t + 60_000L), 1e-9);
        // before it was set: none
        assertNull(BoardLayer.centreClock(new long[]{0, t, 1}, t - 1));
    }
}
