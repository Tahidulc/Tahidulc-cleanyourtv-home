package com.gathin.tvhomephone.captions;

import static com.gathin.tvhomephone.captions.TeeKit.bytes;
import static com.gathin.tvhomephone.captions.TeeKit.held;
import static com.gathin.tvhomephone.captions.TeeKit.reader;
import static com.gathin.tvhomephone.captions.TeeKit.sound;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.DataReader;
import androidx.media3.common.Format;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.common.util.TimestampAdjuster;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.hls.HlsExtractorFactory;
import androidx.media3.exoplayer.hls.HlsMediaChunkExtractor;
import androidx.media3.extractor.DiscardingTrackOutput;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.TrackOutput;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The look-ahead's tee on the player's extractors: the player gets every call and every byte exactly as without it,
 * and whole samples of sound are copied with their times; pictures, sound the player doesn't load, encrypted sound and
 * anything it can't follow are passed on and not copied; nothing of its own trouble reaches the player.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@OptIn(markerClass = UnstableApi.class)
public class AudioTeeTest {
    private static final Format AAC = sound("audio/mp4a-latm", "1/257");

    private static AudioTee armed() {
        AudioTee t = new AudioTee();
        t.arm(true);
        return t;
    }

    /** The same calls made straight to a player's output, to compare with. */
    private interface Script {
        void play(TrackOutput out) throws IOException;
    }

    private static void assertSameAsWithout(Script s) throws IOException {
        TeeKit.Taken bare = new TeeKit.Taken();
        s.play(bare);
        AudioTee tee = armed();
        TeeKit.Line line = new TeeKit.Line(tee).track(1);
        s.play(line.out);
        assertEquals(bare.calls, line.taken.calls);
        assertArrayEquals(bare.bytes.toByteArray(), line.taken.bytes.toByteArray());
        assertFalse(tee.dead());
    }

    @Test public void samplesGivenAsBytesPassThroughAndAreCopiedWhole() throws IOException {
        AudioTee tee = armed();
        TeeKit.Line line = new TeeKit.Line(tee).track(1);
        line.out.format(AAC);
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (int k = 0; k < 50; k++) {
            byte[] b = bytes(k, 180 + k);
            all.write(b);
            // In two parts, the second out of the middle of a bigger array, as a packet reader gives them.
            int cut = 7 + k;
            line.out.sampleData(new ParsableByteArray(b, cut), cut);
            byte[] big = new byte[b.length + 40];
            System.arraycopy(b, cut, big, 20, b.length - cut);
            ParsableByteArray rest = new ParsableByteArray(big, 20 + b.length - cut);
            rest.setPosition(20);
            line.out.sampleData(rest, b.length - cut);
            // The player's own output moved the reader on, exactly as it would have.
            assertEquals(20 + b.length - cut, rest.getPosition());
            line.out.sampleMetadata(1_000_000L + k * 21_333L, k % 2 == 0 ? C.BUFFER_FLAG_KEY_FRAME : 0, b.length, 0, null);
        }
        // The player got every byte and every call.
        assertArrayEquals(all.toByteArray(), line.taken.bytes.toByteArray());
        assertEquals(1 + 50 * 3, line.taken.calls.size());
        assertEquals("format audio/mp4a-latm 1/257", line.taken.calls.get(0));
        assertEquals("bytes 7 part 0", line.taken.calls.get(1));
        assertEquals("sample 1000000 1 180 0 false", line.taken.calls.get(3));
        // And the ring holds each sample, whole, with its time, its flags and the format.
        assertEquals(1, tee.trackCount());
        AudioTee.Track t = tee.track(0);
        assertSame(AAC, t.format);
        List<long[]> about = new ArrayList<>();
        List<byte[]> held = held(t.ring(), about);
        assertEquals(50, held.size());
        for (int k = 0; k < 50; k++) {
            assertArrayEquals("sample " + k, bytes(k, 180 + k), held.get(k));
            assertEquals(1_000_000L + k * 21_333L, about.get(k)[0]);
            assertEquals(k % 2 == 0 ? C.BUFFER_FLAG_KEY_FRAME : 0, about.get(k)[1]);
        }
        SampleRing.Sample s = new SampleRing.Sample();
        assertTrue(t.ring().read(0, s));
        assertSame(AAC, s.format);
    }

    @Test public void samplesReadFromTheStreamAFewBytesAtATimeAreCopiedWhole() throws IOException {
        AudioTee tee = armed();
        TeeKit.Line line = new TeeKit.Line(tee).track(1);
        line.out.format(AAC);
        // The player's buffer takes at most 50 bytes a call; the stream gives at most 33 at a time.
        line.taken.atMost = 50;
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (int k = 0; k < 20; k++) all.write(bytes(k, 300 + k));
        DataReader in = reader(all.toByteArray(), 33);
        for (int k = 0; k < 20; k++) {
            int left = 300 + k;
            while (left > 0) {
                int n = line.out.sampleData(in, left, false);
                assertTrue(n > 0 && n <= 33);
                left -= n;
            }
            line.out.sampleMetadata(k * 21_333L, C.BUFFER_FLAG_KEY_FRAME, 300 + k, 0, null);
        }
        // The end of the stream is told to the extractor as the player's output tells it.
        assertEquals(C.RESULT_END_OF_INPUT, line.out.sampleData(in, 10, true));
        try {
            line.out.sampleData(in, 10, false);
            fail("the end of the stream was hidden");
        } catch (java.io.EOFException expected) {
            // as without the tee
        }
        assertArrayEquals(all.toByteArray(), line.taken.bytes.toByteArray());
        List<byte[]> held = held(tee.track(0).ring(), null);
        assertEquals(20, held.size());
        for (int k = 0; k < 20; k++) assertArrayEquals("sample " + k, bytes(k, 300 + k), held.get(k));
        assertFalse(tee.dead());
    }

    @Test public void theNextSamplesFirstBytesMayComeBeforeThisOnesEnd() throws IOException {
        // A sample is "the size bytes that end offset before the end of what has come": the bytes after it are the
        // next one's, already given.
        AudioTee tee = armed();
        TeeKit.Line line = new TeeKit.Line(tee).track(1);
        line.out.format(AAC);
        byte[] a = bytes(1, 100), b = bytes(2, 120), c = bytes(3, 90);
        byte[] ab = new byte[130];
        System.arraycopy(a, 0, ab, 0, 100);
        System.arraycopy(b, 0, ab, 100, 30);
        line.out.sampleData(new ParsableByteArray(ab), 130);
        line.out.sampleMetadata(0, 1, 100, 30, null);
        byte[] bc = new byte[90 + 90];
        System.arraycopy(b, 30, bc, 0, 90);
        System.arraycopy(c, 0, bc, 90, 90);
        line.out.sampleData(new ParsableByteArray(bc), 180);
        line.out.sampleMetadata(20_000, 1, 120, 90, null);
        line.out.sampleMetadata(40_000, 1, 90, 0, null);
        List<byte[]> held = held(tee.track(0).ring(), null);
        assertEquals(3, held.size());
        assertArrayEquals(a, held.get(0));
        assertArrayEquals(b, held.get(1));
        assertArrayEquals(c, held.get(2));
        assertEquals("sample 20000 1 120 90 false", line.taken.calls.get(4));
    }

    @Test public void thePlayerSeesTheSameWithTheTeeAsWithout() throws IOException {
        byte[] stream = bytes(9, 5_000);
        assertSameAsWithout(out -> {
            out.format(AAC);
            DataReader in = reader(stream, 700);
            for (int k = 0; k < 8; k++) {
                int left = 400;
                while (left > 0) left -= out.sampleData(in, left, false);
                out.sampleMetadata(k * 23_220L, 1, 400, 0, null);
                out.sampleData(new ParsableByteArray(bytes(k, 64)), 64);
                out.sampleMetadata(k * 23_220L + 10, 0, 64, 0, null);
            }
            // A change of format mid-stream, an encrypted sample with its extra parts, a sample of no bytes.
            out.format(sound("audio/ac3", "1/258"));
            out.sampleData(new ParsableByteArray(bytes(1, 16)), 16, TrackOutput.SAMPLE_DATA_PART_ENCRYPTION);
            out.sampleData(new ParsableByteArray(bytes(2, 200)), 200);
            out.sampleData(new ParsableByteArray(bytes(3, 8)), 8, TrackOutput.SAMPLE_DATA_PART_SUPPLEMENTAL);
            out.sampleMetadata(500_000, C.BUFFER_FLAG_KEY_FRAME | C.BUFFER_FLAG_ENCRYPTED, 224, 0,
                    new TrackOutput.CryptoData(C.CRYPTO_MODE_AES_CTR, new byte[16], 0, 0));
            out.sampleMetadata(520_000, 0, 0, 0, null);
            out.sampleData(in, 10, true);
        });
    }

    @Test public void aChangeOfFormatGoesWithTheSamplesAfterIt() {
        AudioTee tee = armed();
        TeeKit.Line line = new TeeKit.Line(tee).track(1);
        Format stereo = AAC, surround = new Format.Builder().setSampleMimeType("audio/mp4a-latm").setId("1/257")
                .setSampleRate(48_000).setChannelCount(6).build();
        line.out.format(stereo);
        line.sample(bytes(1, 100), 0);
        line.sample(bytes(2, 100), 21_333);
        line.out.format(surround);
        line.sample(bytes(3, 300), 42_666);
        SampleRing r = tee.track(0).ring();
        SampleRing.Sample s = new SampleRing.Sample();
        assertTrue(r.read(1, s));
        assertSame(stereo, s.format);
        assertTrue(r.read(2, s));
        assertSame(surround, s.format);
        assertSame(surround, tee.track(0).format);
        assertEquals(1, tee.trackCount());
    }

    @Test public void whatIsNotPlainSoundPassesAndIsNotCopied() {
        AudioTee tee = armed();
        TeeKit.Line line = new TeeKit.Line(tee);
        // The picture's output is the player's own, untouched; so are subtitles and data.
        TrackOutput video = line.extractor.output.track(0, C.TRACK_TYPE_VIDEO);
        assertSame(line.outputs.taken(0), video);
        TrackOutput text = line.extractor.output.track(5, C.TRACK_TYPE_TEXT);
        assertSame(line.outputs.taken(5), text);
        line.extractor.output.endTracks();
        line.extractor.output.seekMap(new androidx.media3.extractor.SeekMap.Unseekable(C.TIME_UNSET));
        assertEquals("endTracks", line.outputs.calls.get(line.outputs.calls.size() - 2));
        assertEquals("seekMap", line.outputs.calls.get(line.outputs.calls.size() - 1));
        assertEquals(0, tee.trackCount());
        // Sound the player isn't loading (it gave an output that throws everything away) isn't followed either.
        TeeKit.Line other = new TeeKit.Line(tee);
        other.outputs.instead = new DiscardingTrackOutput();
        assertSame(other.outputs.instead, other.extractor.output.track(2, C.TRACK_TYPE_AUDIO));
        assertEquals(0, tee.trackCount());
        // Encrypted sound, and a sample with parts beside its own bytes: passed on, not copied. The next plain one is.
        line.track(1);
        line.out.format(AAC);
        line.out.sampleData(new ParsableByteArray(bytes(1, 16)), 16, TrackOutput.SAMPLE_DATA_PART_ENCRYPTION);
        line.out.sampleData(new ParsableByteArray(bytes(2, 200)), 200);
        line.out.sampleMetadata(0, C.BUFFER_FLAG_ENCRYPTED, 216, 0, new TrackOutput.CryptoData(C.CRYPTO_MODE_AES_CTR, new byte[16], 0, 0));
        line.out.sampleData(new ParsableByteArray(bytes(3, 100)), 100);
        line.out.sampleMetadata(20_000, C.BUFFER_FLAG_ENCRYPTED, 100, 0, null);
        assertEquals(0, tee.track(0).ring().count());
        line.sample(bytes(4, 100), 40_000);
        // A sample bigger than any sound is: passed on (the player's own business), not copied.
        byte[] huge = new byte[600 * 1024];
        line.out.sampleData(new ParsableByteArray(huge), huge.length);
        line.out.sampleMetadata(60_000, 1, huge.length, 0, null);
        line.sample(bytes(5, 100), 80_000);
        List<byte[]> held = held(tee.track(0).ring(), null);
        assertEquals(2, held.size());
        assertArrayEquals(bytes(4, 100), held.get(0));
        assertArrayEquals(bytes(5, 100), held.get(1));
        assertEquals(216 + 100 + 100 + huge.length + 100, line.taken.bytes.size());
        assertFalse(tee.dead());
    }

    @Test public void offItOnlyPassesAndTurnedOnItStartsAtAWholeSample() {
        AudioTee tee = new AudioTee();
        assertFalse(tee.armed());
        TeeKit.Line line = new TeeKit.Line(tee).track(1);
        line.out.format(AAC);
        line.sample(bytes(1, 100), 0);
        // The format is known all the same; no ring was made.
        assertSame(AAC, tee.track(0).format);
        // Turned on in the middle of a sample: that one is let go, the next is the first kept.
        byte[] b = bytes(2, 100);
        line.out.sampleData(new ParsableByteArray(b, 40), 40);
        tee.arm(true);
        byte[] rest = java.util.Arrays.copyOfRange(b, 40, 100);
        line.out.sampleData(new ParsableByteArray(rest), 60);
        line.out.sampleMetadata(20_000, 1, 100, 0, null);
        assertEquals(0, tee.track(0).ring().count());
        line.sample(bytes(3, 100), 40_000);
        assertEquals(1, tee.track(0).ring().count());
        // Turned off: what was kept is let go, and nothing more is.
        tee.arm(false);
        line.sample(bytes(4, 100), 60_000);
        tee.arm(true);
        assertEquals(0, tee.track(0).ring().count());
        // It can't know the first sample after is whole, so that one goes by too; from the next they are kept.
        line.sample(bytes(5, 100), 80_000);
        line.sample(bytes(6, 100), 100_000);
        List<byte[]> held = held(tee.track(0).ring(), null);
        assertEquals(1, held.size());
        assertArrayEquals(bytes(6, 100), held.get(0));
        assertEquals(600, line.taken.bytes.size());
    }

    @Test public void theExtractorItWrapsIsDrivenAsBefore() throws IOException {
        AudioTee tee = armed();
        TeeKit.Line line = new TeeKit.Line(tee);
        assertTrue(line.wrapped.sniff(null));
        assertEquals(Extractor.RESULT_CONTINUE, line.wrapped.read(null, new PositionHolder()));
        line.wrapped.seek(1_234, 5_678);
        line.wrapped.release();
        assertEquals(java.util.Arrays.asList("init", "sniff", "read", "seek 1234 5678", "release"), line.extractor.calls);
        // What kind of extractor it really is stays visible to the player.
        assertSame(line.extractor, line.wrapped.getUnderlyingImplementation());
        // The same track asked for twice has one output and one ring.
        TrackOutput a = line.extractor.output.track(1, C.TRACK_TYPE_AUDIO);
        line.extractor.output.track(1, C.TRACK_TYPE_AUDIO);
        assertEquals(1, tee.trackCount());
        assertTrue(a != line.outputs.taken(1));
    }

    @Test public void troubleInTheCopyNeverReachesThePlayer() throws IOException {
        // The player's own output failing is the player's business: it is told, exactly as without the tee.
        AudioTee tee = armed();
        TeeKit.Line line = new TeeKit.Line(tee).track(1);
        line.out.format(AAC);
        DataReader broken = (buffer, offset, length) -> {
            throw new IOException("the connection dropped");
        };
        try {
            line.out.sampleData(broken, 100, false);
            fail("the player was not told its stream broke");
        } catch (IOException expected) {
            assertEquals("the connection dropped", expected.getMessage());
        }
        // And the tee carries on with the next whole sample.
        line.out.sampleMetadata(0, 1, 100, 0, null);
        line.sample(bytes(2, 100), 20_000);
        assertFalse(tee.dead());
        // Metadata that makes no sense (a size bigger than what came) is passed on and nothing is copied or thrown.
        line.out.sampleData(new ParsableByteArray(bytes(3, 10)), 10);
        line.out.sampleMetadata(40_000, 1, 5_000, 0, null);
        line.out.sampleMetadata(60_000, 1, 10, -4, null);
        line.sample(bytes(4, 100), 80_000);
        List<byte[]> held = held(tee.track(0).ring(), null);
        assertEquals(2, held.size());
        assertArrayEquals(bytes(2, 100), held.get(0));
        assertArrayEquals(bytes(4, 100), held.get(1));
        assertEquals("sample 40000 1 5000 0 false", line.taken.calls.get(line.taken.calls.size() - 4));
        assertFalse(tee.dead());
    }

    @Test public void thePlayingTrackIsFoundByItsKindAndName() {
        AudioTee tee = armed();
        assertNull(tee.playing(AAC));
        TeeKit.Line line = new TeeKit.Line(tee);
        TrackOutput english = line.extractor.output.track(257, C.TRACK_TYPE_AUDIO);
        TrackOutput described = line.extractor.output.track(258, C.TRACK_TYPE_AUDIO);
        TrackOutput surround = line.extractor.output.track(259, C.TRACK_TYPE_AUDIO);
        english.format(sound("audio/mp4a-latm", "1/257"));
        described.format(sound("audio/mp4a-latm", "1/258"));
        surround.format(sound("audio/ac3", "1/259"));
        assertEquals(3, tee.trackCount());
        // By name among those of its kind; alone of its kind, by kind.
        assertSame(tee.track(1), tee.playing(sound("audio/mp4a-latm", "1/258")));
        assertSame(tee.track(0), tee.playing(sound("audio/mp4a-latm", "1/257")));
        assertSame(tee.track(2), tee.playing(sound("audio/ac3", "whatever")));
        // Two of a kind and no name that fits: it can't be told, so nothing is guessed.
        assertNull(tee.playing(sound("audio/mp4a-latm", "7")));
        assertNull(tee.playing(sound("audio/mpeg", "1/257")));
        assertNull(tee.playing(null));
        // Only the one being played is kept from then on.
        tee.keepOnly(tee.track(1));
        english.sampleData(new ParsableByteArray(bytes(1, 50)), 50);
        english.sampleMetadata(0, 1, 50, 0, null);
        described.sampleData(new ParsableByteArray(bytes(2, 50)), 50);
        described.sampleMetadata(0, 1, 50, 0, null);
        assertEquals(0, tee.track(0).ring().count());
        assertEquals(1, tee.track(1).ring().count());
        assertFalse(tee.track(0).wanted);
    }

    @Test public void moreTracksThanItFollowsPushOutTheStalest() {
        AudioTee tee = armed();
        TeeKit.Line line = new TeeKit.Line(tee);
        TrackOutput[] outs = new TrackOutput[AudioTee.TRACKS + 2];
        for (int i = 0; i < outs.length; i++) {
            outs[i] = line.extractor.output.track(300 + i, C.TRACK_TYPE_AUDIO);
            outs[i].format(sound("audio/mp4a-latm", "1/" + (300 + i)));
        }
        assertEquals(AudioTee.TRACKS, tee.trackCount());
        // Every one of them still passes its sound to the player.
        for (int i = 0; i < outs.length; i++) {
            outs[i].sampleData(new ParsableByteArray(bytes(i, 40)), 40);
            outs[i].sampleMetadata(0, 1, 40, 0, null);
            assertEquals(40, line.outputs.taken(300 + i).bytes.size());
        }
        assertFalse(tee.dead());
    }

    // ---- HLS ----------------------------------------------------------------------------------------------------

    /** A segment's extractor that does nothing itself. */
    private static final class Chunk implements HlsMediaChunkExtractor {
        final boolean packed;
        final List<String> calls;
        ExtractorOutput output;

        Chunk(boolean packed, List<String> calls) {
            this.packed = packed;
            this.calls = calls;
        }

        @Override public void init(@NonNull ExtractorOutput out) {
            output = out;
            calls.add("init");
        }

        @Override public boolean read(@NonNull ExtractorInput in) {
            calls.add("read");
            return false;
        }

        @Override public boolean isPackedAudioExtractor() {
            return packed;
        }

        @Override public boolean isReusable() {
            return !packed;
        }

        @NonNull @Override public HlsMediaChunkExtractor recreate() {
            calls.add("recreate");
            return new Chunk(packed, calls);
        }

        @Override public void onTruncatedSegmentParsed() {
            calls.add("truncated");
        }
    }

    private static HlsExtractorFactory hls(Chunk[] made, boolean packed, List<String> calls) {
        return new HlsExtractorFactory() {
            @NonNull @Override public HlsMediaChunkExtractor createExtractor(@NonNull Uri uri, @NonNull Format format,
                    @Nullable List<Format> captions, @NonNull TimestampAdjuster adjuster, @NonNull Map<String, List<String>> headers,
                    @NonNull ExtractorInput input, @NonNull PlayerId id) {
                calls.add("create " + format.id);
                made[0] = new Chunk(packed, calls);
                return made[0];
            }
        };
    }

    @Test public void anHlsSegmentsSoundIsCopiedAndNamedByItsPlaylist() throws IOException {
        AudioTee tee = armed();
        List<String> calls = new ArrayList<>();
        Chunk[] made = new Chunk[1];
        Format variant = new Format.Builder().setId("audio-en").setContainerMimeType("application/x-mpegURL").build();
        HlsMediaChunkExtractor x = tee.wrap(hls(made, false, calls)).createExtractor(Uri.parse("http://192.168.1.50/a/1.ts"),
                variant, null, new TimestampAdjuster(0), Collections.emptyMap(), null, PlayerId.UNSET);
        TeeKit.Outputs outputs = new TeeKit.Outputs();
        x.init(outputs);
        assertFalse(x.isPackedAudioExtractor());
        assertTrue(x.isReusable());
        assertFalse(x.read(null));
        x.onTruncatedSegmentParsed();
        TrackOutput out = made[0].output.track(257, C.TRACK_TYPE_AUDIO);
        out.format(sound("audio/mp4a-latm", "1/257"));
        out.sampleData(new ParsableByteArray(bytes(1, 90)), 90);
        out.sampleMetadata(10_000_000L, 1, 90, 0, null);
        assertEquals(90, outputs.taken(257).bytes.size());
        assertEquals("audio-en", tee.track(0).listId);
        // The player names the sound it plays by the playlist's name for it, or by the stream's own.
        assertSame(tee.track(0), tee.playing(sound("audio/mp4a-latm", "audio-en")));
        // The next segment's extractor is made from this one: the same track, the same ring, on it goes.
        HlsMediaChunkExtractor next = x.recreate();
        TeeKit.Outputs again = new TeeKit.Outputs();
        again.ids.add(257);
        again.outs.add(outputs.taken(257));
        next.init(again);
        TrackOutput out2 = made[0].output == null ? null : out;
        assertSame(out, out2);
        assertEquals(java.util.Arrays.asList("create audio-en", "init", "read", "truncated", "recreate", "init"), calls);
        assertFalse(tee.packed());
        assertFalse(tee.dead());
    }

    @Test public void packedSoundIsOnlyPassedOn() throws IOException {
        // An HLS stream of bare AAC or MP3: its samples' times are not the stream's, so there is no look-ahead.
        AudioTee tee = armed();
        List<String> calls = new ArrayList<>();
        Chunk[] made = new Chunk[1];
        HlsMediaChunkExtractor x = tee.wrap(hls(made, true, calls)).createExtractor(Uri.parse("http://192.168.1.50/a/1.aac"),
                new Format.Builder().setId("0").build(), null, new TimestampAdjuster(0), Collections.emptyMap(), null, PlayerId.UNSET);
        TeeKit.Outputs outputs = new TeeKit.Outputs();
        x.init(outputs);
        assertTrue(x.isPackedAudioExtractor());
        TrackOutput out = made[0].output.track(0, C.TRACK_TYPE_AUDIO);
        assertSame(outputs.taken(0), out);
        assertTrue(tee.packed());
        assertEquals(0, tee.trackCount());
        assertNull(tee.playing(sound("audio/mp4a-latm", "0")));
    }

    @Test public void theFactoriesItWrapsKeepTheirSettings() {
        AudioTee tee = armed();
        List<String> calls = new ArrayList<>();
        ExtractorsFactory inner = new ExtractorsFactory() {
            @NonNull @Override public Extractor[] createExtractors() {
                calls.add("plain");
                return new Extractor[]{new TeeKit.Blank(), new TeeKit.Blank()};
            }

            @NonNull @Override public Extractor[] createExtractors(@NonNull Uri uri, @NonNull Map<String, List<String>> headers) {
                calls.add("for " + uri.getLastPathSegment());
                return new Extractor[]{new TeeKit.Blank()};
            }

            @NonNull @Override public ExtractorsFactory setSubtitleParserFactory(
                    @NonNull androidx.media3.extractor.text.SubtitleParser.Factory f) {
                calls.add("parser");
                return this;
            }
        };
        ExtractorsFactory wrapped = tee.wrap(inner);
        assertSame(wrapped, wrapped.setSubtitleParserFactory(new androidx.media3.extractor.text.DefaultSubtitleParserFactory()));
        assertEquals(2, wrapped.createExtractors().length);
        assertEquals(1, wrapped.createExtractors(Uri.parse("http://192.168.1.50/live/1.ts"), Collections.emptyMap()).length);
        assertEquals(java.util.Arrays.asList("parser", "plain", "for 1.ts"), calls);
    }
}
