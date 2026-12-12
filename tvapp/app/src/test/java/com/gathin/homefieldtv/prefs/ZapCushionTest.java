package com.gathin.homefieldtv.prefs;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

/**
 * The start's two-second cushion is the app's first channel's only (PlayerSetup.Cushioned): a change of channel made
 * while the start is still held starts as every change does, as soon as the live buffer's own three quarters of a second
 * is in; after a stall, as Settings say.
 */
public class ZapCushionTest {
    @After public void after() {
        PlayerSetup.zapped(false);
    }

    @Test public void theFirstChannelOnly() {
        // The app's first channel, its start held: cushioned.
        assertTrue(PlayerSetup.Cushioned.cushionNow(false, false, true));
        // A change made while the start is still held: as any change.
        assertFalse(PlayerSetup.Cushioned.cushionNow(false, true, true));
        // The start let go, or after a stall: as before.
        assertFalse(PlayerSetup.Cushioned.cushionNow(false, false, false));
        assertFalse(PlayerSetup.Cushioned.cushionNow(true, false, true));
        // LiveTv says so: a new live screen starts uncounted, a change counts.
        PlayerSetup.zapped(false);
        assertFalse(PlayerSetup.zapped());
        PlayerSetup.zapped(true);
        assertTrue(PlayerSetup.zapped());
    }
}
