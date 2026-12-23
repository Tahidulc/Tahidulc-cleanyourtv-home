package com.gathin.tvhomephone.home;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Settings' Appearance › Home style: Cover (one tall picture of tonight's film or the next game, tiles under it, and the
 * Matchday card when the family's clubs play, CoverHomeFragment; as it comes), New (the spotlight Home, NewHomeFragment)
 * or Classic (the glass Home as it was, HomeFragment). Read when the Home tab's page is made, so a change shows the next
 * time Home opens. The family asked for the Cover: the first start of the version that has it shows it once, whatever
 * was picked before; a choice made after that is kept.
 */
public final class HomeStyle {
    private HomeStyle() {}

    public static final int NEW = 0, CLASSIC = 1, COVER = 2;
    /** The styles in the order Settings offers them. */
    public static final int[] ORDER = {COVER, NEW, CLASSIC};
    static final String PREFS = "home_style", KEY = "style", ONCE = "cover_once";

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The choice: COVER unless another was picked since the Cover came. */
    public static int get(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(ONCE, false)) {
            p.edit().putBoolean(ONCE, true).putInt(KEY, COVER).apply();
            return COVER;
        }
        return clamp(p.getInt(KEY, COVER));
    }

    public static boolean classic(Context c) {
        return get(c) == CLASSIC;
    }

    public static boolean cover(Context c) {
        return get(c) == COVER;
    }

    public static void set(Context c, int style) {
        prefs(c).edit().putInt(KEY, clamp(style)).putBoolean(ONCE, true).apply();
    }

    /** Pure: an unknown value is the Cover. */
    static int clamp(int s) {
        return s == CLASSIC || s == NEW ? s : COVER;
    }

    /** Pure: where a style sits among Settings' choices. */
    public static int place(int style) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == style) return i;
        return 0;
    }
}
