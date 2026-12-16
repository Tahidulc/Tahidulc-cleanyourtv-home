package com.gathin.homefieldtv;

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

import com.gathin.broadcast.PopUps;
import com.gathin.broadcast.SideStats;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.Game;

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

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The stats beside the scoreboard follow the notifications: with Notifications popping up on screen they come out where
 * the pop-ups go for the board where it is (above a board at the bottom, and every other place), in the safe area and
 * clear of the board, at their own size; popping out of the board, beside it as before; never out with a notification
 * (they wait for it, and fold away for one). And the quick line after a card or a substitution: real figures only, once,
 * at most every two minutes, under its own switch. Made-up clubs (Whitebrook v Riverside).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class StatsFollowPopUpsTest {
    private static final int SW = 1920, SH = 1080;
    private ActivityController<TvActivity> tv;
    private Context app;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle(400);
        BoardPrefs.setLogoOn(app, false);
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = null;
        Exec.inline = false;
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
        g.homeScore = 1;
        g.kickoff = System.currentTimeMillis() - 70 * 60_000L;
        return g;
    }

    private BoardLayer layer(BoardBug.Style st, boolean top) {
        return layer(st, top, !top);
    }

    private BoardLayer layer(BoardBug.Style st, boolean top, boolean right) {
        BoardPrefs.setStyle(app, st);
        BoardPrefs.Place p = BoardPrefs.Place.standard();
        // at the bottom (on the right, as the family has it)
        if (!top) p.by = 1f - 0.045f - p.bh;
        if (right) p.bx = 0.66f;
        BoardPrefs.setPlace(app, "preview", p);
        BoardLayer l = new BoardLayer(tv.get());
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
        l.bug.style(st);
        long now = System.currentTimeMillis();
        l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")), now, 0, null, false, false);
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
        return l;
    }

    private static List<String[]> pages() {
        return Arrays.asList(new String[]{"Possession", "61%", "39%", "bar"}, new String[]{"Expected goals", "1.84", "0.42", "bar"},
                new String[]{"xG story", "Whitebrook's xG 1.8 · 1 goal — about right", "", "one"});
    }

    private static void inSafeArea(String what, Rect at) {
        int mx = Math.round(SW * PopUps.SAFE), my = Math.round(SH * PopUps.SAFE);
        assertTrue(what + " " + at, at.left >= mx - 1 && at.right <= SW - mx + 1 && at.top >= my - 1 && at.bottom <= SH - my + 1);
    }

    // ---- where they come out -------------------------------------------------------------------------------------------

    @Test public void withPopUpsOnScreenTheyComeOutAboveABoardAtTheBottom() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        BoardPrefs.setNotifyPlace(app, false, PopUps.ABOVE);
        for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.SKY_STACK, BoardBug.Style.TEAM_CAPSULE}) {
            BoardLayer l = layer(st, false);
            assertFalse(st + ": the board at the bottom", l.boardAtTop());
            // their own size: as high as they are beside the board
            BoardPrefs.setNotifyMode(app, PopUps.OUT);
            l.previewStats(pages(), 0, 1f);
            int besideH = l.statsAt().height();
            BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
            for (int i = 0; i < pages().size(); i++) {
                l.previewStats(pages(), i, 1f);
                Rect at = l.statsAt(), board = l.boardBox();
                String what = st + " page " + i;
                assertTrue(what + ": a pop-up of its own", l.statsRun.view.detached());
                assertFalse(what + ": clear of the board " + at + " " + board, Rect.intersects(at, board));
                assertTrue(what + ": just above the board " + at + " " + board, at.bottom <= board.top && board.top - at.bottom <= PopUps.gap(at.height(), SH) + 1);
                // on the board's own side of the screen (its right), where a notification of its size goes
                assertTrue(what + ": on the board's side " + at + " " + board, at.centerX() > SW / 2);
                int[] want = PopUps.at(PopUps.ABOVE, SW, SH, board.left, board.top, board.width(), board.height(), at.width(), at.height());
                assertEquals(what, want[0], at.left);
                assertEquals(what, want[1], at.top);
                assertEquals(what + ": its own size", besideH, at.height());
                inSafeArea(what, at);
                // unfolding from the screen's side it is on, as the pop-ups do
                assertTrue(what, l.statsRun.view.unfoldsFromRight());
            }
        }
    }

    @Test public void everyPlaceTheFamilyPicksStaysInTheSafeAreaClearOfTheBoard() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        for (boolean top : new boolean[]{true, false}) {
            for (String place : PopUps.places(top)) {
                BoardPrefs.setNotifyPlace(app, top, place);
                BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, top);
                l.previewStats(pages(), 2, 1f);
                Rect at = l.statsAt(), board = l.boardBox();
                String what = (top ? "top " : "bottom ") + place;
                assertTrue(what, l.statsRun.view.detached());
                assertFalse(what + " " + at + " " + board, Rect.intersects(at, board));
                inSafeArea(what, at);
                // exactly where a notification of that size would go
                int[] want = PopUps.at(place, SW, SH, board.left, board.top, board.width(), board.height(), at.width(), at.height());
                assertEquals(what, want[0], at.left);
                assertEquals(what, want[1], at.top);
            }
        }
        // the top-centre banner over a board at the bottom: at the top of the safe area, in the middle
        BoardPrefs.setNotifyPlace(app, false, PopUps.BANNER);
        BoardLayer l = layer(BoardBug.Style.SKY_STACK, false);
        l.previewStats(pages(), 0, 1f);
        Rect at = l.statsAt();
        assertEquals(Math.round(SH * PopUps.SAFE), at.top);
        assertEquals(SW / 2f, at.exactCenterX(), 1f);
    }

    @Test public void poppingOutOfTheBoardTheyStayBesideItAsBefore() {
        BoardPrefs.setNotifyMode(app, PopUps.OUT);
        BoardPrefs.setNotifyPlace(app, false, PopUps.ABOVE);
        for (boolean top : new boolean[]{true, false}) {
            BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, top, false);
            l.previewStats(pages(), 0, 1f);
            Rect at = l.statsAt(), board = l.boardBox();
            assertFalse(l.statsRun.view.detached());
            // in line with the board, beside it
            assertTrue(at + " " + board, at.top < board.bottom && at.bottom > board.top);
            assertTrue(at + " " + board, at.left >= board.right - l.dropTuck() - 2 || at.right <= board.left + l.dropTuck() + 2);
        }
    }

    // ---- never with a notification -------------------------------------------------------------------------------------

    @Test public void aNotificationFoldsThemAwayFirstAndTheyWaitWhileOneIsUp() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        BoardPrefs.setNotifyPlace(app, false, PopUps.ABOVE);
        BoardLayer l = layer(BoardBug.Style.SKY_STACK, false);
        l.previewStats(pages(), 0, 1f);
        assertTrue(l.statsRun.view.isOut());
        // a card comes: the stats fold back to their edge first, then it pops up in the same place
        l.drop(l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"71'", "Yellow Card", "Marco Okafor", "away", "k9", "0"}));
        for (int t = 0; t < 40; t++) {
            idle(25);
            assertFalse("never both out " + t, l.drop.isOut() && l.statsRun.view.isOut());
        }
        assertFalse(l.statsRun.view.isOut());
        assertTrue(l.drop.isOut());
        assertTrue(l.drop.detached());
        // while it is up, a stats page waits (the pop-up on screen counts as out)
        Map<String, String[]> by = new HashMap<>();
        by.put("Possession", new String[]{"Possession", "55%", "45%", "bar"});
        by.put("Fouls", new String[]{"Fouls", "9", "12", "bar"});
        l.statsRun.readNow(by);
        BoardDrop.Drop card = l.drop.showing();
        card.nth = 3;
        l.statsRun.after(card, System.currentTimeMillis());
        l.statsRun.tick(System.currentTimeMillis());
        assertFalse(l.statsRun.view.isOut());
        assertTrue(l.drop.isOut());
    }

    // ---- the quick line after a card or a substitution -----------------------------------------------------------------

    @Test public void theQuickLineSaysRealFiguresOnlyAndNothingWithoutThem() {
        Game g = game();
        Map<String, String[]> by = new HashMap<>();
        by.put("Fouls", new String[]{"Fouls", "9", "12", "bar"});
        assertArrayEquals(new String[]{"Riverside", "3rd booking · 12 fouls", "", "one"}, BoardStatsRun.quickLine(g, false, true, 2, 3, by));
        assertArrayEquals(new String[]{"Whitebrook", "1st red card · 9 fouls", "", "one"}, BoardStatsRun.quickLine(g, true, true, 1, 1, by));
        // what is known alone
        assertArrayEquals(new String[]{"Riverside", "2nd booking", "", "one"}, BoardStatsRun.quickLine(g, false, true, 2, 2, null));
        assertArrayEquals(new String[]{"Riverside", "12 fouls", "", "one"}, BoardStatsRun.quickLine(g, false, true, 2, 0, by));
        assertArrayEquals(new String[]{"Whitebrook", "2 of 5 subs used", "", "one"}, BoardStatsRun.quickLine(g, false, false, 1, 2, by));
        g.period = 3;
        assertArrayEquals(new String[]{"Whitebrook", "6 subs used", "", "one"}, BoardStatsRun.quickLine(g, false, false, 1, 6, by));
        // nothing known: nothing
        assertNull(BoardStatsRun.quickLine(g, false, true, 2, 0, null));
        assertNull(BoardStatsRun.quickLine(g, false, true, 2, 0, new HashMap<>()));
        assertNull(BoardStatsRun.quickLine(g, false, false, 1, 0, by));
        // the count from the summary's events, up to the card itself (never one after it)
        List<String[]> events = Arrays.asList(new String[]{"12'", "Yellow Card", "A. One", "away", "e1", ""},
                new String[]{"30'", "Yellow Card", "B. Two", "home", "e2", ""}, new String[]{"55'", "Substitution", "C. On", "away", "e3", "C. Off"},
                new String[]{"61'", "Yellow Card", "D. Three", "away", "e4", ""}, new String[]{"80'", "Yellow Card", "E. Four", "away", "e5", ""});
        assertEquals(2, SideStats.countUpTo(events, 3, 3, "away", 1, "yellow card"));
        assertEquals(1, SideStats.countUpTo(events, 2, 3, "away", 1, "substitution"));
        assertEquals(0, SideStats.countUpTo(events, 9, 3, "away", 1, "yellow card"));
    }

    @Test public void theQuickLineComesOnceAfterItsPopUpAtMostEveryTwoMinutesUnderItsSwitch() {
        long now = System.currentTimeMillis();
        BoardStatsBesideTest.Board b = new BoardStatsBesideTest.Board();
        b.game = game();
        b.picture.now = now;
        BoardStatsRun r = new BoardStatsRun(app, b);
        r.readsOn = false;
        b.view = r.view;
        Map<String, String[]> by = new HashMap<>();
        by.put("Fouls", new String[]{"Fouls", "9", "12", "bar"});
        r.readNow(by);
        BoardDrop.Drop card = new BoardDrop.Drop();
        card.chip = "YELLOW CARD";
        card.own = true;
        card.gameId = b.game.id;
        card.side = 2;
        card.nth = 3;
        assertTrue(BoardPrefs.afterOn(app));
        r.after(card, now);
        // a notification still up, or the goal's pop-up: it waits
        b.busy = true;
        r.tick(now + 1_000L);
        b.busy = false;
        b.page = true;
        r.tick(now + 2_000L);
        assertTrue(b.out.isEmpty());
        b.page = false;
        r.tick(now + 3_000L);
        assertEquals(1, b.out.size());
        assertArrayEquals(new String[]{"Riverside", "3rd booking · 12 fouls", "", "one"}, b.out.get(0).get(0));
        assertEquals(1, r.quicksShown);
        // a quick pop-up for the pop-up sound (Mixed: the swish), where the stats are detailed ones (Rush)
        assertEquals(1, b.quick);
        assertFalse(r.view.detailed());
        // once only
        r.view.gone();
        r.tick(now + 4_000L);
        assertEquals(1, b.out.size());
        // another within two minutes: none
        BoardDrop.Drop sub = new BoardDrop.Drop();
        sub.chip = "SUBSTITUTION";
        sub.own = true;
        sub.gameId = b.game.id;
        sub.side = 1;
        sub.nth = 2;
        r.after(sub, now + 60_000L);
        r.tick(now + 61_000L);
        assertEquals(1, b.out.size());
        // two minutes on: it comes
        r.after(sub, now + 3_000L + SideStats.QUICK_EVERY_MS);
        r.tick(now + 4_000L + SideStats.QUICK_EVERY_MS);
        assertEquals(2, b.out.size());
        assertArrayEquals(new String[]{"Whitebrook", "2 of 5 subs used", "", "one"}, b.out.get(1).get(0));
        r.view.gone();
        // one waiting too long is let go
        long later = now + 10 * 60_000L;
        r.after(card, later);
        b.busy = true;
        r.tick(later + 1_000L);
        b.busy = false;
        r.tick(later + SideStats.QUICK_WAIT_MS + 2_000L);
        assertEquals(2, b.out.size());
        // its switch off, or the stats off: none; another game's card: none
        BoardPrefs.setStatOn(app, SideStats.AFTER, false);
        later += 5 * 60_000L;
        r.after(card, later);
        r.tick(later + 1_000L);
        BoardPrefs.setStatOn(app, SideStats.AFTER, true);
        BoardPrefs.setStatsOn(app, false);
        later += 5 * 60_000L;
        r.after(card, later);
        r.tick(later + 1_000L);
        BoardPrefs.setStatsOn(app, true);
        card.gameId = "another";
        later += 5 * 60_000L;
        r.after(card, later);
        r.tick(later + 1_000L);
        assertEquals(2, b.out.size());
        // the menu lists its switch
        boolean listed = false;
        for (String[] grp : SideStats.GROUPS) listed |= SideStats.AFTER.equals(grp[0]) && "After cards and subs".equals(grp[1]);
        assertTrue(listed);
    }
}
