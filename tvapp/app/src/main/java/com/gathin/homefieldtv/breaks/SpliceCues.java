package com.gathin.homefieldtv.breaks;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.extractor.metadata.scte35.SpliceInsertCommand;

/**
 * Pure: an MPEG-TS stream's ad-break cue as Media3 read it from the stream's SCTE-35 track (a SpliceInsertCommand, through
 * Player.Listener.onMetadata as the playhead reaches it) for the break intros (BreakIntros). A splice_insert with its
 * out_of_network_indicator set is a break, one without it the programme back: at its splice time (the programme's, else
 * the first component's) or at once (splice_immediate_flag, or a time that can't be read). A cancel takes back the cue
 * with the same splice_event_id. (Media3 reads SCTE-35 only from a plain MPEG-TS stream: an HLS stream's segments have
 * theirs ignored, and its cues are its playlist's: HlsCues.)
 */
@OptIn(markerClass = UnstableApi.class)
public final class SpliceCues {
    private SpliceCues() {}

    /** What a splice_insert says. */
    public static final class Read {
        /** Scte35.OUT (a break), Scte35.IN (the programme back) or Scte35.CANCELLED. */
        public final int kind;
        /** The same cue each time it comes (a channel sends it more than once): its splice_event_id. */
        public final String id;
        /** From the playhead to the splice (µs; 0: now). */
        public final long untilUs;
        /** Its splice time was read (else it is now: immediate, or a time that couldn't be read). */
        public final boolean timed;

        Read(int kind, String id, long untilUs, boolean timed) {
            this.kind = kind;
            this.id = id;
            this.untilUs = untilUs;
            this.timed = timed;
        }
    }

    /**
     * s, which came at presentationTimeUs (Metadata.presentationTimeUs: the period's time), the playhead at positionUs (the
     * period's time too; Scte35.UNSET when not known).
     */
    public static Read of(SpliceInsertCommand s, long presentationTimeUs, long positionUs) {
        String id = "splice " + s.spliceEventId;
        if (s.spliceEventCancelIndicator) return new Read(Scte35.CANCELLED, id, 0, false);
        int kind = s.outOfNetworkIndicator ? Scte35.OUT : Scte35.IN;
        if (s.spliceImmediateFlag) return new Read(kind, id, 0, false);
        long at = s.programSpliceFlag ? s.programSplicePlaybackPositionUs
                : s.componentSpliceList.isEmpty() ? Scte35.UNSET : s.componentSpliceList.get(0).componentSplicePlaybackPositionUs;
        long lead = Scte35.leadUs(at, presentationTimeUs);
        if (lead == Scte35.UNSET) return new Read(kind, id, 0, false);
        return new Read(kind, id, Scte35.untilUs(lead, positionUs, presentationTimeUs), true);
    }
}
