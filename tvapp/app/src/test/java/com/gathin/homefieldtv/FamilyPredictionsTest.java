package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Rect;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.FamilyPicks;
import com.gathin.broadcast.PreFacts;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.prefs.Profiles;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sync.SyncItems;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

/**
 * Family predictions on Homefield TV: a pick for the profile in use only before the kick-off, the result kept as the
 * board showed full time (the TV's word on it), the facts' line before kick-off, the leaderboard by the board once
 * nothing else is on the picture and gone after its time or as soon as anything else comes, and the menu's line.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FamilyPredictionsTest {
    private static final long KO = 1_800_000_000_000L;
    private Context c;

    @Before public void setUp() {
        c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        SyncItems.clear(c);
        Exec.inline = true;
    }

    @After public void tearDown() {
        Exec.inline = false;
    }

    private static Game game(int state) {
        Game g = new Game();
        g.id = "9001";
        g.home = "RIV";
        g.away = "HAR";
        g.homeName = "Riverside";
        g.awayName = "Harbourside";
        g.kickoff = KO;
        g.state = state;
        return g;
    }

    private void phonePick(String tag, String name, int h, int a, long at) throws Exception {
        JSONObject it = SyncItems.item(FamilyPicks.TYPE, FamilyPicks.pickKey("9001", tag),
                FamilyPicks.pick("9001", tag, name, h, a, at, KO, "Riverside", "Harbourside"), at, false, "Pixel 8");
        SyncItems.merge(c, new JSONArray().put(it));
    }

    @Test public void aPickOnlyBeforeTheKickOff() {
        Profiles.Profile me = Profiles.active(c);
        assertTrue(PicksStore.pick(c, game(Game.PRE), me, 2, 1, KO - 60_000L));
        FamilyPicks.Pick p = PicksStore.book(c).of("9001", PicksStore.tag(me));
        assertNotNull(p);
        assertEquals(2, p.h);
        assertEquals(1, p.a);
        // changed before kick-off: the newer one
        assertTrue(PicksStore.pick(c, game(Game.PRE), me, 3, 1, KO - 30_000L));
        assertEquals(3, PicksStore.book(c).of("9001", PicksStore.tag(me)).h);
        // at kick-off, or once the scores have it under way: locked
        assertFalse(PicksStore.pick(c, game(Game.PRE), me, 0, 0, KO));
        assertFalse(PicksStore.pick(c, game(Game.LIVE), me, 0, 0, KO - 10_000L));
        assertEquals(3, PicksStore.book(c).of("9001", PicksStore.tag(me)).h);
        // the menu's picker says so after kick-off, and opens before it on the profile's own pick
        BoardPicks bp = new BoardPicks(c);
        String[] why = bp.openPicker(game(Game.PRE), KO + 1, null, null);
        assertNotNull(why);
        assertEquals("Picks are locked", why[0]);
        assertNull(bp.openPicker(game(Game.PRE), KO - 5_000L, null, null));
        assertTrue(bp.panel.open);
        assertEquals(3, bp.panel.home);
        assertEquals(1, bp.panel.away);
        bp.panel.key(KeyEvent.KEYCODE_DPAD_RIGHT);
        bp.panel.key(KeyEvent.KEYCODE_DPAD_UP);
        bp.panel.key(KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("Your pick: a 3–3 draw", bp.panel.pickLine());
        bp.panel.key(KeyEvent.KEYCODE_DPAD_LEFT);
        bp.panel.key(KeyEvent.KEYCODE_DPAD_DOWN);
        bp.panel.key(KeyEvent.KEYCODE_DPAD_DOWN);
        bp.panel.key(KeyEvent.KEYCODE_DPAD_DOWN);
        bp.panel.key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(0, bp.panel.home);
        assertEquals("Your pick: Harbourside to win 3–0", bp.panel.pickLine());
        // OK keeps it (the clock now is before this made-up kick-off)
        assertTrue(FamilyPicks.open(KO, System.currentTimeMillis()));
        assertTrue(bp.panel.ok());
        assertFalse(bp.panel.open);
        assertEquals(0, PicksStore.book(c).of("9001", PicksStore.tag(me)).h);
        // switched off: the picker says how to switch it on
        PicksStore.setOn(c, false);
        assertEquals("Family predictions are off", bp.openPicker(game(Game.PRE), KO - 5_000L, null, null)[0]);
    }

    @Test public void picksFromThePhoneAndTheResultsTheTvKeeps() throws Exception {
        phonePick("@sam", "Sam", 2, 0, KO - 3_600_000L);
        // made after the kick-off on a phone with its clock wrong: never taken in
        phonePick("@ava", "Ava", 0, 2, KO + 60_000L);
        FamilyPicks.Book b = PicksStore.book(c);
        assertNotNull(b.of("9001", "@sam"));
        assertNull(b.of("9001", "@ava"));
        // last writer wins per profile and game
        phonePick("@sam", "Sam", 1, 0, KO - 1_000_000L);
        assertEquals(1, PicksStore.book(c).of("9001", "@sam").h);
        phonePick("@sam", "Sam", 4, 0, KO - 2_000_000L);
        assertEquals(1, PicksStore.book(c).of("9001", "@sam").h);
        // full time as the board showed it: kept once, the TV's word on it from then
        assertTrue(PicksStore.result(c, PicksStore.book(c), game(Game.POST), 2, 1));
        assertFalse(PicksStore.result(c, PicksStore.book(c), game(Game.POST), 2, 1));
        JSONObject other = SyncItems.item(FamilyPicks.TYPE, FamilyPicks.resultKey("9001"), FamilyPicks.result("9001", 0, 0, KO, "", ""),
                System.currentTimeMillis() + 60_000L, false, "Homefield TV (Bedroom)");
        SyncItems.merge(c, new JSONArray().put(other));
        assertEquals(2, PicksStore.book(c).results.get("9001")[0]);
        // a game nobody picked keeps no result
        Game none = game(Game.POST);
        none.id = "7777";
        assertFalse(PicksStore.result(c, PicksStore.book(c), none, 1, 0));
    }

    @Test public void theFactsLineBeforeKickOff() throws Exception {
        Game g = game(Game.PRE);
        assertEquals("Family predictions open · make yours on the phone", PicksStore.fact(c, g).text);
        phonePick("@sam", "Sam", 2, 0, KO - 3_600_000L);
        phonePick("@mum", "Mum", 1, 1, KO - 3_500_000L);
        phonePick("", "Dad", 2, 1, KO - 3_400_000L);
        PreFacts.Fact f = new BoardPicks(c).fact(g);
        assertEquals("3 family picks in · make yours on the phone", f.text);
        assertEquals(PreFacts.STAR, f.icon);
        PicksStore.setOn(c, false);
        assertNull(PicksStore.fact(c, g));
    }

    @Test public void theLeaderboardByTheBoardOneThingAtATime() throws Exception {
        phonePick("", "Dad", 2, 1, KO - 3_600_000L);
        phonePick("@sam", "Sam", 2, 0, KO - 3_500_000L);
        phonePick("@mum", "Mum", 1, 1, KO - 3_400_000L);
        BoardPicks bp = new BoardPicks(c);
        FrameLayout host = new FrameLayout(c);
        host.addView(bp.card, new FrameLayout.LayoutParams(1, 1));
        long now = KO + 7_000_000L;
        bp.fullTime(game(Game.POST), new int[]{2, 1}, now);
        shadowOf(Looper.getMainLooper()).idle();
        // the result is kept as the picture showed it
        assertEquals(1, PicksStore.book(c).results.get("9001")[1]);
        Rect board = new Rect(96, 54, 480, 154);
        // the full-time pop-up, the table, what slides out beside the board: it waits
        bp.step(now + 1_000L, true, board, 1920, 1080, null);
        assertFalse(bp.showing());
        assertTrue(bp.busy());
        bp.step(now + 2_000L, false, board, 1920, 1080, null);
        assertTrue(bp.showing());
        List<FamilyPicks.Row> rows = bp.card.rows();
        assertEquals(3, rows.size());
        assertEquals("*Dad 2–1 exact +3 3", rows.get(0).toString());
        assertEquals("Sam 2–0 result +1 1", rows.get(1).toString());
        assertEquals("Mum 1–1 no points 0", rows.get(2).toString());
        // under the board, its left edge with the board's
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bp.card.getLayoutParams();
        assertEquals(board.left, lp.leftMargin);
        assertTrue(lp.topMargin >= board.bottom);
        // up about fifteen seconds, then away; once only
        bp.step(now + 2_000L + FamilyPicks.CARD_MS - 1_000L, false, board, 1920, 1080, null);
        assertTrue(bp.showing());
        bp.step(now + 2_000L + FamilyPicks.CARD_MS, false, board, 1920, 1080, null);
        assertFalse(bp.showing());
        bp.fullTime(game(Game.POST), new int[]{2, 1}, now + 30_000L);
        bp.step(now + 40_000L, false, board, 1920, 1080, null);
        assertFalse(bp.showing());
    }

    @Test public void anythingElseComingTakesItAwayAndAStaleOneIsLetGo() throws Exception {
        phonePick("", "Dad", 2, 1, KO - 3_600_000L);
        BoardPicks bp = new BoardPicks(c);
        FrameLayout host = new FrameLayout(c);
        host.addView(bp.card, new FrameLayout.LayoutParams(1, 1));
        long now = KO + 7_000_000L;
        bp.fullTime(game(Game.POST), new int[]{0, 0}, now);
        shadowOf(Looper.getMainLooper()).idle();
        bp.step(now + 1_000L, false, new Rect(96, 900, 480, 1000), 1920, 1080, null);
        assertTrue(bp.showing());
        // a board at the foot of the picture: the card over it
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bp.card.getLayoutParams();
        assertTrue(lp.topMargin + lp.height <= 900);
        bp.step(now + 2_000L, true, new Rect(96, 900, 480, 1000), 1920, 1080, null);
        assertFalse(bp.showing());
        // never shown (the picture busy for too long): let go
        Game g2 = game(Game.POST);
        g2.id = "9002";
        SyncItems.merge(c, new JSONArray().put(SyncItems.item(FamilyPicks.TYPE, FamilyPicks.pickKey("9002", ""),
                FamilyPicks.pick("9002", "", "Dad", 1, 0, KO - 10, KO, "", ""), KO - 10, false, "Pixel")));
        bp.fullTime(g2, new int[]{1, 0}, now);
        shadowOf(Looper.getMainLooper()).idle();
        bp.step(now + BoardPicks.FRESH_MS + 1, false, null, 1920, 1080, null);
        assertFalse(bp.showing());
        assertFalse(bp.busy());
        // switched off: nothing is kept or shown at full time
        PicksStore.setOn(c, false);
        Game g3 = game(Game.POST);
        g3.id = "9003";
        bp.fullTime(g3, new int[]{1, 0}, now);
        assertFalse(bp.busy());
        assertEquals(View.GONE, bp.card.getVisibility());
    }

    @Test public void theMenuLineAndItsSwitch() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertTrue(lines[BoardMenu.M_PREDICT], lines[BoardMenu.M_PREDICT].startsWith("Family predictions:  ‹  On  ›"));
        m.predict = false;
        assertTrue(BoardMenu.menuLines(m)[BoardMenu.M_PREDICT].startsWith("Family predictions:  ‹  Off  ›"));
        assertTrue(PicksStore.on(c));
        PicksStore.setOn(c, false);
        assertFalse(c.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).getBoolean(FamilyPicks.KEY, true));
    }
}
