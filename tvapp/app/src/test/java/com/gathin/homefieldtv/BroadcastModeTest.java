package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.Set;

/**
 * Broadcast mode, the one switch over everything in a match's ad breaks (the intro, the highlights, the stats, the
 * look-ahead): on unless off, its finer switches counting only with it; the first line of the scoreboard menu's Before
 * kick-off page, with the highlights' and stats' own switches after the look-ahead; and in Channel options, its switch
 * and the way into the scoreboard and channel logo menu.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BroadcastModeTest {
    private Context app;

    @Before public void setUp() {
        com.gathin.homefieldtv.engine.Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @After public void after() {
        com.gathin.homefieldtv.engine.Exec.inline = false;
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void onUnlessOffAndEverythingInTheBreaksUnderIt() {
        assertTrue(BoardPrefs.broadcastOn(app));
        assertTrue(BoardPrefs.breakClipsOn(app));
        assertTrue(BoardPrefs.breakStatsOn(app));
        assertTrue(BoardPrefs.breaksWanted(app));
        assertTrue(BoardPrefs.programmeWanted(app));
        assertTrue(BoardPrefs.introsWanted(app));

        BoardPrefs.setBroadcastOn(app, false);
        assertFalse(app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).getBoolean(BoardPrefs.BROADCAST, true));
        // off: nothing in the breaks, the finer switches kept as they were for when it is on again
        assertFalse(BoardPrefs.breaksWanted(app));
        assertFalse(BoardPrefs.programmeWanted(app));
        assertFalse(BoardPrefs.introsWanted(app));
        assertTrue(BoardPrefs.breakIntrosOn(app));
        assertTrue(BoardPrefs.lookAheadOn(app));
        assertTrue(BoardPrefs.breakClipsOn(app));
        assertTrue(BoardPrefs.breakStatsOn(app));

        BoardPrefs.setBroadcastOn(app, true);
        // the highlights and the stats both off: the intros alone
        BoardPrefs.setBreakClipsOn(app, false);
        BoardPrefs.setBreakStatsOn(app, false);
        assertFalse(BoardPrefs.programmeWanted(app));
        assertTrue(BoardPrefs.breaksWanted(app));
        assertTrue(BoardPrefs.introsWanted(app));
        // the stats alone
        BoardPrefs.setBreakStatsOn(app, true);
        assertTrue(BoardPrefs.programmeWanted(app));
        // nothing at all
        BoardPrefs.setBreakStatsOn(app, false);
        BoardPrefs.setBreakIntrosOn(app, false);
        assertFalse(BoardPrefs.breaksWanted(app));
    }

    @Test public void theFirstLineOfBeforeKickOff() {
        int[] before = BoardMenu.PAGES[BoardMenu.P_BEFORE];
        assertEquals(BoardMenu.M_BROADCAST, before[0]);
        // the highlights and the stats after the look-ahead, with the rest of the break's settings
        int ahead = -1;
        for (int i = 0; i < before.length; i++) if (before[i] == BoardMenu.M_LOOK_AHEAD) ahead = i;
        assertEquals(BoardMenu.M_BREAK_CLIPS, before[ahead + 1]);
        assertEquals(BoardMenu.M_BREAK_STATS, before[ahead + 2]);
        for (int line : new int[]{BoardMenu.M_BROADCAST, BoardMenu.M_BREAK_CLIPS, BoardMenu.M_BREAK_STATS}) {
            assertEquals("Before kick-off", BoardMenu.where(line));
            assertEquals(BoardMenu.SWITCH, BoardMenu.kind(line));
            assertEquals(1, BoardMenu.places(line));
        }
        // the page's tile says so
        assertEquals("Before kick-off", BoardMenu.TILE_NAMES[BoardMenu.P_BEFORE]);
        assertTrue(BoardMenu.TILE_WORDS[BoardMenu.P_BEFORE].startsWith("Broadcast mode"));
        // every line of the menu in one place at least (the walk through it reaches them)
        Set<Integer> seen = new HashSet<>();
        for (int[] page : BoardMenu.PAGES) for (int line : page) seen.add(line);
        for (int q : BoardMenu.QUICK) seen.add(q);
        for (int line = 0; line < BoardMenu.LINES; line++) assertTrue("somewhere: " + line, seen.contains(line));
    }

    @Test public void inWordsAndWithItOff() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertTrue(m.broadcast);
        assertEquals("Broadcast mode", BoardMenu.title(m, BoardMenu.M_BROADCAST));
        assertEquals("Highlights in breaks", BoardMenu.title(m, BoardMenu.M_BREAK_CLIPS));
        assertEquals("Stats in breaks", BoardMenu.title(m, BoardMenu.M_BREAK_STATS));
        assertEquals("On", BoardMenu.value(m, BoardMenu.M_BROADCAST));
        assertEquals("Fills a match's ad breaks: the intro, highlights, then the stats", BoardMenu.desc(m, BoardMenu.M_BROADCAST));
        assertEquals("Official highlights in YouTube's own player, then the stats", BoardMenu.desc(m, BoardMenu.M_BREAK_CLIPS));
        assertEquals("The match's facts and figures, with quiet music if the TV has it", BoardMenu.desc(m, BoardMenu.M_BREAK_STATS));
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertEquals("Broadcast mode:  ‹  On  ›  ·  fills a match's ad breaks: the intro, highlights, then the stats",
                lines[BoardMenu.M_BROADCAST]);
        assertEquals("Highlights in breaks:  ‹  On  ›  ·  official highlights in YouTube's own player, then the stats",
                lines[BoardMenu.M_BREAK_CLIPS]);

        // off: the finer switches say they count only with it
        m.broadcast = false;
        assertEquals("Off", BoardMenu.value(m, BoardMenu.M_BROADCAST));
        assertEquals("Off: the channel plays live as normal in its breaks", BoardMenu.desc(m, BoardMenu.M_BROADCAST));
        for (int line : new int[]{BoardMenu.M_INTROS, BoardMenu.M_LOOK_AHEAD, BoardMenu.M_BREAK_CLIPS, BoardMenu.M_BREAK_STATS}) {
            assertEquals(BoardMenu.title(m, line), "Only with Broadcast mode on", BoardMenu.desc(m, line));
        }
        lines = BoardMenu.menuLines(m);
        assertEquals("Stats in breaks:  ‹  On  ›  ·  only with Broadcast mode on", lines[BoardMenu.M_BREAK_STATS]);
        assertEquals("Break intros:  ‹  On  ›  ·  only with Broadcast mode on", lines[BoardMenu.M_INTROS]);
        m.breakClips = false;
        assertEquals("Off", BoardMenu.value(m, BoardMenu.M_BREAK_CLIPS));
    }

    @Test public void channelOptionsHasItsSwitchAndTheWayIntoTheMenu() {
        assertNotEquals(PlayerBar.BROADCAST, PlayerBar.BOARD_MENU);
        for (int item : PlayerBar.ORDER) {
            assertNotEquals(item, PlayerBar.BROADCAST);
            assertNotEquals(item, PlayerBar.BOARD_MENU);
        }
        RowList.Row on = PlayerBar.broadcastRow(app);
        assertEquals("Broadcast mode", on.title);
        assertEquals(Boolean.TRUE, on.toggle);
        assertEquals(PlayerBar.BROADCAST, on.tag);
        assertEquals("The ad breaks filled: the intro, highlights, the stats", on.value);
        BoardPrefs.setBroadcastOn(app, false);
        RowList.Row off = PlayerBar.broadcastRow(app);
        assertEquals(Boolean.FALSE, off.toggle);
        assertEquals("Off: the channel plays live as normal in its breaks", off.value);
        assertEquals("Scoreboard & logo settings", PlayerBar.BOARD_MENU_TITLE);
        assertEquals("The scoreboard and channel logo menu (or hold OK)", PlayerBar.BOARD_MENU_WORDS);
    }
}
