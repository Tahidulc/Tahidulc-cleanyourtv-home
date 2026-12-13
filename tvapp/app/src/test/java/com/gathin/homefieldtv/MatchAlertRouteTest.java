package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import com.gathin.broadcast.AlertRoute;
import com.gathin.broadcast.BoardAlert;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpChannels;
import com.gathin.homefieldtv.sports.BoardClock;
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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which app shows a match alert (AlertRoute): while Homefield TV plays a channel with its scoreboard on, a game matched to
 * the channel or not, it claims every alert from the launcher (a lease, renewed), takes each one handed over and shows it
 * itself (out of the board, or up on the screen with no board to come out of), so the launcher shows none; the board
 * switched off or the live screen gone lets the claim go at once (the launcher's notifications again), and one never
 * renewed runs out by itself. Invented channels (MadeUpChannels) and invented matches.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class MatchAlertRouteTest {
    private ActivityController<TvActivity> tv;
    private Context app;
    private List<Channel> ch;
    /** The claims sent to the launcher, as {claim_ms, when (elapsedRealtime)}. */
    private final List<long[]> sent = new ArrayList<>();

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        clear();
        AlertSwitches.reset();
        AlertSwitches.launcher = (c, q) -> null;
        LogoHere.launcher = (c, q) -> null;
        BoardInbox.resetClaim();
        sent.clear();
        BoardInbox.launcher = (c, q) -> sent.add(new long[]{q.getLong(AlertRoute.CLAIM_MS, -1), SystemClock.elapsedRealtime()});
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
        AlertSwitches.reset();
        BoardInbox.resetClaim();
        BoardInbox.launcher = (c, q) -> { };
        tv = null;
        Exec.inline = false;
    }

    private void clear() {
        for (String p : new String[]{"scoreboard", "remote", "in_step", "sync_store", "logo_extras"}) {
            app.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1200));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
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

    private void overAMatch(BoardLayer b, int i, String id) {
        InStep.setDelay(app, ch.get(i).key, 0);
        long now = System.currentTimeMillis();
        b.found(BoardLikeTiviMateTest.match(id), Collections.singletonList(
                new BoardClock.Reading(now - 3_000L, 1, 0, com.gathin.homefieldtv.sports.Game.LIVE, false, 67 * 60, "68'")));
        idle();
        assertEquals(View.VISIBLE, b.bug.getVisibility());
    }

    private long lastClaim() {
        assertFalse("a claim was sent to the launcher", sent.isEmpty());
        return sent.get(sent.size() - 1)[0];
    }

    private static boolean taken(Bundle answer) {
        return answer.getBoolean(BoardAlert.TAKEN);
    }

    @Test public void boardOnOverAMatchClaimsAndShowsOwnAndOtherGamesOnce() {
        LiveScreen live = plainPlayback(2);
        BoardLayer b = board(live);
        overAMatch(b, 2, "rt-own");
        assertTrue(BoardInbox.claimed());
        assertEquals("claimed for the lease's length", AlertRoute.LEASE_MS, lastClaim());
        // The board's own game's goal: taken (no launcher card) and said by the board alone: nothing out beside it as well.
        Bundle own = BoardInbox.offer(BoardLikeTiviMateTest.otherGoal("rt-own", "2–0", "Own Scorer 70'"));
        assertTrue(taken(own));
        idle();
        assertTrue(b.queued().isEmpty());
        assertFalse(b.drop.isOut());
        // Another game's goal: taken and out of the board.
        assertTrue(taken(BoardInbox.offer(BoardLikeTiviMateTest.otherGoal("rt-other", "1–1", "Other Scorer 55'"))));
        idle();
        assertTrue(b.drop.isOut());
        assertEquals("Other Scorer 55'", b.drop.showing().line);
        assertFalse(b.drop.showing().own);
        // The same goal handed over again: said once.
        BoardInbox.offer(BoardLikeTiviMateTest.otherGoal("rt-other", "1–1", "Other Scorer 55'"));
        idle();
        assertTrue(b.queued().isEmpty());
        // Renewed every few seconds while it holds, never more often.
        int before = sent.size();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AlertRoute.LEASE_MS * 2));
        assertTrue("renewed", sent.size() > before);
        for (int i = 1; i < sent.size(); i++) {
            if (sent.get(i)[0] > 0 && sent.get(i - 1)[0] > 0) {
                assertTrue(sent.get(i)[1] - sent.get(i - 1)[1] >= AlertRoute.RENEW_MS);
            }
        }
    }

    @Test public void noGameOnTheChannelStillClaimedAndPoppedUpOnTheScreen() {
        LiveScreen live = plainPlayback(3);
        BoardLayer b = board(live);
        // No game found for this channel: no board up, but the alerts are the board's all the same.
        assertTrue(BoardInbox.claimed());
        assertEquals(AlertRoute.LEASE_MS, lastClaim());
        Bundle answer = BoardInbox.offer(BoardLikeTiviMateTest.otherGoal("rt-elsewhere", "0–1", "Away Scorer 12'"));
        assertTrue(taken(answer));
        assertEquals("claimed by the scoreboard: another game's", answer.getString(BoardAlert.WHY));
        idle();
        assertTrue("shown here, not lost", b.drop.isOut());
        assertTrue("up on the screen: no board to come out of", b.drop.detached());
        // Half time of another game too.
        assertTrue(taken(BoardInbox.offer(BoardLikeTiviMateTest.alert("rt-ht", "ht", "HALF TIME", "Eastgate 1–0 Westbury"))));
    }

    @Test public void boardOffLetsTheClaimGoAtOnce() {
        LiveScreen live = plainPlayback(2);
        BoardLayer b = board(live);
        overAMatch(b, 2, "rt-own");
        assertTrue(BoardInbox.claimed());
        b.boardShown(false);
        idle();
        assertFalse(BoardInbox.claimed());
        assertEquals("let go: the launcher's notifications at once", 0L, lastClaim());
        assertFalse("the launcher's card", taken(BoardInbox.offer(BoardLikeTiviMateTest.otherGoal("rt-x", "1–1", "Off 52'"))));
        b.boardShown(true);
        idle();
        assertTrue(BoardInbox.claimed());
        assertEquals(AlertRoute.LEASE_MS, lastClaim());
    }

    @Test public void theLiveScreenGoneLetsItGoAndNoRenewalLetsItRunOut() {
        TvActivity a = tv.get();
        LiveScreen live = plainPlayback(2);
        overAMatch(board(live), 2, "rt-own");
        assertTrue(BoardInbox.claimed());
        long claimedAt = sent.get(sent.size() - 1)[1];
        a.push(new SettingsScreen(a));
        idle();
        assertFalse(BoardInbox.claimed());
        assertEquals(0L, lastClaim());
        assertFalse(taken(BoardInbox.offer(BoardLikeTiviMateTest.otherGoal("rt-y", "1–1", "Away 55'"))));
        // Had the app died instead (no release sent): the last lease runs out on the launcher's side by itself.
        long until = AlertRoute.until(claimedAt, AlertRoute.LEASE_MS);
        assertFalse(AlertRoute.held(until, claimedAt + AlertRoute.LEASE_MS));
        int quiet = sent.size();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AlertRoute.LEASE_MS * 2));
        assertEquals("nothing renewed once it stopped", quiet, sent.size());
    }

    @Test public void aMenuOverThePictureHandsBackToTheLauncher() {
        TvActivity a = tv.get();
        LiveScreen live = plainPlayback(2);
        overAMatch(board(live), 2, "rt-own");
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(BoardInbox.claimed());
        assertEquals(0L, lastClaim());
        press(a, KeyEvent.KEYCODE_BACK);
        assertTrue(BoardInbox.claimed());
    }
}
