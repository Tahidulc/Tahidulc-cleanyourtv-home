package com.gathin.homefieldtv.captions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import com.gathin.homefieldtv.engine.Streams;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * A stream given to the player with its sound copied for the look-ahead is the same kind of source, for the same
 * item, as without: only its extractors are wrapped. (That the wrapped extractors pass everything on is AudioTeeTest.)
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@OptIn(markerClass = UnstableApi.class)
public class SoundSourceTest {
    private static void assertSameItem(MediaSource a, MediaSource b) {
        assertEquals(a.getClass(), b.getClass());
        assertEquals(a.getMediaItem(), b.getMediaItem());
    }

    @Test public void aLiveStreamWithItsSoundCopiedIsTheSameKindOfSource() {
        AudioTee tee = new AudioTee();
        tee.arm(true);
        String hlsUrl = "http://192.168.1.50/live/made-up/7.m3u8", tsUrl = "http://192.168.1.50/live/made-up/7.ts";
        MediaSource hls = Streams.source(hlsUrl, "", "", true, Streams.LIVE, null, tee);
        assertTrue(hls instanceof HlsMediaSource);
        assertSameItem(Streams.source(hlsUrl, "", "", true, Streams.LIVE, null), hls);
        MediaSource ts = Streams.source(tsUrl, "", "", false, Streams.LIVE, null, tee);
        assertTrue(ts instanceof ProgressiveMediaSource);
        assertSameItem(Streams.source(tsUrl, "", "", false, Streams.LIVE, null), ts);
        // Catch-up too.
        MediaSource back = Streams.source(tsUrl, "", "", false, Streams.ARCHIVE, null, tee);
        assertSameItem(Streams.source(tsUrl, "", "", false, Streams.ARCHIVE, null), back);
        // Making the sources read nothing and broke nothing.
        assertFalse(tee.dead());
        assertEquals(0, tee.trackCount());
    }
}
