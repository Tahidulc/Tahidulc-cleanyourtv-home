package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The broadcast pop-ups (BroadcastPop): each competition's colours (the Premier League's royal blue, the Europa League's
 * orange, the Conference League's green), the words' colour on a ground by its luminance, the stats read into panels, and
 * its timeline in and out.
 * Made-up clubs (Whitebrook v Riverside). The kinds and the drawing are checked on Homefield TV (BroadcastPopUpsTest).
 */
public class BroadcastPopTest {
    @Test public void thePremierLeagueIsTheRoyalBlue() {
        assertEquals(0xFF1E4BCC, BroadcastPop.compColour("eng.1", "English Premier League"));
        assertEquals(0xFF1E4BCC, BroadcastPop.compColour("", "Premier League"));
        assertEquals(KitBoards.SKY_TOP, BroadcastPop.compColour("eng.1", ""));
        assertArrayEquals(new int[]{0xFF1E4BCC, 0xFF0A22A0}, BroadcastPop.shades("eng.1", "Premier League"));
        assertArrayEquals(new int[]{KitBoards.SKY_TOP, KitBoards.SKY_FOOT}, BroadcastPop.shades("eng.1", ""));
        // one not known: the same blue
        assertEquals(KitBoards.SKY_TOP, BroadcastPop.compColour("", ""));
    }

    @Test public void theOtherCompetitionsKeepTheBoardsColours() {
        assertEquals(0xFF000000 | TilesBoard.compColour(CompBug.Kind.UEL), BroadcastPop.compColour("uefa.europa", "UEFA Europa League"));
        assertEquals(0xFF000000 | TilesBoard.compColour(CompBug.Kind.UECL), BroadcastPop.compColour("uefa.europa.conf", "UEFA Conference League"));
        assertEquals(0xFFE8650F, BroadcastPop.compColour("uefa.europa", ""));
        assertEquals(0xFF16A34A, BroadcastPop.compColour("uefa.europa.conf", ""));
        int ucl = BroadcastPop.compColour("uefa.champions", "UEFA Champions League");
        assertEquals(0xFF000000 | TilesBoard.compColour(CompBug.Kind.UCL), ucl);
        assertFalse(ucl == KitBoards.SKY_TOP);
        // two shades: lighter then darker, the match card's door darker still
        int[] s = BroadcastPop.shades("uefa.europa", "");
        assertTrue(BoardColours.luminance(s[0]) > BoardColours.luminance(s[1]));
        assertTrue(BoardColours.luminance(BroadcastPop.door(s)) < BoardColours.luminance(s[1]));
    }

    @Test public void wordsAreWhiteOnDarkAndNavyOnLight() {
        assertEquals(BroadcastPop.WHITE, BroadcastPop.inkOn(0xFFC8102E));
        assertEquals(BroadcastPop.WHITE, BroadcastPop.inkOn(0xFF132257));
        assertEquals(BroadcastPop.WHITE, BroadcastPop.inkOn(0xFF000000));
        assertEquals(BroadcastPop.NAVY, BroadcastPop.inkOn(0xFFFFFFFF));
        assertEquals(BroadcastPop.NAVY, BroadcastPop.inkOn(0xFFFDE100));
        assertEquals(BroadcastPop.NAVY, BroadcastPop.inkOn(0xFF6CABDD));
        // the match card's names the same
        assertEquals(BroadcastPop.NAVY, MatchCard.ink(0xFFFFFFFF));
        assertEquals(BroadcastPop.WHITE, MatchCard.ink(0xFFEF0107));
    }

    @Test public void minutesReadAsThePopUpsSayThem() {
        assertEquals("23 mins", BroadcastPop.mins("23'"));
        assertEquals("45+2 mins", BroadcastPop.mins("45+2'"));
        assertEquals("1 min", BroadcastPop.mins("1"));
        assertEquals("", BroadcastPop.mins(null));
    }

    @Test public void statsBecomePanels() {
        List<String[]> stats = Arrays.asList(new String[]{"Possession", "54%", "46%"}, new String[]{"Shots", "7", "5"},
                new String[]{"Shots", "7", "5"}, new String[]{"", "1", "2"}, new String[]{"Corners", "", "3"});
        List<String[]> rows = BroadcastPop.statRows(stats, 5);
        assertEquals(2, rows.size());
        assertArrayEquals(new String[]{"54%", "Possession", "46%"}, rows.get(0));
        BroadcastPop.Spec p = BroadcastPop.panel(MatchCard.header(MatchCard.HT, 1, 0), "Whitebrook v Riverside", rows, null, null, "eng.1", "");
        assertEquals(BroadcastPop.PANEL, p.type);
        assertTrue(p.panel());
        assertEquals("Half time  ·  1-0", p.title);
        // who is on top: shares of the thirds adding to 100
        List<int[]> wave = new ArrayList<>();
        for (int i = 0; i < 10; i++) wave.add(new int[]{i, i < 6 ? 60 : i < 8 ? 0 : -60});
        int[] shares = BroadcastPop.onTopShares(wave);
        assertTrue(shares != null);
        assertEquals(100, shares[0] + shares[1] + shares[2]);
        assertTrue(shares[0] > shares[2]);
        assertNull(BroadcastPop.onTopShares(wave.subList(0, 2)));
    }

    @Test public void itComesInThenGoesFaster() {
        assertTrue(BroadcastPop.OUT_MS < BroadcastPop.IN_MS);
        assertEquals(0.5f, BroadcastPop.phase(BroadcastPop.IN_MS / 2, true), 0.01f);
        assertEquals(0.5f, BroadcastPop.phase(BroadcastPop.OUT_MS / 2, false), 0.01f);
        assertEquals(1f, BroadcastPop.phase(BroadcastPop.IN_MS * 2, true), 0.001f);
        assertEquals(0f, BroadcastPop.phase(BroadcastPop.OUT_MS * 2, false), 0.001f);
    }

    @Test public void theBroadcastLookIsTheDefault() {
        assertEquals(PopUps.LOOK_BROADCAST, PopUps.look(null));
        assertEquals(PopUps.LOOK_BROADCAST, PopUps.look("something"));
        assertEquals(PopUps.LOOK_BOARD, PopUps.look("board"));
        assertTrue(PopUps.broadcast(null));
        assertFalse(PopUps.broadcast(PopUps.LOOK_BOARD));
        assertEquals("Broadcast", PopUps.lookWords(PopUps.LOOK_BROADCAST));
        assertEquals("Match my scoreboard", PopUps.lookWords(PopUps.LOOK_BOARD));
        assertEquals("board.notify.look", PopUps.SYNC_LOOK);
    }
}
