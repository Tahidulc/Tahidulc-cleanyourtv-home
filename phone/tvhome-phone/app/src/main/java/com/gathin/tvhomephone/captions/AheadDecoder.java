package com.gathin.tvhomephone.captions;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.decoder.ffmpeg.FfmpegPcm;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The sound read ahead of the picture (AudioTee) made into PCM again, apart from the player: by one of the device's
 * software decoders (AAC, MP3: the kind Android always has, of which there can be as many as wanted; never the phone's
 * own hardware ones, which the player is using), else by the FFmpeg library the app already carries for the player's
 * sound (MPEG-1 Layer II, AC-3, E-AC-3). No decoder for a sound means no look-ahead for it. One thread.
 */
@OptIn(markerClass = UnstableApi.class)
abstract class AheadDecoder {
    /** Where the decoded sound goes: PCM in the device's byte order (16-bit, or 32-bit float), with its stream time. */
    interface Out {
        void pcm(ByteBuffer data, long timeUs, int sampleRate, int channels, boolean floats);
    }

    /** Whoever makes the decoders (the tests make their own). */
    interface Maker {
        @Nullable AheadDecoder open(Format format);
    }

    static final Maker DEVICE = AheadDecoder::open;

    /** A decoder for this sound, or null when the device has none that can be used beside the player's. */
    @Nullable static AheadDecoder open(Format f) {
        String mime = f.sampleMimeType;
        if (mime == null) return null;
        AheadDecoder d = Soft.open(f, mime);
        if (d != null) return d;
        FfmpegPcm ff = FfmpegPcm.open(f);
        return ff == null ? null : new Ffmpeg(ff);
    }

    /** Its name, for the log. */
    abstract String name();

    /** One encoded sample in; whatever has been decoded by now out. */
    abstract void decode(byte[] data, int size, long timeUs, Out out) throws IOException;

    /** What is inside is dropped (a gap or a jump in the stream). */
    abstract void flush() throws IOException;

    abstract void release();

    /** Whether two formats can go through one decoder as it is. */
    static boolean same(Format a, Format b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.sampleMimeType == null || !a.sampleMimeType.equals(b.sampleMimeType)) return false;
        if (a.sampleRate != b.sampleRate || a.channelCount != b.channelCount) return false;
        if (a.initializationData.size() != b.initializationData.size()) return false;
        for (int i = 0; i < a.initializationData.size(); i++) {
            if (!java.util.Arrays.equals(a.initializationData.get(i), b.initializationData.get(i))) return false;
        }
        return true;
    }

    private static final class Ffmpeg extends AheadDecoder {
        private final FfmpegPcm ff;

        Ffmpeg(FfmpegPcm ff) {
            this.ff = ff;
        }

        @Override String name() {
            return "ffmpeg";
        }

        @Override void decode(byte[] data, int size, long timeUs, Out out) throws IOException {
            ff.decode(data, size, timeUs, (pcm, t, rate, channels) -> out.pcm(pcm, t, rate, channels, false));
        }

        @Override void flush() {
            ff.flush();
        }

        @Override void release() {
            try {
                ff.release();
            } catch (RuntimeException ignored) {
                // gone already
            }
        }
    }

    /** One of Android's own software decoders, by name. */
    private static final class Soft extends AheadDecoder {
        private static final long WAIT_US = 10_000L, STUCK_MS = 1_500L;

        private final MediaCodec codec;
        private final String name;
        private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        private int rate, channels;
        private boolean floats;

        private Soft(MediaCodec codec, String name, int rate, int channels) {
            this.codec = codec;
            this.name = name;
            this.rate = rate;
            this.channels = channels;
        }

        /** A software decoder's name for this kind of sound, or null: only those that are software for certain. */
        private static String softName(String mime) {
            MediaCodecInfo[] all = new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
            for (MediaCodecInfo i : all) {
                if (i.isEncoder()) continue;
                String n = i.getName();
                boolean soft = Build.VERSION.SDK_INT >= 29 ? i.isSoftwareOnly()
                        : n.startsWith("OMX.google.") || n.startsWith("c2.android.");
                if (!soft) continue;
                for (String t : i.getSupportedTypes()) if (t.equalsIgnoreCase(mime)) return n;
            }
            return null;
        }

        static Soft open(Format f, String mime) {
            // Only what Android's own software decoders are known for; the rest is FFmpeg's.
            boolean aac = MimeTypes.AUDIO_AAC.equals(mime);
            if (!aac && !MimeTypes.AUDIO_MPEG.equals(mime)) return null;
            if (aac && f.initializationData.isEmpty()) return null;
            MediaCodec c = null;
            try {
                String name = softName(mime);
                if (name == null) return null;
                int rate = f.sampleRate > 0 ? f.sampleRate : 48_000, channels = f.channelCount > 0 ? f.channelCount : 2;
                c = MediaCodec.createByCodecName(name);
                MediaFormat m = MediaFormat.createAudioFormat(mime, rate, channels);
                for (int i = 0; i < f.initializationData.size(); i++) {
                    m.setByteBuffer("csd-" + i, ByteBuffer.wrap(f.initializationData.get(i)));
                }
                if (aac) m.setInteger(MediaFormat.KEY_IS_ADTS, 0);
                // Not the player's work: it may take its time.
                m.setInteger(MediaFormat.KEY_PRIORITY, 1);
                c.configure(m, null, null, 0);
                c.start();
                return new Soft(c, name, rate, channels);
            } catch (IOException | RuntimeException e) {
                if (c != null) {
                    try {
                        c.release();
                    } catch (RuntimeException ignored) {
                        // gone already
                    }
                }
                return null;
            }
        }

        @Override String name() {
            return name;
        }

        @Override void decode(byte[] data, int size, long timeUs, Out out) throws IOException {
            try {
                long since = System.nanoTime();
                boolean queued = false;
                while (!queued) {
                    int in = codec.dequeueInputBuffer(WAIT_US);
                    if (in >= 0) {
                        ByteBuffer b = codec.getInputBuffer(in);
                        int n = b == null ? 0 : Math.min(size, b.capacity());
                        if (b != null) {
                            b.clear();
                            // A sample too big for it is no sound of this kind: an empty one goes in its place.
                            if (n == size) b.put(data, 0, size);
                            else n = 0;
                        }
                        codec.queueInputBuffer(in, 0, n, timeUs, 0);
                        queued = true;
                    }
                    drain(out, queued ? 0 : WAIT_US);
                    if (!queued && (System.nanoTime() - since) / 1_000_000L > STUCK_MS) throw new IOException("the decoder is stuck");
                }
            } catch (RuntimeException e) {
                throw new IOException("decoding failed", e);
            }
        }

        private void drain(Out out, long waitUs) {
            while (true) {
                int o = codec.dequeueOutputBuffer(info, waitUs);
                waitUs = 0;
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f = codec.getOutputFormat();
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    floats = f.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == android.media.AudioFormat.ENCODING_PCM_FLOAT;
                    continue;
                }
                if (o == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) continue;
                if (o < 0) return;
                ByteBuffer b = codec.getOutputBuffer(o);
                try {
                    if (b != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        b.position(info.offset).limit(info.offset + info.size);
                        out.pcm(b.order(ByteOrder.nativeOrder()), info.presentationTimeUs, rate, channels, floats);
                    }
                } finally {
                    codec.releaseOutputBuffer(o, false);
                }
            }
        }

        @Override void flush() throws IOException {
            try {
                codec.flush();
            } catch (RuntimeException e) {
                throw new IOException("the decoder wouldn't flush", e);
            }
        }

        @Override void release() {
            try {
                codec.stop();
            } catch (RuntimeException ignored) {
                // stopped already
            }
            try {
                codec.release();
            } catch (RuntimeException ignored) {
                // gone already
            }
        }
    }
}
