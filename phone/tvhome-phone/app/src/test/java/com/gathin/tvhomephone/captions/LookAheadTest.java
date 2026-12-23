package com.gathin.tvhomephone.captions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The parts the look-ahead keeps its place with: where the player is (Playhead), which part of the stream the sound
 * given to the recogniser came from (FeedLog), how far behind the recogniser's words run (LagMeter), and the sound the
 * player loaded, kept until it is wanted (SampleRing).
 */
public class LookAheadTest {
    // ---- where the player is ---------------------------------------------------------------------------------------

    @Test public void thePlayheadRunsOnBetweenReadings() {
        Playhead p = new Playhead();
        assertFalse(p.known());
        assertEquals(Long.MIN_VALUE, p.at(1_000));
        // The first reading is no jump, wherever it is.
        assertFalse(p.set(1_000, 500_000, true, 1f));
        assertTrue(p.known());
        assertEquals(500_000, p.at(1_000));
        assertEquals(500_200, p.at(1_200));
        // A reading where it was heading: no jump; a little drift is put right without one.
        assertFalse(p.set(1_200, 500_210, true, 1f));
        assertEquals(500_310, p.at(1_300));
        // Held (buffering, paused): it stays where it is.
        assertFalse(p.set(1_400, 500_410, false, 1f));
        assertEquals(500_410, p.at(1_900));
        assertFalse(p.playing());
        // No reading for a long time (the main thread busy): it runs on only so far.
        assertFalse(p.set(2_000, 500_410, true, 1f));
        assertEquals(500_410 + Playhead.COAST_MS, p.at(60_000));
        assertEquals(0, p.jumps());
    }

    @Test public void aMoveInTheProgrammeIsAJump() {
        Playhead p = new Playhead();
        p.set(0, 100_000, true, 1f);
        assertFalse(p.set(200, 100_200, true, 1f));
        // Back thirty seconds.
        assertTrue(p.set(400, 70_400, true, 1f));
        assertEquals(1, p.jumps());
        assertEquals(70_500, p.at(500));
        // Forward to live again.
        assertFalse(p.set(600, 70_600, true, 1f));
        assertTrue(p.set(800, 131_000, true, 1f));
        assertEquals(2, p.jumps());
        // A stall is no jump: the player stops, and goes on from where it stopped.
        assertFalse(p.set(1_000, 131_200, false, 1f));
        assertFalse(p.set(6_000, 131_200, false, 1f));
        assertFalse(p.set(6_200, 131_200, true, 1f));
        assertFalse(p.set(6_400, 131_400, true, 1f));
        assertEquals(2, p.jumps());
        // Another channel: cleared, and the first reading of the new one is no jump either.
        p.clear();
        assertFalse(p.known());
        assertFalse(p.set(7_000, 5_000, true, 1f));
        assertEquals(2, p.jumps());
    }

    @Test public void catchingUpPlaysFasterAndIsNoJump() {
        Playhead p = new Playhead();
        p.set(0, 10_000, true, 1.5f);
        assertEquals(10_300, p.at(200));
        // The next reading is where one and a half times the speed led.
        assertFalse(p.set(1_000, 11_500, true, 1.5f));
        assertEquals(1.5f, p.speed(), 0.001f);
        // A speed that can't be right is taken as the usual one.
        p.set(2_000, 13_000, true, 0f);
        assertEquals(1f, p.speed(), 0.001f);
    }

    // ---- which part of the stream the sound came from ---------------------------------------------------------------

    @Test public void theSoundGivenIsPlacedInTheStreamByItsMarks() {
        FeedLog log = new FeedLog();
        assertTrue(log.isEmpty());
        assertEquals(Long.MIN_VALUE, log.streamMs(1_000));
        assertEquals(Long.MIN_VALUE, log.expectUs(16_000));
        // From the start the sound is the stream's from 600 s on.
        log.mark(0, 600_000_000L);
        assertEquals(600_000, log.streamMs(0));
        assertEquals(602_500, log.streamMs(2_500));
        assertEquals(601_000_000L, log.expectUs(16_000));
        // After 4 s given, a gap in the stream: the next sound is from 610 s.
        log.mark(4L * Pcm.RATE, 610_000_000L);
        assertEquals(603_999, log.streamMs(3_999));
        assertEquals(610_000, log.streamMs(4_000));
        assertEquals(611_500, log.streamMs(5_500));
        assertEquals(2, log.marks());
        // A place before the first mark is taken as running evenly up to it.
        FeedLog late = new FeedLog();
        late.mark(3L * Pcm.RATE, 50_000_000L);
        assertEquals(48_000, late.streamMs(1_000));
    }

    @Test public void aMarkAtOrBeforeTheLastTakesItsPlaceAndOnlyTheNewestAreKept() {
        FeedLog log = new FeedLog();
        log.mark(0, 1_000_000L);
        log.mark(16_000, 5_000_000L);
        log.mark(32_000, 9_000_000L);
        // Marked again from the second on: the third goes.
        log.mark(16_000, 7_000_000L);
        assertEquals(2, log.marks());
        assertEquals(7_500, log.streamMs(1_500));
        assertEquals(1_500, log.streamMs(500));
        for (int i = 2; i < 200; i++) log.mark(i * 16_000L, i * 3_000_000L);
        assertEquals(FeedLog.MAX, log.marks());
        assertEquals(199 * 3_000 + 250, log.streamMs(199_250));
        log.clear();
        assertTrue(log.isEmpty());
    }

    // ---- how far behind the words run -------------------------------------------------------------------------------

    @Test public void theLagIsTheMiddleOfTheLastReadings() {
        LagMeter m = new LagMeter(900);
        assertEquals(900, m.ms());
        m.add(400);
        m.add(500);
        // Two readings are not enough to go by.
        assertEquals(900, m.ms());
        m.add(450);
        assertEquals(450, m.ms());
        // One word held back over a pause moves nothing.
        m.add(2_900);
        m.add(460);
        assertEquals(460, m.ms());
        // A clock that jumped, a word "before it was said": left out altogether.
        int n = m.count();
        m.add(-200);
        m.add(60_000);
        assertEquals(n, m.count());
        // It follows the recogniser when it slows down for good.
        for (int i = 0; i < LagMeter.KEEP; i++) m.add(1_400 + i);
        assertEquals(1_407, m.ms());
        // And stays within what is believable.
        for (int i = 0; i < LagMeter.KEEP; i++) m.add(5);
        assertEquals(LagMeter.LEAST_MS, m.ms());
        for (int i = 0; i < LagMeter.KEEP; i++) m.add(9_000);
        assertEquals(LagMeter.MOST_MS, m.ms());
        m.clear();
        assertEquals(900, m.ms());
        assertEquals(LagMeter.MOST_MS, new LagMeter(60_000).ms());
    }

    // ---- the sound kept -------------------------------------------------------------------------------------------

    /** A sample whose bytes say which one it is, so a mix-up shows. */
    private static byte[] bytes(long k, int len) {
        byte[] b = new byte[len];
        for (int i = 0; i < len; i++) b[i] = (byte) (k * 31 + i * 7);
        return b;
    }

    private static void assertIs(long k, int len, SampleRing.Sample s) {
        assertEquals(len, s.size);
        byte[] want = bytes(k, len);
        for (int i = 0; i < len; i++) assertEquals("sample " + k + " byte " + i, want[i], s.data[i]);
    }

    @Test public void samplesComeBackAsTheyWentIn() {
        SampleRing r = new SampleRing();
        assertEquals(Long.MIN_VALUE, r.firstUs());
        Object fmt = new Object();
        for (int k = 0; k < 100; k++) {
            byte[] b = bytes(k, 200 + k);
            // Out of the middle of a bigger array, as the tee gives them.
            byte[] in = new byte[b.length + 10];
            System.arraycopy(b, 0, in, 5, b.length);
            assertEquals(SampleRing.ADDED, r.add(in, 5, b.length, k * 21_333L, k % 3, fmt));
        }
        assertEquals(100, r.count());
        assertEquals(0, r.firstUs());
        assertEquals(99 * 21_333L, r.lastUs());
        assertEquals(100, r.next());
        SampleRing.Sample s = new SampleRing.Sample();
        for (int k = 0; k < 100; k++) {
            assertTrue(r.read(k, s));
            assertIs(k, 200 + k, s);
            assertEquals(k * 21_333L, s.timeUs);
            assertEquals(k % 3, s.flags);
            assertEquals(k, s.seq);
            assertTrue(fmt == s.format);
        }
        assertFalse(r.read(100, s));
        // The first at or after a time; the next to come when none is that late.
        assertEquals(10, r.find(10 * 21_333L));
        assertEquals(11, r.find(10 * 21_333L + 1));
        assertEquals(100, r.find(Long.MAX_VALUE));
        // What the picture has passed is let go; asking for one that went gives the oldest and says there was a gap.
        r.dropBefore(40 * 21_333L);
        assertEquals(60, r.count());
        int epoch = s.epoch;
        assertTrue(r.read(3, s));
        assertEquals(40, s.seq);
        assertIs(40, 240, s);
        assertTrue(s.epoch != epoch);
        // Nothing, or more than it could ever hold, is not taken.
        assertEquals(SampleRing.TOO_BIG, r.add(new byte[0], 0, 0, 1L << 40, 0, fmt));
        r.clear();
        assertEquals(0, r.count());
        assertEquals(Long.MIN_VALUE, r.lastUs());
    }

    @Test public void theRingKeepsTheNewestAndNeverGrowsPastItsMost() {
        // A small one: 4 KB growing to 16 KB.
        SampleRing r = new SampleRing(4_096, 16_384);
        SampleRing.Sample s = new SampleRing.Sample();
        java.util.Random rnd = new java.util.Random(4);
        int[] len = new int[5_000];
        for (int k = 0; k < len.length; k++) {
            len[k] = 100 + rnd.nextInt(600);
            assertEquals(SampleRing.ADDED, r.add(bytes(k, len[k]), 0, len[k], k * 20_000L, 1, null));
            assertTrue(r.bytes() <= 16_384);
            if (k % 97 == 0) {
                // Everything it still holds is whole and in order, the newest last.
                long first = r.find(Long.MIN_VALUE);
                assertTrue(r.count() > 0);
                long prev = Long.MIN_VALUE;
                for (long q = first; q <= k; q++) {
                    assertTrue(r.read(q, s));
                    assertEquals(q, s.seq);
                    assertIs(q, len[(int) q], s);
                    assertTrue(s.timeUs > prev);
                    prev = s.timeUs;
                }
                assertEquals(k * 20_000L, prev);
            }
        }
        // It grew to hold what it could: at 100-700 bytes a sample, well over twenty of them.
        assertEquals(16_384, r.bytes());
        assertTrue(r.count() >= 20);
        // A sample too big for a quarter of it is refused, and nothing is harmed.
        assertEquals(SampleRing.TOO_BIG, r.add(new byte[5_000], 0, 5_000, 1L << 40, 1, null));
        assertTrue(r.read(len.length - 1, s));
        assertIs(len.length - 1, len[len.length - 1], s);
    }

    @Test public void onlySoMuchTimeIsKeptHoweverSmallTheSamples() {
        SampleRing r = new SampleRing();
        for (int k = 0; k < 6_000; k++) r.add(bytes(k, 50), 0, 50, k * 21_333L, 1, null);
        // No more than the slots there are, and no more than a minute behind the newest.
        assertTrue(r.count() <= SampleRing.SLOTS);
        assertTrue(r.lastUs() - r.firstUs() <= SampleRing.KEEP_US);
        assertEquals(5_999 * 21_333L, r.lastUs());
        assertEquals(SampleRing.FIRST_BYTES, r.bytes());
    }

    @Test public void soundSentAgainTakesThePlaceOfWhatItRepeats() {
        // The stream changed quality: the new one starts a little before where the old one had got to.
        SampleRing r = new SampleRing();
        SampleRing.Sample s = new SampleRing.Sample();
        for (int k = 0; k < 50; k++) r.add(bytes(k, 300), 0, 300, k * 20_000L, 1, "a");
        assertTrue(r.read(49, s));
        int epoch = s.epoch;
        for (int k = 40; k < 60; k++) r.add(bytes(1_000 + k, 310), 0, 310, k * 20_000L, 1, "b");
        assertEquals(60, r.count());
        long prev = Long.MIN_VALUE;
        for (long q = 0; q < 60; q++) {
            assertTrue(r.read(q, s));
            assertTrue(s.timeUs > prev);
            prev = s.timeUs;
            if (q < 40) assertIs(q, 300, s);
            else assertIs(1_000 + q, 310, s);
            assertEquals(q < 40 ? "a" : "b", s.format);
        }
        // Whoever was reading is told the sound isn't the neighbour of what they had.
        assertTrue(s.epoch != epoch);
        // A jump right back: everything after that time goes.
        r.add(bytes(7, 300), 0, 300, 5 * 20_000L, 1, "c");
        assertEquals(6, r.count());
        assertEquals(5 * 20_000L, r.lastUs());
    }

    @Test public void theWriterNeverWaitsForTheReader() throws Exception {
        // The reader reads round and round while the writer adds: nothing torn, and what was missed is counted.
        final SampleRing r = new SampleRing(8_192, 65_536);
        final boolean[] stop = {false};
        final String[] wrong = {null};
        final long[] read = {0};
        Thread reader = new Thread(() -> {
            SampleRing.Sample s = new SampleRing.Sample();
            long seq = 0;
            while (!stop[0]) {
                if (!r.read(seq, s)) continue;
                long k = s.timeUs / 20_000L;
                byte[] want = bytes(k, s.size);
                for (int i = 0; i < s.size; i++) {
                    if (want[i] != s.data[i]) {
                        wrong[0] = "sample " + k + " torn at " + i;
                        return;
                    }
                }
                seq = s.seq + 1;
                read[0]++;
            }
        });
        reader.start();
        int added = 0, total = 200_000;
        long longest = 0;
        for (int k = 0; k < total; k++) {
            int len = 64 + (k % 400);
            long t0 = System.nanoTime();
            int got = r.add(bytes(k, len), 0, len, k * 20_000L, 1, null);
            longest = Math.max(longest, System.nanoTime() - t0);
            if (got == SampleRing.ADDED) added++;
            else assertEquals(SampleRing.MISSED, got);
        }
        stop[0] = true;
        reader.join(5_000);
        assertEquals(null, wrong[0]);
        assertEquals(total - added, r.missed());
        assertTrue(read[0] > 0);
        // Nearly all of it got in (the reader is only ever inside for a copy).
        assertTrue("added " + added, added > total / 2);
    }
}
