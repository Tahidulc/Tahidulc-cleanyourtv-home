package com.gathin.sound;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import java.nio.ByteBuffer;

/**
 * Decoded surround mixed to two (SoundPath.toStereo, the centre in both speakers, Clear dialogue's lift on it) where the
 * sound goes to speakers, headphones or Bluetooth (SoundPath.mixToTwo); left alone (inactive) for a sound system, and
 * for sound already in one or two channels. Decided each time the sound is set up (a new stream, a new format), never
 * per buffer; the mixing itself allocates nothing once its buffer is the right size.
 */
@OptIn(markerClass = UnstableApi.class)
public final class StereoMix extends BaseAudioProcessor {
    private final Context app;
    private float[] m = new float[0];
    private int inChannels;
    /** For a test: the way out as given, instead of asking Android (-1: ask). */
    int forcedOut = -1;

    public StereoMix(Context c) {
        app = c == null ? null : c.getApplicationContext();
    }

    @NonNull @Override protected AudioFormat onConfigure(@NonNull AudioFormat in) {
        if (in.encoding != C.ENCODING_PCM_16BIT && in.encoding != C.ENCODING_PCM_FLOAT) return AudioFormat.NOT_SET;
        if (in.channelCount <= 2) return AudioFormat.NOT_SET;
        int out = forcedOut >= 0 ? forcedOut : app == null ? SoundPath.OUT_UNKNOWN : SoundRoute.now(app);
        if (!SoundPath.mixToTwo(out, SoundPath.alwaysTwo)) return AudioFormat.NOT_SET;
        m = SoundPath.toStereo(in.channelCount, SoundPath.centreGain(SoundPath.clearDialogue));
        inChannels = in.channelCount;
        return new AudioFormat(in.sampleRate, 2, in.encoding);
    }

    @Override public void queueInput(@NonNull ByteBuffer in) {
        int start = in.position(), end = in.limit();
        int frames = (end - start) / inputAudioFormat.bytesPerFrame;
        ByteBuffer out = replaceOutputBuffer(frames * outputAudioFormat.bytesPerFrame);
        int n = inChannels;
        float[] k = m;
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            for (int f = 0; f < frames; f++) {
                float l = 0f, r = 0f;
                for (int ch = 0; ch < n; ch++) {
                    float s = in.getShort();
                    l += s * k[ch * 2];
                    r += s * k[ch * 2 + 1];
                }
                out.putShort(SoundPath.clamp16(l));
                out.putShort(SoundPath.clamp16(r));
            }
        } else {
            for (int f = 0; f < frames; f++) {
                float l = 0f, r = 0f;
                for (int ch = 0; ch < n; ch++) {
                    float s = in.getFloat();
                    l += s * k[ch * 2];
                    r += s * k[ch * 2 + 1];
                }
                out.putFloat(Math.max(-1f, Math.min(1f, l)));
                out.putFloat(Math.max(-1f, Math.min(1f, r)));
            }
        }
        in.position(end);
        out.flip();
    }
}
