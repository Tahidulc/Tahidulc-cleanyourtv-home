package com.gathin.tvhomephone.captions;

/**
 * Where the player is in its stream, on the stream's own time (the time its sound's samples carry): read from the
 * player on the main thread a few times a second and carried on between readings at the speed it plays, so any thread
 * can ask what is being played now. A reading far from where the last ones led (a move in the programme, back to live,
 * another start) is a jump: what was made for the old place is no use. Times are the caller's millisecond clock and
 * the stream's milliseconds. Pure Java.
 */
public final class Playhead {
    /** A reading this far from where the player was heading is a jump, not drift. */
    static final long JUMP_MS = 1_200;
    /** Without a new reading the clock is carried on no longer than this (the main thread busy, the player gone). */
    static final long COAST_MS = 1_500;

    private long wall, pos = Long.MIN_VALUE;
    private boolean playing;
    private float speed = 1f;
    private int jumps;

    /** A reading: at wall the player is at pos, playing (or held, waiting) at this speed. True when it jumped there. */
    public synchronized boolean set(long wallMs, long posMs, boolean isPlaying, float atSpeed) {
        long expected = at(wallMs);
        boolean jumped = expected != Long.MIN_VALUE && Math.abs(posMs - expected) > JUMP_MS;
        wall = wallMs;
        pos = posMs;
        playing = isPlaying;
        speed = atSpeed > 0.1f && atSpeed < 8f ? atSpeed : 1f;
        if (jumped) jumps++;
        return jumped;
    }

    /** Where the player is at wall (Long.MIN_VALUE when it has not been read yet). */
    public synchronized long at(long wallMs) {
        if (pos == Long.MIN_VALUE) return Long.MIN_VALUE;
        if (!playing) return pos;
        long since = Math.max(0, Math.min(COAST_MS, wallMs - wall));
        return pos + Math.round(since * (double) speed);
    }

    public synchronized boolean known() {
        return pos != Long.MIN_VALUE;
    }

    public synchronized boolean playing() {
        return playing && pos != Long.MIN_VALUE;
    }

    public synchronized float speed() {
        return speed;
    }

    /** How many times it has jumped (whoever follows it compares). */
    public synchronized int jumps() {
        return jumps;
    }

    /** The player gone: nothing known until the next reading (which is no jump). */
    public synchronized void clear() {
        pos = Long.MIN_VALUE;
        playing = false;
    }
}
