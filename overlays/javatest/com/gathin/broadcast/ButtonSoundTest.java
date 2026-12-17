package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import org.junit.Test;

/** Button sounds: OK clicks, Back sounds back, only as a key goes down (never held or let go); on as the app comes. */
public class ButtonSoundTest {
    private static final int DOWN = KeyEvent.ACTION_DOWN, UP = KeyEvent.ACTION_UP;

    @Test public void okClicks() {
        for (int k : new int[]{KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_BUTTON_A}) {
            assertEquals(ButtonSound.CLICK, ButtonSound.forKey(DOWN, k, 0));
            assertEquals(ButtonSound.NONE, ButtonSound.forKey(DOWN, k, 1));
            assertEquals(ButtonSound.NONE, ButtonSound.forKey(DOWN, k, 7));
            assertEquals(ButtonSound.NONE, ButtonSound.forKey(UP, k, 0));
        }
    }

    @Test public void backSoundsBack() {
        for (int k : new int[]{KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B}) {
            assertEquals(ButtonSound.BACK, ButtonSound.forKey(DOWN, k, 0));
            assertEquals(ButtonSound.NONE, ButtonSound.forKey(DOWN, k, 1));
            assertEquals(ButtonSound.NONE, ButtonSound.forKey(UP, k, 0));
        }
    }

    @Test public void otherKeysSilent() {
        for (int k : new int[]{KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_1}) {
            assertEquals(ButtonSound.NONE, ButtonSound.forKey(DOWN, k, 0));
        }
    }

    @Test public void onAsItComes() {
        assertTrue(ButtonSound.DEFAULT_ON);
        assertEquals("button_sounds", ButtonSound.KEY);
    }
}
