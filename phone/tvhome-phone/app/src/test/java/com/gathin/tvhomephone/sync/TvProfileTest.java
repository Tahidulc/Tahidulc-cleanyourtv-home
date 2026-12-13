package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** The TV profile this phone follows (SYNC.md, Profiles): the TVs' names for them, the stores' keys and the items' keys. */
public class TvProfileTest {
    @Test public void theTvsProfilesAsTheSettingNamesThem() {
        List<TvProfile.Choice> l = TvProfile.parse("\tFamily\n@sam\tSam\n@kids\tKids\nbroken line\n@sam\tSam again");
        assertEquals(3, l.size());
        assertEquals("", l.get(0).tag);
        assertEquals("Family", l.get(0).name);
        assertEquals("@sam", l.get(1).tag);
        assertEquals("Kids", l.get(2).name);
        // Nothing synced yet: just the TV's own.
        List<TvProfile.Choice> none = TvProfile.parse("");
        assertEquals(1, none.size());
        assertEquals("", none.get(0).tag);
        // A tag that isn't one is left out; the TV's own is always first.
        List<TvProfile.Choice> odd = TvProfile.parse("sam\tSam\n@leo\tLeo");
        assertEquals(2, odd.size());
        assertEquals("", odd.get(0).tag);
        assertEquals("@leo", odd.get(1).tag);
    }

    @Test public void thePhonesOwnStoresPerProfile() {
        assertEquals("fav", TvProfile.keyFor("", "fav"));
        assertEquals("fav@sam", TvProfile.keyFor("@sam", "fav"));
        assertEquals("list@sam", TvProfile.keyFor("@sam", "list"));
    }

    @Test public void itemsOfTheProfileFollowedOnly() {
        assertEquals("list", LiveSync.listKey(""));
        assertEquals("list@sam", LiveSync.listKey("@sam"));
        assertEquals("@sam/mv:dune", LiveSync.resumeKey("@sam", "mv:dune"));
        assertEquals("mv:dune", LiveSync.resumeKey("", "mv:dune"));
        assertTrue(LiveSync.inSpace(LiveSync.LIVEFAV, "list", ""));
        assertFalse(LiveSync.inSpace(LiveSync.LIVEFAV, "list@sam", ""));
        assertTrue(LiveSync.inSpace(LiveSync.RESUME, "@sam/mv:dune", "@sam"));
        assertFalse(LiveSync.inSpace(LiveSync.RESUME, "mv:dune", "@sam"));
        assertFalse(LiveSync.inSpace(LiveSync.RESUME, "@sam/mv:dune", ""));
        assertTrue(LiveSync.inSpace(LiveSync.PLAYLIST, "pl:0", "@sam"));
    }
}
