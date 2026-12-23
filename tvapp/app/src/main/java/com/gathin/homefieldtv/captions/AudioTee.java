package com.gathin.homefieldtv.captions;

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
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.SniffFailure;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.text.SubtitleParser;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * The sound of one stream as the player loads it, kept for the automatic subtitles' look-ahead: the player holds
 * seconds of the stream ahead of the picture, so the words can be worked out before they are heard. Nothing is opened
 * a second time. The stream's extractors are wrapped (wrap()): everything they give goes to the player exactly as it
 * was, by the same calls in the same order, and each whole sample of sound is also copied, still encoded, with its time
 * and its format, into a ring (SampleRing) that a reader on another thread decodes behind (AheadFeed). The copying is
 * done after the player's own output has taken the bytes, never waits, and can fail without the player hearing of it:
 * any trouble turns this tee off for good (the subtitles go back to listening at the speaker). One tee for one stream;
 * a new stream has a new one.
 */
@OptIn(markerClass = UnstableApi.class)
public final class AudioTee {
    /** Sound tracks followed at most (the main one, other languages, audio description). */
    static final int TRACKS = 4;
    /** A track with no sound this long after another's newest belongs to a stream the player has left. */
    static final long STALE_MS = 20_000;
    /** A sample bigger than this is not sound as the subtitles know it. */
    private static final int SAMPLE_MOST = 512 * 1024;

    /** One sound track of the stream: the player's own output for it, the last format seen, and its samples. */
    static final class Track {
        final TrackOutput owner;
        volatile Format format;
        /** The name the stream's playlist gives the stream it came in (HLS). */
        volatile String listId;
        /** When its newest sample came (ms on a clock that only runs forward); whether its samples are kept at all. */
        volatile long lastAdd;
        volatile boolean wanted = true;
        private SampleRing ring;

        Track(TrackOutput owner) {
            this.owner = owner;
        }

        synchronized SampleRing ring() {
            if (ring == null) ring = new SampleRing();
            return ring;
        }

        synchronized void drop() {
            ring = null;
        }
    }

    private final Track[] tracks = new Track[TRACKS];
    private volatile int count;
    private volatile boolean armed, dead, packed;

    /** Copying on (something will read it) or off (everything only passes through; what was kept is let go). */
    public void arm(boolean on) {
        armed = on;
        if (!on) for (int i = 0; i < count; i++) tracks[i].drop();
    }

    public boolean armed() {
        return armed;
    }

    /** Turned off for good by trouble while copying. */
    public boolean dead() {
        return dead;
    }

    /** The stream's sound comes in a form whose times the copies don't carry (HLS packed audio): no look-ahead. */
    public boolean packed() {
        return packed;
    }

    boolean on() {
        return armed && !dead;
    }

    /** Trouble while copying: off for good, everything only passes through from here. */
    void die() {
        dead = true;
    }

    private static long clock() {
        return System.nanoTime() / 1_000_000L;
    }

    private synchronized Track trackFor(TrackOutput owner) {
        for (int i = 0; i < count; i++) if (tracks[i].owner == owner) return tracks[i];
        Track t = new Track(owner);
        t.lastAdd = clock();
        if (count < TRACKS) {
            tracks[count] = t;
            count++;
            return t;
        }
        // Full: the one silent longest makes way (the player prepared the stream again and has new outputs for it).
        int oldest = 0;
        for (int i = 1; i < count; i++) if (tracks[i].lastAdd < tracks[oldest].lastAdd) oldest = i;
        tracks[oldest].wanted = false;
        tracks[oldest].drop();
        tracks[oldest] = t;
        return t;
    }

    /** Only this track's sound is kept from now on (the one being played); the others' is let go. */
    synchronized void keepOnly(Track keep) {
        for (int i = 0; i < count; i++) {
            Track t = tracks[i];
            boolean want = t == keep;
            if (t.wanted && !want) t.drop();
            t.wanted = want;
        }
    }

    int trackCount() {
        return count;
    }

    Track track(int i) {
        return tracks[i];
    }

    /**
     * The track the player is playing, by the format it says it plays: the same kind of sound and the same name (the
     * stream's own, or its playlist's); or the only track of that kind there is. Null when it can't be told.
     */
    @Nullable synchronized Track playing(@Nullable Format played) {
        if (played == null || dead) return null;
        long newest = Long.MIN_VALUE;
        for (int i = 0; i < count; i++) newest = Math.max(newest, tracks[i].lastAdd);
        Track lone = null, named = null;
        int alike = 0;
        for (int i = 0; i < count; i++) {
            Track t = tracks[i];
            Format f = t.format;
            if (f == null || f.sampleMimeType == null || !f.sampleMimeType.equals(played.sampleMimeType)) continue;
            // An output the player has left behind (it prepared the stream again) says nothing about now.
            if (newest - t.lastAdd > STALE_MS) continue;
            if (played.id != null && (played.id.equals(f.id) || played.id.equals(t.listId))) {
                if (named == null || t.lastAdd > named.lastAdd) named = t;
            }
            alike++;
            lone = t;
        }
        if (named != null) return named;
        return alike == 1 && !packed ? lone : null;
    }

    // ---- the wrapping ---------------------------------------------------------------------------------------------

    /** A stream that isn't HLS: its extractors, each handing its sound on here too. */
    public ExtractorsFactory wrap(ExtractorsFactory inner) {
        return new ExtractorsFactory() {
            @SuppressWarnings("deprecation")
            @NonNull @Override public ExtractorsFactory experimentalSetTextTrackTranscodingEnabled(boolean on) {
                inner.experimentalSetTextTrackTranscodingEnabled(on);
                return this;
            }

            @NonNull @Override public ExtractorsFactory setSubtitleParserFactory(@NonNull SubtitleParser.Factory f) {
                inner.setSubtitleParserFactory(f);
                return this;
            }

            @NonNull @Override public Extractor[] createExtractors() {
                return wrapped(inner.createExtractors());
            }

            @NonNull @Override public Extractor[] createExtractors(@NonNull Uri uri, @NonNull Map<String, List<String>> headers) {
                return wrapped(inner.createExtractors(uri, headers));
            }
        };
    }

    private Extractor[] wrapped(Extractor[] in) {
        Extractor[] out = new Extractor[in.length];
        for (int i = 0; i < in.length; i++) out[i] = new TeeExtractor(in[i]);
        return out;
    }

    /** An HLS stream: the extractor of each of its segments, handing its sound on here too. */
    public HlsExtractorFactory wrap(HlsExtractorFactory inner) {
        return new HlsExtractorFactory() {
            @NonNull @Override public HlsMediaChunkExtractor createExtractor(@NonNull Uri uri, @NonNull Format format,
                    @Nullable List<Format> muxedCaptionFormats, @NonNull TimestampAdjuster timestampAdjuster,
                    @NonNull Map<String, List<String>> responseHeaders, @NonNull ExtractorInput sniffingExtractorInput,
                    @NonNull PlayerId playerId) throws IOException {
                return new TeeChunkExtractor(inner.createExtractor(uri, format, muxedCaptionFormats, timestampAdjuster,
                        responseHeaders, sniffingExtractorInput, playerId), format.id);
            }

            @NonNull @Override public HlsExtractorFactory setSubtitleParserFactory(@NonNull SubtitleParser.Factory f) {
                inner.setSubtitleParserFactory(f);
                return this;
            }

            @SuppressWarnings("deprecation")
            @NonNull @Override public HlsExtractorFactory experimentalParseSubtitlesDuringExtraction(boolean on) {
                inner.experimentalParseSubtitlesDuringExtraction(on);
                return this;
            }

            @NonNull @Override public Format getOutputTextFormat(@NonNull Format sourceFormat) {
                return inner.getOutputTextFormat(sourceFormat);
            }
        };
    }

    private final class TeeExtractor implements Extractor {
        private final Extractor inner;

        TeeExtractor(Extractor inner) {
            this.inner = inner;
        }

        @Override public boolean sniff(@NonNull ExtractorInput input) throws IOException {
            return inner.sniff(input);
        }

        @NonNull @Override public List<SniffFailure> getSniffFailureDetails() {
            return inner.getSniffFailureDetails();
        }

        @Override public void init(@NonNull ExtractorOutput output) {
            inner.init(new TeeExtractorOutput(output, null, false));
        }

        @Override public int read(@NonNull ExtractorInput input, @NonNull PositionHolder seekPosition) throws IOException {
            return inner.read(input, seekPosition);
        }

        @Override public void seek(long position, long timeUs) {
            inner.seek(position, timeUs);
        }

        @Override public void release() {
            inner.release();
        }

        /** The player looks at what kind of extractor it really is (an MP3's seeking, its error messages). */
        @NonNull @Override public Extractor getUnderlyingImplementation() {
            return inner.getUnderlyingImplementation();
        }
    }

    private final class TeeChunkExtractor implements HlsMediaChunkExtractor {
        private final HlsMediaChunkExtractor inner;
        private final String listId;

        TeeChunkExtractor(HlsMediaChunkExtractor inner, String listId) {
            this.inner = inner;
            this.listId = listId;
        }

        @Override public void init(@NonNull ExtractorOutput output) {
            boolean isPacked = inner.isPackedAudioExtractor();
            if (isPacked) packed = true;
            inner.init(new TeeExtractorOutput(output, listId, isPacked));
        }

        @Override public boolean read(@NonNull ExtractorInput input) throws IOException {
            return inner.read(input);
        }

        @Override public boolean isPackedAudioExtractor() {
            return inner.isPackedAudioExtractor();
        }

        @Override public boolean isReusable() {
            return inner.isReusable();
        }

        @NonNull @Override public HlsMediaChunkExtractor recreate() {
            return new TeeChunkExtractor(inner.recreate(), listId);
        }

        @Override public void onTruncatedSegmentParsed() {
            inner.onTruncatedSegmentParsed();
        }
    }

    /** The player's outputs for an extractor's tracks: the sound's wrapped, the rest as they are. */
    private final class TeeExtractorOutput implements ExtractorOutput {
        private final ExtractorOutput to;
        private final String listId;
        private final boolean passOnly;

        TeeExtractorOutput(ExtractorOutput to, String listId, boolean passOnly) {
            this.to = to;
            this.listId = listId;
            this.passOnly = passOnly;
        }

        @NonNull @Override public TrackOutput track(int id, int type) {
            TrackOutput out = to.track(id, type);
            if (type != C.TRACK_TYPE_AUDIO || passOnly || dead || out instanceof DiscardingTrackOutput) return out;
            try {
                Track t = trackFor(out);
                if (t == null) return out;
                if (listId != null) t.listId = listId;
                return new TeeOutput(out, t);
            } catch (Throwable e) {
                die();
                return out;
            }
        }

        @Override public void endTracks() {
            to.endTracks();
        }

        @Override public void seekMap(@NonNull SeekMap seekMap) {
            to.seekMap(seekMap);
        }
    }

    /**
     * A sound track's output: every call goes to the player's own first, as it came; then the bytes it took are
     * copied, and at the end of each sample the whole of it goes into the ring.
     */
    final class TeeOutput implements TrackOutput {
        private final TrackOutput to;
        private final Track track;
        private final Passing passing = new Passing();
        private byte[] buf = new byte[8 * 1024];
        private int filled;
        /** Bytes of the sample now passing were missed (the tee was off, or a part it can't follow): it is let go. */
        private boolean partial;
        private boolean was;

        TeeOutput(TrackOutput to, Track track) {
            this.to = to;
            this.track = track;
            was = on();
        }

        /** The player's reading of the stream's bytes, with a copy of what it read. */
        private final class Passing implements DataReader {
            DataReader in;

            @Override public int read(@NonNull byte[] buffer, int offset, int length) throws IOException {
                int n = in.read(buffer, offset, length);
                if (n > 0) copy(buffer, offset, n);
                return n;
            }
        }

        /** Whether this call's bytes are copied; coming on between samples starts at the next whole one. */
        private boolean copying() {
            boolean now = on() && track.wanted;
            if (now && !was) {
                filled = 0;
                partial = true;
            }
            was = now;
            return now;
        }

        @Override public void format(@NonNull Format format) {
            to.format(format);
            track.format = format;
        }

        @Override public int sampleData(@NonNull DataReader input, int length, boolean allowEndOfInput, int sampleDataPart)
                throws IOException {
            if (!copying()) return to.sampleData(input, length, allowEndOfInput, sampleDataPart);
            if (sampleDataPart != SAMPLE_DATA_PART_MAIN) {
                partial = true;
                return to.sampleData(input, length, allowEndOfInput, sampleDataPart);
            }
            passing.in = input;
            try {
                return to.sampleData(passing, length, allowEndOfInput, sampleDataPart);
            } finally {
                passing.in = null;
            }
        }

        @Override public void sampleData(@NonNull ParsableByteArray data, int length, int sampleDataPart) {
            if (!copying()) {
                to.sampleData(data, length, sampleDataPart);
                return;
            }
            int from = data.getPosition();
            to.sampleData(data, length, sampleDataPart);
            if (sampleDataPart != SAMPLE_DATA_PART_MAIN || data.getPosition() - from != length) partial = true;
            else copy(data.getData(), from, length);
        }

        private void copy(byte[] src, int offset, int n) {
            if (partial) return;
            try {
                if (filled + n > SAMPLE_MOST) {
                    partial = true;
                    filled = 0;
                    return;
                }
                if (filled + n > buf.length) buf = java.util.Arrays.copyOf(buf, Math.max(filled + n, buf.length * 2));
                System.arraycopy(src, offset, buf, filled, n);
                filled += n;
            } catch (Throwable e) {
                die();
            }
        }

        @Override public void sampleMetadata(long timeUs, int flags, int size, int offset, @Nullable CryptoData cryptoData) {
            to.sampleMetadata(timeUs, flags, size, offset, cryptoData);
            if (!copying()) return;
            try {
                // The sample is the size bytes that end offset before the end of what has come; what follows it is
                // the start of the next.
                int end = filled - offset;
                boolean whole = !partial && size > 0 && offset >= 0 && end - size >= 0;
                boolean plain = cryptoData == null && (flags & C.BUFFER_FLAG_ENCRYPTED) == 0;
                track.lastAdd = clock();
                if (whole && plain && track.format != null) {
                    track.ring().add(buf, end - size, size, timeUs, flags, track.format);
                }
                if (offset <= 0) {
                    filled = 0;
                    partial = false;
                } else if (!partial && end >= 0) {
                    System.arraycopy(buf, end, buf, 0, offset);
                    filled = offset;
                } else {
                    // The bytes of the next one that have come already were missed: it is let go too.
                    filled = 0;
                    partial = true;
                }
            } catch (Throwable e) {
                die();
            }
        }
    }
}
