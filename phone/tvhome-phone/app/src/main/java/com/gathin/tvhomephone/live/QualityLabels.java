package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * How the picture's quality reads in its box, as the TVs have it (Homefield TV's Settings › Playback › Picture): its
 * lines ("1080p", "720p", "576p", "2160p": as it comes) or its name (the HD 1080p, HD 720p, HD and SD logos; 4K's
 * logo), the HD qualities and 4K each their own choice (Live TV › How it plays: HD quality label, 4K quality label).
 * Kept on the phone.
 */
public final class QualityLabels {
    private QualityLabels() {}

    private static final String PREFS = "quality_labels";
    /** Names in place of lines: for the HD qualities (1080p, 720p, HD, SD), for 4K. */
    static volatile boolean hdNames, uhdNames;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The choices read (the app starting). */
    public static void load(Context c) {
        SharedPreferences p = prefs(c);
        hdNames = p.getBoolean("hd_names", false);
        uhdNames = p.getBoolean("uhd_names", false);
    }

    static void setHdNames(Context c, boolean on) {
        hdNames = on;
        prefs(c).edit().putBoolean("hd_names", on).apply();
    }

    static void setUhdNames(Context c, boolean on) {
        uhdNames = on;
        prefs(c).edit().putBoolean("uhd_names", on).apply();
    }

    /**
     * Pure: the picture's lines for its quality as the stream's tags say it ("4K", "1080p", "720p", "1080i", "SD", ""
     * with hd for HD not known more closely): 2160p, 1080p, 720p, 1080i, 576p, 720p; another height as it is ("900p");
     * null when names are chosen for its kind, or nothing is known (its name or logo then, as before).
     */
    static String lines(String video, boolean hd, boolean hdNames, boolean uhdNames) {
        String v = video == null ? "" : video.trim();
        String u = v.toUpperCase(Locale.ROOT);
        if (u.equals("4K") || u.equals("UHD") || u.equals("2160P")) return uhdNames ? null : "2160p";
        if (hdNames) return null;
        if (v.isEmpty()) return hd ? "720p" : null;
        if (u.equals("FHD")) return "1080p";
        if (u.equals("HD")) return "720p";
        if (u.equals("SD")) return "576p";
        if (u.matches("\\d{3,4}[PI]")) return u.toLowerCase(Locale.ROOT);
        return null;
    }

    /** As Settings has it now. */
    static String lines(String video, boolean hd) {
        return lines(video, hd, hdNames, uhdNames);
    }
}
