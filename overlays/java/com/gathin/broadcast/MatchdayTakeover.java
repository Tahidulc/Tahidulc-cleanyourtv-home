package com.gathin.broadcast;

/**
 * When Home's big picture gives way to the Matchday panel (the family: "Build The Cover with Matchday when my teams
 * play"): one of the clubs the family follows is playing, is about to, or has just finished. From BEFORE_MS before
 * kick-off (time to find the channel), through the game, to AFTER_MS after full time (the final score still on show);
 * otherwise The Cover as it is. Pure, shared by the TV app and the phone, for the tests.
 */
public final class MatchdayTakeover {
    private MatchdayTakeover() { }

    /** A game not yet started, being played (half time and breaks included), or over. */
    public static final int BEFORE = 0, LIVE = 1, ENDED = 2;
    /** The panel comes this long before kick-off. */
    public static final long BEFORE_MS = 60 * 60_000L;
    /** And stays this long after full time. */
    public static final long AFTER_MS = 15 * 60_000L;
    /** A game's length when its end was not told (two halves, the break, added time): its end is reckoned from kick-off. */
    public static final long USUAL_MS = 115 * 60_000L;

    /**
     * Whether one game of the family's takes the picture now. kickOff and endedAt are wall-clock ms; endedAt 0 when the
     * feed gave no end (reckoned USUAL_MS after kick-off).
     */
    public static boolean on(int state, long kickOff, long endedAt, long now) {
        if (state == LIVE) return true;
        if (state == BEFORE) return kickOff > 0 && now >= kickOff - BEFORE_MS && now < kickOff + USUAL_MS;
        if (state == ENDED) {
            long end = endedAt > 0 ? endedAt : kickOff > 0 ? kickOff + USUAL_MS : 0;
            return end > 0 && now >= end && now < end + AFTER_MS;
        }
        return false;
    }

    /**
     * Which of the family's games takes the picture, the games given in the family's own order (the clubs as they follow
     * them): one being played first (the first of them in that order), else the next to kick off, else the one that
     * ended last. -1: none, The Cover stays.
     */
    public static int pick(int[] state, long[] kickOff, long[] endedAt, long now) {
        int n = state == null ? 0 : Math.min(state.length, Math.min(kickOff.length, endedAt.length));
        for (int i = 0; i < n; i++) if (state[i] == LIVE) return i;
        int best = -1;
        for (int i = 0; i < n; i++) {
            if (state[i] != BEFORE || !on(BEFORE, kickOff[i], 0, now)) continue;
            if (best < 0 || kickOff[i] < kickOff[best]) best = i;
        }
        if (best >= 0) return best;
        long last = 0;
        for (int i = 0; i < n; i++) {
            if (state[i] != ENDED || !on(ENDED, kickOff[i], endedAt[i], now)) continue;
            long end = endedAt[i] > 0 ? endedAt[i] : kickOff[i] + USUAL_MS;
            if (best < 0 || end > last) {
                best = i;
                last = end;
            }
        }
        return best;
    }

    /** Minutes to kick-off for the panel's count ("in 43 min"), rounded up; 0 once it should have started. */
    public static int minutesTo(long kickOff, long now) {
        long d = kickOff - now;
        return d <= 0 ? 0 : (int) ((d + 59_999L) / 60_000L);
    }
}
