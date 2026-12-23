package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import com.gathin.tvhomephone.captions.AudioTee;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * A stream given to the player with its sound copied for the automatic subtitles' look-ahead is the same kind of
 * source, for the same item, as without: only its extractors are wrapped. And the sound is copied only once the
 * family has ever switched the subtitles on.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@OptIn(markerClass = UnstableApi.class)
public class SoundSourceTest {
    private static Channel channel(String url) {
        return new Channel("k1", "Made-up One", "", "", url, "", null, null, 0);
    }

    private static void assertSameItem(MediaSource a, MediaSource b) {
        assertEquals(a.getClass(), b.getClass());
        assertEquals(a.getMediaItem(), b.getMediaItem());
    }

    @Test public void aLiveStreamWithItsSoundCopiedIsTheSameKindOfSource() {
        AudioTee tee = new AudioTee();
        tee.arm(true);
        Channel hlsChannel = channel("http://192.168.1.50/live/made-up/7.m3u8"), tsChannel = channel("http://192.168.1.50/live/made-up/7.ts");
        MediaSource hls = Streams.source(hlsChannel, true, null, tee);
        assertTrue(hls instanceof HlsMediaSource);
        assertSameItem(Streams.source(hlsChannel, true, null), hls);
        MediaSource ts = Streams.source(tsChannel, false, null, tee);
        assertTrue(ts instanceof ProgressiveMediaSource);
        assertSameItem(Streams.source(tsChannel, false, null), ts);
        assertFalse(tee.dead());
    }

    @Test public void theSoundIsCopiedOnlyOnceSubtitlesHaveEverBeenOn() {
        android.content.Context c = RuntimeEnvironment.getApplication();
        assertFalse(LiveCaptions.wanted(c));
        LiveCaptions.setOn(c, true);
        assertTrue(LiveCaptions.wanted(c));
        // Off again: still copied, so that switching them on shows words at once.
        LiveCaptions.setOn(c, false);
        assertFalse(LiveCaptions.on(c));
        assertTrue(LiveCaptions.wanted(c));
    }
}
