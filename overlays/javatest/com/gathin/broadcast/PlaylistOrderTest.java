package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The playlists' order (PlaylistOrder): the order they were added in, one moved, and the family's order taken here. */
public class PlaylistOrderTest {
    private static List<String> ids(String... ids) {
        return Arrays.asList(ids);
    }

    @Test public void anIdsNumberIsTheOrderItWasAddedIn() {
        assertEquals(0, PlaylistOrder.number("p0"));
        assertEquals(12, PlaylistOrder.number("p12"));
        assertEquals(Integer.MAX_VALUE, PlaylistOrder.number("new"));
        assertEquals(Integer.MAX_VALUE, PlaylistOrder.number("p"));
        assertEquals(Integer.MAX_VALUE, PlaylistOrder.number(""));
        assertEquals(Integer.MAX_VALUE, PlaylistOrder.number(null));
    }

    @Test public void theOrderAddedIsFoundHoweverTheyAreListed() {
        // Listed p2, p0, p10, p1: read as p0, p1, p2, p10 (by number, not by letters).
        assertArrayEquals(new int[]{1, 3, 0, 2}, PlaylistOrder.added(ids("p2", "p0", "p10", "p1")));
        assertArrayEquals(new int[]{0, 1, 2}, PlaylistOrder.added(ids("p0", "p1", "p2")));
        assertArrayEquals(new int[]{0}, PlaylistOrder.added(ids("p4")));
        assertArrayEquals(new int[0], PlaylistOrder.added(Collections.<String>emptyList()));
        // Any other kind of id comes last, as it was.
        assertArrayEquals(new int[]{2, 0, 1}, PlaylistOrder.added(ids("odd", "other", "p3")));
    }

    @Test public void oneIsMovedAndTheOthersCloseUp() {
        List<String> list = ids("p0", "p1", "p2", "p3");
        assertEquals(ids("p1", "p0", "p2", "p3"), PlaylistOrder.moved(list, 0, 1));
        assertEquals(ids("p0", "p1", "p3", "p2"), PlaylistOrder.moved(list, 3, 2));
        assertEquals(ids("p3", "p0", "p1", "p2"), PlaylistOrder.moved(list, 3, 0));
        // Past either end: it stops at the end.
        assertEquals(ids("p1", "p2", "p3", "p0"), PlaylistOrder.moved(list, 0, 9));
        assertEquals(ids("p2", "p0", "p1", "p3"), PlaylistOrder.moved(list, 2, -4));
        // Nothing to move: the list as it was, and the one given is never changed.
        assertEquals(list, PlaylistOrder.moved(list, 7, 0));
        assertEquals(list, PlaylistOrder.moved(list, 1, 1));
        assertEquals(ids("p0", "p1", "p2", "p3"), list);
    }

    private static Map<String, String> keys(String... pairs) {
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) out.put(pairs[i], pairs[i + 1]);
        return out;
    }

    @Test public void theFamilysOrderIsTakenByThePlaylistsItNames() {
        Map<String, String> keys = keys("p0", "pl:a", "p1", "pl:b", "p2", "pl:c");
        assertEquals(ids("p2", "p0", "p1"), PlaylistOrder.arranged(ids("p0", "p1", "p2"), keys, ids("pl:c", "pl:a", "pl:b")));
        // The same order already: as it was.
        assertEquals(ids("p0", "p1", "p2"), PlaylistOrder.arranged(ids("p0", "p1", "p2"), keys, ids("pl:a", "pl:b", "pl:c")));
    }

    @Test public void aPlaylistOnlyThisDeviceHasStaysWhereItIs() {
        // p1 is this device's own (the family's order doesn't name it): the others change places around it.
        Map<String, String> keys = keys("p0", "pl:a", "p1", "pl:mine", "p2", "pl:c", "p3", "pl:d");
        assertEquals(ids("p3", "p1", "p2", "p0"), PlaylistOrder.arranged(ids("p0", "p1", "p2", "p3"), keys, ids("pl:d", "pl:c", "pl:a")));
        // One the family names that this device doesn't have changes nothing here.
        assertEquals(ids("p2", "p1", "p0", "p3"),
                PlaylistOrder.arranged(ids("p0", "p1", "p2", "p3"), keys, ids("pl:c", "pl:gone", "pl:a", "pl:d")));
        // An order that names none of them: as it was.
        assertEquals(ids("p0", "p1", "p2", "p3"), PlaylistOrder.arranged(ids("p0", "p1", "p2", "p3"), keys, ids("pl:x", "pl:y")));
        assertEquals(ids("p0", "p1"), PlaylistOrder.arranged(ids("p0", "p1"), keys, Collections.<String>emptyList()));
    }

    @Test public void twoWithOneNameStayAsTheyWere() {
        // The same playlist added twice has one name among the family: neither is lost, and they keep their own order.
        Map<String, String> keys = keys("p0", "pl:a", "p1", "pl:b", "p2", "pl:a");
        List<String> out = PlaylistOrder.arranged(ids("p0", "p1", "p2"), keys, ids("pl:b", "pl:a"));
        assertEquals(ids("p1", "p0", "p2"), out);
    }

    @Test public void anOrderIsOnlyTakenOfTheVerySamePlaylists() {
        assertTrue(PlaylistOrder.same(ids("p0", "p1", "p2"), ids("p2", "p0", "p1")));
        assertTrue(PlaylistOrder.same(Collections.<String>emptyList(), Collections.<String>emptyList()));
        assertFalse(PlaylistOrder.same(ids("p0", "p1"), ids("p0", "p1", "p2")));
        assertFalse(PlaylistOrder.same(ids("p0", "p1", "p2"), ids("p0", "p1", "p3")));
        assertFalse(PlaylistOrder.same(ids("p0", "p1", "p1"), ids("p0", "p1", "p1")));
        assertFalse(PlaylistOrder.same(ids("p0", "p0", "p1"), ids("p0", "p1", "p2")));
        assertFalse(PlaylistOrder.same(null, ids("p0")));
    }
}
