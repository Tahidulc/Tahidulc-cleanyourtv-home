package com.gathin.homefieldtv;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;

import com.gathin.homefieldtv.engine.Exec;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What this TV's video decoders say, for the break intros (BreakIntros, IntroOverlay): whether its AVC decoder plays
 * 3840x2160 at 30 frames a second (the 4K intro, else the 1080 one), and how many of a kind it can run at once (fewer
 * than two: the live picture's decoder is let go while an intro plays). Only the TV's own (hardware) decoders count: a
 * software one that says it can is no use at 4K. Asked once each, off the main thread where it can be (warm()).
 */
final class IntroCodecs {
    private IntroCodecs() {}

    private static volatile Boolean uhd;
    private static final ConcurrentHashMap<String, Integer> INSTANCES = new ConcurrentHashMap<>();

    /** Ask ahead, off the main thread: the 4K question, and the AVC and HEVC decoders' counts. */
    static void warm() {
        if (uhd != null && INSTANCES.containsKey("video/avc") && INSTANCES.containsKey("video/hevc")) return;
        Exec.io(() -> {
            uhd30();
            instances("video/avc");
            instances("video/hevc");
        });
    }

    /** Whether a hardware AVC decoder plays 3840x2160 at 30 frames a second. */
    static boolean uhd30() {
        Boolean u = uhd;
        if (u != null) return u;
        boolean yes = false;
        try {
            for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                MediaCodecInfo.VideoCapabilities v = video(i, "video/avc");
                if (v != null && v.areSizeAndRateSupported(3840, 2160, 30)) {
                    yes = true;
                    break;
                }
            }
        } catch (RuntimeException e) {
            yes = false;
        }
        uhd = yes;
        return yes;
    }

    /**
     * How many decoders for mime ("video/avc", "video/hevc" ...) the TV's first hardware one says can run at once;
     * Integer.MAX_VALUE when none says (or none is found).
     */
    static int instances(String mime) {
        if (mime == null || mime.isEmpty()) return Integer.MAX_VALUE;
        Integer known = INSTANCES.get(mime);
        if (known != null) return known;
        int n = Integer.MAX_VALUE;
        try {
            for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (video(i, mime) == null) continue;
                n = i.getCapabilitiesForType(type(i, mime)).getMaxSupportedInstances();
                if (n <= 0) n = Integer.MAX_VALUE;
                break;
            }
        } catch (RuntimeException e) {
            n = Integer.MAX_VALUE;
        }
        INSTANCES.put(mime, n);
        return n;
    }

    /** A hardware, non-secure decoder's video capabilities for mime, or null. */
    private static MediaCodecInfo.VideoCapabilities video(MediaCodecInfo i, String mime) {
        if (i.isEncoder() || software(i)) return null;
        String name = i.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".secure")) return null;
        String t = type(i, mime);
        if (t == null) return null;
        MediaCodecInfo.CodecCapabilities c = i.getCapabilitiesForType(t);
        return c == null ? null : c.getVideoCapabilities();
    }

    private static String type(MediaCodecInfo i, String mime) {
        for (String t : i.getSupportedTypes()) if (t.equalsIgnoreCase(mime)) return t;
        return null;
    }

    private static boolean software(MediaCodecInfo i) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return i.isSoftwareOnly();
        String n = i.getName().toLowerCase(Locale.ROOT);
        return n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.startsWith("omx.ffmpeg.") || n.contains(".sw.");
    }
}
