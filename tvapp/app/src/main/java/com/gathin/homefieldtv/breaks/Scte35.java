package com.gathin.homefieldtv.breaks;

import java.util.Base64;
import java.util.Locale;

/**
 * Pure: the channel's own ad-break cues (SCTE-35) as far as the break intros need them (BreakIntros): whether a
 * splice_info_section carried in an HLS tag (base64 or 0x-hex) says a break is starting (OUT), the programme is back
 * (IN), or something else; and, for a cue Media3 read from an MPEG-TS stream (SpliceInsertCommand), how far ahead of its
 * own time the splice is.
 *
 * <p>Only what tells an out from an in is read: splice_insert's out_of_network_indicator and its cancel, or a time_signal's
 * segmentation descriptor's type (a break, an advert, a placement opportunity or an ad block starting or ending). Anything
 * that can't be read is OTHER and is only logged.
 */
public final class Scte35 {
    private Scte35() {}

    /** What a section says. */
    public static final int OTHER = 0, OUT = 1, IN = 2, CANCELLED = 3;

    /** The splice_command_types read. */
    static final int SPLICE_INSERT = 0x05, TIME_SIGNAL = 0x06;

    /** Media3's renderer time for the first (live TV's only) period (MediaPeriodQueue.INITIAL_RENDERER_POSITION_OFFSET_US). */
    public static final long RENDERER_OFFSET_US = 1_000_000_000_000L;
    /** A splice further than this behind or ahead of its cue's own time is a reading gone wrong, not a break. */
    static final long BEHIND_US = 60_000_000L, AHEAD_US = 600_000_000L;
    /** Not known (Media3's C.TIME_UNSET). */
    public static final long UNSET = Long.MIN_VALUE + 1;

    /** A kind in words, for the log. */
    public static String words(int kind) {
        switch (kind) {
            case OUT: return "out (a break starting)";
            case IN: return "in (the programme back)";
            case CANCELLED: return "cancelled";
            default: return "other";
        }
    }

    /** Whether a segmentation type starts a break: break, advert, placement opportunity or ad block start. */
    static boolean starts(int type) {
        return type == 0x22 || type == 0x30 || type == 0x32 || type == 0x34 || type == 0x36 || type == 0x44 || type == 0x46;
    }

    /** Whether a segmentation type ends one. */
    static boolean ends(int type) {
        return type == 0x23 || type == 0x31 || type == 0x33 || type == 0x35 || type == 0x37 || type == 0x45 || type == 0x47;
    }

    /** What a splice_info_section says (OUT, IN, CANCELLED, OTHER); OTHER for anything that can't be read. */
    public static int kind(byte[] s) {
        try {
            return read(s);
        } catch (RuntimeException e) {
            return OTHER;
        }
    }

    private static int read(byte[] s) {
        if (s == null || s.length < 14 || (s[0] & 0xFF) != 0xFC) return OTHER;
        // encrypted: nothing in it can be read
        if ((s[4] & 0x80) != 0) return OTHER;
        int commandLength = ((s[11] & 0x0F) << 8) | (s[12] & 0xFF);
        int type = s[13] & 0xFF;
        int at = 14;
        if (type == SPLICE_INSERT) {
            if (s.length < at + 6) return OTHER;
            boolean cancel = (s[at + 4] & 0x80) != 0;
            if (cancel) return CANCELLED;
            return (s[at + 5] & 0x80) != 0 ? OUT : IN;
        }
        if (type != TIME_SIGNAL) return OTHER;
        // time_signal: its splice_time, then the descriptors' segmentation type
        int end;
        if (commandLength != 0xFFF) {
            end = at + commandLength;
        } else {
            if (s.length <= at) return OTHER;
            end = at + ((s[at] & 0x80) != 0 ? 5 : 1);
        }
        if (s.length < end + 2) return OTHER;
        int loop = ((s[end] & 0xFF) << 8) | (s[end + 1] & 0xFF);
        int d = end + 2, stop = Math.min(s.length, d + loop);
        int found = OTHER;
        while (d + 2 <= stop) {
            int tag = s[d] & 0xFF, len = s[d + 1] & 0xFF, body = d + 2;
            if (body + len > stop) break;
            if (tag == 0x02 && len >= 9) {
                int seg = segmentationType(s, body, body + len);
                if (seg == CANCELLED && found == OTHER) found = CANCELLED;
                else if (seg == OUT) return OUT;
                else if (seg == IN) found = IN;
            }
            d = body + len;
        }
        return found;
    }

    /** A segmentation_descriptor's body (from its identifier) read for whether it starts or ends a break. */
    private static int segmentationType(byte[] s, int at, int end) {
        // identifier (4), segmentation_event_id (4), cancel and reserved (1)
        if (at + 9 > end) return OTHER;
        if ((s[at + 8] & 0x80) != 0) return CANCELLED;
        int i = at + 9;
        if (i >= end) return OTHER;
        int flags = s[i] & 0xFF;
        boolean program = (flags & 0x80) != 0, duration = (flags & 0x40) != 0;
        i++;
        if (!program) {
            if (i >= end) return OTHER;
            int components = s[i] & 0xFF;
            i += 1 + components * 6;
        }
        if (duration) i += 5;
        if (i + 2 > end) return OTHER;
        int upidLength = s[i + 1] & 0xFF;
        i += 2 + upidLength;
        if (i >= end) return OTHER;
        int type = s[i] & 0xFF;
        return starts(type) ? OUT : ends(type) ? IN : OTHER;
    }

    /** A base64 section (an HLS tag's), or null when it isn't one. */
    public static byte[] base64(String b) {
        if (b == null) return null;
        String t = unquote(b).trim();
        if (t.isEmpty()) return null;
        try {
            return Base64.getDecoder().decode(t);
        } catch (IllegalArgumentException e) {
            try {
                return Base64.getMimeDecoder().decode(t);
            } catch (IllegalArgumentException e2) {
                return null;
            }
        }
    }

    /** A 0x-hex section (an EXT-X-DATERANGE's SCTE35-OUT), or null when it isn't one. */
    public static byte[] hex(String h) {
        if (h == null) return null;
        String t = unquote(h).trim().toLowerCase(Locale.ROOT);
        if (t.startsWith("0x")) t = t.substring(2);
        if (t.isEmpty() || t.length() % 2 != 0) return null;
        byte[] out = new byte[t.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(t.charAt(2 * i), 16), lo = Character.digit(t.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) return null;
            out[i] = (byte) (hi << 4 | lo);
        }
        return out;
    }

    static String unquote(String v) {
        String t = v.trim();
        return t.length() >= 2 && t.startsWith("\"") && t.endsWith("\"") ? t.substring(1, t.length() - 1) : t;
    }

    /**
     * How far (µs) a splice_insert's splice point is after its cue's own time on the picture, from what Media3 gives: the
     * splice (programSplicePlaybackPositionUs) and the cue's time in the period (Metadata.presentationTimeUs). Media3 1.5's
     * SCTE-35 decoder starts its own clock from the renderers' time (the period's plus RENDERER_OFFSET_US), and snaps the
     * splice's 33-bit PTS to the wrap nearest that, so the splice comes out in the period's time plus a whole number of
     * PTS wraps (2^33 at 90 kHz, about 26.5 hours; ten of them for live TV's one period): that is taken off. Plain
     * renderer time and plain period time (another Media3's) are read too. UNSET when none of them is a sensible distance
     * (or nothing to read).
     */
    public static long leadUs(long splicePositionUs, long presentationTimeUs) {
        if (splicePositionUs == UNSET || presentationTimeUs == UNSET) return UNSET;
        long rel = splicePositionUs - presentationTimeUs;
        if (sensible(rel - RENDERER_OFFSET_US)) return rel - RENDERER_OFFSET_US;
        if (sensible(rel)) return rel;
        long wraps = Math.round(rel / WRAP_US);
        long off = rel - Math.round(wraps * WRAP_US);
        return sensible(off) ? off : UNSET;
    }

    /** The 33-bit PTS's wrap in µs. */
    static final double WRAP_US = 0x200000000L * 1_000_000.0 / 90_000.0;

    private static boolean sensible(long leadUs) {
        return leadUs >= -BEHIND_US && leadUs <= AHEAD_US;
    }

    /**
     * Pure: the break's distance (µs) from the picture now: the lead less how long the cue took to reach us (the playhead
     * past the cue's time, counted only when it is a few seconds at most), at least 0 (the break is now).
     */
    public static long untilUs(long leadUs, long positionUs, long presentationTimeUs) {
        if (leadUs == UNSET) return 0;
        long lag = positionUs == UNSET || presentationTimeUs == UNSET ? 0 : positionUs - presentationTimeUs;
        if (lag < 0 || lag > 5_000_000L) lag = 0;
        return Math.max(0, leadUs - lag);
    }
}
