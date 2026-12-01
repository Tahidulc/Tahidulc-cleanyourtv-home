package com.gathin.homefieldtv;

import com.gathin.homefieldtv.engine.SkipDb;
import com.gathin.homefieldtv.engine.SkipTimes;

/**
 * The film player's Skip Intro, Skip Recap and Skip Credits (the family's "can you implement a skip intro and skip credits
 * button"): a pill at the bottom right over the picture, in the 07 look, white with the remote on it, while playback is
 * inside the part (SkipTimes: the file's chapters, the public databases, what was learned, a guess for the credits):
 *
 * <pre>
 *   it comes       as playback goes into the part, and takes the remote: OK skips it, Back puts it away
 *   it goes        at the part's end, after SHOW_MS untouched, on Back, or when it is used; while the overlay, the
 *                  scrubber, a picker or Up next's card has the remote it waits (Skip Credits stays beside Up next's
 *                  card, which counts down alongside)
 *   it comes back  when the family moves (a seek, a jump) back into the part
 *   OK             Skip Intro and Skip Recap: to the part's end; Skip Credits: the next episode now, or for a film (or a
 *                  series' last episode) its end: watched, and back to where it came from
 *   by itself      Settings › Player › Skip intros automatically / Skip recaps automatically (both off): the part
 *                  skipped as playback goes into it (not after a seek back into it, when the button shows instead)
 * </pre>
 *
 * Looked at with the player's clock (tick, twice a second); nothing made a frame.
 */
final class Skipper {
    static final long SHOW_MS = 10_000L;
    static final int NONE = -1;
    static final String[] WORDS = {"Skip Intro", "Skip Recap", "Skip Credits"};

    interface Host {
        long position();

        long duration();

        /** Something else has the remote now (the overlay, the scrubber, a picker; Up next's card, except for the credits). */
        boolean blocked(int kind);

        /** Skip Intro or Skip Recap (kind): to ms; byItself: Settings skipped it, not the family. */
        void skipTo(long ms, int kind, boolean byItself);

        /** Skip Credits: the next episode now, or the film's end. */
        void skipCredits();

        /** Settings: the intro (or the recap) skipped by itself. */
        boolean auto(int kind);

        /** Something it shows changed. */
        void changed();
    }

    private final Host host;
    private SkipTimes.Times times = new SkipTimes.Times();
    private int showing = NONE;
    private long shownAt;
    /** Each part: its button used, put away or timed out this time through; playback inside it at the last look. */
    private final boolean[] spent = new boolean[3], inside = new boolean[3];
    /** Moved into the parts by a seek (the button, never the skip by itself). */
    private boolean bySeek;

    Skipper(Host host) {
        this.host = host;
    }

    /** The times known now (found, or the length known). */
    void times(SkipTimes.Times t) {
        times = t == null ? new SkipTimes.Times() : t;
        if (showing != NONE && times.get(showing) == null) hide(false);
    }

    SkipTimes.Times times() {
        return times;
    }

    /** A new film or episode: nothing known, nothing shown. */
    void reset() {
        times = new SkipTimes.Times();
        for (int k = 0; k < 3; k++) {
            spent[k] = false;
            inside[k] = false;
        }
        bySeek = false;
        if (showing != NONE) hide(false);
    }

    /** The button showing (SkipTimes.INTRO, RECAP, CREDITS) or NONE. */
    int showing() {
        return showing;
    }

    /** Its words ("Skip Intro"), "" with none. */
    String words() {
        return showing == NONE ? "" : WORDS[showing];
    }

    /** The family moved through it (a seek or a jump): the buttons may come again in the parts it lands in. */
    void seeked() {
        for (int k = 0; k < 3; k++) {
            spent[k] = false;
            inside[k] = false;
        }
        bySeek = true;
        tick(android.os.SystemClock.uptimeMillis());
    }

    /** Pure: inside a part (end -1: to the length). */
    static boolean inside(SkipDb.Range r, long pos, long duration) {
        if (r == null) return false;
        long end = r.end < 0 ? duration : r.end;
        return pos >= r.start && (end <= 0 || pos < end);
    }

    /** A look at where playback is (the player's clock): the button shown, put away or the part skipped. */
    void tick(long now) {
        long pos = host.position(), dur = host.duration();
        for (int k : new int[]{SkipTimes.RECAP, SkipTimes.INTRO, SkipTimes.CREDITS}) {
            SkipDb.Range r = times.get(k);
            boolean in = inside(r, pos, dur);
            if (!in) {
                inside[k] = false;
                if (showing == k) hide(true);
                continue;
            }
            boolean entering = !inside[k];
            inside[k] = true;
            if (spent[k]) continue;
            if (entering && !bySeek && k != SkipTimes.CREDITS && host.auto(k)) {
                spent[k] = true;
                host.skipTo(r.end, k, true);
                continue;
            }
            if (showing == k) {
                if (now - shownAt >= SHOW_MS) hide(true);
                else if (host.blocked(k)) hide(false);
                continue;
            }
            if (showing == NONE && !host.blocked(k)) {
                showing = k;
                shownAt = now;
                host.changed();
            }
        }
        if (showing == NONE) bySeek = bySeek && anyInside();
    }

    private boolean anyInside() {
        return inside[0] || inside[1] || inside[2];
    }

    /** OK while it shows: the part skipped. True when it took the key. */
    boolean ok() {
        if (showing == NONE) return false;
        int k = showing;
        SkipDb.Range r = times.get(k);
        spent[k] = true;
        hide(false);
        if (k == SkipTimes.CREDITS) host.skipCredits();
        else if (r != null) host.skipTo(r.end < 0 ? host.duration() : r.end, k, false);
        return true;
    }

    /** Back while it shows: put away (until playback comes back into the part by a seek). True when it took the key. */
    boolean back() {
        if (showing == NONE) return false;
        spent[showing] = true;
        hide(false);
        return true;
    }

    /** Gone; spent: not again this time through the part. */
    private void hide(boolean spentNow) {
        if (showing == NONE) return;
        if (spentNow) spent[showing] = true;
        showing = NONE;
        host.changed();
    }
}
