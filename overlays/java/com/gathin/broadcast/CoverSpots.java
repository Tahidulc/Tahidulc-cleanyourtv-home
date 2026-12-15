package com.gathin.broadcast;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The logo covers lined up, kept on the device (each app its own, not synced): one place per channel, shared by its
 * versions (its HD, UHD, FHD, backup and VIP copies and its +1 are one channel by PicVersions.identity, the programme
 * pictures' identity), and the switch for all of them (Settings: "Logo covers", on as it comes; it only matters where a
 * cover was lined up), and "only during matches" (off as it comes: the covers then show only while a live match is on
 * the channel, as the picture has it; synced with the other devices as SYNC_MATCHES, unlike the places).
 */
public final class CoverSpots {
    private CoverSpots() {}

    static final String PREFS = "logo_covers", ON = "on", SPOT = "spot:";
    /** Only during matches: its key in PREFS, and its name between the devices (SYNC.md). */
    public static final String FILE = PREFS, MATCHES = "matches_only", SYNC_MATCHES = "board.cover.matches";

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Pure: the channel's identity for its cover: its versions' one (PicVersions), else its own key; "" for none. */
    public static String id(String name, String key) {
        String id = name == null || name.isEmpty() ? "" : PicVersions.identity(name);
        if (id != null && !id.isEmpty()) return id;
        return key == null ? "" : "key:" + key;
    }

    /** Whether the covers lined up show (Settings' switch). */
    public static boolean on(Context c) {
        return prefs(c).getBoolean(ON, true);
    }

    public static void setOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(ON, on).apply();
    }

    /** Whether the covers show only while a live match is on the channel (off: whenever the channel plays). */
    public static boolean matchesOnly(Context c) {
        return prefs(c).getBoolean(MATCHES, false);
    }

    public static void setMatchesOnly(Context c, boolean on) {
        prefs(c).edit().putBoolean(MATCHES, on).apply();
    }

    /**
     * Pure: whether a channel's cover shows: being lined up always; else one lined up, the covers on, the picture clear
     * (shows), and, with only during matches on, a live match on the channel as the picture has it (kick-off to full
     * time, half time, extra time and penalties too).
     */
    public static boolean wanted(boolean aligning, boolean hasSpot, boolean on, boolean shows, boolean matchesOnly, boolean matchOn) {
        return aligning || hasSpot && on && shows && (!matchesOnly || matchOn);
    }

    /** The channel's cover's place, or null when it has none. */
    public static CoverSpot get(Context c, String id) {
        if (id == null || id.isEmpty()) return null;
        return CoverSpot.of(prefs(c).getString(SPOT + id, null));
    }

    public static void put(Context c, String id, CoverSpot spot) {
        if (id == null || id.isEmpty() || spot == null) return;
        prefs(c).edit().putString(SPOT + id, spot.text()).apply();
    }

    /** The channel's cover off (Remove logo cover). */
    public static void remove(Context c, String id) {
        if (id == null || id.isEmpty()) return;
        prefs(c).edit().remove(SPOT + id).apply();
    }
}
