package com.gathin.tvhomephone.live;

import android.content.Context;

import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.FixturePosters;
import com.gathin.tvhomephone.sports.Game;

/**
 * A football game's card poster outside the scoreboard (the Sports page, a game's own page): whether posters are the
 * family's choice, and what one is made from. The same as the scoreboard's own (ScoreBoard.posterInputs), without the
 * line-ups: the clubs' squads pick the players.
 */
public final class PosterInputs {
    private PosterInputs() {}

    /** Whether Card reveal is a poster look (the classic card chosen: no poster anywhere). */
    public static boolean posters(Context c) {
        return FixturePosters.poster(ScoreBoard.cardReveal(c));
    }

    /** Main thread: a game's poster inputs; channel and its logo's address: the family's channel for it, or null. */
    public static FixturePosters.Inputs of(Context c, Game g, String channel, String channelLogo) {
        FixturePosters.Inputs in = new FixturePosters.Inputs();
        in.gameId = g.id;
        in.match = PlayerIntro.match(g);
        in.espnLeague = g.slug == null || g.slug.isEmpty() ? "" : "soccer/" + g.slug;
        in.kind = CompBug.forGame(g.slug, g.leagueName);
        String home = g.homeName, away = g.awayName, id = g.id;
        long kick = g.kickoff;
        in.fotmob = () -> FotMob.matchJson(id, home, away, kick);
        in.look = ScoreBoard.cardReveal(c);
        in.channel = channel == null ? "" : channel;
        in.channelLogoUrl = channelLogo == null ? "" : channelLogo;
        in.city = g.city == null ? "" : g.city;
        return in;
    }
}
