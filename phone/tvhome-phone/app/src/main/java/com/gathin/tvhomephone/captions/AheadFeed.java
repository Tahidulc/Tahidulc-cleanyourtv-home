package com.gathin.tvhomephone.captions;

import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;

import java.nio.ByteBuffer;

/**
 * The look-ahead's own thread: the sound the player has loaded but not yet played (AudioTee's copies) decoded apart
 * from the player (AheadDecoder), made 16 kHz mono (Pcm) and handed on, a tenth of a second at a time with the stream
 * time of each piece, keeping about four seconds ahead of what is heard and never past what is loaded. It waits until
 * the place being heard lies inside what was copied, says it is ready, and is told where to begin; it flushes its
 * decoder at every gap in the copies, and when it has fallen behind (the recogniser slower than the sound) moves up to
 * what is heard. A jump in the programme or another stream ends it (its host stops taking its sound) and a new one is
 * made. Any trouble at all (no decoder for this sound, a decoder that fails, the
 * copying stopped, falling behind again and again) ends it with a word to its host, which goes on listening at the
 * speaker as before. It never touches the player.
 */
@OptIn(markerClass = UnstableApi.class)
final class AheadFeed {
    interface Host {
        /** The stream time (µs) of the sound heard now, or Long.MIN_VALUE when the player's place isn't known. */
        long heardUs();

        /** The format of the sound the player plays (null: not known yet). */
        Format playing();

        /** What is heard now lies inside what was copied, and there is a decoder: begin() is the answer. */
        void ready(AheadFeed feed);

        /** A piece of 16 kHz sound whose first sample is at this stream time; it may wait. False: no more wanted. */
        boolean pcm(AheadFeed feed, short[] chunk, int n, long firstUs);

        /**
         * It can't go on, and why (plain words for the log, nothing of the stream's); again when another feed may
         * well work (the family chose another sound track: that one's sound is only now being kept).
         */
        void failed(AheadFeed feed, String why, boolean again);
    }

    /** How far ahead of what is heard the sound is fed. */
    static final long LEAD_US = 4_000_000L;
    /** Sound copied this far past what is heard is enough to start on. */
    static final long START_AHEAD_US = 300_000L;
    /** This far behind what is heard, the feed moves up to it; moved up more often than this, it gives up. */
    static final long BEHIND_US = 1_500_000L;
    static final int MOST_SKIPS = 4;
    /** This many samples in a row from long before what is heard: the stream's times ran back. */
    static final int MOST_STALE = 50;
    static final long SKIPS_WITHIN_MS = 60_000L;
    /** Decoded sound whose time is this far from where the last ran to is a new stretch. */
    static final long DRIFT_US = 60_000L;
    /** What the picture has passed by this much is let go. */
    static final long KEEP_BEHIND_US = 3_000_000L;

    /** The playing sound not found among those read within this long, or never under the picture's place: given up. */
    static final long FIND_MS = 20_000L, MEET_MS = 120_000L;
    /** Why it stops when the recogniser falls behind again and again (the device busy with something else). */
    static final String SLOW = "the recogniser can't keep up with the sound read ahead";

    private static final class Stop extends Exception {
        final boolean again;

        Stop(String why) {
            this(why, false);
        }

        Stop(String why, boolean again) {
            super(why);
            this.again = again;
        }
    }

    private final AudioTee tee;
    private final Host host;
    private final AheadDecoder.Maker maker;
    private final Pcm.Resampler resampler = new Pcm.Resampler();
    private final SampleRing.Sample sample = new SampleRing.Sample();
    private final Pcm.Out pieces = this::piece;
    private Thread thread;
    private volatile boolean running;
    private volatile long beginUs;
    private volatile int begins;
    private volatile long leadUs = Long.MIN_VALUE;
    private volatile String decoderName = "", mime = "";

    /** The decoded sound's shape, and where the stretch now being resampled began. */
    private int inRate, inChannels;
    private boolean inFloats, cut = true, wanted = true;
    private long stretchUs, inFrames, emitted;

    AheadFeed(AudioTee tee, Host host, AheadDecoder.Maker maker) {
        this.tee = tee;
        this.host = host;
        this.maker = maker;
    }

    void start() {
        running = true;
        thread = new Thread(this::run, "captions-ahead");
        thread.setDaemon(true);
        thread.start();
    }

    void stop() {
        running = false;
        Thread t = thread;
        if (t != null) t.interrupt();
    }

    boolean running() {
        return running;
    }

    /** The answer to ready(): feed from this stream time on. */
    void begin(long fromUs) {
        beginUs = fromUs;
        begins++;
    }

    /** How far ahead of what is heard it has fed (µs; Long.MIN_VALUE before it has begun). */
    long leadUs() {
        return leadUs;
    }

    /** What decodes the sound and what kind it is, for the log ("" before it has begun). */
    String decoder() {
        return decoderName;
    }

    String mime() {
        return mime;
    }

    private void pause(long ms) throws InterruptedException {
        Thread.sleep(ms);
    }

    private void run() {
        try {
            // With the recogniser it feeds: before the app's loading, after the picture's and the sound's threads.
            android.os.Process.setThreadPriority(VoskEngine.PRIORITY);
        } catch (RuntimeException | LinkageError ignored) {
            // as it is, then
        }
        AheadDecoder dec = null;
        try {
            Format decFormat = null;
            AudioTee.Track track = null;
            long seq = -1, lastUs = 0, firstSkip = 0;
            int epoch = -1, seenBegins = begins, skips = 0, n = 0, stale = 0;
            boolean asked = false;
            long began = System.nanoTime() / 1_000_000L;
            AheadDecoder.Out out = this::decoded;
            while (running) {
                if (tee.dead()) throw new Stop("the copy of the sound stopped");
                Format played = host.playing();
                AudioTee.Track t = tee.playing(played);
                if (t == null) {
                    if (played != null && tee.packed()) throw new Stop("this stream's sound can't be read ahead");
                    if (track != null) throw new Stop("another sound track was chosen", true);
                    if (System.nanoTime() / 1_000_000L - began > FIND_MS) throw new Stop("the sound being played wasn't found among those read");
                    pause(100);
                    continue;
                }
                if (t != track) {
                    if (track != null) throw new Stop("another sound track was chosen", true);
                    track = t;
                    tee.keepOnly(t);
                }
                long heard = host.heardUs();
                if (heard == Long.MIN_VALUE) {
                    pause(100);
                    continue;
                }
                SampleRing ring = track.ring();
                if (seq < 0) {
                    if (!asked) {
                        long first = ring.firstUs(), last = ring.lastUs();
                        if (first == Long.MIN_VALUE || first > heard || last < heard + START_AHEAD_US) {
                            // Not yet under the picture's place: it comes there as the picture plays on (a stream
                            // whose sound was not being kept when it started), or the player holds too little ahead.
                            if (System.nanoTime() / 1_000_000L - began > MEET_MS) throw new Stop("the sound read ahead never met the picture's place");
                            pause(100);
                            continue;
                        }
                        Format f = track.format;
                        if (dec == null || !AheadDecoder.same(f, decFormat)) {
                            if (dec != null) dec.release();
                            dec = f == null ? null : maker.open(f);
                            if (dec == null) throw new Stop("no decoder beside the player's for " + (f == null ? "it" : f.sampleMimeType));
                            decFormat = f;
                            decoderName = dec.name();
                            mime = f.sampleMimeType == null ? "" : f.sampleMimeType;
                        } else {
                            dec.flush();
                        }
                        asked = true;
                        seenBegins = begins;
                        host.ready(this);
                    }
                    if (seenBegins == begins) {
                        pause(20);
                        continue;
                    }
                    seenBegins = begins;
                    seq = ring.find(beginUs);
                    lastUs = beginUs - 1;
                    epoch = -1;
                    cut = true;
                    wanted = true;
                    continue;
                }
                leadUs = lastUs - heard;
                if (lastUs >= heard + LEAD_US) {
                    pause(30);
                    continue;
                }
                if (lastUs < heard - BEHIND_US) {
                    // Fallen behind what is heard: no use hearing what has gone by. Once or twice is a hiccup.
                    long now = System.nanoTime() / 1_000_000L;
                    if (skips == 0 || now - firstSkip > SKIPS_WITHIN_MS) {
                        skips = 0;
                        firstSkip = now;
                    }
                    if (++skips > MOST_SKIPS) throw new Stop(SLOW);
                    seq = ring.find(heard);
                    lastUs = heard - 1;
                    dec.flush();
                    cut = true;
                    continue;
                }
                int e = ring.epoch();
                if (e != epoch) {
                    if (epoch != -1) {
                        // A gap in the copies, or the stream sent sound again from further back (another quality):
                        // on from the time it had got to, whatever the samples are numbered now.
                        seq = ring.find(lastUs + 1);
                        dec.flush();
                        cut = true;
                    }
                    epoch = e;
                }
                if (!ring.read(seq, sample)) {
                    // Up with the loader: nothing more is loaded yet.
                    pause(20);
                    continue;
                }
                Format f = (Format) sample.format;
                if (f != decFormat) {
                    if (!AheadDecoder.same(f, decFormat)) {
                        dec.release();
                        dec = maker.open(f);
                        if (dec == null) throw new Stop("no decoder beside the player's for " + f.sampleMimeType);
                        decoderName = dec.name();
                        mime = f.sampleMimeType == null ? "" : f.sampleMimeType;
                        cut = true;
                    }
                    decFormat = f;
                }
                if (sample.timeUs <= lastUs) {
                    // Not after where it had got to: sound sent again that was read already. Sound from long before
                    // what is heard is something else: the stream's times ran back, and they can't be followed.
                    if (sample.timeUs < heard - BEHIND_US && ++stale > MOST_STALE) throw new Stop("the stream's times ran back");
                    seq = sample.seq + 1;
                    continue;
                }
                stale = 0;
                dec.decode(sample.data, sample.size, sample.timeUs, out);
                if (!wanted) return;
                lastUs = sample.timeUs;
                seq = sample.seq + 1;
                if ((n++ & 63) == 0) ring.dropBefore(heard - KEEP_BEHIND_US);
            }
        } catch (InterruptedException e) {
            // stopped
        } catch (Stop e) {
            if (running) host.failed(this, e.getMessage(), e.again);
        } catch (Throwable e) {
            // Whatever it was (a decoder, a format no one expected): the old way carries on.
            if (running) host.failed(this, "the look-ahead stopped (" + e.getClass().getSimpleName() + ")", false);
        } finally {
            running = false;
            if (dec != null) dec.release();
        }
    }

    /** Decoded sound from the decoder: resampled, and each tenth of a second handed on with its stream time. */
    private void decoded(ByteBuffer data, long timeUs, int rate, int channels, boolean floats) {
        if (!wanted || rate <= 0 || channels <= 0) return;
        if (rate != inRate || channels != inChannels || floats != inFloats) {
            inRate = rate;
            inChannels = channels;
            inFloats = floats;
            resampler.configure(rate, channels, floats);
            cut = true;
        }
        int frames = data.remaining() / ((floats ? 4 : 2) * channels);
        long expect = stretchUs + inFrames * 1_000_000L / rate;
        if (cut || Math.abs(timeUs - expect) > DRIFT_US) {
            // Not where the last sound ran to: a new stretch from here (the part of a piece left over is let go).
            resampler.reset();
            stretchUs = timeUs;
            inFrames = 0;
            emitted = 0;
            cut = false;
        }
        inFrames += frames;
        resampler.feed(data, pieces);
    }

    private void piece(short[] pcm, int n) {
        if (!wanted) return;
        long firstUs = stretchUs + emitted * 1_000_000L / Pcm.RATE;
        emitted += n;
        if (!host.pcm(this, pcm, n, firstUs)) wanted = false;
    }
}
