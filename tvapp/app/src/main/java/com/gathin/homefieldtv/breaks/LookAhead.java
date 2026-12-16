package com.gathin.homefieldtv.breaks;

import com.gathin.homefieldtv.sports.Game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure: the break intros' look-ahead (BreakIntros, AheadWatch). On a channel with a match around now its live HLS plays
 * further behind the live edge (MOST_MS at most, two segments clear of the window's start: AheadSource), so the segments
 * the player has already loaded run ahead of the picture: their keyframes and sound are read (AheadReader) and proved
 * (AheadProof) before they reach the screen, and an intro can end as the break starts. Here: how far behind to play,
 * from the playlist's window; where each segment falls on the player's clock (its period's time, ms); when an intro
 * starts for a break seen ahead; how much later the scoreboard must be to stay with the picture; and a "break" seen to
 * end too soon to be one.
 */
public final class LookAhead {
    private LookAhead() {}

    /** Played at most this far behind the live edge. */
    public static final long MOST_MS = 25_000L;
    /** The picture read at least this far ahead of the screen, or no look-ahead on the channel. */
    public static final long LEAST_MS = 14_000L;
    /** The playhead kept this many segments clear of the window's start. */
    public static final int CLEAR_SEGMENTS = 2;
    /** A game kicking off within this of now, or this long after its kick-off, makes the channel's look-ahead worth it. */
    public static final long BEFORE_MS = 3 * 3_600_000L, AFTER_MS = 3 * 3_600_000L + 15 * 60_000L;
    /** A break seen ahead whose programme is back within this long was no ad break (a graphic, a replay, an ident). */
    public static final long SHORT_MS = 30_000L;
    /** The picture's start measured this far from the plan: the scoreboard goes by what was measured. */
    public static final long CHECK_MS = 1_000L;

    /** How a channel's stream plays: the look-ahead on or not, where it starts, what it adds, in words for the log. */
    public static final class Choice {
        /** On: the picture is read far enough ahead. */
        public final boolean on;
        /** Where to start in the window (ms, a segment's start), -1 to start where the player would anyway. */
        public final long seekMs;
        /** How much later than without the look-ahead the picture plays (ms): the scoreboard waits as much more. */
        public final long extraMs;
        /** How far behind the live edge it plays; how far ahead of the screen its segments are read, at the least. */
        public final long behindMs, aheadMs;
        public final String words;

        Choice(boolean on, long seekMs, long extraMs, long behindMs, long aheadMs, String words) {
            this.on = on;
            this.seekMs = seekMs;
            this.extraMs = extraMs;
            this.behindMs = behindMs;
            this.aheadMs = aheadMs;
            this.words = words;
        }
    }

    /** No look-ahead, and why. */
    public static Choice off(String words) {
        return new Choice(false, -1, 0, 0, 0, words);
    }

    /**
     * Pure: how a live stream plays for the look-ahead, from its window as the player has it first: the window's length
     * and its segments' target length (ms), its segments' starts in it, where the player would start (its default
     * position) and its buffer's least and most (ms). The playhead MOST_MS behind the live edge at most, two segments clear
     * of the window's start and a segment inside the buffer's most, at a segment's start (the picture starts on a
     * keyframe, as the player's own start does); never nearer the edge than the player would start. On only when that
     * reads LEAST_MS ahead: a segment is read once it is in the playlist, so a segment's length less than the playhead's
     * distance behind; and a player whose buffer reaches its most stops loading until it is down to its least.
     */
    public static Choice choose(long windowMs, long targetMs, long[] startsMs, long defaultMs, long bufferLeastMs,
            long bufferMostMs) {
        if (windowMs <= 0 || targetMs <= 0 || startsMs == null || startsMs.length == 0 || defaultMs < 0 || defaultMs > windowMs) {
            return new Choice(false, -1, 0, 0, 0, "the stream's window can't be read: no look-ahead");
        }
        long usual = windowMs - defaultMs;
        long byWindow = Math.min(MOST_MS, windowMs - CLEAR_SEGMENTS * targetMs), byBuffer = bufferMostMs - targetMs;
        long want = Math.min(byWindow, byBuffer);
        long seek = -1;
        if (want > usual) {
            long p = earliest(windowMs, want, startsMs);
            if (p >= 0 && p < defaultMs) seek = p;
        }
        long behind = seek >= 0 ? windowMs - seek : usual;
        boolean full = behind >= bufferMostMs;
        long ahead = (full ? bufferLeastMs : behind) - targetMs;
        if (ahead < LEAST_MS) {
            String why = full || byBuffer < byWindow
                    ? "the buffer (" + secs(bufferLeastMs) + " to " + secs(bufferMostMs) + " s) gives"
                    : "the window (" + secs(windowMs) + " s of " + secs(targetMs) + " s segments) gives";
            return new Choice(false, -1, 0, usual, Math.max(0, ahead), why + " " + secs(Math.max(0, ahead))
                    + " s ahead of the picture at most: under " + LEAST_MS / 1000 + " s, no look-ahead");
        }
        long extra = seek >= 0 ? defaultMs - seek : 0;
        String w = seek >= 0
                ? "playing " + secs(behind) + " s behind the live edge (" + secs(usual) + " s without the look-ahead)"
                : "playing " + secs(behind) + " s behind the live edge, as the player would anyway";
        return new Choice(true, seek, extra, behind, ahead, w + ", the picture read at least " + secs(ahead) + " s ahead");
    }

    /** Pure: the earliest segment start no further than behindMs behind the window's end (ms); -1 for none. */
    public static long earliest(long windowMs, long behindMs, long[] startsMs) {
        long p = -1;
        if (startsMs != null) for (long s : startsMs) if (s >= windowMs - behindMs && (p < 0 || s < p)) p = s;
        return p;
    }

    /**
     * Pure: when an intro len long starts for a break reaching the screen at breakAt (wall clock, ms), told at now: so it
     * ends as the break starts, lead before its own start (the sound's dip); -1 when that is too late (less warning than
     * len + lead + spare): the picture's own watch takes that break, as before.
     */
    public static long introAt(long breakAt, long now, long len, long lead, long spare) {
        return breakAt - now >= len + lead + spare ? breakAt - len - lead : -1;
    }

    /**
     * Pure: how much later the picture plays than the player would have played it (ms), as its first frame shows: where
     * the player would have started (usualAt) and where its picture started (startedAt), both on its clock; the plan's
     * figure (planned) unless what was measured is more than CHECK_MS from it.
     */
    public static long started(long usualAt, long startedAt, long planned) {
        long measured = Math.max(0, usualAt - startedAt);
        return Math.abs(measured - planned) <= CHECK_MS ? planned : measured;
    }

    /** Pure: when a moment at display (the player's clock, ms) reaches the screen, the playhead at playhead now. */
    public static long wallAt(long display, long playhead, long now) {
        return now + display - playhead;
    }

    /** Pure: whether a break seen ahead from breakAt, the programme back at backAt (the player's clock), was too short. */
    public static boolean tooShort(long breakAt, long backAt) {
        return breakAt >= 0 && backAt >= breakAt && backAt - breakAt <= SHORT_MS;
    }

    /** Pure: a segment's key as the playlist names it and as it is loaded: its address, and where in it for a byte range. */
    public static String key(String uri, long offset, long length) {
        return offset > 0 || length >= 0 ? uri + "#" + offset : uri;
    }

    /** Pure: whether a game kicking off at kickoff makes the look-ahead worth it at now (its build-up to its full time). */
    public static boolean gameNear(long kickoff, long now) {
        return kickoff > 0 && now >= kickoff - BEFORE_MS && now <= kickoff + AFTER_MS;
    }

    /** Pure: today's games a channel may be showing around now (gameNear), for finding the channel's own. */
    public static List<Game> near(List<Game> games, long now) {
        List<Game> out = new ArrayList<>();
        if (games == null) return out;
        for (Game g : games) if (g != null && g.id != null && (g.state == Game.LIVE || gameNear(g.kickoff, now))) out.add(g);
        return out;
    }

    /** Where the stream's segments fall on the player's clock (ms), and how long each is: the last KEEP of them, by key. */
    public static final class Segments {
        static final int KEEP = 96;
        private final LinkedHashMap<String, long[]> starts = new LinkedHashMap<String, long[]>(128, 0.75f, false) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, long[]> e) {
                return size() > KEEP;
            }
        };

        /** A segment of the playlist starting at startMs on the player's clock, lengthMs long. */
        public void put(String key, long startMs, long lengthMs) {
            if (key != null) starts.put(key, new long[]{startMs, lengthMs});
        }

        /** Where a segment starts on the player's clock; Long.MIN_VALUE for one not in the playlists seen. */
        public long at(String key) {
            long[] s = key == null ? null : starts.get(key);
            return s == null ? Long.MIN_VALUE : s[0];
        }

        /** A segment's length (ms); -1 for one not in the playlists seen. */
        public long length(String key) {
            long[] s = key == null ? null : starts.get(key);
            return s == null ? -1 : s[1];
        }

        public int size() {
            return starts.size();
        }

        public void clear() {
            starts.clear();
        }
    }

    static String secs(long ms) {
        return String.format(Locale.UK, "%.1f", ms / 1000.0);
    }
}
