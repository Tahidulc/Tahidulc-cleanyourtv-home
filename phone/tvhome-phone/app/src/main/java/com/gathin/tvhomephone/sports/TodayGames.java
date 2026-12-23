package com.gathin.tvhomephone.sports;

import android.content.Context;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Home's Matchday reads (home.CoverHomeFragment): today's games in the starred clubs' competitions that are switched on,
 * before, during and after (LiveGames.followed keeps only the clubs' own games being played), from the same scoreboard
 * reads the alerts and the scoreboard over the picture use; and the family's channel that has a game, as Coming up finds
 * it. Off the main thread.
 */
public final class TodayGames {
    private TodayGames() {}

    /** Home reads while a game of the family's has its picture: at the scoreboard's own pace. */
    public static final long LIVE_MS = 15_000L;
    /** And otherwise, while Home shows: now and then, to see a game come within its hour. */
    public static final long IDLE_MS = 5 * 60_000L;

    /** Today's games in those competitions, from reads no older than freshMs; empty when no club is starred. */
    public static List<Game> read(Context c, long freshMs) {
        List<Game> out = new ArrayList<>();
        Set<String> teams = Clubs.starred(c);
        if (teams.isEmpty()) return out;
        for (String slug : Watcher.leagues(c, teams)) {
            if (!Competitions.on(c, slug)) continue;
            out.addAll(Espn.scoreboard(slug, LocalDate.now(), freshMs));
        }
        return out;
    }

    /** The family's channel that has the game (ComingUpPhone.channel); "" when none of them has it. */
    public static String channel(Context c, Game g) {
        try {
            String[] ch = ComingUpPhone.channel(g, null, ComingUpPhone.mine(c), true);
            return ch == null || ch[0] == null ? "" : ch[0];
        } catch (RuntimeException e) {
            return "";
        }
    }
}
