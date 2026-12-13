package com.gathin.homefieldtv.prefs;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Settings › Appearance › Ambient mode: after how many minutes with the remote resting the ambient screen comes (Off as it
 * comes, so nothing changes until it is chosen), and the city its weather is for (none: no weather). Kept on this TV only.
 */
public final class AmbientPrefs {
    private AmbientPrefs() {}

    public static final String[] MINUTE_NAMES = {"Off", "5 minutes", "10 minutes", "15 minutes", "30 minutes"};

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("ambient", Context.MODE_PRIVATE);
    }

    /** The minutes before the ambient screen comes (0: Off). */
    public static int minutes(Context c) {
        return prefs(c).getInt("minutes", 0);
    }

    public static void setMinutes(Context c, int minutes) {
        prefs(c).edit().putInt("minutes", Math.max(0, minutes)).apply();
    }

    /** The weather's city as the family chose it ("Millbrook, Hampshire, United Kingdom"); "" for none. */
    public static String city(Context c) {
        return prefs(c).getString("city", "");
    }

    public static boolean hasCity(Context c) {
        return !city(c).isEmpty();
    }

    public static double lat(Context c) {
        return Double.longBitsToDouble(prefs(c).getLong("lat", 0L));
    }

    public static double lon(Context c) {
        return Double.longBitsToDouble(prefs(c).getLong("lon", 0L));
    }

    /** The city's name alone, for the ambient screen's weather ("Millbrook"). */
    public static String cityName(Context c) {
        String s = city(c);
        int comma = s.indexOf(',');
        return comma > 0 ? s.substring(0, comma) : s;
    }

    public static void setCity(Context c, String line, double lat, double lon) {
        prefs(c).edit().putString("city", line == null ? "" : line).putLong("lat", Double.doubleToRawLongBits(lat))
                .putLong("lon", Double.doubleToRawLongBits(lon)).apply();
    }

    public static void clearCity(Context c) {
        prefs(c).edit().remove("city").remove("lat").remove("lon").apply();
    }
}
