package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.TrySamples;
import com.gathin.homefieldtv.sports.Game;

import org.junit.Test;

/**
 * The menu's tries ("press ok for the scoreboards, pop ups, logos etc to come up to test what it looks like"): which
 * lines try what, where the tries of their own sit, what their lines say, and the made-up moments they play.
 */
public class MenuTriesTest {
    @Test public void theLinesThatChooseALookTryItOnOk() {
        assertEquals(BoardMenu.T_ALERT, BoardMenu.tryOf(BoardMenu.M_NOTIFY));
        assertEquals(BoardMenu.T_ALERT, BoardMenu.tryOf(BoardMenu.M_NOTIFY_AT));
        assertEquals(BoardMenu.T_ALERT, BoardMenu.tryOf(BoardMenu.M_NOTIFY_SIZE));
        assertEquals(BoardMenu.T_ALERT, BoardMenu.tryOf(BoardMenu.M_NOTIFY_LOOK));
        assertEquals(BoardMenu.T_POPUP, BoardMenu.tryOf(BoardMenu.M_POPUPS));
        assertEquals(BoardMenu.T_GOAL, BoardMenu.tryOf(BoardMenu.M_GOAL));
        assertEquals(BoardMenu.T_COMING, BoardMenu.tryOf(BoardMenu.M_COMING_UP_LOOK));
        for (int line : new int[]{BoardMenu.M_LOGO_HERE, BoardMenu.M_LOGO_STYLE, BoardMenu.M_LOGO_WHAT, BoardMenu.M_LOGO_CHANNEL,
                BoardMenu.M_LOGO_TAG, BoardMenu.M_LOGO_GROUND, BoardMenu.M_LOGO_NOW}) {
            assertEquals("line " + line, BoardMenu.T_LOGO, BoardMenu.tryOf(line));
        }
        assertEquals(BoardMenu.T_BOARD, BoardMenu.tryOf(BoardMenu.M_BOARD_NOW));
    }

    @Test public void whereOkAlreadyDoesSomethingItIsKept() {
        // switches, the lines that open something, the home page's cards, and the card's own preview
        for (int line : new int[]{BoardMenu.M_BOARD, BoardMenu.M_LOGO, BoardMenu.M_LOOK, BoardMenu.M_LOGO_LOOK, BoardMenu.M_SIZE,
                BoardMenu.M_LOGO_SIZE, BoardMenu.M_MOVE, BoardMenu.M_MOVE_LOGO, BoardMenu.M_LINEUPS, BoardMenu.M_COMING_UP,
                BoardMenu.M_LOGO_COMP, BoardMenu.M_LOGO_LIVE, BoardMenu.M_TRY, BoardMenu.M_MINE, BoardMenu.M_REVEAL,
                BoardMenu.M_CARD_NOW, BoardMenu.M_INTRO_NOW}) {
            assertEquals("line " + line, BoardMenu.T_NONE, BoardMenu.tryOf(line));
        }
        // every line that tries is a choice Left and Right step, or a try of its own
        for (int line = 0; line < BoardMenu.LINES; line++) {
            if (BoardMenu.tryOf(line) == BoardMenu.T_NONE) continue;
            boolean own = line == BoardMenu.M_BOARD_NOW || line == BoardMenu.M_LOGO_NOW;
            assertEquals("line " + line, own ? BoardMenu.ACTION : BoardMenu.CHOICE, BoardMenu.kind(line));
        }
    }

    @Test public void theTriesOfTheirOwnSitWithWhatTheyShow() {
        assertEquals("More", BoardMenu.where(BoardMenu.M_BOARD_NOW));
        assertEquals("Logo details", BoardMenu.where(BoardMenu.M_LOGO_NOW));
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertEquals("Preview scoreboard", BoardMenu.title(m, BoardMenu.M_BOARD_NOW));
        assertEquals("Preview logo cover", BoardMenu.title(m, BoardMenu.M_LOGO_NOW));
        assertEquals(BoardMenu.BOARD_NOW_WORDS, BoardMenu.desc(m, BoardMenu.M_BOARD_NOW));
        assertEquals(BoardMenu.LOGO_NOW_WORDS, BoardMenu.desc(m, BoardMenu.M_LOGO_NOW));
        // Preview logo cover straight after Logo's position, Preview scoreboard before Try scoreboards
        int[] logo = BoardMenu.PAGES[BoardMenu.pageOf(BoardMenu.M_LOGO_NOW)], more = BoardMenu.PAGES[BoardMenu.pageOf(BoardMenu.M_BOARD_NOW)];
        assertEquals(indexOf(logo, BoardMenu.M_MOVE_LOGO) + 1, indexOf(logo, BoardMenu.M_LOGO_NOW));
        assertEquals(indexOf(more, BoardMenu.M_TRY) - 1, indexOf(more, BoardMenu.M_BOARD_NOW));
    }

    private static int indexOf(int[] in, int line) {
        for (int i = 0; i < in.length; i++) if (in[i] == line) return i;
        return -1;
    }

    @Test public void aTriedLineSaysSoFirst() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        for (int line = 0; line < BoardMenu.LINES; line++) {
            boolean tries = BoardMenu.tryOf(line) != BoardMenu.T_NONE && BoardMenu.kind(line) == BoardMenu.CHOICE;
            assertEquals("line " + line + ": " + BoardMenu.desc(m, line), tries, BoardMenu.desc(m, line).startsWith(BoardMenu.TRY_HINT));
        }
        assertEquals("OK tries it  ·  at each kick-off and after goals", BoardMenu.desc(m, BoardMenu.M_POPUPS));
        assertEquals("OK tries it", BoardMenu.tried(""));
        // a name or letters at the start keep their capital
        assertEquals("OK tries it  ·  HD, UHD or 4K on the logo", BoardMenu.desc(m, BoardMenu.M_LOGO_TAG));
        assertEquals("OK tries it  ·  Whitebrook Road's styles", BoardMenu.desc(m, BoardMenu.M_LOGO_STYLE));
        // what the last try could not show, or showed instead, in the line's place
        m.tryNote = "Example: Northgate v Southbank";
        m.tryNoteLine = BoardMenu.M_POPUPS;
        assertEquals("Example: Northgate v Southbank", BoardMenu.desc(m, BoardMenu.M_POPUPS));
        assertTrue(BoardMenu.desc(m, BoardMenu.M_GOAL).startsWith(BoardMenu.TRY_HINT));
        // the flat lines keep each setting's line as it was
        assertEquals("Kick-off and goal pop-ups:  ‹  " + m.popups + "  ›", BoardMenu.menuLines(m)[BoardMenu.M_POPUPS]);
    }

    @Test public void theSampleMomentsInTurn() {
        assertEquals(TrySamples.Moment.GOAL_HOME, BoardLayer.trySample(0));
        assertEquals(TrySamples.Moment.YELLOW, BoardLayer.trySample(1));
        assertEquals(TrySamples.Moment.SUB, BoardLayer.trySample(2));
        assertEquals(TrySamples.Moment.GOAL_HOME, BoardLayer.trySample(3));
        assertEquals("kickoff", BoardLayer.tryPopKind(0));
        assertEquals("restart", BoardLayer.tryPopKind(1));
        assertEquals("kickoff", BoardLayer.tryPopKind(2));
    }

    @Test public void aTriedPopUpsScoreAndGoalAreMadeUp() {
        Game g = new Game();
        g.id = "g1";
        g.homeScore = 2;
        g.awayScore = 1;
        assertArrayEquals(new int[]{0, 0}, BoardLayer.sampleScore(g, "kickoff"));
        assertArrayEquals(new int[]{3, 1}, BoardLayer.sampleScore(g, "restart"));
        assertArrayEquals(new int[]{0, 0}, BoardLayer.sampleScore(null, "restart"));
        assertNull(BoardLayer.sampleGoal(g, "kickoff"));
        BoardLayer.GoalInfo gi = BoardLayer.sampleGoal(g, "restart");
        assertEquals("g1", gi.game);
        assertEquals(1, gi.side);
        assertEquals(TrySamples.SCORER, gi.name);
        // no one's photo with a made-up name
        assertTrue(gi.athlete.isEmpty());
        assertFalse(gi.minute.isEmpty());
    }
}
