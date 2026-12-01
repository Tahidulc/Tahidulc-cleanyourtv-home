package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * The scoreboard and logo menu's size lines (as the launcher's Move and resize had them: size, height, width, position, for
 * the board and for the logo's cover, and a Reset size), first in the menu: stepping changes the board's measured size, Reset
 * restores the defaults, the values persist per channel (and for the channels with none of their own), on every look.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BoardResizeMenuTest {
    private Context c;

    @Before public void setUp() {
        c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    /** The board's place on a 1920 x 1080 screen for these places: {x, y, width, height}; its words 4 heights wide (Tiles 3.6). */
    private static int[] board(BoardPrefs.Place p, float tall) {
        return BoardLayer.placeOf(p, 1920, 1080, tall, bh -> Math.round(bh * 4f / tall));
    }

    @Test public void theSizeLinesAreFirstInTheMenu() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertEquals(0, BoardMenu.M_SIZE);
        assertTrue(lines[0], lines[BoardMenu.M_SIZE].startsWith("Scoreboard size:  ‹  100%  ›"));
        assertTrue(lines[1], lines[BoardMenu.M_HEIGHT].startsWith("Scoreboard height:  ‹  100%  ›"));
        assertTrue(lines[2], lines[BoardMenu.M_WIDTH].startsWith("Scoreboard width:  ‹  100%  ›"));
        assertTrue(lines[3], lines[BoardMenu.M_MOVE].startsWith("Scoreboard position"));
        assertTrue(lines[4], lines[BoardMenu.M_LOGO_SIZE].startsWith("Logo's size:  ‹  100%  ›"));
        assertTrue(lines[5], lines[BoardMenu.M_LOGO_HEIGHT].startsWith("Logo's height"));
        assertTrue(lines[6], lines[BoardMenu.M_LOGO_WIDTH].startsWith("Logo's width"));
        assertTrue(lines[7], lines[BoardMenu.M_MOVE_LOGO].startsWith("Logo's position"));
        assertTrue(lines[8], lines[BoardMenu.M_RESET_SIZE].startsWith("Reset size:  ‹  This channel  ›"));
        // above the switches and the pickers
        assertEquals(BoardMenu.M_RESET_SIZE + 1, BoardMenu.M_HAND);
        assertEquals(BoardMenu.M_HAND + 1, BoardMenu.M_BOARD);
        assertTrue(lines[BoardMenu.M_HAND].startsWith("Scoreboard and logo, by hand:  ‹  Off  ›"));
        assertTrue(lines[BoardMenu.M_BOARD].startsWith("Scoreboard:"));
        assertTrue(lines[BoardMenu.M_LOOK].startsWith("Scoreboard look:"));
        assertTrue(lines[BoardMenu.M_LOGO_LOOK].startsWith("Logo's look:"));
        assertTrue(BoardMenu.sizeLine(BoardMenu.M_SIZE) && BoardMenu.sizeLine(BoardMenu.M_RESET_SIZE) && !BoardMenu.sizeLine(BoardMenu.M_BOARD));
        // the lines say what the places hold
        m.boardSize = 116;
        m.boardHeight = 108;
        m.boardWidth = 125;
        m.logoSize = 93;
        m.every = true;
        lines = BoardMenu.menuLines(m);
        assertTrue(lines[0].startsWith("Scoreboard size:  ‹  116%  ›"));
        assertTrue(lines[1].startsWith("Scoreboard height:  ‹  108%  ›"));
        assertTrue(lines[2].startsWith("Scoreboard width:  ‹  125%  ›"));
        assertTrue(lines[4].startsWith("Logo's size:  ‹  93%  ›"));
        assertTrue(lines[8].startsWith("Reset size:  ‹  Every channel  ›"));
    }

    @Test public void steppingSizeHeightAndWidthChangesTheMeasuredBoard() {
        for (BoardBug.Style st : BoardPrefs.looks()) {
            BoardBug b = new BoardBug(c);
            b.style(st);
            float tall = b.tall();
            BoardPrefs.Place p = BoardPrefs.Place.standard();
            int[] was = board(p, tall);
            float aspect = 3f;
            // size: the whole board, both ways
            p.sizeBoard(BoardLayer.SIZE_STEP, aspect);
            int[] big = board(p, tall);
            assertTrue(st + " size taller", big[3] > was[3]);
            assertTrue(st + " size wider", big[2] > was[2]);
            assertEquals(st + " in proportion", was[2] / (float) was[3], big[2] / (float) big[3], 0.05f);
            // height alone: taller, its width as it was (within a pixel or two)
            p = BoardPrefs.Place.standard();
            p.heightBoard(BoardLayer.SIZE_STEP, aspect);
            int[] tallB = board(p, tall);
            assertTrue(st + " height", tallB[3] > was[3]);
            assertEquals(st + " height keeps the width", was[2], tallB[2], Math.max(2, was[2] * 0.02f));
            // width alone: wider, its height as it was
            p = BoardPrefs.Place.standard();
            p.widthBoard(BoardLayer.SIZE_STEP, aspect);
            int[] wide = board(p, tall);
            assertTrue(st + " width", wide[2] > was[2]);
            assertEquals(st + " width keeps the height", was[3], wide[3]);
            // narrower, and shorter, too
            p = BoardPrefs.Place.standard();
            p.widthBoard(1f / BoardLayer.SIZE_STEP, aspect);
            assertTrue(st + " narrower", board(p, tall)[2] < was[2]);
            p.heightBoard(1f / BoardLayer.SIZE_STEP, aspect);
            assertTrue(st + " shorter", board(p, tall)[3] < was[3]);
        }
    }

    @Test public void theLogosSizeHeightAndWidthStepToo() {
        BoardPrefs.Place p = BoardPrefs.Place.standard(), s = BoardPrefs.Place.standard();
        p.sizeLogo(BoardLayer.SIZE_STEP);
        assertTrue(p.lw > s.lw && p.lh > s.lh);
        p = BoardPrefs.Place.standard();
        p.heightLogo(BoardLayer.SIZE_STEP);
        assertTrue(p.lh > s.lh);
        assertEquals(s.lw, p.lw, 1e-6f);
        p = BoardPrefs.Place.standard();
        p.widthLogo(BoardLayer.SIZE_STEP);
        assertTrue(p.lw > s.lw);
        assertEquals(s.lh, p.lh, 1e-6f);
        // within its limits
        for (int i = 0; i < 60; i++) p.widthLogo(BoardLayer.SIZE_STEP);
        assertEquals(BoardPrefs.Place.MAX_W, p.lw, 1e-6f);
    }

    @Test public void theStretchStaysInItsLimitsAndTheBoardOnTheScreen() {
        BoardPrefs.Place p = BoardPrefs.Place.standard();
        for (int i = 0; i < 60; i++) p.widthBoard(BoardLayer.SIZE_STEP, 3f);
        assertEquals(BoardPrefs.Place.MAX_WW, p.ww, 1e-6f);
        for (int i = 0; i < 120; i++) p.widthBoard(1f / BoardLayer.SIZE_STEP, 3f);
        assertEquals(BoardPrefs.Place.MIN_WW, p.ww, 1e-6f);
        int[] at = board(p, 1.14f);
        assertTrue(at[0] >= 0 && at[0] + at[2] <= 1920 && at[1] >= 0 && at[1] + at[3] <= 1080);
    }

    @Test public void resetSizeRestoresTheDefaultsAndKeepsThePlaces() {
        BoardPrefs.Place p = BoardPrefs.Place.standard(), s = BoardPrefs.Place.standard();
        p.moveBoard(0.2f, 0.1f, 3f);
        p.moveLogo(-0.1f, 0.2f);
        p.sizeBoard(BoardLayer.SIZE_STEP, 3f);
        p.widthBoard(BoardLayer.SIZE_STEP, 3f);
        p.heightBoard(BoardLayer.SIZE_STEP, 3f);
        p.sizeLogo(BoardLayer.SIZE_STEP);
        p.widthLogo(BoardLayer.SIZE_STEP);
        float bx = p.bx, by = p.by, lx = p.lx, ly = p.ly;
        p.resetSizes();
        assertEquals(s.bh, p.bh, 1e-6f);
        assertEquals(1f, p.ww, 0f);
        assertEquals(s.lw, p.lw, 1e-6f);
        assertEquals(s.lh, p.lh, 1e-6f);
        // where they were kept
        assertEquals(bx, p.bx, 0.02f);
        assertEquals(by, p.by, 0.02f);
        assertEquals(lx, p.lx, 0.02f);
        assertEquals(ly, p.ly, 0.02f);
    }

    @Test public void theValuesPersistPerChannelAndResetReachesThemAll() {
        BoardPrefs.Place p = BoardPrefs.Place.standard();
        p.sizeBoard(BoardLayer.SIZE_STEP, 3f);
        p.widthBoard(BoardLayer.SIZE_STEP, 3f);
        p.sizeLogo(BoardLayer.SIZE_STEP);
        BoardPrefs.setPlace(c, "chan-a", p);
        // kept: the channel's own, and for a channel with none of its own the last set
        BoardPrefs.Place back = BoardPrefs.place(c, "chan-a");
        assertEquals(p.bh, back.bh, 1e-6f);
        assertEquals(p.ww, back.ww, 1e-6f);
        assertEquals(p.lw, back.lw, 1e-6f);
        assertEquals(p.ww, BoardPrefs.place(c, "chan-b").ww, 1e-6f);
        // an old record (seven numbers) reads as no stretch
        assertEquals(1f, BoardPrefs.Place.parse("0.045,0.045,0.045,0.855,0.045,0.1,0.065").ww, 0f);
        assertNotNull(BoardPrefs.Place.parse(p.words()));
        // another channel set on its own too
        BoardPrefs.Place q = BoardPrefs.Place.standard();
        q.heightBoard(BoardLayer.SIZE_STEP, 3f);
        BoardPrefs.setPlace(c, "chan-b", q);
        // Reset size on this channel: its own back to the defaults (and the last), the other's kept
        BoardPrefs.resetSizes(c, "chan-a", false);
        BoardPrefs.Place s = BoardPrefs.Place.standard();
        assertEquals(s.bh, BoardPrefs.place(c, "chan-a").bh, 1e-6f);
        assertEquals(1f, BoardPrefs.place(c, "chan-a").ww, 0f);
        assertEquals(s.lw, BoardPrefs.place(c, "chan-a").lw, 1e-6f);
        assertTrue(BoardPrefs.place(c, "chan-b").bh > s.bh);
        // Reset size on every channel
        BoardPrefs.resetSizes(c, "chan-a", true);
        assertEquals(s.bh, BoardPrefs.place(c, "chan-b").bh, 1e-6f);
        assertEquals(1f, BoardPrefs.place(c, "chan-b").ww, 0f);
    }

    // ---- by hand (the launcher's "Scoreboard and logo, by hand") -----------------------------------------------------------

    @Test public void byHandStepsOffTheChannelsGameEachGameThenTheLogoOnlyRound() {
        java.util.List<String> ids = java.util.Arrays.asList("g1", "g2");
        assertEquals("", BoardPrefs.nextHand(null, ids, 1));
        assertEquals("g1", BoardPrefs.nextHand("", ids, 1));
        assertEquals("g2", BoardPrefs.nextHand("g1", ids, 1));
        assertEquals(BoardPrefs.NO_GAME, BoardPrefs.nextHand("g2", ids, 1));
        assertEquals(null, BoardPrefs.nextHand(BoardPrefs.NO_GAME, ids, 1));
        assertEquals(BoardPrefs.NO_GAME, BoardPrefs.nextHand(null, ids, -1));
        assertEquals("g2", BoardPrefs.nextHand(BoardPrefs.NO_GAME, ids, -1));
        assertEquals("", BoardPrefs.nextHand("unknown", java.util.Collections.emptyList(), 0));
        assertEquals("Off", BoardPrefs.handWords(false, "g1", "A v B"));
        assertEquals("The channel's game", BoardPrefs.handWords(true, "", ""));
        assertEquals("The logo only", BoardPrefs.handWords(true, BoardPrefs.NO_GAME, ""));
        assertEquals("A v B", BoardPrefs.handWords(true, "g1", "A v B"));
    }

    @Test public void byHandIsKeptUntilSwitchedOffOrTwelveHoursAreOver() {
        assertTrue(!BoardPrefs.handOn(c));
        BoardPrefs.setHand(c, true, "g1", "Whitebrook v Riverside");
        assertTrue(BoardPrefs.handOn(c));
        assertEquals("g1", BoardPrefs.handGame(c));
        assertEquals("Whitebrook v Riverside", BoardPrefs.handLabel(c));
        // twelve hours at most
        c.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().putLong("hand_until", System.currentTimeMillis() - 1).commit();
        assertTrue(!BoardPrefs.handOn(c));
        BoardPrefs.setHand(c, true, BoardPrefs.NO_GAME, "");
        assertTrue(BoardPrefs.handOn(c));
        assertEquals(BoardPrefs.NO_GAME, BoardPrefs.handGame(c));
        BoardPrefs.setHand(c, false, null, null);
        assertTrue(!BoardPrefs.handOn(c));
        assertEquals("", BoardPrefs.handGame(c));
        // it sits with the resize items at the top of the menu and says what it is
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        m.hand = BoardPrefs.handWords(true, "g1", "A v B");
        assertTrue(BoardMenu.menuLines(m)[BoardMenu.M_HAND].startsWith("Scoreboard and logo, by hand:  ‹  A v B  ›"));
        assertTrue(BoardMenu.sizeLine(BoardMenu.M_HAND));
    }

    @Test public void theGamesByHandChoosesAmongAreThoseNotOverLiveFirst() {
        com.gathin.homefieldtv.sports.Game over = new com.gathin.homefieldtv.sports.Game(), live = new com.gathin.homefieldtv.sports.Game(),
                soon = new com.gathin.homefieldtv.sports.Game();
        over.id = "o";
        over.state = com.gathin.homefieldtv.sports.Game.POST;
        soon.id = "s";
        soon.state = com.gathin.homefieldtv.sports.Game.PRE;
        soon.kickoff = System.currentTimeMillis() + 600_000L;
        live.id = "l";
        live.state = com.gathin.homefieldtv.sports.Game.LIVE;
        java.util.List<com.gathin.homefieldtv.sports.Game> got = BoardLayer.pickable(java.util.Arrays.asList(over, soon, live));
        assertEquals(2, got.size());
        assertEquals("l", got.get(0).id);
        assertEquals("s", got.get(1).id);
        assertTrue(BoardLayer.pickable(null).isEmpty());
    }
}
