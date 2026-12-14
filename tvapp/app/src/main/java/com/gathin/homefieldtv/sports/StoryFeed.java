package com.gathin.homefieldtv.sports;

import org.json.JSONArray;

/**
 * What the story cards (com.gathin.broadcast.Stories) take from FotMob for the board's game: its shots as given (the
 * goal's place and expected goals), its home side's id, its player of the match. From the read every scoreboard shares
 * (FotMob.forGame: at most once a minute), never a read of its own. Off the main thread.
 */
public final class StoryFeed {
    private StoryFeed() { }

    /** One read's part for the cards. */
    public static final class Read {
        public JSONArray shots;
        public int homeTeamId;
        /** {name, team, rating, id}; null until FotMob names one. */
        public String[] potm;
    }

    /** The game's part now (null when FotMob does not have the game). */
    public static Read read(Game g) {
        if (g == null || g.id == null) return null;
        FotMob.Match m = FotMob.forGame(g.id, g.homeName, g.awayName, g.kickoff);
        if (m == null) return null;
        Read r = new Read();
        r.shots = m.shotsRaw;
        r.homeTeamId = m.homeTeamId;
        r.potm = m.potm == null ? null : m.potm.clone();
        return r;
    }
}
