package com.gathin.homefieldtv;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.hls.HlsManifest;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.exoplayer.source.ForwardingTimeline;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.WrappingMediaSource;

import com.gathin.homefieldtv.breaks.LookAhead;
import com.gathin.homefieldtv.sports.InStep;

/**
 * The break intros' look-ahead (AheadWatch): a live HLS stream started further behind its live edge, decided once, from
 * its window as the player first has it (LookAhead.choose), before anything of it is loaded: the player's own start
 * (its window's default position) moved back to a segment's start, so nothing is loaded twice and the picture never
 * jumps. Later windows keep it as far behind (the player goes back there after a stall too), and the player's own target
 * behind the edge moves back as much, so its live speed control, where the stream has one, holds the picture there
 * rather than catching up. The scoreboard waits as much longer (InStep.ahead). Nothing is changed when the plan isn't on
 * as the window comes, nor when the window can't give LookAhead.LEAST_MS.
 */
@OptIn(markerClass = UnstableApi.class)
final class AheadSource extends WrappingMediaSource {
    /** What the main thread planned for the stream, and what it became (read there). */
    static final class Plan {
        /** Whether the channel shows a match around now: not known yet (a look under way), yes, no. */
        static final int UNKNOWN = 0, YES = 1, NO = 2;
        final String key;
        /** The live buffer's least and most (ms), as Settings have it. */
        final long leastMs, mostMs;
        volatile int state;
        /** The start as decided at the stream's first window (null until then). */
        volatile LookAhead.Choice choice;
        /** Where the player would have started (its period's time, ms): its picture's start is measured against it. */
        volatile long usualAt;
        /** Main thread: the choice written to the log; the start checked against the first frame. */
        boolean told, checked;

        Plan(String key, int state, long leastMs, long mostMs) {
            this.key = key;
            this.state = state;
            this.leastMs = leastMs;
            this.mostMs = mostMs;
        }

        /** On: started further behind (its choice made, and on). */
        boolean on() {
            LookAhead.Choice c = choice;
            return c != null && c.on;
        }
    }

    private final Plan plan;
    private final Timeline.Window window = new Timeline.Window();
    /** The playback thread's: decided yet; how far behind the edge it plays (-1: as the player would), and how much later. */
    private boolean decided;
    private long behindMs = -1, extraMs;

    AheadSource(MediaSource hls, Plan plan) {
        super(hls);
        this.plan = plan;
    }

    @Override protected void onChildSourceInfoRefreshed(@NonNull Timeline t) {
        refreshSourceInfo(look(t));
    }

    /** The playback thread: the start decided with the first live window, and kept in each window after. */
    private Timeline look(Timeline t) {
        if (t.getWindowCount() != 1) return t;
        t.getWindow(0, window);
        if (!window.isLive() || window.isPlaceholder) return t;
        HlsMediaPlaylist pl = window.manifest instanceof HlsManifest ? ((HlsManifest) window.manifest).mediaPlaylist : null;
        if (!decided) {
            decided = true;
            decide(pl);
        }
        if (behindMs < 0 || pl == null || window.defaultPositionUs == C.TIME_UNSET) return t;
        long at = LookAhead.earliest(window.durationUs / 1000L, behindMs, starts(pl));
        // never nearer the edge than the player would start
        if (at < 0 || at * 1000L >= window.defaultPositionUs) return t;
        MediaItem.LiveConfiguration lc = window.liveConfiguration;
        MediaItem.LiveConfiguration live = lc == null || lc.targetOffsetMs == C.TIME_UNSET ? null
                : lc.buildUpon().setTargetOffsetMs(lc.targetOffsetMs + extraMs).build();
        return new Behind(t, at * 1000L - window.defaultPositionUs, live);
    }

    private void decide(@Nullable HlsMediaPlaylist pl) {
        long inPeriod = window.positionInFirstPeriodUs / 1000L, usual = window.defaultPositionUs / 1000L;
        LookAhead.Choice c;
        if (plan.state != Plan.YES) {
            c = LookAhead.off("the channel's match wasn't known as its stream started: no look-ahead this time");
        } else if (pl == null || pl.hasEndTag || pl.segments.isEmpty() || window.defaultPositionUs == C.TIME_UNSET) {
            c = LookAhead.off("not a live HLS playlist: no look-ahead");
        } else {
            c = LookAhead.choose(window.durationUs / 1000L, pl.targetDurationUs / 1000L, starts(pl), usual, plan.leastMs,
                    plan.mostMs);
        }
        if (c.on && c.seekMs >= 0) {
            behindMs = c.behindMs;
            extraMs = c.extraMs;
        }
        plan.usualAt = inPeriod + usual;
        // the scoreboard and the hub wait as much more, from the picture's first frame
        InStep.ahead(plan.key, c.on ? c.extraMs : 0);
        plan.choice = c;
    }

    /** The playlist's segments' starts in its window (ms). */
    private static long[] starts(HlsMediaPlaylist pl) {
        long[] s = new long[pl.segments.size()];
        for (int i = 0; i < s.length; i++) s[i] = pl.segments.get(i).relativeStartTimeUs / 1000L;
        return s;
    }

    /** A window whose default position is moved back (and its live target as much), all else as the stream's. */
    private static final class Behind extends ForwardingTimeline {
        private final long shiftUs;
        @Nullable private final MediaItem.LiveConfiguration live;

        Behind(Timeline t, long shiftUs, @Nullable MediaItem.LiveConfiguration live) {
            super(t);
            this.shiftUs = shiftUs;
            this.live = live;
        }

        @NonNull @Override public Window getWindow(int i, @NonNull Window w, long defaultPositionProjectionUs) {
            super.getWindow(i, w, defaultPositionProjectionUs);
            if (w.defaultPositionUs != C.TIME_UNSET) w.defaultPositionUs = Math.max(0, w.defaultPositionUs + shiftUs);
            if (live != null) w.liveConfiguration = live;
            return w;
        }
    }
}
