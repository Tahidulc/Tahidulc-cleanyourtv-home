package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.PreFacts;
import com.gathin.broadcast.PreKick;
import com.gathin.homefieldtv.sports.Game;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * Before kick-off on Homefield TV's board: the countdown dressed onto its look as the picture goes (its clock's words
 * alone changing), the choice of what it shows, the facts' strip under the board and its LINE-UPS IN tab only once the
 * line-ups are known, OK on it opening them, and the menu's "Before kick-off" line.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BoardPreKickTest {
    private static final long KO = 1_800_000_000_000L;
    private Context c;

    @Before public void setUp() {
        c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "9001";
        g.home = "RIV";
        g.away = "HAR";
        g.homeName = "Riverside";
        g.awayName = "Harbourside";
        g.homeId = "101";
        g.awayId = "202";
        g.venue = "Riverside Park";
        g.kickoff = KO;
        g.state = Game.PRE;
        return g;
    }

    private static List<PreFacts.Fact> facts() {
        List<PreFacts.Fact> f = new ArrayList<>();
        f.add(new PreFacts.Fact("venue", PreFacts.PIN, "Riverside Park · KO 20:00"));
        f.add(new PreFacts.Fact("h2h", PreFacts.H2H, "Last 5 meetings: RIV 2 · 1 draw · HAR 2"));
        return f;
    }

    @Test public void theCountdownOnTheBoardsClock() {
        BoardPreKick pk = new BoardPreKick(c);
        Game g = game();
        BoardBug.Look before = BoardLayer.preLook(g);
        BoardBug.Look l = pk.dress(g, before, PreKick.FACTS, KO - 754_000L, KO - 754_000L, false, false);
        assertEquals("12:34", l.clock);
        assertEquals("v", l.score);
        assertTrue(l.preOn);
        assertEquals(PreKick.IN, l.pre);
        // a second on: only its clock's words differ
        BoardBug.Look next = pk.dress(g, BoardLayer.preLook(g), PreKick.FACTS, KO - 753_000L, KO - 753_000L, false, false);
        assertEquals("12:33", next.clock);
        next.clock = l.clock;
        assertEquals(l, next);
    }

    @Test public void followsThePicturesDelay() {
        BoardPreKick pk = new BoardPreKick(c);
        Game g = game();
        // the scores have kicked off; the picture 30 s behind them is still 10 s short of it
        BoardBug.Look l = pk.dress(g, BoardLayer.preLook(g), PreKick.FACTS, KO + 20_000L, KO - 10_000L, false, true);
        assertEquals("0:10", l.clock);
        l = pk.dress(g, BoardLayer.preLook(g), PreKick.FACTS, KO + 40_000L, KO + 10_000L, false, true);
        assertEquals(PreKick.KICK, l.clock);
        assertTrue(l.preFrom > 0);
    }

    @Test public void kickOffTimeAsBeforeWhenChosen() {
        BoardPreKick pk = new BoardPreKick(c);
        Game g = game();
        BoardBug.Look l = BoardLayer.preLook(g);
        assertSame(l, pk.dress(g, l, PreKick.TIME, KO - 600_000L, KO - 600_000L, false, false));
        assertFalse(l.preOn);
        assertFalse(pk.shown().on());
        assertTrue(pk.dress(g, BoardLayer.preLook(g), PreKick.COUNTDOWN, KO - 600_000L, KO - 600_000L, false, false).preOn);
    }

    @Test public void theChoiceIsKeptAndSynced() {
        assertEquals(PreKick.FACTS, BoardPrefs.preKick(c));
        BoardPrefs.setPreKick(c, PreKick.COUNTDOWN);
        assertEquals(PreKick.COUNTDOWN, BoardPrefs.preKick(c));
        assertEquals(PreKick.COUNTDOWN, c.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).getString(PreKick.KEY, null));
    }

    @Test public void theMenuLine() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertEquals(BoardMenu.M_LINEUPS + 1, BoardMenu.M_PREKICK);
        assertTrue(lines[BoardMenu.M_PREKICK], lines[BoardMenu.M_PREKICK].startsWith("Before kick-off:  ‹  Countdown + facts  ›"));
        m.preKick = PreKick.TIME;
        assertTrue(BoardMenu.menuLines(m)[BoardMenu.M_PREKICK].startsWith("Before kick-off:  ‹  Kick-off time  ›"));
    }

    @Test public void theLineUpsTabOnlyOnceTheyAreKnownAndOkOpensThem() {
        BoardPreKick pk = new BoardPreKick(c);
        FrameLayout host = new FrameLayout(c);
        host.addView(pk.strip, new FrameLayout.LayoutParams(1, 1));
        BoardBug bug = new BoardBug(c);
        Game g = game();
        Rect board = new Rect(1500, 900, 1860, 980);
        pk.dress(g, BoardLayer.preLook(g), PreKick.FACTS, KO - 600_000L, KO - 600_000L, false, false);
        pk.factsNow(facts(), false);
        pk.place(bug, board, 80, 1920, 1080, true, PreKick.FACTS, KO - 600_000L);
        assertEquals(View.VISIBLE, pk.strip.getVisibility());
        assertFalse(pk.strip.tabShown());
        int[] opened = {0};
        assertFalse(pk.ok(() -> opened[0]++));
        assertEquals(0, opened[0]);
        // the line-ups announced: the tab, and OK opens them
        pk.factsNow(facts(), true);
        pk.place(bug, board, 80, 1920, 1080, true, PreKick.FACTS, KO - 590_000L);
        assertTrue(pk.strip.tabShown());
        assertTrue(pk.ok(() -> opened[0]++));
        assertEquals(1, opened[0]);
        // Countdown only: no facts, no tab
        pk.place(bug, board, 80, 1920, 1080, true, PreKick.COUNTDOWN, KO - 580_000L);
        assertFalse(pk.strip.tabShown());
        assertNull(pk.strip.factNow());
        // under the board, tucked a little under its foot
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) pk.strip.getLayoutParams();
        assertTrue(lp.topMargin < board.bottom && lp.topMargin + lp.height > board.bottom);
        // the board away: the strip with it
        pk.place(bug, board, 80, 1920, 1080, false, PreKick.FACTS, KO - 570_000L);
        assertFalse(pk.strip.tabShown());
        assertFalse(pk.ok(() -> opened[0]++));
        assertEquals(1, opened[0]);
    }

    @Test public void theFactsTurnInOrder() {
        BoardPreKick pk = new BoardPreKick(c);
        FrameLayout host = new FrameLayout(c);
        host.addView(pk.strip, new FrameLayout.LayoutParams(1, 1));
        pk.factsNow(facts(), false);
        assertEquals("venue", pk.strip.factNow().key);
        pk.strip.turnNow(false);
        assertEquals("h2h", pk.strip.factNow().key);
        pk.strip.turnNow(false);
        assertEquals("venue", pk.strip.factNow().key);
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void bigEnoughToReadFromTheSofa() {
        BoardPreKick pk = new BoardPreKick(c);
        FrameLayout host = new FrameLayout(c);
        host.addView(pk.strip, new FrameLayout.LayoutParams(1, 1));
        BoardBug bug = new BoardBug(c);
        Game g = game();
        // the board's default size at 1080p (0.045 of the screen), at the top left
        int boardH = 49;
        Rect board = new Rect(96, 54, 456, 54 + boardH);
        pk.dress(g, BoardLayer.preLook(g), PreKick.FACTS, KO - 600_000L, KO - 600_000L, false, false);
        pk.factsNow(facts(), true);
        pk.place(bug, board, boardH, 1920, 1080, true, PreKick.FACTS, KO - 600_000L);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) pk.strip.getLayoutParams();
        // a half bigger than it was (its line half the board, words 0.44 of it): its line and its words
        int u = Math.round(boardH * BoardPreKick.TALL);
        assertTrue(u >= Math.round(1.5f * 0.5f * boardH));
        assertTrue(pk.strip.textSizeNow() >= 1.5f * 0.5f * 0.44f * boardH - 0.01f);
        assertTrue(lp.height >= u);
        // at most 45% of the screen wide, still tucked under the board
        assertTrue(lp.width <= Math.round(1920 * com.gathin.broadcast.PreStrip.MOST_W));
        assertTrue(lp.topMargin < board.bottom && lp.topMargin + lp.height > board.bottom);
        // a long fact: two lines, as wide as it may be, its words the same size
        List<PreFacts.Fact> f = facts();
        f.add(new PreFacts.Fact("streak", PreFacts.STREAK, "Harbourside have scored in each of their last 9 · 4 clean sheets in a row · unbeaten in 11"));
        pk.factsNow(f, true);
        pk.place(bug, board, boardH, 1920, 1080, true, PreKick.FACTS, KO - 590_000L);
        lp = (FrameLayout.LayoutParams) pk.strip.getLayoutParams();
        assertEquals(Math.round(u * com.gathin.broadcast.PreStrip.TWO), lp.height);
        assertEquals(Math.round(1920 * com.gathin.broadcast.PreStrip.MOST_W), lp.width);
        pk.strip.measure(View.MeasureSpec.makeMeasureSpec(lp.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(lp.height, View.MeasureSpec.EXACTLY));
        pk.strip.layout(lp.leftMargin, lp.topMargin, lp.leftMargin + lp.width, lp.topMargin + lp.height);
        assertEquals(com.gathin.broadcast.PreStrip.textSize(u), pk.strip.textSizeNow(), 0.01f);
        assertEquals(2, pk.strip.linesOf(2).length);
        assertEquals(1, pk.strip.linesOf(0).length);
    }

    @Test public void atMostSevenDotsTheLitOneInStep() {
        assertEquals(2, com.gathin.broadcast.PreStrip.dotOf(2, 5));
        assertEquals(0, com.gathin.broadcast.PreStrip.dotOf(0, 13));
        assertEquals(6, com.gathin.broadcast.PreStrip.dotOf(12, 13));
        assertEquals(3, com.gathin.broadcast.PreStrip.dotOf(6, 13));
    }
}
