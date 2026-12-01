package com.gathin.tvhomephone.captions;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * What the family chose for the automatic subtitles beside their look and size: each speaker in their own colour (with a
 * dash where the speaker changes), and the timing (the words a little earlier or later against the picture, up to a
 * second either way). Kept on this device.
 */
public final class CaptionPrefs {
    private CaptionPrefs() {}

    private static final String PREFS = "captions";
    /** The timing choices, in ms: negative is earlier, positive later. */
    public static final int[] TIMINGS = {-1000, -750, -500, -250, 0, 250, 500, 750, 1000};
    public static final int MAX_MS = 1000;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Each speaker in their own colour (on unless switched off). */
    public static boolean speakerColours(Context c) {
        return prefs(c).getBoolean("speaker_colours", true);
    }

    public static void setSpeakerColours(Context c, boolean on) {
        prefs(c).edit().putBoolean("speaker_colours", on).apply();
    }

    /** The timing in ms, within a second either way (0 as it starts). */
    public static int timingMs(Context c) {
        return clamp(prefs(c).getInt("timing_ms", 0));
    }

    public static void setTimingMs(Context c, int ms) {
        prefs(c).edit().putInt("timing_ms", clamp(ms)).apply();
    }

    public static int clamp(int ms) {
        return Math.max(-MAX_MS, Math.min(MAX_MS, ms));
    }

    /** The timing in words: "As spoken", "0.5 s later", "0.25 s earlier". */
    public static String timingWords(int ms) {
        if (ms == 0) return "As spoken";
        String s = Math.abs(ms) % 1000 == 0 ? String.valueOf(Math.abs(ms) / 1000)
                : String.format(java.util.Locale.UK, "%s", Math.abs(ms) / 1000.0);
        return s + " s " + (ms < 0 ? "earlier" : "later");
    }
}
