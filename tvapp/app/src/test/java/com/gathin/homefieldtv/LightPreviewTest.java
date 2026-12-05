package com.gathin.homefieldtv;

import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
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
import com.gathin.homefieldtv.prefs.HomeStyle;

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
 * The TV guide and Movies drawn at 1920 x 1080 in Light and in Full (the made-up family playlist and pictures of
 * FrameCostData), each saved as a PNG in the folder PREVIEW_OUT names, to see what Light changes. Skipped unless
 * PREVIEW_OUT is set; nothing here goes into the app.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LightPreviewTest {
    private File out;
    private Context app;

    @After public void after() {
        Motion.force(false);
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
            FrameMeter.down(a, code, 0);
            FrameMeter.up(a, code);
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

    @Test public void guideAndMoviesInLightAndFull() throws Exception {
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
        HomeStyle.set(app, HomeStyle.EDITORIAL);
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        for (boolean light : new boolean[]{true, false}) {
            Motion.forceLight(light);
            String tier = light ? "light" : "full";
            a.home();
            idle();
            a.fromHome(new GuideScreen(a, null));
            idle();
            if (a.tabs().active()) a.tabs().leave();
            press(a, KeyEvent.KEYCODE_DPAD_DOWN, 2);
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT, 1);
            shot(a, tier + "-guide");
            a.home();
            idle();
            a.fromHome(new BrowseScreen(a, false));
            idle();
            if (a.tabs().active()) a.tabs().leave();
            EditorialPage movies = ((BrowseScreen) a.top()).editorial();
            movies.previewFocus(movies.previewRow(EditorialFrameTest.firstCategory(movies)), 1);
            idle();
            shot(a, tier + "-movies");
            movies.previewFocus(-1, 0);
            idle();
            shot(a, tier + "-movies-carousel");
        }
    }
}
