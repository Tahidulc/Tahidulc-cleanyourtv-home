package com.gathin.homefieldtv.engine;

/**
 * The year a title's pages show, the same on its row's card and on its own page. The playlist's own year comes first
 * (the one the card shows: the name's "(1998)", or the provider's year field, read when the catalogue was); without
 * one, TMDB's (its original release) where it is known, else the year in the provider's release date. A provider's
 * date can be a later or regional release (a film's "1999-..." for its 1998 release), or written in a way the first four
 * letters aren't a year ("26-1-2026"): only a whole four-figure year is ever shown, else nothing.
 */
public final class Years {
    private Years() {}

    /**
     * Pure: the four-figure year in a date as providers write it ("2026-01-05", "05/01/2026", "26-1-2026", "2026"), or ""
     * when there is none ("26-1", "", null). The first one, of 1900 to 2099, standing alone (not inside a longer number).
     */
    public static String ofDate(String date) {
        if (date == null) return "";
        int n = date.length();
        for (int i = 0; i + 4 <= n; i++) {
            if (i > 0 && Character.isDigit(date.charAt(i - 1))) continue;
            if (!(digit(date, i) && digit(date, i + 1) && digit(date, i + 2) && digit(date, i + 3))) continue;
            if (i + 4 < n && Character.isDigit(date.charAt(i + 4))) continue;
            String y = date.substring(i, i + 4);
            if (y.startsWith("19") || y.startsWith("20")) return y;
        }
        return "";
    }

    /** Pure: the year shown for t (its page's details d, null when not known): the card's year, else the release date's. */
    public static String of(Catalog.Title t, Catalog.Details d) {
        String own = t == null || t.year == null ? "" : ofDate(t.year);
        if (!own.isEmpty()) return own;
        return d == null ? "" : ofDate(d.released);
    }

    /**
     * Pure: as of(t, d), with TMDB's years (tmdb: "1998", or a series' "2011–2019"): TMDB's when they begin with the year
     * the card shows (a series' run), or when the playlist has none; else the card's, so the two never disagree.
     */
    public static String of(Catalog.Title t, Catalog.Details d, String tmdb) {
        String own = t == null || t.year == null ? "" : ofDate(t.year);
        String x = tmdb == null ? "" : tmdb.trim();
        if (!x.isEmpty() && !ofDate(x).isEmpty() && (own.isEmpty() || x.startsWith(own))) return x;
        if (!own.isEmpty()) return own;
        return d == null ? "" : ofDate(d.released);
    }

    private static boolean digit(String s, int i) {
        char c = s.charAt(i);
        return c >= '0' && c <= '9';
    }
}
