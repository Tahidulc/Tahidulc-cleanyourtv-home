package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** The Live TV tab opens on the category chosen last, while the playlist still has it. */
public class LastWatchTest {
    private final List<String> groups = Arrays.asList("UK | Sports", "UK | Entertainment", "Bangla");

    @Test public void theTabsOwnCategoriesAlwaysOpen() {
        assertTrue(LastWatch.known(Library.ALL, groups));
        assertTrue(LastWatch.known(Library.FAVOURITES, groups));
        assertTrue(LastWatch.known(Library.RECENT, groups));
        assertTrue(LastWatch.known(SportGuide.GROUP, groups));
        assertTrue(LastWatch.known(Library.ALL, null));
    }

    @Test public void aPlaylistGroupOpensWhileItIsThere() {
        assertTrue(LastWatch.known("UK | Sports", groups));
        assertFalse(LastWatch.known("US | News", groups));
        assertFalse(LastWatch.known("Bangla", null));
        assertFalse(LastWatch.known(null, groups));
    }

    // ---- the row the guide was left on (back from another section: "the last channel I was on with the same category
    // I'm on in the same playlist") -----------------------------------------------------------------------------------

    @Test public void theRowKeptIsOpenedOnAgainOnlyInThePlaylistItWasIn() {
        // The same playlist still in use: the row it was left on.
        assertEquals("x:12", LastWatch.row("x:12", "p1", "p1"));
        // All playlists together (the empty name) is a choice of its own.
        assertEquals("x:12", LastWatch.row("x:12", "", ""));
        assertEquals("x:12", LastWatch.row("x:12", "", null));
        // Another playlist chosen since: its own channels, nothing carried over.
        assertNull(LastWatch.row("x:12", "p1", "p2"));
        assertNull(LastWatch.row("x:12", "p1", ""));
        // Nothing kept yet (the first visit): the page chooses (the channel played last).
        assertNull(LastWatch.row(null, "p1", "p1"));
        assertNull(LastWatch.row("", "p1", "p1"));
        assertNull(LastWatch.row("x:12", null, "p1"));
    }

    @Test public void whereTheRowIsAmongTheChannelsShown() {
        java.util.List<String> keys = java.util.Arrays.asList("a", "b", "c", "d");
        assertEquals(0, LastWatch.index(keys, "a"));
        assertEquals(2, LastWatch.index(keys, "c"));
        // Not in the category shown (or nothing to look for): no place, the list stays at its top.
        assertEquals(-1, LastWatch.index(keys, "z"));
        assertEquals(-1, LastWatch.index(keys, null));
        assertEquals(-1, LastWatch.index(null, "a"));
        assertEquals(-1, LastWatch.index(new java.util.ArrayList<>(), "a"));
    }
}
