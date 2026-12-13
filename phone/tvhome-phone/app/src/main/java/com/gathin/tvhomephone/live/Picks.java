package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Live TV's favourites ("Your channels", in the family's own order) and the channels watched last, on this phone only
 * (by channel key).
 */
final class Picks {
    private Picks() {}

    private static final String PREFS = "live_picks";
    private static final int RECENT_MAX = 12;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** A key for the TV profile this phone follows (sync.TvProfile: "fav", "fav@sam"). */
    private static String own(Context c, String base) {
        return com.gathin.tvhomephone.sync.TvProfile.key(c, base);
    }

    static Set<String> favourites(Context c) {
        return new HashSet<>(prefs(c).getStringSet(own(c, "fav"), new HashSet<>()));
    }

    /** Whether a channel is a favourite: by its key, or (one row per channel) any of its versions'. */
    static boolean isFavourite(Context c, String key) {
        Set<String> f = prefs(c).getStringSet(own(c, "fav"), new HashSet<>());
        if (f.isEmpty() || key == null) return false;
        if (f.contains(key)) return true;
        for (String k : Library.get(c).familyKeys(key)) if (f.contains(k)) return true;
        return false;
    }

    /**
     * Turns a favourite on or off; true when it is now one. A new favourite goes to the end of the order; one taken off
     * goes with every one of its versions' keys.
     */
    static boolean toggle(Context c, String key) {
        Set<String> f = favourites(c);
        boolean on = !isFavourite(c, key);
        List<String> o = order(c);
        if (on) {
            f.add(key);
            o.remove(key);
            o.add(key);
        } else {
            for (String k : Library.get(c).familyKeys(key)) {
                f.remove(k);
                o.remove(k);
            }
        }
        prefs(c).edit().putStringSet(own(c, "fav"), f).putString(own(c, "fav_order"), new JSONArray(o).toString()).apply();
        Library.get(c).picksChanged();
        return on;
    }

    /** The favourites in the order they were put in (or dragged to); any without a place yet are not in it. */
    static List<String> order(Context c) {
        Set<String> f = favourites(c);
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(own(c, "fav_order"), "[]"));
            for (int i = 0; i < a.length(); i++) {
                String k = a.getString(i);
                if (f.contains(k) && !out.contains(k)) out.add(k);
            }
        } catch (org.json.JSONException ignored) {
            // no order yet
        }
        return out;
    }

    /** The favourites' new order (from Manage favourites). */
    static void setOrder(Context c, List<String> keys) {
        prefs(c).edit().putString(own(c, "fav_order"), new JSONArray(keys).toString()).apply();
        Library.get(c).picksChanged();
    }

    static List<String> recent(Context c) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(own(c, "recent"), "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (org.json.JSONException ignored) {
            // none yet
        }
        return out;
    }

    static void watched(Context c, String key) {
        List<String> r = recent(c);
        r.remove(key);
        r.add(0, key);
        while (r.size() > RECENT_MAX) r.remove(r.size() - 1);
        prefs(c).edit().putString(own(c, "recent"), new JSONArray(r).toString()).apply();
        Library.get(c).picksChanged();
    }

    static void clear(Context c) {
        prefs(c).edit().clear().apply();
    }

    /** The favourites as another of the family's devices has them, in their order (sync); null leaves them. */
    static void replace(Context c, List<String> favourites, List<String> recent) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (favourites != null) {
            e.putStringSet(own(c, "fav"), new HashSet<>(favourites)).putString(own(c, "fav_order"), new JSONArray(favourites).toString());
        }
        if (recent != null) {
            List<String> r = new ArrayList<>(recent.subList(0, Math.min(recent.size(), RECENT_MAX)));
            e.putString(own(c, "recent"), new JSONArray(r).toString());
        }
        e.apply();
        Library.get(c).picksChanged();
    }
}
