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
 * Break intros in the scoreboard menu: the switch (on unless off, this TV's own), Play intro now and Look ahead for
 * breaks (on unless off), on the Before kick-off page after Card reveal, their words saying so when the TV has no intro
 * videos yet, or Broadcast mode is off.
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
        // (the card's own preview sits right under Card reveal)
        assertEquals(BoardMenu.M_CARD_NOW, before[reveal + 1]);
        assertEquals(BoardMenu.M_INTROS, before[reveal + 2]);
        assertEquals(BoardMenu.M_INTRO_NOW, before[reveal + 3]);
        assertEquals(BoardMenu.M_LOOK_AHEAD, before[reveal + 4]);
        assertEquals("Before kick-off", BoardMenu.where(BoardMenu.M_INTROS));
        assertEquals("Before kick-off", BoardMenu.where(BoardMenu.M_INTRO_NOW));
        assertEquals("Before kick-off", BoardMenu.where(BoardMenu.M_LOOK_AHEAD));
        assertEquals(BoardMenu.SWITCH, BoardMenu.kind(BoardMenu.M_INTROS));
        assertEquals(BoardMenu.ACTION, BoardMenu.kind(BoardMenu.M_INTRO_NOW));
        assertEquals(BoardMenu.SWITCH, BoardMenu.kind(BoardMenu.M_LOOK_AHEAD));
        assertEquals(1, BoardMenu.places(BoardMenu.M_LOOK_AHEAD));
        // after the pop-up sound: the intros, the look-ahead, Coming up's look, then Broadcast mode with its highlights and
        // stats, the menu's last lines
        assertEquals(BoardMenu.M_POP_SOUND + 1, BoardMenu.M_INTROS);
        assertEquals(BoardMenu.M_INTROS + 1, BoardMenu.M_INTRO_NOW);
        assertEquals(BoardMenu.M_INTRO_NOW + 1, BoardMenu.M_LOOK_AHEAD);
        assertEquals(BoardMenu.M_LOOK_AHEAD + 1, BoardMenu.M_COMING_UP_LOOK);
        assertEquals(BoardMenu.M_COMING_UP_LOOK + 1, BoardMenu.M_BROADCAST);
        assertEquals(BoardMenu.M_BROADCAST + 1, BoardMenu.M_BREAK_CLIPS);
        assertEquals(BoardMenu.M_BREAK_CLIPS + 1, BoardMenu.M_BREAK_STATS);
        // then the poster artwork's address, shown here, set on the phone
        assertEquals(BoardMenu.M_GFX_BREAK + 1, BoardMenu.M_POSTER_ART);
        // and the card's preview, the newest line
        assertEquals(BoardMenu.M_POSTER_ART + 1, BoardMenu.M_CARD_NOW);
        // then the tries of their own: the scoreboard's and the logo cover's
        assertEquals(BoardMenu.M_CARD_NOW + 1, BoardMenu.M_BOARD_NOW);
        assertEquals(BoardMenu.M_BOARD_NOW + 1, BoardMenu.M_LOGO_NOW);
        assertEquals(BoardMenu.M_LOGO_NOW + 1, BoardMenu.LINES);
        assertEquals("Notifications", BoardMenu.where(BoardMenu.M_POSTER_ART));
    }

    @Test public void lookAheadForBreaksIsOnUnlessSwitchedOff() {
        assertTrue(BoardPrefs.lookAheadOn(app));
        BoardPrefs.setLookAheadOn(app, false);
        assertFalse(BoardPrefs.lookAheadOn(app));
        assertFalse(app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).getBoolean("look_ahead", true));
        // Break intros keep their own switch
        assertTrue(BoardPrefs.breakIntrosOn(app));
        BoardPrefs.setLookAheadOn(app, true);
        assertTrue(BoardPrefs.lookAheadOn(app));
    }

    @Test public void lookAheadForBreaksInWords() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertTrue(m.lookAhead);
        assertEquals("Look ahead for breaks", BoardMenu.title(m, BoardMenu.M_LOOK_AHEAD));
        assertEquals("On", BoardMenu.value(m, BoardMenu.M_LOOK_AHEAD));
        assertEquals("Reads the picture a little before it shows, so an intro ends as the break starts",
                BoardMenu.desc(m, BoardMenu.M_LOOK_AHEAD));
        assertEquals("Look ahead for breaks:  ‹  On  ›  ·  reads the picture a little before it shows, so an intro ends as"
                + " the break starts", BoardMenu.menuLines(m)[BoardMenu.M_LOOK_AHEAD]);
        m.lookAhead = false;
        assertEquals("Off", BoardMenu.value(m, BoardMenu.M_LOOK_AHEAD));
        // with Break intros off it still times the break's programme
        m.intros = false;
        assertEquals("Reads the picture a little before it shows, so an intro ends as the break starts",
                BoardMenu.desc(m, BoardMenu.M_LOOK_AHEAD));
        // with Broadcast mode off it does nothing, and says so
        m.broadcast = false;
        assertEquals("Only with Broadcast mode on", BoardMenu.desc(m, BoardMenu.M_LOOK_AHEAD));
        assertEquals("Look ahead for breaks:  ‹  Off  ›  ·  only with Broadcast mode on",
                BoardMenu.menuLines(m)[BoardMenu.M_LOOK_AHEAD]);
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
