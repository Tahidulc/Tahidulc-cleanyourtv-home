package com.gathin.tvhomephone.live;

import android.content.Context;
import android.graphics.Bitmap;

import com.gathin.broadcast.AsSeen;
import com.gathin.broadcast.MatchExtras;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.sports.Clubs;
import com.gathin.tvhomephone.sports.Espn;
import com.gathin.tvhomephone.sports.Game;

import java.util.Set;

/**
 * The board's match extras on the phone (MatchExtras: Player in focus, cards and bans, a tie's aggregate), as on Homefield
 * TV: ScoreBoard's part of them kept here. The game, the summary's and FotMob's reads handed over as they come (each
 * stamped: used once the picture has reached it), the squads' season read once a game off the main thread at the lowest
 * priority, and each tick where the board and the picture are and whether anything of the board's own is out. Its three
 * views stand in the player's layout with the pop-ups on screen (ScoreOverlay adds them).
 */
final class BoardExtras {
    final MatchExtras x;
    private String gameFor = "";
    private final MatchExtras.Now now = new MatchExtras.Now();

    BoardExtras(Context c) {
        Context app = c.getApplicationContext();
        x = new MatchExtras(c, (name, club, id, got) -> {
            if ((name == null || name.isEmpty()) && (id == null || id.isEmpty())) return;
            App.io.execute(() -> {
                Bitmap b = null;
                try {
                    b = com.gathin.broadcast.PlayerFaces.photo(app, name, club, id, null);
                } catch (RuntimeException ignored) {
                    // the silhouette then
                }
                Bitmap photo = b;
                if (photo != null) App.main.post(() -> got.accept(photo));
            });
        });
    }

    /** The board's game: another one, all it had goes; the club the family follows looked up once. */
    void game(Context c, Game g, OverlayBug bug) {
        if (g == null || g.id == null) return;
        MatchExtras.Match m = x.match();
        if (!g.id.equals(gameFor)) {
            gameFor = g.id;
            m = new MatchExtras.Match();
            m.id = g.id;
            m.slug = nz(g.slug);
            m.homeName = nz(g.homeName);
            m.awayName = nz(g.awayName);
            m.homeId = nz(g.homeId);
            m.awayId = nz(g.awayId);
            Set<String> starred = Clubs.starred(c);
            m.followed = starred.contains(m.homeId) ? 1 : starred.contains(m.awayId) ? 2 : 0;
            m.weeks = MatchExtras.weeks(null, m.homeId, m.awayId, g.kickoff);
            x.game(m);
        }
        m.homeCrest = bug.homeCrest;
        m.awayCrest = bug.awayCrest;
    }

    /** A read of game g at stamp st: ESPN's summary (its line-ups, events, a tie) and FotMob's (its players, a tie). */
    void read(Context c, Game g, Espn.Summary s, FotMob.Match fm, AsSeen.Stamp st) {
        if (g == null || g.id == null || !g.id.equals(gameFor)) return;
        if (fm != null) x.fotmob(st, fm.players);
        if (s != null) {
            x.read(st, s.homeLineup, s.awayLineup, s.events);
            x.tie(s.tie);
            if (!s.table.isEmpty()) x.match().weeks = MatchExtras.weeks(s.table, x.match().homeId, x.match().awayId, g.kickoff);
        }
        if (x.tie() == null && fm != null) x.tie(fm.tie);
        if (!x.wantsSeason(ScoreBoard.bansOn(c))) return;
        String id = g.id, slug = g.slug, home = g.homeId, away = g.awayId;
        App.io.execute(() -> MatchExtras.lowly(() -> {
            java.util.Map<String, Integer> got;
            try {
                got = MatchExtras.seasonOf(Espn.roster(slug, home), Espn.roster(slug, away));
            } catch (RuntimeException | OutOfMemoryError e) {
                got = null;
            }
            java.util.Map<String, Integer> season = got;
            App.main.post(() -> x.season(id, season));
        }));
    }

    /** This tick: where the board and the picture are, the board's look, whether anything of its own is out. */
    void tick(Context c, long t, AsSeen.Picture picture, OverlayBug.Look l, Game g, OverlayBug bug, boolean up, boolean busy,
              boolean shootout, int[] frame, int[] board, int row, String popPlace) {
        MatchExtras.Now n = now;
        n.now = t;
        n.picture = picture;
        n.clock = l == null ? "" : l.clock;
        n.live = l != null && l.live && g != null && g.state == Game.LIVE;
        n.halftime = g != null && g.halftime;
        n.shootout = shootout;
        n.home = g == null ? -1 : g.homeScore;
        n.away = g == null ? -1 : g.awayScore;
        n.et = l == null || l.et == null ? "" : l.et;
        n.boardUp = up && g != null && g.id != null && g.id.equals(gameFor);
        n.busy = busy;
        n.frameX = frame[0];
        n.frameY = frame[1];
        n.frameW = frame[2];
        n.frameH = frame[3];
        n.boardX = board[0];
        n.boardY = board[1];
        n.boardW = board[2];
        n.boardH = board[3];
        n.row = row;
        n.look = bug.preStripLook();
        n.light = com.gathin.broadcast.KitBoards.sky(bug.kind());
        n.lite = com.gathin.tvhomephone.glass.Motion.reduced(c);
        n.popPlace = popPlace;
        n.spotOn = ScoreBoard.spotlightOn(c);
        n.bansOn = ScoreBoard.bansOn(c);
        n.aggOn = ScoreBoard.aggregateOn(c);
        // a booking that brings a ban already says so in its own pop-up (Milestones) where those are on
        n.saidByCard = ScoreBoard.milestonesOn(c) && g != null && Milestones.counts(g.slug);
        MatchExtras.Match m = x.match();
        if (l != null) {
            m.homeColour = l.homeColour;
            m.awayColour = l.awayColour;
        }
        x.tick(n);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
