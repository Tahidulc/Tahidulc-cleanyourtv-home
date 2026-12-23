package com.gathin.homefieldtv.prefs;

import android.content.Context;

/**
 * Settings › Appearance › Home style: Cover (as it comes: one big picture of tonight's film, series or game with its
 * buttons, a strip of four tiles under it, and the Matchday panel in the picture's place while one of the family's clubs
 * plays: FrontPage), New (Home as one panel, the profile's welcome and a bar of icons at the
 * top, a big spotlight card with the next titles peeking either side, then Continue watching, Live now and Recommended
 * for you: LoungePage), Editorial (the family's other film app's rows, the title the remote is on growing into a big
 * picture, and a big carousel on Movies and TV Shows) or Classic (one big card at a time on Home; Movies and TV Shows with
 * their lists as pills, as 2.0 had them). Cover and New keep Movies and TV Shows as Editorial has them. Read as each of
 * those screens is made; the screens start again in a new choice.
 */
public final class HomeStyle {
    private HomeStyle() {}

    public static final int EDITORIAL = 0, CLASSIC = 1, NEW = 2, COVER = 3;
    public static final String[] NAMES = {"Editorial", "Classic", "New", "Cover"};
    public static final String ABOUT = "Cover: one big picture of tonight's film, series or game, four tiles under it, and "
            + "Matchday when your clubs play. New: one panel with a big spotlight card, then Continue watching, Live now and Recommended "
            + "for you. Editorial: rows of films and shows, the one you're on growing into a big picture. Classic: one big card "
            + "at a time. Movies and TV Shows keep Editorial's rows with Cover and New. The screens start again in it.";

    private static final String KEY = "home_style";
    /** Set once the Cover has been shown as the family asked for it (or a style has been chosen since). */
    private static final String ONCE = "home_style_cover_once";

    /**
     * The style chosen (COVER as it comes): read as a screen is made, never while drawing. The family asked for the
     * Cover, so the first start of the version that brought it shows it once, whatever was picked before; a style chosen
     * after that is kept.
     */
    public static int get(Context c) {
        android.content.SharedPreferences p = Look.prefs(c);
        if (!p.getBoolean(ONCE, false)) {
            p.edit().putBoolean(ONCE, true).putInt(KEY, COVER).apply();
            return COVER;
        }
        return PlayerPrefs.clamp(p.getInt(KEY, COVER), 0, 3);
    }

    /** Movies and TV Shows (and Home in Editorial) drawn as Editorial: every style but Classic. */
    public static boolean editorial(Context c) {
        return get(c) != CLASSIC;
    }

    /** Home drawn as the New page (LoungePage). */
    public static boolean fresh(Context c) {
        return get(c) == NEW;
    }

    /** Home drawn as the Cover (FrontPage). */
    public static boolean cover(Context c) {
        return get(c) == COVER;
    }

    public static void set(Context c, int v) {
        Look.prefs(c).edit().putInt(KEY, PlayerPrefs.clamp(v, 0, 3)).putBoolean(ONCE, true).apply();
    }
}
