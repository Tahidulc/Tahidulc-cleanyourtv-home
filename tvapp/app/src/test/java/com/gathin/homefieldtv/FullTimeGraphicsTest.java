package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Bundle;

import com.gathin.broadcast.BoardAlert;
import com.gathin.broadcast.FullTime;
import com.gathin.broadcast.Moments;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.BoardTime;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.GameClock;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.HashMap;
import java.util.Map;

/**
 * Homefield TV's full-time table and stats (BoardLayer.fullTimeDue, FullTime): due once as the board's own full time reaches
 * the picture, with the scoreboard on or off; only over the plain full-screen live picture (BoardGate); its switch in the
 * board's menu, on by default, with the launcher's full-time switch where it gave one; and the launcher's own full time
 * and table for the game let go while they are due or up (BoardInbox): no doubles. Nothing is fetched.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FullTimeGraphicsTest {
    private static final long K = 1_800_000_000_000L;
    private static final String ID = "770002";

    @After public void after() {
        BoardInbox.hold(null);
        AlertSwitches.reset();
    }

    private static Game espn(double s) {
        Game g = new Game();
        g.id = ID;
        g.home = "NOR";
        g.away = "RIV";
        g.homeScore = 2;
        g.awayScore = 1;
        g.period = 2;
        g.state = Game.LIVE;
        if (s >= 5730) {
            g.state = Game.POST;
            g.detail = "FT";
            return g;
        }
        int m = (int) (s / 60) + 1;
        g.displayClock = m <= 90 ? m + "'" : "90'+" + (m - 90) + "'";
        g.detail = g.displayClock;
        g.clock = GameClock.minuteStart(m * 60.0, g.displayClock);
        return g;
    }

    @Test public void dueOnceAsFullTimeReachesThePictureWhateverTheScoreboardDoes() {
        BoardTime time = new BoardTime();
        time.added(ID, new int[]{0, 5, 0, 0});
        String was = "h2";
        int due = 0;
        for (long w = K + (5000 - 2700) * 1000L; w <= K + (6000 - 2700) * 1000L; w += 1000L) {
            double game = 2700 + (w - K) / 1000.0;
            if ((w - K) % 20_000L == 0) time.took(espn(game), w);
            BoardClock.Reading r = time.at(ID, w, 60_000L).r;
            if (r == null) continue;
            String ph = Moments.phase(false, r.state, r.halftime, was, BoardClock.periodOfDetail(r.detail));
            String kind = ph.isEmpty() ? null : Moments.moment(was, ph);
            // the scoreboard off (no pop-up, no alert beside it): the run is due all the same
            String[] out = BoardLayer.momentOut(was, ph, kind, false);
            if (FullTime.due(kind, true)) {
                due++;
                assertEquals("FULL TIME", out[1]);
            }
            if (!ph.isEmpty()) was = ph;
        }
        assertEquals(1, due);
    }

    @Test public void onlyOverThePlainFullScreenLivePicture() {
        // shown, in front, full screen, no panel of the live screen's, nothing typed or asked
        assertTrue(BoardGate.plain(true, true, true, true, false, false));
        assertFalse("the guide's preview or Home's mini TV: not full screen", BoardGate.plain(true, false, true, true, false, false));
        assertFalse("another screen over the player", BoardGate.plain(false, true, true, true, false, false));
        assertFalse("the info card, the OK overlay, the channel list", BoardGate.plain(true, true, true, false, false, false));
        assertFalse("a number being typed", BoardGate.plain(true, true, true, true, true, false));
        assertFalse("a question asked", BoardGate.plain(true, true, true, true, false, true));
        assertFalse("behind live, or catch-up", BoardGate.plain(true, true, false, true, false, false));
        // the same rule the graphics use
        assertEquals(FullTime.shows(true, true, true, false), BoardGate.plain(true, true, true, true, false, false));
        assertEquals(FullTime.shows(true, false, true, false), BoardGate.plain(true, false, true, true, false, false));
        // one held for a clear picture is let go after three minutes
        assertTrue(FullTime.fresh(K, K + 2 * 60_000L));
        assertFalse(FullTime.fresh(K, K + 4 * 60_000L));
    }

    @Test public void itsSwitchIsInTheBoardsMenuOnByDefault() {
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(BoardPrefs.fullTimeOn(c));
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertEquals("Full-time table and stats:  ‹  On  ›", BoardMenu.menuLines(m)[BoardMenu.M_FULLTIME]);
        m.fullTime = false;
        assertEquals("Full-time table and stats:  ‹  Off  ›", BoardMenu.menuLines(m)[BoardMenu.M_FULLTIME]);
        assertEquals(BoardMenu.LINES, BoardMenu.menuLines(m).length);
        BoardPrefs.setFullTimeOn(c, false);
        assertFalse(FullTime.wanted(BoardPrefs.fullTimeOn(c), AlertSwitches.switches()));
        BoardPrefs.setFullTimeOn(c, true);
        assertTrue(FullTime.wanted(BoardPrefs.fullTimeOn(c), AlertSwitches.switches()));
    }

    @Test public void theLaunchersFullTimeSwitchIsRespected() {
        Bundle b = new Bundle();
        b.putBoolean("ft", false);
        b.putBoolean("table", true);
        Map<String, Boolean> sw = AlertSwitches.of(b);
        assertFalse(FullTime.wanted(true, sw));
        b.putBoolean("ft", true);
        b.putBoolean("table", false);
        assertTrue("the live table's switch has no part", FullTime.wanted(true, AlertSwitches.of(b)));
        assertTrue(FullTime.wanted(true, new HashMap<>()));
    }

    private static Bundle alert(String game, String kind) {
        BoardAlert a = new BoardAlert();
        a.gameId = game;
        a.kind = kind;
        a.chip = "FULL TIME";
        a.title = "Northfield 2-1 Riverside";
        return a.toBundle();
    }

    @Test public void theLaunchersOwnFullTimeAndTableNeverDoubleThem() {
        // no board up over the channel (it goes at full time): the launcher's would show over Homefield TV
        assertFalse(BoardInbox.offer(alert(ID, "ft")).getBoolean(BoardAlert.TAKEN));
        assertFalse(BoardInbox.offer(alert(ID, "table")).getBoolean(BoardAlert.TAKEN));
        // while the graphics are due or up for the game, both are taken and not shown
        BoardInbox.hold(ID);
        assertTrue(BoardInbox.offer(alert(ID, "ft")).getBoolean(BoardAlert.TAKEN));
        assertTrue(BoardInbox.offer(alert(ID, "table")).getBoolean(BoardAlert.TAKEN));
        // not another game's, nor another kind of this one's
        assertFalse(BoardInbox.offer(alert("other", "ft")).getBoolean(BoardAlert.TAKEN));
        assertFalse(BoardInbox.offer(alert(ID, "goal")).getBoolean(BoardAlert.TAKEN));
        // let go again: the launcher's card as before
        BoardInbox.hold(null);
        assertFalse(BoardInbox.offer(alert(ID, "ft")).getBoolean(BoardAlert.TAKEN));
    }
}
