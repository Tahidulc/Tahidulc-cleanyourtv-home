package com.gathin.homefieldtv.sports;

import android.content.Context;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Library;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * What the "Up next" card by the board says (com.gathin.broadcast.UpNextCard): the next game on the channel being watched
 * (its name or its guide naming it at its kick-off, as the board finds its own game: Matching), or a game the family
 * follows live now on another channel (the hub's "Watch on" rows for it: Matching.rows). From the games and the guide
 * already read. Off the main thread.
 */
public final class UpNext {
    private UpNext() {}

    /** At most this many games are looked at for the channel. */
    static final int LOOK_AT = 8;

    /**
     * Pure: the games that could be next on a channel: not started, kicking off after now within within, not the board's
     * own; soonest first.
     */
    public static List<Game> upcoming(List<Game> all, String boardId, long now, long within) {
        List<Game> out = new ArrayList<>();
        if (all == null) return out;
        for (Game g : all) {
            if (g == null || g.id == null || g.id.equals(boardId) || g.state != Game.PRE) continue;
            if (g.kickoff <= now || g.kickoff - now > within) continue;
            out.add(g);
        }
        Collections.sort(out, (a, b) -> Long.compare(a.kickoff, b.kickoff));
        return out;
    }

    /**
     * Pure: the games followed (their clubs among teams) live now, not the board's; the one kicked off last first (it has
     * just begun: the one worth switching to).
     */
    public static List<Game> followedLive(List<Game> all, Collection<String> teams, String boardId) {
        List<Game> out = new ArrayList<>();
        if (all == null || teams == null || teams.isEmpty()) return out;
        for (Game g : all) {
            if (g == null || g.id == null || g.id.equals(boardId) || g.state != Game.LIVE || g.halftime) continue;
            if (g.involves(teams)) out.add(g);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.kickoff, a.kickoff));
        return out;
    }

    /** Whether game g is on channel ch at its kick-off: by the channel's name or its guide then (Matching). */
    public static boolean onChannel(Library lib, Channel ch, Game g) {
        if (ch == null || g == null) return false;
        List<Game> one = new ArrayList<>();
        one.add(g);
        try {
            return Matching.gameOn(lib, ch, g.kickoff + 2 * 60_000L, one, new StringBuilder()) == g;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The next game on ch after the board's (null: none known). */
    public static Game next(Library lib, Channel ch, List<Game> all, String boardId, long now, long within) {
        List<Game> up = upcoming(all, boardId, now, within);
        for (int i = 0; i < up.size() && i < LOOK_AT; i++) if (onChannel(lib, ch, up.get(i))) return up.get(i);
        return null;
    }

    /** A followed game live on another channel: {its game, the channel}; null for none. */
    public static Object[] onNow(Context c, Channel playing, List<Game> all, Collection<String> teams, String boardId, long now) {
        for (Game g : followedLive(all, teams, boardId)) {
            List<Matching.Row> rows;
            try {
                rows = Matching.rows(c, g, playing, now);
            } catch (RuntimeException e) {
                continue;
            }
            for (Matching.Row r : rows) {
                if (r.now || r.ch == null || playing != null && playing.key.equals(r.ch.key)) continue;
                return new Object[]{g, r.ch};
            }
        }
        return null;
    }
}
