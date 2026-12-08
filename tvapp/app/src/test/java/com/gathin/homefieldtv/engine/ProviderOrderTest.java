package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

import android.content.Context;

import com.gathin.homefieldtv.prefs.Categories;
import com.gathin.homefieldtv.prefs.ChannelEdits;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every playlist in its provider's own order until the family changes it: an M3U as its file has it; an Xtream account's
 * categories as get_live_categories gives them and each one's channels by num; two playlists each in its own order (one
 * never among the other's, nor moved to where the other has the same channel); the family's sorting and Move channel
 * over it; and the order kept through the disk copy (an old copy put right as it is read) and a refresh. Every name made up.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ProviderOrderTest {
    private Context app;

    @Before public void fresh() {
        // The Library is made once: its own context (another test may have made it).
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        app.getSharedPreferences("channel_edits", Context.MODE_PRIVATE).edit().clear().commit();
        app.getSharedPreferences("live_groups", Context.MODE_PRIVATE).edit().clear().commit();
        ChannelEdits.forget();
        Categories.forget();
        Exec.inline = true;
    }

    @After public void after() {
        Library.get(app).clear();
        Sources.clear(app);
        fresh();
        Exec.inline = false;
    }

    private static List<String> names(List<Channel> l) {
        List<String> out = new ArrayList<>();
        for (Channel c : l) out.add(c.name);
        return out;
    }

    private static Channel ch(String key, String name, String group, int num) {
        return new Channel(key, name, group, "", "http://provider.invalid/" + key + ".ts", "", null, null, num);
    }

    @Test public void anM3uKeepsItsFilesOrder() throws Exception {
        String m3u = "#EXTM3U\n"
                + "#EXTINF:-1 tvg-chno=\"9\" group-title=\"Zebra News\",Zulu News\nhttp://p.invalid/1.ts\n"
                + "#EXTINF:-1 tvg-chno=\"2\" group-title=\"Alpha Sport\",Bravo Sport\nhttp://p.invalid/2.ts\n"
                + "#EXTINF:-1 tvg-chno=\"1\" group-title=\"Zebra News\",Alpha News\nhttp://p.invalid/3.ts\n"
                + "#EXTINF:-1 group-title=\"Alpha Sport\",Able Sport\nhttp://p.invalid/4.ts\n";
        List<Channel> got = M3u.parse(new StringReader(m3u)).channels;
        assertEquals(Arrays.asList("Zulu News", "Bravo Sport", "Alpha News", "Able Sport"), names(got));
        // Its numbers say nothing of its order: the file's stays (an M3U is never sorted by tvg-chno).
        assertSame(got, Library.providerOrder(got));
        Lists.Index ix = new Lists.Index(got);
        assertEquals(Arrays.asList("Zebra News", "Alpha Sport"), ix.groups);
        Lists l = new Lists(ix, com.gathin.homefieldtv.prefs.Shown.filter(app));
        assertEquals(Arrays.asList("Zulu News", "Bravo Sport", "Alpha News", "Able Sport"), names(l.all));
        assertEquals(Arrays.asList("Zulu News", "Alpha News"), names(l.groups.get("Zebra News")));
    }

    @Test public void xtreamCategoriesComeAsTheApiGivesThemAndChannelsByNum() {
        Map<String, String> cats = new LinkedHashMap<>();
        cats.put("30", "Zebra Sport");
        cats.put("10", "Alpha News");
        cats.put("20", "Middle Kids");
        // {stream_id, name, icon, guide id, category, num, archive, its days}: sent by stream id, numbered otherwise.
        List<String[]> rows = Arrays.asList(
                new String[]{"1", "Kids One", "", "", "20", "7", "", ""},
                new String[]{"2", "News Two", "", "", "10", "5", "", ""},
                new String[]{"3", "Sport Three", "", "", "30", "3", "", ""},
                new String[]{"4", "News Four", "", "", "10", "4", "", ""},
                new String[]{"5", "Sport Five", "", "", "30", "1", "", ""},
                new String[]{"6", "Sport Six", "", "", "30", "3", "", ""},
                new String[]{"7", "Lost Seven", "", "", "99", "2", "", ""});
        Source s = new Source(Source.XTREAM, null, null, "http://provider.invalid", "family", "test");
        List<Channel> got = Library.channels(rows, cats, "http://provider.invalid", s, "ts", "");
        // The API's category order (not by name, not as the streams first name them); in each, by num (the same num as
        // sent); a stream in a category the API didn't list after them all.
        assertEquals(Arrays.asList("Sport Five", "Sport Three", "Sport Six", "News Four", "News Two", "Kids One", "Lost Seven"),
                names(got));
        // An account that leaves channels unnumbered: as the server sent them.
        List<String[]> plain = Arrays.asList(
                new String[]{"1", "Sport B", "", "", "30", "0", "", ""},
                new String[]{"2", "Sport A", "", "", "30", "5", "", ""},
                new String[]{"3", "News C", "", "", "10", "", "", ""});
        assertEquals(Arrays.asList("Sport B", "Sport A", "News C"), names(Library.channels(plain, cats, "http://provider.invalid", s, "ts", "")));
    }

    /** Two playlists: Riverside (p0, an M3U) and Hilltop (p1, Xtream), both with Lantern One (made one for the other screens). */
    private Library two() {
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.M3U, "http://provider.invalid/r.m3u", null, null, null, null));
        Sources.put(app, "p1", "Hilltop", new Source(Source.XTREAM, null, null, "http://other.invalid:8080", "family", "test"));
        List<Channel> list = Arrays.asList(
                ch("r|Lantern One", "Lantern One", "River Main", 0),
                ch("r|Copper Drama", "Copper Drama", "River Main", 0),
                ch("r|Harbour News", "Harbour News", "River News", 0),
                // Hilltop's, out of num order as a copy kept before the num counted would have them.
                ch("p1:x:1", "Meadow Sport", "Hill Sport", 3),
                ch("p1:x:2", "Orchard Kids", "Hill Sport", 1),
                ch("p1:x:3", "Lantern One", "Hill Sport", 2),
                ch("p1:x:4", "Acorn Films", "Hill Films", 4));
        Library lib = Library.get(app);
        lib.useForPreview(list, Collections.emptyMap());
        return lib;
    }

    @Test public void twoPlaylistsEachKeepTheirOwnOrder() {
        Library lib = two();
        // Each playlist after the other, never interleaved; Hilltop's by its num.
        assertEquals(Arrays.asList("Lantern One", "Copper Drama", "Harbour News", "Orchard Kids", "Meadow Sport", "Acorn Films"),
                names(lib.all()));
        // Hilltop alone (the guide's section): its own Lantern One where Hilltop has it, not first where Riverside has it.
        Library.Playlist hill = lib.playlist("p1");
        assertEquals(Arrays.asList("Orchard Kids", "Lantern One", "Meadow Sport", "Acorn Films"), names(hill.all));
        assertEquals("p1:x:3", hill.all.get(1).key);
        assertEquals(Arrays.asList("Hill Sport", "Hill Films"), hill.groups);
        assertEquals(Arrays.asList("Lantern One", "Copper Drama", "Harbour News"), names(lib.playlist("p0").all));
        // The guide's list is that very order, a group's too.
        assertEquals(names(hill.all), names(lib.playlistLineup("p1", null, null).channels));
        assertEquals(Arrays.asList("Orchard Kids", "Lantern One", "Meadow Sport"), names(lib.playlistLineup("p1", "Hill Sport", null).channels));
        // Channel up and down through the playing channel's playlist as it shows, round at its ends, never into the other.
        Channel lantern = hill.all.get(1);
        assertEquals("Meadow Sport", lib.step(lantern, 1).name);
        assertEquals("Orchard Kids", lib.step(lantern, -1).name);
        assertEquals("Orchard Kids", lib.step(hill.all.get(3), 1).name);
        Channel copper = lib.playlist("p0").all.get(1);
        assertEquals("Harbour News", lib.step(copper, 1).name);
        assertEquals("Lantern One", lib.step(lib.playlist("p0").all.get(2), 1).name);
    }

    @Test public void theFamilysOwnSortingAndMovesComeFirst() {
        Library lib = two();
        // Channels sorting: By name, over the provider's.
        ChannelEdits.setSort(app, ChannelEdits.NAME);
        assertEquals(Arrays.asList("Acorn Films", "Lantern One", "Meadow Sport", "Orchard Kids"), names(lib.playlist("p1").all));
        assertEquals("Acorn Films", lib.playlist("p1").all.get(0).name);
        // Back to the playlist's order: the provider's again.
        ChannelEdits.setSort(app, ChannelEdits.PLAYLIST);
        assertEquals(Arrays.asList("Orchard Kids", "Lantern One", "Meadow Sport", "Acorn Films"), names(lib.playlist("p1").all));
        // Move channel in Hilltop's Hill Sport (its own copies' keys): that group in the family's order from then on.
        List<Channel> sport = lib.playlistLineup("p1", "Hill Sport", null).channels;
        List<Channel> moved = new ArrayList<>(Arrays.asList(sport.get(2), sport.get(0), sport.get(1)));
        ChannelEdits.order(app, ChannelEdits.keys(moved));
        Categories.setSort(app, "Hill Sport", ChannelEdits.MANUAL);
        assertEquals(Arrays.asList("Meadow Sport", "Orchard Kids", "Lantern One"), names(lib.playlistLineup("p1", "Hill Sport", null).channels));
        // The other playlist and the other groups as their providers have them.
        assertEquals(Arrays.asList("Lantern One", "Copper Drama", "Harbour News"), names(lib.playlist("p0").all));
        assertEquals(Arrays.asList("Acorn Films"), names(lib.playlistLineup("p1", "Hill Films", null).channels));
        // The same moves kept for a refresh (the provider's channels as they come again).
        two();
        assertEquals(Arrays.asList("Meadow Sport", "Orchard Kids", "Lantern One"), names(lib.playlistLineup("p1", "Hill Sport", null).channels));
    }

    @Test public void theOrderSurvivesTheDiskCopyAndAnOldCopyIsPutRight() throws Exception {
        // A copy written before the num counted: Hilltop's channels as the server sent them.
        List<Channel> old = Arrays.asList(
                ch("r|Lantern One", "Lantern One", "River Main", 0),
                ch("p1:x:1", "Meadow Sport", "Hill Sport", 3),
                ch("p1:x:2", "Orchard Kids", "Hill Sport", 1),
                ch("p1:x:4", "Acorn Films", "Hill Films", 4));
        File f = new File(app.getCacheDir(), "order-channels.bin");
        ChannelCopy.write(f, 7, "fp", "", 1L, "", old, new Lists.Index(old));
        ChannelCopy.Got got = ChannelCopy.read(f, 7, "fp", "");
        assertNotNull(got);
        assertEquals(Arrays.asList("Lantern One", "Meadow Sport", "Orchard Kids", "Acorn Films"), names(got.raw));
        List<Channel> fixed = Library.providerOrder(got.raw);
        assertEquals(Arrays.asList("Lantern One", "Orchard Kids", "Meadow Sport", "Acorn Films"), names(fixed));
        // Written in the provider's order, read back the same, and nothing more to put right.
        ChannelCopy.write(f, 7, "fp", "", 1L, "", fixed, new Lists.Index(fixed));
        ChannelCopy.Got again = ChannelCopy.read(f, 7, "fp", "");
        assertNotNull(again);
        assertEquals(names(fixed), names(again.raw));
        assertNotNull("the lists as they were, read at once", again.mains);
        assertEquals(names(fixed), names(again.mains));
        assertSame(again.raw, Library.providerOrder(again.raw));
    }
}
