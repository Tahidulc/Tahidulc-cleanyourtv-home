package com.gathin.tvhomephone.captions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.DataReader;
import androidx.media3.common.Format;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Made-up parts of a player for the look-ahead's tests: its outputs, an extractor, a stream of sound. */
@OptIn(markerClass = UnstableApi.class)
final class TeeKit {
    private TeeKit() {}

    /** The player's own output for a track: every call it got, in order, and the bytes it took. */
    static final class Taken implements TrackOutput {
        final List<String> calls = new ArrayList<>();
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        /** It takes this many bytes of a reader at a time at most (as a full buffer makes the real one do). */
        int atMost = Integer.MAX_VALUE;

        @Override public void format(@NonNull Format format) {
            calls.add("format " + format.sampleMimeType + " " + format.id);
        }

        @Override public int sampleData(@NonNull DataReader input, int length, boolean allowEndOfInput, int part)
                throws IOException {
            int want = Math.min(length, atMost);
            byte[] b = new byte[want + 3];
            int n = input.read(b, 3, want);
            if (n == C.RESULT_END_OF_INPUT) {
                if (allowEndOfInput) return n;
                throw new EOFException();
            }
            bytes.write(b, 3, n);
            calls.add("read " + n + " of " + length + " part " + part);
            return n;
        }

        @Override public void sampleData(@NonNull ParsableByteArray data, int length, int part) {
            byte[] b = new byte[length];
            data.readBytes(b, 0, length);
            bytes.write(b, 0, length);
            calls.add("bytes " + length + " part " + part);
        }

        @Override public void sampleMetadata(long timeUs, int flags, int size, int offset, @Nullable CryptoData crypto) {
            calls.add("sample " + timeUs + " " + flags + " " + size + " " + offset + " " + (crypto != null));
        }
    }

    /** The player's outputs for an extractor: a Taken for each track asked for, the same one when asked again. */
    static final class Outputs implements ExtractorOutput {
        final List<Integer> ids = new ArrayList<>();
        final List<TrackOutput> outs = new ArrayList<>();
        final List<String> calls = new ArrayList<>();
        /** What a track not wanted gets instead (as the player gives for sound it isn't to load). */
        TrackOutput instead;

        @NonNull @Override public TrackOutput track(int id, int type) {
            calls.add("track " + id + " " + type);
            int i = ids.indexOf(id);
            if (i >= 0) return outs.get(i);
            TrackOutput t = instead != null ? instead : new Taken();
            ids.add(id);
            outs.add(t);
            return t;
        }

        Taken taken(int id) {
            return (Taken) outs.get(ids.indexOf(id));
        }

        @Override public void endTracks() {
            calls.add("endTracks");
        }

        @Override public void seekMap(@NonNull SeekMap seekMap) {
            calls.add("seekMap");
        }
    }

    /** An extractor that does nothing itself: the test plays its part through the output it was given. */
    static class Blank implements Extractor {
        ExtractorOutput output;
        final List<String> calls = new ArrayList<>();

        @Override public boolean sniff(@NonNull ExtractorInput input) {
            calls.add("sniff");
            return true;
        }

        @Override public void init(@NonNull ExtractorOutput out) {
            output = out;
            calls.add("init");
        }

        @Override public int read(@NonNull ExtractorInput input, @NonNull PositionHolder seekPosition) {
            calls.add("read");
            return RESULT_CONTINUE;
        }

        @Override public void seek(long position, long timeUs) {
            calls.add("seek " + position + " " + timeUs);
        }

        @Override public void release() {
            calls.add("release");
        }
    }

    /** A source of bytes that gives them a few at a time. */
    static DataReader reader(byte[] all, int atMost) {
        int[] at = {0};
        return (buffer, offset, length) -> {
            if (at[0] >= all.length) return C.RESULT_END_OF_INPUT;
            int n = Math.min(Math.min(length, atMost), all.length - at[0]);
            System.arraycopy(all, at[0], buffer, offset, n);
            at[0] += n;
            return n;
        };
    }

    static Format sound(String mime, String id) {
        return new Format.Builder().setSampleMimeType(mime).setId(id).setSampleRate(48_000).setChannelCount(2).build();
    }

    /** The tee's wrapped output for one sound track of a made-up stream that isn't HLS, with the player's own beside it. */
    static final class Line {
        final Blank extractor = new Blank();
        final Outputs outputs = new Outputs();
        final Extractor wrapped;
        TrackOutput out;
        Taken taken;

        Line(AudioTee tee) {
            ExtractorsFactory inner = new ExtractorsFactory() {
                @NonNull @Override public Extractor[] createExtractors() {
                    return new Extractor[]{extractor};
                }
            };
            wrapped = tee.wrap(inner).createExtractors()[0];
            wrapped.init(outputs);
        }

        Line track(int id) {
            out = extractor.output.track(id, C.TRACK_TYPE_AUDIO);
            taken = outputs.taken(id);
            return this;
        }

        /** One sample of sound given whole, as bytes. */
        void sample(byte[] b, long timeUs) {
            out.sampleData(new ParsableByteArray(b), b.length);
            out.sampleMetadata(timeUs, C.BUFFER_FLAG_KEY_FRAME, b.length, 0, null);
        }
    }

    // ---- a made-up stream of sound whose "encoded" samples are the PCM itself ------------------------------------

    /** A sample is 20 ms: 320 frames of 16 kHz mono. */
    static final int FRAMES = 320;
    static final long SAMPLE_US = 20_000;

    /** The value of the frame numbered so in the made-up stream. */
    static short value(long frame) {
        return (short) (frame % 30_000);
    }

    /** The sample numbered so (it is at k * SAMPLE_US in the stream). */
    static byte[] pcm(long k) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(FRAMES * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int j = 0; j < FRAMES; j++) b.putShort(value(k * FRAMES + j));
        return b.array();
    }

    /** The stream's sound from one second to another, loaded through a line. */
    static void load(Line line, double fromS, double toS) {
        for (long k = Math.round(fromS * 50); k < Math.round(toS * 50); k++) line.sample(pcm(k), k * SAMPLE_US);
    }

    /** A "decoder" for it: what goes in comes out, as 16 kHz mono. */
    static final class Plain extends AheadDecoder {
        volatile int flushes, released, decoded;
        volatile boolean broken;

        @Override String name() {
            return "plain";
        }

        @Override void decode(byte[] data, int size, long timeUs, Out out) throws IOException {
            if (broken) throw new IOException("the codec died");
            decoded++;
            out.pcm(java.nio.ByteBuffer.wrap(data, 0, size).order(java.nio.ByteOrder.LITTLE_ENDIAN), timeUs, 16_000, 1, false);
        }

        @Override void flush() {
            flushes++;
        }

        @Override void release() {
            released++;
        }
    }

    /** A sample whose bytes say which one it is. */
    static byte[] bytes(long k, int len) {
        byte[] b = new byte[len];
        for (int i = 0; i < len; i++) b[i] = (byte) (k * 31 + i * 7 + 1);
        return b;
    }

    /** What the ring holds, read out: {time, flags} and the bytes of each sample. */
    static List<byte[]> held(SampleRing r, List<long[]> about) {
        List<byte[]> out = new ArrayList<>();
        SampleRing.Sample s = new SampleRing.Sample();
        long q = r.find(Long.MIN_VALUE);
        while (r.read(q, s)) {
            out.add(java.util.Arrays.copyOf(s.data, s.size));
            if (about != null) about.add(new long[]{s.timeUs, s.flags});
            q = s.seq + 1;
        }
        return out;
    }
}
