package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * The picture's signs inside a window: the channel's logo gone from its spot, and the picture black and the sound silent
 * (what they prove together: BreakProofTest).
 */
public class PictureSignalsTest {
    private static final int W = 80, H = 20;

    // ---- the logo ---------------------------------------------------------------------------------------------------------

    /** A copy of the spot (left half) and its reference: the picture grey, a white logo's strokes in the spot or not. */
    private static int[] copy(boolean logo, int grey) {
        int[] px = new int[W * H];
        int g = 0xFF000000 | grey << 16 | grey << 8 | grey;
        Arrays.fill(px, g);
        if (logo) {
            for (int y = 4; y < 16; y++) {
                for (int x = 6; x < 34; x += 4) {
                    px[y * W + x] = 0xFFFFFFFF;
                    px[y * W + x + 1] = 0xFFFFFFFF;
                }
            }
        }
        return px;
    }

    @Test public void theLogoIsThereWhenItsSpotIsBrighterOrEdgier() {
        assertEquals(LogoWatch.PRESENT, LogoWatch.judge(LogoWatch.measures(copy(true, 60), W, H, true)));
        assertEquals(LogoWatch.ABSENT, LogoWatch.judge(LogoWatch.measures(copy(false, 60), W, H, true)));
        // the spot on the right: the left half is the reference
        int[] right = copy(false, 60);
        for (int y = 4; y < 16; y++) for (int x = 46; x < 74; x += 4) right[y * W + x] = 0xFFFFFFFF;
        assertEquals(LogoWatch.PRESENT, LogoWatch.judge(LogoWatch.measures(right, W, H, false)));
        assertEquals(LogoWatch.ABSENT, LogoWatch.judge(LogoWatch.measures(right, W, H, true)));
        assertEquals(LogoWatch.UNSURE, LogoWatch.judge(null));
        assertNull(LogoWatch.measures(new int[4], 2, 2, true));
    }

    @Test public void theSpotAndAnAreaBesideItTowardsTheMiddle() {
        // a logo at the top left: the area to its right
        assertArrayEquals(new float[]{0.05f, 0.04f, 0.25f, 0.12f, 1f}, LogoWatch.region(0.05f, 0.04f, 0.10f, 0.08f), 1e-6f);
        // at the top right: the area to its left
        assertArrayEquals(new float[]{0.75f, 0.04f, 0.95f, 0.12f, 0f}, LogoWatch.region(0.85f, 0.04f, 0.10f, 0.08f), 1e-6f);
        // nothing that fits
        assertNull(LogoWatch.region(0.45f, 0.04f, 0.0f, 0.08f));
        assertNull(LogoWatch.region(0.05f, 0.04f, 0.50f, 0.08f));
    }

    @Test public void seenThenGoneForTwoAndAHalfSecondsIsGone() {
        LogoWatch w = new LogoWatch();
        long t = 1_000;
        // gone before it has been seen counts for nothing (a channel whose logo the spot doesn't hold)
        for (int i = 0; i < 10; i++) assertEquals(LogoWatch.NOTHING, w.feed(LogoWatch.ABSENT, t += 500));
        for (int i = 0; i < 3; i++) w.feed(LogoWatch.PRESENT, t += 500);
        assertTrue(w.seen());
        int got = LogoWatch.NOTHING;
        long goneAt = t + 500, firedAt = -1;
        for (int i = 0; i < 8 && got != LogoWatch.GONE; i++) {
            got = w.feed(LogoWatch.ABSENT, t += 500);
            if (got == LogoWatch.GONE) firedAt = t;
        }
        assertEquals(LogoWatch.GONE, got);
        assertEquals(LogoWatch.GONE_MS, firedAt - goneAt);
        assertEquals(goneAt, w.goneSince());
        // once
        assertEquals(LogoWatch.NOTHING, w.feed(LogoWatch.ABSENT, t += 500));
        // back for three copies: the programme
        assertEquals(LogoWatch.NOTHING, w.feed(LogoWatch.PRESENT, t += 500));
        assertEquals(LogoWatch.NOTHING, w.feed(LogoWatch.PRESENT, t += 500));
        assertEquals(LogoWatch.BACK, w.feed(LogoWatch.PRESENT, t += 500));
    }

    @Test public void aMomentsAbsenceIsntGone() {
        LogoWatch w = new LogoWatch();
        long t = 0;
        for (int i = 0; i < 3; i++) w.feed(LogoWatch.PRESENT, t += 500);
        // gone for two seconds (a replay's wipe), then there again
        for (int i = 0; i < 4; i++) assertEquals(LogoWatch.NOTHING, w.feed(LogoWatch.ABSENT, t += 500));
        w.feed(LogoWatch.PRESENT, t += 500);
        for (int i = 0; i < 4; i++) assertEquals(LogoWatch.NOTHING, w.feed(LogoWatch.ABSENT, t += 500));
        // one late copy after a long gap isn't three copies' worth
        LogoWatch late = new LogoWatch();
        for (int i = 0; i < 3; i++) late.feed(LogoWatch.PRESENT, i * 500L);
        assertEquals(LogoWatch.NOTHING, late.feed(LogoWatch.ABSENT, 2_000));
        assertEquals(LogoWatch.NOTHING, late.feed(LogoWatch.ABSENT, 6_000));
    }

    // ---- black and silent -------------------------------------------------------------------------------------------------

    private static int[] frame(int grey) {
        int[] px = new int[64 * 36];
        Arrays.fill(px, 0xFF000000 | grey << 16 | grey << 8 | grey);
        return px;
    }

    @Test public void aBlackFrame() {
        assertTrue(BlackWatch.black(frame(0), 64 * 36));
        assertTrue(BlackWatch.black(frame(12), 64 * 36));
        assertFalse(BlackWatch.black(frame(40), 64 * 36));
        // a dark scene with a few bright things in it (a night match's floodlights) isn't black
        int[] night = frame(8);
        for (int i = 0; i < 100; i++) night[i * 23] = 0xFFFFFFFF;
        assertFalse(BlackWatch.black(night, 64 * 36));
        assertFalse(BlackWatch.black(null, 0));
    }

    @Test public void blackAndSilentForAThirdOfASecond() {
        BlackWatch b = new BlackWatch();
        assertFalse(b.feed(false, 0, BlackWatch.SOUND_UNKNOWN));
        assertFalse(b.feed(true, 100, BlackWatch.SOUND_QUIET));
        assertEquals(100, b.blackSince());
        assertFalse(b.feed(true, 300, BlackWatch.SOUND_QUIET));
        assertTrue(b.feed(true, 400, BlackWatch.SOUND_QUIET));
        // once a black run
        assertFalse(b.feed(true, 500, BlackWatch.SOUND_QUIET));
        assertFalse(b.feed(false, 600, BlackWatch.SOUND_LOUD));
        assertEquals(-1, b.blackSince());
    }

    @Test public void blackWithTheSoundGoingOnIsNoHandOverAndBlackAloneNeedsLonger() {
        BlackWatch b = new BlackWatch();
        b.feed(false, 0, BlackWatch.SOUND_UNKNOWN);
        for (long t = 100; t <= 2_000; t += 100) assertFalse(b.feed(true, t, BlackWatch.SOUND_LOUD));
        BlackWatch alone = new BlackWatch();
        alone.feed(false, 0, BlackWatch.SOUND_UNKNOWN);
        assertFalse(alone.feed(true, 100, BlackWatch.SOUND_UNKNOWN));
        assertFalse(alone.feed(true, 600, BlackWatch.SOUND_UNKNOWN));
        assertTrue(alone.feed(true, 700, BlackWatch.SOUND_UNKNOWN));
    }

    @Test public void theLengthsAsAsked() {
        // with no logo to watch (BreakProof): a second black and silent, a second and a half with no sound level
        BlackWatch b = new BlackWatch();
        b.feed(false, 0, BlackWatch.SOUND_UNKNOWN);
        assertFalse(b.feed(true, 100, BlackWatch.SOUND_QUIET, 1_000, 1_500));
        assertFalse(b.feed(true, 1_000, BlackWatch.SOUND_QUIET, 1_000, 1_500));
        assertTrue(b.feed(true, 1_100, BlackWatch.SOUND_QUIET, 1_000, 1_500));
        assertFalse(b.feed(false, 1_200, BlackWatch.SOUND_UNKNOWN, 1_000, 1_500));
        assertFalse(b.feed(true, 1_300, BlackWatch.SOUND_UNKNOWN, 1_000, 1_500));
        assertFalse(b.feed(true, 2_700, BlackWatch.SOUND_UNKNOWN, 1_000, 1_500));
        assertTrue(b.feed(true, 2_800, BlackWatch.SOUND_UNKNOWN, 1_000, 1_500));
    }

    @Test public void aPictureNeverSeenIsntBlack() {
        // a picture that can't be read reads black from the start: no hand-over until there has been a picture
        BlackWatch b = new BlackWatch();
        for (long t = 0; t <= 3_000; t += 100) assertFalse(b.feed(true, t, BlackWatch.SOUND_QUIET));
    }

    @Test public void quietRunsOfTheSound() {
        QuietMeter q = new QuietMeter();
        assertEquals(BlackWatch.SOUND_UNKNOWN, q.around(0, 1_000, 250, 1_000));
        q.feed(false, 0);
        q.feed(true, 500);
        q.feed(true, 600);
        // quiet since 500: by 800 it has been 300 ms
        assertEquals(BlackWatch.SOUND_QUIET, q.around(400, 800, 250, 800));
        assertEquals(BlackWatch.SOUND_LOUD, q.around(400, 800, 400, 800));
        q.feed(false, 900);
        // the run that ended still meets a black run that began a moment after it (the sound runs ahead of the picture)
        assertEquals(BlackWatch.SOUND_QUIET, q.around(850, 1_000, 250, 1_000));
        assertEquals(BlackWatch.SOUND_LOUD, q.around(950, 1_000, 250, 1_000));
        // nothing heard for a while: not known
        assertEquals(BlackWatch.SOUND_UNKNOWN, q.around(950, 2_000, 250, 2_000));
        q.reset();
        assertEquals(BlackWatch.SOUND_UNKNOWN, q.around(0, 1_000, 250, 1_000));
    }

    @Test public void aBufferNearSilent() {
        ByteBuffer quiet = ByteBuffer.allocate(4_000).order(ByteOrder.nativeOrder());
        for (int i = 0; i < 2_000; i++) quiet.putShort((short) (i % 2 == 0 ? 20 : -20));
        quiet.flip();
        assertTrue(QuietMeter.quiet(quiet, false, 2));
        assertEquals(0, quiet.position());
        ByteBuffer loud = ByteBuffer.allocate(4_000).order(ByteOrder.nativeOrder());
        for (int i = 0; i < 2_000; i++) loud.putShort((short) (Math.sin(i / 5.0) * 8_000));
        loud.flip();
        assertFalse(QuietMeter.quiet(loud, false, 2));
        ByteBuffer floats = ByteBuffer.allocate(4_000).order(ByteOrder.nativeOrder());
        for (int i = 0; i < 1_000; i++) floats.putFloat((float) (Math.sin(i / 5.0) * 0.5));
        floats.flip();
        assertFalse(QuietMeter.quiet(floats, true, 2));
    }
}
