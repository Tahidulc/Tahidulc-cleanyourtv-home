package com.gathin.homefieldtv;

import android.content.Context;

import com.gathin.broadcast.MatchArt;
import com.gathin.broadcast.PicSources;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Squad;

/**
 * A football match's own picture where the app shows a game whole (a kick-off reminder's card): MatchArt's, the two
 * clubs' kit colours either side of a split with their crests large, the competition's icon and the kick-off; or, where
 * both clubs' squads give a cut-out photo (ESPN's head and shoulders, as the club's page has them), one featured player
 * of each club over his side, the crests small by the "v". Drawn by Pics as any made-up picture (PicSources.match), once
 * a match and a size, kept with the other pictures; the crests and photos are the feeds', read at the time, never kept
 * in the app.
 */
final class MatchPicture {
    private MatchPicture() {}

    /** Pure: the game's picture's address (crests only when the players are "" or null). */
    static String url(Game g, long kickoff, String homePlayer, String awayPlayer) {
        if (g == null) return "";
        int[] kits = MatchArt.kits(Squad.colour(g.homeColor), Squad.colour(g.awayColor), Squad.colour(g.awayAlt));
        String ko = kickoff > 0 ? LiveText.hm(kickoff) : g.kickoff > 0 ? LiveText.hm(g.kickoff) : "";
        boolean both = homePlayer != null && !homePlayer.isEmpty() && awayPlayer != null && !awayPlayer.isEmpty();
        return PicSources.match(nz(g.homeLogo), nz(g.awayLogo), kits[0], kits[1], nz(g.leagueLogo), ko, both ? homePlayer : "",
                both ? awayPlayer : "");
    }

    /**
     * Pure: the club's featured player for the picture: a forward first, then a midfielder, then anyone, with a cut-out
     * photo (ESPN's head and shoulders, or a source's that isn't a face alone), the lowest shirt number among them
     * (the 7, 9, 10 and 11 the stars wear); "" when none has one.
     */
    static String featured(Squad s) {
        if (s == null) return "";
        for (int line : new int[]{Squad.FWD, Squad.MID, -1}) {
            Squad.Person best = null;
            int bestNo = Integer.MAX_VALUE;
            for (Squad.Person p : s.players) {
                if (line >= 0 && p.line != line) continue;
                if (cutOut(p).isEmpty()) continue;
                int no = number(p.number);
                if (best == null || no < bestNo) {
                    best = p;
                    bestNo = no;
                }
            }
            if (best != null) return cutOut(best);
        }
        return "";
    }

    /** Pure: his cut-out photo's address: ESPN's head and shoulders, else a source's that isn't a face alone; "" none. */
    static String cutOut(Squad.Person p) {
        if (p == null) return "";
        if (p.espn != null && !p.espn.isEmpty()) return p.espn;
        return !p.face && p.photo != null ? p.photo : "";
    }

    private static int number(String n) {
        try {
            int v = Integer.parseInt(n == null ? "" : n.trim());
            return v > 0 ? v : 99;
        } catch (NumberFormatException e) {
            return 99;
        }
    }

    /**
     * Each club's featured player {home, away} for the game, from its squad (Squad.read: FotMob's, with ESPN's photos;
     * kept a while), or null when either has none (the picture keeps its crests). Off the main thread; never in Light.
     */
    static String[] players(Context c, Game g) {
        if (g == null || Motion.light()) return null;
        String home = featured(Squad.read(c, Squad.Club.of(g, false)));
        if (home.isEmpty()) return null;
        String away = featured(Squad.read(c, Squad.Club.of(g, true)));
        return away.isEmpty() ? null : new String[]{home, away};
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
