package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.OptIn;
import androidx.media3.common.Metadata;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.extractor.metadata.MetadataInputBuffer;
import androidx.media3.extractor.metadata.scte35.SpliceInfoDecoder;
import androidx.media3.extractor.metadata.scte35.SpliceInsertCommand;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * An MPEG-TS stream's splice_insert as Media3 1.5 itself reads it (its SpliceInfoDecoder, fed as its MetadataRenderer
 * feeds it: the buffer in the renderers' time, the extractor's offset beside it), and what the break intros make of it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@OptIn(markerClass = UnstableApi.class)
public class SpliceCuesTest {
    private static final long S = 1_000_000L;
    /** The renderers' time for live TV's one period: its own time plus this (MediaPeriodQueue's). */
    private static final long RENDERER_OFFSET_US = 1_000_000_000_000L;

    /**
     * What Media3 makes of a splice_insert section sent at the 90 kHz PTS sentAt, the stream having started (time 0 of
     * its period) at PTS firstPts.
     */
    private static SpliceInsertCommand decode(byte[] section, long sentAt, long firstPts) {
        long sampleUs = periodUs(sentAt, firstPts);
        MetadataInputBuffer b = new MetadataInputBuffer();
        b.ensureSpaceForWrite(section.length);
        b.data.put(section);
        b.flip();
        b.timeUs = sampleUs + RENDERER_OFFSET_US;
        // the MPEG-TS extractor's offset: a PTS (in µs) plus it is the period's time
        b.subsampleOffsetUs = sampleUs - ptsUs(sentAt);
        Metadata m = new SpliceInfoDecoder().decode(b);
        assertEquals(1, m.length());
        return (SpliceInsertCommand) m.get(0);
    }

    private static long ptsUs(long pts) {
        return pts * 1_000_000L / 90_000L;
    }

    /** A PTS's time in the period, the stream having started at firstPts (across one wrap of the 33-bit PTS). */
    private static long periodUs(long pts, long firstPts) {
        long ticks = pts - firstPts;
        if (ticks < 0) ticks += 1L << 33;
        return ptsUs(ticks);
    }

    private static final long FIRST = 900_000L;

    @Test public void anOutWithItsSpliceAheadIsABreakThatFar() {
        long sentAt = FIRST + 90_000L * 600, splice = sentAt + 90_000L * 15;
        SpliceInsertCommand s = decode(Scte35Test.spliceInsert(4242, true, false, false, true, splice, 0), sentAt, FIRST);
        assertTrue(s.outOfNetworkIndicator);
        long at = periodUs(sentAt, FIRST);
        SpliceCues.Read r = SpliceCues.of(s, at, at);
        assertEquals(Scte35.OUT, r.kind);
        assertEquals("splice 4242", r.id);
        assertTrue(r.timed);
        assertEquals(15 * S, r.untilUs, 1_000);
        // the playhead 300 ms past the cue as it is handed over: 300 ms less to go
        assertEquals(15 * S - 300_000, SpliceCues.of(s, at, at + 300_000).untilUs, 1_000);
    }

    @Test public void aStreamStartedLongAgoOrAcrossThePtsWrap() {
        // eleven hours in
        long first = 1_000L, sentAt = first + 90_000L * 3600 * 11, splice = sentAt + 90_000L * 20;
        long at = periodUs(sentAt, first);
        SpliceCues.Read r = SpliceCues.of(decode(Scte35Test.spliceInsert(1, true, false, false, true, splice, 0), sentAt, first), at, at);
        assertEquals(20 * S, r.untilUs, 1_000);
        // the splice's PTS wrapped past 2^33 while the cue's hadn't
        long top = (1L << 33) - 90_000L * 5;
        long wrapped = (top + 90_000L * 12) & 0x1FFFFFFFFL;
        at = periodUs(top, FIRST);
        r = SpliceCues.of(decode(Scte35Test.spliceInsert(2, true, false, false, true, wrapped, 0), top, FIRST), at, at);
        assertEquals(12 * S, r.untilUs, 1_000);
    }

    @Test public void aComponentsSpliceWhenTheProgrammesIsntGiven() {
        long sentAt = FIRST + 90_000L * 60, splice = sentAt + 90_000L * 8;
        long at = periodUs(sentAt, FIRST);
        SpliceCues.Read r = SpliceCues.of(decode(Scte35Test.spliceInsert(5, true, false, false, false, splice, 0), sentAt, FIRST), at, at);
        assertEquals(Scte35.OUT, r.kind);
        assertEquals(8 * S, r.untilUs, 1_000);
    }

    @Test public void immediateIsNow() {
        long sentAt = FIRST + 90_000L * 60;
        long at = periodUs(sentAt, FIRST);
        SpliceCues.Read r = SpliceCues.of(decode(Scte35Test.spliceInsert(6, true, true), sentAt, FIRST), at, at);
        assertEquals(Scte35.OUT, r.kind);
        assertEquals(0, r.untilUs);
        assertFalse(r.timed);
    }

    @Test public void theProgrammeBackAndACancel() {
        long sentAt = FIRST + 90_000L * 60;
        long at = periodUs(sentAt, FIRST);
        SpliceCues.Read in = SpliceCues.of(decode(Scte35Test.spliceInsert(7, false, false, false, true, sentAt + 90_000L * 3, 0),
                sentAt, FIRST), at, at);
        assertEquals(Scte35.IN, in.kind);
        assertEquals(3 * S, in.untilUs, 1_000);
        SpliceCues.Read cancelled = SpliceCues.of(decode(Scte35Test.spliceInsert(7, true, false, true, true, 0, 0), sentAt, FIRST), at, at);
        assertEquals(Scte35.CANCELLED, cancelled.kind);
        assertEquals("splice 7", cancelled.id);
    }

    @Test public void aSpliceLongPastOrFarOffIsTakenAsNow() {
        long sentAt = FIRST + 90_000L * 600;
        long at = periodUs(sentAt, FIRST);
        // two hours ahead: a reading gone wrong, not a break to wait for
        SpliceCues.Read r = SpliceCues.of(decode(Scte35Test.spliceInsert(8, true, false, false, true, sentAt + 90_000L * 7200, 0),
                sentAt, FIRST), at, at);
        assertEquals(Scte35.OUT, r.kind);
        assertFalse(r.timed);
        assertEquals(0, r.untilUs);
    }
}
