package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.extractor.TrackOutput;

import org.junit.Test;

/**
 * The break look-ahead's samples (AheadReader.Samples): a 4K stream's keyframe (some 1.5 MB here) is gathered whole, and
 * the buffer it grew into goes on to the next segment's track instead of being grown again from 16 KB each segment
 * (16 + 32 + ... + 2,048 KB, some 4 MB of garbage a segment, every 2 to 6 s while a break window is open).
 */
public class AheadSamplesTest {
    private static final int KEY = 1_500_000, FRAME = 60_000, FRAMES = 24;

    /** A track that only counts the samples it is handed, and their bytes. */
    private static final class Counted extends AheadReader.Samples {
        int samples;
        long bytes;

        Counted(byte[] start) {
            super(start);
        }

        @Override void sample(long timeUs, int flags, byte[] b, int off, int size) {
            samples++;
            bytes += size;
        }

        @Override public void format(Format f) {
        }
    }

    /**
     * One segment's picture: a keyframe then FRAMES frames, written as TsExtractor writes them: each TS packet's payload
     * (184 bytes at most) as it comes, then the sample's metadata.
     */
    private static void segment(Counted t, ParsableByteArray key, ParsableByteArray frame) {
        write(t, key, KEY);
        t.sampleMetadata(0, C.BUFFER_FLAG_KEY_FRAME, KEY, 0, null);
        for (int i = 0; i < FRAMES; i++) {
            write(t, frame, FRAME);
            t.sampleMetadata((i + 1) * 20_000L, 0, FRAME, 0, null);
        }
    }

    private static void write(Counted t, ParsableByteArray from, int size) {
        from.setPosition(0);
        for (int left = size; left > 0; left -= 184) t.sampleData(from, Math.min(184, left), TrackOutput.SAMPLE_DATA_PART_MAIN);
    }

    /** The bytes this thread has allocated so far (the JVM's own count, read by reflection: not in android.jar); -1: unknown. */
    private static long allocated() {
        try {
            Object bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
            Object n = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", long.class)
                    .invoke(bean, Thread.currentThread().getId());
            return n instanceof Long ? (Long) n : -1;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    @Test public void theKeyframesBufferGoesOnToTheNextSegment() {
        ParsableByteArray key = new ParsableByteArray(new byte[KEY]), frame = new ParsableByteArray(new byte[FRAME]);
        Counted first = new Counted(null);
        long a0 = allocated();
        segment(first, key, frame);
        long firstBytes = allocated() - a0;
        assertEquals(1 + FRAMES, first.samples);
        assertEquals(KEY + (long) FRAMES * FRAME, first.bytes);
        byte[] kept = first.kept();
        assertTrue("grown to hold the keyframe", kept != null && kept.length >= KEY);

        Counted second = new Counted(kept);
        long a1 = allocated();
        segment(second, key, frame);
        long secondBytes = allocated() - a1;
        assertEquals(1 + FRAMES, second.samples);
        assertSame("the same buffer, not grown again", kept, second.kept());
        if (a0 >= 0) {
            System.out.println("AheadSamplesTest: the first segment allocated " + firstBytes / 1024 + " KB, the next "
                    + secondBytes / 1024 + " KB");
            assertTrue("the first grows (" + firstBytes + " bytes)", firstBytes > 2_000_000L);
            assertTrue("the next allocates next to nothing (" + secondBytes + " bytes)", secondBytes < 64 * 1024L);
        }
    }

    @Test public void aBufferGrownPastTheBoundIsLetGo() {
        Counted t = new Counted(new byte[AheadReader.Samples.KEEP_MOST + 1]);
        assertNull(t.kept());
        Counted u = new Counted(null);
        assertTrue(u.kept() != null && u.kept().length == 16 * 1024);
    }
}
