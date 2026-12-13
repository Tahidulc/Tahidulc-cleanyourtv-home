package com.gathin.homefieldtv.engine;

/**
 * Ambient mode's clock (Settings › Appearance › Ambient mode): how long the remote has rested, and whether the ambient
 * screen may come now. It comes after the minutes chosen (0: Off, as it comes) with no key pressed, and never while
 * something plays: live TV (full screen, Home's mini TV, a channel starting or reconnecting), a film or an episode (in
 * front or behind), a trailer. Something playing puts the wait back to the start once it stops, so the ambient screen
 * never comes the moment a programme ends. Pure (times in elapsedRealtime milliseconds); the main thread's.
 */
public final class IdleClock {
    /** The choices offered, in minutes (0: Off). */
    public static final int[] MINUTES = {0, 5, 10, 15, 30};
    /** Weather is fetched this long before the ambient screen is due, so it is there as it comes. */
    public static final long WEATHER_AHEAD_MS = 60_000L;

    private int minutes;
    private long last;

    public IdleClock(int minutes, long now) {
        this.minutes = Math.max(0, minutes);
        this.last = now;
    }

    /** The minutes chosen (0: Off); the wait starts again from now. */
    public void setMinutes(int minutes, long now) {
        this.minutes = Math.max(0, minutes);
        this.last = now;
    }

    public int minutes() {
        return minutes;
    }

    public boolean on() {
        return minutes > 0;
    }

    /** A key pressed (or anything the family did): the wait starts again. */
    public void touch(long now) {
        last = now;
    }

    /** When the remote was last used. */
    public long last() {
        return last;
    }

    /**
     * Whether the ambient screen should come now: on, the wait over, nothing playing. Something playing starts the wait
     * again (touch), so it is counted from when the playing stopped.
     */
    public boolean due(long now, boolean playing) {
        if (!on()) return false;
        if (playing) {
            last = now;
            return false;
        }
        return now - last >= minutes * 60_000L;
    }

    /** How long until the ambient screen could come (from the last key), never below zero; -1 when Off. */
    public long untilDue(long now) {
        if (!on()) return -1;
        return Math.max(0L, last + minutes * 60_000L - now);
    }

    /** Whether the weather should be made ready now: the ambient screen is showing, or due within WEATHER_AHEAD_MS. */
    public boolean weatherSoon(long now, boolean showing) {
        if (showing) return true;
        long u = untilDue(now);
        return u >= 0 && u <= WEATHER_AHEAD_MS;
    }

    /** Pure: a choice's place in MINUTES (0 for one not offered). */
    public static int index(int minutes) {
        for (int i = 0; i < MINUTES.length; i++) if (MINUTES[i] == minutes) return i;
        return 0;
    }
}
