package com.gathin.homefieldtv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The pictures as the app starts (StartQuiet holding): one at a time, only those a screen asked for; else as before. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PicsStartTest {
    @Test public void onePictureAtATimeWhileTheStreamSettles() {
        // Held: one asked-for picture at a time, nothing ahead of being asked.
        assertTrue(Pics.may(true, 1, 0, 0));
        assertFalse("one at a time", Pics.may(true, 3, 0, 1));
        assertFalse("nothing ahead of being asked", Pics.may(true, 0, 5, 0));
        // Settled: any thread takes any picture, as before.
        assertTrue(Pics.may(false, 3, 0, 2));
        assertTrue(Pics.may(false, 0, 5, 2));
        assertFalse(Pics.may(false, 0, 0, 0));
    }
}
