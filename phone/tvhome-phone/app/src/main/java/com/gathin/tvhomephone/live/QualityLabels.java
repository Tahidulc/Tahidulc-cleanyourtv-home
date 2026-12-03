package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * How the picture's quality reads in its box, as the TVs have it (Homefield TV's Settings › Playback › Picture ›
 * Quality labels): its lines ("2160p", "1080p", "720p", "576p": as it comes) or its name (UHD, FHD, HD, SD), every one a
 * plain box of words alike, one choice for all of them (the family: "for 2160p content, it should show UHD on the badges
 * when I pick the FHD/HD option"). Live TV settings › How it plays › Quality labels; kept on the phone.
 */
public final class QualityLabels {
    private QualityLabels() {}

    private static final String PREFS = "quality_labels";
    /** Names (UHD, FHD, HD, SD) in place of lines. */
    static volatile boolean names;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The choice read (the app starting); before there was one, names when either of the old two was names. */
    public static void load(Context c) {
        names = names(prefs(c));
    }

    /** Pure but for the prefs: as kept, else from the old two (HD's and 4K's, either on names: names). */
    static boolean names(SharedPreferences p) {
        if (p.contains("names")) return p.getBoolean("names", false);
        return p.getBoolean("hd_names", false) || p.getBoolean("uhd_names", false);
    }

    /** Quality labels chosen: names when on, else lines; the old two let go. */
    static void setNames(Context c, boolean on) {
        names = on;
        prefs(c).edit().putBoolean("names", on).remove("hd_names").remove("uhd_names").apply();
    }

    /**
     * Pure: the picture's mark for its quality as the stream's tags say it ("4K", "1080p", "720p", "1080i", "SD", "" with
     * hd for HD not known more closely): with lines 2160p, 1080p, 720p, 1080i, 576p, 720p (another height as it is:
     * "900p"); with names UHD, FHD, HD, SD (any height by its class: from 1500 UHD (a scope 4K film, 1600), from 900 FHD, from 650 HD); null when
     * nothing is known (its words then).
     */
    static String label(String video, boolean hd, boolean names) {
        String v = video == null ? "" : video.trim();
        String u = v.toUpperCase(Locale.ROOT);
        int lines;
        if (u.equals("4K") || u.equals("UHD") || u.equals("2160P")) lines = 2160;
        else if (u.equals("FHD")) lines = 1080;
        else if (u.equals("HD")) lines = 720;
        else if (u.equals("SD")) lines = 576;
        else if (v.isEmpty()) lines = hd ? 720 : 0;
        else if (u.matches("\\d{3,4}[PI]")) lines = Integer.parseInt(u.substring(0, u.length() - 1));
        else lines = 0;
        if (lines <= 0) return null;
        if (names) return lines >= 1500 ? "UHD" : lines >= 1300 ? "QHD" : lines >= 900 ? "FHD" : lines >= 650 ? "HD" : "SD";
        return u.matches("\\d{3,4}[PI]") ? u.toLowerCase(Locale.ROOT) : lines + "p";
    }

    /** As Settings has it now. */
    static String label(String video, boolean hd) {
        return label(video, hd, names);
    }
}
