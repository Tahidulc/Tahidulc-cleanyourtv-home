package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Looper;

import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/** The camera's picture goes through a decoder that keeps going, and one that stands still is noticed. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@LooperMode(LooperMode.Mode.PAUSED)
public class TapoVideoTest {
    private static MediaCodecInfo codec(String name, boolean software) {
        return MediaCodecInfo.newInstance(name, "video/avc", "video/avc", null, !software, software, false, false, false);
    }

    private static void pass(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test public void softwareDecodersComeFirstAndNoneIsLost() {
        List<MediaCodecInfo> got = TapoVideo.softwareFirst(Arrays.asList(
                codec("tv.a", false), codec("soft.a", true), codec("tv.b", false), codec("soft.b", true)));
        StringBuilder names = new StringBuilder();
        for (MediaCodecInfo i : got) names.append(i.name).append(' ');
        assertEquals("soft.a soft.b tv.a tv.b ", names.toString());
    }

    @Test public void theStreamersOwnDecoderIsKnownToStop() {
        assertTrue(TapoVideo.ownStops("kirkwood"));
        assertFalse(TapoVideo.ownStops("another"));
        assertFalse(TapoVideo.ownStops(null));
    }

    @Test public void hdMovesToSoftwareOnceTheTvsOwnDecoderStops() {
        assertTrue(TapoVideo.software(false));
        assertFalse(TapoVideo.blameOwn(false));
        assertFalse(TapoVideo.software(true));
        assertTrue(TapoVideo.blameOwn(true));
        assertTrue(TapoVideo.software(true));
        assertFalse("already in software: not blamed twice", TapoVideo.blameOwn(true));
    }

    @Test public void aMovingPictureIsLeftAloneAndAStillOneIsCalledOnce() {
        int[] still = {0};
        TapoVideo.Watch w = new TapoVideo.Watch(() -> still[0]++);
        w.begin();
        for (int i = 0; i < 30; i++) { pass(1_000); w.seen(); }
        assertEquals(0, still[0]);
        pass(TapoVideo.STILL_MS + 2_000);
        assertEquals(1, still[0]);
        pass(60_000);
        assertEquals(1, still[0]);
    }

    @Test public void aStoppedStreamIsNotCalledStill() {
        int[] still = {0};
        TapoVideo.Watch w = new TapoVideo.Watch(() -> still[0]++);
        w.begin();
        pass(2_000);
        w.stop();
        pass(60_000);
        assertEquals(0, still[0]);
    }
}
