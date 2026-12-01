package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Lineup;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The TV guide with two playlists, one at a time (the family: "make sure you separate playlists rather than combining
 * them as one"): each playlist's own channels, groups and numbers, never one merged list (a channel both have is each
 * one's own copy in it); the playlist's name at the top of the groups column chooses (OK lists them, Left and Right go
 * through them), in place; the choice kept on the TV; at first the playlist of the channel playing. Favourites stay
 * everyone's, each channel's playlist named; Search from the guide looks in the playlist shown. Every name invented.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class GuidePlaylistsTest {
    private Context app;
    private org.robolectric.android.controller.ActivityController<TvActivity> tv;
    private TvActivity a;
    private GuideScreen guide;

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

    /**
     * Two playlists: Riverside (p0) and Hilltop (p1, its keys "p1:"), both with Lantern One HD (Hilltop's made one with
     * Riverside's for the other screens), each with channels of its own in groups of its own.
     */
    static void load(Context app) {
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        Sources.put(app, "p1", "Hilltop", new Source(Source.XTREAM, null, null, "http://other.invalid:8080", "family", "test"));
        long now = System.currentTimeMillis(), half = 30 * 60_000L, from = now - now % half - 2 * half;
        String[][] chans = {
                {"r:1", "Lantern One HD", "UK | Entertainment"}, {"r:2", "Harbour News", "UK | News"}, {"r:3", "Copper Drama", "UK | Entertainment"},
                {"p1:h:1", "Meadow Sport HD", "Hilltop Sport"}, {"p1:h:2", "Lantern One HD", "Hilltop Favourites"},
                {"p1:h:3", "Orchard Kids", "Hilltop Kids"}};
        List<Channel> list = new ArrayList<>();
        Map<String, Guide.Schedule> g = new HashMap<>();
        for (int i = 0; i < chans.length; i++) {
            Channel c = new Channel(chans[i][0], chans[i][1], chans[i][2], "", "http://provider.invalid/live/" + i + ".ts", "", null, null, 0);
            list.add(c);
            long[] st = new long[10], en = new long[10];
            for (int k = 0; k < 10; k++) {
                st[k] = from + k * half;
                en[k] = st[k] + half;
            }
            g.put(c.key, MadeUpGuide.schedule(st, en));
        }
        Library.get(app).useForPreview(list, g);
    }

    private void open() {
        Exec.inline = true;
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        a = tv.get();
        idle();
        a.fromHome(new GuideScreen(a, null));
        idle();
        if (a.tabs().active()) a.tabs().leave();
        idle();
        guide = (GuideScreen) a.top();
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

    private static Set<String> playlists(List<Channel> l) {
        Set<String> out = new HashSet<>();
        for (Channel c : l) out.add(Library.playlistOf(c.key));
        return out;
    }

    private static List<String> keys(List<Channel> l) {
        List<String> out = new ArrayList<>();
        for (Channel c : l) out.add(c.key);
        return out;
    }

    /** Up the groups column to its heading, the playlist's name. */
    private void toHeading() {
        toGroup("playlist");
    }

    /** Up the groups column to the row tagged tag (the heading "playlist", "fav", "all"). */
    private void toGroup(String tag) {
        if (guide.area() != 1) press(KeyEvent.KEYCODE_DPAD_LEFT);
        for (int k = 0; k < 12 && !tag.equals(guide.groupsFocused()); k++) press(KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(tag, guide.groupsFocused());
        assertEquals(1, guide.area());
    }

    @Test public void eachPlaylistItsOwnChannels() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        load(app);
        Library lib = Library.get(app);
        // The other screens keep the one list (Lantern One HD once, Hilltop's copy behind Riverside's).
        assertEquals(5, lib.all().size());
        List<Channel> river = lib.playlist("p0").all, hill = lib.playlist("p1").all;
        assertEquals(java.util.Arrays.asList("r:1", "r:2", "r:3"), keys(river));
        assertEquals("Hilltop's own, its copy of Lantern One HD too", new HashSet<>(java.util.Arrays.asList("p1:h:1", "p1:h:2", "p1:h:3")),
                new HashSet<>(keys(hill)));
        assertEquals("its own groups", new HashSet<>(java.util.Arrays.asList("Hilltop Sport", "Hilltop Favourites", "Hilltop Kids")),
                new HashSet<>(lib.playlist("p1").groups));
        assertEquals(java.util.Arrays.asList("UK | Entertainment", "UK | News"), lib.playlist("p0").groups);
        // Its own numbers: its place in it (none given).
        Lineup l = lib.playlistLineup("p1", null, null);
        for (int i = 0; i < l.channels.size(); i++) assertTrue(l.numberAt(i) >= 1 && l.numberAt(i) <= 3);
        assertEquals(l.channels.get(l.indexOfNumber(1)).key, "p1:h:1");
        // A group's: only its playlist's.
        assertEquals(java.util.Arrays.asList("r:1", "r:3"), keys(lib.playlistLineup("p0", "UK | Entertainment", null).channels));
        assertTrue(lib.playlistLineup("p0", "Hilltop Sport", null).channels.isEmpty());
        // Search from the guide on Hilltop finds Hilltop's copy alone.
        assertEquals(java.util.Collections.singletonList("p1:h:2"), keys(SearchScreen.inPlaylist(lib.playlist("p1"), "lantern", 10)));
    }

    @Test public void theGuideShowsOneSwitchesAndRemembers() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        GuideScreen.keepPlaylist(app, "");
        load(app);
        open();
        // At first the playlist of the channel playing (Riverside's, the first).
        String first = guide.playlistShown();
        assertTrue(first, first.equals("p0") || first.equals("p1"));
        Channel playing = a.live.channel();
        if (playing != null) assertEquals(Library.playlistOf(playing.key), first);
        assertEquals(java.util.Collections.singleton(first), playlists(guide.previewChannels()));
        String other = first.equals("p0") ? "p1" : "p0";

        // Right on the playlist's name: the other one, in place, its own channels and groups.
        toHeading();
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(other, guide.playlistShown());
        assertEquals(1, guide.area());
        assertEquals("kept on the TV", other, GuideScreen.keptPlaylist(app));
        // Down past Favourites (everyone's) to All channels: the other playlist's own.
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("all", guide.list());
        assertEquals(java.util.Collections.singleton(other), playlists(guide.previewChannels()));
        assertEquals(3, guide.previewChannels().size());
        // Left on its name: back again.
        toHeading();
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(first, guide.playlistShown());

        // OK on its name: the playlists listed, the other chosen.
        guide.ok();
        assertTrue("the playlists' list", guide.menuOpen());
        // The other one: down from the first, up from the second.
        press(first.equals("p0") ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP);
        guide.ok();
        assertFalse(guide.menuOpen());
        assertEquals(other, guide.playlistShown());
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("all", guide.list());
        assertEquals(java.util.Collections.singleton(other), playlists(guide.previewChannels()));

        // Kept on the TV; but a new guide opens on the channel playing's own playlist, its group and its row.
        assertEquals(other, GuideScreen.keptPlaylist(app));
        GuideScreen.forgetList();
        a.fromHome(new GuideScreen(a, null));
        idle();
        guide = (GuideScreen) a.top();
        Channel on = a.live.channel();
        assertEquals("the channel playing's", Library.playlistOf(on.key), guide.playlistShown());
        assertEquals("group:" + on.group, guide.list());
        assertEquals(on.key, guide.focusedChannel().key);
    }

    @Test public void favouritesStayEveryonesEachNamed() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        GuideScreen.keepPlaylist(app, "p1");
        load(app);
        Library lib = Library.get(app);
        // Hilltop's own copy of Lantern One HD, and a Riverside channel, made favourites.
        Channel hillLantern = null;
        for (Channel c : lib.playlist("p1").all) if (c.key.equals("p1:h:2")) hillLantern = c;
        lib.toggleFavourite(hillLantern);
        lib.toggleFavourite(lib.byKey("r:2"));
        assertEquals(new HashSet<>(java.util.Arrays.asList("p1:h:2", "r:2")), new HashSet<>(keys(lib.list(Library.FAVOURITES, ""))));
        open();
        assertTrue(guide.playlistShown() != null);
        // To Favourites in the groups column: both playlists' favourites, each named.
        toGroup("fav");
        assertEquals("fav", guide.list());
        assertEquals(2, guide.previewChannels().size());
        Set<String> named = new HashSet<>();
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        named.add(guide.previewBand().from);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        named.add(guide.previewBand().from);
        assertEquals(new HashSet<>(java.util.Arrays.asList("Riverside", "Hilltop")), named);
        // Back on all channels: none named (one playlist).
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("all", guide.list());
        assertEquals("", guide.previewBand().from);
    }

    @Test public void onePlaylistAsBefore() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        load(app);
        Sources.setActive(app, "p0");
        Library lib = Library.get(app);
        open();
        assertNull("one playlist in use: nothing to choose", guide.playlistShown());
        // On the channel's own group (the one playing), as one playlist has it.
        Channel on = a.live.channel();
        assertEquals("group:" + on.group, guide.list());
        assertEquals(lib.group(on.group).channels.size(), guide.previewChannels().size());
        Sources.setActive(app, Sources.ALL);
    }
}
