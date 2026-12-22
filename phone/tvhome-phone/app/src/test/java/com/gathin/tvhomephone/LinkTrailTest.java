package com.gathin.tvhomephone;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Back goes to the section a link was followed from (the family: "if I click on a link from the home section and it
 * takes me to another section, I should be able to click back and it will take me back to the home section").
 */
public class LinkTrailTest {
    private static final int HOME = 1, SPORTS = 2, LIVE = 3, WATCH = 4, SETTINGS = 5;

    @Test public void backFromALinkIsTheSectionItWasOn() {
        LinkTrail t = new LinkTrail();
        assertFalse("nothing followed: Back is Android's own", t.any());
        assertEquals(0, t.back());
        // Home's "Sports" link.
        t.followed(HOME, SPORTS);
        assertTrue(t.any());
        assertEquals(HOME, t.back());
        assertFalse("and from Home, Back leaves the app as before", t.any());
    }

    @Test public void oneLinkAfterAnotherGoesBackThroughThemInTurn() {
        LinkTrail t = new LinkTrail();
        // Home's search (Watch), then Watch's "playlists" link (Settings).
        t.followed(HOME, WATCH);
        t.followed(WATCH, SETTINGS);
        assertEquals(WATCH, t.back());
        assertEquals(HOME, t.back());
        assertEquals(0, t.back());
    }

    @Test public void aTabChosenOnTheBarLeavesNothingToGoBackAlong() {
        LinkTrail t = new LinkTrail();
        t.followed(HOME, LIVE);
        t.clear();
        assertFalse(t.any());
        assertEquals(0, t.back());
    }

    @Test public void aLinkStraightBackUndoesTheStepAndTheTrailNeverGrowsForEver() {
        LinkTrail t = new LinkTrail();
        t.followed(HOME, SPORTS);
        // A link on Sports back to Home: where it came from, so nothing is left behind it.
        t.followed(SPORTS, HOME);
        assertFalse(t.any());
        // The same tab, or none showing yet: no step.
        t.followed(HOME, HOME);
        t.followed(0, HOME);
        t.followed(HOME, 0);
        assertFalse(t.any());
        for (int i = 0; i < 40; i++) t.followed(i % 2 == 0 ? HOME : WATCH, i % 2 == 0 ? SETTINGS : LIVE);
        assertTrue(t.save().length <= LinkTrail.MAX);
    }

    @Test public void keptWhileTheScreenIsMadeAgain() {
        LinkTrail t = new LinkTrail();
        t.followed(HOME, WATCH);
        t.followed(WATCH, SETTINGS);
        int[] kept = t.save();
        assertArrayEquals(new int[] {HOME, WATCH}, kept);
        LinkTrail again = new LinkTrail();
        again.restore(kept);
        assertEquals(WATCH, again.back());
        assertEquals(HOME, again.back());
        again.restore(null);
        assertFalse(again.any());
    }
}
