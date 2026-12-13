package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;

import com.gathin.sound.SoundPath;
import com.gathin.sound.SoundSink;

/**
 * Live TV settings › Playing: Surround sound passthrough (Auto: only to a sound system; Off; On) and Clear dialogue, kept
 * on this phone, and the players' renderers made with them (SoundSink: on the phone's speaker, headphones and Bluetooth
 * Dolby and DTS are decoded here and mixed to two with the commentary's centre channel in both).
 */
@OptIn(markerClass = UnstableApi.class)
public final class SurroundSound {
    private SurroundSound() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("live_player", Context.MODE_PRIVATE);
    }

    public static int mode(Context c) {
        int m = prefs(c).getInt("surround", SoundPath.AUTO);
        return m < SoundPath.AUTO || m > SoundPath.ON ? SoundPath.AUTO : m;
    }

    public static void setMode(Context c, int m) {
        prefs(c).edit().putInt("surround", m).apply();
        apply(c);
    }

    public static boolean clearDialogue(Context c) {
        return prefs(c).getBoolean("clear_dialogue", true);
    }

    public static void setClearDialogue(Context c, boolean on) {
        prefs(c).edit().putBoolean("clear_dialogue", on).apply();
        apply(c);
    }

    static void apply(Context c) {
        SoundPath.configure(mode(c), clearDialogue(c), false);
    }

    /** A player's renderers: the phone's decoders, FFmpeg for the sound they can't play, the sound through SoundSink. */
    static DefaultRenderersFactory renderers(Context c, AudioProcessor... extra) {
        Context app = c.getApplicationContext();
        apply(app);
        return new DefaultRenderersFactory(app) {
            @Override protected AudioSink buildAudioSink(@NonNull Context ctx, boolean floatOut, boolean params) {
                return SoundSink.build(ctx, floatOut, params, extra);
            }
        }
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                .setEnableDecoderFallback(true);
    }
}
