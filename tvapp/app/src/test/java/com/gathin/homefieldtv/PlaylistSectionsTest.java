package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.broadcast.VodRows;
import com.gathin.homefieldtv.engine.CategorySet;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.PlaylistRows;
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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The family: "if I have multiple playlists, make them separated, similar to how TiviMate does it. Give me the option
 * to show and hide each playlist." Two made-up playlists (GuidePlaylistsTest.load: Riverside and Hilltop): the guide's
 * groups column a section for each, under its name, choosing one of its groups showing its channels; Search's channels
 * a row for each; Movies' categories one playlist's after the other's, each named for it. Show in Homefield off for one
 * takes it out of every list (the guide, the channels, Favourites, Search, the channel to play) and on brings it back at
 * once; the last one shown can't be hidden; with one playlist, no sections.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PlaylistSectionsTest {
    private Context app;
    private org.robolectric.android.controller.ActivityController<TvActivity> tv;
    private TvActivity a;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        Exec.inline = false;
        GuideScreen.forgetList();
        if (app != null) {
            GuideScreen.keepPlaylist(app, "");
            Library.get(app).clear();
            Sources.clear(app);
        }
    }

    private void start() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        GuidePlaylistsTest.load(app);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        a = tv.get();
        idle();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void press(int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 30, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private GuideScreen guide() {
        GuideScreen.forgetList();
        a.fromHome(new GuideScreen(a, null));
        idle();
        if (a.tabs().active()) a.tabs().leave();
        idle();
        return (GuideScreen) a.top();
    }

    private static List<String> playlists(List<Channel> l) {
        List<String> out = new ArrayList<>();
        for (Channel c : l) if (!out.contains(Library.playlistOf(c.key))) out.add(Library.playlistOf(c.key));
        return out;
    }

    @Test public void theGuidesColumnHasASectionForEachPlaylist() {
        start();
        GuideScreen g = guide();
        List<String> rows = g.groupsRows();
        // Everyone's lists first, then each playlist's name over its All channels and its own groups.
        int river = rows.indexOf("# Riverside"), hill = rows.indexOf("# Hilltop");
        assertTrue(rows.toString(), river >= 0 && hill > river);
        assertEquals("Favourites", rows.get(0));
        assertEquals("All channels", rows.get(river + 1));
        assertEquals("All channels", rows.get(hill + 1));
        assertTrue(rows.subList(river, hill).containsAll(Arrays.asList("UK | Entertainment", "UK | News")));
        assertTrue(rows.subList(hill, rows.size()).containsAll(Arrays.asList("Hilltop Sport", "Hilltop Kids")));
        assertFalse("Hilltop's groups only under Hilltop", rows.subList(river, hill).contains("Hilltop Sport"));
        // Down the column into Hilltop's Sport: Hilltop's channels.
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        for (int k = 0; k < 14 && !("group:Hilltop Sport".equals(g.groupsFocused()) && "p1".equals(g.groupsFocusedPlaylist())); k++) {
            press(KeyEvent.KEYCODE_DPAD_DOWN);
        }
        assertEquals("p1", g.playlistShown());
        assertEquals("group:Hilltop Sport", g.list());
        assertEquals(Arrays.asList("p1"), playlists(g.previewChannels()));
        // Riverside's All channels: Riverside's.
        for (int k = 0; k < 14 && !("all".equals(g.groupsFocused()) && "p0".equals(g.groupsFocusedPlaylist())); k++) {
            press(KeyEvent.KEYCODE_DPAD_UP);
        }
        assertEquals("p0", g.playlistShown());
        assertEquals(Arrays.asList("p0"), playlists(g.previewChannels()));
        assertEquals(3, g.previewChannels().size());
    }

    @Test public void searchAndMoviesBySection() {
        start();
        a.openSearch();
        idle();
        SearchScreen s = (SearchScreen) a.top();
        s.type("lantern");
        idle();
        List<String> rows = s.previewRows();
        assertTrue(rows.toString(), rows.contains("Channels · Riverside: r:1"));
        assertTrue(rows.toString(), rows.contains("Channels · Hilltop: p1:h:2"));
        // Movies: one playlist's categories after the other's, each under its name.
        List<VodRows.Cat> cats = Arrays.asList(new VodRows.Cat("p0", "Riverside", "Action", false, 5),
                new VodRows.Cat("p1", "Hilltop", "Drama", false, 4), new VodRows.Cat("p0", "Riverside", "Comedy", false, 3));
        List<String> labels = new ArrayList<>();
        for (CategorySet.Entry e : PlaylistRows.of(CategorySet.MOVIES, cats)) if (e.id.startsWith("cat.")) labels.add(e.title);
        assertEquals(Arrays.asList("Riverside · Action", "Riverside · Comedy", "Hilltop · Drama"), labels);
    }

    @Test public void hidingOneTakesItOutEverywhereShowingBringsItBack() {
        start();
        Library lib = Library.get(app);
        Channel meadow = null;
        for (Channel c : lib.playlist("p1").all) if (c.key.equals("p1:h:1")) meadow = c;
        lib.toggleFavourite(meadow);
        lib.watched(meadow);
        a.live.play(meadow);
        idle();
        assertTrue(Sources.setShown(app, "p1", false));
        PlaylistsShown.apply(a);
        idle();
        // Out of every list, the channel playing given way to one shown.
        assertEquals(Arrays.asList("p0"), playlists(lib.every()));
        assertEquals(Arrays.asList("p0"), playlists(lib.all()));
        assertTrue("out of Favourites", lib.list(Library.FAVOURITES, "").isEmpty());
        assertFalse(lib.recent(null).contains(meadow));
        assertEquals("p0", Library.playlistOf(a.live.channel().key));
        assertEquals("p0", Library.playlistOf(a.channelToPlay().key));
        GuideScreen g = guide();
        assertFalse(g.groupsRows().contains("# Hilltop"));
        assertEquals(1, Sources.visible(app).size());
        a.openSearch();
        idle();
        SearchScreen s = (SearchScreen) a.top();
        s.type("lantern");
        idle();
        for (String r : s.previewRows()) assertFalse(r, r.contains("p1:"));
        // The last one shown can't be hidden.
        assertFalse(Sources.setShown(app, "p0", false));
        // On again: back at once (nothing read again), its favourite with it.
        assertTrue(Sources.setShown(app, "p1", true));
        PlaylistsShown.apply(a);
        idle();
        assertEquals(Arrays.asList("p0", "p1"), playlists(lib.all()));
        assertEquals(1, lib.list(Library.FAVOURITES, "").size());
        g = guide();
        assertTrue(g.groupsRows().contains("# Hilltop"));
    }

    @Test public void onePlaylistNoSections() {
        start();
        Sources.setActive(app, "p0");
        GuideScreen g = guide();
        List<String> heads = new ArrayList<>();
        for (String r : g.groupsRows()) if (r.startsWith("# ") && !r.equals("# TV guide categories")) heads.add(r);
        assertEquals("its name over its lists, as before", Arrays.asList("# Riverside"), heads);
        assertEquals("All channels", g.groupsRows().get(g.groupsRows().indexOf("# Riverside") + 2));
        Sources.setActive(app, Sources.ALL);
    }
}
