package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.prefs.Look;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;

/**
 * The top bar's outline (the family: "have an outline on the top buttons so I can see I'm actually on that button. Give
 * us the option to change the outline colour in settings"): drawn round the button the remote is on, in the colour
 * Settings › Appearance › Top bar outline gives it; none once the remote is down in the page, and none with Off.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class TabBarOutlineTest {
    private ActivityController<TvActivity> tv;
    private Context app;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        Exec.inline = false;
        if (app != null) Look.setBarOutline(app, 0);
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(TabBar.REST_MS + 100));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    /** The bar drawn: how many of its pixels are (nearly) the colour. */
    private static int count(TabBar bar, int colour) {
        Bitmap b = Bitmap.createBitmap(1920, 200, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF101014);
        bar.draw(new Canvas(b));
        int n = 0, r = colour >> 16 & 255, g = colour >> 8 & 255, bl = colour & 255;
        int[] px = new int[1920 * 200];
        b.getPixels(px, 0, 1920, 0, 0, 1920, 200);
        for (int p : px) {
            if (Math.abs((p >> 16 & 255) - r) <= 6 && Math.abs((p >> 8 & 255) - g) <= 6 && Math.abs((p & 255) - bl) <= 6) n++;
        }
        b.recycle();
        return n;
    }

    @Test public void theChoices() {
        assertEquals(Look.OUTLINE_NAMES.length, Look.OUTLINE_COLOURS.length);
        assertEquals("Off", Look.OUTLINE_NAMES[Look.OUTLINE_NAMES.length - 1]);
        assertEquals(0, Look.OUTLINE_COLOURS[Look.OUTLINE_COLOURS.length - 1]);
        app = RuntimeEnvironment.getApplication();
        Look.setBarOutline(app, 2);
        assertEquals(Look.OUTLINE_COLOURS[2], Look.barOutlineColour());
        Look.barOutline = 0;
        Look.load(app);
        assertEquals("kept on the TV", 2, Look.barOutline);
        Look.setBarOutline(app, 99);
        assertEquals("never past the last", Look.OUTLINE_NAMES.length - 1, Look.barOutline);
    }

    @Test public void anOutlineRoundTheButtonTheRemoteIsOnInTheColourChosen() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        Look.setBarOutline(app, 0);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        idle();
        TabBar bar = a.tabs();
        assertTrue("the app starts with the remote on the bar", bar.active());
        int blue = Look.OUTLINE_COLOURS[0], green = Look.OUTLINE_COLOURS[3];
        int n = count(bar, blue);
        assertTrue("an outline in blue: " + n, n > 200);
        assertFalse("round a button, not a filled one", n > 6000);
        assertEquals("nothing green yet", 0, count(bar, green));
        // Its box: round Home's tab, a little clear of the pill.
        android.graphics.RectF box = new android.graphics.RectF(bar.outlineBox());
        assertTrue(box.width() > 40 && box.height() > 20);
        // Along to the next tab: the outline goes with the remote.
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        count(bar, blue);
        assertTrue("moved right with the remote", bar.outlineBox().left > box.left);
        // Another colour chosen in Settings: drawn in it at once.
        Look.setBarOutline(app, 3);
        assertTrue(count(bar, green) > 200);
        assertEquals(0, count(bar, blue));
        // Down into the page: the remote has left the bar, no outline.
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertFalse(bar.active());
        assertEquals(0, count(bar, green));
        // Off: none on the bar either.
        for (int i = 0; i < 8 && !bar.active(); i++) press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertTrue(bar.active());
        assertTrue(count(bar, green) > 200);
        Look.setBarOutline(app, Look.OUTLINE_NAMES.length - 1);
        assertEquals(0, count(bar, green));
    }

    /** Previews (PREVIEW_OUT names a folder): the bar with the remote on a button, in each outline colour. */
    @Test public void previews() throws Exception {
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        idle();
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        TabBar bar = a.tabs();
        java.io.File dir = new java.io.File(out);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        for (int i = 0; i < Look.OUTLINE_NAMES.length; i++) {
            Look.setBarOutline(app, i);
            Bitmap b = Bitmap.createBitmap(1920, 200, Bitmap.Config.ARGB_8888);
            b.eraseColor(0xFF101014);
            bar.draw(new Canvas(b));
            try (java.io.FileOutputStream f = new java.io.FileOutputStream(new java.io.File(dir, "topbar-outline-" + (i + 1) + "-"
                    + Look.OUTLINE_NAMES[i].toLowerCase(java.util.Locale.ROOT) + ".png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
            b.recycle();
        }
    }
}
