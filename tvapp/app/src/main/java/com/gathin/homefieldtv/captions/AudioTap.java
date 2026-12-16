package com.gathin.homefieldtv.captions;

import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import com.gathin.homefieldtv.breaks.QuietMeter;

import java.nio.ByteBuffer;

/**
 * A listener on the player's sound, put in its audio chain (DefaultAudioSink's processors): the sound goes on to the
 * speaker untouched, and while something listens a copy goes to it as 16 kHz mono (Pcm). Nothing is kept or sent
 * anywhere: the listener is the TV's own speech recognition. One player at a time uses it.
 *
 * <p>While the break intros watch for a black and silent picture (BreakIntros) it also tells their QuietMeter whether
 * each buffer is near silent: a sum over every other sample, nothing kept.
 */
@OptIn(markerClass = UnstableApi.class)
public final class AudioTap extends BaseAudioProcessor {
    private final Pcm.Resampler resampler = new Pcm.Resampler();
    private volatile Pcm.Out listener;
    private volatile QuietMeter meter;
    private volatile boolean floatIn;

    /** Who hears the sound now (null: no one). */
    public void listen(Pcm.Out out) {
        listener = out;
    }

    /** Whose meter hears how loud the sound is now (null: no one's). */
    public void meter(QuietMeter m) {
        meter = m;
    }

    @NonNull
    @Override protected AudioFormat onConfigure(@NonNull AudioFormat in) {
        // 16-bit or float PCM is heard; anything else (passed through to an amplifier) goes by unheard.
        if (in.encoding != C.ENCODING_PCM_16BIT && in.encoding != C.ENCODING_PCM_FLOAT) return AudioFormat.NOT_SET;
        floatIn = in.encoding == C.ENCODING_PCM_FLOAT;
        resampler.configure(in.sampleRate, in.channelCount, floatIn);
        return in;
    }

    @Override public void queueInput(@NonNull ByteBuffer input) {
        int n = input.remaining();
        if (n == 0) return;
        QuietMeter m = meter;
        if (m != null) {
            try {
                m.feed(QuietMeter.quiet(input, floatIn, 2), SystemClock.uptimeMillis());
            } catch (RuntimeException ignored) {
                // a meter's trouble never stops the sound
            }
        }
        Pcm.Out out = listener;
        if (out != null) {
            try {
                resampler.feed(input.duplicate().order(input.order()), out);
            } catch (RuntimeException ignored) {
                // a listener's trouble never stops the sound
            }
        }
        ByteBuffer copy = replaceOutputBuffer(n);
        copy.put(input);
        copy.flip();
    }

    @Override protected void onFlush() {
        resampler.reset();
    }

    @Override protected void onReset() {
        resampler.reset();
    }
}
