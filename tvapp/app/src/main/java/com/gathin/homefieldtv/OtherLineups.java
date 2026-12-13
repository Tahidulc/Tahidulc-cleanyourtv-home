package com.gathin.homefieldtv;

import android.graphics.Bitmap;

import com.gathin.broadcast.LineupsBar;
import com.gathin.broadcast.TilesBoard;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;

import java.util.ArrayList;
import java.util.List;

/**
 * The line-ups' bar's data (LineupsBar.Data) made one way for every game: the game being watched (its board's own ESPN
 * elevens) and another game whose line-ups the launcher hands over (its elevens read from ESPN here, its crests and
 * colours as the launcher sent them, its competition's colours on the tab), so both show in the same line-ups, same size,
 * same photos and same behaviour; only the teams differ. FotMob's rows for either game give its players' FotMob ids (more
 * photos by id) and its captains.
 */
final class OtherLineups {
    private OtherLineups() {}

    /** Both sides as the bar shows them. Pure but for the pictures handed in. */
    static LineupsBar.Data data(String homeName, String homeShape, List<String[]> home, TilesBoard.Kit homeKit, Bitmap homeCrest,
                                String awayName, String awayShape, List<String[]> away, TilesBoard.Kit awayKit, Bitmap awayCrest,
                                String kickoff, Bitmap compIcon) {
        LineupsBar.Data d = new LineupsBar.Data();
        d.home = LineupsBar.team(homeName, homeShape, home, homeKit, homeCrest);
        d.away = LineupsBar.team(awayName, awayShape, away, awayKit, awayCrest);
        d.kickoff = kickoff == null ? "" : kickoff;
        d.compIcon = compIcon;
        return d;
    }

    /** Every player of both line-ups (starters and subs) as one line each side: what the photos are fetched for ahead of time. */
    static LineupsBar.Data everyone(String homeClub, List<String[]> home, String awayClub, List<String[]> away) {
        LineupsBar.Data d = new LineupsBar.Data();
        d.home = all(homeClub, home);
        d.away = all(awayClub, away);
        return d;
    }

    private static LineupsBar.Team all(String club, List<String[]> rows) {
        LineupsBar.Team t = new LineupsBar.Team();
        t.name = club == null ? "" : club;
        List<LineupsBar.Player> line = new ArrayList<>();
        if (rows != null) for (String[] p : rows) {
            if (p == null) continue;
            LineupsBar.Player pl = new LineupsBar.Player();
            pl.fullName = at(p, Espn.P_NAME);
            pl.name = at(p, Espn.P_SHORT).isEmpty() ? pl.fullName : at(p, Espn.P_SHORT);
            pl.espnId = at(p, Espn.P_ID);
            pl.number = at(p, Espn.P_NUMBER);
            pl.club = t.name;
            line.add(pl);
        }
        t.lines.add(line);
        return t;
    }

    private static String at(String[] p, int i) {
        return p != null && p.length > i && p[i] != null ? p[i].trim() : "";
    }

    /** Pure: both sides have their eleven (what the bar needs). */
    static boolean full(List<String[]> home, List<String[]> away) {
        return starters(home) >= 11 && starters(away) >= 11;
    }

    static int starters(List<String[]> side) {
        int n = 0;
        if (side != null) for (String[] p : side) if ("1".equals(at(p, Espn.P_STARTER))) n++;
        return n;
    }

    /** Pure: an ESPN league's slug for a game id among today's games ("all" when it is not among them: ESPN answers that too). */
    static String slugFor(List<Game> games, String id) {
        if (games != null && id != null) for (Game g : games) if (g != null && id.equals(g.id) && g.slug != null && !g.slug.isEmpty()) return g.slug;
        return "all";
    }

    /**
     * Another game's line-ups for the bar, off the main thread: its elevens and formations from ESPN, its names and crests
     * and colours from the launcher's alert (its title "Home v Away · 20:00"); null when ESPN has not both elevens yet.
     */
    static LineupsBar.Data forGame(String slug, String gameId, String title, int homeColour, int awayColour, Bitmap homeCrest,
                                   Bitmap awayCrest) {
        Espn.Summary s = Espn.summary(slug, gameId, 60_000L);
        if (!full(s.homeLineup, s.awayLineup)) return null;
        String[] names = names(title);
        LineupsBar.Data d = data(names[0], s.homeFormation, s.homeLineup, TilesBoard.orPlain(null, homeColour, true), homeCrest,
                names[1], s.awayFormation, s.awayLineup, TilesBoard.orPlain(null, awayColour, false), awayCrest, names[2], null);
        // its own competition's colours on the tab, and FotMob's ids and captains for its players
        d.compSlug = "all".equals(slug) || slug == null ? "" : slug;
        d.fotmob = fotmob(gameId, names[0], names[1], 0L);
        return d;
    }

    /** Where a game's FotMob line-up rows come from (LineupsBar.Rows: read off the main thread, when the photos are fetched). */
    static LineupsBar.Rows fotmob(String gameId, String home, String away, long kickoff) {
        if (gameId == null || home == null || home.isEmpty() || away == null || away.isEmpty()) return null;
        return () -> com.gathin.homefieldtv.sports.FotMob.lineupRows(gameId, home, away, kickoff);
    }

    /** Pure: the launcher's line-ups title "Home v Away · 20:00" as {home, away, kick-off} ("" for any part missing). */
    static String[] names(String title) {
        String t = title == null ? "" : title.trim(), ko = "";
        int dot = t.lastIndexOf(" · ");
        if (dot >= 0) {
            ko = t.substring(dot + 3).trim();
            t = t.substring(0, dot).trim();
        }
        int v = t.indexOf(" v ");
        if (v < 0) return new String[]{t, "", ko};
        return new String[]{t.substring(0, v).trim(), t.substring(v + 3).trim(), ko};
    }
}
