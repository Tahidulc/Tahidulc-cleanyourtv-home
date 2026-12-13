package com.gathin.broadcast;

import java.util.Locale;

/**
 * Before kick-off on the scoreboard, the same on Homefield TV and the phone: the clock box counts down to the kick-off
 * ("KICK-OFF IN 12:34", "1:45 h" when it is more than an hour away) beside Homefield's mark, "KICK-OFF" pulses gently
 * for a few seconds at nought, then the board is its normal 0–0 with the clock from 00:00. The countdown follows the
 * picture, not the scores: it runs to the kick-off as the stream will show it (the channel's delay, the same as the
 * board's clock), so a stream behind keeps "KICK-OFF" pulsing until the match starts on it, never jumping ahead; a
 * kick-off that is late (the time gone, no match started yet) says "KICK-OFF SOON", never a negative time.
 *
 * <p>The family's choice of what the board shows before kick-off (the scoreboard menu's "Before kick-off", synced as
 * board.prekick): the countdown and a strip of match facts under the board (PreFacts, PreStrip; the default), the
 * countdown only, or the kick-off time as before. Pure but for Run, which keeps one game's moment at nought.
 */
public final class PreKick {
    private PreKick() {}

    /** The choices: the countdown and the facts' strip, the countdown only, the kick-off's time (as it was). */
    public static final String FACTS = "facts", COUNTDOWN = "countdown", TIME = "time";
    public static final String[] MODES = {FACTS, COUNTDOWN, TIME};
    /** Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). */
    public static final String KEY = "prekick", SYNC = "board.prekick";

    /** The words in the clock box and beside the mark. */
    public static final String IN = "KICK-OFF IN", KICK = "KICK-OFF", SOON = "SOON";
    /** "KICK-OFF" pulses this long from nought (the picture's), each beat this long. */
    public static final long PULSE_MS = 5_000L, BEAT_MS = 1_600L;
    /** What the board shows: as ever (NONE), counting down, KICK-OFF pulsing, a late kick-off (KICK-OFF SOON). */
    public static final int NONE = 0, COUNT = 1, KICKOFF = 2, LATE = 3;

    /** Pure: a choice as saved (anything else: the default, the countdown and the facts). */
    public static String of(String v) {
        if (COUNTDOWN.equals(v) || TIME.equals(v)) return v;
        return FACTS;
    }

    /** Pure: a choice in the menus' words. */
    public static String words(String mode) {
        switch (of(mode)) {
            case COUNTDOWN: return "Countdown only";
            case TIME: return "Kick-off time";
            default: return "Countdown + facts";
        }
    }

    /** Pure: the choice step away from mode (1 the next, -1 the one before), round the three. */
    public static String step(String mode, int step) {
        String m = of(mode);
        int at = 0;
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(m)) at = i;
        return MODES[Math.floorMod(at + step, MODES.length)];
    }

    /** Pure: whether a choice counts down (else the kick-off's time, as it was). */
    public static boolean counts(String mode) {
        return !TIME.equals(of(mode));
    }

    /** Pure: whether a choice has the facts' strip under the board. */
    public static boolean strip(String mode) {
        return FACTS.equals(of(mode));
    }

    /**
     * Pure: the time to kick-off in the clock box: minutes and seconds ("12:34", "0:05"), hours and minutes past the hour
     * ("1:45 h"), "0:00" at or past nought. Rounded up, so it reads 0:00 exactly at the kick-off.
     */
    public static String count(long ms) {
        if (ms <= 0) return "0:00";
        long s = (ms + 999) / 1000;
        if (s >= 3600) {
            long m = (s + 59) / 60;
            return String.format(Locale.ROOT, "%d:%02d h", m / 60, m % 60);
        }
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Pure: KICK-OFF's brightness since its pulse began (1 bright at its start, down to 0.55 and back each beat). */
    public static float pulse(long since) {
        if (since < 0) return 1f;
        double a = Math.cos(2 * Math.PI * (since % BEAT_MS) / (double) BEAT_MS);
        return (float) (0.775 + 0.225 * a);
    }

    /** What the board shows this second. */
    public static final class Shown {
        /** NONE, COUNT, KICKOFF or LATE. */
        public int phase = NONE;
        /** The small words beside the mark ("KICK-OFF IN", "KICK-OFF" for a late one; "" at nought) and the big ones. */
        public String label = "", clock = "";
        /** When KICK-OFF's pulse began (wall clock), 0 when it isn't pulsing. */
        public long pulseFrom;

        /** Whether the board is dressed for before kick-off. */
        public boolean on() {
            return phase != NONE;
        }
    }

    /**
     * One game's countdown as the picture goes, its moment at nought kept: when it reached nought on the picture, whether
     * the board counted down for it at all (a game first seen under way shows no KICK-OFF), and a late kick-off.
     */
    public static final class Run {
        private String game = "";
        private long kickAt = -1;
        private boolean before, late;

        /**
         * The board for game id this second (now, the wall clock): kickoff its time as scheduled, screenNow the moment the
         * picture shows (now less the channel's delay, as the board's clock has it), pictureOn whether the match has
         * started on the picture (the reading the screen has reached is under way), scoresOn whether the scores have it
         * started (the latest reading, which the picture may not have reached yet).
         */
        public Shown at(String id, long kickoff, long screenNow, boolean pictureOn, boolean scoresOn, long now) {
            String g = id == null ? "" : id;
            if (!g.equals(game)) {
                game = g;
                kickAt = -1;
                before = false;
                late = false;
            }
            Shown s = new Shown();
            if (late && (scoresOn || pictureOn)) {
                // a late kick-off under way at last: its own few seconds of KICK-OFF
                late = false;
                kickAt = now;
            }
            if (pictureOn) {
                if (!before) return s;
                if (kickAt < 0) kickAt = now;
                if (now - kickAt < PULSE_MS) kick(s);
                return s;
            }
            if (kickoff <= 0) return s;
            before = true;
            long left = kickoff - screenNow;
            if (left > 0) {
                s.phase = COUNT;
                s.label = IN;
                s.clock = count(left);
                return s;
            }
            // Nought on the picture (when it reached it, now less how far past it is): KICK-OFF pulses for its few seconds,
            // and on while the scores have the match started but the picture is behind; then, still nothing, it is late.
            if (kickAt < 0) kickAt = now + left;
            if (scoresOn || now - kickAt < PULSE_MS) {
                kick(s);
                return s;
            }
            late = true;
            s.phase = LATE;
            s.label = KICK;
            s.clock = SOON;
            return s;
        }

        private void kick(Shown s) {
            s.phase = KICKOFF;
            s.label = "";
            s.clock = KICK;
            s.pulseFrom = Math.max(1L, kickAt);
        }
    }
}
