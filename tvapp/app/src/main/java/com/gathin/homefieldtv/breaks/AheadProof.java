package com.gathin.homefieldtv.breaks;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.function.Consumer;

/**
 * Pure: the look-ahead's proof (AheadWatch). The segments the player has loaded but not yet shown are read
 * (AheadReader: each keyframe's picture, black or not, with the logo's spot measured; the sound's silent stretches), all
 * on the player's clock (ms), and proved by BreakProof's own rules, as the picture's copies are. Only keyframes are
 * decoded there, so the hand-over is a black keyframe inside a silent stretch long enough (the sound times the black);
 * with no sound level to read, the keyframes time the black themselves. Out: a break proved, and where it begins; the
 * programme back after one (the logo back; or, the logo back just after a hand-over, the hand-over's end: its silence's,
 * else the picture's), for the intros to be timed by and for the highlights to come. The logo back after an absence
 * proved no break is a blip: told, nothing more.
 */
public final class AheadProof {
    /** What a reading proves: nothing (yet), a break, the programme back. */
    public static final int NOTHING = 0, BREAK = 1, BACK = 2;
    /** Silent stretches this close (ms) are one: a segment's end and the next one's start. */
    static final long JOIN_MS = 80L;
    /** The silent stretches kept: those of the last this long. */
    static final long KEEP_MS = 30_000L;

    private final BreakProof proof;
    private final Consumer<String> note;
    /** The silent stretches, oldest first: {from, to} on the player's clock. */
    private final ArrayDeque<long[]> quiet = new ArrayDeque<>();
    private boolean spot, soundKnown;
    /** The sound read up to here; the last keyframe read. */
    private long heardTo = Long.MIN_VALUE, last = Long.MIN_VALUE;
    /** A black keyframe whose silent stretch runs on past the sound read so far (-1: none); the last stretch handed over. */
    private long pending = -1, handed = Long.MIN_VALUE;
    /** Where the last stretch handed over ended (-1: none). */
    private long handedTo = -1;
    private long breakAt = -1, backAt = -1;
    /** A break proved, the programme not back since. */
    private boolean broke;
    private String words = "";

    /** note: each sign and what it proves, in words (the log). */
    public AheadProof(Consumer<String> note) {
        this.note = note;
        proof = new BreakProof(note, BreakProof.LOOK_KEYFRAMES_MS);
    }

    /** Whether the channel's logo spot is lined up (the readings hold it). */
    public void spot(boolean lined) {
        spot = lined;
        proof.spot(lined);
    }

    /** Whether the channel's logo is watched: its spot lined up and the logo seen there in the readings. */
    public boolean watched() {
        return proof.watched();
    }

    /** The guide's programme at the readings' moment t (BreakProof.programme: its start, and the picture's time then). */
    public void programme(long start, long pictureAt, long t) {
        proof.programme(start, pictureAt, t);
    }

    /**
     * A segment's sound from..to read, before its keyframes: its silent stretches as {from, to, from, to...} (null: its
     * level couldn't be read). A black keyframe left waiting at the last one's end is judged with it: BREAK or NOTHING.
     */
    public int sound(long from, long to, long[] stretches) {
        if (stretches == null) {
            soundKnown = false;
            pending = -1;
            heardTo = Math.max(heardTo, to);
            return NOTHING;
        }
        soundKnown = true;
        for (int i = 0; i + 1 < stretches.length; i += 2) add(stretches[i], stretches[i + 1]);
        heardTo = Math.max(heardTo, to);
        for (Iterator<long[]> it = quiet.iterator(); it.hasNext(); ) if (it.next()[1] < heardTo - KEEP_MS) it.remove();
        if (pending < 0) return NOTHING;
        long p = pending;
        pending = -1;
        return blackIn(p);
    }

    /** A keyframe at t: black or not, its logo's spot measured (LogoWatch.measures; null with no spot, or unread). */
    public int frame(long t, boolean black, float[] measures) {
        if (t <= last) return NOTHING;
        last = t;
        if (!black) pending = -1;
        int r = proof.whole(black, soundKnown ? BlackWatch.SOUND_LOUD : BlackWatch.SOUND_UNKNOWN, t);
        if (r == BreakProof.BREAK) return proved();
        if (measures != null) {
            r = proof.logo(LogoWatch.judge(measures), t);
            if (r == BreakProof.BREAK) return proved();
            if (r == BreakProof.BACK) return back();
        }
        return black && soundKnown ? blackIn(t) : NOTHING;
    }

    /** A black keyframe at t with the sound read: inside a silent stretch long enough, a hand-over (or a break). */
    private int blackIn(long t) {
        long[] run = runAt(t);
        if (run == null || run[0] == handed) return NOTHING;
        long need = proof.watched() ? BlackWatch.SILENT_MS : BreakProof.BARE_SILENT_MS;
        if (run[1] - run[0] < need) {
            // the stretch may run on into the next segment's sound
            if (run[1] >= heardTo - JOIN_MS) pending = t;
            return NOTHING;
        }
        handed = run[0];
        handedTo = run[1];
        return proof.handOver(run[0], run[1], t) == BreakProof.BREAK ? proved() : NOTHING;
    }

    private void add(long from, long to) {
        if (to < from) return;
        long[] lastRun = quiet.peekLast();
        if (lastRun != null && from <= lastRun[1] + JOIN_MS && from >= lastRun[0]) {
            lastRun[1] = Math.max(lastRun[1], to);
            return;
        }
        quiet.add(new long[]{from, to});
    }

    private long[] runAt(long t) {
        for (long[] r : quiet) if (t >= r[0] - JOIN_MS && t <= r[1] + JOIN_MS) return r;
        return null;
    }

    private int proved() {
        breakAt = proof.breakFrom();
        words = proof.words();
        broke = true;
        return BREAK;
    }

    private int back() {
        if (!broke) {
            // the logo back after an absence that proved nothing
            if (note != null) note.accept(proof.words());
            return NOTHING;
        }
        broke = false;
        long b = proof.backFrom(), h = proof.handBack();
        if (h >= 0 && b >= h && b - h <= BreakProof.NEAR_MS) {
            // the picture back from a hand-over: its silence's end, where the sound read it
            backAt = handedTo >= 0 && handedTo <= h && h - handedTo <= BreakProof.NEAR_MS ? handedTo : h;
        } else {
            backAt = b;
        }
        words = proof.words();
        return BACK;
    }

    /** Where the last break proved begins on the player's clock (-1: none yet). */
    public long breakAt() {
        return breakAt;
    }

    /** Where the programme came back after the last break (-1: none yet). */
    public long backAt() {
        return backAt;
    }

    /** The last break or return, in words. */
    public String words() {
        return words;
    }

    /** Readings missing (a segment not read, the player moved): nothing before it kept, the spot as it was. */
    public void gap() {
        proof.reset();
        proof.spot(spot);
        quiet.clear();
        soundKnown = broke = false;
        heardTo = last = handed = Long.MIN_VALUE;
        pending = handedTo = -1;
    }

    /** Another channel: nothing kept. */
    public void reset() {
        gap();
        spot = false;
        proof.spot(false);
        breakAt = backAt = -1;
        words = "";
    }
}
