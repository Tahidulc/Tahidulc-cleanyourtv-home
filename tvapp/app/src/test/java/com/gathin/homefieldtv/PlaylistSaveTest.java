package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.broadcast.PlaylistStatus;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.PlaylistWorld;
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
import java.util.List;

/**
 * A playlist's login saved from the TV's edit page, and a problem told while the app is open, against a made-up
 * provider on this machine (PlaylistWorld): a login that doesn't work changes nothing until the family says to save
 * it anyway; one that works is saved and its channels read; a playlist that can't be refreshed is told in a notice,
 * once, and one met while the app is out of sight waits for it to come back.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PlaylistSaveTest {
    private PlaylistWorld w;
    private Context app;
    private Library lib;
    private ActivityController<TvActivity> tv;
    private long now;

    @Before public void setUp() throws Exception {
        w = PlaylistWorld.withScreens();
        app = w.app;
        assertSame("the library is this test's own", RuntimeEnvironment.getApplication(), app);
        lib = Library.get(app);
        now = System.currentTimeMillis();
        // Sofa TV (an Xtream login, 6 channels) and Garden (an M3U list, 4), both read before the app opens.
        w.serveXtream("sofa", "cushion", 1, "Active", now / 1000 + 200L * 86400, "Sofa", 6);
        w.serveM3u("/garden.m3u", "Garden", 4);
        Sources.put(app, "", "Sofa TV", w.xtream("sofa", "cushion"));
        Sources.put(app, "", "Garden", w.m3u("/garden.m3u"));
        lib.refresh(null);
        settle();
        assertEquals("status: " + lib.status(), 10, lib.count());
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        settle();
    }

    @After public void tearDown() throws Exception {
        PlaylistNotice.inTests = false;
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        GuideScreen.forgetList();
        w.close();
    }

    /** Until the reads are over and what they handed to the main thread (and the screens' moves) has run. */
    private void settle() throws Exception {
        for (int i = 0; i < 4; i++) {
            w.waitIdle();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private void press(int code) throws Exception {
        long t = SystemClock.uptimeMillis();
        tv.get().dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        tv.get().dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        settle();
    }

    private SettingsScreen open(String page) throws Exception {
        TvActivity a = tv.get();
        a.push(new SettingsScreen(a, page));
        settle();
        return (SettingsScreen) a.top();
    }

    private static RowList.Row row(List<RowList.Row> rows, String tag) {
        for (RowList.Row r : rows) if (tag.equals(r.tag)) return r;
        return null;
    }

    private void save(SettingsScreen set, String page) throws Exception {
        set.chosen(null, row(set.rows(page), "do:save"));
        settle();
    }

    @Test public void aLoginThatIsRefusedIsAskedAboutBeforeItIsKept() throws Exception {
        String page = "playlist.edit:p0";
        SettingsScreen set = open(page);
        set.rows(page);
        // The password typed wrongly: the server says no.
        w.serveXtream("sofa", "wrong-word", 0, "", 0, "Sofa", 0);
        set.previewTyped("pe:pass", "wrong-word");
        save(set, page);
        assertTrue("asked before anything is kept", set.asking());
        assertEquals("cushion", Sources.get(app, "p0").source.pass);
        assertEquals(PlaylistStatus.OK, PlaylistStatus.kept(app, "p0").state);
        // Keep it as it was (the answer the remote starts on): nothing changes, the page stays with what was typed.
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(set.asking());
        assertTrue(set.on(page));
        assertEquals("cushion", Sources.get(app, "p0").source.pass);
        String words = "";
        for (RowList.Row r : set.rows(page)) words += r.title + "\n" + r.value + "\n";
        assertTrue(words, words.contains("The login was refused. The server didn't accept it."));
        assertFalse(words, words.contains("wrong-word") || words.contains("cushion"));
        // Save changes again, and this time Save it anyway.
        save(set, page);
        assertTrue(set.asking());
        press(KeyEvent.KEYCODE_DPAD_UP);
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(set.asking());
        Sources.Entry e = Sources.get(app, "p0");
        assertEquals("wrong-word", e.source.pass);
        assertEquals("the same playlist", "Sofa TV", e.name);
        assertTrue("back on the playlist's page", set.on("playlist:p0"));
        // They know: it is refused in Settings, and no notice repeats it.
        PlaylistStatus.Kept k = PlaylistStatus.kept(app, "p0");
        assertEquals(PlaylistStatus.REFUSED, k.state);
        assertFalse(PlaylistStatus.tell(k));
        assertEquals("its channels are still listed", 10, lib.count());
        assertTrue(row(set.rows("playlists"), "page:playlist:p0").dot);
        // The right password typed again: checked, it works, saved and read.
        set.open(page);
        settle();
        set.rows(page);
        set.previewTyped("pe:pass", "cushion");
        save(set, page);
        assertFalse(set.asking());
        assertEquals("cushion", Sources.get(app, "p0").source.pass);
        assertTrue(set.on("playlist:p0"));
        assertEquals("Saved. The login works.", ShadowToast.getTextOfLatestToast());
        k = PlaylistStatus.kept(app, "p0");
        assertEquals(PlaylistStatus.OK, k.state);
        assertFalse(row(set.rows("playlists"), "page:playlist:p0").dot);
        assertEquals(10, lib.count());
    }

    @Test public void aPlaylistThatCannotBeRefreshedIsToldOnceWhileTheAppIsOpen() throws Exception {
        PlaylistNotice.inTests = true;
        assertNull("nothing to tell yet", PlaylistNotice.shown());
        // Garden's list goes from its address; the playlists are read again.
        w.http.remove("/garden.m3u");
        lib.refresh(null);
        settle();
        PlaylistNotice n = PlaylistNotice.shown();
        assertNotNull(n);
        assertTrue(n.showing(), n.showing().startsWith("Couldn't refresh Garden: the server answered with an error. Still showing the channels from "));
        assertFalse(n.showing(), n.showing().contains("garden.m3u") || n.showing().contains("127.0.0.1"));
        assertFalse("noted as told", PlaylistStatus.tell(PlaylistStatus.kept(app, "p1")));
        assertFalse("it takes no focus", n.isFocusable());
        // After its time it goes by itself.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlaylistNotice.SHOW_MS + 200));
        assertEquals("", n.showing());
        // The next refresh fails the same way: nothing more is said.
        lib.refresh(null);
        settle();
        assertEquals("", n.showing());
        // Settings says it for as long as it lasts.
        SettingsScreen set = open("playlists");
        RowList.Row garden = row(set.rows("playlists"), "page:playlist:p1");
        assertTrue(garden.dot);
        assertTrue(garden.value, garden.value.startsWith("Couldn't refresh: the server answered with an error  ·  Channels from "));
    }

    @Test public void aProblemMetWhileTheAppIsOutOfSightWaitsForIt() throws Exception {
        PlaylistNotice.inTests = true;
        tv.pause();
        w.serveXtream("sofa", "cushion", 0, "", 0, "Sofa", 0);
        lib.refresh(null);
        settle();
        assertNull(PlaylistNotice.shown());
        assertTrue("still to tell", PlaylistStatus.tell(PlaylistStatus.kept(app, "p0")));
        // The app comes back: told a few moments after.
        tv.resume();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(4_200));
        settle();
        PlaylistNotice n = PlaylistNotice.shown();
        assertNotNull(n);
        assertEquals("The login for Sofa TV was refused. It may have changed: edit it in Settings.", n.showing());
        assertFalse(PlaylistStatus.tell(PlaylistStatus.kept(app, "p0")));
    }
}
