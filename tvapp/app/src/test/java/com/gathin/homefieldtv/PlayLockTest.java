package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.wifi.WifiManager;

import androidx.media3.common.Player;

import com.gathin.homefieldtv.engine.Streams;
import com.gathin.homefieldtv.prefs.PlayerPrefs;
import com.gathin.homefieldtv.prefs.PlayerSetup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * The TV's Wi-Fi held at full speed while a channel or a film plays and let go when it pauses or stops, live HLS kept
 * back from its edge, and live TV's tuned buffer as it was (TV 4.16: Normal starts at 0.75 s, five after a stall).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlayLockTest {
    @Test public void theWifiIsHeldWhileItPlaysAndLetGoWhenItStops() {
        Context c = RuntimeEnvironment.getApplication();
        PlayLock lock = new PlayLock(c, "test");
        assertFalse(lock.held());
        lock.set(true);
        assertTrue(lock.held());
        lock.set(false);
        assertFalse(lock.held());
        lock.set(true);
        lock.release();
        assertFalse("let go with the player", lock.held());
        assertEquals(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, PlayLock.mode(30));
        //noinspection deprecation
        assertEquals(WifiManager.WIFI_MODE_FULL_HIGH_PERF, PlayLock.mode(28));
    }

    @Test public void itFollowsThePlayer() {
        assertTrue(PlayLock.wanted(true, Player.STATE_READY));
        assertTrue(PlayLock.wanted(true, Player.STATE_BUFFERING));
        assertFalse("paused", PlayLock.wanted(false, Player.STATE_READY));
        assertFalse("ended", PlayLock.wanted(true, Player.STATE_ENDED));
        assertFalse("failed or stopped", PlayLock.wanted(true, Player.STATE_IDLE));
    }

    @Test public void liveTvsTunedBufferAndTheLiveEdge() {
        assertArrayEquals(new int[]{15_000, 50_000, 750, 5_000}, PlayerPrefs.bufferMs(true, PlayerPrefs.NORMAL));
        for (int s = PlayerPrefs.MINIMAL; s <= PlayerPrefs.VERY_LARGE; s++) {
            int[] b = PlayerPrefs.bufferMs(true, s);
            assertTrue(b[2] <= b[3] && b[3] <= b[0] && b[0] <= b[1]);
        }
        assertNotNull(PlayerSetup.load(RuntimeEnvironment.getApplication(), true));
        assertTrue(Streams.LIVE_MIN_OFFSET_MS >= 3_000 && Streams.LIVE_MIN_OFFSET_MS <= 5_000);
    }
}
