package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.MadeUpCards;
import com.gathin.homefieldtv.engine.MadeUpChannels;
import com.gathin.homefieldtv.engine.PlayRequest;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.engine.MemoryTier;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Home answering the remote while the catalogue changes (the Streamer's "Input dispatching timed out", 10 Dec): on a
 * small-memory TV (the lean store, its titles on the disk) a catalogue change never reads a title on the main thread, a
 * burst of changes makes the rows once, and a key pressed while Home is still unbuilt (started on a launcher channel)
 * never crashes.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ResponsiveHomeTest {
    private ActivityController<TvActivity> tv;
    private Context made;
    private boolean cards;

    @After public void after() {
        Catalog.titleRead = null;
        EditorialPageTest.drain();
        Exec.inline = true;
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        if (made != null) {
            if (cards) MadeUpChannels.unload(made);
            Catalog.get(made).clear();
            Sources.clear(made);
        }
        EditorialData.freshCatalog();
        Exec.inline = false;
        MemoryTier.forget();
        Motion.force(false);
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** Work off the main thread done, and what it sent back to the main thread shown. */
    private static void settle() {
        for (int i = 0; i < 6; i++) {
            EditorialPageTest.drain();
            idle(100);
        }
    }

    private Catalog lean() {
        MemoryTier.pretend(192, true);
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        Sources.put(app, "p1", "Hillside", new Source(Source.XTREAM, null, null, "http://other.invalid:8080", "family", "test"));
        EditorialData.freshCatalog();
        Catalog cat = Catalog.get(app);
        cat.useForPreview(catalogue(System.currentTimeMillis()), new HashMap<>());
        assertTrue("kept lean", cat.lean());
        return cat;
    }

    @Test public void catalogueChangesNeverReadTitlesOnTheMainThread() {
        Exec.inline = false;
        lean();
        AtomicInteger onMain = new AtomicInteger(), offMain = new AtomicInteger();
        Catalog.titleRead = () -> (Looper.getMainLooper().isCurrentThread() ? onMain : offMain).incrementAndGet();

        // Home style Editorial (New is Home as it comes: LoungePageTest).
        com.gathin.homefieldtv.prefs.HomeStyle.set(org.robolectric.RuntimeEnvironment.getApplication(), com.gathin.homefieldtv.prefs.HomeStyle.EDITORIAL);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        settle();
        assertTrue(a.top() instanceof HomeScreen);
        EditorialPage page = a.homeScreen().editorial();
        assertNotNull(page);
        assertFalse("its rows shown", EditorialFrameTest.firstCategory(page).isEmpty());
        // Home's first rows: read from the disk, off the main thread.
        assertEquals("no title read on the main thread", 0, onMain.get());
        assertTrue("titles read off it", offMain.get() > 0);

        page.catalogChanged();
        // The rows let go and made again off the main thread.
        settle();
        assertEquals("none read on the main thread", 0, onMain.get());
        assertFalse("its rows back", EditorialFrameTest.firstCategory(page).isEmpty());

        // A key while the catalogue changes: the main thread answers it at once.
        page.catalogChanged();
        idle(EditorialPage.RELOAD_MS + 50);
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN, 0));
        idle(100);
        settle();
        assertEquals("still none on the main thread", 0, onMain.get());
    }

    @Test public void aBurstOfChangesMakesTheRowsOnce() {
        Exec.inline = false;
        lean();
        // Home style Editorial (New is Home as it comes: LoungePageTest).
        com.gathin.homefieldtv.prefs.HomeStyle.set(org.robolectric.RuntimeEnvironment.getApplication(), com.gathin.homefieldtv.prefs.HomeStyle.EDITORIAL);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        settle();
        EditorialPage page = a.homeScreen().editorial();
        assertNotNull(page);

        assertFalse("its rows shown", EditorialFrameTest.firstCategory(page).isEmpty());
        // A refresh tells each playlist's part as it comes: the rows are made once, after the last.
        for (int i = 0; i < 5; i++) {
            page.catalogChanged();
            idle(EditorialPage.RELOAD_MS / 5);
            assertTrue("waiting for the burst to end", page.reloadPending());
        }
        idle(EditorialPage.RELOAD_MS + 50);
        assertFalse(page.reloadPending());
        settle();
        assertFalse("its rows back", EditorialFrameTest.firstCategory(page).isEmpty());
    }

    @Test public void keysWhileHomeIsUnbuiltNeverCrash() {
        Exec.inline = true;
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        cards = true;
        MadeUpCards.load(app);
        Intent i = new Intent(PlayRequest.ACTION).putExtra(PlayRequest.EXTRA_NAME, "Kestrel Two")
                .putExtra(PlayRequest.EXTRA_NAMES, new String[]{"Kestrel Two"}).putExtra(PlayRequest.EXTRA_AT, System.currentTimeMillis());
        tv = Robolectric.buildActivity(TvActivity.class, i).setup();
        TvActivity a = tv.get();
        HomeScreen home = a.homeScreen();
        assertFalse("Home not made yet", home.built());

        // Every way a key reaches Home while it is unbuilt (the 12-08 NullPointerException: Down from the tab bar).
        KeyEvent down = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN);
        home.key(KeyEvent.KEYCODE_DPAD_DOWN, down);
        home.key(KeyEvent.KEYCODE_DPAD_UP, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP));
        home.ok();
        home.okLong();
        home.fromTabs();
        home.back();
        idle(100);

        // And through the activity, as the remote sends them, before and after the channel is up.
        for (int code : new int[]{KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BACK}) {
            long t = SystemClock.uptimeMillis();
            a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
            a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
            idle(50);
        }

        // Home on top: Down from the tab bar into Home makes it there and then.
        a.home();
        idle(400);
        assertTrue(a.top() instanceof HomeScreen);
        assertTrue(a.homeScreen().built());
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN, 0));
        idle(100);
    }

    /** 6,000 films and 2,000 series in two playlists with the same titles (each title has a copy in the other). */
    private static List<String> catalogue(long now) {
        List<String> rows = new ArrayList<>();
        for (int c = 0; c < 40; c++) rows.add("c\tm\t" + c + "\tEN| Films " + (c + 1));
        for (int c = 0; c < 20; c++) rows.add("c\ts\t" + c + "\tEN| Series " + (c + 1));
        for (int i = 0; i < 6_000; i++) {
            int year = 1980 + i % 47;
            rows.add("m\t" + (200_000 + i) + "\tEN| Harbour Lights " + (i / 100 + 1) + " (" + year + ")\t" + (i % 40)
                    + "\thttp://images.provider.invalid/p/m" + i + ".jpg\t" + (5 + i % 5) + ".1\t" + (now - (long) i * 3_600_000L) + "\tmkv\t"
                    + year + "\t\t\t");
        }
        for (int i = 0; i < 2_000; i++) {
            int year = 1990 + i % 37;
            rows.add("s\t" + (300_000 + i) + "\tEN| The Long Tide " + (i / 300 + 1) + "\t" + (i % 20) + "\thttp://images.provider.invalid/p/s" + i
                    + ".jpg\t7.2\t" + (now - (long) i * 7_200_000L) + "\t" + year + "\tA family keeps the harbour going.\t");
        }
        return rows;
    }
}
