package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import androidx.fragment.app.FragmentActivity;

import com.gathin.broadcast.FakeHttp;
import com.gathin.broadcast.FamilyProvider;
import com.gathin.tvhomephone.watch.TitleActivity;
import com.gathin.tvhomephone.watch.WatchFragment;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Watch's Movies from a made-up playlist's categories, and a film's page with the playlist's stream and the family's
 * TorBox copy under Play, drawn without a phone and saved as PNGs in the folder PREVIEW_OUT names. Skipped unless it is
 * set; nothing here goes into the app.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class PlaylistPreviewTest {
    private FakeHttp http;
    private Context app;

    @After public void after() throws Exception {
        if (app != null) {
            TorBox.forget(app);
            Sources.clear(app);
            Vod.clear(app);
        }
        if (http != null) http.close();
    }

    private static void settle() throws InterruptedException {
        // The lists are read off the main thread: their answers posted back, then drawn.
        for (int i = 0; i < 40; i++) {
            Thread.sleep(50);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static void shot(Activity a, File f, int w, int h) throws Exception {
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void moviesAndATitlesSources() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue("PREVIEW_OUT not set", !dir.isEmpty());
        File out = new File(dir);
        assertTrue(out.isDirectory() || out.mkdirs());
        app = QuickUpdatesTest.libraryContext();
        http = new FakeHttp(20, 0, 0, 0);
        String json = "application/json";
        http.put(FamilyProvider.api(null), FamilyProvider.account(System.currentTimeMillis()), json, true);
        http.put(FamilyProvider.api("get_vod_categories"), bytes("[{\"category_id\":\"11\",\"category_name\":\"Action Movies\"},"
                + "{\"category_id\":\"66\",\"category_name\":\"XXX Adults\"},{\"category_id\":\"12\",\"category_name\":\"Family Films\"},"
                + "{\"category_id\":\"13\",\"category_name\":\"Comedy\"}]"), json, true);
        http.put(FamilyProvider.api("get_series_categories"), bytes("[{\"category_id\":\"21\",\"category_name\":\"Crime Drama\"},"
                + "{\"category_id\":\"22\",\"category_name\":\"Kids TV\"}]"), json, true);
        StringBuilder films = new StringBuilder("[");
        String[] names = {"Ember Road (2018)", "Iron Bay (2019)", "Northbound (2016)", "Copper Valley (2017)", "Glass Meridian (2021)",
                "Midnight Orchard (2020)", "Salt & Starlight (2023)", "Quiet Meridian (2024)", "Paper Kites (2022)"};
        for (int i = 0; i < names.length; i++) {
            if (i > 0) films.append(',');
            films.append("{\"stream_id\":").append(101 + i).append(",\"name\":\"EN - ").append(names[i]).append("\",\"category_id\":\"")
                    .append(i < 6 ? "11" : i < 8 ? "12" : "13").append("\",\"container_extension\":\"mkv\"}");
        }
        http.put(FamilyProvider.api("get_vod_streams"), bytes(films.append(']').toString()), json, true);
        http.put(FamilyProvider.api("get_series"), bytes("[{\"series_id\":201,\"name\":\"Signal Lost\",\"category_id\":\"21\"}]"), json, true);
        Vod.clear(app);
        Sources.clear(app);
        Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
        VodShelves.refresh(app);
        TorBox.setKey(app, "made-up-test-key");
        List<TorBox.File> lib = new ArrayList<>();
        lib.add(new TorBox.File("torrent", 901, 1, "Ember.Road.2018.2160p.WEB-DL.DV.Atmos.mkv", "Ember.Road.2018.2160p.WEB-DL.DV.Atmos.mkv",
                "Ember.Road.2018.2160p.WEB-DL.DV.Atmos", 21L << 30));
        TorBox.useLibraryForTests(app, lib);

        // Watch on Movies: the playlist's film categories as its cards, the first one's titles below.
        WatchFragment.ask(1, false);
        FragmentActivity a = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        a.setTheme(com.gathin.tvhomephone.R.style.Theme_TvHome);
        android.widget.FrameLayout box = new android.widget.FrameLayout(a);
        box.setId(View.generateViewId());
        a.setContentView(box);
        a.getSupportFragmentManager().beginTransaction().replace(box.getId(), new WatchFragment()).commitNow();
        settle();
        shot(a, new File(out, "phone-movies.png"), 1080, 2340);

        // A film's page: Play, and its two sources under it (the playlist's and TorBox's).
        com.gathin.tvhomephone.watch.Title t = new com.gathin.tvhomephone.watch.Title();
        t.title = "Ember Road";
        t.year = "2018";
        Intent in = new Intent(app, TitleActivity.class).putExtra("id", 0).putExtra("tv", false).putExtra("title", t.title)
                .putExtra("year", t.year);
        Activity page = Robolectric.buildActivity(TitleActivity.class, in).setup().get();
        settle();
        shot(page, new File(out, "phone-title-sources.png"), 1080, 2340);
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
