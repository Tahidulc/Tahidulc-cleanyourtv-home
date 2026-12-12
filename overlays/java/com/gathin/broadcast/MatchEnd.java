package com.gathin.broadcast;

import java.util.Locale;

/**
 * Full time on the boards, the same on the TV and the phone: what each source's status says (play on, a break before
 * more play, over), how often the scores are read near the end of a game so the whistle is caught soon after it is
 * blown, and the safety net that stops a board's clock counting on when no source has said the game is over.
 *
 * <p>The board goes to FT by Whistle (the data's flip with the channel's delay put on it, so FT reaches the board as it
 * reaches the picture); this class only says what a status means and when to read it. A break before extra time or a
 * shootout is a break, never full time.
 *
 * <p>Pure: the tests drive it.
 */
public final class MatchEnd {
    private MatchEnd() {}

    /** What a status says: play on (or not known), a break before more play (half time, before extra time), over. */
    public static final int PLAYING = 0, BREAK = 1, OVER = 2;

    /**
     * Pure: what ESPN's status says: its type's name ("STATUS_FULL_TIME", "STATUS_FINAL_PEN", "STATUS_HALFTIME"...), its
     * state ("pre", "in", "post"), completed, and its short words ("FT", "90'+4'", "HT"). Over: state post, a final or
     * full-time name, completed, or "in" with full-time words; a shootout under way is play, never over; a break: half
     * time, the end of normal time before extra time, the end of extra time before a shootout.
     */
    public static int espn(String name, String state, boolean completed, String shortDetail) {
        String n = name == null ? "" : name.trim().toUpperCase(Locale.ROOT);
        String s = state == null ? "" : state.trim().toLowerCase(Locale.ROOT);
        if ("post".equals(s)) return OVER;
        if ("pre".equals(s)) return PLAYING;
        // A shootout under way: the board's own (its kicks), never full time until ESPN says it is final.
        if (n.contains("SHOOTOUT")) return PLAYING;
        if (n.contains("FULL_TIME") || n.startsWith("STATUS_FINAL") || n.equals("STATUS_END_OF_MATCH")
                || n.equals("STATUS_END_OF_GAME") || n.contains("ABANDONED")) return OVER;
        if (Whistle.atBreak(n)) return BREAK;
        if (completed) return OVER;
        int w = words(shortDetail);
        return w == OVER || w == BREAK ? w : PLAYING;
    }

    /**
     * Pure: what a status in words says: "FT", "Full time", "AET", "PEN", "FT-Pens", "Final", "post", "Finished" over;
     * "HT", "Half time" a break; anything else (a minute, "LIVE", "") play.
     */
    public static int words(String s) {
        if (s == null) return PLAYING;
        String t = s.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        if (t.isEmpty()) return PLAYING;
        switch (t) {
            case "FT": case "FULLTIME": case "AET": case "AFTEREXTRATIME": case "PEN": case "PENS": case "FTPEN":
            case "FTPENS": case "AP": case "AFTERPENALTIES": case "FINAL": case "FINALAET": case "FINALPEN": case "FINALPENS":
            case "POST": case "FINISHED": case "ENDED": case "STATUSFULLTIME": case "STATUSFINAL":
                return OVER;
            case "HT": case "HALFTIME":
                return BREAK;
            default:
                return PLAYING;
        }
    }

    /**
     * Pure: whether FotMob's status has the game over: finished, or its reason full time ("FT", "AET", "Full-Time",
     * "After extra time", "After penalties"). A break before extra time says none of these.
     */
    public static boolean fotmobOver(boolean finished, String reasonShort, String reasonLong) {
        if (finished) return true;
        String a = reasonShort == null ? "" : reasonShort.trim().toUpperCase(Locale.ROOT);
        if ("FT".equals(a) || "AET".equals(a)) return true;
        String b = reasonLong == null ? "" : reasonLong.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        return b.equals("FULLTIME") || b.equals("AFTEREXTRATIME") || b.equals("AFTERPENALTIES");
    }

    // ---- reading near the end -------------------------------------------------------------------------------------------

    /** Near the end of a game the scores are read this often, a read no older than FAST_FRESH_MS, the summary this often. */
    public static final long FAST_POLL_MS = 10_000L, FAST_FRESH_MS = 5_000L, FAST_SUMMARY_MS = 15_000L;
    /** The fast reads start this long before the end of the second half (85:00) or of extra time (115:00)... */
    public static final long FAST_FROM_S = 5 * 60;
    /** ...and stop this long after the clock's cap (a game no source ever calls over is not read fast for ever). */
    public static final long FAST_PAST_CAP_S = 10 * 60;

    /**
     * Pure: whether a game is near its end: in the second half from 85:00, or in extra time's second half from 115:00,
     * through the minutes added and a little past the clock's cap. period 1 to 4 (0: from the clock), secs the clock.
     */
    public static boolean nearEnd(int period, double secs, int added) {
        if (secs < 0) return false;
        int p = period >= 1 && period <= 4 ? period : Whistle.periodOf((long) secs);
        if (p != 2 && p != 4) return false;
        long end = Whistle.end(p);
        return secs >= end - FAST_FROM_S && secs < capSecs(p, added) + FAST_PAST_CAP_S;
    }

    /** Pure: how long to the next read: fast near the end of a game (nearEnd), else as usual (never slower than usual). */
    public static long every(long usualMs, long fastMs, int period, double secs, int added) {
        return nearEnd(period, secs, added) ? Math.min(usualMs, fastMs) : usualMs;
    }

    // ---- the clock's cap ----------------------------------------------------------------------------------------------

    /** The clock stops counting this long past a half's end and its minutes added with no source saying it is over. */
    public static final long STALL_S = 6 * 60;

    /**
     * Pure: where a half's clock stops counting on without word from any source, in seconds: its end (45:00, 90:00,
     * 105:00, 120:00), the minutes added put up (none known: none) and STALL_S.
     */
    public static long capSecs(int period, int added) {
        int p = period >= 1 && period <= 4 ? period : 2;
        return Whistle.end(p) + Math.max(0, Math.min(added, 19)) * 60L + STALL_S;
    }

    /** Pure: whether a half's clock (secs) has run past any plausible end of it (capSecs): it stops counting there. */
    public static boolean stalled(int period, double secs, int added) {
        if (secs < 0 || period < 1 || period > 4) return false;
        return secs >= capSecs(period, added);
    }

    /**
     * Pure: the clock a stalled board stands at: the last minute a source gave (dataSecs, its clock or minute), never
     * before the half's end nor past the cap. It is not full time: a source saying so, or the next half starting, moves it.
     */
    public static double frozen(int period, double dataSecs, int added) {
        int p = period >= 1 && period <= 4 ? period : 2;
        double end = Whistle.end(p), cap = capSecs(p, added);
        return Math.max(end, Math.min(cap, dataSecs));
    }
}
