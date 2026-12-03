package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.FakeHttp;
import com.gathin.broadcast.FamilyProvider;
import com.gathin.tvhomephone.watch.Lists;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Watch's Movies and TV shows with a big VOD library (50,000 made-up titles in 150 categories): once the categories are
 * read, looking at Watch again doesn't read every playlist's whole index through (before: every look did), each
 * category's first posters come at once from what is kept with the categories (also after the app was closed), and
 * nothing is read from the provider for them. The timings are printed (JVM; a phone is slower, the ratio counts).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class PlaylistSpeedTest {
    static final int FILMS = 40_000, FILM_CATS = 120, SERIES = 10_000, SERIES_CATS = 30;
    private FakeHttp http;
    private Context app;

    @Before public void provider() throws Exception {
        app = QuickUpdatesTest.libraryContext();
        http = new FakeHttp(20, 0, 0, 0);
        String json = "application/json";
        StringBuilder vc = new StringBuilder("["), sc = new StringBuilder("["), vs = new StringBuilder("["), ss = new StringBuilder("[");
        for (int i = 1; i <= FILM_CATS; i++) vc.append(i > 1 ? "," : "").append("{\"category_id\":\"").append(i).append("\",\"category_name\":\"Films ").append(i).append("\"}");
        for (int i = 1; i <= SERIES_CATS; i++) sc.append(i > 1 ? "," : "").append("{\"category_id\":\"").append(i).append("\",\"category_name\":\"Series ").append(i).append("\"}");
        for (int i = 0; i < FILMS; i++) {
            vs.append(i > 0 ? "," : "").append("{\"stream_id\":").append(i + 1).append(",\"name\":\"EN - Made Up Film ").append(i).append(" (")
                    .append(1980 + i % 45).append(")\",\"category_id\":\"").append(i % FILM_CATS + 1)
                    .append("\",\"stream_icon\":\"http://pics.invalid/f").append(i).append(".jpg\",\"container_extension\":\"mkv\"}");
        }
        for (int i = 0; i < SERIES; i++) {
            ss.append(i > 0 ? "," : "").append("{\"series_id\":").append(i + 1).append(",\"name\":\"Made Up Show ").append(i)
                    .append("\",\"category_id\":\"").append(i % SERIES_CATS + 1).append("\",\"cover\":\"http://pics.invalid/s").append(i).append(".jpg\"}");
        }
        http.put(FamilyProvider.api(null), FamilyProvider.account(System.currentTimeMillis()), json, true);
        http.put(FamilyProvider.api("get_vod_categories"), bytes(vc.append(']')), json, true);
        http.put(FamilyProvider.api("get_series_categories"), bytes(sc.append(']')), json, true);
        http.put(FamilyProvider.api("get_vod_streams"), bytes(vs.append(']')), json, true);
        http.put(FamilyProvider.api("get_series"), bytes(ss.append(']')), json, true);
        Vod.clear(app);
        Sources.clear(app);
        Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
        // The index read from the provider once (as the background refresh does), before Watch is looked at.
        Vod.index(app, Sources.inUse(app).get(0));
    }

    @After public void after() throws Exception {
        Sources.clear(app);
        Vod.clear(app);
        http.close();
    }

    private static byte[] bytes(CharSequence s) {
        return s.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    @Test public void watchAgainReadsNothingThroughAndHasItsFirstPostersAtOnce() {
        long t0 = System.nanoTime();
        assertTrue(VodShelves.refresh(app));
        long first = ms(t0);
        http.resetCounts();

        // Watch looked at again: the indexes as they were, nothing read through.
        t0 = System.nanoTime();
        assertFalse(VodShelves.refresh(app));
        long again = ms(t0);
        t0 = System.nanoTime();
        List<Lists.Spec> movies = Lists.section(app, 1);
        long lists = ms(t0);
        assertEquals(FILM_CATS, movies.size());
        assertEquals(SERIES_CATS, Lists.section(app, 2).size());

        // The chosen category's first posters at once, from what is kept with the categories (no file read).
        String id = Sources.inUse(app).get(0).id;
        t0 = System.nanoTime();
        List<VodShelves.Row> firstRows = VodShelves.first(id, false, "Films 1");
        long posters = ms(t0);
        assertNotNull(firstRows);
        assertEquals(VodShelves.FIRST, firstRows.size());
        assertTrue(firstRows.get(0).poster.startsWith("http://pics.invalid/"));
        assertEquals("nothing asked of the provider", 0, http.requests.get());

        // The app closed and opened again: the categories and their first posters from the small file.
        VodShelves.forget();
        t0 = System.nanoTime();
        List<com.gathin.broadcast.VodRows.Cat> cold = VodShelves.cached(app);
        assertNotNull(VodShelves.first(id, true, "Series 1"));
        long coldMs = ms(t0);
        assertEquals(FILM_CATS + SERIES_CATS, cold.size());
        assertFalse("the kept stamp: not read through again", VodShelves.refresh(app));
        assertEquals(0, http.requests.get());
        System.out.println("BIG VOD (phone): categories read through " + first + " ms the first time; Watch again " + again
                + " ms (before: " + first + " ms every look); lists " + lists + " ms; first posters " + posters + " ms; cold "
                + coldMs + " ms");
        assertTrue("again well under the first read: " + again + " vs " + first, again * 4 <= first + 4);
        new File(app.getFilesDir(), "vod_categories.json").delete();
        VodShelves.forget();
    }
}
