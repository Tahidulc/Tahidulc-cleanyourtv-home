package com.gathin.tvhomephone.captions;

/**
 * The captions' clock: the position in the sound the player has handed on (counted in 16 kHz samples, so exact), and
 * when that sound is heard. The player feeds sound in bursts ahead of the speaker, so the arrival time of a piece says
 * little; what stays steady is the latest arrival against position (the speaker's buffer full and feeding as fast as
 * it plays). That is followed (rising a tenth of the way at a time, falling very slowly, jumping again after a stall or
 * a seek), and the sound's own delay to the speaker (SINK_MS) added: wallFor(position) is when it is heard. Also how
 * late the words have been against it (lateMs). Times are the caller's own millisecond clock. Pure Java.
 */
public final class CaptionClock {
    /** The speaker's buffer and the device's output after the player's hand-over, as measured on usual devices. */
    public static final long SINK_MS = 180;
    /** No sound this long: the player stopped or jumped; the clock is set afresh at the next piece. */
    static final long STALL_MS = 1_500;
    /** How far the clock may drift back, per second of sound. */
    private static final double DRIFT_MS_PER_S = 2.0;

    private long samples;
    private boolean anchored;
    /** wall - position (ms) at the speaker's steady rate. */
    private double anchor;
    private long lastWall;
    private double late;

    /** A piece of n samples came in at wall (its last sample just then). */
    public synchronized void fed(int n, long wall) {
        samples += n;
        double cand = wall - posMs();
        if (!anchored || wall - lastWall > STALL_MS) {
            anchor = cand;
            anchored = true;
        } else if (cand > anchor) {
            anchor += (cand - anchor) * 0.1;
        } else {
            anchor -= DRIFT_MS_PER_S * Math.max(0, wall - lastWall) / 1000.0;
            if (anchor < cand) anchor = cand;
        }
        lastWall = wall;
    }

    /**
     * The count set from outside, with when that place in the sound is heard (wall ms): after the sound came another
     * way for a while (read ahead of the picture), so the places go on without a break.
     */
    public synchronized void restart(long count, long heardWall) {
        samples = count;
        anchor = heardWall - SINK_MS - posMs();
        anchored = true;
        lastWall = heardWall;
    }

    /** The count set from outside (a new recogniser): the clock is set afresh at the next piece. */
    public synchronized void restart(long count) {
        samples = count;
        anchored = false;
        late = 0;
    }

    /** How much sound has come in, in ms: the position of the newest of it. */
    public synchronized long posMs() {
        return samples * 1000 / Pcm.RATE;
    }

    /** When the sound at this position is heard (wall ms). */
    public synchronized long wallFor(long posMs) {
        return Math.round(anchor + posMs) + SINK_MS;
    }

    /** The position being heard at this wall time. */
    public synchronized long posAt(long wall) {
        return Math.round(wall - anchor) - SINK_MS;
    }

    public synchronized boolean started() {
        return anchored;
    }

    /** Words that cover sound up to posMs are on screen at wall: noted, so how late they run is known. */
    public synchronized void shown(long posMs, long wall) {
        double l = wall - (Math.round(anchor + posMs) + SINK_MS);
        late += (l - late) * 0.3;
    }

    /** How late the words run against the sound heard, smoothed (ms; negative: ahead of it). */
    public synchronized long lateMs() {
        return Math.round(late);
    }
}
