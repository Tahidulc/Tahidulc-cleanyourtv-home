package com.gathin.tvhomephone;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.ButtonSound;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Button sounds on the phone: on as the app comes; a tap is no slide or long press; a "Back" arrow sounds as Back. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TapSoundsTest {
    @Test public void onUntilSwitchedOff() {
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(TapSounds.on(c));
        TapSounds.set(c, false);
        assertFalse(TapSounds.on(c));
        assertFalse(ButtonSound.on);
        TapSounds.set(c, true);
        assertTrue(TapSounds.on(c));
        assertTrue(ButtonSound.on);
    }

    @Test public void aTapIsNoSlideOrHold() {
        assertTrue(TapSounds.tap(3, 4, 16, 100, 500, true));
        assertFalse(TapSounds.tap(20, 0, 16, 100, 500, false));   // a scroll or a swipe
        assertFalse(TapSounds.tap(0, 0, 16, 600, 500, true));     // a long press on what has one
        assertTrue(TapSounds.tap(0, 0, 16, 600, 500, false));     // held, but nothing to long-press: still its tap
    }

    @Test public void backArrowsSoundAsBack() {
        assertTrue(TapSounds.backWords("Back"));
        assertTrue(TapSounds.backWords("Back to Settings"));
        assertFalse(TapSounds.backWords("Back 10 seconds"));
        assertFalse(TapSounds.backWords("Reset: back to where Homefield puts them"));
        assertFalse(TapSounds.backWords(null));
        assertFalse(TapSounds.backWords("Play"));
    }
}
