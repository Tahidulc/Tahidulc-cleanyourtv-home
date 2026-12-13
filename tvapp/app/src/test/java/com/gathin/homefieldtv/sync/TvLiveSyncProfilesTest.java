package com.gathin.homefieldtv.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Each profile's own items in the family's sync (SYNC.md, Profiles): the TV's own profile keeps the keys as before, another
 * one's carry its tag, and a device only looks at the items of the profile it is on.
 */
public class TvLiveSyncProfilesTest {
    @Test public void theTvsOwnProfileKeepsTheKeysAsBefore() {
        assertEquals("list", TvLiveSync.listKey(""));
        assertEquals("mv:dune", TvLiveSync.resumeKey("", "mv:dune"));
        assertTrue(TvLiveSync.inSpace(TvLiveSync.LIVEFAV, "list", ""));
        assertTrue(TvLiveSync.inSpace(TvLiveSync.RESUME, "mv:dune", ""));
        assertFalse(TvLiveSync.inSpace(TvLiveSync.LIVEFAV, "list@sam", ""));
        assertFalse(TvLiveSync.inSpace(TvLiveSync.RESUME, "@sam/mv:dune", ""));
    }

    @Test public void anotherProfilesCarryItsTag() {
        assertEquals("list@sam", TvLiveSync.listKey("@sam"));
        assertEquals("@sam/tv:harbour lights", TvLiveSync.resumeKey("@sam", "tv:harbour lights"));
        assertTrue(TvLiveSync.inSpace(TvLiveSync.LIVERECENT, "list@sam", "@sam"));
        assertTrue(TvLiveSync.inSpace(TvLiveSync.RESUME, "@sam/mv:dune", "@sam"));
        assertFalse(TvLiveSync.inSpace(TvLiveSync.LIVERECENT, "list", "@sam"));
        assertFalse(TvLiveSync.inSpace(TvLiveSync.RESUME, "mv:dune", "@sam"));
        // Sam's never Samantha's.
        assertFalse(TvLiveSync.inSpace(TvLiveSync.RESUME, "@samantha/mv:dune", "@sam"));
        assertFalse(TvLiveSync.inSpace(TvLiveSync.LIVEFAV, "list@samantha", "@sam"));
        // The kinds not kept per profile are everyone's.
        assertTrue(TvLiveSync.inSpace(TvLiveSync.PLAYLIST, "pl:0123", "@sam"));
        assertTrue(TvLiveSync.inSpace(TvLiveSync.SETTING, "posters.landscape", "@sam"));
    }
}
