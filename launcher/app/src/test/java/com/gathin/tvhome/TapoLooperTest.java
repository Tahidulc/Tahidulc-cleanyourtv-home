package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** A garbled camera message is passed over, not the end of the launcher. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@LooperMode(LooperMode.Mode.PAUSED)
public class TapoLooperTest {
    @Test public void startsAgainAfterABadMessage() {
        int[] runs = {0};
        TapoLooper.run(() -> { if (++runs[0] < 4) throw new IllegalArgumentException(); });
        assertEquals(4, runs[0]);
    }

    @Test public void oneThreadOfItsOwn() throws Exception {
        Looper l = TapoLooper.get();
        assertNotNull(l);
        assertNotSame(Looper.getMainLooper(), l);
        assertSame(l, TapoLooper.get());
        // (A message that throws ends a looper under Robolectric, not on Android: tried there on a TV.)
        CountDownLatch after = new CountDownLatch(1);
        Handler h = new Handler(l);
        h.post(after::countDown);
        assertTrue(after.await(10, TimeUnit.SECONDS));
        assertTrue(l.getThread().isAlive());
    }
}
