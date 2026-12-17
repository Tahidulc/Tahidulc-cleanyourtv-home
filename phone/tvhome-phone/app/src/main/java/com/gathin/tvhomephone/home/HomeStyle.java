package com.gathin.tvhomephone.home;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Settings' Appearance › Home style: New (the spotlight Home, NewHomeFragment; as it comes) or Classic (the glass Home
 * as it was, HomeFragment). Read when the Home tab's page is made, so a change shows the next time Home opens.
 */
public final class HomeStyle {
    private HomeStyle() {}

    public static final int NEW = 0, CLASSIC = 1;
    static final String PREFS = "home_style", KEY = "style";

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The choice: NEW unless Classic was picked. */
    public static int get(Context c) {
        return clamp(prefs(c).getInt(KEY, NEW));
    }

    public static boolean classic(Context c) {
        return get(c) == CLASSIC;
    }

    public static void set(Context c, int style) {
        prefs(c).edit().putInt(KEY, clamp(style)).apply();
    }

    /** Pure: an unknown value is the new Home. */
    static int clamp(int s) {
        return s == CLASSIC ? CLASSIC : NEW;
    }
}
