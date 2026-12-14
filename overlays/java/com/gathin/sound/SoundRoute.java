package com.gathin.sound;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;

import java.util.List;

/**
 * Where media's sound goes now (SoundPath.OUT_*): Android 13 and later say so; before that, the best guess from the
 * outputs connected (SoundPath.pick). Asked when a sound starts or is checked (never per frame), kept for a second and
 * a half so a start that asks several times asks Android once.
 */
public final class SoundRoute {
    private SoundRoute() {}

    private static volatile int cached = -1;
    private static volatile long at;
    /** The last way out Android itself named for media (13 and later): kept through a moment it names none. */
    private static volatile int lastRouted = SoundPath.OUT_UNKNOWN;

    public static int now(Context c) {
        long t = SystemClock.elapsedRealtime();
        int out = cached;
        if (out >= 0 && t - at < 1500) return out;
        out = read(c.getApplicationContext());
        cached = out;
        at = t;
        return out;
    }

    private static int read(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return SoundPath.steady(lastRouted, SoundPath.OUT_UNKNOWN, SoundPath.OUT_UNKNOWN);
            int routedNow = SoundPath.OUT_UNKNOWN;
            if (Build.VERSION.SDK_INT >= 33) {
                AudioAttributes a = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build();
                List<AudioDeviceInfo> routed = am.getAudioDevicesForAttributes(a);
                if (routed != null && !routed.isEmpty()) routedNow = SoundPath.outputOf(routed.get(0).getType());
            }
            int guess = SoundPath.OUT_UNKNOWN;
            if (routedNow == SoundPath.OUT_UNKNOWN && lastRouted == SoundPath.OUT_UNKNOWN) {
                AudioDeviceInfo[] all = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
                int[] types = new int[all == null ? 0 : all.length];
                for (int i = 0; i < types.length; i++) types[i] = all[i].getType();
                guess = SoundPath.pick(types);
            }
            if (routedNow != SoundPath.OUT_UNKNOWN) lastRouted = routedNow;
            return SoundPath.steady(lastRouted, routedNow, guess);
        } catch (RuntimeException e) {
            return SoundPath.steady(lastRouted, SoundPath.OUT_UNKNOWN, SoundPath.OUT_UNKNOWN);
        }
    }
}
