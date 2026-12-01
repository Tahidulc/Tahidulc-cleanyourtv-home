package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.os.Looper;
import android.view.View;

import androidx.media3.common.Player;

import com.gathin.tvhomephone.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The phone's and tablet's ring in place of "Reconnecting…" and the stock spinners, as Homefield TV's: it comes only after
 * SHOW_AFTER_MS of waiting, goes at the first frame, never while the picture plays on, real failures keep their words, and
 * no player says it is loading.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class LoadingRingTest {
    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static LoadingRing ring() {
        return new LoadingRing(RuntimeEnvironment.getApplication());
    }

    @Test public void itsSizesAndTimesAreTheTvs() {
        assertEquals(72f, LoadingRing.RING, 0f);
        assertEquals(30f, LoadingRing.MARK, 0f);
        assertTrue(LoadingRing.SHOW_AFTER_MS >= 350 && LoadingRing.SHOW_AFTER_MS <= 400);
        assertEquals(900L, LoadingRing.TURN_MS);
        assertEquals(1200L, LoadingRing.STRETCH_MS);
        // Over a small picture (the guide's, one of two games): a share of its shorter side.
        assertEquals(154, LoadingRing.across(1000, 1000, 154f));
        assertEquals(90, LoadingRing.across(360, 200, 154f));
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(c.getDrawable(R.drawable.loading_ring) instanceof AnimatedVectorDrawable);
    }

    @Test public void itComesOnlyAfterTheDelayAndGoesAtTheFirstFrame() {
        LoadingRing r = ring();
        Object ch = new Object();
        r.follow(ch, true, false, false);
        idle(370);
        assertFalse(r.up());
        idle(30);
        assertTrue(r.up());
        assertTrue(r.spinning());
        r.firstFrame();
        assertFalse(r.up());
        assertEquals(View.GONE, r.getVisibility());
        assertFalse(r.spinning());
        // Still opening after its first frame: it stays away.
        r.follow(ch, true, false, false);
        idle(1000);
        assertFalse(r.up());
    }

    @Test public void aQuickSwipeThroughChannelsShowsNothing() {
        LoadingRing r = ring();
        for (int i = 0; i < 5; i++) {
            r.follow(new Object(), true, false, false);
            idle(250);
            assertFalse("channel " + i, r.up());
        }
        idle(150);
        assertTrue(r.up());
    }

    @Test public void playingPausedAndFailedShowNoRing() {
        // Playing on (a reconnect under a picture still playing, a step between copies), paused, failed or put away.
        assertFalse(LoadingRing.waits(false, false, false, false, false, false));
        assertFalse(LoadingRing.waits(true, false, false, true, false, false));
        assertTrue(LoadingRing.waits(false, true, false, false, false, false));
        assertTrue(LoadingRing.waits(true, false, false, false, false, false));
        LoadingRing r = ring();
        r.follow(r, false, false, false);
        idle(3000);
        assertFalse(r.up());
        // Between tries: the ring; given up: gone at once.
        r.follow(r, false, true, false);
        idle(400);
        assertTrue(r.up());
        r.hide();
        assertFalse(r.up());
        assertFalse(r.spinning());
    }

    @Test public void aFilmsOrAGamesPlayerIsFollowed() {
        LoadingRing r = ring();
        Player.Listener l = r.follower();
        l.onPlaybackStateChanged(Player.STATE_BUFFERING);
        idle(400);
        assertTrue(r.up());
        l.onRenderedFirstFrame();
        assertFalse(r.wanted());
        l.onPlaybackStateChanged(Player.STATE_READY);
        l.onPlaybackStateChanged(Player.STATE_BUFFERING);
        assertTrue(r.wanted());
        l.onPlaybackStateChanged(Player.STATE_IDLE);
        assertTrue("an error isn't the end of the wait by itself", r.wanted());
        l.onPlaybackStateChanged(Player.STATE_READY);
        assertFalse(r.wanted());
    }

    // ---- no words while waiting, real ones kept --------------------------------------------------------------------------

    private static String read(String path) throws Exception {
        File f = new File("src/main/" + path);
        if (!f.exists()) f = new File("app/src/main/" + path);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static final Pattern WAITING = Pattern.compile("(Reconnecting|Loading|Tuning|Buffering|Connecting)…|live_reconnecting|new ProgressBar\\((this|c)\\)");

    @Test public void noPlayerSaysItIsLoadingAndItsFailuresStillDo() throws Exception {
        String dir = "java/com/gathin/tvhomephone/live/";
        for (String p : new String[]{"PlayerActivity.java", "Inline.java", "TwoGamesActivity.java", "VodPlayerActivity.java", "Playback.java"}) {
            String code = read(dir + p);
            Matcher m = WAITING.matcher(code);
            assertFalse(p + ": " + (m.find() ? m.group() : ""), WAITING.matcher(code).find());
            assertTrue(p, code.contains("LoadingRing") || p.equals("Playback.java"));
        }
        assertFalse(read("res/values/strings_live.xml").contains("Reconnecting"));
        // Given up after every try: the words, as before.
        assertTrue(read(dir + "PlayerActivity.java").contains("R.string.live_not_playing"));
        assertTrue(read(dir + "Inline.java").contains("R.string.live_inline_failed"));
        assertTrue(read(dir + "TwoGamesActivity.java").contains("R.string.two_not_playing"));
        assertTrue(read(dir + "VodPlayerActivity.java").contains("It wouldn't play from"));
    }
}
