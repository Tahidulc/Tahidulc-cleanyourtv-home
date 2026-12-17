package com.gathin.homefieldtv.prefs;

import android.content.Context;

/**
 * Settings › Appearance › Home style: New (as it comes: Home as one panel, the profile's welcome and a bar of icons at the
 * top, a big spotlight card with the next titles peeking either side, then Continue watching, Live now and Recommended
 * for you: LoungePage), Editorial (the family's other film app's rows, the title the remote is on growing into a big
 * picture, and a big carousel on Movies and TV Shows) or Classic (one big card at a time on Home; Movies and TV Shows with
 * their lists as pills, as 2.0 had them). New keeps Movies and TV Shows as Editorial has them. Read as each of those
 * screens is made; the screens start again in a new choice.
 */
public final class HomeStyle {
    private HomeStyle() {}

    public static final int EDITORIAL = 0, CLASSIC = 1, NEW = 2;
    public static final String[] NAMES = {"Editorial", "Classic", "New"};
    public static final String ABOUT = "New: one panel with a big spotlight card, then Continue watching, Live now and Recommended "
            + "for you. Editorial: rows of films and shows, the one you're on growing into a big picture. Classic: one big card "
            + "at a time. Movies and TV Shows keep Editorial's rows with New. The screens start again in it.";

    /** The style chosen (NEW as it comes): read as a screen is made, never while drawing. */
    public static int get(Context c) {
        return PlayerPrefs.clamp(Look.prefs(c).getInt("home_style", NEW), 0, 2);
    }

    /** Movies and TV Shows (and Home in Editorial) drawn as Editorial: every style but Classic. */
    public static boolean editorial(Context c) {
        return get(c) != CLASSIC;
    }

    /** Home drawn as the New page (LoungePage). */
    public static boolean fresh(Context c) {
        return get(c) == NEW;
    }

    public static void set(Context c, int v) {
        Look.prefs(c).edit().putInt("home_style", PlayerPrefs.clamp(v, 0, 2)).apply();
    }
}
