package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.util.Log;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

/**
 * The measuring switch (Probe, 5.01): parts of a page's drawing left out only when asked by hand on a TV told to listen;
 * otherwise everything is drawn, whatever an intent says.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ProbeTest {
    @After public void after() {
        Probe.mask = 0;
        ShadowLog.setLoggable("HomefieldProbe", Log.INFO);
    }

    private static Intent asking(int mask) {
        return new Intent().putExtra("probe", mask);
    }

    @Test public void nothingIsLeftOutUnlessTheTvWasToldToListen() {
        assertFalse("everything drawn at first", Probe.off(Probe.GROUND));
        ShadowLog.setLoggable("HomefieldProbe", Log.INFO);
        assertFalse("not listening: an intent's mask is let be", Probe.read(asking(Probe.GROUND | Probe.SHADOWS)));
        assertEquals(0, Probe.mask);
        assertFalse(Probe.off(Probe.GROUND));
    }

    @Test public void askedByHandItLeavesOutThePartsNamedAndBringsThemBack() {
        ShadowLog.setLoggable("HomefieldProbe", Log.DEBUG);
        assertFalse("no mask in the intent: nothing changes", Probe.read(new Intent()));
        assertFalse(Probe.read(null));
        assertTrue(Probe.read(asking(Probe.GROUND | Probe.SHADOWS)));
        assertTrue(Probe.off(Probe.GROUND));
        assertTrue(Probe.off(Probe.SHADOWS));
        assertFalse(Probe.off(Probe.HERO));
        assertFalse("the same again changes nothing", Probe.read(asking(Probe.GROUND | Probe.SHADOWS)));
        assertTrue("everything back", Probe.read(asking(0)));
        assertFalse(Probe.off(Probe.GROUND));
        assertFalse(Probe.off(Probe.SHADOWS));
    }
}
