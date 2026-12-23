package com.gathin.homefieldtv.captions;

import static com.gathin.homefieldtv.captions.TeeKit.SAMPLE_US;
import static com.gathin.homefieldtv.captions.TeeKit.pcm;
import static com.gathin.homefieldtv.captions.TeeKit.sound;
import static com.gathin.homefieldtv.captions.TeeKit.value;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;

import org.junit.After;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The look-ahead's own thread, with a made-up decoder (the "encoded" sound is the PCM itself, so every piece that
 * comes out says which part of the stream it is): it begins where it is told once the picture's place is inside what
 * was copied, keeps four seconds ahead and never past what is loaded, starts a new stretch at a gap, moves up when it
 * falls behind, and gives up, saying why, the moment anything goes wrong. The real decoders need a device.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@OptIn(markerClass = UnstableApi.class)
public class AheadFeedTest {
    private static final Format AAC = sound("audio/mp4a-latm", "1/257");
    private static final class Deck implements AheadFeed.Host {
        volatile long heardUs = Long.MIN_VALUE;
        volatile Format playing = AAC;
        volatile int ready;
        volatile String failed;
        volatile boolean again, take = true;
        final List<long[]> pieces = new ArrayList<>();

        @Override public long heardUs() {
            return heardUs;
        }

        @Override public Format playing() {
            return playing;
        }

        @Override public void ready(AheadFeed feed) {
            ready++;
        }

        @Override public boolean pcm(AheadFeed feed, short[] chunk, int n, long firstUs) {
            if (!take) return false;
            synchronized (pieces) {
                pieces.add(new long[]{firstUs, n, chunk[0], chunk[n - 1]});
            }
            return true;
        }

        @Override public void failed(AheadFeed feed, String why, boolean isAgain) {
            again = isAgain;
            failed = why;
        }

        int count() {
            synchronized (pieces) {
                return pieces.size();
            }
        }

        long[] piece(int i) {
            synchronized (pieces) {
                return pieces.get(i);
            }
        }
    }

    private final AudioTee tee = new AudioTee();
    private final Deck deck = new Deck();
    private final TeeKit.Plain decoder = new TeeKit.Plain();
    private final List<Format> opened = new ArrayList<>();
    private TeeKit.Line line;
    private AheadFeed feed;

    private void stream() {
        tee.arm(true);
        line = new TeeKit.Line(tee).track(257);
        line.out.format(AAC);
    }

    /** The stream's sound from one second to another, loaded. */
    private void load(double fromS, double toS) {
        TeeKit.load(line, fromS, toS);
    }

    private void start() {
        feed = new AheadFeed(tee, deck, f -> {
            opened.add(f);
            return decoder;
        });
        feed.start();
    }

    @After public void stop() {
        if (feed != null) feed.stop();
    }

    private static boolean await(BooleanSupplier what, long ms) throws InterruptedException {
        long until = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < until) {
            if (what.getAsBoolean()) return true;
            Thread.sleep(10);
        }
        return what.getAsBoolean();
    }

    /** Waits until no more pieces come, and says how many there are. */
    private int settled() throws InterruptedException {
        int n = -1;
        for (int i = 0; i < 100; i++) {
            int now = deck.count();
            if (now == n) return n;
            n = now;
            Thread.sleep(250);
        }
        return n;
    }

    private void assertPiece(int i, long firstUs) {
        long[] p = deck.piece(i);
        assertEquals("piece " + i, firstUs, p[0]);
        assertEquals(Pcm.CHUNK, p[1]);
        long frame = firstUs * 16 / 1000;
        assertEquals("piece " + i, value(frame), p[2]);
        assertEquals("piece " + i, value(frame + Pcm.CHUNK - 1), p[3]);
    }

    @Test public void itBeginsWhereToldAndKeepsFourSecondsAheadOfWhatIsHeard() throws Exception {
        stream();
        load(101, 110);
        // The picture is at 100 s: before anything that was copied. It waits.
        deck.heardUs = 100_000_000L;
        start();
        Thread.sleep(400);
        assertEquals(0, deck.ready);
        assertEquals(0, opened.size());
        // The picture plays on into what was copied: a decoder is made and it says it is ready, and waits to be told.
        deck.heardUs = 102_000_000L;
        assertTrue(await(() -> deck.ready == 1, 3_000));
        assertEquals(1, opened.size());
        assertEquals("plain", feed.decoder());
        assertEquals("audio/mp4a-latm", feed.mime());
        Thread.sleep(150);
        assertEquals(0, deck.count());
        // Told to begin half a second back: the pieces come from exactly there, a tenth of a second each, in order.
        feed.begin(101_500_000L);
        int n = settled();
        for (int i = 0; i < n; i++) assertPiece(i, 101_500_000L + i * 100_000L);
        // It stopped four seconds ahead of what is heard (106 s): 45 pieces, give or take the sample it stopped on.
        assertTrue("pieces " + n, n >= 44 && n <= 46);
        assertTrue(feed.leadUs() >= 3_900_000L && feed.leadUs() <= 4_100_000L);
        // As the picture plays on, so does it.
        deck.heardUs = 103_000_000L;
        n = settled();
        assertTrue("pieces " + n, n >= 54 && n <= 56);
        deck.heardUs = 105_000_000L;
        settled();
        // Never past what is loaded: the copies end at 110 s.
        deck.heardUs = 107_000_000L;
        n = settled();
        assertTrue("pieces " + n, n >= 84 && n <= 85);
        for (int i = 0; i < n; i++) assertPiece(i, 101_500_000L + i * 100_000L);
        // More is loaded: on it goes, without a break.
        load(110, 112);
        n = settled();
        assertTrue("pieces " + n, n >= 94 && n <= 96);
        for (int i = 0; i < n; i++) assertPiece(i, 101_500_000L + i * 100_000L);
        assertNull(deck.failed);
        assertEquals(0, decoder.flushes);
        assertTrue(feed.running());
    }

    @Test public void aGapInTheStreamStartsANewStretchAtItsOwnTime() throws Exception {
        stream();
        load(50, 52);
        // The stream goes on from 60 s (a break in it): the times jump.
        load(60, 63);
        deck.heardUs = 50_200_000L;
        start();
        assertTrue(await(() -> deck.ready == 1, 3_000));
        feed.begin(50_200_000L);
        assertTrue(await(() -> deck.count() >= 18, 3_000));
        deck.heardUs = 58_000_000L;
        int n = settled();
        // 50.2 to 52.0 is 18 pieces; then the sound from 60 s on, timed as 60 s and after, not run on from 52.
        for (int i = 0; i < 18; i++) assertPiece(i, 50_200_000L + i * 100_000L);
        assertTrue("pieces " + n, n > 18);
        for (int i = 18; i < n; i++) assertPiece(i, 60_000_000L + (i - 18) * 100_000L);
        assertNull(deck.failed);
    }

    @Test public void soundSentAgainIsTakenUpFromTheTimeItHadGotTo() throws Exception {
        stream();
        load(20, 23);
        deck.heardUs = 20_100_000L;
        start();
        assertTrue(await(() -> deck.ready == 1, 3_000));
        feed.begin(20_100_000L);
        // It reads to the end of what is loaded (23 s is within four seconds of what is heard).
        assertEquals(29, settled());
        // The stream changes quality and sends again from 22 s on: what was read is not read twice, and the decoder
        // is emptied for the new sound.
        load(22, 26);
        deck.heardUs = 22_000_000L;
        // Up to four seconds ahead of what is heard, however long this machine takes over it.
        await(() -> deck.count() >= 58, 10_000);
        int n = settled();
        // The loader never waits for the reader: a sample that comes while the reader is inside the ring is let go
        // (a gap, by design, so the player is never held up). On a machine so busy that this happened as the stream
        // was sent again, the exact pieces below can't be told, and the test says so rather than failing.
        Assume.assumeTrue("the ring took every sample sent", tee.playing(AAC).ring().missed() == 0);
        assertTrue("pieces " + n, n >= 58 && n <= 59);
        for (int i = 0; i < 29; i++) assertPiece(i, 20_100_000L + i * 100_000L);
        // The new stretch starts at the first sample after the last one read (22.98 s), so at 23.0 s; or a sample or
        // three on when the feed's thread had already taken those in as the stream was sent again (they go with the
        // decoder's emptying). Never earlier (nothing read twice), never a whole piece (0.1 s) later, and unbroken
        // from there.
        long from = deck.piece(29)[0];
        assertTrue("the new stretch from " + from, from >= 23_000_000L && from < 23_100_000L);
        for (int i = 29; i < n; i++) assertPiece(i, from + (i - 29) * 100_000L);
        assertTrue(decoder.flushes >= 1);
        assertNull(deck.failed);
    }

    @Test public void fallenBehindItMovesUpToWhatIsHeard() throws Exception {
        stream();
        load(10, 30);
        deck.heardUs = 10_500_000L;
        start();
        assertTrue(await(() -> deck.ready == 1, 3_000));
        feed.begin(10_500_000L);
        int n = settled();
        assertTrue(n >= 39 && n <= 41);
        // The picture is suddenly far past what was fed (the recogniser held it up): no use hearing what has gone by.
        deck.heardUs = 20_000_000L;
        int more = settled();
        assertTrue(more > n);
        assertPiece(n, 20_000_000L);
        assertTrue(decoder.flushes >= 1);
        assertNull(deck.failed);
        // Again and again within a minute: the recogniser can't keep up, and it says so and stops.
        for (int i = 1; i <= AheadFeed.MOST_SKIPS; i++) {
            assertNull(deck.failed);
            load(23 + i * 7, 30 + i * 7);
            deck.heardUs = 20_000_000L + i * 7_000_000L;
            if (i < AheadFeed.MOST_SKIPS) settled();
        }
        assertTrue(await(() -> deck.failed != null, 3_000));
        assertEquals("the recogniser can't keep up with the sound read ahead", deck.failed);
        assertFalse(deck.again);
        assertTrue(await(() -> decoder.released == 1, 2_000));
        assertFalse(feed.running());
    }

    @Test public void aDecoderThatFailsEndsItWithAWordAndNothingMore() throws Exception {
        stream();
        load(10, 20);
        deck.heardUs = 10_500_000L;
        start();
        assertTrue(await(() -> deck.ready == 1, 3_000));
        decoder.broken = true;
        feed.begin(10_500_000L);
        assertTrue(await(() -> deck.failed != null, 3_000));
        assertEquals("the look-ahead stopped (IOException)", deck.failed);
        assertFalse(deck.again);
        assertEquals(0, deck.count());
        assertTrue(await(() -> decoder.released == 1 && !feed.running(), 2_000));
        // The player's side never heard of it: the tee is as it was.
        assertFalse(tee.dead());
        line.sample(pcm(5_000), 5_000 * SAMPLE_US);
    }

    @Test public void noDecoderForTheSoundMeansNoLookAhead() throws Exception {
        stream();
        load(10, 20);
        deck.heardUs = 10_500_000L;
        feed = new AheadFeed(tee, deck, f -> null);
        feed.start();
        assertTrue(await(() -> deck.failed != null, 3_000));
        assertEquals("no decoder beside the player's for audio/mp4a-latm", deck.failed);
        assertEquals(0, deck.ready);
        assertFalse(feed.running());
    }

    @Test public void whenItsSoundIsNoLongerWantedItEndsQuietly() throws Exception {
        // A jump in the programme, another channel: the host takes no more, and a new feed is made for the new place.
        stream();
        load(10, 20);
        deck.heardUs = 10_500_000L;
        start();
        assertTrue(await(() -> deck.ready == 1, 3_000));
        feed.begin(10_500_000L);
        assertTrue(await(() -> deck.count() >= 5, 3_000));
        // (It hears of it at the next piece it brings.)
        deck.take = false;
        deck.heardUs = 12_000_000L;
        assertTrue(await(() -> !feed.running(), 3_000));
        int n = deck.count();
        Thread.sleep(200);
        assertEquals(n, deck.count());
        assertNull(deck.failed);
        assertEquals(1, decoder.released);
        // Stopped from outside while it waits: the same, and no word of failure.
        Deck other = new Deck();
        other.heardUs = 1_000_000L;
        AheadFeed waiting = new AheadFeed(tee, other, f -> decoder);
        waiting.start();
        Thread.sleep(150);
        waiting.stop();
        Thread.sleep(300);
        assertFalse(waiting.running());
        assertNull(other.failed);
        assertEquals(0, other.ready);
    }

    @Test public void anotherSoundTrackChosenAsksForANewFeed() throws Exception {
        stream();
        // A second language beside the first, loaded too.
        TeeKit.Line second = new TeeKit.Line(tee).track(258);
        Format other = sound("audio/mp4a-latm", "1/258");
        second.out.format(other);
        load(10, 20);
        deck.heardUs = 10_500_000L;
        start();
        assertTrue(await(() -> deck.ready == 1, 3_000));
        feed.begin(10_500_000L);
        assertTrue(await(() -> deck.count() >= 5, 3_000));
        // Only the one being played is kept.
        assertTrue(tee.track(0).wanted);
        assertFalse(tee.track(1).wanted);
        deck.playing = other;
        assertTrue(await(() -> deck.failed != null, 3_000));
        assertEquals("another sound track was chosen", deck.failed);
        assertTrue(deck.again);
        // The new feed keeps the new one from here on.
        Deck next = new Deck();
        next.playing = other;
        next.heardUs = 10_600_000L;
        AheadFeed second2 = new AheadFeed(tee, next, f -> new TeeKit.Plain());
        second2.start();
        assertTrue(await(() -> tee.track(1).wanted && !tee.track(0).wanted, 2_000));
        second2.stop();
    }

    @Test public void soundThatCannotBeFoundOrFollowedIsGivenUp() throws Exception {
        // The copying stopped (trouble on the player's side of it): said at once.
        stream();
        load(10, 20);
        deck.heardUs = 10_500_000L;
        start();
        assertTrue(await(() -> deck.ready == 1, 3_000));
        tee.die();
        assertTrue(await(() -> deck.failed != null, 3_000));
        assertEquals("the copy of the sound stopped", deck.failed);
        assertFalse(deck.again);
    }

    @Test public void aStreamWhoseTimesRunBackIsGivenUp() throws Exception {
        // The sender started its clock again: its sound now carries times from long before the picture's place.
        stream();
        load(500, 503);
        deck.heardUs = 500_200_000L;
        start();
        assertTrue(await(() -> deck.ready == 1, 3_000));
        feed.begin(500_200_000L);
        assertEquals(28, settled());
        load(20, 21);
        Thread.sleep(300);
        load(21, 24);
        assertTrue(await(() -> deck.failed != null, 3_000));
        assertEquals("the stream's times ran back", deck.failed);
        assertEquals(28, deck.count());
    }
}
