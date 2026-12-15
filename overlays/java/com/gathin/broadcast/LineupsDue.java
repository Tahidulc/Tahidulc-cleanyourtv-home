package com.gathin.broadcast;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * When the line-ups come up, as the TV launcher has them (its GoalWatchService: the kick-off reminder with the line-up
 * card), for all three apps: once a game, in the last fifteen minutes before kick-off (the first look inside them; never
 * after kick-off), for every Premier League, FA Cup and EFL Cup game, every game of Barcelona, Real Madrid and England,
 * and the Champions League games an English club plays in. Homefield TV and the phone show them only with their
 * scoreboard switched on and up over the picture (shows): with it off, the launcher's own notifications over apps have
 * them (AlertRoute: no claim, so nothing is handed over). Pure, for the three apps' tests.
 */
public final class LineupsDue {
    private LineupsDue() {}

    /** How long before kick-off they come (the launcher's REMIND_MS). */
    public static final long REMIND_MS = 15 * 60_000L;
    /** The competitions every game of which has them (ESPN's short names), and their slugs. */
    static final Set<String> CUPS = new HashSet<>(Arrays.asList("PL", "FA CUP", "EFL CUP"));
    static final Set<String> CUP_SLUGS = new HashSet<>(Arrays.asList("eng.1", "eng.fa", "eng.league_cup"));
    /** Barcelona, Real Madrid and England (ESPN's ids): every game of theirs has them. */
    public static final Set<String> TEAMS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList("83", "86", "448")));

    /** The Premier League's clubs as seen in the games read (their ESPN ids), for the Champions League's. */
    private static final Set<String> ENGLISH = Collections.synchronizedSet(new HashSet<>());

    /** A game read: a Premier League one's clubs are kept as English (for the Champions League games). */
    public static void seen(String slug, String league, String homeId, String awayId) {
        if (!"eng.1".equals(slug) && !"PL".equals(league)) return;
        if (homeId != null && !homeId.isEmpty()) ENGLISH.add(homeId);
        if (awayId != null && !awayId.isEmpty()) ENGLISH.add(awayId);
    }

    /** The English clubs seen so far (a copy). */
    public static Set<String> english() {
        synchronized (ENGLISH) {
            return new HashSet<>(ENGLISH);
        }
    }

    /** Forgotten (the tests). */
    static void forget() {
        ENGLISH.clear();
    }

    /**
     * Pure: whether a game has its line-ups shown, as the launcher's lineupGame: its competition (league, ESPN's short
     * name, or slug), its clubs (ESPN's ids), the Premier League's clubs known (english) for a Champions League game.
     */
    public static boolean game(String league, String slug, String homeId, String awayId, Set<String> english) {
        if (league != null && CUPS.contains(league) || slug != null && CUP_SLUGS.contains(slug)) return true;
        if (homeId != null && TEAMS.contains(homeId) || awayId != null && TEAMS.contains(awayId)) return true;
        if ("UCL".equals(league) || "uefa.champions".equals(slug)) {
            return english != null && (homeId != null && english.contains(homeId) || awayId != null && english.contains(awayId));
        }
        return false;
    }

    /** As game(), with the English clubs seen so far. */
    public static boolean game(String league, String slug, String homeId, String awayId) {
        return game(league, slug, homeId, awayId, english());
    }

    /** Pure: whether they are due with untilKickoff ms to go (on the picture's clock for the game watched): the last 15 minutes. */
    public static boolean due(long untilKickoff) {
        return untilKickoff > 0 && untilKickoff <= REMIND_MS;
    }

    /** Pure: how long to wait before they are due (0: due now or past; never negative). */
    public static long waitFor(long untilKickoff) {
        return Math.max(0L, untilKickoff - REMIND_MS);
    }

    /**
     * Pure: whether Homefield TV or the phone shows the line-ups now: its scoreboard switched on (boardOn) and up over
     * the picture (boardUp), its line-ups switch on, and the family's kick-off and line-ups switch (allowed).
     */
    public static boolean shows(boolean boardOn, boolean boardUp, boolean lineupsOn, boolean allowed) {
        return boardOn && boardUp && lineupsOn && allowed;
    }
}
