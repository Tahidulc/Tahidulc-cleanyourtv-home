package com.gathin.homefieldtv.engine;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * Skip Intro and Skip Credits learned from the family, kept on this TV per series and season (nothing leaves it):
 *
 * <pre>
 *   the intro     a jump forward of JUMP_MIN to JUMP_MAX within the first EARLY_MS of an episode, at about the same spot
 *                 (NEAR_MS, its start and its end) in two episodes of the same season: that season's intro, offered on
 *                 its other episodes
 *   the credits   where they press Next episode or Skip Credits, as how long before the end it was (in the last
 *                 LATE_MS, past half the episode): that series' credits start, the middle of the last few
 * </pre>
 */
public final class SkipLearn {
    private SkipLearn() {}

    public static final long JUMP_MIN = 30_000L, JUMP_MAX = 150_000L, EARLY_MS = 12 * 60_000L, NEAR_MS = 20_000L,
            LATE_MS = 10 * 60_000L;
    static final int JUMPS_KEPT = 16, ENDS_KEPT = 5;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("skips_learned", Context.MODE_PRIVATE);
    }

    // ---- pure ---------------------------------------------------------------------------------------------------

    /** Pure: a jump that may be past an intro: forward JUMP_MIN to JUMP_MAX, from within the first EARLY_MS. */
    public static boolean intro(long from, long to) {
        long by = to - from;
        return from >= 0 && from <= EARLY_MS && by >= JUMP_MIN && by <= JUMP_MAX;
    }

    /**
     * Pure: the season's intro from its jumps ({episode's hash, from, to} each): two from different episodes at about the
     * same spot, as {from, to} (their middles); null while there aren't.
     */
    public static long[] season(List<long[]> jumps) {
        for (int i = jumps.size() - 1; i >= 0; i--) {
            long[] a = jumps.get(i);
            for (int j = i - 1; j >= 0; j--) {
                long[] b = jumps.get(j);
                if (a[0] == b[0]) continue;
                if (Math.abs(a[1] - b[1]) <= NEAR_MS && Math.abs(a[2] - b[2]) <= NEAR_MS) {
                    return new long[]{(a[1] + b[1]) / 2, (a[2] + b[2]) / 2};
                }
            }
        }
        return null;
    }

    /** Pure: a press of Next or Skip Credits that tells where the credits start: past half, in the last LATE_MS. */
    public static boolean credits(long pos, long duration) {
        return duration > 0 && pos >= duration / 2 && duration - pos <= LATE_MS && duration - pos >= 5_000L;
    }

    /** Pure: the credits' start before the end (ms) from the presses kept: their middle; -1 for none. */
    public static long beforeEnd(List<Long> ends) {
        if (ends.isEmpty()) return -1;
        List<Long> s = new ArrayList<>(ends);
        s.sort(Long::compare);
        return s.get(s.size() / 2);
    }

    // ---- kept --------------------------------------------------------------------------------------------------

    private static String season(String series, int season) {
        return series + "|" + season;
    }

    /** A jump made in an episode (from, to: ms), kept when it may be past an intro. */
    public static void jumped(Context c, String series, int season, String episode, long from, long to) {
        if (series == null || series.isEmpty() || !intro(from, to)) return;
        String key = "j|" + season(series, season);
        List<long[]> js = jumps(prefs(c).getString(key, ""));
        long ep = episode == null ? 0 : episode.hashCode();
        // One per episode: its latest.
        for (int i = js.size() - 1; i >= 0; i--) if (js.get(i)[0] == ep) js.remove(i);
        js.add(new long[]{ep, from, to});
        while (js.size() > JUMPS_KEPT) js.remove(0);
        prefs(c).edit().putString(key, join(js)).apply();
    }

    /** The season's intro learned, {from, to} (ms), or null. */
    public static long[] intro(Context c, String series, int season) {
        if (series == null || series.isEmpty()) return null;
        return season(jumps(prefs(c).getString("j|" + season(series, season), "")));
    }

    /** Next episode or Skip Credits pressed at pos of duration: where the series' credits start, kept when it tells. */
    public static void endPressed(Context c, String series, long pos, long duration) {
        if (series == null || series.isEmpty() || !credits(pos, duration)) return;
        String key = "e|" + series;
        List<Long> ends = ends(prefs(c).getString(key, ""));
        ends.add(duration - pos);
        while (ends.size() > ENDS_KEPT) ends.remove(0);
        StringBuilder b = new StringBuilder();
        for (long e : ends) b.append(b.length() == 0 ? "" : ",").append(e);
        prefs(c).edit().putString(key, b.toString()).apply();
    }

    /** The series' credits learned: how long before the end they start (ms), or -1. */
    public static long creditsBeforeEnd(Context c, String series) {
        if (series == null || series.isEmpty()) return -1;
        return beforeEnd(ends(prefs(c).getString("e|" + series, "")));
    }

    /** Tests: everything learned forgotten (at once). */
    @android.annotation.SuppressLint("ApplySharedPref")
    public static void forget(Context c) {
        prefs(c).edit().clear().commit();
    }

    static List<long[]> jumps(String s) {
        List<long[]> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String p : s.split(";")) {
            String[] f = p.split(":");
            if (f.length != 3) continue;
            try {
                out.add(new long[]{Long.parseLong(f[0]), Long.parseLong(f[1]), Long.parseLong(f[2])});
            } catch (NumberFormatException ignored) {
                // not one of ours
            }
        }
        return out;
    }

    private static String join(List<long[]> js) {
        StringBuilder b = new StringBuilder();
        for (long[] j : js) b.append(b.length() == 0 ? "" : ";").append(j[0]).append(':').append(j[1]).append(':').append(j[2]);
        return b.toString();
    }

    static List<Long> ends(String s) {
        List<Long> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String p : s.split(",")) {
            try {
                out.add(Long.parseLong(p));
            } catch (NumberFormatException ignored) {
                // not one of ours
            }
        }
        return out;
    }
}
