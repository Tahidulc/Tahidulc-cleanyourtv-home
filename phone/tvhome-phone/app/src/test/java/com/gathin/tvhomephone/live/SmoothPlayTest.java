package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Looper;

import androidx.media3.common.Player;
import org.robolectric.RuntimeEnvironment;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Live TV on a phone or tablet without buffering, as the TV plays it: Live TV's buffer (starting at once, reading well
 * ahead, seconds before bytes, no back buffer), the Wi-Fi held while a player plays and let go when it pauses or stops,
 * and the work that can wait (the automatic refresh, the programme pictures' warm-up) waiting while a stream plays and
 * going once nothing does.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SmoothPlayTest {
    private Context c;

    @Before public void before() {
        c = RuntimeEnvironment.getApplication();
        PlayLock.reset();
        ApiGate.startedNow(false);
    }

    @After public void after() {
        PlayLock.reset();
    }

    @Test public void liveTvsBufferStartsQuicklyAndReadsWellAhead() {
        // Playing starts once about a second is in, two and a half after a stall: a short dip doesn't stop it.
        assertTrue(Playback.LIVE_START_MS >= 1_000 && Playback.LIVE_START_MS <= 1_500);
        assertTrue(Playback.LIVE_REBUFFER_MS >= 2_000 && Playback.LIVE_REBUFFER_MS <= 3_000);
        // It reads on up to 50 s ahead (30–50), whenever under 15 s.
        assertTrue(Playback.LIVE_MAX_MS >= 30_000 && Playback.LIVE_MAX_MS <= 50_000);
        assertTrue(Playback.LIVE_MIN_MS >= 10_000 && Playback.LIVE_MIN_MS < Playback.LIVE_MAX_MS);
        assertTrue(Playback.LIVE_START_MS < Playback.LIVE_REBUFFER_MS && Playback.LIVE_REBUFFER_MS < Playback.LIVE_MIN_MS);
        // Seconds before bytes, and no back buffer for live.
        assertTrue(Playback.LIVE_TIME_OVER_SIZE);
        assertEquals(0, Playback.LIVE_BACK_MS);
        // Media3 takes them as they are (it refuses a start or stall wait over the minimum, or a minimum over the max).
        assertTrue(Playback.liveLoad() != null);
    }

    @Test public void theWifiIsHeldWhileItPlaysAndLetGoWhenItStops() {
        PlayLock lock = new PlayLock(c, "test");
        assertFalse(lock.held());
        assertFalse(PlayLock.busy());
        lock.set(true);
        assertTrue("held while it plays", lock.held());
        assertTrue(PlayLock.busy());
        WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        assertTrue(wm != null);
        lock.set(false);
        assertFalse("let go when it stops", lock.held());
        assertFalse(PlayLock.busy());
        lock.set(true);
        lock.release();
        assertFalse("let go when the player is released", lock.held());
        // Low latency (Wi-Fi power saving off while the screen is on) on Android 10 and later, full power before.
        assertEquals(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, PlayLock.mode(29));
        assertEquals(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, PlayLock.mode(34));
        //noinspection deprecation
        assertEquals(WifiManager.WIFI_MODE_FULL_HIGH_PERF, PlayLock.mode(28));
    }

    @Test public void theLockFollowsWhatThePlayerDoes() {
        // Live TV's player: asked to play and opening, playing or about to try again.
        assertTrue(Playback.holds(Playback.LOADING, true));
        assertTrue(Playback.holds(Playback.PLAYING, true));
        assertTrue(Playback.holds(Playback.RECONNECTING, true));
        assertFalse("paused", Playback.holds(Playback.PLAYING, false));
        assertFalse("given up", Playback.holds(Playback.FAILED, true));
        assertFalse("stopped", Playback.holds(Playback.IDLE, true));
        // The film player and Two games: Media3's own states.
        assertTrue(PlayLock.wanted(true, Player.STATE_READY));
        assertTrue(PlayLock.wanted(true, Player.STATE_BUFFERING));
        assertFalse(PlayLock.wanted(false, Player.STATE_READY));
        assertFalse(PlayLock.wanted(true, Player.STATE_ENDED));
        assertFalse(PlayLock.wanted(true, Player.STATE_IDLE));
    }

    @Test public void theRefreshWaitsWhileAStreamPlaysAndGoesOnceItStops() {
        long now = 10_000_000L;
        assertFalse("nothing playing: at once", Library.refreshWaits(false, 0, now));
        assertTrue("playing: it waits", Library.refreshWaits(true, 0, now));
        assertTrue(Library.refreshWaits(true, now - 60 * 60_000L, now));
        assertFalse("not for ever", Library.refreshWaits(true, now - Library.REFRESH_WAIT_MS, now));

        PlayLock lock = new PlayLock(c, "test");
        AtomicInteger ran = new AtomicInteger();
        Runnable refresh = ran::incrementAndGet;
        lock.set(true);
        PlayLock.whenQuiet(refresh);
        PlayLock.whenQuiet(refresh);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("waits while it plays", 0, ran.get());
        lock.set(false);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("goes once it stops, once", 1, ran.get());
        PlayLock.whenQuiet(refresh);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("nothing playing: at once", 2, ran.get());
    }

    @Test public void theProgrammePicturesWarmUpWaitsWhileAStreamPlays() {
        PlayLock lock = new PlayLock(c, "test");
        assertFalse(ProgArt.paused());
        assertEquals(ProgArt.THREADS, ProgArt.threads(false));
        lock.set(true);
        assertTrue("the warm-up and the catalogues' checks wait", ProgArt.paused());
        assertEquals("what is drawn found one at a time", 1, ProgArt.threads(true));
        lock.set(false);
        assertFalse(ProgArt.paused());
    }

    @Test public void twoPlayersBothHaveToStopBeforeTheWorkGoesOn() {
        PlayLock a = new PlayLock(c, "a"), b = new PlayLock(c, "b");
        AtomicInteger ran = new AtomicInteger();
        a.set(true);
        b.set(true);
        PlayLock.whenQuiet(ran::incrementAndGet);
        a.set(false);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(PlayLock.busy());
        assertEquals(0, ran.get());
        b.set(false);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, ran.get());
    }
}
