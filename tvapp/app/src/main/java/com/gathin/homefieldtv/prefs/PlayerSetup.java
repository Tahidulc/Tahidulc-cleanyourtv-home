package com.gathin.homefieldtv.prefs;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.upstream.DefaultAllocator;

import com.gathin.sound.CommentarySelector;
import com.gathin.sound.SoundPath;
import com.gathin.sound.SoundSink;

import java.util.ArrayList;
import java.util.List;

/**
 * The player as Settings say to make it: its buffer (live TV's or films'), its decoders, its sound (passed through or
 * decoded, mixed down to two speakers (SoundPath), delayed or brought forward against the picture), the sound's languages and
 * tunnelled playback. The live TV and the film player both start theirs here.
 *
 * Other parts of the app that need to hear the sound (the automatic subtitles) hand their AudioProcessor to builder()
 * as an extra: it goes into the same sink, after the mixing down.
 */
@OptIn(markerClass = UnstableApi.class)
public final class PlayerSetup {
    private PlayerSetup() {}

    /** The sound's delay against the picture as the players use it now (µs; Settings and the player's menu change it). */
    static volatile long delayUs = Long.MIN_VALUE;

    /** How much later than the player's own place says the sound is heard now (ms; negative: earlier). */
    public static long soundDelayMs() {
        long d = delayUs;
        return d == Long.MIN_VALUE ? 0 : d / 1000;
    }

    /** A player made as Settings say: live TV's or a film's buffer, and any extra hearers of the sound. */
    public static ExoPlayer.Builder builder(Context c, boolean live, AudioProcessor... extra) {
        Context app = c.getApplicationContext();
        if (delayUs == Long.MIN_VALUE) delayUs = PlayerPrefs.delayMs(app) * 1000L;
        // A stream with several pictures adapts to the connection: down as soon as it slows (even with up to 30 s kept),
        // up only once 15 s are kept, so the picture doesn't hop about.
        AdaptiveTrackSelection.Factory adaptive = new AdaptiveTrackSelection.Factory(15_000, 30_000, 25_000, 0.7f);
        // Live TV's: a stream's ad-break cues (SCTE-35) are its metadata track, for the break intros (LiveSelector).
        DefaultTrackSelector selector = live ? new LiveSelector(app, adaptive) : new CommentarySelector(app, adaptive);
        List<String> langs = PlayerPrefs.languages(app);
        DefaultTrackSelector.Parameters.Builder p = selector.buildUponParameters()
                .setTunnelingEnabled(PlayerPrefs.tunnelled(app))
                .setPreferredAudioLanguages(langs.toArray(new String[0]));
        quality(p, PlayerPrefs.quality(app));
        selector.setParameters(p);
        return new ExoPlayer.Builder(app, renderers(app, extra)).setLoadControl(load(app, live)).setTrackSelector(selector);
    }

    /**
     * Live TV's tracks: as CommentarySelector chooses them, and of a stream's metadata its SCTE-35 track (the channel's
     * ad-break cues, read by the break intros: BreakIntros) before any other. Media3 gives its one metadata renderer one
     * track, the first it finds, so an MPEG-TS stream carrying ID3 as well might otherwise get that alone; nothing else
     * here reads a stream's metadata. The picture, sound and subtitles are chosen as before.
     */
    static final class LiveSelector extends CommentarySelector {
        LiveSelector(Context c, ExoTrackSelection.Factory f) {
            super(c, f);
        }

        @Nullable
        @Override protected ExoTrackSelection.Definition selectOtherTrack(int trackType, @NonNull TrackGroupArray groups,
                @NonNull int[][] formatSupport, @NonNull Parameters params) throws ExoPlaybackException {
            ExoTrackSelection.Definition d = super.selectOtherTrack(trackType, groups, formatSupport, params);
            if (trackType != C.TRACK_TYPE_METADATA || d == null) return d;
            int[] at = scte35(groups, formatSupport, params.exceedRendererCapabilitiesIfNecessary);
            return at == null ? d : new ExoTrackSelection.Definition(groups.get(at[0]), at[1]);
        }

        /** The first SCTE-35 track the renderer can take: {group, track}; null for none. */
        @Nullable
        static int[] scte35(TrackGroupArray groups, int[][] formatSupport, boolean exceed) {
            for (int g = 0; g < groups.length; g++) {
                for (int t = 0; t < groups.get(g).length; t++) {
                    if (MimeTypes.APPLICATION_SCTE35.equals(groups.get(g).getFormat(t).sampleMimeType)
                            && isSupported(formatSupport[g][t], exceed)) return new int[]{g, t};
                }
            }
            return null;
        }
    }

    /**
     * Settings → Player → Picture quality on an HLS stream's own versions, as the phone does: Adaptive follows the
     * connection (Data saver no higher than 720p); a fixed quality holds the best version at or under it and stays there.
     */
    static void quality(DefaultTrackSelector.Parameters.Builder p, int quality) {
        int h = PlayerPrefs.maxHeight(PlayerPrefs.cap(quality));
        if (h != Integer.MAX_VALUE) p.setMaxVideoSize(Integer.MAX_VALUE, h);
        if (!PlayerPrefs.adaptive(quality)) p.setForceHighestSupportedBitrate(true);
    }

    /**
     * The buffer Settings chose for live TV or for films and episodes: its seconds, and at most its bytes
     * (PlayerPrefs.bufferBytes, as this TV's memory allows): Media3 would otherwise allow a video stream some 140 MB of
     * the app's memory.
     */
    public static DefaultLoadControl load(Context c, boolean live) {
        int size = PlayerPrefs.buffer(c, live);
        int[] b = PlayerPrefs.bufferMs(live, size);
        DefaultAllocator a = new DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE);
        int bytes = PlayerPrefs.bufferBytes(live, size, Runtime.getRuntime().maxMemory());
        if (live) {
            liveAllocator = a;
            return new Cushioned(a, b, bytes, PlayerPrefs.startMs(size, b));
        }
        return new DefaultLoadControl.Builder().setAllocator(a).setBufferDurationsMs(b[0], b[1], b[2], b[3])
                .setTargetBufferBytes(bytes).setPrioritizeTimeOverSizeThresholds(false).build();
    }

    /**
     * Live TV's buffer as Settings chose it, with one thing more: while the app is starting (StartQuiet) a channel starts
     * only once PlayerPrefs.startMs is in (or the buffer is full), so its first seconds aren't a stall while the rest of
     * the app loads behind it. After a stall, and every start once the app has settled, exactly as before.
     */
    static final class Cushioned extends DefaultLoadControl {
        private final long startUs;
        private final int bytes;

        Cushioned(DefaultAllocator a, int[] b, int bytes, int startMs) {
            super(a, b[0], b[1], b[2], b[3], bytes, false, DefaultLoadControl.DEFAULT_BACK_BUFFER_DURATION_MS, false);
            this.startUs = startMs * 1000L;
            this.bytes = bytes;
        }

        @Override public boolean shouldStartPlayback(@NonNull Parameters p) {
            if (!super.shouldStartPlayback(p)) return false;
            if (!cushionNow(p.rebuffering, zapped, com.gathin.homefieldtv.engine.StartQuiet.holding())) return true;
            return cushioned(p.bufferedDurationUs, p.targetLiveOffsetUs, getAllocator().getTotalBytesAllocated());
        }

        /**
         * Pure: whether the start's cushion applies: the app's start still held, its first channel (no change made since),
         * not after a stall (that waits as Settings say).
         */
        static boolean cushionNow(boolean rebuffering, boolean zapped, boolean holding) {
            return holding && !zapped && !rebuffering;
        }

        /** Whether what is in is the start's cushion (at most half the live offset, as Media3 has it), or the buffer is full. */
        boolean cushioned(long bufferedUs, long liveOffsetUs, long allocated) {
            long need = startUs;
            if (liveOffsetUs != C.TIME_UNSET) need = Math.min(need, liveOffsetUs / 2);
            return bufferedUs >= need || allocated >= bytes;
        }
    }

    /**
     * The channel has been changed since the app started (LiveTv): the start's cushion is the first channel's only, so a
     * change made while the start is still held starts as every change does (as soon as the live buffer's own
     * three quarters of a second is in, Normal and Small), not two seconds in.
     */
    private static volatile boolean zapped;

    /** LiveTv: a new live screen (the app's start, its first channel to come), or (true) a change of channel made. */
    public static void zapped(boolean on) {
        zapped = on;
    }

    /** Whether a change of channel has been made since the live screen was made (the start's cushion no longer applies). */
    public static boolean zapped() {
        return zapped;
    }

    /** The live player's buffer (its bytes, for the play log); null before one is made. */
    private static volatile DefaultAllocator liveAllocator;

    /** The bytes the live player keeps now (0: none). */
    public static long liveBufferBytes() {
        DefaultAllocator a = liveAllocator;
        return a == null ? 0 : a.getTotalBytesAllocated();
    }

    /**
     * The decoders and the sound's way out as Settings chose. The sound goes through SoundSink: Dolby and DTS passed
     * through only as Surround sound passthrough allows (Auto: only to a sound system, never to the TV's own speakers,
     * whose decoder can lose the commentary in the centre channel), else decoded here and, for speakers, headphones and
     * Bluetooth (or Two speakers on), mixed to two with the centre in both (StereoMix, Clear dialogue).
     */
    public static DefaultRenderersFactory renderers(Context c, AudioProcessor... extra) {
        Context app = c.getApplicationContext();
        int decoder = PlayerPrefs.decoder(app);
        PlayerPrefs.applySound(app);
        DefaultRenderersFactory f = new DefaultRenderersFactory(app) {
            @Override protected AudioSink buildAudioSink(@NonNull Context ctx, boolean floatOut, boolean playbackParams) {
                return new DelaySink(SoundSink.build(ctx, floatOut, playbackParams, extra));
            }
        };
        // The app's FFmpeg for sound the TV can't decode (AC-3, E-AC-3, MP2 on UK channels); first when Software.
        f.setExtensionRendererMode(decoder == PlayerPrefs.DECODER_SOFTWARE
                ? DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER : DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
        f.setEnableDecoderFallback(decoder != PlayerPrefs.DECODER_HARDWARE);
        if (decoder != PlayerPrefs.DECODER_AUTO) f.setMediaCodecSelector(codecs(decoder == PlayerPrefs.DECODER_SOFTWARE));
        return f;
    }

    /** The TV's decoders: its hardware ones only (all, when it has none for a kind), or the software ones first. */
    static MediaCodecSelector codecs(boolean softwareFirst) {
        return (mime, secure, tunnelling) -> {
            List<MediaCodecInfo> all = MediaCodecUtil.getDecoderInfos(mime, secure, tunnelling);
            List<MediaCodecInfo> hw = new ArrayList<>(), sw = new ArrayList<>();
            for (MediaCodecInfo i : all) (i.softwareOnly ? sw : hw).add(i);
            if (softwareFirst) {
                List<MediaCodecInfo> out = new ArrayList<>(sw);
                out.addAll(hw);
                return out;
            }
            return hw.isEmpty() ? all : hw;
        };
    }

    // ---- two speakers ---------------------------------------------------------------------------------------------

    /** Pure: n channels to two as SoundPath mixes them (Clear dialogue off), as Media3's matrix. */
    static ChannelMixingMatrix toStereo(int n) {
        return new ChannelMixingMatrix(n, 2, SoundPath.toStereo(n, 1f));
    }

    // ---- the sound's delay ----------------------------------------------------------------------------------------

    /**
     * The sound moved against the picture: the picture follows the sound's clock, so the clock read ahead (the sound
     * later) or behind (the sound earlier) by the delay. Read on each call, so a change in the player's menu shows at
     * once. Tunnelled playback keeps its own timing: there the delay does nothing.
     */
    static final class DelaySink extends ForwardingAudioSink {
        DelaySink(AudioSink sink) {
            super(sink);
        }

        @Override public long getCurrentPositionUs(boolean sourceEnded) {
            long p = super.getCurrentPositionUs(sourceEnded);
            if (p == AudioSink.CURRENT_POSITION_NOT_SET) return p;
            long d = delayUs == Long.MIN_VALUE ? 0 : delayUs;
            return Math.max(0, p + d);
        }
    }
}
