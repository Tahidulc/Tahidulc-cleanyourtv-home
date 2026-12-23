package com.gathin.homefieldtv;

import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.FrameCostData;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Sources;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

/**
 * Home style New (LoungePage) drawn at 1920 x 1080 with the frame-cost tests' made-up family playlist and pictures
 * (FrameCostData) under the app's own top bar (07's shell, TabBar): the remote resting on the spotlight (resting), moved
 * along it, on Continue watching, Live now and Recommended, and up on the shell's bar (bar); then the guide with the same
 * bar for comparison, the remote in its page (compare) and up on the bar (compare-bar). Each saved as a PNG in the folder
 * PREVIEW_OUT names, in Full and in Light ("light-" first). Skipped unless PREVIEW_OUT is set; nothing here goes into the
 * app.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LoungePreviewTest {
    private File out;
    private Context app;

    @After public void after() {
        Motion.force(false);
        Motion.forceLight(false);
        Exec.inline = false;
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
        }
        EditorialData.clear();
        EditorialData.freshCatalog();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code, int times) {
        for (int i = 0; i < times; i++) {
            long t = SystemClock.uptimeMillis();
            a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
            a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
            idle();
        }
    }

    private void shot(TvActivity a, String name) throws Exception {
        idle();
        View root = a.getWindow().getDecorView();
        FrameMeter.layout(root);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        idle();
        b.eraseColor(0);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void homeNew() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue(!dir.isEmpty());
        out = new File(dir);
        //noinspection ResultOfMethodCallIgnored
        out.mkdirs();
        EditorialData.freshCatalog();
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        File pics = new File(app.getCacheDir(), "frame-cost");
        FrameCostData.load(app, pics);
        Library lib = Library.get(app);
        for (int ci = 0; ci < FrameCostData.MADE.size(); ci++) {
            Channel ch = FrameCostData.MADE.get(ci);
            Guide.Schedule s = lib.schedule(ch.key);
            if (s == null) continue;
            for (int i = 0; i < s.start.length; i++) ProgrammePictures.preview(ch, s, i, FrameCostData.programmeOf(pics, ci, i));
        }
        EditorialData.load(Catalog.get(app).films(), Catalog.get(app).series());
        com.gathin.homefieldtv.prefs.HomeStyle.set(app, com.gathin.homefieldtv.prefs.HomeStyle.NEW);
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        for (boolean light : new boolean[]{false, true}) {
            Motion.forceLight(light);
            String tier = light ? "light-" : "";
            a.home();
            idle();
            // The app starts with the remote on the shell's bar (Home's tab): Down brings it on to the spotlight.
            if (a.tabs().active()) press(a, KeyEvent.KEYCODE_DPAD_DOWN, 1);
            LoungePage page = a.homeScreen().lounge();
            page.previewFocus(LoungeView.SPOT, 0);
            shot(a, tier + "resting");
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT, 1);
            shot(a, tier + "02-spotlight");
            press(a, KeyEvent.KEYCODE_DPAD_DOWN, 1);
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT, 1);
            shot(a, tier + "03-continue-watching");
            press(a, KeyEvent.KEYCODE_DPAD_DOWN, 1);
            shot(a, tier + "04-live-now");
            press(a, KeyEvent.KEYCODE_DPAD_DOWN, 1);
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT, 4);
            shot(a, tier + "05-recommended");
            // Back on the page: up on to the shell's bar, on Home's tab; Down: the spotlight; Up from it: the bar again.
            press(a, KeyEvent.KEYCODE_BACK, 1);
            press(a, KeyEvent.KEYCODE_DPAD_DOWN, 1);
            press(a, KeyEvent.KEYCODE_DPAD_UP, 1);
            shot(a, tier + "bar");
            // The guide's tab (resting on it brings the guide up under the bar), into its page, then up on the bar again.
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT, 1);
            press(a, KeyEvent.KEYCODE_DPAD_DOWN, 1);
            shot(a, tier + "compare");
            a.tabs().enter();
            idle();
            shot(a, tier + "compare-bar");
            press(a, KeyEvent.KEYCODE_BACK, 1);
        }
    }
}
