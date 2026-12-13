package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.gathin.broadcast.MatchCentre;
import com.gathin.broadcast.MatchCentreView;
import com.gathin.broadcast.PictureSync;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.IOException;
import java.time.Duration;

/**
 * The match centre beside the game on the phone (MatchDock): upright the picture across the top at 16:9 and the match
 * centre under it; on its side the picture large and the match centre down the right, hidden to a tab and back; closed,
 * the picture full screen again. Its nudge is the scoreboard's own delay for the channel (LiveAlerts). No network.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w400dp-h800dp-mdpi")
public class MatchDockTest {
    private MatchCentre.Reader was;

    @Before public void offline() {
        was = MatchCentre.reader;
        MatchCentre.reader = (url, max) -> {
            throw new IOException("offline");
        };
        MatchCentre.photosOn = false;
    }

    @After public void back() {
        MatchCentre.reader = was;
        MatchCentre.photosOn = true;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void whereThePictureAndTheMatchCentreGo() {
        // upright: the picture 16:9 across the top
        assertArrayEquals(new int[]{1080, 608, 1080, 1792}, MatchDock.split(1080, 2400, false, 2.75f));
        // on its side: the match centre down the right, a share of the width within its bounds
        assertArrayEquals(new int[]{2400 - 864, 1080, 864, 1080}, MatchDock.split(2400, 1080, false, 2.75f));
        assertArrayEquals(new int[]{800 - 300, 400, 300, 400}, MatchDock.split(800, 400, false, 1f));
        // hidden: the picture whole
        assertArrayEquals(new int[]{2400, 1080, 0, 1080}, MatchDock.split(2400, 1080, true, 2.75f));
    }

    @Test public void itsNudgeIsTheScoreboardsDelayForTheChannel() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        LiveAlerts.setDelay(a, "made-up-1", 38);
        assertEquals(38_000L, MatchDock.delayMs(a, "made-up-1"));
        MatchDock.later(a, "made-up-1", (int) (PictureSync.STEP_MS / 1000));
        assertEquals(43, LiveAlerts.delay(a, "made-up-1"));
        MatchDock.later(a, "made-up-1", -10);
        assertEquals(33_000L, MatchDock.delayMs(a, "made-up-1"));
    }

    @Test public void uprightThePictureOnTopAndTheMatchCentreUnderIt() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(a);
        a.setContentView(root);
        idle();
        ViewGroup content = (ViewGroup) root.getParent();
        content.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, 400, 800);
        long[] delay = {40_000L};
        MatchDock d = new MatchDock(a, root, new MatchCentre.Host() {
            @Override public long delayMs() {
                return delay[0];
            }

            @Override public long nudge(int steps) {
                delay[0] += steps * PictureSync.STEP_MS;
                return delay[0];
            }
        });
        d.open("eng.1", "401000001");
        idle();
        assertTrue(d.shown());
        assertEquals("401000001", d.gameId());
        assertEquals(400, root.getLayoutParams().width);
        assertEquals(225, root.getLayoutParams().height);
        assertEquals(800 - 225, d.centre.view.getLayoutParams().height);
        assertEquals(MatchCentreView.PHONE, d.centre.view.shape());
        assertEquals(View.VISIBLE, d.centre.view.getVisibility());

        d.close();
        assertFalse(d.shown());
        assertEquals(-1, root.getLayoutParams().width);
        assertEquals(-1, root.getLayoutParams().height);
        assertEquals(null, d.centre.view.getParent());
        assertFalse(d.centre.isOpen());
    }
}
