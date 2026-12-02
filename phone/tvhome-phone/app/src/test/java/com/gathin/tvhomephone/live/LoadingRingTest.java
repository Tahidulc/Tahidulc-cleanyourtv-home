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
 * The phone's and tablet's plain spinner in place of "Reconnecting…" and the stock spinners, as Homefield TV's: no
 * Homefield logo, nothing for a change of channel or a slow first frame before 4 s, only for a picture genuinely stuck
 * (no first frame after 4 s, a stall over 1.5 s), gone the moment frames flow; real failures keep their words, and no
 * player says it is loading.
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

    @Test public void itIsAPlainSmallSpinnerWithNoLogo() throws Exception {
        assertEquals(36f, LoadingRing.RING, 0f);
        assertEquals(150L, LoadingRing.FADE_IN_MS);
        assertEquals(900L, LoadingRing.TURN_MS);
        assertEquals(1200L, LoadingRing.STRETCH_MS);
        // Over a small picture (the guide's, one of two games): a share of its shorter side.
        assertEquals(36, LoadingRing.across(1000, 1000, 36f));
        assertEquals(30, LoadingRing.across(160, 100, 36f));
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(c.getDrawable(R.drawable.loading_ring) instanceof AnimatedVectorDrawable);
        // The arc alone: no Homefield logo (ic_app), no halo.
        String code = read("java/com/gathin/tvhomephone/live/LoadingRing.java");
        assertFalse(code.contains("ic_app"));
        assertFalse(code.contains("RadialGradient"));
        assertEquals(1, new LoadingRing(c).getChildCount());
        assertTrue(read("res/drawable/loading_ring_arc.xml").contains("android:strokeWidth=\"3\""));
    }

    @Test public void aStartShowsNothingForFourSecondsThenItGoesAtTheFirstFrame() {
        LoadingRing r = ring();
        Object ch = new Object();
        r.follow(ch, true, false, false);
        idle(LoadingRing.SWITCH_QUIET_MS - 50);
        assertFalse("a slow first frame: nothing before 4 s", r.up());
        idle(60);
        assertTrue(r.up());
        assertTrue(r.spinning());
        r.firstFrame();
        assertFalse(r.up());
        assertEquals(View.GONE, r.getVisibility());
        assertFalse(r.spinning());
    }

    @Test public void aSwipeThroughChannelsShowsNothing() {
        LoadingRing r = ring();
        for (int i = 0; i < 5; i++) {
            r.follow(new Object(), true, false, false);
            idle(1000);
            assertFalse("channel " + i, r.up());
        }
    }

    @Test public void aLongStallShowsItAndItGoesWhenPlaybackResumes() {
        LoadingRing r = ring();
        Object ch = new Object();
        r.follow(ch, true, false, false);
        idle(300);
        r.firstFrame();
        r.follow(ch, false, false, false);
        idle(LoadingRing.SWITCH_QUIET_MS);
        r.follow(ch, true, false, false);
        idle(LoadingRing.STALL_SHOW_MS - 50);
        assertFalse(r.up());
        idle(60);
        assertTrue(r.up());
        r.follow(ch, false, false, false);
        assertFalse(r.wanted());
        assertFalse(r.up());
    }

    @Test public void playingPausedAndFailedShowNoSpinner() {
        assertFalse(LoadingRing.waits(false, false, false, false, false, false));
        assertFalse(LoadingRing.waits(true, false, false, true, false, false));
        assertTrue(LoadingRing.waits(false, true, false, false, false, false));
        assertTrue(LoadingRing.waits(true, false, false, false, false, false));
        assertEquals(LoadingRing.SWITCH_QUIET_MS, LoadingRing.showAfter(0, false));
        assertEquals(LoadingRing.STALL_SHOW_MS, LoadingRing.showAfter(10_000, false));
        assertEquals(LoadingRing.STALL_SHOW_MS, LoadingRing.showAfter(0, true));
        LoadingRing r = ring();
        r.follow(r, false, false, false);
        idle(5000);
        assertFalse(r.up());
        // Between tries long enough: the spinner; given up: gone at once.
        r.follow(r, false, true, false);
        idle(LoadingRing.STALL_SHOW_MS + 50);
        assertTrue(r.up());
        r.hide();
        assertFalse(r.up());
        assertFalse(r.spinning());
    }

    @Test public void aFilmsOrAGamesPlayerIsFollowed() {
        LoadingRing r = ring();
        Player.Listener l = r.follower();
        l.onPlaybackStateChanged(Player.STATE_BUFFERING);
        idle(1000);
        assertFalse("a film starting: nothing yet", r.up());
        idle(LoadingRing.SWITCH_QUIET_MS);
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
