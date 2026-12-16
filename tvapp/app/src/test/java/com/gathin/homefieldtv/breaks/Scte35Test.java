package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.Base64;

/** The channel's own SCTE-35 cues as the break intros read them: out, in, cancelled, and the splice's distance. */
public class Scte35Test {
    private static final long S = 1_000_000L;

    @Test public void spliceInsertOutInAndCancelled() {
        assertEquals(Scte35.OUT, Scte35.kind(spliceInsert(1, true, false)));
        assertEquals(Scte35.OUT, Scte35.kind(spliceInsert(1, true, true)));
        assertEquals(Scte35.IN, Scte35.kind(spliceInsert(1, false, false)));
        assertEquals(Scte35.CANCELLED, Scte35.kind(spliceInsert(1, true, false, true, false, 0, 0)));
    }

    @Test public void timeSignalByItsSegmentationType() {
        // a provider's placement opportunity, a break, an advert starting; and ending
        assertEquals(Scte35.OUT, Scte35.kind(timeSignal(0x34)));
        assertEquals(Scte35.OUT, Scte35.kind(timeSignal(0x22)));
        assertEquals(Scte35.OUT, Scte35.kind(timeSignal(0x30)));
        assertEquals(Scte35.IN, Scte35.kind(timeSignal(0x35)));
        assertEquals(Scte35.IN, Scte35.kind(timeSignal(0x23)));
        // a programme starting is no break
        assertEquals(Scte35.OTHER, Scte35.kind(timeSignal(0x10)));
    }

    @Test public void whatCantBeReadIsOther() {
        assertEquals(Scte35.OTHER, Scte35.kind(null));
        assertEquals(Scte35.OTHER, Scte35.kind(new byte[3]));
        byte[] notScte = spliceInsert(1, true, false);
        notScte[0] = 0x00;
        assertEquals(Scte35.OTHER, Scte35.kind(notScte));
        byte[] encrypted = spliceInsert(1, true, false);
        encrypted[4] |= (byte) 0x80;
        assertEquals(Scte35.OTHER, Scte35.kind(encrypted));
        byte[] cut = new byte[16];
        System.arraycopy(spliceInsert(1, true, false), 0, cut, 0, 16);
        assertEquals(Scte35.OTHER, Scte35.kind(cut));
    }

    @Test public void base64AndHexSections() {
        byte[] s = spliceInsert(42, true, false);
        assertArrayEquals(s, Scte35.base64(Base64.getEncoder().encodeToString(s)));
        assertArrayEquals(s, Scte35.base64("\"" + Base64.getEncoder().encodeToString(s) + "\""));
        assertArrayEquals(s, Scte35.hex("0x" + HlsCuesTest.hex(s)));
        assertArrayEquals(s, Scte35.hex(HlsCuesTest.hex(s).toLowerCase()));
        assertNull(Scte35.hex("0xFC3"));
        assertNull(Scte35.hex("0xZZ"));
        assertNull(Scte35.base64(""));
        assertNull(Scte35.base64(null));
    }

    @Test public void theSplicesDistanceInRenderersOrPeriodsTime() {
        long cueAt = 100 * S;
        assertEquals(15 * S, Scte35.leadUs(Scte35.RENDERER_OFFSET_US + cueAt + 15 * S, cueAt));
        assertEquals(15 * S, Scte35.leadUs(cueAt + 15 * S, cueAt));
        // Media3 1.5's own: the period's time plus whole wraps of the 33-bit PTS
        long wrap = Math.round(Scte35.WRAP_US);
        assertEquals(15 * S, Scte35.leadUs(cueAt + 15 * S + 10 * wrap, cueAt), 2);
        assertEquals(-2 * S, Scte35.leadUs(cueAt - 2 * S + 11 * wrap, cueAt), 2);
        // nothing sensible: a splice hours away, or nothing to read
        assertEquals(Scte35.UNSET, Scte35.leadUs(cueAt + 3 * 3600 * S, cueAt));
        assertEquals(Scte35.UNSET, Scte35.leadUs(Scte35.UNSET, cueAt));
        assertEquals(Scte35.UNSET, Scte35.leadUs(cueAt, Scte35.UNSET));
    }

    @Test public void theBreaksDistanceFromThePictureNow() {
        long cueAt = 100 * S;
        // the playhead a little past the cue's own time (as the metadata comes): that much less
        assertEquals(15 * S - 200_000, Scte35.untilUs(15 * S, cueAt + 200_000, cueAt));
        // a playhead that can't be right for it is left out
        assertEquals(15 * S, Scte35.untilUs(15 * S, cueAt - 3 * S, cueAt));
        assertEquals(15 * S, Scte35.untilUs(15 * S, cueAt + 30 * S, cueAt));
        assertEquals(15 * S, Scte35.untilUs(15 * S, Scte35.UNSET, cueAt));
        // gone by, or not known: now
        assertEquals(0, Scte35.untilUs(-2 * S, cueAt, cueAt));
        assertEquals(0, Scte35.untilUs(Scte35.UNSET, cueAt, cueAt));
    }

    // ---- sections as a channel sends them --------------------------------------------------------------------------------

    /** A splice_insert for the whole programme at PTS 0x1_2345_6789, no duration. */
    static byte[] spliceInsert(long eventId, boolean out, boolean immediate) {
        return spliceInsert(eventId, out, immediate, false, true, 0x123456789L, 0);
    }

    /**
     * A splice_insert section: its event, out of the network or back, at once or at pts (90 kHz; with the programme's
     * splice, else one component's), with a break of duration90k (0: none).
     */
    static byte[] spliceInsert(long eventId, boolean out, boolean immediate, boolean cancel, boolean program, long pts,
                               long duration90k) {
        ByteArrayOutputStream c = new ByteArrayOutputStream();
        int32(c, eventId);
        c.write(cancel ? 0xFF : 0x7F);
        if (!cancel) {
            c.write((out ? 0x80 : 0) | (program ? 0x40 : 0) | (duration90k > 0 ? 0x20 : 0) | (immediate ? 0x10 : 0) | 0x0F);
            if (program && !immediate) spliceTime(c, pts);
            if (!program) {
                c.write(1);
                c.write(0x01);
                if (!immediate) spliceTime(c, pts);
            }
            if (duration90k > 0) {
                c.write(0x80 | 0x7E | (int) (duration90k >> 32 & 1));
                int32(c, duration90k & 0xFFFFFFFFL);
            }
            c.write(0x00);
            c.write(0x01);
            c.write(0x00);
            c.write(0x00);
        }
        return section(0x05, c.toByteArray(), new byte[0]);
    }

    /** A time_signal section (at a time) with one segmentation descriptor of the type given. */
    static byte[] timeSignal(int segmentationType) {
        ByteArrayOutputStream c = new ByteArrayOutputStream();
        spliceTime(c, 0x0ABCDEF0L);
        ByteArrayOutputStream d = new ByteArrayOutputStream();
        d.write(0x02);
        byte[] body = {0x43, 0x55, 0x45, 0x49, 0, 0, 0, 9, 0x7F, (byte) 0xBF, 0x00, 0x00, (byte) segmentationType, 1, 1};
        d.write(body.length);
        d.write(body, 0, body.length);
        return section(0x06, c.toByteArray(), d.toByteArray());
    }

    private static byte[] section(int type, byte[] command, byte[] descriptors) {
        ByteArrayOutputStream after = new ByteArrayOutputStream();
        after.write(0x00);                       // protocol_version
        after.write(0x00);                       // not encrypted, pts_adjustment's top bit
        int32(after, 0);                         // pts_adjustment
        after.write(0x00);                       // cw_index
        after.write(0xFF);                       // tier (12 bits) and the command's length (12)
        after.write(0xF0 | (command.length >> 8 & 0x0F));
        after.write(command.length & 0xFF);
        after.write(type);
        after.write(command, 0, command.length);
        after.write(descriptors.length >> 8 & 0xFF);
        after.write(descriptors.length & 0xFF);
        after.write(descriptors, 0, descriptors.length);
        int32(after, 0);                         // CRC_32 (not checked for these)
        byte[] a = after.toByteArray();
        byte[] s = new byte[3 + a.length];
        s[0] = (byte) 0xFC;
        s[1] = (byte) (0x30 | (a.length >> 8 & 0x0F));
        s[2] = (byte) (a.length & 0xFF);
        System.arraycopy(a, 0, s, 3, a.length);
        return s;
    }

    private static void spliceTime(ByteArrayOutputStream c, long pts) {
        c.write(0x80 | 0x7E | (int) (pts >> 32 & 1));
        int32(c, pts & 0xFFFFFFFFL);
    }

    private static void int32(ByteArrayOutputStream c, long v) {
        c.write((int) (v >> 24 & 0xFF));
        c.write((int) (v >> 16 & 0xFF));
        c.write((int) (v >> 8 & 0xFF));
        c.write((int) (v & 0xFF));
    }
}
