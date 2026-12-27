package com.gathin.tvhome;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.RenderersFactory;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;

import java.util.ArrayList;
import java.util.List;

/**
 * Which decoder the camera's picture goes through, and whether it is still moving.
 *
 * <p>The Google TV Streamer's own video decoder stops handing out this camera's pictures after about 400 of them (20
 * seconds), SD and HD alike, with no error: the player carries on and the picture stands still under "LIVE". Android's
 * software decoder shows every one of them. So the small stream always goes through the software one, and HD does too on
 * the Streamer, or on any TV once its own decoder has stopped. The TV's own decoders stay in the list, to fall back on.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class TapoVideo {
    /** No new picture for this long after the first: the stream is started again (the camera sends about 20 a second). */
    static final long STILL_MS = 5_000L;
    private static final long CHECK_MS = 1_000L;

    /** The TV's own decoder is not to be used for HD: known for the Streamer, learnt elsewhere until the launcher restarts. */
    private static volatile boolean ownStops = ownStops(Build.DEVICE);

    private TapoVideo() {}

    static boolean ownStops(String device) {
        return "kirkwood".equals(device);
    }

    static boolean software(boolean hd) {
        return !hd || ownStops;
    }

    /** HD stood still or failed to decode: true when that was the TV's own decoder, so the software one is worth trying. */
    static boolean blameOwn(boolean hd) {
        if (software(hd)) return false;
        ownStops = true;
        return true;
    }

    static RenderersFactory renderers(Context c, boolean hd) {
        DefaultRenderersFactory f = new DefaultRenderersFactory(c).setEnableDecoderFallback(true);
        if (software(hd)) {
            f.setMediaCodecSelector((mime, secure, tunneling) ->
                    softwareFirst(MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)));
        }
        return f;
    }

    /** The software decoders first, each kind in the order it came. */
    static List<MediaCodecInfo> softwareFirst(List<MediaCodecInfo> all) {
        List<MediaCodecInfo> out = new ArrayList<>(all.size());
        for (MediaCodecInfo i : all) if (i.softwareOnly) out.add(i);
        for (MediaCodecInfo i : all) if (!i.softwareOnly) out.add(i);
        return out;
    }

    /** Watches one player's pictures; still is called once, on the main thread, when they stop. */
    static final class Watch implements Runnable {
        private final Handler main = new Handler(Looper.getMainLooper());
        private final Runnable still;
        private volatile long last;
        private boolean on;

        Watch(Runnable still) {
            this.still = still;
        }

        /** Before the player starts: every picture it hands to the screen is noted. */
        void follow(ExoPlayer p) {
            p.setVideoFrameMetadataListener((presentation, release, format, media) -> seen());
        }

        void seen() {
            last = SystemClock.elapsedRealtime();
        }

        /** The first picture is on. */
        void begin() {
            seen();
            on = true;
            main.removeCallbacks(this);
            main.postDelayed(this, CHECK_MS);
        }

        void stop() {
            on = false;
            main.removeCallbacks(this);
        }

        @Override public void run() {
            if (!on) return;
            if (SystemClock.elapsedRealtime() - last < STILL_MS) {
                main.postDelayed(this, CHECK_MS);
                return;
            }
            on = false;
            still.run();
        }
    }
}
