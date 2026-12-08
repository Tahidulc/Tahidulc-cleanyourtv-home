package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The phone as the TV: every playlist in its provider's own order until the family changes it. An M3U as its file has
 * it; an Xtream account's categories as get_live_categories gives them and each one's channels by num; two playlists each
 * in its own order, never interleaved; a copy kept before the num counted put right as it is read; the family's sorting
 * over it. Every name made up.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ProviderOrderTest {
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
                + "#EXTINF:-1 tvg-chno=\"1\" group-title=\"Zebra News\",Alpha News\nhttp://p.invalid/3.ts\n";
        List<Channel> got = M3u.parse(new StringReader(m3u)).channels;
        assertEquals(Arrays.asList("Zulu News", "Bravo Sport", "Alpha News"), names(got));
        assertSame("never sorted by tvg-chno", got, Library.providerOrder(got));
    }

    @Test public void xtreamCategoriesComeAsTheApiGivesThemAndChannelsByNum() {
        Map<String, String> cats = new LinkedHashMap<>();
        cats.put("30", "Zebra Sport");
        cats.put("10", "Alpha News");
        // {stream_id, name, icon, guide id, category, num}: sent by stream id, numbered otherwise.
        List<String[]> rows = Arrays.asList(
                new String[]{"1", "News One", "", "", "10", "6"},
                new String[]{"2", "Sport Two", "", "", "30", "3"},
                new String[]{"3", "News Three", "", "", "10", "5"},
                new String[]{"4", "Sport Four", "", "", "30", "1"},
                new String[]{"5", "Sport Five", "", "", "30", "3"});
        Source s = new Source(Source.XTREAM, null, null, "http://provider.invalid", "family", "test");
        assertEquals(Arrays.asList("Sport Four", "Sport Two", "Sport Five", "News Three", "News One"),
                names(Library.channels(rows, cats, "http://provider.invalid", s, "ts")));
        // Some unnumbered: as the server sent them.
        List<String[]> plain = Arrays.asList(new String[]{"1", "Sport B", "", "", "30", ""}, new String[]{"2", "Sport A", "", "", "30", "2"});
        assertEquals(Arrays.asList("Sport B", "Sport A"), names(Library.channels(plain, cats, "http://provider.invalid", s, "ts")));
    }

    @Test public void twoPlaylistsEachInTheirOwnOrderAndAnOldCopyPutRight() {
        // As a copy kept before the num counted: the second playlist's channels as its server sent them.
        List<Channel> old = Arrays.asList(
                ch("x:5", "Copper One", "River Main", 9),
                ch("x:1", "Copper Two", "River Main", 2),
                ch("p1:x:1", "Meadow Sport", "Hill Sport", 3),
                ch("p1:x:2", "Orchard Kids", "Hill Sport", 1),
                ch("p1:x:4", "Acorn Films", "Hill Films", 4));
        List<Channel> fixed = Library.providerOrder(old);
        // Each playlist on its own: the first's own num order, then the second's; never one's among the other's.
        assertEquals(Arrays.asList("Copper Two", "Copper One", "Orchard Kids", "Meadow Sport", "Acorn Films"), names(fixed));
        assertSame("nothing more to put right", fixed, Library.providerOrder(fixed));
        // The same channel in both made one: each playlist's channels stay where its provider has them.
        List<Channel> merged = Library.merged(new ArrayList<>(Arrays.asList(
                ch("x:1", "Lantern One", "River Main", 1), ch("x:2", "Harbour News", "River Main", 2),
                ch("p1:x:1", "Orchard Kids", "Hill Sport", 1), ch("p1:x:2", "Lantern One", "Hill Sport", 2),
                ch("p1:x:3", "Meadow Sport", "Hill Sport", 3))));
        assertEquals(Arrays.asList("Lantern One", "Harbour News", "Orchard Kids", "Meadow Sport"), names(merged));
        assertEquals("p1:x:2", merged.get(0).alternates.get(0).key);
    }

    @Test public void thePlaylistsOrderUnlessTheFamilyChoseAnother() {
        Integer[] places = {0, 1, 2};
        String[] names = {"zulu", "alpha", "mike"};
        int[] numbers = {3, 1, 2}, manual = {1, 2, 0};
        assertArrayEquals(places, ChannelEdits.sorted(places, ChannelEdits.PLAYLIST, names, numbers, manual));
        assertArrayEquals(new Integer[]{1, 2, 0}, ChannelEdits.sorted(places, ChannelEdits.NAME, names, numbers, manual));
        assertArrayEquals(new Integer[]{2, 0, 1}, ChannelEdits.sorted(places, ChannelEdits.MANUAL, names, numbers, manual));
        // Categories: the provider's order unless the family arranged their own.
        List<String> groups = Arrays.asList("Zebra", "Alpha", "Middle");
        assertEquals(groups, Groups.arrange(groups, Collections.<String>emptyList()));
        assertEquals(Arrays.asList("Middle", "Zebra", "Alpha"), Groups.arrange(groups, Collections.singletonList("Middle")));
    }
}
