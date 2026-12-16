package com.gathin.homefieldtv.breaks;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Pure: whether the picture proves an ad break (BreakIntros), from the signs its copies show (PictureWatch: the picture
 * black and the sound silent, BlackWatch; the channel's logo in its spot, LogoWatch), all in the copies' clock (ms). One
 * sign alone isn't a break: a full-screen graphic, a replay package, a programme's opening titles or a fade inside the
 * programme can take the logo away, or the picture to black, for a moment. Where the channel's logo is watched (its spot
 * lined up, the logo seen there):
 * <ol>
 *   <li>The hand-over (the picture black and the sound silent for 300 ms, or black for 600 ms with no sound level to
 *       read) and the logo still not there 2 s after the picture comes back: a break at once. The logo there as the
 *       picture comes back: a fade in the programme, nothing.</li>
 *   <li>The logo gone 2.5 s with a hand-over in the 3 s before it went: a break at once.</li>
 *   <li>The logo gone with no hand-over: a break once it has been gone 10 s in all; back sooner, nothing.</li>
 * </ol>
 * With no logo to watch (no spot lined up, or its logo not seen yet) the black alone: black and silent for 1 s, or black
 * for 1.5 s with no sound level to read. None of these in a programme's first two minutes by the guide (its opening
 * titles often run without the logo). A black picture can show the logo (drawn over the black) but never that it went.
 * The channel's own cues (HlsCues, SpliceCues) don't come here: they are trusted as they are. Each sign, and what it
 * proves, is told in words for the log.
 *
 * <p>The look-ahead (AheadProof) feeds it too, in the player's clock: there only keyframes are decoded, so its hand-over
 * is a black keyframe inside a silent stretch long enough (handOver), the sound timing what the picture can't.
 */
public final class BreakProof {
    /** What a copy proves: nothing (yet), a break, the programme back (its logo again after it went). */
    public static final int NOTHING = 0, BREAK = 1, BACK = 2;
    /** The hand-over then no logo: the logo still not there this long after the picture comes back. */
    public static final long AFTER_MS = 2_000L;
    /** The logo gone with a hand-over at most this long before it went. */
    public static final long NEAR_MS = 3_000L;
    /** The logo gone with no hand-over: a break once it has been gone this long in all. */
    public static final long ALONE_MS = 10_000L;
    /** A programme's first minutes by the guide: no break from the picture. */
    public static final long TITLES_MS = 2 * 60_000L;
    /** With no logo to watch: black and silent this long, or black this long with no sound level to read. */
    public static final long BARE_SILENT_MS = 1_000L, BARE_ALONE_MS = 1_500L;
    /** The quiet run a black one needs: a hand-over's, and with no logo to watch (a little under the black's own). */
    public static final long QUIET_MS = 250L, BARE_QUIET_MS = 900L;
    /** After a hand-over the logo is looked for this long at most (its copies unsure all along: nothing). */
    static final long LOOK_MS = 4_000L;
    /** The look-ahead's copies are its keyframes, up to 2 s apart: the logo looked for this long there. */
    static final long LOOK_KEYFRAMES_MS = 6_500L;

    private final Consumer<String> note;
    /** How long the logo is looked for after a hand-over: LOOK_MS, or LOOK_KEYFRAMES_MS in the look-ahead. */
    private final long lookMs;
    private final LogoWatch logo = new LogoWatch();
    private final BlackWatch black = new BlackWatch();

    private boolean spot, seenTold, blackNow;
    /** The last hand-over: when its black began, and when the picture came back from it (-1: still black, or none). */
    private long handFrom = -1, handTo = -1;
    private String handWords = "";
    /** The logo looked for since the picture came back from a hand-over (-1: not now), and the copies without it. */
    private long lookFrom = -1;
    private int lookAbsent;
    /** The logo gone 2.5 s with no hand-over: when it went (-1: nothing waits); the first copy of its run back. */
    private long waitFrom = -1, backFrom = -1;
    /** When a sign was last judged (a break, or none for a programme's titles): the logo's absence before it has been. */
    private long judgedAt = -1;
    /** Where the last break proved began: the hand-over's black, or the logo's going (-1: none yet). */
    private long breakFrom = -1;
    /** A break proved and the logo not there since: its return is the programme's, not a fade. */
    private boolean inBreak;
    /** A programme's first minutes last until then, in the copies' clock (-1: none now); its start by the guide. */
    private long titlesUntil = -1, programmeStart = Long.MIN_VALUE;
    private String words = "";

    /** note: told each sign and what it proves, in words (the log). */
    public BreakProof(Consumer<String> note) {
        this(note, LOOK_MS);
    }

    /** As above, the logo looked for lookMs after a hand-over (the look-ahead's keyframes are further apart). */
    BreakProof(Consumer<String> note, long lookMs) {
        this.note = note;
        this.lookMs = lookMs;
    }

    /** Whether the channel's logo spot is lined up (the copies hold it); lost, its logo is looked for afresh. */
    public void spot(boolean lined) {
        if (spot && !lined) forgetLogo();
        spot = lined;
    }

    /** Whether the channel's logo is watched: its spot lined up and the logo seen there since the watch began. */
    public boolean watched() {
        return spot && logo.seen();
    }

    /** When the picture's black run began (-1: it isn't black), for the sound around it (QuietMeter.around). */
    public long blackSince() {
        return black.blackSince();
    }

    /** The quiet run a black one needs now: a hand-over's, or longer with no logo to watch. */
    public long quietMs() {
        return watched() ? QUIET_MS : BARE_QUIET_MS;
    }

    /** The last break or return proved, in words. */
    public String words() {
        return words;
    }

    /** Where the last break proved began (the hand-over's black, or the logo's going), in the copies' clock; -1 for none. */
    public long breakFrom() {
        return breakFrom;
    }

    /** The first copy of the logo's run back (as BACK comes, the programme's return), -1 while it isn't there. */
    public long backFrom() {
        return backFrom;
    }

    /** When the picture last came back from a hand-over's black (-1: none, or still black). */
    public long handBack() {
        return handTo;
    }

    /**
     * The guide's programme on the channel at the picture's time pictureNow began at start (both the wall clock's, ms;
     * -1: the guide has none), told at t (the copies' clock): no break from the picture until it is TITLES_MS in.
     */
    public void programme(long start, long pictureNow, long t) {
        boolean titles = start >= 0 && pictureNow >= start && pictureNow - start < TITLES_MS;
        titlesUntil = titles ? t + start + TITLES_MS - pictureNow : -1;
        if (start == programmeStart) return;
        programmeStart = start;
        if (start < 0) {
            say("no programme on the channel by the guide: a programme's first two minutes can't be told");
        } else if (titles) {
            say("a programme began " + secs(pictureNow - start) + " s ago by the guide: no break from the picture in its"
                    + " first two minutes");
        }
    }

    /**
     * A copy of the whole frame at t: black or not, and the sound over its black run (BlackWatch.SOUND_*, as
     * QuietMeter.around says, needing quietMs). BREAK with no logo to watch, black and silent long enough.
     */
    public int whole(boolean isBlack, int sound, long t) {
        blackNow = isBlack;
        if (!isBlack && handFrom >= 0 && handTo < 0) {
            // the picture back from a hand-over: the logo looked for
            handTo = lookFrom = t;
            lookAbsent = 0;
        }
        boolean watched = watched();
        if (black.feed(isBlack, t, sound, watched ? BlackWatch.SILENT_MS : BARE_SILENT_MS,
                watched ? BlackWatch.ALONE_MS : BARE_ALONE_MS)) {
            long ms = t - black.blackSince();
            boolean silent = sound == BlackWatch.SOUND_QUIET;
            if (!watched) {
                return decide(t, black.blackSince(), (silent ? "black and silent for " + secs(ms) + " s" : "black for "
                        + secs(ms) + " s (no sound level to read)") + ", no logo to watch: a break");
            }
            handFrom = black.blackSince();
            handTo = lookFrom = -1;
            handWords = silent ? "black and silent" : "black (no sound level to read)";
            say(handWords + " for " + ms + " ms: a hand-over, the logo looked for as the picture comes back");
            return NOTHING;
        }
        if (lookFrom >= 0 && t - lookFrom > lookMs) {
            lookFrom = -1;
            say(handWords + ", then the logo not read clearly: nothing");
        }
        return NOTHING;
    }

    /**
     * The look-ahead's hand-over (AheadProof): the picture black at a keyframe inside a silent stretch from..to (ms), told
     * at t. The stretch stands for the black's length (300 ms, or 1 s with no logo to watch): long enough, a hand-over as
     * the copies' own, or with no logo to watch a break. NOTHING or BREAK.
     */
    public int handOver(long from, long to, long t) {
        long ms = to - from;
        if (!watched()) {
            if (ms < BARE_SILENT_MS) return NOTHING;
            return decide(t, from, "a black keyframe in " + secs(ms) + " s of silence, no logo to watch: a break");
        }
        if (ms < BlackWatch.SILENT_MS) return NOTHING;
        handFrom = from;
        handTo = lookFrom = -1;
        handWords = "black and silent";
        say("a black keyframe in " + ms + " ms of silence: a hand-over, the logo looked for as the picture comes back");
        return NOTHING;
    }

    /** A copy of the logo's spot at t (LogoWatch.judge: PRESENT, ABSENT or UNSURE): BREAK, BACK or NOTHING. */
    public int logo(int look, long t) {
        // a black picture can show the logo (drawn over the black), never that it went
        int l = blackNow && look == LogoWatch.ABSENT ? LogoWatch.UNSURE : look;
        int e = logo.feed(l, t);
        boolean wasInBreak = inBreak;
        if (l != LogoWatch.PRESENT) {
            backFrom = -1;
        } else {
            if (backFrom < 0) backFrom = t;
            inBreak = false;
        }
        if (!seenTold && logo.seen()) {
            seenTold = true;
            say("the channel's logo seen in its spot");
        }
        if (lookFrom >= 0) {
            if (l == LogoWatch.PRESENT) {
                lookFrom = -1;
                say(handWords + ", then the logo back: "
                        + (wasInBreak ? "the programme back" : "a fade in the programme, nothing"));
            } else if (l == LogoWatch.ABSENT) {
                lookAbsent++;
                if (lookAbsent >= LogoWatch.GONE_COPIES && t - lookFrom >= AFTER_MS) {
                    return decide(t, handFrom, handWords + ", then no logo for " + AFTER_MS / 1000 + " s: a break");
                }
            }
        }
        if (e == LogoWatch.BACK) return back();
        if (e == LogoWatch.GONE) return gone(logo.goneSince(), t);
        // still gone, as this copy reads it (one it can't read decides nothing)
        if (waitFrom >= 0 && t - waitFrom >= ALONE_MS && l == LogoWatch.ABSENT) {
            return decide(t, waitFrom, "the logo gone " + ALONE_MS / 1000 + " s, no hand-over: a break");
        }
        return NOTHING;
    }

    /** The logo gone 2.5 s, since went: a break with a hand-over just before, else only once it has been gone 10 s. */
    private int gone(long went, long t) {
        String g = "the logo gone " + secs(LogoWatch.GONE_MS) + " s";
        if (judgedAt >= went) {
            say(g + ": the same absence, judged already");
            return NOTHING;
        }
        if (handTo >= 0 && handTo <= went && went - handTo <= NEAR_MS) {
            return decide(t, handFrom, g + ", " + handWords + " " + secs(went - handTo) + " s before it went: a break");
        }
        waitFrom = went;
        say(g + ", no hand-over just before it: a break only if it stays gone " + ALONE_MS / 1000 + " s");
        return NOTHING;
    }

    private int back() {
        words = waitFrom >= 0 && backFrom >= waitFrom
                ? "the logo back after " + secs(backFrom - waitFrom) + " s, no hand-over: a blip, nothing"
                : "the channel's logo back";
        waitFrom = -1;
        return BACK;
    }

    /** A sign that proves a break at t, begun at from, in words: BREAK, unless a programme began under two minutes ago. */
    private int decide(long t, long from, String w) {
        judgedAt = t;
        lookFrom = waitFrom = -1;
        if (titlesUntil >= 0 && t < titlesUntil) {
            say(w + ", but a programme began under two minutes ago (its titles often run without the logo): nothing");
            return NOTHING;
        }
        words = w;
        breakFrom = from;
        inBreak = true;
        return BREAK;
    }

    /**
     * The watch begun again inside a break (its programme over the picture): the logo's return, as it comes, is the
     * programme back (BACK), a break proved already; a spot lost later forgets it as ever.
     */
    public void inBreak() {
        logo.inBreak();
        inBreak = true;
        lookFrom = waitFrom = backFrom = -1;
        words = "the watch begun again inside the break";
    }

    private void forgetLogo() {
        logo.reset();
        seenTold = false;
        lookFrom = waitFrom = backFrom = -1;
    }

    /** Another channel, or the watch begun again: nothing kept. */
    public void reset() {
        forgetLogo();
        black.reset();
        spot = blackNow = inBreak = false;
        handFrom = handTo = judgedAt = titlesUntil = breakFrom = -1;
        programmeStart = Long.MIN_VALUE;
        handWords = words = "";
    }

    private void say(String w) {
        if (note != null) note.accept(w);
    }

    private static String secs(long ms) {
        return String.format(Locale.UK, "%.1f", ms / 1000.0);
    }
}
