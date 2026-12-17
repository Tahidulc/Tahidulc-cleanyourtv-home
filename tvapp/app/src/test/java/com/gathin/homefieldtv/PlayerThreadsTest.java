package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowToast;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * What a closed player leaves behind, with an invented playlist and no stream: the film player's picture scanner ends
 * its own thread (one was left for every film opened), a wait for the catalogue is let go of (it held the closed player
 * and opened the title in it later), and a closed TV screen's sleep timer never goes off over whatever is on next.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PlayerThreadsTest {
    private Context app;
    private Object catalogueWas;
    private boolean guideMade;

    private static java.lang.reflect.Field catalogue() throws Exception {
        java.lang.reflect.Field f = Catalog.class.getDeclaredField("instance");
        f.setAccessible(true);
        return f;
    }

    private static Object field(Object o, String name) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static int listeners(Catalog c) throws Exception {
        return ((List<?>) field(c, "listeners")).size();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Set<Thread> scanThreads() {
        Set<Thread> out = new HashSet<>();
        for (Thread t : Thread.getAllStackTraces().keySet()) if ("imax-scan".equals(t.getName()) && t.isAlive()) out.add(t);
        return out;
    }

    @Before public void setUp() throws Exception {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        catalogueWas = catalogue().get(null);
        catalogue().set(null, null);
        Sources.clear(app);
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.example:8080", "made-up", "made-up"));
        VodActivity.previewDur = 100 * 60_000L;
        VodActivity.previewPos = 10 * 60_000L;
        VodActivity.previewPlaying = true;
    }

    @After public void tearDown() throws Exception {
        catalogue().set(null, catalogueWas);
        if (guideMade) MadeUpGuide.unload(app);
        Exec.inline = false;
    }

    private static Intent film(Context app, String key) {
        return new Intent(app, VodActivity.class).putExtra(VodActivity.TITLE, key).putExtra(VodActivity.EPISODE, "")
                .putExtra(VodActivity.START, 0L);
    }

    @Test public void theFilmPlayersPictureScannerEndsItsThreadWhenThePlayerCloses() throws Exception {
        List<String> rows = new ArrayList<>();
        rows.add("c\tm\t1\tFilms");
        rows.add("m\t101\tGlass Harbour (2024) 4K\t1\t\t7.8\t" + System.currentTimeMillis() + "\tmkv\t2024\t\t\t");
        Map<String, Catalog.Details> pages = new HashMap<>();
        Catalog.get(app).useForPreview(rows, pages);
        Set<Thread> before = scanThreads();
        ActivityController<VodActivity> vod = Robolectric.buildActivity(VodActivity.class, film(app, "p0|m|101")).setup();
        idle();
        Set<Thread> mine = scanThreads();
        mine.removeAll(before);
        assertEquals("the player has its own scanner thread", 1, mine.size());
        vod.pause().stop().destroy();
        idle();
        for (Thread t : mine) {
            t.join(2_000L);
            assertFalse("the scanner's thread ended with the player", t.isAlive());
        }
    }

    @Test public void aWaitForTheCatalogueIsLetGoWhenThePlayerClosesFirst() throws Exception {
        // A catalogue not read yet, and not going to be (its read held as if under way): the player waits on it.
        Catalog cat = Catalog.get(app);
        ((AtomicBoolean) field(cat, "reading")).set(true);
        assertFalse(cat.ready());
        int was = listeners(cat);
        ActivityController<VodActivity> vod = Robolectric.buildActivity(VodActivity.class, film(app, "p0|m|404")).setup();
        idle();
        assertNotNull(vod.get());
        assertEquals("the player waits on the catalogue", was + 1, listeners(cat));
        vod.pause().stop().destroy();
        idle();
        assertEquals("nothing of the closed player is left on the catalogue", was, listeners(cat));
    }

    @Test public void aClosedTvScreensSleepTimerNeverGoesOff() throws Exception {
        long now = System.currentTimeMillis(), half = 30 * 60_000L;
        List<Channel> out = new ArrayList<>();
        Map<String, Guide.Schedule> guide = new HashMap<>();
        for (int i = 0; i < 3; i++) {
            Channel c = new Channel("k:" + (900 + i), "Made-up " + i, "Entertainment", "",
                    "http://provider.example/live/" + i + ".ts", "", null, null, 301 + i);
            out.add(c);
            long[] st = new long[4], en = new long[4];
            for (int k = 0; k < st.length; k++) {
                st[k] = now - now % half - half + k * half;
                en[k] = st[k] + half;
            }
            guide.put(c.key, MadeUpGuide.schedule(st, en));
        }
        Library lib = Library.get(app);
        lib.useForPreview(out, guide);
        guideMade = true;
        ActivityController<TvActivity> tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        idle();
        a.watch(lib.byKey(out.get(0).key));
        idle();
        assertNotNull("a channel plays", a.live.channel());
        a.sleep(1);
        assertTrue(a.sleepLeft() > 0);
        tv.pause().stop().destroy();
        ShadowToast.reset();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2));
        assertEquals("no sleep-timer line from the closed screen", 0, ShadowToast.shownToastCount());
    }
}
