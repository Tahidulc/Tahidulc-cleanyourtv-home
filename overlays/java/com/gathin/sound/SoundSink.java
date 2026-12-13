package com.gathin.sound;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.decoder.ffmpeg.FfmpegLibrary;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The player's sound sink as SoundPath decides: encoded surround is offered to the way out only where it may be passed
 * through (else the player decodes it to PCM, with the app's FFmpeg or the device's own decoder), decoded surround is
 * mixed to two by StereoMix where that is wanted, and each stream's path is logged once under HFAudio.
 */
@OptIn(markerClass = UnstableApi.class)
public final class SoundSink extends ForwardingAudioSink {
    public static final String TAG = "HFAudio";

    private final Context app;
    /** The last encoded sound the player asked about: the source of the PCM that follows when it is decoded. */
    private volatile String source = "";
    private volatile int sourceChannels;
    private String logged = "";

    SoundSink(Context c, AudioSink sink) {
        super(sink);
        app = c.getApplicationContext();
    }

    /**
     * The sink both apps use: Media3's own (it follows the way out as it changes), StereoMix first, then the app's other
     * hearers of the sound (automatic subtitles), all wrapped in SoundSink.
     */
    public static SoundSink build(Context c, boolean floatOut, boolean playbackParams, AudioProcessor... extra) {
        List<AudioProcessor> ps = new ArrayList<>();
        ps.add(new StereoMix(c));
        if (extra != null) for (AudioProcessor p : extra) if (p != null) ps.add(p);
        DefaultAudioSink sink = new DefaultAudioSink.Builder(c.getApplicationContext())
                .setEnableFloatOutput(floatOut)
                .setEnableAudioTrackPlaybackParams(playbackParams)
                .setAudioProcessors(ps.toArray(new AudioProcessor[0]))
                .build();
        return new SoundSink(c, sink);
    }

    @Override public boolean supportsFormat(@NonNull Format f) {
        return getFormatSupport(f) != SINK_FORMAT_UNSUPPORTED;
    }

    @Override public int getFormatSupport(@NonNull Format f) {
        int s = super.getFormatSupport(f);
        String mime = f.sampleMimeType;
        if (!SoundPath.encoded(mime)) return s;
        source = SoundPath.kind(mime);
        sourceChannels = f.channelCount;
        if (s != SINK_FORMAT_SUPPORTED_DIRECTLY) return s;
        int out = SoundRoute.now(app);
        boolean canDecode = decodable(mime);
        if (SoundPath.passthrough(SoundPath.acting(), out, true, canDecode)) {
            if (!canDecode && !SoundPath.passthroughAllowed(SoundPath.acting(), out)) {
                once("no decoder for " + SoundPath.kind(mime) + " here: passed through to " + SoundPath.outName(out));
            }
            return s;
        }
        return SINK_FORMAT_UNSUPPORTED;
    }

    @Override public void configure(@NonNull Format in, int bufferSize, @Nullable int[] outputChannels) throws ConfigurationException {
        super.configure(in, bufferSize, outputChannels);
        try {
            int out = SoundRoute.now(app);
            boolean raw = MimeTypes.AUDIO_RAW.equals(in.sampleMimeType);
            String src = raw ? (source.isEmpty() ? "PCM" : source) : SoundPath.kind(in.sampleMimeType);
            int ch = raw && !source.isEmpty() && sourceChannels > 0 ? sourceChannels : in.channelCount;
            int outCh = in.channelCount > 2 && SoundPath.mixToTwo(out, SoundPath.alwaysTwo) ? 2 : in.channelCount;
            once(SoundPath.describe(src, ch, !raw, outCh, SoundPath.clearDialogue, out));
        } catch (RuntimeException ignored) {
            // the log is only a log
        }
    }

    @Override public void reset() {
        super.reset();
        logged = "";
        source = "";
    }

    private void once(String line) {
        if (line.equals(logged)) return;
        logged = line;
        Log.i(TAG, line);
    }

    // ---- what can be decoded here -------------------------------------------------------------------------------

    private static final ConcurrentHashMap<String, Boolean> DECODABLE = new ConcurrentHashMap<>();

    /** Whether this device can decode the sound to PCM: the app's FFmpeg, or a decoder of the device's own. */
    static boolean decodable(String mime) {
        Boolean known = DECODABLE.get(mime);
        if (known != null) return known;
        boolean yes = false;
        try {
            yes = FfmpegLibrary.isAvailable() && FfmpegLibrary.supportsFormat(mime);
        } catch (Throwable ignored) {
            // no FFmpeg on this device
        }
        if (!yes) yes = platform(mime) || (MimeTypes.AUDIO_E_AC3_JOC.equals(mime) && platform(MimeTypes.AUDIO_E_AC3));
        DECODABLE.put(mime, yes);
        if (!yes) Log.i(TAG, "no decoder to PCM for " + SoundPath.kind(mime));
        return yes;
    }

    private static boolean platform(String mime) {
        try {
            List<MediaCodecInfo> l = MediaCodecUtil.getDecoderInfos(mime, false, false);
            return !l.isEmpty();
        } catch (MediaCodecUtil.DecoderQueryException | RuntimeException e) {
            return false;
        }
    }
}
