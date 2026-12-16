package com.gathin.homefieldtv.breaks;

/**
 * Pure: at most one intro an ad break, and at least four minutes between intros (BreakIntros). A break is the run of
 * signals from its first (a cue, the channel's logo gone, a black and silent picture) while the programme isn't back:
 * a later signal within JOIN_MS of the last, with no sign of the programme since (its logo back, a cue in), is the same
 * break, and has had its chance. All times are the wall clock's (ms) at the picture's moment.
 */
public final class BreakGate {
    /** At least this between two intros. */
    public static final long GAP_MS = 4 * 60_000L;
    /** A signal this soon after the last, the programme not back since, is the same break. */
    public static final long JOIN_MS = 3 * 60_000L;

    /** What a signal is to the gate. */
    public static final int PLAY = 0, SAME_BREAK = 1, TOO_SOON = 2;

    private long breakAt = -1, lastSignal = -1, lastIntro = -1;
    private boolean back;

    /** A break signalled at the picture's moment at: PLAY (a new break, its intro due), SAME_BREAK or TOO_SOON. */
    public int signal(long at) {
        if (same(at)) {
            lastSignal = Math.max(lastSignal, at);
            return SAME_BREAK;
        }
        breakAt = at;
        lastSignal = at;
        back = false;
        return lastIntro >= 0 && at - lastIntro < GAP_MS ? TOO_SOON : PLAY;
    }

    /** Whether a break signalled at would be a new one with its intro due (signal() without keeping it). */
    public int peek(long at) {
        if (same(at)) return SAME_BREAK;
        return lastIntro >= 0 && at - lastIntro < GAP_MS ? TOO_SOON : PLAY;
    }

    /** A signal at belongs to the break open: within JOIN_MS of its last signal (either side), the programme not back. */
    private boolean same(long at) {
        return breakAt >= 0 && !back && at - lastSignal <= JOIN_MS && at >= breakAt - JOIN_MS;
    }

    /** The programme is back (its logo again, a cue in): the next signal is a new break. */
    public void back() {
        if (breakAt >= 0) back = true;
    }

    /** An intro played at (the four minutes count from it). */
    public void played(long at) {
        lastIntro = at;
    }

    /** When the last intro played (-1: none yet). */
    public long lastIntro() {
        return lastIntro;
    }

    /** Whether a break is open: signalled, the programme not back. */
    public boolean inBreak() {
        return breakAt >= 0 && !back;
    }

    /** Another channel: its breaks aren't this one's (the gap between intros stays). */
    public void reset() {
        breakAt = lastSignal = -1;
        back = false;
    }

    /** A gate's answer in words, for the log. */
    public static String words(int answer) {
        switch (answer) {
            case PLAY: return "a new break: its intro";
            case SAME_BREAK: return "the same break (it has had its chance)";
            case TOO_SOON: return "under four minutes since the last intro";
            default: return "?";
        }
    }
}
