package com.gathin.homefieldtv;

import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.DataReader;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.common.util.TimestampAdjuster;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.extractor.DefaultExtractorInput;
import androidx.media3.extractor.DiscardingTrackOutput;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.text.SubtitleParser;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;
import androidx.media3.extractor.ts.TsExtractor;

import com.gathin.homefieldtv.breaks.BlackWatch;
import com.gathin.homefieldtv.breaks.LogoWatch;
import com.gathin.homefieldtv.breaks.QuietMeter;
import com.gathin.homefieldtv.engine.SegmentTee;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * The break intros' look-ahead reader (AheadWatch): a live HLS stream's segments as the player loads them (SegmentTee:
 * its own bytes, no second connection), read before they reach the screen on a thread of its own at the lowest
 * priority. Each segment's MPEG-TS is taken apart (Media3's TsExtractor); its sound decoded by the TV's software AAC
 * decoder for its silent stretches (QuietMeter); and some of its keyframes, as many as the time they take allows, by a
 * software decoder (never a second hardware one), each read as PictureWatch reads the screen: the whole frame (64 x 36,
 * BlackWatch) and the logo's spot beside its reference (80 x 20, LogoWatch). What a segment holds is handed to the main
 * thread by its key (LookAhead.key), its times from its first.
 *
 * <p>The player's loading thread only copies, into the reader's own pieces (a few, used again; more only as the reader
 * finds it needs them, up to a bound), and never waits: a segment with no room, or a third waiting, is let go with its
 * readings. The reader takes each piece as it comes and gives it back once read, so only what it hasn't read yet is
 * kept. Only while a break window is open (start, stop): its decoders made then, and let go on its own thread at stop.
 */
@OptIn(markerClass = UnstableApi.class)
final class AheadReader implements SegmentTee.Sink {
    /** What one segment held (main thread). */
    static final class Segment {
        final String key;
        /** The sound's silent stretches {from, to, from, to...} (ms from the segment's first time); null: not read. */
        long[] quiet;
        /** The sound read from, to (ms from the segment's first time). */
        long heardFrom = -1, heardTo = -1;
        /** Its keyframes read, in order. */
        final List<Frame> frames = new ArrayList<>();
        /** The picture's format ("" for none seen); whether a decoder could read it. */
        String video = "";
        boolean videoRead;

        Segment(String key) {
            this.key = key;
        }
    }

    /** A keyframe read: when (ms from the segment's first time), black or not, its logo spot (LogoWatch.measures; null). */
    static final class Frame {
        final long at;
        final boolean black;
        final float[] measures;

        Frame(long at, boolean black, float[] measures) {
            this.at = at;
            this.black = black;
            this.measures = measures;
        }
    }

    /** Told on the main thread. */
    interface Host {
        void read(Segment s);

        void note(String words);
    }

    /** The pieces the bytes are copied into; the reader starts with FIRST of them, and makes more up to most(). */
    static final int PIECE = 64 * 1024, FIRST = 16, MORE = 16;
    /** Segments waiting behind the one being read, at most: another is let go. */
    static final int WAITING = 2;
    /** Keyframes read this far apart at the least (ms of the stream), or this many times their decoding's time. */
    static final long SPACE_MS = 450L;
    static final int TIMES = 7;
    /** A decoder's wait (µs) for a buffer; a keyframe given up after this long (ms). */
    static final long WAIT_US = 20_000L, DECODE_MOST_MS = 1_500L;
    /** A segment whose bytes stop coming for this long is let go; the reader's wait for the next piece (ns). */
    static final long STALE_MS = 20_000L, PARK_NS = 50_000_000L;
    /** A sample larger than this lets its segment go (a stream that never ends its frames). */
    static final int SAMPLE_MOST = 8 << 20;
    /** The software decoders, in the order tried (the TV's own hardware ones never). */
    static final String[] AVC = {"c2.android.avc.decoder", "OMX.google.h264.decoder"},
            HEVC = {"c2.android.hevc.decoder", "OMX.google.hevc.decoder"},
            AAC = {"c2.android.aac.decoder", "OMX.google.aac.decoder"};
    /** The copies made of the whole frame and of the spot, as PictureWatch's. */
    static final int WHOLE_W = PictureWatch.WHOLE_W, WHOLE_H = PictureWatch.WHOLE_H, SPOT_W = PictureWatch.SPOT_W,
            SPOT_H = PictureWatch.SPOT_H;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Host host;
    private volatile Run run;
    /** The logo's spot and its reference as now lined up (LogoWatch.region), or null. */
    private volatile float[] region;

    AheadReader(Host host) {
        this.host = host;
    }

    boolean running() {
        return run != null;
    }

    /** Main thread: reading from now (the thread made now, never before). */
    void start() {
        if (run != null) return;
        Run r = new Run();
        run = r;
        Thread t = new Thread(r, "break-ahead");
        r.thread = t;
        t.start();
    }

    /** Main thread: no more reading; the decoders let go on the reader's own thread, what was copied given back. */
    void stop() {
        Run r = run;
        run = null;
        if (r != null) r.stop();
    }

    void region(float[] r) {
        region = r;
    }

    /** The player's loading thread: a segment opened. */
    @Nullable @Override public SegmentTee.Copy begin(String key) {
        Run r = run;
        return r == null ? null : r.begin(key);
    }

    /** The most bytes the copies may hold at once, as this TV's memory allows (2 to 8 MB). */
    static int most(long maxHeap) {
        long m = Math.max(2L << 20, Math.min(8L << 20, maxHeap / 32));
        return (int) (m / PIECE);
    }

    private static final class Piece {
        final byte[] b = new byte[PIECE];
        int n;
    }

    /** A segment let go while it was read. */
    private static final class Gone extends IOException {
        Gone(String why) {
            super(why);
        }
    }

    // ---- one run: from start to stop ------------------------------------------------------------------------------------

    private final class Run implements Runnable {
        volatile Thread thread;
        volatile boolean on = true;
        final ConcurrentLinkedQueue<Seg> segs = new ConcurrentLinkedQueue<>();
        final AtomicInteger queued = new AtomicInteger();
        final ConcurrentLinkedQueue<Piece> free = new ConcurrentLinkedQueue<>();
        final int mostPieces = most(Runtime.getRuntime().maxMemory());
        int made;
        /** Segments let go: the reader behind, no room, not plain MPEG-TS; as last told. */
        final AtomicInteger behind = new AtomicInteger(), noRoom = new AtomicInteger(), notTs = new AtomicInteger();
        int toldBehind, toldRoom, toldTs;
        long toldAt;
        final Decoders dec = new Decoders(this);
        /**
         * The picture's and the sound's sample buffers, handed from one segment to the next (Samples.kept): a 4K
         * keyframe's few MB are grown into once a run, not again from 16 KB for every segment (some 4 MB of garbage each).
         */
        byte[] pictureBuf, soundBuf;

        void stop() {
            on = false;
            Thread t = thread;
            if (t != null) LockSupport.unpark(t);
        }

        Seg begin(String key) {
            if (!on) return null;
            if (queued.incrementAndGet() > WAITING + 1) {
                queued.decrementAndGet();
                behind.incrementAndGet();
                return null;
            }
            Seg s = new Seg(this, key);
            segs.add(s);
            wake();
            return s;
        }

        void wake() {
            Thread t = thread;
            if (t != null) LockSupport.unpark(t);
        }

        Piece take() {
            return free.poll();
        }

        void give(Piece p) {
            if (p != null) free.add(p);
        }

        /** More pieces, made on this thread: FIRST to begin with, MORE each time a segment was let go for want of room. */
        void grow(int n) {
            for (int i = 0; i < n && made < mostPieces; i++) {
                free.add(new Piece());
                made++;
            }
        }

        @Override public void run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST);
            int roomSeen = 0;
            try {
                grow(FIRST);
                while (on) {
                    Seg s = segs.peek();
                    if (s == null) {
                        LockSupport.parkNanos(PARK_NS);
                        continue;
                    }
                    Segment out = null;
                    try {
                        out = read(s);
                    } catch (Gone e) {
                        out = null;
                    } catch (IOException | RuntimeException e) {
                        say("a segment couldn't be read (" + e.getClass().getSimpleName() + "): its readings dropped");
                        out = null;
                    }
                    segs.poll();
                    queued.decrementAndGet();
                    s.let();
                    if (out != null && on) hand(out);
                    int room = noRoom.get();
                    if (room != roomSeen) {
                        roomSeen = room;
                        grow(MORE);
                    }
                    lost();
                }
            } catch (OutOfMemoryError e) {
                say("out of memory: the look-ahead stops");
            } finally {
                on = false;
                dec.release();
                for (Seg s; (s = segs.poll()) != null; ) s.let();
                free.clear();
            }
        }

        private void hand(Segment out) {
            main.post(() -> {
                if (run == this) host.read(out);
            });
        }

        private void say(String words) {
            main.post(() -> host.note("look-ahead: " + words));
        }

        /** The segments let go since last told, at most every half minute. */
        private void lost() {
            int b = behind.get(), r = noRoom.get(), t = notTs.get();
            long now = SystemClock.uptimeMillis();
            if ((b == toldBehind && r == toldRoom && t == toldTs) || now - toldAt < 30_000L) return;
            StringBuilder w = new StringBuilder();
            if (b > toldBehind) w.append(b - toldBehind).append(" with the reader behind");
            if (r > toldRoom) w.append(w.length() > 0 ? ", " : "").append(r - toldRoom).append(" with no room to copy them");
            if (t > toldTs) w.append(w.length() > 0 ? ", " : "").append(t - toldTs).append(" not plain MPEG-TS (encrypted, or fMP4)");
            toldBehind = b;
            toldRoom = r;
            toldTs = t;
            toldAt = now;
            say("segments let go, their readings dropped: " + w);
        }

        /** One segment taken apart as its bytes come: its sound and some of its keyframes read. */
        private Segment read(Seg s) throws IOException {
            Segment out = new Segment(s.key);
            Tracks tracks = new Tracks(out);
            TsExtractor ts = new TsExtractor(TsExtractor.MODE_HLS, TsExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA,
                    SubtitleParser.Factory.UNSUPPORTED, new TimestampAdjuster(0),
                    new DefaultTsPayloadReaderFactory(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
                            | DefaultTsPayloadReaderFactory.FLAG_IGNORE_SPLICE_INFO_STREAM),
                    TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES);
            Bytes bytes = new Bytes(s);
            dec.segmentStart();
            try {
                ts.init(tracks);
                DefaultExtractorInput in = new DefaultExtractorInput(bytes, 0, C.LENGTH_UNSET);
                PositionHolder at = new PositionHolder();
                int r = Extractor.RESULT_CONTINUE;
                while (r == Extractor.RESULT_CONTINUE) {
                    if (!on) throw new Gone("stopped");
                    r = ts.read(in, at);
                }
                tracks.end();
            } finally {
                bytes.close();
                ts.release();
                if (tracks.picture != null) pictureBuf = tracks.picture.kept();
                if (tracks.sound != null) soundBuf = tracks.sound.kept();
            }
            return out;
        }

        /** What TsExtractor finds: the first picture and the first sound; the rest let by. */
        private final class Tracks implements ExtractorOutput {
            final Segment out;
            Picture picture;
            Sound sound;

            Tracks(Segment out) {
                this.out = out;
            }

            @NonNull @Override public TrackOutput track(int id, int type) {
                if (type == C.TRACK_TYPE_VIDEO && picture == null) return picture = new Picture(out, pictureBuf);
                if (type == C.TRACK_TYPE_AUDIO && sound == null) return sound = new Sound(out, soundBuf);
                return new DiscardingTrackOutput();
            }

            @Override public void endTracks() {
                // nothing to wait for
            }

            @Override public void seekMap(@NonNull SeekMap m) {
                // a live segment: nothing to seek
            }

            void end() {
                if (sound != null) sound.end();
                else out.quiet = null;
            }
        }

        /** The picture's samples: some keyframes decoded. */
        private final class Picture extends Samples {
            final Segment out;
            Format format;
            long lastKey = Long.MIN_VALUE;

            Picture(Segment out, @Nullable byte[] start) {
                super(start);
                this.out = out;
            }

            @Override public void format(@NonNull Format f) {
                format = f;
                out.video = f.sampleMimeType == null ? "" : f.sampleMimeType;
                out.videoRead = dec.picture(f);
            }

            @Override void sample(long timeUs, int flags, byte[] b, int off, int size) {
                if ((flags & C.BUFFER_FLAG_KEY_FRAME) == 0 || format == null || !out.videoRead) return;
                long ms = timeUs / 1000L;
                if (lastKey != Long.MIN_VALUE && ms - lastKey < Math.max(SPACE_MS, dec.decodeMs() * TIMES)) return;
                Frame f = dec.keyframe(b, off, size, timeUs, region);
                if (f != null) {
                    lastKey = ms;
                    out.frames.add(f);
                }
            }
        }

        /** The sound's samples: decoded for their silence. */
        private final class Sound extends Samples {
            final Segment out;
            boolean aac;

            Sound(Segment out, @Nullable byte[] start) {
                super(start);
                this.out = out;
            }

            @Override public void format(@NonNull Format f) {
                aac = dec.sound(f);
            }

            @Override void sample(long timeUs, int flags, byte[] b, int off, int size) {
                if (aac) dec.soundSample(b, off, size, timeUs);
            }

            void end() {
                if (!aac) {
                    out.quiet = null;
                    return;
                }
                out.quiet = dec.soundEnd();
                out.heardFrom = dec.endFrom;
                out.heardTo = dec.endTo;
            }
        }
    }

    // ---- a segment's copy -------------------------------------------------------------------------------------------------

    /** One segment's bytes: filled on the player's loading thread, read on the reader's. */
    private static final class Seg implements SegmentTee.Copy {
        final Run run;
        final String key;
        final ConcurrentLinkedQueue<Piece> full = new ConcurrentLinkedQueue<>();
        final long born = SystemClock.uptimeMillis();
        /** The loading thread's: the piece being filled, the bytes so far, whether they were seen to be MPEG-TS. */
        private Piece cur;
        private long size;
        private boolean checked;
        volatile boolean done, dropped;

        Seg(Run run, String key) {
            this.run = run;
            this.key = key;
        }

        @Override public boolean write(byte[] b, int off, int len) {
            if (dropped || !run.on) {
                lose();
                return false;
            }
            while (len > 0) {
                if (cur == null) {
                    cur = run.take();
                    if (cur == null) {
                        run.noRoom.incrementAndGet();
                        lose();
                        return false;
                    }
                    cur.n = 0;
                }
                int k = Math.min(len, PIECE - cur.n);
                System.arraycopy(b, off, cur.b, cur.n, k);
                cur.n += k;
                off += k;
                len -= k;
                size += k;
                // the first piece holds the first packets: MPEG-TS starts each with 0x47, 188 bytes apart
                if (!checked && size >= TsExtractor.TS_PACKET_SIZE + 1) {
                    checked = true;
                    if (cur.b[0] != TsExtractor.TS_SYNC_BYTE || cur.b[TsExtractor.TS_PACKET_SIZE] != TsExtractor.TS_SYNC_BYTE) {
                        run.notTs.incrementAndGet();
                        lose();
                        return false;
                    }
                }
                if (cur.n == PIECE) {
                    full.add(cur);
                    cur = null;
                    run.wake();
                }
            }
            return true;
        }

        @Override public void done() {
            if (dropped || !checked) {
                lose();
                return;
            }
            if (cur != null && cur.n > 0) full.add(cur);
            else run.give(cur);
            cur = null;
            done = true;
            run.wake();
        }

        @Override public void drop() {
            lose();
        }

        /** The loading thread's: let go, its pieces given back (the reader gives back any it holds). */
        private void lose() {
            dropped = true;
            run.give(cur);
            cur = null;
            for (Piece p; (p = full.poll()) != null; ) run.give(p);
            run.wake();
        }

        /** The reader's: done with it, its pieces given back (a late one the loading thread gives back itself). */
        void let() {
            dropped = true;
            for (Piece p; (p = full.poll()) != null; ) run.give(p);
        }
    }

    /** A segment's bytes as TsExtractor reads them, waiting (on the reader's thread) for those still to come. */
    private static final class Bytes implements DataReader {
        final Seg s;
        Piece p;
        int at;

        Bytes(Seg s) {
            this.s = s;
        }

        @Override public int read(@NonNull byte[] buf, int off, int len) throws IOException {
            if (len == 0) return 0;
            while (true) {
                if (!s.run.on) throw new Gone("stopped");
                if (p != null && at < p.n) {
                    int k = Math.min(len, p.n - at);
                    System.arraycopy(p.b, at, buf, off, k);
                    at += k;
                    return k;
                }
                if (p != null) {
                    s.run.give(p);
                    p = null;
                }
                Piece q = s.full.poll();
                if (q == null && s.done) q = s.full.poll();
                if (q != null) {
                    p = q;
                    at = 0;
                    continue;
                }
                if (s.done) return C.RESULT_END_OF_INPUT;
                if (s.dropped) throw new Gone("let go");
                if (SystemClock.uptimeMillis() - s.born > STALE_MS) throw new Gone("stale");
                LockSupport.parkNanos(PARK_NS);
            }
        }

        void close() {
            s.run.give(p);
            p = null;
        }
    }

    // ---- a track's samples, whole -------------------------------------------------------------------------------------

    /** A track's samples gathered whole as TsExtractor writes them (its next sample's first bytes kept). */
    abstract static class Samples implements TrackOutput {
        /** A buffer this big at most is handed on to the next segment's track (a larger one is let go). */
        static final int KEEP_MOST = 4 << 20;
        private byte[] buf;
        private int n;

        /** start: the last segment's buffer (kept()), or null for a new one. */
        Samples(@Nullable byte[] start) {
            buf = start != null ? start : new byte[16 * 1024];
        }

        /** Its buffer for the next segment's track (what it holds doesn't matter), or null when it grew too big to keep. */
        @Nullable byte[] kept() {
            return buf.length <= KEEP_MOST ? buf : null;
        }

        abstract void sample(long timeUs, int flags, byte[] b, int off, int size);

        private void room(int more) throws IOException {
            if (n + more <= buf.length) return;
            if (n + more > SAMPLE_MOST) throw new IOException("a sample too large");
            byte[] b = new byte[Math.min(SAMPLE_MOST, Math.max(buf.length * 2, n + more))];
            System.arraycopy(buf, 0, b, 0, n);
            buf = b;
        }

        @Override public int sampleData(@NonNull DataReader input, int length, boolean allowEndOfInput, int part)
                throws IOException {
            room(length);
            int r = input.read(buf, n, length);
            if (r == C.RESULT_END_OF_INPUT) {
                if (allowEndOfInput) return C.RESULT_END_OF_INPUT;
                throw new EOFException();
            }
            n += r;
            return r;
        }

        @Override public void sampleData(@NonNull ParsableByteArray data, int length, int part) {
            try {
                room(length);
            } catch (IOException e) {
                // too large: skipped
                data.skipBytes(length);
                return;
            }
            data.readBytes(buf, n, length);
            n += length;
        }

        @Override public void sampleMetadata(long timeUs, int flags, int size, int offset, @Nullable CryptoData crypto) {
            int end = n - offset, start = end - size;
            if (start >= 0 && end <= n && crypto == null) sample(timeUs, flags, buf, start, size);
            if (end >= 0 && offset >= 0 && end + offset <= n) System.arraycopy(buf, end, buf, 0, offset);
            n = Math.max(0, Math.min(n, offset));
        }
    }

    // ---- the decoders -------------------------------------------------------------------------------------------------

    /** The run's software decoders: one for the picture's keyframes, one for the sound; made as needed, let go at the end. */
    private static final class Decoders {
        final Run run;
        MediaCodec video, audio;
        String videoMime = "", videoName = "", audioName = "";
        int width, height;
        byte[] csd = new byte[0];
        boolean videoFailed, audioFailed, fullRange;
        int failures;
        /** Each keyframe's decoding (ms), smoothed. */
        double decodeMs;
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        final int[] whole = new int[WHOLE_W * WHOLE_H], spot = new int[SPOT_W * SPOT_H];
        /** The sound: its rate and channels, a silent run going on, the stretches found, what was heard. */
        int rate = 48_000, channels = 2;
        boolean pcmFloat;
        long runFrom = -1, runTo = -1, heardFrom = -1, heardTo = -1;
        /** The last segment's sound heard from, to (ms from its first time). */
        long endFrom = -1, endTo = -1;
        final List<long[]> stretches = new ArrayList<>();
        String audioMime = "";
        int audioConfig;

        Decoders(Run run) {
            this.run = run;
        }

        double decodeMs() {
            return decodeMs;
        }

        /** The picture's format: a software decoder for it ready (true), or none for it. */
        boolean picture(Format f) {
            String mime = f.sampleMimeType;
            String[] names = MimeTypes.VIDEO_H264.equals(mime) ? AVC : MimeTypes.VIDEO_H265.equals(mime) ? HEVC : null;
            if (names == null) {
                if (!videoFailed && !String.valueOf(mime).equals(videoMime)) {
                    run.say("no software decoder for the picture's " + mime + ": its keyframes aren't read (the sound is)");
                }
                videoMime = String.valueOf(mime);
                videoFailed = true;
                return false;
            }
            // the parameter sets put before each keyframe: this segment's
            csd = joined(f.initializationData);
            if (video != null && mime.equals(videoMime) && f.width == width && f.height == height) return true;
            if (videoFailed && mime.equals(videoMime) && f.width == width && f.height == height) return false;
            releaseVideo();
            videoMime = mime;
            width = f.width;
            height = f.height;
            for (String name : names) {
                MediaCodec c = null;
                try {
                    c = MediaCodec.createByCodecName(name);
                    MediaCodecInfo.VideoCapabilities v = c.getCodecInfo().getCapabilitiesForType(mime).getVideoCapabilities();
                    if (v != null && width > 0 && height > 0 && !v.isSizeSupported(width, height)) {
                        c.release();
                        continue;
                    }
                    MediaFormat m = MediaFormat.createVideoFormat(mime, Math.max(16, width), Math.max(16, height));
                    m.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
                    m.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, Math.max(512 * 1024, Math.min(4 << 20, width * height / 2)));
                    m.setInteger(MediaFormat.KEY_PRIORITY, 1);
                    c.configure(m, null, null, 0);
                    c.start();
                    video = c;
                    videoName = name;
                    videoFailed = false;
                    failures = 0;
                    run.say("the picture read ahead by " + name + " (" + width + "x" + height + ", keyframes only)");
                    return true;
                } catch (IOException | RuntimeException e) {
                    if (c != null) c.release();
                }
            }
            videoFailed = true;
            run.say("no software decoder here could read the picture (" + mime + " " + width + "x" + height
                    + "): its keyframes aren't read, the sound only");
            return false;
        }

        /** A keyframe decoded alone (its parameter sets before it), read as PictureWatch reads the screen; null: not read. */
        Frame keyframe(byte[] b, int off, int size, long timeUs, float[] region) {
            MediaCodec c = video;
            if (c == null) return null;
            long t0 = SystemClock.elapsedRealtime();
            Frame got = null;
            try {
                int in = c.dequeueInputBuffer(WAIT_US);
                if (in < 0) return null;
                ByteBuffer ib = c.getInputBuffer(in);
                if (ib == null || ib.capacity() < csd.length + size) {
                    c.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    drain(c, t0, false, null, timeUs);
                    c.flush();
                    return null;
                }
                ib.clear();
                ib.put(csd);
                ib.put(b, off, size);
                c.queueInputBuffer(in, 0, csd.length + size, timeUs, 0);
                int eos = c.dequeueInputBuffer(WAIT_US * 5);
                if (eos >= 0) c.queueInputBuffer(eos, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                got = drain(c, t0, true, region, timeUs);
                c.flush();
            } catch (RuntimeException e) {
                got = null;
                if (++failures >= 3) {
                    run.say("the picture's decoder failed (" + e.getClass().getSimpleName() + "): its keyframes aren't read");
                    releaseVideo();
                    videoFailed = true;
                }
            }
            long ms = SystemClock.elapsedRealtime() - t0;
            decodeMs = decodeMs <= 0 ? ms : decodeMs * 0.8 + ms * 0.2;
            if (got != null) failures = 0;
            return got;
        }

        /** The decoder's output until its end (or DECODE_MOST_MS): the first picture read (when look). */
        private Frame drain(MediaCodec c, long t0, boolean look, float[] region, long timeUs) {
            Frame got = null;
            while (SystemClock.elapsedRealtime() - t0 < DECODE_MOST_MS) {
                int out = c.dequeueOutputBuffer(info, WAIT_US);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f = c.getOutputFormat();
                    fullRange = f.containsKey(MediaFormat.KEY_COLOR_RANGE)
                            && f.getInteger(MediaFormat.KEY_COLOR_RANGE) == MediaFormat.COLOR_RANGE_FULL;
                    continue;
                }
                if (out < 0) continue;
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (look && got == null && info.size > 0) got = read(c, out, timeUs, region);
                c.releaseOutputBuffer(out, false);
                if (end) break;
            }
            return got;
        }

        /** A decoded picture's luma read into the whole frame's copy and the spot's. */
        private Frame read(MediaCodec c, int out, long timeUs, float[] region) {
            Image img = null;
            try {
                img = c.getOutputImage(out);
                if (img == null) return null;
                Image.Plane y = img.getPlanes()[0];
                Rect crop = img.getCropRect();
                ByteBuffer yb = y.getBuffer();
                int rs = y.getRowStride(), ps = Math.max(1, y.getPixelStride());
                grid(yb, rs, ps, crop, 0f, 0f, 1f, 1f, WHOLE_W, WHOLE_H, whole, 4);
                boolean black = BlackWatch.black(whole, whole.length);
                float[] m = null;
                if (region != null && region.length >= 5) {
                    grid(yb, rs, ps, crop, region[0], region[1], region[2], region[3], SPOT_W, SPOT_H, spot, 3);
                    m = LogoWatch.measures(spot, SPOT_W, SPOT_H, region[4] > 0.5f);
                }
                return new Frame(timeUs / 1000L, black, m);
            } catch (RuntimeException e) {
                return null;
            } finally {
                if (img != null) img.close();
            }
        }

        /**
         * The luma of the part x0..x1, y0..y1 (shares) of the picture inside crop, as a gw x gh copy: each cell the mean of
         * up to k x k of its pixels, put as grey (LogoWatch.luma reads it back), limited range made full.
         */
        private void grid(ByteBuffer yb, int rs, int ps, Rect crop, float x0, float y0, float x1, float y1, int gw, int gh,
                int[] out, int k) {
            int cw = crop.width(), ch = crop.height();
            int left = crop.left + Math.round(x0 * cw), top = crop.top + Math.round(y0 * ch);
            int w = Math.max(1, Math.round((x1 - x0) * cw)), h = Math.max(1, Math.round((y1 - y0) * ch));
            int lim = yb.limit();
            for (int gy = 0; gy < gh; gy++) {
                int ya = top + gy * h / gh, yz = Math.max(ya + 1, top + (gy + 1) * h / gh);
                for (int gx = 0; gx < gw; gx++) {
                    int xa = left + gx * w / gw, xz = Math.max(xa + 1, left + (gx + 1) * w / gw);
                    int sy = Math.max(1, (yz - ya) / k), sx = Math.max(1, (xz - xa) / k);
                    long sum = 0;
                    int cnt = 0;
                    for (int yy = ya; yy < yz; yy += sy) {
                        for (int xx = xa; xx < xz; xx += sx) {
                            int i = yy * rs + xx * ps;
                            if (i < 0 || i >= lim) continue;
                            sum += yb.get(i) & 0xFF;
                            cnt++;
                        }
                    }
                    int l = cnt == 0 ? 0 : (int) (sum / cnt);
                    if (!fullRange) l = Math.max(0, Math.min(255, (l - 16) * 255 / 219));
                    out[gy * gw + gx] = 0xFF000000 | l << 16 | l << 8 | l;
                }
            }
        }

        /** The sound's format: the software AAC decoder ready for it (true), or no sound level from it. */
        boolean sound(Format f) {
            String mime = f.sampleMimeType;
            int cfg = (mime == null ? 0 : mime.hashCode()) * 31 + f.sampleRate * 7 + f.channelCount
                    + (f.initializationData.isEmpty() ? 0 : java.util.Arrays.hashCode(f.initializationData.get(0)));
            if (audio != null && cfg == audioConfig) return true;
            if (!MimeTypes.AUDIO_AAC.equals(mime) || f.initializationData.isEmpty()) {
                if (!String.valueOf(mime).equals(audioMime)) {
                    run.say("the sound is " + mime + ", not AAC: its level isn't read ahead (the black is timed by the keyframes)");
                }
                audioMime = String.valueOf(mime);
                releaseAudio();
                return false;
            }
            if (audioFailed && cfg == audioConfig) return false;
            releaseAudio();
            audioMime = mime;
            audioConfig = cfg;
            rate = f.sampleRate > 0 ? f.sampleRate : 48_000;
            channels = f.channelCount > 0 ? f.channelCount : 2;
            for (String name : AAC) {
                MediaCodec c = null;
                try {
                    c = MediaCodec.createByCodecName(name);
                    MediaFormat m = MediaFormat.createAudioFormat(mime, rate, channels);
                    m.setByteBuffer("csd-0", ByteBuffer.wrap(f.initializationData.get(0)));
                    m.setInteger(MediaFormat.KEY_IS_ADTS, 0);
                    m.setInteger(MediaFormat.KEY_PRIORITY, 1);
                    c.configure(m, null, null, 0);
                    c.start();
                    audio = c;
                    audioName = name;
                    audioFailed = false;
                    run.say("the sound read ahead by " + name);
                    return true;
                } catch (IOException | RuntimeException e) {
                    if (c != null) c.release();
                }
            }
            audioFailed = true;
            run.say("no software AAC decoder here: the sound's level isn't read ahead");
            return false;
        }

        /** An AAC frame at timeUs: decoded, and what has come out looked at. */
        void soundSample(byte[] b, int off, int size, long timeUs) {
            MediaCodec c = audio;
            if (c == null) return;
            try {
                int in = c.dequeueInputBuffer(WAIT_US);
                if (in >= 0) {
                    ByteBuffer ib = c.getInputBuffer(in);
                    if (ib != null && ib.capacity() >= size) {
                        ib.clear();
                        ib.put(b, off, size);
                        c.queueInputBuffer(in, 0, size, timeUs, 0);
                    } else {
                        c.queueInputBuffer(in, 0, 0, timeUs, 0);
                    }
                }
                heard(c, 0);
            } catch (RuntimeException e) {
                audioFailed = true;
                releaseAudio();
            }
        }

        /** The segment's sound ended: the decoder emptied and flushed; its silent stretches {from, to...} (ms), or null. */
        long[] soundEnd() {
            MediaCodec c = audio;
            long[] q = null;
            if (c != null) {
                try {
                    int in = c.dequeueInputBuffer(WAIT_US * 5);
                    if (in >= 0) {
                        c.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        long t0 = SystemClock.elapsedRealtime();
                        while (SystemClock.elapsedRealtime() - t0 < 500L && !heard(c, WAIT_US)) {
                            // until the decoder's end
                        }
                    }
                    c.flush();
                } catch (RuntimeException e) {
                    audioFailed = true;
                    releaseAudio();
                }
            }
            if (runFrom >= 0) stretches.add(new long[]{runFrom, runTo});
            if (heardTo >= 0 && audio != null) {
                q = new long[stretches.size() * 2];
                for (int i = 0; i < stretches.size(); i++) {
                    q[2 * i] = stretches.get(i)[0] / 1000L;
                    q[2 * i + 1] = stretches.get(i)[1] / 1000L;
                }
            }
            endFrom = heardFrom < 0 ? -1 : heardFrom / 1000L;
            endTo = heardTo < 0 ? -1 : heardTo / 1000L;
            heardFrom = heardTo = runFrom = runTo = -1;
            stretches.clear();
            return q;
        }

        /** The decoder's sound so far, each buffer quiet or not; true once its end came. */
        private boolean heard(MediaCodec c, long waitUs) {
            while (true) {
                int out = c.dequeueOutputBuffer(info, waitUs);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f = c.getOutputFormat();
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    pcmFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == android.media.AudioFormat.ENCODING_PCM_FLOAT;
                    continue;
                }
                if (out < 0) return false;
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (info.size > 0) {
                    ByteBuffer ob = c.getOutputBuffer(out);
                    if (ob != null) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob.order(ByteOrder.nativeOrder());
                        boolean quiet = QuietMeter.quiet(ob, pcmFloat, 1);
                        int frames = info.size / ((pcmFloat ? 4 : 2) * Math.max(1, channels));
                        long from = info.presentationTimeUs, to = from + frames * 1_000_000L / Math.max(1, rate);
                        if (heardFrom < 0) heardFrom = from;
                        heardTo = Math.max(heardTo, to);
                        if (quiet) {
                            if (runFrom < 0) runFrom = from;
                            runTo = to;
                        } else if (runFrom >= 0) {
                            stretches.add(new long[]{runFrom, runTo});
                            runFrom = runTo = -1;
                        }
                    }
                }
                c.releaseOutputBuffer(out, false);
                if (end) return true;
            }
        }

        /**
         * A segment begins: the sound heard starts afresh (its times are the segment's own), and the sound decoder holds
         * nothing of a segment let go part way.
         */
        void segmentStart() {
            heardFrom = heardTo = runFrom = runTo = -1;
            stretches.clear();
            MediaCodec c = audio;
            if (c == null) return;
            try {
                c.flush();
            } catch (RuntimeException e) {
                audioFailed = true;
                releaseAudio();
            }
        }

        private static byte[] joined(List<byte[]> parts) {
            int n = 0;
            for (byte[] p : parts) n += p.length;
            byte[] all = new byte[n];
            int at = 0;
            for (byte[] p : parts) {
                System.arraycopy(p, 0, all, at, p.length);
                at += p.length;
            }
            return all;
        }

        private void releaseVideo() {
            MediaCodec c = video;
            video = null;
            if (c == null) return;
            try {
                c.stop();
            } catch (RuntimeException ignored) {
                // let go either way
            }
            try {
                c.release();
            } catch (RuntimeException ignored) {
                // let go either way
            }
        }

        private void releaseAudio() {
            MediaCodec c = audio;
            audio = null;
            if (c == null) return;
            try {
                c.stop();
            } catch (RuntimeException ignored) {
                // let go either way
            }
            try {
                c.release();
            } catch (RuntimeException ignored) {
                // let go either way
            }
        }

        void release() {
            releaseVideo();
            releaseAudio();
        }
    }
}
