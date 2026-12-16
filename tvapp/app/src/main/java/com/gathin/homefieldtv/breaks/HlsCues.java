package com.gathin.homefieldtv.breaks;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure: the ad-break cues in a live HLS playlist (BreakIntros), the one way to know of a break before it starts. Media3
 * keeps every tag line of the playlist in order (HlsMediaPlaylist.tags, #EXTINF included), so a cue's segment is the
 * number of #EXTINF lines before it (plus any skipped by a delta update's #EXT-X-SKIP), and its place in the playlist is
 * that segment's start: against the playhead's place in the playlist's window, the time until the break.
 *
 * <p>Read as the start of a break: #EXT-X-CUE-OUT (not -CONT), #EXT-X-DATERANGE with SCTE35-OUT (its START-DATE where
 * the playlist has programme date-times; SCTE35-CMD's section read), #EXT-OATCLS-SCTE35, #EXT-X-SCTE35 (CUE-OUT=YES, or
 * its CUE read), and #EXT-X-SPLICEPOINT-SCTE35 (its section read: these mark the way in as well as the way out). Read as
 * the programme back: #EXT-X-CUE-IN, SCTE35-IN, CUE-IN=YES, and sections saying so. A packager that writes a cue after its segment's #EXTINF
 * (rare) puts it a segment late.
 */
public final class HlsCues {
    private HlsCues() {}

    /** A cue's kind: a break starting, the programme back. */
    public static final int OUT = Scte35.OUT, IN = Scte35.IN;
    /** Not known (Media3's C.TIME_UNSET). */
    public static final long UNSET = Scte35.UNSET;

    /** One cue in the playlist. */
    public static final class Cue {
        public final int kind;
        /** The tag (or tags, for one segment) it came from, for the log. */
        public final String tag;
        /** The same cue in every refresh of the playlist: its segment's number, or the date range's ID. */
        public final String id;
        /** The break's start against the playhead (µs): ahead above 0, behind it at or below. */
        public final long untilUs;

        Cue(int kind, String tag, String id, long untilUs) {
            this.kind = kind;
            this.tag = tag;
            this.id = id;
            this.untilUs = untilUs;
        }

        /** Ahead of the playhead (a cue behind it is history). */
        public boolean ahead() {
            return untilUs > 0;
        }

        @Override public String toString() {
            return Scte35.words(kind) + " from " + tag + " [" + id + "], " + String.format(java.util.Locale.UK, "%.1f", untilUs / 1e6)
                    + " s " + (untilUs > 0 ? "ahead" : "behind the playhead");
        }
    }

    /**
     * The cues in a media playlist: tags its tag lines in order (HlsMediaPlaylist.tags); startsUs and durationsUs each
     * segment's start in the playlist (relativeStartTimeUs) and length; mediaSequence the first segment's number;
     * pdtStartUs the first segment's programme date-time (µs since 1970; UNSET without one); positionUs the playhead in
     * the playlist's window (Player.getCurrentPosition). One cue per segment and kind (the first tag's, the others named).
     */
    public static List<Cue> find(List<String> tags, long[] startsUs, long[] durationsUs, long mediaSequence, long pdtStartUs,
                                 long positionUs) {
        List<Cue> out = new ArrayList<>();
        if (tags == null || startsUs == null || durationsUs == null) return out;
        int n = Math.min(startsUs.length, durationsUs.length);
        int seg = 0;
        for (String line : tags) {
            if (line == null) continue;
            if (line.startsWith("#EXTINF")) {
                seg++;
                continue;
            }
            if (line.startsWith("#EXT-X-SKIP")) {
                seg += skipped(line);
                continue;
            }
            int kind = kind(line);
            if (kind == 0) continue;
            long startUs;
            String rangeId = null;
            if (line.startsWith("#EXT-X-DATERANGE")) {
                rangeId = attr(line, "ID");
                long date = dateUs(attr(line, "START-DATE"));
                startUs = date != UNSET && pdtStartUs != UNSET ? date - pdtStartUs : startOf(seg, startsUs, durationsUs, n);
            } else {
                startUs = startOf(seg, startsUs, durationsUs, n);
            }
            if (startUs == UNSET) continue;
            String id = rangeId != null && !rangeId.isEmpty() ? "range " + rangeId + (kind == OUT ? " out" : " in")
                    : "segment " + (mediaSequence + seg) + (kind == OUT ? " out" : " in");
            String name = name(line);
            Cue same = null;
            for (Cue c : out) if (c.id.equals(id)) same = c;
            if (same != null) {
                if (!same.tag.contains(name)) out.set(out.indexOf(same), new Cue(same.kind, same.tag + " + " + name, same.id, same.untilUs));
                continue;
            }
            out.add(new Cue(kind, name, id, startUs - positionUs));
        }
        return out;
    }

    /** The start of segment i in the playlist; one past the last is the last one's end; UNSET where there is none. */
    private static long startOf(int i, long[] startsUs, long[] durationsUs, int n) {
        if (i < n) return startsUs[i];
        if (i == n && n > 0) return startsUs[n - 1] + durationsUs[n - 1];
        return UNSET;
    }

    /** What a tag line says: OUT, IN, or 0 for nothing about a break. */
    static int kind(String line) {
        if (line.startsWith("#EXT-X-CUE-OUT-CONT")) return 0;
        if (line.equals("#EXT-X-CUE-OUT") || line.startsWith("#EXT-X-CUE-OUT:")) return OUT;
        if (line.equals("#EXT-X-CUE-IN") || line.startsWith("#EXT-X-CUE-IN:")) return IN;
        if (line.startsWith("#EXT-X-DATERANGE:")) {
            if (attr(line, "SCTE35-OUT") != null) return OUT;
            if (attr(line, "SCTE35-IN") != null) return IN;
            // another command (a time_signal): its section read
            String cmd = attr(line, "SCTE35-CMD");
            return cmd == null ? 0 : section(Scte35.kind(Scte35.hex(cmd)));
        }
        if (line.startsWith("#EXT-OATCLS-SCTE35:")) {
            // with its CUE-OUT as a rule: an out unless its section says the programme is back
            return Scte35.kind(Scte35.base64(line.substring("#EXT-OATCLS-SCTE35:".length()))) == IN ? IN : OUT;
        }
        if (line.startsWith("#EXT-X-SCTE35:")) {
            String out = attr(line, "CUE-OUT"), in = attr(line, "CUE-IN");
            if (out != null) return "YES".equalsIgnoreCase(Scte35.unquote(out)) ? OUT : 0;
            if (in != null) return "YES".equalsIgnoreCase(Scte35.unquote(in)) ? IN : 0;
            return section(Scte35.kind(Scte35.base64(attr(line, "CUE"))));
        }
        if (line.startsWith("#EXT-X-SPLICEPOINT-SCTE35:")) {
            String v = line.substring("#EXT-X-SPLICEPOINT-SCTE35:".length());
            String cue = attr(line, "CUE");
            return section(Scte35.kind(Scte35.base64(cue != null ? cue : v)));
        }
        return 0;
    }

    private static int section(int k) {
        return k == Scte35.OUT ? OUT : k == Scte35.IN ? IN : 0;
    }

    /** The tag's name (no attributes), for the log. */
    static String name(String line) {
        int c = line.indexOf(':');
        String n = (c < 0 ? line : line.substring(0, c)).substring(1);
        if (n.equals("EXT-X-DATERANGE")) {
            n += attr(line, "SCTE35-OUT") != null ? " SCTE35-OUT" : attr(line, "SCTE35-IN") != null ? " SCTE35-IN" : " SCTE35-CMD";
        }
        return n;
    }

    /** #EXT-X-SKIP's SKIPPED-SEGMENTS (0 when it can't be read). */
    static int skipped(String line) {
        String v = attr(line, "SKIPPED-SEGMENTS");
        try {
            return v == null ? 0 : Math.max(0, Integer.parseInt(v.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** An attribute's value in a tag's attribute list (quotes kept), or null when it isn't there. */
    static String attr(String line, String key) {
        int c = line.indexOf(':');
        if (c < 0) return null;
        int i = c + 1, len = line.length();
        while (i < len) {
            int eq = line.indexOf('=', i);
            if (eq < 0) return null;
            String k = line.substring(i, eq).trim();
            int j = eq + 1;
            if (j < len && line.charAt(j) == '"') {
                int close = line.indexOf('"', j + 1);
                j = close < 0 ? len : close + 1;
            }
            int comma = line.indexOf(',', j);
            int end = comma < 0 ? len : comma;
            if (k.equalsIgnoreCase(key)) return line.substring(eq + 1, end);
            i = end + 1;
        }
        return null;
    }

    /** A date range's START-DATE (ISO 8601) in µs since 1970, or UNSET. */
    static long dateUs(String v) {
        if (v == null) return UNSET;
        String t = Scte35.unquote(v);
        try {
            Instant at = OffsetDateTime.parse(t).toInstant();
            return at.getEpochSecond() * 1_000_000L + at.getNano() / 1000;
        } catch (DateTimeParseException e) {
            try {
                Instant at = Instant.parse(t);
                return at.getEpochSecond() * 1_000_000L + at.getNano() / 1000;
            } catch (DateTimeParseException e2) {
                return UNSET;
            }
        }
    }
}
