package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.KeyEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Break intros in the scoreboard menu: the switch (on unless off, this TV's own) and Play intro now, on the Before
 * kick-off page after Card reveal, their words saying so when the TV has no intro videos yet.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BreakIntrosMenuTest {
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

    @Test public void onUnlessSwitchedOff() {
        assertTrue(BoardPrefs.breakIntrosOn(app));
        BoardPrefs.setBreakIntrosOn(app, false);
        assertFalse(BoardPrefs.breakIntrosOn(app));
        assertFalse(app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).getBoolean("break_intros", true));
        BoardPrefs.setBreakIntrosOn(app, true);
        assertTrue(BoardPrefs.breakIntrosOn(app));
    }

    @Test public void itsRowsFollowCardRevealOnBeforeKickOff() {
        int[] before = BoardMenu.PAGES[BoardMenu.P_BEFORE];
        int reveal = -1;
        for (int i = 0; i < before.length; i++) if (before[i] == BoardMenu.M_REVEAL) reveal = i;
        assertEquals(BoardMenu.M_INTROS, before[reveal + 1]);
        assertEquals(BoardMenu.M_INTRO_NOW, before[reveal + 2]);
        assertEquals("Before kick-off", BoardMenu.where(BoardMenu.M_INTROS));
        assertEquals("Before kick-off", BoardMenu.where(BoardMenu.M_INTRO_NOW));
        assertEquals(BoardMenu.SWITCH, BoardMenu.kind(BoardMenu.M_INTROS));
        assertEquals(BoardMenu.ACTION, BoardMenu.kind(BoardMenu.M_INTRO_NOW));
        // after the pop-up sound, then Coming up's look, the menu's last line
        assertEquals(BoardMenu.M_POP_SOUND + 1, BoardMenu.M_INTROS);
        assertEquals(BoardMenu.M_INTROS + 1, BoardMenu.M_INTRO_NOW);
        assertEquals(BoardMenu.M_INTRO_NOW + 1, BoardMenu.M_COMING_UP_LOOK);
        assertEquals(BoardMenu.M_COMING_UP_LOOK + 1, BoardMenu.LINES);
    }

    @Test public void theirWordsAndWithNoVideosYet() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertTrue(m.intros);
        assertFalse(m.introVideos);
        assertEquals("Break intros", BoardMenu.title(m, BoardMenu.M_INTROS));
        assertEquals("Play intro now", BoardMenu.title(m, BoardMenu.M_INTRO_NOW));
        assertEquals("On", BoardMenu.value(m, BoardMenu.M_INTROS));
        assertEquals("No intro videos on this TV yet", BoardMenu.desc(m, BoardMenu.M_INTROS));
        assertEquals("No intro videos on this TV yet", BoardMenu.desc(m, BoardMenu.M_INTRO_NOW));
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertEquals("Break intros:  ‹  On  ›  ·  no intro videos on this TV yet", lines[BoardMenu.M_INTROS]);
        assertEquals("Play intro now  ·  no intro videos on this TV yet", lines[BoardMenu.M_INTRO_NOW]);

        m.introVideos = true;
        m.intros = false;
        assertEquals("Off", BoardMenu.value(m, BoardMenu.M_INTROS));
        assertEquals("The competition's title sequence as the channel goes to an ad break", BoardMenu.desc(m, BoardMenu.M_INTROS));
        assertEquals("OK: the match's competition's intro, else the Premier League's", BoardMenu.desc(m, BoardMenu.M_INTRO_NOW));
        assertEquals("Break intros:  ‹  Off  ›  ·  the competition's title sequence as the channel goes to an ad break",
                BoardMenu.menuLines(m)[BoardMenu.M_INTROS]);
    }

    @Test public void theVolumeKeysLeaveAnIntroPlaying() {
        assertTrue(LiveScreen.volumeKey(KeyEvent.KEYCODE_VOLUME_UP));
        assertTrue(LiveScreen.volumeKey(KeyEvent.KEYCODE_VOLUME_DOWN));
        assertTrue(LiveScreen.volumeKey(KeyEvent.KEYCODE_VOLUME_MUTE));
        assertFalse(LiveScreen.volumeKey(KeyEvent.KEYCODE_DPAD_UP));
        assertFalse(LiveScreen.volumeKey(KeyEvent.KEYCODE_BACK));
    }
}
