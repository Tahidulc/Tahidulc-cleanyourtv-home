package androidx.media3.decoder.ffmpeg;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.decoder.SimpleDecoderOutputBuffer;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Homefield's own class, kept in the FFmpeg extension's package so that it can use that library's audio decoder as it
 * is (the decoder is not public; the player reaches it only through its renderer): sound decoded to 16-bit PCM off the
 * player's path, for the automatic subtitles' look-ahead (captions.AheadDecoder). It covers what the device has no
 * software decoder of its own for: MPEG-1 Layer II, AC-3 and E-AC-3, as UK channels send. The player's own decoder is
 * another instance; nothing is shared with it. Take this file away and those channels' subtitles simply listen at the
 * speaker as before.
 */
@OptIn(markerClass = UnstableApi.class)
public final class FfmpegPcm {
    /** Where the decoded sound goes: 16-bit PCM in the device's byte order, with its time in the stream. */
    public interface Out {
        void pcm(ByteBuffer data, long timeUs, int sampleRate, int channels);
    }

    /** As the player's renderer sets its decoder up. */
    private static final int BUFFERS = 16, INPUT_BYTES = 960 * 6;
    private static final long STUCK_MS = 1_500;

    private final FfmpegAudioDecoder decoder;

    private FfmpegPcm(FfmpegAudioDecoder decoder) {
        this.decoder = decoder;
    }

    /** A decoder for this sound, or null when the library isn't there or has none for it. */
    @Nullable public static FfmpegPcm open(Format format) {
        try {
            if (format.sampleMimeType == null || !FfmpegLibrary.isAvailable()
                    || !FfmpegLibrary.supportsFormat(format.sampleMimeType)) {
                return null;
            }
            return new FfmpegPcm(new FfmpegAudioDecoder(format, BUFFERS, BUFFERS, INPUT_BYTES, false));
        } catch (FfmpegDecoderException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    /** One encoded sample in; what has been decoded by now out (the decoder works on its own thread, a frame behind). */
    public void decode(byte[] data, int size, long timeUs, Out out) throws IOException {
        try {
            long since = System.nanoTime();
            DecoderInputBuffer in;
            while ((in = decoder.dequeueInputBuffer()) == null) {
                drain(out);
                if ((System.nanoTime() - since) / 1_000_000L > STUCK_MS) throw new IOException("the decoder is stuck");
                Thread.sleep(2);
            }
            in.clear();
            in.ensureSpaceForWrite(size);
            in.data.put(data, 0, size);
            in.flip();
            in.timeUs = timeUs;
            decoder.queueInputBuffer(in);
            drain(out);
        } catch (FfmpegDecoderException | RuntimeException e) {
            throw new IOException("decoding failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("stopped");
        }
    }

    private void drain(Out out) throws FfmpegDecoderException {
        SimpleDecoderOutputBuffer o;
        while ((o = decoder.dequeueOutputBuffer()) != null) {
            try {
                int rate = decoder.getSampleRate(), channels = decoder.getChannelCount();
                if (o.data != null && o.data.hasRemaining() && !o.isEndOfStream() && rate > 0 && channels > 0) {
                    out.pcm(o.data, o.timeUs, rate, channels);
                }
            } finally {
                o.release();
            }
        }
    }

    /** What was queued is dropped (a jump in the stream). */
    public void flush() {
        decoder.flush();
    }

    public void release() {
        decoder.release();
    }
}
