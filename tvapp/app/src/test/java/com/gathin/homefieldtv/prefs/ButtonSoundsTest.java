package com.gathin.homefieldtv.prefs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.KeyEvent;

import com.gathin.broadcast.ButtonSound;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Settings → General → Button sounds: on as the app comes, kept when flipped; OK clicks, Back sounds back, held keys not. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ButtonSoundsTest {
    @Test public void onUntilSwitchedOff() {
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(General.buttonSounds(c));
        General.setButtonSounds(c, false);
        assertFalse(General.buttonSounds(c));
        assertFalse(ButtonSound.on);
        General.setButtonSounds(c, true);
        assertTrue(General.buttonSounds(c));
        assertTrue(ButtonSound.on);
    }

    @Test public void theRemotesKeys() {
        int down = KeyEvent.ACTION_DOWN;
        assertEquals(ButtonSound.CLICK, ButtonSound.forKey(down, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        assertEquals(ButtonSound.CLICK, ButtonSound.forKey(down, KeyEvent.KEYCODE_ENTER, 0));
        assertEquals(ButtonSound.BACK, ButtonSound.forKey(down, KeyEvent.KEYCODE_BACK, 0));
        assertEquals(ButtonSound.NONE, ButtonSound.forKey(down, KeyEvent.KEYCODE_DPAD_CENTER, 1));
        assertEquals(ButtonSound.NONE, ButtonSound.forKey(down, KeyEvent.KEYCODE_BACK, 3));
        assertEquals(ButtonSound.NONE, ButtonSound.forKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        assertEquals(ButtonSound.NONE, ButtonSound.forKey(down, KeyEvent.KEYCODE_DPAD_LEFT, 0));
        assertEquals(ButtonSound.NONE, ButtonSound.forKey(down, KeyEvent.KEYCODE_CHANNEL_UP, 0));
    }
}
