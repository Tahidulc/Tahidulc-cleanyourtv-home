package com.gathin.tvhomephone.live;

import android.content.Context;

/**
 * Settings › Live TV › Refresh playlists: how often the playlists (their channels, and the films and series Home
 * picks from) are read again from their providers by themselves: every 6, 12 or 24 hours, or each time the app opens.
 * Between, the app opens on what it kept, with nothing read from the providers; Refresh now reads them at once. As it
 * comes, every 12 hours. The guide keeps its own schedule (Library.GUIDE_MS).
 */
public final class RefreshPrefs {
    private RefreshPrefs() {}

    static final String PREFS = "live_refresh", HOURS = "hours";
    public static final int ON_OPEN = -1, DEFAULT = 12;
    public static final int[] HOURS_CHOICES = {6, 12, 24, ON_OPEN};

    /** Whether this start of the app has had its look yet (On open). */
    private static volatile boolean started;

    public static int hours(Context c) {
        int h = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(HOURS, DEFAULT);
        for (int k : HOURS_CHOICES) if (k == h) return h;
        return DEFAULT;
    }

    public static void setHours(Context c, int h) {
        boolean ok = false;
        for (int k : HOURS_CHOICES) ok |= k == h;
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(HOURS, ok ? h : DEFAULT).apply();
    }

    /** How old the playlists may be before they are read again by themselves (ms; On open: only as the app opens). */
    public static long maxAgeMs(Context c) {
        int h = hours(c);
        return h > 0 ? h * 3600_000L : Long.MAX_VALUE;
    }

    /** Pure: whether lists read at loadedAt are due at now, read again every hours (On open: never by age). */
    static boolean due(int hours, long loadedAt, long now) {
        return hours > 0 && now - loadedAt > hours * 3600_000L;
    }

    /** True once a start, the first time it is asked, when the playlists are read again each time the app opens. */
    static boolean firstStart(Context c) {
        if (started) return false;
        started = true;
        return hours(c) == ON_OPEN;
    }

    /** The start's look put off (something was playing): firstStart() says so again next time. */
    static void startAgain() {
        started = false;
    }

    /** Tests: as a new start of the app. */
    static void forgetStart() {
        started = false;
    }
}
