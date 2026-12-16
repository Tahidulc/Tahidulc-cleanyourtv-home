package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * The scoreboard in step while the break intros' look-ahead plays a channel further behind its live edge: the channel's
 * delay is that much longer (to the ms for the board), only that channel's and only while it plays so; what is set
 * ("It's just happened") and nudged is kept without it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class InStepAheadTest {
    private Context app;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("in_step", Context.MODE_PRIVATE).edit().clear().commit();
        InStep.ahead("", 0);
    }

    @After public void after() {
        InStep.ahead("", 0);
        app.getSharedPreferences("in_step", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void theChannelsDelayIsLongerByTheLookAheads() {
        InStep.setDelay(app, "k:1", 40);
        assertEquals(40, InStep.delay(app, "k:1"));
        assertEquals(40_000, InStep.delayMs(app, "k:1"));
        // the stream started 6.4 s further behind than the player would have started it
        InStep.ahead("k:1", 6_400);
        assertEquals(6_400, InStep.aheadMs("k:1"));
        assertEquals(46, InStep.delay(app, "k:1"));
        assertEquals(46_400, InStep.delayMs(app, "k:1"));
        // another channel has none of it
        assertEquals(0, InStep.aheadMs("k:2"));
        assertEquals(40, InStep.delay(app, "k:2"));
        assertEquals(40_000, InStep.delayMs(app, "k:2"));
        // the stream started again as it always was
        InStep.ahead("k:1", 0);
        assertEquals(40, InStep.delay(app, "k:1"));
    }

    @Test public void whatIsNudgedIsKeptWithoutIt() {
        InStep.setDelay(app, "k:1", 40);
        InStep.ahead("k:1", 6_400);
        assertEquals(51, InStep.nudge(app, "k:1", 5));
        assertEquals(51, InStep.delay(app, "k:1"));
        InStep.ahead("k:1", 0);
        assertEquals(45, InStep.delay(app, "k:1"));
    }

    @Test public void itsJustHappenedIsKeptWithoutIt() {
        InStep.ahead("k:1", 6_000);
        assertEquals(50, InStep.justHappened(app, "k:1", System.currentTimeMillis() - 50_000L));
        assertEquals(50, InStep.delay(app, "k:1"));
        InStep.ahead("k:1", 0);
        assertEquals(44, InStep.delay(app, "k:1"));
    }

    @Test public void oneChannelsAtATime() {
        InStep.ahead("k:1", 6_000);
        InStep.ahead("k:2", 9_000);
        assertEquals(0, InStep.aheadMs("k:1"));
        assertEquals(9_000, InStep.aheadMs("k:2"));
        InStep.ahead("k:2", -5);
        assertEquals(0, InStep.aheadMs("k:2"));
        InStep.ahead(null, 6_000);
        assertEquals(0, InStep.aheadMs(""));
        assertEquals(0, InStep.aheadMs(null));
    }
}
