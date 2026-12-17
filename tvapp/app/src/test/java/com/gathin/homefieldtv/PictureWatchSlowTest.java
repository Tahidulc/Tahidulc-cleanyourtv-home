package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.view.SurfaceView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The break intros' copies of the live picture are made on the app's drawing thread: on a TV that must untile a 4K frame
 * first (the TCL: 600 to 1,000 ms a copy, every 1.3 s), the screen stalled for each. Copies that slow twice in a row and
 * the picture isn't copied again in that window (the sink told why); a slow copy now and then, or quick ones, carry on.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class PictureWatchSlowTest {
    private static final long UHD = 3840L * 2160L;

    private int asked;
    private int wholes;
    private final List<String> unread = new ArrayList<>();

    private PictureWatch watch() {
        return new PictureWatch(new PictureWatch.Source() {
            @Override public SurfaceView picture() {
                asked++;
                return null;
            }

            @Override public int[] videoPixels() {
                return new int[]{3840, 2160};
            }

            @Override public float[] logoRegion() {
                return null;
            }
        }, new PictureWatch.Sink() {
            @Override public void whole(boolean black, long at) {
                wholes++;
            }

            @Override public void logo(float[] measures, long at) {
            }

            @Override public void unread(String why) {
                unread.add(why);
            }
        });
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void land(PictureWatch w, long took) {
        w.landed(w.landedForTest(UHD, took), true, null, null);
    }

    @Test public void twoSlowCopiesInARowStopTheCopiesForTheWindow() {
        PictureWatch w = watch();
        w.start();
        idle(10);
        land(w, 20);
        land(w, 900);
        assertTrue("one slow copy is let be", unread.isEmpty());
        land(w, 1_000);
        assertEquals(1, unread.size());
        assertTrue(unread.get(0), unread.get(0).contains("1000 ms"));
        assertEquals("what the copies read still went to the sink", 3, wholes);
        int was = asked;
        idle(30_000);
        assertEquals("no copy asked for after", was, asked);
        // Its next window starts afresh: quick copies carry on as ever.
        w.stop();
        w.start();
        idle(10);
        assertTrue(asked > was);
        land(w, 15);
        land(w, 15);
        assertEquals(1, unread.size());
        w.stop();
    }

    @Test public void aSlowCopyNowAndThenCarriesOn() {
        PictureWatch w = watch();
        w.start();
        idle(10);
        for (int i = 0; i < 6; i++) {
            land(w, 900);
            land(w, 30);
        }
        assertTrue(unread.isEmpty());
        int was = asked;
        idle(5_000);
        assertTrue("still asked for", asked > was);
        w.stop();
    }
}
