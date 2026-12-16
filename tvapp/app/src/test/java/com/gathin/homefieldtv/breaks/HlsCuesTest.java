package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/** The break intros' cues in a live HLS playlist: each cue's segment, and the time from the playhead to it. */
public class HlsCuesTest {
    private static final long S = 1_000_000L;

    /** Six six-second segments, from 0 s in the playlist. */
    private static final long[] STARTS = {0, 6 * S, 12 * S, 18 * S, 24 * S, 30 * S};
    private static final long[] LENGTHS = {6 * S, 6 * S, 6 * S, 6 * S, 6 * S, 6 * S};

    /** The tags as Media3 keeps them (HlsMediaPlaylist.tags): every #EXT line in order, #EXTINF included. */
    private static List<String> tags(String... lines) {
        return Arrays.asList(lines);
    }

    private static List<HlsCues.Cue> find(List<String> tags, long positionUs) {
        return HlsCues.find(tags, STARTS, LENGTHS, 100, HlsCues.UNSET, positionUs);
    }

    @Test public void aCueOutIsTheStartOfItsSegmentAheadOfThePlayhead() {
        List<HlsCues.Cue> cues = find(tags("#EXT-X-VERSION:3", "#EXT-X-TARGETDURATION:6", "#EXT-X-MEDIA-SEQUENCE:100",
                "#EXTINF:6.000,", "#EXTINF:6.000,", "#EXTINF:6.000,", "#EXT-X-CUE-OUT:DURATION=120", "#EXTINF:6.000,",
                "#EXTINF:6.000,", "#EXTINF:6.000,"), 9 * S);
        assertEquals(1, cues.size());
        HlsCues.Cue c = cues.get(0);
        assertEquals(HlsCues.OUT, c.kind);
        // the fourth segment (number 103) starts at 18 s; the playhead is at 9 s
        assertEquals(9 * S, c.untilUs);
        assertTrue(c.ahead());
        assertEquals("segment 103 out", c.id);
        assertEquals("EXT-X-CUE-OUT", c.tag);
    }

    @Test public void aCueBehindThePlayheadIsHistory() {
        List<HlsCues.Cue> cues = find(tags("#EXTINF:6,", "#EXT-X-CUE-OUT:120", "#EXTINF:6,", "#EXTINF:6,", "#EXTINF:6,"), 20 * S);
        assertEquals(1, cues.size());
        assertEquals(-14 * S, cues.get(0).untilUs);
        assertFalse(cues.get(0).ahead());
        // a cue exactly at the playhead has gone by too
        assertFalse(find(tags("#EXTINF:6,", "#EXT-X-CUE-OUT", "#EXTINF:6,"), 6 * S).get(0).ahead());
    }

    @Test public void cueOutContIsNotABreakStarting() {
        assertTrue(find(tags("#EXTINF:6,", "#EXT-X-CUE-OUT-CONT:ElapsedTime=12,Duration=120", "#EXTINF:6,",
                "#EXT-X-CUE-OUT-CONT:18/120", "#EXTINF:6,"), 0).isEmpty());
        assertEquals(0, HlsCues.kind("#EXT-X-CUE-OUT-CONT:ElapsedTime=12,Duration=120"));
    }

    @Test public void cueInIsTheProgrammeBack() {
        List<HlsCues.Cue> cues = find(tags("#EXTINF:6,", "#EXT-X-CUE-OUT:12", "#EXTINF:6,", "#EXTINF:6,", "#EXT-X-CUE-IN",
                "#EXTINF:6,"), 0);
        assertEquals(2, cues.size());
        assertEquals(HlsCues.OUT, cues.get(0).kind);
        assertEquals(6 * S, cues.get(0).untilUs);
        assertEquals(HlsCues.IN, cues.get(1).kind);
        assertEquals(18 * S, cues.get(1).untilUs);
        assertEquals("segment 103 in", cues.get(1).id);
    }

    @Test public void aDateRangeIsPlacedByItsStartDateWhereThePlaylistHasDates() {
        long pdt = Instant.parse("2026-12-16T15:00:00Z").toEpochMilli() * 1000L;
        List<String> t = tags("#EXT-X-PROGRAM-DATE-TIME:2026-12-16T15:00:00.000Z", "#EXTINF:6,", "#EXTINF:6,",
                "#EXT-X-DATERANGE:ID=\"splice-6FFFFFF0\",START-DATE=\"2026-12-16T15:00:20.000Z\",PLANNED-DURATION=60.0,"
                        + "SCTE35-OUT=0xFC302000000000000000FFF00F05000000017FEFFE0001",
                "#EXTINF:6,", "#EXTINF:6,");
        List<HlsCues.Cue> cues = HlsCues.find(t, STARTS, LENGTHS, 100, pdt, 5 * S);
        assertEquals(1, cues.size());
        assertEquals(HlsCues.OUT, cues.get(0).kind);
        // 20 s into the playlist, not the start of the segment the tag sits by (12 s)
        assertEquals(15 * S, cues.get(0).untilUs);
        assertEquals("range \"splice-6FFFFFF0\" out", cues.get(0).id);
        assertEquals("EXT-X-DATERANGE SCTE35-OUT", cues.get(0).tag);
        // with no dates in the playlist: the segment it sits by
        assertEquals(7 * S, HlsCues.find(t, STARTS, LENGTHS, 100, HlsCues.UNSET, 5 * S).get(0).untilUs);
    }

    @Test public void aDateRangeInOrWithNoScte35() {
        assertEquals(HlsCues.IN, HlsCues.kind("#EXT-X-DATERANGE:ID=\"x\",START-DATE=\"2026-12-16T15:00:20Z\",SCTE35-IN=0xFC30"));
        assertEquals(0, HlsCues.kind("#EXT-X-DATERANGE:ID=\"ad\",CLASS=\"com.example.ad\",START-DATE=\"2026-12-16T15:00:20Z\""));
        // its other command read from its section: a time_signal starting a placement opportunity, and ending one
        assertEquals(HlsCues.OUT, HlsCues.kind("#EXT-X-DATERANGE:ID=\"ts\",START-DATE=\"2026-12-16T15:00:20Z\",SCTE35-CMD=0x"
                + hex(Scte35Test.timeSignal(0x34))));
        assertEquals(HlsCues.IN, HlsCues.kind("#EXT-X-DATERANGE:ID=\"ts\",START-DATE=\"2026-12-16T15:00:20Z\",SCTE35-CMD=0x"
                + hex(Scte35Test.timeSignal(0x35))));
    }

    @Test public void theScte35TagsAreRead() {
        String out = Base64.getEncoder().encodeToString(Scte35Test.spliceInsert(7, true, false));
        String in = Base64.getEncoder().encodeToString(Scte35Test.spliceInsert(7, false, false));
        assertEquals(HlsCues.OUT, HlsCues.kind("#EXT-OATCLS-SCTE35:" + out));
        assertEquals(HlsCues.IN, HlsCues.kind("#EXT-OATCLS-SCTE35:" + in));
        assertEquals(HlsCues.OUT, HlsCues.kind("#EXT-X-SCTE35:CUE=\"" + out + "\",CUE-OUT=YES"));
        assertEquals(HlsCues.IN, HlsCues.kind("#EXT-X-SCTE35:CUE=\"" + in + "\",CUE-IN=YES"));
        assertEquals(HlsCues.OUT, HlsCues.kind("#EXT-X-SCTE35:CUE=\"" + out + "\""));
        assertEquals(HlsCues.IN, HlsCues.kind("#EXT-X-SPLICEPOINT-SCTE35:" + in));
        assertEquals(HlsCues.OUT, HlsCues.kind("#EXT-X-SPLICEPOINT-SCTE35:" + out));
        // a section that can't be read is no cue
        assertEquals(0, HlsCues.kind("#EXT-X-SPLICEPOINT-SCTE35:not a section"));
        assertEquals(0, HlsCues.kind("#EXTINF:6,"));
        assertEquals(0, HlsCues.kind("#EXT-X-DISCONTINUITY"));
    }

    @Test public void tagsForOneSegmentAreOneCue() {
        String out = Base64.getEncoder().encodeToString(Scte35Test.spliceInsert(7, true, false));
        List<HlsCues.Cue> cues = find(tags("#EXTINF:6,", "#EXT-OATCLS-SCTE35:" + out, "#EXT-X-CUE-OUT:30", "#EXTINF:6,"), 0);
        assertEquals(1, cues.size());
        assertEquals("EXT-OATCLS-SCTE35 + EXT-X-CUE-OUT", cues.get(0).tag);
        assertEquals(6 * S, cues.get(0).untilUs);
    }

    @Test public void aDeltaUpdatesSkippedSegmentsAreCounted() {
        // EXT-X-SKIP stands for the first four segments: the cue is before the sixth
        List<HlsCues.Cue> cues = find(tags("#EXT-X-SKIP:SKIPPED-SEGMENTS=4", "#EXTINF:6,", "#EXT-X-CUE-OUT:60", "#EXTINF:6,"), 2 * S);
        assertEquals(1, cues.size());
        assertEquals(28 * S, cues.get(0).untilUs);
        assertEquals("segment 105 out", cues.get(0).id);
    }

    @Test public void aCueAfterTheLastSegmentIsAtItsEnd() {
        List<HlsCues.Cue> cues = find(tags("#EXTINF:6,", "#EXTINF:6,", "#EXTINF:6,", "#EXTINF:6,", "#EXTINF:6,", "#EXTINF:6,",
                "#EXT-X-CUE-OUT:60"), 30 * S);
        assertEquals(1, cues.size());
        assertEquals(6 * S, cues.get(0).untilUs);
        // beyond that, nothing to place it by
        assertTrue(find(tags("#EXT-X-SKIP:SKIPPED-SEGMENTS=9", "#EXT-X-CUE-OUT:60"), 0).isEmpty());
    }

    @Test public void attributesAreReadWithQuotesAndCommas() {
        String line = "#EXT-X-DATERANGE:ID=\"a,b\",START-DATE=\"2026-12-16T15:00:20.500+00:00\",SCTE35-OUT=0xFC";
        assertEquals("\"a,b\"", HlsCues.attr(line, "ID"));
        assertEquals("0xFC", HlsCues.attr(line, "SCTE35-OUT"));
        assertEquals(null, HlsCues.attr(line, "SCTE35-IN"));
        assertEquals(Instant.parse("2026-12-16T15:00:20.500Z").toEpochMilli() * 1000L, HlsCues.dateUs(HlsCues.attr(line, "START-DATE")));
        assertEquals(HlsCues.UNSET, HlsCues.dateUs("\"yesterday\""));
        assertEquals(3, HlsCues.skipped("#EXT-X-SKIP:SKIPPED-SEGMENTS=3,RECENTLY-REMOVED-DATERANGES=\"x\""));
    }

    @Test public void nothingToReadIsNoCue() {
        assertTrue(HlsCues.find(null, STARTS, LENGTHS, 0, HlsCues.UNSET, 0).isEmpty());
        assertTrue(find(tags(), 0).isEmpty());
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02X", x & 0xFF));
        return s.toString();
    }
}
