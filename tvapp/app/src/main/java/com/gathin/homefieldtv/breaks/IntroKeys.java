package com.gathin.homefieldtv.breaks;

import com.gathin.broadcast.CompBug;

/**
 * Pure: the break intro's name for a competition (BreakIntros): the competition of the match on the scoreboard, as the
 * board knows it for its colours (CompBug.forGame, by the scores' slug, else by its name), to the name its video is kept
 * under (pl.mp4, ucl.mp4 ...). A competition with no intro of its own has none: nothing plays for it.
 */
public final class IntroKeys {
    private IntroKeys() {}

    /** Every competition an intro can be kept for, by its file's name. */
    public static final String[] KEYS = {"pl", "ucl", "uel", "uecl", "laliga", "seriea", "bundesliga", "facup"};
    /** "Play intro now" with no match on the board (or one with no intro of its own): the Premier League's. */
    public static final String FALLBACK = "pl";

    /** The intro's name for the game's competition (its scores' slug and name), or null for none. */
    public static String of(String slug, String name) {
        return of(CompBug.forGame(slug, name));
    }

    /** The intro's name for a competition (FALLBACK for one with none of its own), or null for no competition. */
    public static String of(CompBug.Kind k) {
        if (k == null) return null;
        switch (k) {
            case PL: case PL_US: return "pl";
            case UCL: return "ucl";
            case UEL: return "uel";
            case UECL: return "uecl";
            case LALIGA: return "laliga";
            case SERIEA: return "seriea";
            case BUNDESLIGA: return "bundesliga";
            case FACUP: return "facup";
            // a competition with no intro of its own (the League Cup, the EFL, others): one of those made stands in
            default: return FALLBACK;
        }
    }
}
